// ═══════════════════════════════════════════════════════════════════════
// desktop_audio_engine.cpp — Implementación Lock-Safe Motor Audio Windows
// ═══════════════════════════════════════════════════════════════════════

#include "desktop_audio_engine.h"
#include "logging.h"
#include "win_posix_compat.h"
#include "dsf_reader.h"
#include "dff_reader.h"
#include "sacd_iso_reader.h"

#define DR_FLAC_IMPLEMENTATION
#define DR_FLAC_NO_OGG
#include "dr_flac.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mfreadwrite.h>
#include <mferror.h>
#include <io.h>
#include <fcntl.h>
#else
extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}
#endif

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstring>

namespace hifi::win {

namespace {

drflac* hifi_open_flac_utf8(const std::string& utf8_path) {
#ifdef _WIN32
    return drflac_open_file_w(hifi_utf8_to_wide(utf8_path).c_str(), nullptr);
#else
    return drflac_open_file(utf8_path.c_str(), nullptr);
#endif
}

#ifdef _WIN32
std::once_flag g_mf_once;
bool g_mf_ready = false;

bool ensure_media_foundation() {
    std::call_once(g_mf_once, []() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        g_mf_ready = SUCCEEDED(MFStartup(MF_VERSION, MFSTARTUP_NOSOCKET));
    });
    return g_mf_ready;
}
#endif

std::string get_lower_ext(const std::string& path) {
    auto dot = path.find_last_of('.');
    if (dot == std::string::npos) return {};
    std::string ext = path.substr(dot + 1);
    for (char& c : ext) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return ext;
}

uint16_t rd_le16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (static_cast<uint16_t>(p[1]) << 8));
}
uint32_t rd_le32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

struct DsdByteLut {
    int16_t sum[256];
    DsdByteLut() {
        for (int b = 0; b < 256; ++b) {
            int acc = 0;
            for (int bit = 0; bit < 8; ++bit) acc += ((b >> bit) & 1) ? 1 : -1;
            sum[b] = static_cast<int16_t>(acc);
        }
    }
};
const DsdByteLut kDsdLut{};

double percent_to_db(int pct) {
    if (pct <= 0) return -96.0;
    if (pct >= 100) return 0.0;
    double norm = static_cast<double>(pct) / 100.0;
    return 60.0 * std::log10(norm) * 0.5;
}

int32_t clamp_s32(double v) {
    if (v >= 2147483647.0) return 2147483647;
    if (v <= -2147483648.0) return static_cast<int32_t>(-2147483648LL);
    return static_cast<int32_t>(v);
}

#ifdef _WIN32
bool open_mf_reader(const std::string& utf8_path, void*& out_reader,
                    uint32_t& out_rate, uint16_t& out_ch, double& out_dur, std::string& err) {
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    if (!ensure_media_foundation()) {
        err = "MFStartup failed";
        return false;
    }

    std::wstring wpath = hifi_utf8_to_wide(utf8_path);
    IMFSourceReader* reader = nullptr;
    HRESULT hr = MFCreateSourceReaderFromURL(wpath.c_str(), nullptr, &reader);
    if (FAILED(hr) || !reader) {
        char ebuf[128];
        std::snprintf(ebuf, sizeof(ebuf), "Media Foundation cannot open URL/file (hr=0x%08lx)", static_cast<unsigned long>(hr));
        err = ebuf;
        LOGE("%s: %s", ebuf, utf8_path.c_str());
        return false;
    }

    reader->SetStreamSelection(MF_SOURCE_READER_ALL_STREAMS, FALSE);
    reader->SetStreamSelection(MF_SOURCE_READER_FIRST_AUDIO_STREAM, TRUE);

    IMFMediaType* native_type = nullptr;
    uint32_t native_rate = 44100;
    uint16_t native_ch   = 2;
    if (SUCCEEDED(reader->GetNativeMediaType(MF_SOURCE_READER_FIRST_AUDIO_STREAM, 0, &native_type)) && native_type) {
        UINT32 r = 0, c = 0;
        if (SUCCEEDED(native_type->GetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, &r)) && r >= 8000) native_rate = r;
        if (SUCCEEDED(native_type->GetUINT32(MF_MT_AUDIO_NUM_CHANNELS, &c)) && c >= 1) native_ch = static_cast<uint16_t>(c);
        native_type->Release();
    }

    const bool is_http_stream = (utf8_path.rfind("http://", 0) == 0 || utf8_path.rfind("https://", 0) == 0);
    const uint32_t req_rate = (is_http_stream && native_rate < 44100u) ? 44100u : native_rate;

    IMFMediaType* out_type = nullptr;
    MFCreateMediaType(&out_type);
    out_type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Audio);
    out_type->SetGUID(MF_MT_SUBTYPE, MFAudioFormat_Float);
    out_type->SetUINT32(MF_MT_AUDIO_BITS_PER_SAMPLE, 32);
    out_type->SetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, req_rate);
    out_type->SetUINT32(MF_MT_AUDIO_NUM_CHANNELS, native_ch > 2 ? 2 : native_ch);

    hr = reader->SetCurrentMediaType(MF_SOURCE_READER_FIRST_AUDIO_STREAM, nullptr, out_type);
    out_type->Release();
    if (FAILED(hr)) {
        MFCreateMediaType(&out_type);
        out_type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Audio);
        out_type->SetGUID(MF_MT_SUBTYPE, MFAudioFormat_Float);
        hr = reader->SetCurrentMediaType(MF_SOURCE_READER_FIRST_AUDIO_STREAM, nullptr, out_type);
        out_type->Release();
        if (FAILED(hr)) {
            reader->Release();
            err = "Media Foundation SetCurrentMediaType(Float) failed";
            return false;
        }
    }

    IMFMediaType* actual_type = nullptr;
    if (SUCCEEDED(reader->GetCurrentMediaType(MF_SOURCE_READER_FIRST_AUDIO_STREAM, &actual_type)) && actual_type) {
        UINT32 r = native_rate, c = native_ch;
        actual_type->GetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, &r);
        actual_type->GetUINT32(MF_MT_AUDIO_NUM_CHANNELS, &c);
        out_rate = r;
        out_ch   = static_cast<uint16_t>(c);
        actual_type->Release();
    } else {
        out_rate = native_rate;
        out_ch   = native_ch;
    }

    PROPVARIANT pv;
    PropVariantInit(&pv);
    out_dur = 0.0;
    if (SUCCEEDED(reader->GetPresentationAttribute(MF_SOURCE_READER_MEDIASOURCE, MF_PD_DURATION, &pv))) {
        if (pv.vt == VT_UI8) out_dur = static_cast<double>(pv.uhVal.QuadPart) / 10000000.0;
        else if (pv.vt == VT_I8) out_dur = static_cast<double>(pv.hVal.QuadPart) / 10000000.0;
    }
    PropVariantClear(&pv);

    out_reader = reader;
    return true;
}

void close_mf_reader(void*& reader) {
    if (reader) {
        static_cast<IMFSourceReader*>(reader)->Release();
        reader = nullptr;
    }
}

bool seek_mf_reader(void* reader, double target_sec) {
    if (!reader) return false;
    PROPVARIANT pv;
    PropVariantInit(&pv);
    pv.vt = VT_I8;
    pv.hVal.QuadPart = static_cast<LONGLONG>(std::max(0.0, target_sec) * 10000000.0);
    HRESULT hr = static_cast<IMFSourceReader*>(reader)->SetCurrentPosition(GUID_NULL, pv);
    PropVariantClear(&pv);
    return SUCCEEDED(hr);
}

bool read_mf_float_chunk(void* reader, uint16_t channels, std::vector<int32_t>& dst_fifo, bool& out_eof) {
    if (!reader) { out_eof = true; return false; }
    DWORD stream_idx = 0, flags = 0;
    LONGLONG timestamp = 0;
    IMFSample* sample = nullptr;
    HRESULT hr = static_cast<IMFSourceReader*>(reader)->ReadSample(
        MF_SOURCE_READER_FIRST_AUDIO_STREAM, 0, &stream_idx, &flags, &timestamp, &sample);
    if (FAILED(hr) || (flags & MF_SOURCE_READERF_ENDOFSTREAM)) {
        if (sample) sample->Release();
        out_eof = true;
        return false;
    }
    if (!sample) return true;
    IMFMediaBuffer* buf = nullptr;
    if (SUCCEEDED(sample->ConvertToContiguousBuffer(&buf)) && buf) {
        BYTE* ptr = nullptr;
        DWORD max_len = 0, cur_len = 0;
        if (SUCCEEDED(buf->Lock(&ptr, &max_len, &cur_len)) && ptr && cur_len >= 4) {
            const float* fp = reinterpret_cast<const float*>(ptr);
            size_t ch = std::max<uint16_t>(1, channels);
            size_t sf = (cur_len / sizeof(float)) / ch;
            dst_fifo.reserve(dst_fifo.size() + sf * 2);
            for (size_t i = 0; i < sf; ++i) {
                float l = fp[i * ch];
                float r = (ch > 1) ? fp[i * ch + 1] : l;
                dst_fifo.push_back(clamp_s32(static_cast<double>(l) * 2147483647.0));
                dst_fifo.push_back(clamp_s32(static_cast<double>(r) * 2147483647.0));
            }
            buf->Unlock();
        }
        buf->Release();
    }
    sample->Release();
    return true;
}
#else
struct FfmpegReader {
    AVFormatContext* fmt = nullptr;
    AVCodecContext*  codec = nullptr;
    SwrContext*      swr = nullptr;
    AVPacket*        pkt = nullptr;
    AVFrame*         frame = nullptr;
    int              stream_idx = -1;
    uint32_t         sample_rate = 44100;
};

void close_mf_reader(void*& reader) {
    auto* r = static_cast<FfmpegReader*>(reader);
    if (!r) return;
    if (r->frame) av_frame_free(&r->frame);
    if (r->pkt)   av_packet_free(&r->pkt);
    if (r->swr)   swr_free(&r->swr);
    if (r->codec) avcodec_free_context(&r->codec);
    if (r->fmt)   avformat_close_input(&r->fmt);
    delete r;
    reader = nullptr;
}

bool open_mf_reader(const std::string& utf8_path, void*& out_reader,
                    uint32_t& out_rate, uint16_t& out_ch, double& out_dur, std::string& err) {
    auto* r = new FfmpegReader();
    AVDictionary* opts = nullptr;
    if (utf8_path.rfind("http://", 0) == 0 || utf8_path.rfind("https://", 0) == 0) {
        av_dict_set(&opts, "reconnect", "1", 0);
        av_dict_set(&opts, "reconnect_streamed", "1", 0);
        av_dict_set(&opts, "reconnect_delay_max", "5", 0);
        av_dict_set(&opts, "user_agent", "KAIROPlayer/0.6.0", 0);
        av_dict_set(&opts, "rw_timeout", "10000000", 0);
    }
    int open_rc = avformat_open_input(&r->fmt, utf8_path.c_str(), nullptr, &opts);
    av_dict_free(&opts);
    if (open_rc < 0) {
        err = "FFmpeg cannot open file";
        void* vp = r; close_mf_reader(vp);
        return false;
    }
    if (avformat_find_stream_info(r->fmt, nullptr) < 0) {
        err = "FFmpeg cannot read stream info";
        void* vp = r; close_mf_reader(vp);
        return false;
    }
    const AVCodec* dec = nullptr;
    int sidx = av_find_best_stream(r->fmt, AVMEDIA_TYPE_AUDIO, -1, -1, &dec, 0);
    if (sidx < 0 || !dec) {
        err = "No audio stream found";
        void* vp = r; close_mf_reader(vp);
        return false;
    }
    r->stream_idx = sidx;
    r->codec = avcodec_alloc_context3(dec);
    if (!r->codec || avcodec_parameters_to_context(r->codec, r->fmt->streams[sidx]->codecpar) < 0 ||
        avcodec_open2(r->codec, dec, nullptr) < 0) {
        err = "FFmpeg codec init failed";
        void* vp = r; close_mf_reader(vp);
        return false;
    }

    r->sample_rate = (r->codec->sample_rate >= 8000) ? static_cast<uint32_t>(r->codec->sample_rate) : 44100u;
    AVChannelLayout out_layout = AV_CHANNEL_LAYOUT_STEREO;
    AVChannelLayout in_layout = r->codec->ch_layout;
    if (in_layout.nb_channels <= 0) {
        av_channel_layout_default(&in_layout, 2);
    }
    if (swr_alloc_set_opts2(&r->swr, &out_layout, AV_SAMPLE_FMT_FLT, static_cast<int>(r->sample_rate),
                            &in_layout, r->codec->sample_fmt, static_cast<int>(r->sample_rate), 0, nullptr) < 0 ||
        !r->swr || swr_init(r->swr) < 0) {
        err = "FFmpeg resampler init failed";
        void* vp = r; close_mf_reader(vp);
        return false;
    }

    r->pkt = av_packet_alloc();
    r->frame = av_frame_alloc();
    out_rate = r->sample_rate;
    out_ch = 2;
    out_dur = (r->fmt->duration > 0) ? (static_cast<double>(r->fmt->duration) / AV_TIME_BASE) : 0.0;
    out_reader = r;
    return true;
}

bool seek_mf_reader(void* reader, double target_sec) {
    auto* r = static_cast<FfmpegReader*>(reader);
    if (!r || !r->fmt || !r->codec) return false;
    AVStream* st = r->fmt->streams[r->stream_idx];
    int64_t ts = av_rescale_q(static_cast<int64_t>(std::max(0.0, target_sec) * AV_TIME_BASE),
                              AV_TIME_BASE_Q, st->time_base);
    if (av_seek_frame(r->fmt, r->stream_idx, ts, AVSEEK_FLAG_BACKWARD) < 0) return false;
    avcodec_flush_buffers(r->codec);
    return true;
}

bool read_mf_float_chunk(void* reader, uint16_t /*channels*/, std::vector<int32_t>& dst_fifo, bool& out_eof) {
    auto* r = static_cast<FfmpegReader*>(reader);
    if (!r || !r->fmt || !r->codec || !r->swr) { out_eof = true; return false; }

    while (true) {
        int rr = avcodec_receive_frame(r->codec, r->frame);
        if (rr == 0) {
            int max_out = static_cast<int>(swr_get_delay(r->swr, r->sample_rate)) + r->frame->nb_samples + 32;
            std::vector<float> tmp(static_cast<size_t>(max_out) * 2);
            uint8_t* out_planes[1] = {reinterpret_cast<uint8_t*>(tmp.data())};
            int conv = swr_convert(r->swr, out_planes, max_out,
                                   const_cast<const uint8_t**>(r->frame->extended_data), r->frame->nb_samples);
            av_frame_unref(r->frame);
            if (conv > 0) {
                dst_fifo.reserve(dst_fifo.size() + static_cast<size_t>(conv) * 2);
                for (int i = 0; i < conv; ++i) {
                    dst_fifo.push_back(clamp_s32(static_cast<double>(tmp[i * 2 + 0]) * 2147483647.0));
                    dst_fifo.push_back(clamp_s32(static_cast<double>(tmp[i * 2 + 1]) * 2147483647.0));
                }
                return true;
            }
            continue;
        }
        if (rr == AVERROR_EOF) {
            out_eof = true;
            return false;
        }
        if (rr != AVERROR(EAGAIN)) {
            out_eof = true;
            return false;
        }
        int pr = av_read_frame(r->fmt, r->pkt);
        if (pr < 0) {
            avcodec_send_packet(r->codec, nullptr);
            continue;
        }
        if (r->pkt->stream_index == r->stream_idx) {
            avcodec_send_packet(r->codec, r->pkt);
        }
        av_packet_unref(r->pkt);
    }
}
#endif

} // namespace

DesktopAudioEngine::DesktopAudioEngine() {
    constexpr double kPi = 3.14159265358979323846;
    sinc_table_.resize(static_cast<size_t>(kSincPhases) * kSincTaps);
    for (int p = 0; p < kSincPhases; ++p) {
        double frac = static_cast<double>(p) / static_cast<double>(kSincPhases);
        double sum = 0.0;
        double* row = sinc_table_.data() + static_cast<size_t>(p) * kSincTaps;
        for (int t = 0; t < kSincTaps; ++t) {
            double x = static_cast<double>(t - (kSincHalf - 1)) - frac;
            double sinc = (std::abs(x) < 1e-9) ? 1.0 : (std::sin(kPi * x) / (kPi * x));
            double u = (x + static_cast<double>(kSincHalf)) / static_cast<double>(kSincTaps);
            double w = (u >= 0.0 && u <= 1.0)
                ? (0.42 - 0.5 * std::cos(2.0 * kPi * u) + 0.08 * std::cos(4.0 * kPi * u))
                : 0.0;
            row[t] = sinc * w;
            sum += row[t];
        }
        if (std::abs(sum) > 1e-9) {
            for (int t = 0; t < kSincTaps; ++t) row[t] /= sum;
        }
    }
}

DesktopAudioEngine::~DesktopAudioEngine() {
    stop();
}

std::vector<AudioDeviceDescriptor> DesktopAudioEngine::list_output_devices() {
    auto list = WasapiOutput::enumerate_devices();
    auto asio_list = AsioOutput::enumerate_drivers();
    list.insert(list.end(), asio_list.begin(), asio_list.end());
    return list;
}

void DesktopAudioEngine::set_output_config(const std::string& device_id, OutputMode mode) {
    std::lock_guard<std::mutex> lock(lifecycle_mutex_);
    selected_device_id_ = device_id.empty() ? "default" : device_id;
    selected_mode_      = mode;
    LOGI("Output config set: device='%s' mode=%d", selected_device_id_.c_str(), static_cast<int>(mode));
}

void DesktopAudioEngine::set_eq_config(
    bool enabled,
    double preamp_db,
    const std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands>& bands
) {
    eq_.configure(enabled, preamp_db, bands);
}

void DesktopAudioEngine::set_eq_solo_band(int band_idx) {
    eq_.set_solo_band(band_idx);
}

void DesktopAudioEngine::set_replay_gain_db(double gain_db) {
    double clamped = std::clamp(gain_db, -18.0, 12.0);
    replay_gain_db_.store(clamped, std::memory_order_relaxed);
    double lin = (std::abs(clamped) < 0.05) ? 1.0 : std::pow(10.0, clamped / 20.0);
    replay_gain_linear_.store(lin, std::memory_order_release);
}

void DesktopAudioEngine::set_crossfeed_mode(const std::string& mode) {
    int m = 0;
    if (mode == "SOFT") m = 1;
    else if (mode == "BAUER") m = 2;
    else if (mode == "MEIER") m = 3;
    crossfeed_mode_.store(m, std::memory_order_release);
}

void DesktopAudioEngine::set_resample_mode(const std::string& mode) {
    int m = 0;
    if (mode == "X2") m = 1;
    else if (mode == "X4") m = 2;
    else if (mode == "96000") m = 3;
    else if (mode == "192000") m = 4;
    else if (mode == "384000") m = 5;
    resample_mode_.store(m, std::memory_order_release);
}

void DesktopAudioEngine::set_pcm_to_dsd_mode(const std::string& mode) {
    int m = 0;
    if (mode == "DSD64") m = 1;
    else if (mode == "DSD128") m = 2;
    else if (mode == "DSD256") m = 3;
    pcm_to_dsd_mode_.store(m, std::memory_order_release);
}

uint32_t DesktopAudioEngine::compute_target_pcm_rate(uint32_t src_rate_hz) const noexcept {
    if (src_rate_hz == 0) return 44100;
    switch (resample_mode_.load(std::memory_order_acquire)) {
        case 1: return (src_rate_hz <= 192000) ? (src_rate_hz * 2) : src_rate_hz;
        case 2: return (src_rate_hz <= 96000) ? (src_rate_hz * 4) : ((src_rate_hz <= 192000) ? (src_rate_hz * 2) : src_rate_hz);
        case 3: return 96000;
        case 4: return 192000;
        case 5: return 384000;
        default: return src_rate_hz;
    }
}

void DesktopAudioEngine::CrossfeedState::configure(int m, uint32_t sr) {
    mode = m;
    rate_hz = sr ? sr : 44100;
    if (m <= 0) {
        feed_gain = 0.0;
        direct_gain = 1.0;
        return;
    }
    double fc = 700.0;
    double delay_us = 260.0;
    if (m == 1) { fc = 720.0; delay_us = 220.0; feed_gain = 0.22; }
    else if (m == 2) { fc = 700.0; delay_us = 260.0; feed_gain = 0.32; }
    else { fc = 650.0; delay_us = 300.0; feed_gain = 0.42; }
    direct_gain = 1.0 / (1.0 + feed_gain * 0.5);
    double dt = 1.0 / static_cast<double>(rate_hz);
    double rc = 1.0 / (2.0 * 3.14159265358979323846 * fc);
    lpf_alpha = dt / (rc + dt);
    delay_len = std::clamp(static_cast<uint32_t>(std::lround(static_cast<double>(rate_hz) * delay_us * 1e-6)), 1u, 250u);
}

void DesktopAudioEngine::CrossfeedState::reset() {
    std::memset(delay_buf, 0, sizeof(delay_buf));
    lpf_state[0] = lpf_state[1] = 0.0;
    delay_pos = 0;
}

void DesktopAudioEngine::apply_crossfeed_s32(int32_t* buf, uint32_t frames) {
    int m = crossfeed_mode_.load(std::memory_order_relaxed);
    if (m <= 0) return;
    uint32_t sr = active_out_rate_.load(std::memory_order_relaxed);
    if (crossfeed_.mode != m || (sr > 0 && crossfeed_.rate_hz != sr)) {
        crossfeed_.configure(m, sr);
        crossfeed_.reset();
    }
    const double alpha = crossfeed_.lpf_alpha;
    const double fg = crossfeed_.feed_gain;
    const double dg = crossfeed_.direct_gain;
    const uint32_t dlen = crossfeed_.delay_len;
    for (uint32_t i = 0; i < frames; ++i) {
        double l = static_cast<double>(buf[i * 2 + 0]);
        double r = static_cast<double>(buf[i * 2 + 1]);
        crossfeed_.lpf_state[0] += alpha * (l - crossfeed_.lpf_state[0]);
        crossfeed_.lpf_state[1] += alpha * (r - crossfeed_.lpf_state[1]);
        uint32_t rpos = (crossfeed_.delay_pos + 256u - dlen) & 255u;
        double dl = crossfeed_.delay_buf[0][rpos];
        double dr = crossfeed_.delay_buf[1][rpos];
        crossfeed_.delay_buf[0][crossfeed_.delay_pos] = crossfeed_.lpf_state[0];
        crossfeed_.delay_buf[1][crossfeed_.delay_pos] = crossfeed_.lpf_state[1];
        crossfeed_.delay_pos = (crossfeed_.delay_pos + 1u) & 255u;
        buf[i * 2 + 0] = clamp_s32(l * dg + dr * fg);
        buf[i * 2 + 1] = clamp_s32(r * dg + dl * fg);
    }
}

void DesktopAudioEngine::DsdFirDecimator::configure(uint32_t dsd_rate_hz) {
    if (dsd_rate_hz == 0) dsd_rate_hz = 2822400;
    configured_dsd_rate = dsd_rate_hz;
    constexpr int N = kBytes * 8; // 128 taps
    constexpr double kPi = 3.14159265358979323846;
    const double fc = 24000.0 / static_cast<double>(dsd_rate_hz);
    double h[N]{};
    double sum = 0.0;
    const double M = static_cast<double>(N - 1);
    for (int n = 0; n < N; ++n) {
        double x = static_cast<double>(n) - M * 0.5;
        double sinc = (std::abs(x) < 1e-12) ? (2.0 * fc) : (std::sin(2.0 * kPi * fc * x) / (kPi * x));
        double w = 0.35875
                 - 0.48829 * std::cos(2.0 * kPi * n / M)
                 + 0.14128 * std::cos(4.0 * kPi * n / M)
                 - 0.01168 * std::cos(6.0 * kPi * n / M);
        h[n] = sinc * w;
        sum += h[n];
    }
    const double gain = (sum > 1e-12) ? (1.4125 / sum) : 1.0; // +3 dB compensación SACD
    for (int n = 0; n < N; ++n) h[n] *= gain;

    for (int k = 0; k < kBytes; ++k) {
        for (int b = 0; b < 256; ++b) {
            double v = 0.0;
            for (int bit = 0; bit < 8; ++bit) {
                // MSB-first: bit 7 es el más antiguo en el byte
                double s = ((b >> (7 - bit)) & 1) ? 1.0 : -1.0;
                v += s * h[k * 8 + bit];
            }
            lut[k][b] = static_cast<float>(v);
        }
    }
    reset();
}

void DesktopAudioEngine::DsdLpfBiquad::configure(double fs, double fc, double q) {
    if (fs <= 0.0) fs = 176400.0;
    double w0 = 2.0 * 3.14159265358979323846 * std::min(fc, fs * 0.42) / fs;
    double cw = std::cos(w0);
    double sw = std::sin(w0);
    double alpha = sw / (2.0 * q);
    double a0 = 1.0 + alpha;
    b0 = ((1.0 - cw) * 0.5) / a0;
    b1 = (1.0 - cw) / a0;
    b2 = ((1.0 - cw) * 0.5) / a0;
    a1 = (-2.0 * cw) / a0;
    a2 = (1.0 - alpha) / a0;
}

void DesktopAudioEngine::set_dsd_pcm_forced(bool force_pcm) {
    dsd_pcm_forced_.store(force_pcm, std::memory_order_release);
}

void DesktopAudioEngine::set_gapless_enabled(bool enabled) {
    gapless_enabled_.store(enabled, std::memory_order_release);
    if (!enabled) clear_next_gapless();
}

void DesktopAudioEngine::close_gapless_next_locked() {
    if (gapless_next_.flac_handle) {
        drflac_close(static_cast<drflac*>(gapless_next_.flac_handle));
        gapless_next_.flac_handle = nullptr;
    }
    if (gapless_next_.wav.fp) {
        std::fclose(gapless_next_.wav.fp);
        gapless_next_.wav.fp = nullptr;
    }
    gapless_next_ = {};
}

void DesktopAudioEngine::clear_next_gapless() {
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    close_gapless_next_locked();
}

std::string DesktopAudioEngine::last_gapless_path() const {
    std::lock_guard<std::mutex> ml(meta_mutex_);
    return last_gapless_path_;
}

bool DesktopAudioEngine::prepare_next_gapless(const std::string& utf8_path) {
    if (!gapless_enabled_.load(std::memory_order_acquire)) return false;
    if (utf8_path.empty() || active_is_dsd_.load(std::memory_order_acquire)) return false;

    uint32_t cur_rate = active_src_rate_.load(std::memory_order_acquire);
    if (cur_rate == 0) return false;

    std::string ext;
    auto dot = utf8_path.find_last_of('.');
    if (dot != std::string::npos) {
        ext = utf8_path.substr(dot + 1);
        for (char& c : ext) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    if (ext != "flac" && ext != "wav") return false;

    // path helper via win_posix_compat.h
    GaplessPrepared prep{};
    prep.utf8_path = utf8_path;

    if (ext == "flac") {
        drflac* flac = hifi_open_flac_utf8(utf8_path);
        if (!flac) return false;
        if (flac->sampleRate != cur_rate) {
            drflac_close(flac);
            return false;
        }
        prep.valid       = true;
        prep.kind        = SourceKind::FLAC;
        prep.flac_handle = flac;
        prep.sample_rate = flac->sampleRate;
        prep.bits        = static_cast<uint16_t>(flac->bitsPerSample);
        prep.channels    = static_cast<uint16_t>(flac->channels);
        prep.duration_sec = (flac->sampleRate > 0)
            ? static_cast<double>(flac->totalPCMFrameCount) / static_cast<double>(flac->sampleRate) : 0.0;
        prep.format_label = "FLAC " + std::to_string(prep.bits) + "-bit / " +
                            std::to_string(prep.sample_rate / 1000) +
                            ((prep.sample_rate % 1000) ? "." + std::to_string((prep.sample_rate % 1000) / 100) : "") + " kHz";
    } else if (ext == "wav") {
        FILE* fp = hifi_fopen_utf8(utf8_path, "rb");
        if (!fp) return false;
        uint8_t riff[12]{};
        if (std::fread(riff, 1, 12, fp) != 12 || std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
            std::fclose(fp); return false;
        }
        WavState w{};
        bool got_fmt = false, got_data = false;
        while (!got_data) {
            uint8_t hdr[8]{};
            if (std::fread(hdr, 1, 8, fp) != 8) break;
            uint32_t sz = rd_le32(hdr + 4);
            if (std::memcmp(hdr, "fmt ", 4) == 0 && sz >= 16) {
                std::vector<uint8_t> fb(sz);
                if (std::fread(fb.data(), 1, sz, fp) != sz) break;
                w.audio_format = rd_le16(fb.data());
                w.channels     = rd_le16(fb.data() + 2);
                w.sample_rate  = rd_le32(fb.data() + 4);
                w.bits         = rd_le16(fb.data() + 14);
                if (w.audio_format == 0xFFFE && sz >= 40) w.audio_format = rd_le16(fb.data() + 24);
                got_fmt = true;
                if (sz & 1) _fseeki64(fp, 1, SEEK_CUR);
            } else if (std::memcmp(hdr, "data", 4) == 0) {
                w.data_offset = static_cast<uint64_t>(_ftelli64(fp));
                w.data_bytes  = sz;
                got_data = true;
            } else {
                _fseeki64(fp, static_cast<int64_t>(sz) + (sz & 1), SEEK_CUR);
            }
        }
        if (!got_fmt || !got_data || w.sample_rate != cur_rate || w.channels == 0) {
            std::fclose(fp); return false;
        }
        w.fp = fp;
        uint32_t fbytes = w.channels * (w.bits / 8);
        w.total_frames = fbytes > 0 ? w.data_bytes / fbytes : 0;
        prep.valid        = true;
        prep.kind         = SourceKind::WAV;
        prep.wav          = w;
        prep.sample_rate  = w.sample_rate;
        prep.bits         = w.bits;
        prep.channels     = w.channels;
        prep.duration_sec = static_cast<double>(w.total_frames) / static_cast<double>(w.sample_rate);
        prep.format_label = "WAV " + std::to_string(w.bits) + "-bit / " + std::to_string(w.sample_rate / 1000) + " kHz";
    }

    if (!prep.valid) return false;

    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    close_gapless_next_locked();
    gapless_next_ = std::move(prep);
    LOGI("Gapless next prepared: '%s' (%u Hz)", utf8_path.c_str(), cur_rate);
    return true;
}

bool DesktopAudioEngine::try_swap_gapless_locked() {
    if (!gapless_enabled_.load(std::memory_order_acquire) || !gapless_next_.valid) return false;
    if (gapless_next_.sample_rate != source_rate_hz_) return false;

    // Intercambiar decodificador en 0.00 ms sin cerrar WASAPI/ASIO
    GaplessPrepared next = std::move(gapless_next_);
    gapless_next_ = {};

    close_decoder_locked();
    source_kind_     = next.kind;
    flac_handle_     = next.flac_handle;
    wav_             = next.wav;
    source_rate_hz_  = next.sample_rate;
    source_bits_     = next.bits;
    source_channels_ = next.channels;
    duration_sec_    = next.duration_sec;

    played_frames_.store(0, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_release);
    duration_atomic_.store(next.duration_sec, std::memory_order_release);
    active_src_rate_.store(next.sample_rate, std::memory_order_release);
    active_src_bits_.store(next.bits, std::memory_order_release);
    active_channels_.store(next.channels, std::memory_order_release);
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        format_label_      = next.format_label;
        last_gapless_path_ = next.utf8_path;
    }
    gapless_transitions_.fetch_add(1, std::memory_order_release);
    LOGI("Gapless transition seamless -> '%s'", next.utf8_path.c_str());
    return true;
}

void DesktopAudioEngine::close_decoder_locked() {
    dsd_reader_.reset();
    sacd_reader_raw_ = nullptr;
    cached_sacd_json_.clear();
    if (opened_fd_ >= 0) {
        hifi_close_fd(opened_fd_);
        opened_fd_ = -1;
    }
    if (flac_handle_) {
        drflac_close(static_cast<drflac*>(flac_handle_));
        flac_handle_ = nullptr;
    }
    if (wav_.fp) {
        std::fclose(wav_.fp);
        wav_.fp = nullptr;
    }
    close_mf_reader(mf_.reader);
    mf_.fifo.clear();
    mf_.fifo_read_pos = 0;
    mf_.eof = false;
    resample_in_frames_ = 0;
    resample_pos_ = 0.0;
    dj_tail_pcm_.clear();
    dj_tail_pos_ = 0;
    sdm_.reset();
    source_kind_ = SourceKind::NONE;
}

// ── KODA DJ PRO Dual-Deck Mixer (6 técnicas de club + 3-Band EQ + FX) ─

static const char* dj_transition_name(DjTransitionType t) {
    switch (t) {
        case DjTransitionType::BASS_SWAP:    return "BASS_SWAP";
        case DjTransitionType::FILTER_SWEEP: return "FILTER_SWEEP";
        case DjTransitionType::ECHO_OUT:     return "ECHO_OUT";
        case DjTransitionType::LOOP_ROLL:    return "LOOP_ROLL";
        case DjTransitionType::VINYL_BRAKE:  return "VINYL_BRAKE";
        case DjTransitionType::DROP_CUT:     return "DROP_CUT";
        case DjTransitionType::REVERB_WASH:  return "REVERB_WASH";
        case DjTransitionType::BACKSPIN:     return "BACKSPIN";
        case DjTransitionType::VOCAL_MASHUP: return "VOCAL_MASHUP";
        case DjTransitionType::BEAT_SWAP:    return "BEAT_SWAP";
    }
    return "BASS_SWAP";
}

static const char* dj_intro_phase_name(int code) {
    switch (code) {
        case 1: return "🌌 INTRO ÉPICA · ATMÓSFERA & VOCAL TEASE";
        case 2: return "🔥 INTRO ÉPICA · BUILD-UP RISER + SNARE ROLL";
        case 3: return "⚡ INTRO ÉPICA · DROP INMINENTE!";
        case 4: return "✨ INTRO CINEMATOGRÁFICA · WARM REVEAL";
        default: return "";
    }
}

// Decodificador ligero de snippets PCM estéreo (FLAC/WAV/DSF/DFF/MF) para Intro Épica y Deck C Stems
static bool decode_dj_snippet_s32(const std::string& utf8_path, double start_sec, double duration_sec,
                                  std::vector<int32_t>& out_pcm, size_t& out_frames, uint32_t& out_rate) {
    out_pcm.clear();
    out_frames = 0;
    out_rate = 44100;
    std::string ext = get_lower_ext(utf8_path);
    if (ext == "iso" || ext == "cue") return false;
    // path helper via win_posix_compat.h
    double need_s = std::clamp(duration_sec, 1.5, 12.0);
    double seek_s = std::max(0.0, start_sec);

    if (ext == "flac") {
        drflac* fl = hifi_open_flac_utf8(utf8_path);
        if (!fl || fl->sampleRate == 0 || fl->channels == 0) { if (fl) drflac_close(fl); return false; }
        out_rate = fl->sampleRate;
        double dur = double(fl->totalPCMFrameCount) / double(fl->sampleRate);
        uint64_t sf = static_cast<uint64_t>(std::min(seek_s, std::max(0.0, dur - 2.0)) * fl->sampleRate);
        if (sf > 0) drflac_seek_to_pcm_frame(fl, sf);
        size_t want = static_cast<size_t>(need_s * fl->sampleRate);
        std::vector<int32_t> tmp(want * fl->channels);
        size_t got = static_cast<size_t>(drflac_read_pcm_frames_s32(fl, want, tmp.data()));
        drflac_close(fl);
        if (got < 512) return false;
        out_pcm.resize(got * 2);
        for (size_t i = 0; i < got; ++i) {
            out_pcm[i * 2 + 0] = tmp[i * fl->channels];
            out_pcm[i * 2 + 1] = (fl->channels > 1) ? tmp[i * fl->channels + 1] : tmp[i * fl->channels];
        }
        out_frames = got;
        return true;
    }
    if (ext == "wav") {
        FILE* fp = hifi_fopen_utf8(utf8_path, "rb");
        if (!fp) return false;
        uint8_t riff[12]{};
        if (std::fread(riff, 1, 12, fp) != 12 || std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
            std::fclose(fp); return false;
        }
        uint16_t af = 1, ch = 0, bits = 16; uint32_t sr = 0, dsz = 0; uint64_t doff = 0;
        bool gfmt = false, gdat = false;
        while (!gdat) {
            uint8_t hdr[8]{};
            if (std::fread(hdr, 1, 8, fp) != 8) break;
            uint32_t sz = rd_le32(hdr + 4);
            if (std::memcmp(hdr, "fmt ", 4) == 0 && sz >= 16) {
                std::vector<uint8_t> fb(sz);
                if (std::fread(fb.data(), 1, sz, fp) != sz) break;
                af = rd_le16(fb.data()); ch = rd_le16(fb.data() + 2);
                sr = rd_le32(fb.data() + 4); bits = rd_le16(fb.data() + 14);
                if (af == 0xFFFE && sz >= 40) af = rd_le16(fb.data() + 24);
                gfmt = true;
                if (sz & 1) _fseeki64(fp, 1, SEEK_CUR);
            } else if (std::memcmp(hdr, "data", 4) == 0) {
                doff = static_cast<uint64_t>(_ftelli64(fp)); dsz = sz; gdat = true;
            } else _fseeki64(fp, static_cast<int64_t>(sz) + (sz & 1), SEEK_CUR);
        }
        if (!gfmt || !gdat || ch == 0 || sr == 0 || bits < 8) { std::fclose(fp); return false; }
        uint32_t bps = bits / 8, fbytes = ch * bps;
        uint64_t tot_f = fbytes ? dsz / fbytes : 0;
        double dur = double(tot_f) / sr;
        uint64_t sf = std::min<uint64_t>(static_cast<uint64_t>(std::min(seek_s, std::max(0.0, dur - 2.0)) * sr), tot_f);
        _fseeki64(fp, static_cast<int64_t>(doff + sf * fbytes), SEEK_SET);
        size_t want = static_cast<size_t>(std::min<uint64_t>(static_cast<uint64_t>(need_s * sr), tot_f - sf));
        std::vector<uint8_t> raw(want * fbytes);
        size_t n = std::fread(raw.data(), fbytes, want, fp);
        std::fclose(fp);
        if (n < 512) return false;
        out_rate = sr;
        out_pcm.resize(n * 2);
        for (size_t i = 0; i < n; ++i) {
            const uint8_t* f = raw.data() + i * fbytes;
            for (int c = 0; c < 2; ++c) {
                const uint8_t* s = f + ((c < ch) ? c : 0) * bps;
                int32_t v32 = 0;
                if (af == 3 && bits == 32) { float fv = 0; std::memcpy(&fv, s, 4); v32 = clamp_s32(double(fv) * 2147483647.0); }
                else if (bits == 16) { int16_t v = static_cast<int16_t>(s[0] | (s[1] << 8)); v32 = static_cast<int32_t>(v) << 16; }
                else if (bits == 24) { v32 = (int32_t(s[0]) << 8) | (int32_t(s[1]) << 16) | (int32_t(s[2]) << 24); }
                else if (bits == 32) { std::memcpy(&v32, s, 4); }
                out_pcm[i * 2 + c] = v32;
            }
        }
        out_frames = n;
        return true;
    }
    if (ext == "dsf" || ext == "dff") return false; // DSD ya se usa directo en Deck B; snippet rápido MF/FLAC/WAV

    // MP3 / M4A / AAC / OGG vía Media Foundation / FFmpeg
    void* reader = nullptr; uint32_t m_sr = 44100; uint16_t m_ch = 2; double m_dur = 0.0; std::string err;
    if (!open_mf_reader(utf8_path, reader, m_sr, m_ch, m_dur, err) || !reader) return false;
    double ss = std::min(seek_s, std::max(0.0, m_dur - 2.0));
    if (ss > 0.1) seek_mf_reader(reader, ss);
    size_t want = static_cast<size_t>(need_s * m_sr);
    out_pcm.reserve(want * 2);
    bool eof = false;
    while (!eof && (out_pcm.size() / 2) < want) {
        read_mf_float_chunk(reader, m_ch, out_pcm, eof);
    }
    if ((out_pcm.size() / 2) > want) out_pcm.resize(want * 2);
    close_mf_reader(reader);
    out_rate = m_sr;
    out_frames = out_pcm.size() / 2;
    return out_frames >= 512;
}

static const char* dj_auto_fx_name(int code) {
    switch (code) {
        case 1: return "⚡ AUTO FX · PRE-DROP HPF + ECHO";
        case 2: return "⚡ AUTO FX · DUB ECHO 3/4b";
        case 3: return "⚡ AUTO FX · WARM LPF DIP";
        case 4: return "⚡ AUTO FX · HPF PHRASE RISER";
        case 5: return "⚡ AUTO FX · 1-BEAT STUTTER FILL";
        case 6: return "⚡ AUTO FX · PRE-CORO SWEEP";
        default: return "";
    }
}

void DesktopAudioEngine::set_dj_mode_enabled(bool enabled) {
    dj_mode_enabled_.store(enabled, std::memory_order_release);
    if (enabled) {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        dj_echo_trans_.ensure_allocated();
        dj_echo_live_.ensure_allocated();
        dj_echo_live_.clear();
        dj_reverb_trans_.ensure_allocated();
        dj_reverb_trans_.clear();
        dj_svf_master_.reset();
        dj_auto_echo_tail_ = 0.0;
        dj_auto_fx_code_.store(0, std::memory_order_release);
        if (dj_loop_buf_.size() < 768000 * 2) dj_loop_buf_.assign(768000 * 2, 0.0f); // 4s @ 192 kHz
    } else {
        dj_live_filter_.store(0.0, std::memory_order_release);
        dj_live_echo_.store(false, std::memory_order_release);
        dj_live_loop_beats_.store(0, std::memory_order_release);
        dj_auto_fx_code_.store(0, std::memory_order_release);
        dj_intro_active_.store(false, std::memory_order_release);
        dj_intro_phase_code_.store(0, std::memory_order_release);
        dj_stem_layer_mode_.store(0, std::memory_order_release);
        dj_stem_layer_ready_.store(false, std::memory_order_release);
        dj_auto_echo_tail_ = 0.0;
        clear_dj_next();
    }
}

bool DesktopAudioEngine::start_dj_epic_intro(const std::string& utf8_path, double hook_sec, double bpm,
                                             double root_hz, bool cinematic_soft) {
    if (!dj_mode_enabled_.load(std::memory_order_acquire)) return false;
    std::vector<int32_t> hpcm;
    size_t hframes = 0; uint32_t hrate = 44100;
    decode_dj_snippet_s32(utf8_path, hook_sec, 6.5, hpcm, hframes, hrate);

    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    uint32_t out_sr = active_out_rate_.load(std::memory_order_acquire);
    if (out_sr == 0) out_sr = source_rate_hz_ ? source_rate_hz_ : 44100;
    dj_reverb_trans_.ensure_allocated();
    dj_reverb_trans_.clear();
    dj_echo_live_.ensure_allocated();
    dj_echo_live_.clear();

    double use_bpm = std::clamp(bpm, 68.0, 178.0);
    double beat_sec = 60.0 / use_bpm;
    // 16 beats de Intro Épica (~7.2s - 9.5s), cuantizada al tempo exacto de Pista 1!
    double dur_sec = std::clamp(16.0 * beat_sec, 5.5, 10.5);

    dj_intro_.hook_pcm    = std::move(hpcm);
    dj_intro_.hook_frames = hframes;
    dj_intro_.hook_rate   = hrate;
    dj_intro_.bpm         = use_bpm;
    dj_intro_.root_hz     = std::clamp(root_hz, 41.0, 110.0);
    dj_intro_.dur_sec     = dur_sec;
    dj_intro_.soft_mode   = cinematic_soft;
    dj_intro_.frame_idx   = 0;
    dj_intro_.total_frames = 0; // Se fija exacto al sample rate real del DAC en el primer bloque!
    dj_intro_.hook_pos    = 0.0;
    dj_intro_.ph1 = dj_intro_.ph2 = dj_intro_.ph3 = 0.0;
    dj_intro_.svf_hook.reset();
    dj_intro_.svf_noise.reset();
    dj_intro_.stem.reset();

    dj_intro_progress_.store(0.0, std::memory_order_release);
    dj_intro_phase_code_.store(cinematic_soft ? 4 : 1, std::memory_order_release);
    dj_intro_active_.store(true, std::memory_order_release);
    LOGI("KODA DJ PRO Epic Intro started (%.1fs, BPM=%.1f, root=%.1fHz, soft=%d, hookFrames=%zu)",
         dur_sec, use_bpm, dj_intro_.root_hz, cinematic_soft ? 1 : 0, hframes);
    return true;
}

void DesktopAudioEngine::cancel_dj_epic_intro() {
    dj_intro_active_.store(false, std::memory_order_release);
    dj_intro_progress_.store(0.0, std::memory_order_release);
    dj_intro_phase_code_.store(0, std::memory_order_release);
}

bool DesktopAudioEngine::stage_dj_stem_layer(const std::string& utf8_path, double vocal_sec, double groove_sec,
                                             double bpm_a, double pitch_ratio, const std::string& track_title) {
    if (!dj_mode_enabled_.load(std::memory_order_acquire)) return false;
    std::vector<int32_t> vpcm, rpcm;
    size_t vfr = 0, rfr = 0; uint32_t vsr = 44100, rsr = 44100;
    bool ok_v = decode_dj_snippet_s32(utf8_path, vocal_sec, 7.5, vpcm, vfr, vsr);
    bool ok_r = decode_dj_snippet_s32(utf8_path, groove_sec, 7.5, rpcm, rfr, rsr);
    if (!ok_v && !ok_r) return false;
    if (!ok_v) { vpcm = rpcm; vfr = rfr; vsr = rsr; }
    if (!ok_r) { rpcm = vpcm; rfr = vfr; rsr = vsr; }

    {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        dj_stem_c_.vocal_pcm    = std::move(vpcm);
        dj_stem_c_.vocal_frames = vfr;
        dj_stem_c_.vocal_rate   = vsr;
        dj_stem_c_.rhythm_pcm    = std::move(rpcm);
        dj_stem_c_.rhythm_frames = rfr;
        dj_stem_c_.rhythm_rate   = rsr;
        dj_stem_c_.bpm_a        = std::clamp(bpm_a, 65.0, 190.0);
        dj_stem_c_.pitch_ratio  = std::clamp(pitch_ratio, 0.90, 1.10);
        dj_stem_c_.pos          = 0.0;
        dj_stem_c_.env          = 0.0;
        dj_stem_c_.stem_c.reset();
        dj_stem_c_.stem_a.reset();
        dj_stem_c_.ready        = true;
    }
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        dj_stem_layer_title_ = track_title;
    }
    dj_stem_layer_mode_.store(0, std::memory_order_release);
    dj_stem_layer_ready_.store(true, std::memory_order_release);
    return true;
}

void DesktopAudioEngine::set_dj_stem_layer_mode(int mode) {
    if (!dj_stem_layer_ready_.load(std::memory_order_acquire)) mode = 0;
    int m = (mode == 1 || mode == 2) ? mode : 0;
    dj_stem_layer_mode_.store(m, std::memory_order_release);
}

void DesktopAudioEngine::clear_dj_stem_layer() {
    dj_stem_layer_mode_.store(0, std::memory_order_release);
    dj_stem_layer_ready_.store(false, std::memory_order_release);
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    dj_stem_c_.ready = false;
    dj_stem_c_.vocal_pcm.clear();
    dj_stem_c_.rhythm_pcm.clear();
    dj_stem_c_.env = 0.0;
}

void DesktopAudioEngine::set_dj_auto_fx_enabled(bool enabled) {
    dj_auto_fx_enabled_.store(enabled, std::memory_order_release);
    if (!enabled) {
        dj_auto_fx_code_.store(0, std::memory_order_release);
    }
}

void DesktopAudioEngine::set_dj_deck_a_bpm(double bpm, double beat_phase_sec) {
    if (bpm >= 60.0 && bpm <= 200.0) dj_deck_a_bpm_.store(bpm, std::memory_order_release);
    dj_deck_a_phase_.store(std::max(0.0, beat_phase_sec), std::memory_order_release);
}

void DesktopAudioEngine::set_dj_deck_a_structure(double bpm, double beat_phase_sec,
                                                 double drop_sec, double chorus_sec, int energy) {
    set_dj_deck_a_bpm(bpm, beat_phase_sec);
    dj_deck_a_drop_sec_.store(std::max(0.0, drop_sec), std::memory_order_release);
    dj_deck_a_chorus_sec_.store(std::max(0.0, chorus_sec), std::memory_order_release);
    dj_deck_a_energy_.store(std::clamp(energy, 1, 10), std::memory_order_release);
}

void DesktopAudioEngine::set_dj_live_fx(double filter_val, bool echo_on, double echo_beats, int live_loop_beats) {
    dj_live_filter_.store(std::clamp(filter_val, -1.0, 1.0), std::memory_order_release);
    dj_live_echo_.store(echo_on, std::memory_order_release);
    dj_live_echo_beats_.store(std::clamp(echo_beats, 0.25, 2.0), std::memory_order_release);
    int lb = (live_loop_beats == 1 || live_loop_beats == 2 || live_loop_beats == 4) ? live_loop_beats : 0;
    dj_live_loop_beats_.store(lb, std::memory_order_release);
}

void DesktopAudioEngine::close_dj_deck_b_locked() {
    if (dj_deck_b_.flac_handle) {
        drflac_close(static_cast<drflac*>(dj_deck_b_.flac_handle));
        dj_deck_b_.flac_handle = nullptr;
    }
    if (dj_deck_b_.wav.fp) {
        std::fclose(dj_deck_b_.wav.fp);
        dj_deck_b_.wav.fp = nullptr;
    }
    close_mf_reader(dj_deck_b_.mf.reader);
    dj_deck_b_.dsd_reader.reset();
    if (dj_deck_b_.opened_fd >= 0) {
        hifi_close_fd(dj_deck_b_.opened_fd);
        dj_deck_b_.opened_fd = -1;
    }
    dj_deck_b_ = {};
    dj_mixing_.store(false, std::memory_order_release);
    dj_staged_.store(false, std::memory_order_release);
    dj_crossfade_pos_.store(0.0, std::memory_order_release);
    dj_active_pitch_b_.store(1.0, std::memory_order_release);
    dj_bass_swapped_.store(false, std::memory_order_release);
    dj_a_eq_lo_.store(1.0, std::memory_order_relaxed);
    dj_a_eq_mid_.store(1.0, std::memory_order_relaxed);
    dj_a_eq_hi_.store(1.0, std::memory_order_relaxed);
    dj_b_eq_lo_.store(0.0, std::memory_order_relaxed);
    dj_b_eq_mid_.store(0.0, std::memory_order_relaxed);
    dj_b_eq_hi_.store(0.0, std::memory_order_relaxed);
    dj_mix_frame_ = 0;
    dj_mix_total_frames_ = 0;
    dj_b_pos_ = 0.0;
    dj_loop_captured_ = false;
    dj_prev_live_loop_ = 0;
    dj_auto_echo_tail_ = 0.0;
    dj_auto_fx_code_.store(0, std::memory_order_release);
    dj_loop_write_ = 0;
    dj_loop_read_ = 0.0;
}

void DesktopAudioEngine::clear_dj_next() {
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    close_dj_deck_b_locked();
    std::lock_guard<std::mutex> ml(meta_mutex_);
    dj_staged_path_.clear();
    dj_phase_label_.clear();
}

DjMixStatus DesktopAudioEngine::get_dj_status() const {
    DjMixStatus s;
    s.dj_mode_enabled = dj_mode_enabled_.load(std::memory_order_acquire);
    s.staged          = dj_staged_.load(std::memory_order_acquire);
    s.mixing          = dj_mixing_.load(std::memory_order_acquire);
    s.crossfade_pos   = dj_crossfade_pos_.load(std::memory_order_acquire);
    s.active_pitch_b  = dj_active_pitch_b_.load(std::memory_order_acquire);
    s.bass_swapped    = dj_bass_swapped_.load(std::memory_order_acquire);
    s.a_eq_lo         = dj_a_eq_lo_.load(std::memory_order_relaxed);
    s.a_eq_mid        = dj_a_eq_mid_.load(std::memory_order_relaxed);
    s.a_eq_hi         = dj_a_eq_hi_.load(std::memory_order_relaxed);
    s.b_eq_lo         = dj_b_eq_lo_.load(std::memory_order_relaxed);
    s.b_eq_mid        = dj_b_eq_mid_.load(std::memory_order_relaxed);
    s.b_eq_hi         = dj_b_eq_hi_.load(std::memory_order_relaxed);
    s.vu_a            = dj_vu_a_.load(std::memory_order_relaxed);
    s.vu_b            = dj_vu_b_.load(std::memory_order_relaxed);
    s.live_filter     = dj_live_filter_.load(std::memory_order_relaxed);
    s.live_echo       = dj_live_echo_.load(std::memory_order_relaxed);
    s.live_echo_beats = dj_live_echo_beats_.load(std::memory_order_relaxed);
    s.live_loop_beats = dj_live_loop_beats_.load(std::memory_order_relaxed);
    s.auto_fx_enabled = dj_auto_fx_enabled_.load(std::memory_order_relaxed);
    s.auto_fx_label   = dj_auto_fx_name(dj_auto_fx_code_.load(std::memory_order_relaxed));
    s.epic_intro_active   = dj_intro_active_.load(std::memory_order_acquire);
    s.epic_intro_progress = dj_intro_progress_.load(std::memory_order_relaxed);
    s.epic_intro_phase    = dj_intro_phase_name(dj_intro_phase_code_.load(std::memory_order_relaxed));
    s.stem_layer_ready    = dj_stem_layer_ready_.load(std::memory_order_acquire);
    int slm = dj_stem_layer_mode_.load(std::memory_order_relaxed);
    s.stem_layer_mode     = (slm == 1) ? "VOCAL" : ((slm == 2) ? "RHYTHM" : "OFF");
    s.transitions     = dj_transitions_.load(std::memory_order_acquire);
    s.transition_type = dj_transition_name(static_cast<DjTransitionType>(dj_active_trans_type_.load(std::memory_order_relaxed)));
    std::lock_guard<std::mutex> ml(meta_mutex_);
    if (slm == 1 && !dj_stem_layer_title_.empty())      s.stem_layer_label = "🎤 TEASE VOCAL · " + dj_stem_layer_title_;
    else if (slm == 2 && !dj_stem_layer_title_.empty()) s.stem_layer_label = "🥁 RITMO LAYER · " + dj_stem_layer_title_;
    s.phase_label     = dj_phase_label_;
    s.staged_path     = dj_staged_path_;
    s.last_mixed_path = dj_last_mixed_path_;
    return s;
}

bool DesktopAudioEngine::stage_dj_next(const std::string& utf8_path, double cue_in_sec, double mix_duration_sec,
                                       double pitch_start_ratio, double auto_gain_linear,
                                       DjTransitionType trans_type, double bpm_a, bool vocal_clash) {
    if (!dj_mode_enabled_.load(std::memory_order_acquire)) return false;
    std::string ext = get_lower_ext(utf8_path);
    if (ext == "iso" || ext == "cue") return false;

    // path helper via win_posix_compat.h
    DjDeckB prep{};
    prep.utf8_path        = utf8_path;
    prep.cue_in_sec       = std::max(0.0, cue_in_sec);
    prep.mix_duration_sec = std::clamp(mix_duration_sec, 3.5, 22.0);
    prep.pitch_start      = std::clamp(pitch_start_ratio, 0.92, 1.08);
    prep.auto_gain_lin    = std::clamp(auto_gain_linear, 0.5, 2.0);
    prep.trans_type       = trans_type;
    prep.bpm_a            = std::clamp(bpm_a, 65.0, 190.0);
    prep.vocal_clash      = vocal_clash;

    // Cuántos segundos de Deck B pre-decodificar en RAM para la mezcla (margen de seguridad +2.5s por pitch)
    double need_sec = prep.mix_duration_sec * std::max(1.0, prep.pitch_start) + 2.5;

    if (ext == "flac") {
        drflac* flac = hifi_open_flac_utf8(utf8_path);
        if (!flac) return false;
        prep.kind        = SourceKind::FLAC;
        prep.flac_handle = flac;
        prep.sample_rate = flac->sampleRate;
        prep.bits        = static_cast<uint16_t>(flac->bitsPerSample);
        prep.channels    = static_cast<uint16_t>(flac->channels);
        prep.duration_sec = flac->sampleRate ? double(flac->totalPCMFrameCount) / flac->sampleRate : 0.0;
        prep.format_label = "FLAC " + std::to_string(prep.bits) + "-bit / " +
                            std::to_string(prep.sample_rate / 1000) +
                            ((prep.sample_rate % 1000) ? "." + std::to_string((prep.sample_rate % 1000) / 100) : "") + " kHz";

        uint64_t seek_f = static_cast<uint64_t>(std::min(prep.cue_in_sec, std::max(0.0, prep.duration_sec - 5.0)) * prep.sample_rate);
        if (seek_f > 0) drflac_seek_to_pcm_frame(flac, seek_f);
        prep.frames_before_tail = seek_f;

        size_t want = static_cast<size_t>(need_sec * prep.sample_rate);
        prep.mix_pcm.resize(want * 2);
        uint16_t ch = prep.channels ? prep.channels : 2;
        size_t got = 0;
        if (ch == 2) {
            got = static_cast<size_t>(drflac_read_pcm_frames_s32(flac, want, prep.mix_pcm.data()));
        } else {
            std::vector<int32_t> tmp(want * ch);
            got = static_cast<size_t>(drflac_read_pcm_frames_s32(flac, want, tmp.data()));
            for (size_t i = 0; i < got; ++i) {
                prep.mix_pcm[i * 2 + 0] = tmp[i * ch];
                prep.mix_pcm[i * 2 + 1] = (ch > 1) ? tmp[i * ch + 1] : tmp[i * ch];
            }
        }
        prep.mix_pcm_frames = got;
        prep.mix_pcm.resize(got * 2);
        prep.valid = (got > 0);
    } else if (ext == "wav") {
        FILE* fp = hifi_fopen_utf8(utf8_path, "rb");
        if (!fp) return false;
        uint8_t riff[12]{};
        if (std::fread(riff, 1, 12, fp) != 12 || std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
            std::fclose(fp);
            return false;
        }
        bool got_fmt = false, got_data = false;
        while (!got_data) {
            uint8_t hdr[8]{};
            if (std::fread(hdr, 1, 8, fp) != 8) break;
            uint32_t sz = rd_le32(hdr + 4);
            if (std::memcmp(hdr, "fmt ", 4) == 0 && sz >= 16) {
                std::vector<uint8_t> fb(sz);
                if (std::fread(fb.data(), 1, sz, fp) != sz) break;
                prep.wav.audio_format = rd_le16(fb.data());
                prep.wav.channels     = rd_le16(fb.data() + 2);
                prep.wav.sample_rate  = rd_le32(fb.data() + 4);
                prep.wav.bits         = rd_le16(fb.data() + 14);
                if (prep.wav.audio_format == 0xFFFE && sz >= 40) prep.wav.audio_format = rd_le16(fb.data() + 24);
                got_fmt = true;
                if (sz & 1) _fseeki64(fp, 1, SEEK_CUR);
            } else if (std::memcmp(hdr, "data", 4) == 0) {
                prep.wav.data_offset = static_cast<uint64_t>(_ftelli64(fp));
                prep.wav.data_bytes  = sz;
                got_data = true;
            } else {
                _fseeki64(fp, static_cast<int64_t>(sz) + (sz & 1), SEEK_CUR);
            }
        }
        if (!got_fmt || !got_data || prep.wav.channels == 0 || prep.wav.sample_rate == 0) {
            std::fclose(fp);
            return false;
        }
        uint32_t bps = prep.wav.bits / 8;
        uint32_t fbytes = prep.wav.channels * bps;
        prep.wav.fp = fp;
        prep.wav.total_frames = fbytes ? prep.wav.data_bytes / fbytes : 0;
        prep.kind = SourceKind::WAV;
        prep.sample_rate = prep.wav.sample_rate;
        prep.bits = prep.wav.bits;
        prep.channels = prep.wav.channels;
        prep.duration_sec = double(prep.wav.total_frames) / prep.sample_rate;
        prep.format_label = "WAV " + std::to_string(prep.bits) + "-bit / " + std::to_string(prep.sample_rate / 1000) + " kHz";

        uint64_t seek_f = std::min<uint64_t>(
            static_cast<uint64_t>(std::min(prep.cue_in_sec, std::max(0.0, prep.duration_sec - 5.0)) * prep.sample_rate),
            prep.wav.total_frames
        );
        _fseeki64(fp, static_cast<int64_t>(prep.wav.data_offset + seek_f * fbytes), SEEK_SET);
        prep.wav.cursor_frame = seek_f;
        prep.frames_before_tail = seek_f;

        size_t want = static_cast<size_t>(std::min<uint64_t>(static_cast<uint64_t>(need_sec * prep.sample_rate), prep.wav.total_frames - seek_f));
        std::vector<uint8_t> raw(want * fbytes);
        size_t n = std::fread(raw.data(), fbytes, want, fp);
        prep.wav.cursor_frame += n;
        prep.mix_pcm.resize(n * 2);
        for (size_t i = 0; i < n; ++i) {
            const uint8_t* f = raw.data() + i * fbytes;
            for (int c = 0; c < 2; ++c) {
                int sc = (c < prep.wav.channels) ? c : 0;
                const uint8_t* s = f + sc * bps;
                int32_t v32 = 0;
                if (prep.wav.audio_format == 3 && prep.wav.bits == 32) {
                    float fv = 0.0f; std::memcpy(&fv, s, 4);
                    v32 = clamp_s32(double(fv) * 2147483647.0);
                } else if (prep.wav.bits == 16) {
                    int16_t v = static_cast<int16_t>(s[0] | (s[1] << 8));
                    v32 = static_cast<int32_t>(v) << 16;
                } else if (prep.wav.bits == 24) {
                    v32 = (int32_t(s[0]) << 8) | (int32_t(s[1]) << 16) | (int32_t(s[2]) << 24);
                } else if (prep.wav.bits == 32) {
                    std::memcpy(&v32, s, 4);
                }
                prep.mix_pcm[i * 2 + c] = v32;
            }
        }
        prep.mix_pcm_frames = n;
        prep.valid = (n > 0);
    } else if (ext == "dsf" || ext == "dff") {
        int fd = hifi_open_rdonly_utf8(utf8_path);
        if (fd < 0) return false;
        std::unique_ptr<hifi::dsd::DsdReader> r;
        if (ext == "dsf") {
            auto dr = std::make_unique<hifi::dsd::DsfReader>();
            if (dr->open(fd)) r = std::move(dr);
        } else {
            auto dr = std::make_unique<hifi::dsd::DffReader>();
            if (dr->open(fd)) r = std::move(dr);
        }
        if (!r) { hifi_close_fd(fd); return false; }
        const auto& info = r->track_info();
        prep.opened_fd    = fd;
        prep.dsd_rate_hz  = info.dsd_sample_rate;
        prep.sample_rate  = info.dop_pcm_rate();
        prep.bits         = 1;
        prep.channels     = static_cast<uint16_t>(info.channels);
        prep.duration_sec = info.duration_seconds();
        prep.kind         = SourceKind::DSD;
        prep.format_label = info.dsd_label() + " (DSD→PCM DJ)";
        double seek_s = std::min(prep.cue_in_sec, std::max(0.0, prep.duration_sec - 5.0));
        if (seek_s > 0.1) r->seek_seconds(seek_s);
        prep.frames_before_tail = static_cast<uint64_t>(seek_s * prep.sample_rate);

        DsdFirDecimator tmp_fir{};
        tmp_fir.configure(prep.dsd_rate_hz);
        DsdLpfBiquad tmp_lpf[2]{};
        tmp_lpf[0].configure(prep.sample_rate, 28000.0, 0.5412);
        tmp_lpf[1].configure(prep.sample_rate, 28000.0, 1.3066);

        size_t want = static_cast<size_t>(need_sec * prep.sample_rate);
        prep.mix_pcm.resize(want * 2);
        std::vector<uint8_t> dscratch(4096 * 4);
        size_t got_total = 0;
        while (got_total < want) {
            size_t chunk = std::min<size_t>(4096, want - got_total);
            size_t g = r->read_dop_pairs_msb(dscratch.data(), chunk);
            if (g == 0) break;
            for (size_t i = 0; i < g; ++i) {
                const uint8_t* p = dscratch.data() + i * 4;
                double l = tmp_fir.push2_and_filter(0, p[0], p[1]);
                double rv = tmp_fir.push2_and_filter(1, p[2], p[3]);
                tmp_fir.advance();
                l  = tmp_lpf[1].process(tmp_lpf[0].process(l,  0), 0);
                rv = tmp_lpf[1].process(tmp_lpf[0].process(rv, 1), 1);
                prep.mix_pcm[(got_total + i) * 2 + 0] = clamp_s32(l  * 2147483647.0);
                prep.mix_pcm[(got_total + i) * 2 + 1] = clamp_s32(rv * 2147483647.0);
            }
            got_total += g;
        }
        prep.dsd_reader = std::move(r);
        prep.mix_pcm_frames = got_total;
        prep.mix_pcm.resize(got_total * 2);
        prep.valid = (got_total > 0);
    } else {
        // MP3 / M4A / AAC / OGG / WMA vía Media Foundation
        uint32_t mf_rate = 44100;
        uint16_t mf_ch = 2;
        double mf_dur = 0.0;
        std::string err;
        if (!open_mf_reader(utf8_path, prep.mf.reader, mf_rate, mf_ch, mf_dur, err)) return false;
        prep.mf.sample_rate = mf_rate;
        prep.mf.channels = mf_ch;
        prep.mf.duration_sec = mf_dur;
        prep.kind = SourceKind::MEDIA_FOUNDATION;
        prep.sample_rate = mf_rate;
        prep.bits = 24;
        prep.channels = mf_ch;
        prep.duration_sec = mf_dur;
        std::string ext_up = ext;
        for (char& c : ext_up) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
        prep.format_label = ext_up + " / " + std::to_string(mf_rate / 1000) + " kHz";

        double seek_s = std::min(prep.cue_in_sec, std::max(0.0, mf_dur - 5.0));
        if (seek_s > 0.1) seek_mf_reader(prep.mf.reader, seek_s);
        prep.frames_before_tail = static_cast<uint64_t>(seek_s * mf_rate);

        size_t want = static_cast<size_t>(need_sec * mf_rate);
        prep.mix_pcm.reserve(want * 2);
        while (!prep.mf.eof && (prep.mix_pcm.size() / 2) < want) {
            read_mf_float_chunk(prep.mf.reader, mf_ch, prep.mix_pcm, prep.mf.eof);
        }
        prep.mix_pcm_frames = prep.mix_pcm.size() / 2;
        prep.mf.played_frames = prep.frames_before_tail + prep.mix_pcm_frames;
        prep.valid = (prep.mix_pcm_frames > 0);
    }

    if (!prep.valid) {
        if (prep.flac_handle) drflac_close(static_cast<drflac*>(prep.flac_handle));
        if (prep.wav.fp) std::fclose(prep.wav.fp);
        close_mf_reader(prep.mf.reader);
        if (prep.opened_fd >= 0) hifi_close_fd(prep.opened_fd);
        return false;
    }

    {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_dj_deck_b_locked();
        dj_deck_b_ = std::move(prep);
        dj_active_trans_type_.store(static_cast<int>(dj_deck_b_.trans_type), std::memory_order_release);
        dj_staged_.store(true, std::memory_order_release);
    }
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        dj_staged_path_ = utf8_path;
    }
    LOGI("KODA DJ PRO Deck B staged: '%s' (type=%s, cue=%.1fs, mix=%.1fs, pitch=%.3fx, gain=%.2fx, vocalClash=%d)",
         utf8_path.c_str(), dj_transition_name(trans_type), cue_in_sec, mix_duration_sec,
         pitch_start_ratio, auto_gain_linear, vocal_clash ? 1 : 0);
    return true;
}

bool DesktopAudioEngine::trigger_dj_mix_now() {
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    if (!dj_deck_b_.valid || dj_mixing_.load(std::memory_order_acquire)) return false;
    uint32_t out_sr = active_out_rate_.load(std::memory_order_acquire);
    if (out_sr == 0) out_sr = source_rate_hz_ ? source_rate_hz_ : 44100;

    // Configurar 3-Band Isolator EQ (220 Hz / 3200 Hz) + SVF Color Filter + Dub Echo + Loop Buffer
    dj_lpf_lo_a_.configure(out_sr, 220.0, 0.7071);
    dj_lpf_hi_a_.configure(out_sr, 3200.0, 0.7071);
    dj_lpf_lo_b_.configure(out_sr, 220.0, 0.7071);
    dj_lpf_hi_b_.configure(out_sr, 3200.0, 0.7071);
    dj_lpf_rate_ = out_sr;
    dj_svf_a_.reset();
    dj_svf_b_.reset();
    dj_echo_trans_.ensure_allocated();
    dj_echo_trans_.clear();
    dj_reverb_trans_.ensure_allocated();
    dj_reverb_trans_.clear();
    dj_stem_trans_a_.reset();
    dj_stem_trans_b_.reset();
    dj_stem_layer_mode_.store(0, std::memory_order_release); // Apagar Deck C suavemente al entrar a la mezcla
    dj_intro_active_.store(false, std::memory_order_release);
    if (dj_loop_buf_.size() < 768000 * 2) dj_loop_buf_.assign(768000 * 2, 0.0f);

    double beat_sec = 60.0 / std::clamp(dj_deck_b_.bpm_a, 65.0, 190.0);
    dj_loop_cap_frames_ = std::clamp<size_t>(static_cast<size_t>(beat_sec * 4.0 * out_sr), 4096, 760000);
    dj_loop_write_ = 0;
    dj_loop_read_ = 0.0;
    dj_loop_captured_ = false;
    dj_live_loop_beats_.store(0, std::memory_order_release); // liberar live loop si estaba activo

    double max_possible_sec = (dj_deck_b_.sample_rate > 0)
        ? (double(dj_deck_b_.mix_pcm_frames) / (dj_deck_b_.sample_rate * std::max(1.0, dj_deck_b_.pitch_start))) - 0.35
        : dj_deck_b_.mix_duration_sec;
    double dur = std::clamp(dj_deck_b_.mix_duration_sec, 3.0, std::max(3.0, max_possible_sec));

    dj_mix_frame_        = 0;
    dj_mix_total_frames_ = static_cast<uint64_t>(dur * out_sr);
    dj_b_pos_            = 0.0;
    dj_active_trans_type_.store(static_cast<int>(dj_deck_b_.trans_type), std::memory_order_release);
    dj_crossfade_pos_.store(0.0, std::memory_order_release);
    dj_active_pitch_b_.store(dj_deck_b_.pitch_start, std::memory_order_release);
    dj_bass_swapped_.store(false, std::memory_order_release);
    dj_mixing_.store(true, std::memory_order_release);
    LOGI("KODA DJ PRO transition started: %s (%.1fs, BPM_A=%.1f, pitch=%.3fx -> 1.000x)",
         dj_transition_name(dj_deck_b_.trans_type), dur, dj_deck_b_.bpm_a, dj_deck_b_.pitch_start);
    return true;
}

void DesktopAudioEngine::complete_dj_swap_locked() {
    if (!dj_deck_b_.valid) {
        dj_mixing_.store(false, std::memory_order_release);
        return;
    }

    DjDeckB next = std::move(dj_deck_b_);
    dj_deck_b_ = {};

    // Guardar el remanente no consumido de next.mix_pcm para continuidad exacta de 0.00ms
    size_t consumed = static_cast<size_t>(std::min<double>(dj_b_pos_, static_cast<double>(next.mix_pcm_frames)));
    std::vector<int32_t> tail;
    if (consumed < next.mix_pcm_frames) {
        size_t rem_frames = next.mix_pcm_frames - consumed;
        tail.assign(next.mix_pcm.begin() + consumed * 2, next.mix_pcm.begin() + next.mix_pcm_frames * 2);
    }

    // Cerrar Deck A anterior y transferir Deck B -> Deck A
    close_decoder_locked();
    source_kind_     = next.kind;
    flac_handle_     = next.flac_handle;
    wav_             = next.wav;
    mf_              = std::move(next.mf);
    opened_fd_       = next.opened_fd;
    dsd_reader_      = std::move(next.dsd_reader);
    dsd_rate_hz_     = next.dsd_rate_hz;
    if (source_kind_ == SourceKind::DSD) {
        dsd_fir_.configure(dsd_rate_hz_);
        dsd_lpf_[0].reset();
        dsd_lpf_[1].reset();
    }
    source_rate_hz_  = next.sample_rate;
    source_bits_     = next.bits;
    source_channels_ = next.channels;
    duration_sec_    = next.duration_sec;

    dj_tail_pcm_     = std::move(tail);
    dj_tail_pos_     = 0;

    uint64_t exact_frame = next.frames_before_tail + consumed;
    played_frames_.store(exact_frame, std::memory_order_release);
    position_sec_.store(source_rate_hz_ > 0 ? double(exact_frame) / source_rate_hz_ : 0.0, std::memory_order_release);
    duration_atomic_.store(duration_sec_, std::memory_order_release);
    active_src_rate_.store(source_rate_hz_, std::memory_order_release);
    active_src_bits_.store(source_bits_, std::memory_order_release);
    active_channels_.store(source_channels_, std::memory_order_release);
    active_is_dsd_.store(source_kind_ == SourceKind::DSD, std::memory_order_release);

    dj_mixing_.store(false, std::memory_order_release);
    dj_staged_.store(false, std::memory_order_release);
    dj_crossfade_pos_.store(0.0, std::memory_order_release);
    dj_active_pitch_b_.store(1.0, std::memory_order_release);
    dj_bass_swapped_.store(false, std::memory_order_release);
    dj_a_eq_lo_.store(1.0, std::memory_order_relaxed);
    dj_a_eq_mid_.store(1.0, std::memory_order_relaxed);
    dj_a_eq_hi_.store(1.0, std::memory_order_relaxed);
    dj_b_eq_lo_.store(0.0, std::memory_order_relaxed);
    dj_b_eq_mid_.store(0.0, std::memory_order_relaxed);
    dj_b_eq_hi_.store(0.0, std::memory_order_relaxed);
    dj_mix_frame_ = 0;
    dj_mix_total_frames_ = 0;
    dj_b_pos_ = 0.0;
    dj_loop_captured_ = false;
    dj_prev_live_loop_ = 0;
    dj_auto_echo_tail_ = 0.0;
    dj_auto_fx_code_.store(0, std::memory_order_release);

    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        format_label_ = next.format_label;
        dj_last_mixed_path_ = next.utf8_path;
        dj_staged_path_.clear();
        dj_phase_label_.clear();
    }
    dj_transitions_.fetch_add(1, std::memory_order_release);
    LOGI("KODA DJ PRO handoff complete -> '%s' (pos=%.2fs)", next.utf8_path.c_str(),
         source_rate_hz_ > 0 ? double(exact_frame) / source_rate_hz_ : 0.0);
}

void DesktopAudioEngine::apply_dj_mix_locked(int32_t* buf_a, uint32_t frames, uint32_t out_rate_hz, bool& a_ended) {
    if (!dj_mixing_.load(std::memory_order_acquire) || !dj_deck_b_.valid || dj_mix_total_frames_ == 0) return;
    if (out_rate_hz == 0) out_rate_hz = 44100;

    if (dj_lpf_rate_ != out_rate_hz) {
        dj_lpf_lo_a_.configure(out_rate_hz, 220.0, 0.7071);
        dj_lpf_hi_a_.configure(out_rate_hz, 3200.0, 0.7071);
        dj_lpf_lo_b_.configure(out_rate_hz, 220.0, 0.7071);
        dj_lpf_hi_b_.configure(out_rate_hz, 3200.0, 0.7071);
        dj_lpf_rate_ = out_rate_hz;
    }

    const double sr_ratio = (dj_deck_b_.sample_rate > 0)
        ? (static_cast<double>(dj_deck_b_.sample_rate) / static_cast<double>(out_rate_hz)) : 1.0;
    const size_t b_total  = dj_deck_b_.mix_pcm_frames;
    const int32_t* b_pcm  = dj_deck_b_.mix_pcm.data();
    const double p_start  = dj_deck_b_.pitch_start;
    const double ag_lin   = dj_deck_b_.auto_gain_lin;
    const DjTransitionType ttype = dj_deck_b_.trans_type;
    const bool vocal_clash = dj_deck_b_.vocal_clash;
    const double beat_sec = 60.0 / std::clamp(dj_deck_b_.bpm_a, 65.0, 190.0);
    const size_t echo_delay_frames = static_cast<size_t>(beat_sec * 0.75 * out_rate_hz); // 3/4 beat dotted eighth Dub Echo
    constexpr double kHalfPi = 1.5707963267948966;

    double last_u = 0.0, last_pitch = p_start;
    double last_alo = 1.0, last_amid = 1.0, last_ahi = 1.0;
    double last_blo = 0.0, last_bmid = 0.0, last_bhi = 0.0;
    double peak_a_blk = 0.0, peak_b_blk = 0.0;
    bool finished = false;
    const char* phase_str = "MEZCLANDO";

    auto sample_deck_b_cubic = [&](double pitch_now, double out_lr[2]) {
        out_lr[0] = out_lr[1] = 0.0;
        if (b_total < 4) return;
        size_t idx = static_cast<size_t>(dj_b_pos_);
        if (idx + 2 >= b_total) { finished = true; idx = b_total - 3; }
        double frac = dj_b_pos_ - static_cast<double>(idx);
        size_t i0 = (idx > 0) ? (idx - 1) : 0;
        size_t i1 = idx;
        size_t i2 = std::min(idx + 1, b_total - 1);
        size_t i3 = std::min(idx + 2, b_total - 1);
        for (int c = 0; c < 2; ++c) {
            double y0 = b_pcm[i0 * 2 + c] / 2147483648.0;
            double y1 = b_pcm[i1 * 2 + c] / 2147483648.0;
            double y2 = b_pcm[i2 * 2 + c] / 2147483648.0;
            double y3 = b_pcm[i3 * 2 + c] / 2147483648.0;
            double c0 = y1;
            double c1 = 0.5 * (y2 - y0);
            double c2 = y0 - 2.5 * y1 + 2.0 * y2 - 0.5 * y3;
            double c3 = 0.5 * (y3 - y0) + 1.5 * (y1 - y2);
            out_lr[c] = ((c3 * frac + c2) * frac + c1) * frac + c0;
        }
        dj_b_pos_ += pitch_now * sr_ratio;
    };

    for (uint32_t i = 0; i < frames; ++i) {
        double u = std::clamp(static_cast<double>(dj_mix_frame_) / static_cast<double>(dj_mix_total_frames_), 0.0, 1.0);
        last_u = u;

        double a_in[2] = { buf_a[i * 2 + 0] / 2147483648.0, buf_a[i * 2 + 1] / 2147483648.0 };
        double out_lr[2] = { 0.0, 0.0 };

        // Beatmatch pitch glide suave para transiciones armónicas
        double pitch = p_start;
        if (u > 0.48) {
            double s = (u - 0.48) / 0.52;
            pitch = p_start + (1.0 - p_start) * (s * s * (3.0 - 2.0 * s));
        }
        last_pitch = pitch;
        double b_gain = ag_lin + (1.0 - ag_lin) * (u * u);

        // ── TÉCNICA 1: BASS SWAP 3-BAND (Anatomía exacta 16 compases · Compás 9, Tiempo 1 + Isolator Full-Kill) ──
        if (ttype == DjTransitionType::BASS_SWAP) {
            double b_raw[2];
            sample_deck_b_cubic(pitch, b_raw);

            double alo = 1.0, amid = 1.0, ahi = 1.0;
            double blo = 0.0, bmid = 0.0, bhi = 0.0;
            double mid_carve = vocal_clash ? 0.25 : 0.72;

            if (u < 0.25) {
                // Compases 1-4: Introducción de B con graves Full-Kill (0.0); fader B sube 0% -> 70%
                double t = u / 0.25;
                alo = 1.0; amid = 1.0; ahi = 1.0;
                blo = 0.0; bmid = t * 0.70 * mid_carve; bhi = t * 0.74;
                phase_str = "C1–4 · INTRO B (LOW KILL)";
            } else if (u < 0.48) {
                // Compases 5-8: Consolidación — fader B llega al 100%, agudos/medios conviven sobre el bajo de A
                double t = (u - 0.25) / 0.23;
                alo = 1.0; amid = 1.0 - (vocal_clash ? 0.32 : 0.14) * t; ahi = 1.0 - 0.14 * t;
                blo = 0.0; bmid = (0.70 + 0.30 * t) * mid_carve; bhi = 0.74 + 0.26 * t;
                phase_str = vocal_clash ? "C5–8 · EQ CARVING ANTI-VOCAL" : "C5–8 · CONSOLIDACIÓN DECK B";
            } else if (u < 0.53) {
                // Compás 9, Tiempo 1: BASS SWAP simultáneo preciso (A -> Full-Kill, B -> 0 dB)
                double t = (u - 0.48) / 0.05;
                double sm = t * t * (3.0 - 2.0 * t);
                alo = 1.0 - sm; amid = (vocal_clash ? 0.68 : 0.86) * (1.0 - 0.38 * sm); ahi = 0.86 - 0.10 * sm;
                blo = sm; bmid = mid_carve + (1.0 - mid_carve) * sm; bhi = 1.0;
                phase_str = "⚡ COMPÁS 9 · BASS SWAP @220Hz";
            } else {
                // Compases 9-16: Salida progresiva de A (0% en compás 16); B domina la sala
                double t = (u - 0.53) / 0.47;
                double c = std::cos(t * kHalfPi);
                alo = 0.0; amid = (vocal_clash ? 0.42 : 0.54) * c; ahi = 0.76 * c;
                blo = 1.0; bmid = 1.0; bhi = 1.0;
                phase_str = "C9–16 · SALIDA PROGRESIVA A";
            }
            last_alo = alo; last_amid = amid; last_ahi = ahi;
            last_blo = blo; last_bmid = bmid; last_bhi = bhi;

            for (int c = 0; c < 2; ++c) {
                double a_lo  = dj_lpf_lo_a_.process(a_in[c], c);
                double a_lhi = dj_lpf_hi_a_.process(a_in[c], c);
                double a_mid = a_lhi - a_lo;
                double a_hi  = a_in[c] - a_lhi;

                double bs    = b_raw[c] * b_gain;
                double b_lo  = dj_lpf_lo_b_.process(bs, c);
                double b_lhi = dj_lpf_hi_b_.process(bs, c);
                double b_mid = b_lhi - b_lo;
                double b_hi  = bs - b_lhi;

                double oa = (a_lo * alo + a_mid * amid + a_hi * ahi);
                double ob = (b_lo * blo + b_mid * bmid + b_hi * bhi);
                peak_a_blk = std::max(peak_a_blk, std::abs(oa));
                peak_b_blk = std::max(peak_b_blk, std::abs(ob));
                out_lr[c] = oa + ob;
            }
        }
        // ── TÉCNICA 2: FILTER SWEEP (Resonant HPF en Deck A + Warm LPF Reveal en Deck B) ──
        else if (ttype == DjTransitionType::FILTER_SWEEP) {
            double b_raw[2];
            sample_deck_b_cubic(pitch, b_raw);

            // Deck A sube HPF resonante de 40 Hz -> 5200 Hz (vaciando el espacio de graves y voces)
            double a_hpf_fc = 40.0 * std::pow(130.0, std::clamp(u * 1.15, 0.0, 1.0));
            // Deck B abre LPF resonante de 380 Hz -> 19500 Hz (revelando agudos y pegada)
            double b_lpf_fc = 380.0 * std::pow(52.0, std::clamp((u - 0.08) / 0.72, 0.0, 1.0));

            double a_vol = (u < 0.65) ? 1.0 : std::cos(((u - 0.65) / 0.35) * kHalfPi);
            double b_vol = (u < 0.45) ? std::sin((u / 0.45) * kHalfPi) : 1.0;

            last_alo = std::clamp(1.0 - u * 1.6, 0.0, 1.0);
            last_amid = a_vol * (1.0 - 0.6 * u);
            last_ahi = a_vol;
            last_blo = b_vol;
            last_bmid = b_vol * std::clamp(u * 1.3, 0.2, 1.0);
            last_bhi = b_vol * std::clamp((u - 0.2) * 1.4, 0.1, 1.0);
            phase_str = (u < 0.50) ? "COLOR FX · HPF A ↑ / LPF B ↑" : "⚡ FILTER SWAP · DECK B FULL";

            for (int c = 0; c < 2; ++c) {
                double af = dj_svf_a_.process(a_in[c], c, a_hpf_fc, 1.55, out_rate_hz, true) * a_vol;
                double bf = (u < 0.82)
                    ? dj_svf_b_.process(b_raw[c] * b_gain, c, b_lpf_fc, 1.35, out_rate_hz, false) * b_vol
                    : b_raw[c] * b_gain;
                out_lr[c] = af + bf;
            }
        }
        // ── TÉCNICA 3: DUB ECHO OUT (Eco estéreo 3/4 beat sincronizado + Corte limpio + Entrada B) ──
        else if (ttype == DjTransitionType::ECHO_OUT) {
            // 0..0.38: Deck A alimenta el eco; 0.38: corte seco de A y entra Deck B limpio sobre la cola de eco!
            double a_dry = (u < 0.36) ? 1.0 : ((u < 0.42) ? (1.0 - (u - 0.36) / 0.06) : 0.0);
            double send  = (u >= 0.16 && u < 0.38) ? 0.82 : 0.0;
            double fb    = (u < 0.85) ? 0.64 : (0.64 * (1.0 - (u - 0.85) / 0.15));
            double echo_l = 0.0, echo_r = 0.0;
            dj_echo_trans_.process_stereo(a_in[0], a_in[1], send, fb, echo_delay_frames, echo_l, echo_r);

            double b_raw[2] = {0.0, 0.0};
            double b_vol = 0.0;
            if (u >= 0.37) {
                sample_deck_b_cubic(1.0, b_raw); // En Echo Out, Deck B entra a su BPM nativo limpio!
                b_vol = (u < 0.43) ? ((u - 0.37) / 0.06) : 1.0;
                last_pitch = 1.0;
            }
            last_alo = a_dry; last_amid = a_dry; last_ahi = std::max(a_dry, (u < 0.85 ? 0.45 : 0.0));
            last_blo = b_vol; last_bmid = b_vol; last_bhi = b_vol;
            phase_str = (u < 0.37) ? "DUB ECHO 3/4 BEAT ARMED" : "⚡ ECHO OUT CUT → DECK B DROP";

            out_lr[0] = a_in[0] * a_dry + echo_l * 0.85 + b_raw[0] * b_gain * b_vol;
            out_lr[1] = a_in[1] * a_dry + echo_r * 0.85 + b_raw[1] * b_gain * b_vol;
        }
        // ── TÉCNICA 4: LOOP ROLL (4 beats -> 2 beats -> 1 beat + HPF Build-Up + Drop explosivo en B) ──
        else if (ttype == DjTransitionType::LOOP_ROLL) {
            // Fase 1 (captura 4 beats de A) -> Fase 2 (loop 2b -> 1b + HPF) -> Fase 3 (u >= 0.62: DROP en B!)
            if (!dj_loop_captured_ && dj_loop_write_ < dj_loop_cap_frames_) {
                dj_loop_buf_[dj_loop_write_ * 2 + 0] = static_cast<float>(a_in[0]);
                dj_loop_buf_[dj_loop_write_ * 2 + 1] = static_cast<float>(a_in[1]);
                ++dj_loop_write_;
                if (dj_loop_write_ >= dj_loop_cap_frames_) {
                    dj_loop_captured_ = true;
                    dj_loop_read_ = 0.0;
                }
            }

            if (u < 0.64) {
                double sig_l = a_in[0], sig_r = a_in[1];
                if (dj_loop_captured_ && dj_loop_cap_frames_ >= 1024) {
                    // Acortar el loop progresivamente: 4 beats -> 2 beats -> 1 beat -> 1/2 beat!
                    size_t active_len = dj_loop_cap_frames_;
                    if (u >= 0.54)      { active_len = dj_loop_cap_frames_ / 8; phase_str = "🔥 LOOP ROLL 1/2 BEAT + HPF"; }
                    else if (u >= 0.42) { active_len = dj_loop_cap_frames_ / 4; phase_str = "🔥 LOOP ROLL 1 BEAT + HPF"; }
                    else if (u >= 0.28) { active_len = dj_loop_cap_frames_ / 2; phase_str = "LOOP ROLL 2 BEATS"; }
                    else                { phase_str = "LOOP CAPTURED (4 BEATS)"; }
                    active_len = std::max<size_t>(512, active_len);
                    size_t ri = static_cast<size_t>(dj_loop_read_) % active_len;
                    sig_l = dj_loop_buf_[ri * 2 + 0];
                    sig_r = dj_loop_buf_[ri * 2 + 1];
                    dj_loop_read_ += 1.0;
                    if (dj_loop_read_ >= static_cast<double>(active_len)) dj_loop_read_ -= static_cast<double>(active_len);
                } else {
                    phase_str = "CAPTURANDO LOOP 4 BEATS";
                }
                double build = std::clamp((u - 0.20) / 0.44, 0.0, 1.0);
                double hpf_fc = 45.0 * std::pow(75.0, build);
                double fl = dj_svf_a_.process(sig_l, 0, hpf_fc, 1.8, out_rate_hz, true);
                double fr = dj_svf_a_.process(sig_r, 1, hpf_fc, 1.8, out_rate_hz, true);
                // Alimentar un toque de eco justo antes del drop
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(fl, fr, (u > 0.52 ? 0.65 : 0.0), 0.55, echo_delay_frames, el, er);
                out_lr[0] = fl + el * 0.45;
                out_lr[1] = fr + er * 0.45;
                last_alo = 1.0 - build; last_amid = 1.0; last_ahi = 1.0;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
            } else {
                // DROP EXPLOSIVO DE DECK B con cola de eco de A
                double b_raw[2];
                sample_deck_b_cubic(pitch, b_raw);
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(0.0, 0.0, 0.0, 0.52, echo_delay_frames, el, er);
                double tail_g = std::max(0.0, 1.0 - (u - 0.64) / 0.36);
                out_lr[0] = b_raw[0] * b_gain + el * 0.60 * tail_g;
                out_lr[1] = b_raw[1] * b_gain + er * 0.60 * tail_g;
                last_alo = 0.0; last_amid = 0.0; last_ahi = tail_g * 0.3;
                last_blo = 1.0; last_bmid = 1.0; last_bhi = 1.0;
                phase_str = "⚡ DROP IMPACT → DECK B!";
            }
        }
        // ── TÉCNICA 5: VINYL BRAKE (Freno físico Technics SL-1200 + Echo + Drop en B) ──
        else if (ttype == DjTransitionType::VINYL_BRAKE) {
            // 0..0.28: graba 1.4s de Deck A; 0.28..0.62: frena velocidad 1.0x -> 0.03x; 0.62..1.0: Drop Deck B!
            size_t brake_cap = std::min<size_t>(dj_loop_buf_.size() / 2, static_cast<size_t>(out_rate_hz * 3.0));
            if (dj_loop_write_ < brake_cap) {
                dj_loop_buf_[dj_loop_write_ * 2 + 0] = static_cast<float>(a_in[0]);
                dj_loop_buf_[dj_loop_write_ * 2 + 1] = static_cast<float>(a_in[1]);
                ++dj_loop_write_;
            }
            if (u < 0.25) {
                dj_loop_read_ = static_cast<double>(dj_loop_write_ > 1 ? dj_loop_write_ - 1 : 0);
                out_lr[0] = a_in[0]; out_lr[1] = a_in[1];
                last_alo = 1.0; last_amid = 1.0; last_ahi = 1.0;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
                phase_str = "PREPARANDO VINYL BRAKE";
            } else if (u < 0.62) {
                double bt = (u - 0.25) / 0.37; // 0..1
                double speed = std::max(0.03, std::pow(1.0 - bt, 1.85)); // curva física de frenado
                double fade = (bt > 0.80) ? (1.0 - (bt - 0.80) / 0.20) : 1.0;
                size_t idx = std::min<size_t>(static_cast<size_t>(dj_loop_read_), dj_loop_write_ > 2 ? dj_loop_write_ - 2 : 0);
                double frac = dj_loop_read_ - static_cast<double>(idx);
                double sl = (dj_loop_buf_[idx * 2 + 0] * (1.0 - frac) + dj_loop_buf_[(idx + 1) * 2 + 0] * frac) * fade;
                double sr = (dj_loop_buf_[idx * 2 + 1] * (1.0 - frac) + dj_loop_buf_[(idx + 1) * 2 + 1] * frac) * fade;
                dj_loop_read_ += speed;
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(sl, sr, 0.35, 0.50, echo_delay_frames, el, er);
                out_lr[0] = sl + el * 0.45;
                out_lr[1] = sr + er * 0.45;
                last_alo = fade; last_amid = fade; last_ahi = fade;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
                phase_str = "🛑 VINYL POWER-DOWN BRAKE";
            } else {
                double b_raw[2];
                sample_deck_b_cubic(1.0, b_raw);
                last_pitch = 1.0;
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(0.0, 0.0, 0.0, 0.45, echo_delay_frames, el, er);
                out_lr[0] = b_raw[0] * b_gain + el * 0.40;
                out_lr[1] = b_raw[1] * b_gain + er * 0.40;
                last_alo = 0.0; last_amid = 0.0; last_ahi = 0.0;
                last_blo = 1.0; last_bmid = 1.0; last_bhi = 1.0;
                phase_str = "⚡ DECK B DROP IN!";
            }
        }
        // ── TÉCNICA 7: REVERB WASH-OUT (Reverberación filtrada >320 Hz + dilución atmosférica → entrada B) ──
        else if (ttype == DjTransitionType::REVERB_WASH) {
            // 0..0.52: Deck A sube HPF suavemente y alimenta Reverb filtrada >320Hz; 0.45..1.0: Deck B entra limpio sobre la estela
            double send  = (u < 0.50) ? std::clamp((u - 0.06) / 0.38, 0.0, 0.92) : 0.0;
            double decay = (u < 0.86) ? (0.80 + 0.12 * std::min(1.0, u * 1.4)) : (0.92 * (1.0 - (u - 0.86) / 0.14));
            double a_dry = (u < 0.44) ? (1.0 - 0.25 * (u / 0.44)) : ((u < 0.56) ? (0.75 * (1.0 - (u - 0.44) / 0.12)) : 0.0);
            double rev_l = 0.0, rev_r = 0.0;
            dj_reverb_trans_.process_stereo(a_in[0], a_in[1], send, decay, out_rate_hz, rev_l, rev_r);

            double b_raw[2] = {0.0, 0.0};
            double b_vol = 0.0;
            if (u >= 0.46) {
                sample_deck_b_cubic(1.0, b_raw); // Entrada limpia en BPM nativo sobre la estela ambiental
                b_vol = (u < 0.58) ? std::sin(((u - 0.46) / 0.12) * kHalfPi) : 1.0;
                last_pitch = 1.0;
            }
            double rev_wet = (u < 0.86) ? (0.85 * std::min(1.0, u * 2.4)) : (0.85 * (1.0 - (u - 0.86) / 0.14));
            double a_hpf_fc = 35.0 * std::pow(20.0, std::clamp(u * 1.4, 0.0, 1.0));
            double af_l = dj_svf_a_.process(a_in[0], 0, a_hpf_fc, 0.9, out_rate_hz, true) * a_dry;
            double af_r = dj_svf_a_.process(a_in[1], 1, a_hpf_fc, 0.9, out_rate_hz, true) * a_dry;

            last_alo = std::max(0.0, a_dry * (1.0 - u * 1.6)); last_amid = std::max(a_dry, rev_wet * 0.6); last_ahi = std::max(a_dry, rev_wet);
            last_blo = b_vol; last_bmid = b_vol; last_bhi = b_vol;
            phase_str = (u < 0.46) ? "🌀 REVERB WASH-OUT (>320Hz)" : "✨ ESTELA AMBIENTAL → DECK B";

            out_lr[0] = af_l + rev_l * rev_wet + b_raw[0] * b_gain * b_vol;
            out_lr[1] = af_r + rev_r * rev_wet + b_raw[1] * b_gain * b_vol;
            peak_a_blk = std::max(peak_a_blk, std::max(std::abs(af_l + rev_l * rev_wet), std::abs(af_r + rev_r * rev_wet)));
            peak_b_blk = std::max(peak_b_blk, std::max(std::abs(b_raw[0] * b_gain * b_vol), std::abs(b_raw[1] * b_gain * b_vol)));
        }
        // ── TÉCNICA 8: BACKSPIN / SPINBACK (Giro veloz hacia atrás del vinilo + cola de eco + Drop en B) ──
        else if (ttype == DjTransitionType::BACKSPIN) {
            size_t spin_cap = std::min<size_t>(dj_loop_buf_.size() / 2, static_cast<size_t>(out_rate_hz * 3.5));
            if (u < 0.34 && dj_loop_write_ < spin_cap) {
                dj_loop_buf_[dj_loop_write_ * 2 + 0] = static_cast<float>(a_in[0]);
                dj_loop_buf_[dj_loop_write_ * 2 + 1] = static_cast<float>(a_in[1]);
                ++dj_loop_write_;
            }
            if (u < 0.34) {
                dj_loop_read_ = static_cast<double>(dj_loop_write_ > 2 ? dj_loop_write_ - 2 : 0);
                out_lr[0] = a_in[0]; out_lr[1] = a_in[1];
                last_alo = 1.0; last_amid = 1.0; last_ahi = 1.0;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
                phase_str = "PREPARANDO SPINBACK";
                peak_a_blk = std::max(peak_a_blk, std::max(std::abs(a_in[0]), std::abs(a_in[1])));
            } else if (u < 0.58) {
                double st_u = (u - 0.34) / 0.24; // 0..1
                // Giro hacia atrás acelerando rápidamente (-1.8x -> -4.4x) y desvaneciéndose al final
                double rev_speed = 1.8 + 2.6 * st_u;
                double fade = (st_u > 0.72) ? (1.0 - (st_u - 0.72) / 0.28) : 1.0;
                if (dj_loop_read_ < 1.0 && dj_loop_write_ > 4) dj_loop_read_ = static_cast<double>(dj_loop_write_ - 2);
                size_t idx = std::min<size_t>(static_cast<size_t>(dj_loop_read_), dj_loop_write_ > 2 ? dj_loop_write_ - 2 : 0);
                double frac = dj_loop_read_ - static_cast<double>(idx);
                double sl = (dj_loop_buf_[idx * 2 + 0] * (1.0 - frac) + dj_loop_buf_[(idx + 1) * 2 + 0] * frac) * fade;
                double sr = (dj_loop_buf_[idx * 2 + 1] * (1.0 - frac) + dj_loop_buf_[(idx + 1) * 2 + 1] * frac) * fade;
                dj_loop_read_ -= rev_speed;
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(sl, sr, 0.55, 0.52, echo_delay_frames / 2, el, er);
                out_lr[0] = sl + el * 0.48;
                out_lr[1] = sr + er * 0.48;
                last_alo = fade * 0.5; last_amid = fade; last_ahi = fade;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
                phase_str = "⏪ SPINBACK REWIND!";
                peak_a_blk = std::max(peak_a_blk, std::max(std::abs(out_lr[0]), std::abs(out_lr[1])));
            } else {
                double b_raw[2];
                sample_deck_b_cubic(1.0, b_raw);
                last_pitch = 1.0;
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(0.0, 0.0, 0.0, 0.46, echo_delay_frames / 2, el, er);
                double tail = std::max(0.0, 1.0 - (u - 0.58) / 0.42);
                out_lr[0] = b_raw[0] * b_gain + el * 0.45 * tail;
                out_lr[1] = b_raw[1] * b_gain + er * 0.45 * tail;
                last_alo = 0.0; last_amid = 0.0; last_ahi = tail * 0.3;
                last_blo = 1.0; last_bmid = 1.0; last_bhi = 1.0;
                phase_str = "⚡ SPINBACK DROP → DECK B!";
                peak_b_blk = std::max(peak_b_blk, std::max(std::abs(b_raw[0] * b_gain), std::abs(b_raw[1] * b_gain)));
            }
        }
        // ── TÉCNICA 9: VOCAL MASHUP (Acapella/Voz extraída de B sobre el Ritmo/Instrumental de A -> Drop B!) ──
        else if (ttype == DjTransitionType::VOCAL_MASHUP) {
            double b_raw[2];
            sample_deck_b_cubic(pitch, b_raw);

            double a_voc[2], a_beat[2], b_voc[2], b_beat[2];
            dj_stem_trans_a_.split(a_in[0], a_in[1], out_rate_hz, a_voc[0], a_voc[1], a_beat[0], a_beat[1]);
            dj_stem_trans_b_.split(b_raw[0] * b_gain, b_raw[1] * b_gain, out_rate_hz, b_voc[0], b_voc[1], b_beat[0], b_beat[1]);

            double a_voc_g = 0.0, a_beat_g = 1.0, b_voc_g = 0.0, b_beat_g = 0.0;
            if (u < 0.50) {
                // Compases 1-8: Talla la voz de A y flota la VOZ/ACAPELLA de B sobre el ritmo de A con eco sutil!
                double t = u / 0.50;
                a_voc_g  = std::max(0.0, 1.0 - t * 2.2);
                a_beat_g = 1.0;
                b_voc_g  = std::sin(std::min(1.0, t * 1.35) * kHalfPi) * 1.12;
                b_beat_g = (t > 0.78) ? ((t - 0.78) / 0.22) * 0.28 : 0.0;
                phase_str = "🎤 MASHUP · VOZ B SOBRE RITMO A";
            } else if (u < 0.56) {
                // Compás 9, Tiempo 1: ¡DROP DEL RITMO COMPLETO DE B!
                double t = (u - 0.50) / 0.06;
                double sm = t * t * (3.0 - 2.0 * t);
                a_voc_g  = 0.0;
                a_beat_g = 1.0 - sm * 0.65;
                b_voc_g  = 1.12 - 0.12 * sm;
                b_beat_g = 0.28 + 0.72 * sm;
                phase_str = "⚡ DROP MASHUP → DECK B COMPLETO";
            } else {
                // Compases 9-16: Salida limpia del ritmo de A; B suena 100% completo
                double t = (u - 0.56) / 0.44;
                a_voc_g  = 0.0;
                a_beat_g = 0.35 * std::cos(t * kHalfPi);
                b_voc_g  = 1.0;
                b_beat_g = 1.0;
                phase_str = "SALIDA RITMO A · DECK B FULL";
            }

            double el = 0.0, er = 0.0;
            dj_echo_trans_.process_stereo(b_voc[0], b_voc[1], (u < 0.48 ? 0.32 : 0.0), 0.44, echo_delay_frames, el, er);

            double oa0 = a_voc[0] * a_voc_g + a_beat[0] * a_beat_g;
            double oa1 = a_voc[1] * a_voc_g + a_beat[1] * a_beat_g;
            double ob0 = b_voc[0] * b_voc_g + b_beat[0] * b_beat_g + el * 0.32;
            double ob1 = b_voc[1] * b_voc_g + b_beat[1] * b_beat_g + er * 0.32;
            out_lr[0] = oa0 + ob0;
            out_lr[1] = oa1 + ob1;
            peak_a_blk = std::max(peak_a_blk, std::max(std::abs(oa0), std::abs(oa1)));
            peak_b_blk = std::max(peak_b_blk, std::max(std::abs(ob0), std::abs(ob1)));
            last_alo = a_beat_g; last_amid = a_voc_g; last_ahi = a_beat_g * 0.85;
            last_blo = b_beat_g; last_bmid = std::min(1.0, b_voc_g); last_bhi = std::max(b_beat_g, b_voc_g * 0.7);
        }
        // ── TÉCNICA 10: BEAT SWAP (Stem Ritmo/Batería de B entra bajo la Voz/Melodía de A -> Relevo B!) ──
        else if (ttype == DjTransitionType::BEAT_SWAP) {
            double b_raw[2];
            sample_deck_b_cubic(pitch, b_raw);

            double a_voc[2], a_beat[2], b_voc[2], b_beat[2];
            dj_stem_trans_a_.split(a_in[0], a_in[1], out_rate_hz, a_voc[0], a_voc[1], a_beat[0], a_beat[1]);
            dj_stem_trans_b_.split(b_raw[0] * b_gain, b_raw[1] * b_gain, out_rate_hz, b_voc[0], b_voc[1], b_beat[0], b_beat[1]);

            double a_voc_g = 1.0, a_beat_g = 1.0, b_voc_g = 0.0, b_beat_g = 0.0;
            if (u < 0.46) {
                // Compases 1-8: El RITMO de B entra y reemplaza la batería de A mientras la VOZ de A sigue cantando!
                double t = u / 0.46;
                a_voc_g  = 1.08;
                a_beat_g = std::cos(t * kHalfPi);
                b_beat_g = std::sin(t * kHalfPi);
                b_voc_g  = 0.0;
                phase_str = "🥁 BEAT SWAP · RITMO B BAJO VOZ A";
            } else if (u < 0.54) {
                // Relevo de voces: la voz de A entra a cola de eco y entra la voz/melodía de B
                double t = (u - 0.46) / 0.08;
                double sm = t * t * (3.0 - 2.0 * t);
                a_voc_g  = 1.08 * (1.0 - sm * 0.70);
                a_beat_g = 0.0;
                b_beat_g = 1.0;
                b_voc_g  = sm;
                phase_str = "⚡ RELEVO VOCAL → DECK B FULL";
            } else {
                double t = (u - 0.54) / 0.46;
                a_voc_g  = 0.32 * std::cos(t * kHalfPi);
                a_beat_g = 0.0;
                b_beat_g = 1.0;
                b_voc_g  = 1.0;
                phase_str = "DECK B DOMINANDO LA SALA";
            }

            double el = 0.0, er = 0.0;
            dj_echo_trans_.process_stereo(a_voc[0], a_voc[1], (u >= 0.38 && u < 0.54 ? 0.58 : 0.0), 0.52, echo_delay_frames, el, er);

            double oa0 = a_voc[0] * a_voc_g + a_beat[0] * a_beat_g + el * 0.45;
            double oa1 = a_voc[1] * a_voc_g + a_beat[1] * a_beat_g + er * 0.45;
            double ob0 = b_voc[0] * b_voc_g + b_beat[0] * b_beat_g;
            double ob1 = b_voc[1] * b_voc_g + b_beat[1] * b_beat_g;
            out_lr[0] = oa0 + ob0;
            out_lr[1] = oa1 + ob1;
            peak_a_blk = std::max(peak_a_blk, std::max(std::abs(oa0), std::abs(oa1)));
            peak_b_blk = std::max(peak_b_blk, std::max(std::abs(ob0), std::abs(ob1)));
            last_alo = a_beat_g; last_amid = std::min(1.0, a_voc_g); last_ahi = std::max(a_beat_g, a_voc_g * 0.6);
            last_blo = b_beat_g; last_bmid = b_voc_g; last_bhi = b_beat_g;
        }
        // ── TÉCNICA 6: DROP CUT (Tensión 4 beats + Corte quirúrgico al Drop de Deck B) ──
        else {
            if (u < 0.50) {
                double t = u / 0.50;
                double hpf_fc = 35.0 * std::pow(60.0, t);
                double fl = dj_svf_a_.process(a_in[0], 0, hpf_fc, 1.6, out_rate_hz, true);
                double fr = dj_svf_a_.process(a_in[1], 1, hpf_fc, 1.6, out_rate_hz, true);
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(fl, fr, (t > 0.65 ? 0.70 : 0.0), 0.55, echo_delay_frames / 2, el, er);
                out_lr[0] = fl + el * 0.5;
                out_lr[1] = fr + er * 0.5;
                last_alo = 1.0 - t; last_amid = 1.0; last_ahi = 1.0;
                last_blo = 0.0; last_bmid = 0.0; last_bhi = 0.0;
                phase_str = "BUILD-UP → QUICK SLAM";
            } else {
                double b_raw[2];
                sample_deck_b_cubic(1.0, b_raw);
                last_pitch = 1.0;
                double el = 0.0, er = 0.0;
                dj_echo_trans_.process_stereo(0.0, 0.0, 0.0, 0.50, echo_delay_frames / 2, el, er);
                out_lr[0] = b_raw[0] * b_gain + el * 0.55;
                out_lr[1] = b_raw[1] * b_gain + er * 0.55;
                last_alo = 0.0; last_amid = 0.0; last_ahi = 0.0;
                last_blo = 1.0; last_bmid = 1.0; last_bhi = 1.0;
                phase_str = "⚡ SLAM CUT → DECK B!";
            }
        }

        // Soft peak limiter para cero saturación
        for (int c = 0; c < 2; ++c) {
            double mixed = out_lr[c];
            if (std::abs(mixed) > 0.92) {
                double sign = (mixed >= 0.0) ? 1.0 : -1.0;
                mixed = sign * (0.92 + 0.075 * std::tanh((std::abs(mixed) - 0.92) / 0.08));
            }
            buf_a[i * 2 + c] = clamp_s32(mixed * 2147483647.0);
        }

        ++dj_mix_frame_;
        if (dj_mix_frame_ >= dj_mix_total_frames_) {
            finished = true;
            for (uint32_t j = i + 1; j < frames; ++j) {
                size_t idx = static_cast<size_t>(dj_b_pos_);
                if (idx < b_total) {
                    buf_a[j * 2 + 0] = b_pcm[idx * 2 + 0];
                    buf_a[j * 2 + 1] = b_pcm[idx * 2 + 1];
                    dj_b_pos_ += sr_ratio;
                }
            }
            break;
        }
    }

    dj_crossfade_pos_.store(last_u, std::memory_order_release);
    dj_active_pitch_b_.store(last_pitch, std::memory_order_release);
    dj_bass_swapped_.store(last_u >= 0.48, std::memory_order_release);
    dj_a_eq_lo_.store(last_alo, std::memory_order_relaxed);
    dj_a_eq_mid_.store(last_amid, std::memory_order_relaxed);
    dj_a_eq_hi_.store(last_ahi, std::memory_order_relaxed);
    dj_b_eq_lo_.store(last_blo, std::memory_order_relaxed);
    dj_b_eq_mid_.store(last_bmid, std::memory_order_relaxed);
    dj_b_eq_hi_.store(last_bhi, std::memory_order_relaxed);
    // Actualizar vúmetros en vivo A/B durante la transición
    double fallback_pk = 0.0;
    for (uint32_t k = 0; k < frames; k += 8) {
        fallback_pk = std::max(fallback_pk, std::abs(buf_a[k * 2 + 0] / 2147483648.0));
    }
    double va = (peak_a_blk > 1e-4) ? peak_a_blk : (fallback_pk * std::max({last_alo, last_amid, last_ahi}));
    double vb = (peak_b_blk > 1e-4) ? peak_b_blk : (fallback_pk * std::max({last_blo, last_bmid, last_bhi}));
    dj_vu_a_.store(std::clamp(va, 0.0, 1.0), std::memory_order_relaxed);
    dj_vu_b_.store(std::clamp(vb, 0.0, 1.0), std::memory_order_relaxed);
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        dj_phase_label_ = phase_str;
    }

    if (finished || a_ended) {
        a_ended = false;
        complete_dj_swap_locked();
    }
}

void DesktopAudioEngine::apply_dj_live_fx_locked(int32_t* buf, uint32_t frames, uint32_t out_rate_hz) {
    if (!dj_mode_enabled_.load(std::memory_order_acquire) || out_rate_hz == 0) return;

    const bool is_mixing     = dj_mixing_.load(std::memory_order_acquire);
    // Medir vúmetro real de Deck A cuando no hay mezcla activa (para la cabina 2D y gain staging)
    if (!is_mixing && frames > 0) {
        double pk = 0.0;
        for (uint32_t k = 0; k < frames; k += 8) {
            double v = std::max(std::abs(buf[k * 2 + 0]), std::abs(buf[k * 2 + 1])) / 2147483648.0;
            if (v > pk) pk = v;
        }
        double prev_va = dj_vu_a_.load(std::memory_order_relaxed);
        double sm_va = (pk > prev_va) ? (prev_va * 0.35 + pk * 0.65) : (prev_va * 0.82 + pk * 0.18);
        dj_vu_a_.store(std::clamp(sm_va, 0.0, 1.0), std::memory_order_relaxed);
        dj_vu_b_.store(0.0, std::memory_order_relaxed);
    }
    const double manual_flt  = dj_live_filter_.load(std::memory_order_relaxed);
    const bool manual_echo   = dj_live_echo_.load(std::memory_order_relaxed);
    const int manual_loop    = is_mixing ? 0 : dj_live_loop_beats_.load(std::memory_order_relaxed);
    const bool manual_active = (std::abs(manual_flt) > 0.01 || manual_echo || manual_loop > 0);

    const double bpm = std::clamp(dj_deck_a_bpm_.load(std::memory_order_relaxed), 65.0, 190.0);
    const double beat_sec = 60.0 / bpm;

    double target_flt    = manual_flt;
    double echo_send     = manual_echo ? 0.58 : 0.0;
    double echo_fb       = 0.58;
    double echo_beats    = dj_live_echo_beats_.load(std::memory_order_relaxed);
    int loop_beats       = manual_loop;
    int auto_code        = 0;

    // ── AUTO-FX CHOREOGRAPHER (Efectos DJ automáticos sincronizados al Beatgrid) ──
    if (!is_mixing && !manual_active && dj_auto_fx_enabled_.load(std::memory_order_relaxed)) {
        const double pos        = position_sec_.load(std::memory_order_relaxed);
        const double phase      = dj_deck_a_phase_.load(std::memory_order_relaxed);
        const double drop_sec   = dj_deck_a_drop_sec_.load(std::memory_order_relaxed);
        const double chorus_sec = dj_deck_a_chorus_sec_.load(std::memory_order_relaxed);
        const int energy        = dj_deck_a_energy_.load(std::memory_order_relaxed);

        const double beats_since = (pos - phase) / beat_sec;
        const int beat_idx       = static_cast<int>(std::floor(beats_since));
        const double beat_frac   = beats_since - std::floor(beats_since);

        // 1) Pre-Drop Build-Up (4 beats antes del Drop real de la canción!)
        double dist_drop_b = (drop_sec >= 8.0) ? ((drop_sec - pos) / beat_sec) : -99.0;
        double dist_ch_b   = (chorus_sec > drop_sec + 12.0) ? ((chorus_sec - pos) / beat_sec) : -99.0;

        if (dist_drop_b > 0.05 && dist_drop_b <= 4.0) {
            double t = (4.0 - dist_drop_b) / 4.0;
            target_flt = 0.44 * t;
            if (dist_drop_b <= 1.5) {
                echo_send = 0.54;
                echo_beats = 0.50;
                dj_auto_echo_beats_ = 0.50;
                dj_auto_echo_tail_ = 2.0;
            }
            auto_code = 1;
        }
        // 2) Pre-Coro Sweep (4 beats antes del pico / coro principal)
        else if (dist_ch_b > 0.05 && dist_ch_b <= 4.0) {
            double t = (4.0 - dist_ch_b) / 4.0;
            target_flt = 0.36 * t;
            if (dist_ch_b <= 1.0) {
                echo_send = 0.46;
                echo_beats = 0.75;
                dj_auto_echo_beats_ = 0.75;
                dj_auto_echo_tail_ = 1.8;
            }
            auto_code = 6;
        }
        // 3) Trucos orgánicos de frase cada 32 beats (en los 4 beats de cierre: 28..31)
        else if (pos >= 12.0 && beat_idx >= 28) {
            int phrase_num = beat_idx / 32;
            int in_phrase  = beat_idx % 32;
            if (in_phrase >= 28) {
                int trick = phrase_num % 4;
                double p = (static_cast<double>(in_phrase - 28) + beat_frac) / 4.0; // 0..1
                if (trick == 0) {
                    // Dub Echo Stab 3/4 beat en los últimos 2 beats de la frase
                    if (in_phrase >= 30) {
                        echo_send = 0.58;
                        echo_beats = 0.75;
                        dj_auto_echo_beats_ = 0.75;
                        dj_auto_echo_tail_ = 2.3;
                        auto_code = 2;
                    }
                } else if (trick == 1) {
                    // Warm Resonant LPF Dip y apertura limpia al Beat 1
                    target_flt = -0.48 * std::sin(std::clamp(p, 0.0, 1.0) * 3.14159265358979);
                    auto_code = 3;
                } else if (trick == 2) {
                    // HPF Phrase Riser ascendente con toque de eco al final
                    target_flt = 0.45 * (p * p);
                    if (in_phrase == 31) {
                        echo_send = 0.45;
                        echo_beats = 0.50;
                        dj_auto_echo_beats_ = 0.50;
                        dj_auto_echo_tail_ = 1.8;
                    }
                    auto_code = 4;
                } else {
                    // 1-Beat Stutter Fill (energía >= 5) o Dub Echo suave (chill)
                    if (energy >= 5 && in_phrase >= 30) {
                        loop_beats = 1;
                        if (in_phrase == 31) target_flt = 0.25;
                        auto_code = 5;
                    } else if (in_phrase >= 30) {
                        echo_send = 0.50;
                        echo_beats = 0.75;
                        dj_auto_echo_beats_ = 0.75;
                        dj_auto_echo_tail_ = 2.0;
                        auto_code = 2;
                    }
                }
            }
        }
    } else {
        if (is_mixing) dj_auto_echo_tail_ = 0.0;
    }

    dj_auto_fx_code_.store(auto_code, std::memory_order_relaxed);

    const double block_sec = static_cast<double>(frames) / static_cast<double>(out_rate_hz);
    const bool echo_tail_active = (!manual_echo && echo_send <= 0.0 && dj_auto_echo_tail_ > 0.005);
    if (echo_tail_active) {
        echo_beats = dj_auto_echo_beats_;
        echo_fb = 0.50;
        dj_auto_echo_tail_ = std::max(0.0, dj_auto_echo_tail_ - block_sec);
    }

    const int stem_mode = is_mixing ? 0 : dj_stem_layer_mode_.load(std::memory_order_relaxed);
    const bool stem_layer_active = (!is_mixing && dj_stem_c_.ready && (stem_mode > 0 || dj_stem_c_.env > 0.002));

    // Si todos los FX (manual + auto + cola + Deck C Stem Layer) están en reposo, bypass 0% CPU
    if (std::abs(target_flt) < 0.01 && std::abs(dj_live_filter_sm_) < 0.005 &&
        echo_send <= 0.0 && !echo_tail_active && loop_beats == 0 && dj_prev_live_loop_ == 0 && !stem_layer_active) {
        return;
    }

    const size_t echo_d = static_cast<size_t>(beat_sec * echo_beats * out_rate_hz);

    // Gestión de Beat Loop (manual 4/2/1 beats o Auto Stutter 1 beat)
    if (loop_beats > 0 && dj_prev_live_loop_ == 0) {
        dj_loop_cap_frames_ = std::clamp<size_t>(static_cast<size_t>(beat_sec * loop_beats * out_rate_hz), 4096, 760000);
        dj_loop_write_ = 0;
        dj_loop_read_ = 0.0;
        dj_loop_captured_ = false;
    } else if (loop_beats > 0 && loop_beats != dj_prev_live_loop_ && dj_loop_captured_) {
        dj_loop_cap_frames_ = std::clamp<size_t>(static_cast<size_t>(beat_sec * loop_beats * out_rate_hz), 2048, dj_loop_write_);
    } else if (loop_beats == 0 && dj_prev_live_loop_ != 0) {
        dj_loop_captured_ = false;
        dj_loop_write_ = 0;
    }
    dj_prev_live_loop_ = loop_beats;

    const double flt_coeff = (std::abs(target_flt) < 0.01) ? 0.0055 : 0.0025;
    const double echo_wet  = (echo_send > 0.0) ? 0.72 : (0.62 * std::clamp(dj_auto_echo_tail_ / 1.5, 0.0, 1.0));

    for (uint32_t i = 0; i < frames; ++i) {
        double l = buf[i * 2 + 0] / 2147483648.0;
        double r = buf[i * 2 + 1] / 2147483648.0;

        // 0. DECK C: Capa viva de Stems (Vocal Teaser o Rhythm Layer de la otra canción sobre Deck A!)
        if (stem_layer_active) {
            const double tgt_env = (stem_mode > 0) ? 1.0 : 0.0;
            const double env_step = 1.0 / (0.28 * std::max(8000.0, double(out_rate_hz)));
            dj_stem_c_.env += (tgt_env > dj_stem_c_.env ? env_step : -env_step);
            dj_stem_c_.env = std::clamp(dj_stem_c_.env, 0.0, 1.0);

            if (dj_stem_c_.env > 0.001) {
                const bool is_voc = (stem_mode == 1) || (stem_mode == 0 && dj_stem_c_.vocal_frames > 512);
                const auto& spcm = is_voc ? dj_stem_c_.vocal_pcm : dj_stem_c_.rhythm_pcm;
                const size_t sfr = is_voc ? dj_stem_c_.vocal_frames : dj_stem_c_.rhythm_frames;
                const uint32_t ssr = is_voc ? dj_stem_c_.vocal_rate : dj_stem_c_.rhythm_rate;
                if (sfr > 512 && ssr > 0) {
                    // Longitud de loop exacta cuantizada a 8 beats (Vocal) o 4 beats (Ritmo) en samples de origen
                    double loop_beats_c = is_voc ? 8.0 : 4.0;
                    size_t loop_len = std::clamp<size_t>(
                        static_cast<size_t>((60.0 / dj_stem_c_.bpm_a) * loop_beats_c * ssr / dj_stem_c_.pitch_ratio),
                        std::min<size_t>(sfr - 2, ssr), sfr - 2
                    );
                    if (dj_stem_c_.pos >= static_cast<double>(loop_len)) dj_stem_c_.pos = std::fmod(dj_stem_c_.pos, static_cast<double>(loop_len));
                    size_t idx = static_cast<size_t>(dj_stem_c_.pos);
                    double frac = dj_stem_c_.pos - static_cast<double>(idx);
                    size_t idx2 = (idx + 1 < loop_len) ? (idx + 1) : 0;
                    double cl = (spcm[idx * 2 + 0] * (1.0 - frac) + spcm[idx2 * 2 + 0] * frac) / 2147483648.0;
                    double cr = (spcm[idx * 2 + 1] * (1.0 - frac) + spcm[idx2 * 2 + 1] * frac) / 2147483648.0;
                    dj_stem_c_.pos += dj_stem_c_.pitch_ratio * (double(ssr) / double(out_rate_hz));

                    // Micro-crossfade de borde de loop (12 ms) para 0 clics al repetir
                    double edge_env = 1.0;
                    double edge_len = std::min(double(loop_len) * 0.08, ssr * 0.015);
                    if (dj_stem_c_.pos < edge_len) edge_env = dj_stem_c_.pos / std::max(1.0, edge_len);
                    else if (double(loop_len) - dj_stem_c_.pos < edge_len) edge_env = (double(loop_len) - dj_stem_c_.pos) / std::max(1.0, edge_len);

                    double cv[2], cb[2], av[2], ab[2];
                    dj_stem_c_.stem_c.split(cl * edge_env, cr * edge_env, out_rate_hz, cv[0], cv[1], cb[0], cb[1]);
                    dj_stem_c_.stem_a.split(l, r, out_rate_hz, av[0], av[1], ab[0], ab[1]);

                    double e = dj_stem_c_.env;
                    if (stem_mode == 1) {
                        // VOCAL TEASER: atenúa suavemente la voz de A y flota la voz extraída de B arriba!
                        l = ab[0] + av[0] * (1.0 - 0.55 * e) + cv[0] * (0.95 * e);
                        r = ab[1] + av[1] * (1.0 - 0.55 * e) + cv[1] * (0.95 * e);
                    } else if (stem_mode == 2) {
                        // RHYTHM LAYER: reemplaza parcialmente el pulso de A con el ritmo/batería de B bajo la voz de A!
                        l = av[0] + ab[0] * (1.0 - 0.58 * e) + cb[0] * (0.88 * e);
                        r = av[1] + ab[1] * (1.0 - 0.58 * e) + cb[1] * (0.88 * e);
                    }
                    dj_vu_b_.store(std::clamp(e * 0.72, 0.0, 1.0), std::memory_order_relaxed);
                }
            }
        }

        // 1. Live / Auto Beat Loop
        if (loop_beats > 0 && !dj_loop_buf_.empty()) {
            if (!dj_loop_captured_) {
                if (dj_loop_write_ < dj_loop_cap_frames_) {
                    dj_loop_buf_[dj_loop_write_ * 2 + 0] = static_cast<float>(l);
                    dj_loop_buf_[dj_loop_write_ * 2 + 1] = static_cast<float>(r);
                    ++dj_loop_write_;
                    if (dj_loop_write_ >= dj_loop_cap_frames_) {
                        dj_loop_captured_ = true;
                        dj_loop_read_ = 0.0;
                    }
                }
            } else if (dj_loop_cap_frames_ >= 512) {
                size_t ri = static_cast<size_t>(dj_loop_read_) % dj_loop_cap_frames_;
                l = dj_loop_buf_[ri * 2 + 0];
                r = dj_loop_buf_[ri * 2 + 1];
                dj_loop_read_ += 1.0;
                if (dj_loop_read_ >= static_cast<double>(dj_loop_cap_frames_)) dj_loop_read_ -= static_cast<double>(dj_loop_cap_frames_);
            }
        }

        // 2. Pioneer Color FX Resonant Filter (-1 = LPF 180Hz..18kHz, +1 = HPF 30Hz..6.5kHz)
        dj_live_filter_sm_ += flt_coeff * (target_flt - dj_live_filter_sm_);
        if (dj_live_filter_sm_ > 0.015) {
            double fc = 30.0 * std::pow(220.0, dj_live_filter_sm_);
            l = dj_svf_master_.process(l, 0, fc, 1.75, out_rate_hz, true);
            r = dj_svf_master_.process(r, 1, fc, 1.75, out_rate_hz, true);
        } else if (dj_live_filter_sm_ < -0.015) {
            double amt = -dj_live_filter_sm_;
            double fc = 18000.0 * std::pow(180.0 / 18000.0, amt);
            l = dj_svf_master_.process(l, 0, fc, 1.75, out_rate_hz, false);
            r = dj_svf_master_.process(r, 1, fc, 1.75, out_rate_hz, false);
        }

        // 3. Beat-Synced Dub Echo (Manual o Auto-FX + Cola suave)
        if (echo_send > 0.0 || echo_tail_active) {
            double el = 0.0, er = 0.0;
            dj_echo_live_.process_stereo(l, r, echo_send, echo_fb, echo_d, el, er);
            l += el * echo_wet;
            r += er * echo_wet;
        }

        if (std::abs(l) > 0.94) l = (l >= 0 ? 1.0 : -1.0) * (0.94 + 0.055 * std::tanh((std::abs(l) - 0.94) / 0.06));
        if (std::abs(r) > 0.94) r = (r >= 0 ? 1.0 : -1.0) * (0.94 + 0.055 * std::tanh((std::abs(r) - 0.94) / 0.06));
        buf[i * 2 + 0] = clamp_s32(l * 2147483647.0);
        buf[i * 2 + 1] = clamp_s32(r * 2147483647.0);
    }
}

void DesktopAudioEngine::render_dj_epic_intro_locked(int32_t* buf, uint32_t frames, uint32_t out_rate_hz) {
    if (out_rate_hz == 0) out_rate_hz = 44100;
    const double sr = static_cast<double>(out_rate_hz);
    if (dj_intro_.total_frames == 0) {
        dj_intro_.total_frames = std::max<uint64_t>(out_rate_hz * 3, static_cast<uint64_t>(dj_intro_.dur_sec * sr));
    }
    const double beat_sec = 60.0 / std::clamp(dj_intro_.bpm, 68.0, 178.0);
    const double sr_ratio = (dj_intro_.hook_rate > 0) ? (double(dj_intro_.hook_rate) / sr) : 1.0;
    const size_t echo_d = static_cast<size_t>(beat_sec * 0.75 * sr);
    constexpr double kTwoPi = 6.2831853071795865;
    double pk_blk = 0.0;
    int phase_code = dj_intro_.soft_mode ? 4 : 1;

    for (uint32_t i = 0; i < frames; ++i) {
        if (dj_intro_.frame_idx >= dj_intro_.total_frames || dj_intro_.total_frames == 0) {
            // Fin exacto de la Intro Épica -> próximo bloque entra directo al Drop de Pista 1 (0.00ms)!
            for (uint32_t j = i; j < frames; ++j) { buf[j * 2 + 0] = 0; buf[j * 2 + 1] = 0; }
            dj_intro_active_.store(false, std::memory_order_release);
            dj_intro_progress_.store(1.0, std::memory_order_release);
            dj_intro_phase_code_.store(0, std::memory_order_release);
            return;
        }
        double u = static_cast<double>(dj_intro_.frame_idx) / static_cast<double>(dj_intro_.total_frames);
        double beat_now = (static_cast<double>(dj_intro_.frame_idx) / sr) / beat_sec;

        // 1. Pad cinematográfico armónico afinado a la clave exacta de la Pista 1 (raíz + quinta + octava)
        double f1 = dj_intro_.root_hz;
        double f2 = f1 * 1.498307; // quinta justa
        double f3 = f1 * 2.0;      // octava
        dj_intro_.ph1 = std::fmod(dj_intro_.ph1 + kTwoPi * f1 / sr, kTwoPi);
        dj_intro_.ph2 = std::fmod(dj_intro_.ph2 + kTwoPi * f2 / sr, kTwoPi);
        dj_intro_.ph3 = std::fmod(dj_intro_.ph3 + kTwoPi * f3 / sr, kTwoPi);

        double pad_env = std::sin(std::clamp(u / 0.88, 0.0, 1.0) * 3.14159265358979);
        if (u > 0.88) pad_env *= std::max(0.0, 1.0 - (u - 0.88) / 0.12);
        double sub_l = (0.55 * std::sin(dj_intro_.ph1) + 0.28 * std::sin(dj_intro_.ph2 + 0.3) + 0.17 * std::sin(dj_intro_.ph3)) * pad_env * 0.26;
        double sub_r = (0.55 * std::sin(dj_intro_.ph1 + 0.15) + 0.28 * std::sin(dj_intro_.ph2 - 0.3) + 0.17 * std::sin(dj_intro_.ph3 + 0.4)) * pad_env * 0.26;

        // 2. Teaser del Hook/Voz de la propia Pista 1 con loop progresivo (4b -> 2b -> 1b -> 1/2b) y Reverb/Echo!
        double hk_l = 0.0, hk_r = 0.0;
        if (dj_intro_.hook_frames > 1024) {
            double loop_b = 4.0;
            if (!dj_intro_.soft_mode) {
                if (u >= 0.72)      loop_b = 0.5;
                else if (u >= 0.56) loop_b = 1.0;
                else if (u >= 0.38) loop_b = 2.0;
            }
            size_t loop_len = std::clamp<size_t>(
                static_cast<size_t>(loop_b * beat_sec * dj_intro_.hook_rate),
                512, dj_intro_.hook_frames - 2
            );
            if (dj_intro_.hook_pos >= static_cast<double>(loop_len)) dj_intro_.hook_pos = std::fmod(dj_intro_.hook_pos, static_cast<double>(loop_len));
            size_t idx = static_cast<size_t>(dj_intro_.hook_pos);
            double frac = dj_intro_.hook_pos - static_cast<double>(idx);
            size_t idx2 = (idx + 1 < loop_len) ? (idx + 1) : 0;
            double rl = (dj_intro_.hook_pcm[idx * 2 + 0] * (1.0 - frac) + dj_intro_.hook_pcm[idx2 * 2 + 0] * frac) / 2147483648.0;
            double rr = (dj_intro_.hook_pcm[idx * 2 + 1] * (1.0 - frac) + dj_intro_.hook_pcm[idx2 * 2 + 1] * frac) / 2147483648.0;
            dj_intro_.hook_pos += sr_ratio;

            double vl, vr, bl, br;
            dj_intro_.stem.split(rl, rr, out_rate_hz, vl, vr, bl, br);
            // Extraer principalmente la voz/melodía del hook para el tease épico
            double h_in_l = vl * 0.85 + rl * 0.28;
            double h_in_r = vr * 0.85 + rr * 0.28;

            if (dj_intro_.soft_mode) {
                // Warm-Up / Chill: apertura cálida LPF (380 Hz -> 14 kHz)
                double fc = 380.0 * std::pow(36.0, std::clamp(u, 0.0, 1.0));
                hk_l = dj_intro_.svf_hook.process(h_in_l, 0, fc, 1.1, out_rate_hz, false) * std::min(1.0, u * 2.2) * 0.72;
                hk_r = dj_intro_.svf_hook.process(h_in_r, 1, fc, 1.1, out_rate_hz, false) * std::min(1.0, u * 2.2) * 0.72;
                phase_code = 4;
            } else {
                // Festival / Club: 0..0.38 LPF reveal -> 0.38..0.88 HPF tension sweep + loop roll -> 0.88..1.0 respiro dramático!
                if (u < 0.38) {
                    double t = u / 0.38;
                    double fc = 480.0 * std::pow(18.0, t);
                    hk_l = dj_intro_.svf_hook.process(h_in_l, 0, fc, 1.25, out_rate_hz, false) * (0.35 + 0.55 * t);
                    hk_r = dj_intro_.svf_hook.process(h_in_r, 1, fc, 1.25, out_rate_hz, false) * (0.35 + 0.55 * t);
                    phase_code = 1;
                } else if (u < 0.88) {
                    double t = (u - 0.38) / 0.50;
                    double fc = 120.0 * std::pow(24.0, t);
                    hk_l = dj_intro_.svf_hook.process(h_in_l, 0, fc, 1.65, out_rate_hz, true) * 0.85;
                    hk_r = dj_intro_.svf_hook.process(h_in_r, 1, fc, 1.65, out_rate_hz, true) * 0.85;
                    phase_code = 2;
                } else {
                    // Respiro dramático de 1–2 beats con cola de reverb/eco antes del DROP!
                    hk_l = 0.0; hk_r = 0.0;
                    phase_code = 3;
                }
            }
        }

        // 3. White-Noise Filter Riser + Snare Roll 909 al BPM exacto (solo en modo Club/Festival)
        double fx_l = 0.0, fx_r = 0.0;
        if (!dj_intro_.soft_mode && u >= 0.34 && u < 0.89) {
            double rt = (u - 0.34) / 0.55; // 0..1
            dj_intro_.rng_state = dj_intro_.rng_state * 1664525u + 1013904223u;
            double white = (static_cast<double>(dj_intro_.rng_state) / 2147483648.0) - 1.0;

            // Noise sweep ascendente resonante (280 Hz -> 9500 Hz)
            double nfc = 280.0 * std::pow(34.0, rt * rt);
            double ns = dj_intro_.svf_noise.process(white, 0, nfc, 2.2, out_rate_hz, false) * (rt * rt) * 0.24;

            // Snare Roll acelerado: 1/4 -> 1/8 -> 1/16 beats sincronizado al tempo
            double subdiv = (rt > 0.72) ? 4.0 : ((rt > 0.38) ? 2.0 : 1.0);
            double bf = std::fmod(beat_now * subdiv, 1.0);
            double sn_env = std::exp(-bf * 14.0) * (0.28 + 0.55 * rt);
            double sn_body = std::sin(bf * kTwoPi * 3.5) * 0.35 + white * 0.65;
            double sn = sn_body * sn_env * 0.26;
            fx_l = ns + sn;
            fx_r = ns * 0.92 + sn;
        }

        // 4. Reverb Wash (>320 Hz) + Stereo Dub Echo envolvente
        double rev_l = 0.0, rev_r = 0.0;
        dj_reverb_trans_.process_stereo(hk_l + fx_l * 0.4, hk_r + fx_r * 0.4, (u < 0.88 ? 0.65 : 0.0), 0.88, out_rate_hz, rev_l, rev_r);
        double el = 0.0, er = 0.0;
        dj_echo_live_.process_stereo(hk_l, hk_r, (u >= 0.20 && u < 0.88 ? 0.48 : 0.0), 0.56, echo_d, el, er);

        double out_l = sub_l + hk_l * 0.72 + fx_l + rev_l * 0.58 + el * 0.38;
        double out_r = sub_r + hk_r * 0.72 + fx_r + rev_r * 0.58 + er * 0.38;

        if (std::abs(out_l) > 0.92) out_l = (out_l >= 0 ? 1.0 : -1.0) * (0.92 + 0.075 * std::tanh((std::abs(out_l) - 0.92) / 0.08));
        if (std::abs(out_r) > 0.92) out_r = (out_r >= 0 ? 1.0 : -1.0) * (0.92 + 0.075 * std::tanh((std::abs(out_r) - 0.92) / 0.08));
        pk_blk = std::max(pk_blk, std::max(std::abs(out_l), std::abs(out_r)));

        buf[i * 2 + 0] = clamp_s32(out_l * 2147483647.0);
        buf[i * 2 + 1] = clamp_s32(out_r * 2147483647.0);
        ++dj_intro_.frame_idx;
    }

    double prog = dj_intro_.total_frames > 0
        ? std::clamp(double(dj_intro_.frame_idx) / double(dj_intro_.total_frames), 0.0, 1.0) : 1.0;
    dj_intro_progress_.store(prog, std::memory_order_release);
    dj_intro_phase_code_.store(phase_code, std::memory_order_relaxed);
    dj_vu_a_.store(std::clamp(pk_blk, 0.0, 1.0), std::memory_order_relaxed);
    dj_vu_b_.store(std::clamp(pk_blk * 0.5, 0.0, 1.0), std::memory_order_relaxed);
}

bool DesktopAudioEngine::open_decoder_locked(const std::string& utf8_path, int sacd_track_index, OpenMeta& out_meta, std::string& err) {
    close_decoder_locked();
    std::string ext = get_lower_ext(utf8_path);
    // path helper via win_posix_compat.h

    if (ext == "dsf" || ext == "dff" || ext == "iso") {
        int fd = hifi_open_rdonly_utf8(utf8_path);
        if (fd < 0) { err = "Cannot open file"; return false; }
        opened_fd_ = fd;

        if (ext == "dsf") {
            auto r = std::make_unique<hifi::dsd::DsfReader>();
            if (!r->open(fd)) { err = "Invalid DSF file"; close_decoder_locked(); return false; }
            dsd_reader_ = std::move(r);
        } else if (ext == "dff") {
            auto r = std::make_unique<hifi::dsd::DffReader>();
            if (!r->open(fd)) { err = "Invalid DFF file"; close_decoder_locked(); return false; }
            dsd_reader_ = std::move(r);
        } else {
            auto r = std::make_unique<hifi::dsd::SacdIsoReader>();
            if (!r->open(fd)) { err = "Invalid SACD ISO image"; close_decoder_locked(); return false; }
            if (sacd_track_index > 0) r->select_track(sacd_track_index);
            sacd_reader_raw_ = r.get();
            cached_sacd_json_ = sacd_reader_raw_->album_metadata().to_json(sacd_reader_raw_->active_track_index());
            dsd_reader_ = std::move(r);
        }

        const auto& info = dsd_reader_->track_info();
        source_kind_     = SourceKind::DSD;
        dsd_rate_hz_     = info.dsd_sample_rate;
        source_rate_hz_  = info.dop_pcm_rate();
        source_bits_     = 1;
        source_channels_ = static_cast<uint16_t>(info.channels);
        duration_sec_    = info.duration_seconds();
        dop_packer_.reset();
        dsd_fir_.reset();
        dsd_lpf_[0].reset();
        dsd_lpf_[1].reset();

        out_meta.is_dsd       = true;
        out_meta.dsd_rate_hz  = dsd_rate_hz_;
        out_meta.source_rate  = source_rate_hz_;
        out_meta.source_bits  = 24;
        out_meta.channels     = source_channels_;
        out_meta.duration     = duration_sec_;
        out_meta.format_label = info.dsd_label() + " (" + info.container_name() + ")";
        return true;
    }

    if (ext == "flac") {
        drflac* flac = hifi_open_flac_utf8(utf8_path);
        if (!flac) { err = "Failed to open FLAC file"; return false; }
        flac_handle_     = flac;
        source_kind_     = SourceKind::FLAC;
        source_rate_hz_  = flac->sampleRate;
        source_bits_     = static_cast<uint16_t>(flac->bitsPerSample);
        source_channels_ = static_cast<uint16_t>(flac->channels);
        duration_sec_    = (flac->sampleRate > 0)
            ? static_cast<double>(flac->totalPCMFrameCount) / static_cast<double>(flac->sampleRate) : 0.0;

        out_meta.is_dsd       = false;
        out_meta.source_rate  = source_rate_hz_;
        out_meta.source_bits  = source_bits_;
        out_meta.channels     = source_channels_;
        out_meta.duration     = duration_sec_;
        out_meta.format_label = "FLAC " + std::to_string(source_bits_) + "-bit / " +
                                std::to_string(source_rate_hz_ / 1000) +
                                ((source_rate_hz_ % 1000) ? "." + std::to_string((source_rate_hz_ % 1000) / 100) : "") + " kHz";
        return true;
    }

    if (ext == "wav") {
        FILE* fp = hifi_fopen_utf8(utf8_path, "rb");
        if (!fp) { err = "Failed to open WAV file"; return false; }
        uint8_t riff[12]{};
        if (std::fread(riff, 1, 12, fp) != 12 || std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
            std::fclose(fp); err = "Invalid WAV header"; return false;
        }
        bool got_fmt = false, got_data = false;
        while (!got_data) {
            uint8_t hdr[8]{};
            if (std::fread(hdr, 1, 8, fp) != 8) break;
            uint32_t sz = rd_le32(hdr + 4);
            if (std::memcmp(hdr, "fmt ", 4) == 0 && sz >= 16) {
                std::vector<uint8_t> fb(sz);
                if (std::fread(fb.data(), 1, sz, fp) != sz) break;
                wav_.audio_format = rd_le16(fb.data());
                wav_.channels     = rd_le16(fb.data() + 2);
                wav_.sample_rate  = rd_le32(fb.data() + 4);
                wav_.bits         = rd_le16(fb.data() + 14);
                if (wav_.audio_format == 0xFFFE && sz >= 40) wav_.audio_format = rd_le16(fb.data() + 24);
                got_fmt = true;
                if (sz & 1) _fseeki64(fp, 1, SEEK_CUR);
            } else if (std::memcmp(hdr, "data", 4) == 0) {
                wav_.data_offset = static_cast<uint64_t>(_ftelli64(fp));
                wav_.data_bytes  = sz;
                got_data = true;
            } else {
                _fseeki64(fp, static_cast<int64_t>(sz) + (sz & 1), SEEK_CUR);
            }
        }
        if (!got_fmt || !got_data || wav_.channels == 0 || wav_.sample_rate == 0) {
            std::fclose(fp); err = "Unsupported WAV"; return false;
        }
        wav_.fp = fp;
        wav_.cursor_frame = 0;
        uint32_t fbytes = wav_.channels * (wav_.bits / 8);
        wav_.total_frames = fbytes > 0 ? wav_.data_bytes / fbytes : 0;

        source_kind_     = SourceKind::WAV;
        source_rate_hz_  = wav_.sample_rate;
        source_bits_     = wav_.bits;
        source_channels_ = wav_.channels;
        duration_sec_    = static_cast<double>(wav_.total_frames) / static_cast<double>(wav_.sample_rate);

        out_meta.is_dsd       = false;
        out_meta.source_rate  = source_rate_hz_;
        out_meta.source_bits  = source_bits_;
        out_meta.channels     = source_channels_;
        out_meta.duration     = duration_sec_;
        out_meta.format_label = "WAV " + std::to_string(source_bits_) + "-bit / " + std::to_string(source_rate_hz_ / 1000) + " kHz";
        return true;
    }

    uint32_t mf_rate = 44100;
    uint16_t mf_ch   = 2;
    double   mf_dur  = 0.0;
    if (!open_mf_reader(utf8_path, mf_.reader, mf_rate, mf_ch, mf_dur, err)) {
        return false;
    }
    mf_.sample_rate   = mf_rate;
    mf_.channels      = mf_ch;
    mf_.duration_sec  = mf_dur;
    mf_.played_frames = 0;
    mf_.eof           = false;

    source_kind_     = SourceKind::MEDIA_FOUNDATION;
    source_rate_hz_  = mf_rate;
    source_bits_     = 24;
    source_channels_ = mf_ch;
    duration_sec_    = mf_dur;

    std::string ext_up = ext;
    for (char& c : ext_up) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    out_meta.is_dsd       = false;
    out_meta.source_rate  = mf_rate;
    out_meta.source_bits  = 24;
    out_meta.channels     = mf_ch;
    out_meta.duration     = mf_dur;
    out_meta.format_label = ext_up + " / " + std::to_string(mf_rate / 1000) + " kHz";
    return true;
}

bool DesktopAudioEngine::start_output_unlocked(const OpenMeta& meta, std::string& err) {
    // IMPORTANTE: decoder_mutex_ NO está tomado aquí (cero deadlocks)
    active_is_dsd_.store(meta.is_dsd, std::memory_order_release);
    active_is_dop_.store(false, std::memory_order_release);
    active_is_native_dsd_.store(false, std::memory_order_release);
    active_pcm_to_dsd_.store(false, std::memory_order_release);
    active_sdm_dsd_rate_.store(0, std::memory_order_release);
    sdm_.reset();
    active_is_exclusive_.store(false, std::memory_order_release);
    active_is_bit_perfect_.store(false, std::memory_order_release);
    use_hw_endpoint_vol_.store(false, std::memory_order_release);

    const bool dj_on = dj_mode_enabled_.load(std::memory_order_acquire);
    const int sdm_mode = (!meta.is_dsd && !dj_on && !dsd_pcm_forced_.load(std::memory_order_acquire))
        ? pcm_to_dsd_mode_.load(std::memory_order_acquire) : 0;
    const uint32_t sdm_dsd_rate = (sdm_mode == 1) ? 2822400u : ((sdm_mode == 2) ? 5644800u : ((sdm_mode == 3) ? 11289600u : 0u));
    const char* sdm_tag = (sdm_mode == 1) ? "DSD64" : ((sdm_mode == 2) ? "DSD128" : "DSD256");

    bool want_asio = (selected_mode_ == OutputMode::ASIO_NATIVE) ||
                     (selected_device_id_.rfind("asio:", 0) == 0);
    bool force_pcm = dsd_pcm_forced_.load(std::memory_order_acquire) || dj_on;

    auto looks_non_dsd_device = [](const std::string& name) -> bool {
        std::string lo = name;
        for (char& c : lo) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        return lo.find("realtek") != std::string::npos ||
               lo.find("bluetooth") != std::string::npos ||
               lo.find("airpods") != std::string::npos ||
               lo.find("hands-free") != std::string::npos ||
               lo.find("headset") != std::string::npos ||
               lo.find("nvidia") != std::string::npos ||
               lo.find("amd high definition") != std::string::npos ||
               lo.find("intel") != std::string::npos ||
               lo.find("hdmi") != std::string::npos ||
               lo.find("display audio") != std::string::npos ||
               lo.find("speakers (high definition") != std::string::npos ||
               lo.find("altavoces (realtek") != std::string::npos;
    };

    if (want_asio) {
        auto asio_cb = [this](void* const* bufs, uint32_t frames, const AsioStreamFormat& fmt) {
            return render_asio(bufs, frames, fmt);
        };
        std::string asio_err;
        bool asio_ok = false;

        if (meta.is_dsd && !force_pcm) {
            // 1) Intentar ASIO Native DSD primero
            asio_ok = asio_.start(selected_device_id_, meta.dsd_rate_hz, true, asio_cb, asio_err);
            // 2) Fallback: ASIO DoP v1.1 sobre PCM 176.4/352.8 kHz
            if (!asio_ok) {
                LOGW("ASIO Native DSD unavailable (%s), trying ASIO DoP v1.1 at %u Hz",
                     asio_err.c_str(), meta.source_rate);
                asio_ok = asio_.start(selected_device_id_, meta.source_rate, false, asio_cb, asio_err);
            }
            // 3) Fallback: ASIO DSD -> PCM si no soporta 176.4/352.8 kHz
            if (!asio_ok) {
                for (uint32_t fr : {88200u, 96000u, 48000u, 44100u}) {
                    if (asio_.start(selected_device_id_, fr, false, asio_cb, asio_err)) {
                        asio_ok = true;
                        force_pcm = true;
                        break;
                    }
                }
            }
        } else if (meta.is_dsd && force_pcm) {
            for (uint32_t fr : {meta.source_rate, 88200u, 96000u, 48000u, 44100u}) {
                if (asio_.start(selected_device_id_, fr, false, asio_cb, asio_err)) {
                    asio_ok = true;
                    break;
                }
            }
        } else {
            bool sdm_started = false;
            if (sdm_dsd_rate > 0) {
                if (asio_.start(selected_device_id_, sdm_dsd_rate, true, asio_cb, asio_err)) {
                    asio_ok = true; sdm_started = true;
                } else {
                    uint32_t dop_rate = sdm_dsd_rate / 16u;
                    if (asio_.start(selected_device_id_, dop_rate, false, asio_cb, asio_err)) {
                        auto af_chk = asio_.active_format();
                        if (af_chk.sample_rate_hz == dop_rate &&
                            (af_chk.sample_type == 17 || af_chk.sample_type == 18 || af_chk.sample_type == 24)) {
                            asio_ok = true; sdm_started = true;
                        } else {
                            asio_.stop();
                        }
                    }
                }
            }
            if (!sdm_started) {
                uint32_t target_rate = compute_target_pcm_rate(meta.source_rate);
                if (target_rate != meta.source_rate) {
                    asio_ok = asio_.start(selected_device_id_, target_rate, false, asio_cb, asio_err);
                }
                if (!asio_ok) {
                    asio_ok = asio_.start(selected_device_id_, meta.source_rate, false, asio_cb, asio_err);
                }
                if (!asio_ok) {
                    for (uint32_t fr : {44100u, 48000u}) {
                        if (asio_.start(selected_device_id_, fr, false, asio_cb, asio_err)) {
                            asio_ok = true;
                            break;
                        }
                    }
                }
            }
        }

        if (asio_ok) {
            auto af = asio_.active_format();
            bool is_sdm_nat = (!meta.is_dsd && sdm_dsd_rate > 0 && af.is_native_dsd);
            bool is_sdm_dop = (!meta.is_dsd && sdm_dsd_rate > 0 && !af.is_native_dsd &&
                               af.sample_rate_hz == (sdm_dsd_rate / 16u) &&
                               (af.sample_type == 17 || af.sample_type == 18 || af.sample_type == 24));
            bool is_sdm = is_sdm_nat || is_sdm_dop;
            bool nat_dsd = is_sdm_nat || (meta.is_dsd && !force_pcm && af.is_native_dsd);
            bool is_dop  = is_sdm_dop || (meta.is_dsd && !force_pcm && !nat_dsd &&
                           (af.sample_rate_hz == meta.source_rate) &&
                           (af.sample_type == 17 || af.sample_type == 18 || af.sample_type == 24));
            uint16_t out_bits = 32;
            if (nat_dsd) out_bits = 1;
            else if (af.sample_type == 16 || af.sample_type == 21) out_bits = 16;
            else if (af.sample_type == 17 || af.sample_type == 24) out_bits = 24;

            bool resampled = (!meta.is_dsd && !is_sdm && af.sample_rate_hz != meta.source_rate);
            bool bp = (!is_sdm) && (nat_dsd || is_dop || (!meta.is_dsd && !eq_.is_enabled() && crossfeed_mode_.load(std::memory_order_acquire) == 0 && !resampled));
            active_is_exclusive_.store(true, std::memory_order_release);
            active_is_dsd_.store(meta.is_dsd || is_sdm, std::memory_order_release);
            active_pcm_to_dsd_.store(is_sdm, std::memory_order_release);
            active_sdm_dsd_rate_.store(is_sdm ? sdm_dsd_rate : 0u, std::memory_order_release);
            active_is_native_dsd_.store(nat_dsd, std::memory_order_release);
            active_is_dop_.store(is_dop, std::memory_order_release);
            active_is_bit_perfect_.store(bp, std::memory_order_release);
            active_out_rate_.store(is_sdm ? sdm_dsd_rate : af.sample_rate_hz, std::memory_order_release);
            active_out_bits_.store(is_sdm ? 1 : out_bits, std::memory_order_release);
            eq_.set_sample_rate(meta.source_rate ? meta.source_rate : af.sample_rate_hz);
            eq_.reset_states();
            crossfeed_.configure(crossfeed_mode_.load(std::memory_order_acquire), af.sample_rate_hz);
            crossfeed_.reset();
            {
                std::lock_guard<std::mutex> ml(meta_mutex_);
                transport_label_ = is_sdm
                    ? (std::string(is_sdm_nat ? "ASIO Native • PCM→" : "ASIO DoP • PCM→") + sdm_tag)
                    : (nat_dsd
                        ? "ASIO Native DSD"
                        : (is_dop ? ("ASIO • DoP v1.1 (" + std::to_string(af.sample_rate_hz / 1000) + "k)")
                                  : (meta.is_dsd
                                        ? ("ASIO • DSD→PCM " + std::to_string(af.sample_rate_hz / 1000) + " kHz")
                                        : (resampled ? ("ASIO • Sinc " + std::to_string(af.sample_rate_hz / 1000) + " kHz")
                                                     : "ASIO Bit-Perfect"))));
                active_device_name_ = asio_.active_driver_name();
            }
            return true;
        }
        LOGW("ASIO failed (%s), falling back to WASAPI", asio_err.c_str());
    }

    const std::string wasapi_dev_id = (selected_device_id_.rfind("asio:", 0) == 0) ? "default" : selected_device_id_;

    if (selected_mode_ == OutputMode::WASAPI_EXCLUSIVE || want_asio) {
        std::string ex_err;
        uint16_t req_bits = meta.is_dsd ? 24 : std::max<uint16_t>(meta.source_bits, 16);
        bool ex_ok = false;
        bool wasapi_sdm = false;
        if (!meta.is_dsd && sdm_dsd_rate > 0 && sdm_dsd_rate <= 5644800u) {
            uint32_t dop_rate = sdm_dsd_rate / 16u;
            if (wasapi_.start(wasapi_dev_id, dop_rate, 2, 24, true,
                              [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                                  return render_wasapi(dst, frames, fmt);
                              }, ex_err)) {
                auto wf_chk = wasapi_.active_format();
                if (!looks_non_dsd_device(wasapi_.active_device_name()) &&
                    wf_chk.sample_rate_hz == dop_rate && wf_chk.container_bits >= 24) {
                    ex_ok = true;
                    wasapi_sdm = true;
                } else {
                    wasapi_.stop();
                }
            }
        }
        uint32_t target_rate = meta.is_dsd ? meta.source_rate : compute_target_pcm_rate(meta.source_rate);
        if (!ex_ok && target_rate != meta.source_rate) {
            ex_ok = wasapi_.start(wasapi_dev_id, target_rate, 2, req_bits, true,
                                  [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                                      return render_wasapi(dst, frames, fmt);
                                  }, ex_err);
        }
        if (!ex_ok) {
            ex_ok = wasapi_.start(wasapi_dev_id, meta.source_rate, 2, req_bits, true,
                                  [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                                      return render_wasapi(dst, frames, fmt);
                                  }, ex_err);
        }
        if (!ex_ok && !meta.is_dsd) {
            for (uint32_t fr : {44100u, 48000u}) {
                if (wasapi_.start(wasapi_dev_id, fr, 2, req_bits, true,
                                  [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                                      return render_wasapi(dst, frames, fmt);
                                  }, ex_err)) {
                    ex_ok = true;
                    break;
                }
            }
        }
        // Si es DSD y el hardware no soporta 176.4/352.8 kHz en Exclusive, intentar PCM 88.2/96/48/44.1 kHz
        bool dsd_downgraded_pcm = false;
        if (!ex_ok && meta.is_dsd) {
            for (uint32_t fr : {88200u, 96000u, 48000u, 44100u}) {
                if (wasapi_.start(wasapi_dev_id, fr, 2, 24, true,
                                  [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                                      return render_wasapi(dst, frames, fmt);
                                  }, ex_err)) {
                    ex_ok = true;
                    dsd_downgraded_pcm = true;
                    break;
                }
            }
        }
        if (ex_ok) {
            auto wf = wasapi_.active_format();
            std::string dev_name = wasapi_.active_device_name();
            bool non_dsd_hw = looks_non_dsd_device(dev_name);
            bool is_dop = wasapi_sdm || (meta.is_dsd && !force_pcm && !dsd_downgraded_pcm && !non_dsd_hw &&
                          (wf.sample_rate_hz == meta.source_rate) && (wf.container_bits >= 24));
            bool resampled = (!meta.is_dsd && !wasapi_sdm && wf.sample_rate_hz != meta.source_rate);
            bool bp = (!wasapi_sdm) && (is_dop || (!meta.is_dsd && !eq_.is_enabled() && crossfeed_mode_.load(std::memory_order_acquire) == 0 && !resampled));
            active_is_exclusive_.store(true, std::memory_order_release);
            active_is_dsd_.store(meta.is_dsd || wasapi_sdm, std::memory_order_release);
            active_pcm_to_dsd_.store(wasapi_sdm, std::memory_order_release);
            active_sdm_dsd_rate_.store(wasapi_sdm ? sdm_dsd_rate : 0u, std::memory_order_release);
            active_is_dop_.store(is_dop, std::memory_order_release);
            active_is_bit_perfect_.store(bp, std::memory_order_release);
            active_out_rate_.store(wasapi_sdm ? sdm_dsd_rate : wf.sample_rate_hz, std::memory_order_release);
            active_out_bits_.store(wasapi_sdm ? 1 : wf.valid_bits, std::memory_order_release);
            eq_.set_sample_rate(wasapi_sdm ? meta.source_rate : wf.sample_rate_hz);
            eq_.reset_states();
            crossfeed_.configure(crossfeed_mode_.load(std::memory_order_acquire), wf.sample_rate_hz);
            crossfeed_.reset();

            float s = 1.0f, db = 0.0f; bool m = false;
            use_hw_endpoint_vol_.store(wasapi_.get_endpoint_volume(s, db, m), std::memory_order_release);
            {
                std::lock_guard<std::mutex> ml(meta_mutex_);
#ifdef _WIN32
                transport_label_ = wasapi_sdm
                    ? (std::string("WASAPI DoP • PCM→") + sdm_tag)
                    : (is_dop
                        ? ("WASAPI Exclusive • DoP v1.1 (" + std::to_string(wf.sample_rate_hz / 1000) + "k)")
                        : (meta.is_dsd
                            ? ("WASAPI Exclusive • DSD→PCM " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
                            : (resampled ? ("WASAPI Exclusive • Sinc " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
                                         : "WASAPI Exclusive • Bit-Perfect")));
#else
                transport_label_ = wasapi_sdm
                    ? (std::string("ALSA DoP • PCM→") + sdm_tag)
                    : (is_dop
                        ? ("ALSA Exclusive • DoP v1.1 (" + std::to_string(wf.sample_rate_hz / 1000) + "k)")
                        : (meta.is_dsd
                            ? ("ALSA Exclusive • DSD→PCM " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
                            : (resampled ? ("ALSA Exclusive • Sinc " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
                                         : "ALSA Exclusive • Bit-Perfect")));
#endif
                active_device_name_ = dev_name;
            }
            return true;
        }
        LOGW("WASAPI Exclusive unavailable (%s), falling back to Shared", ex_err.c_str());
    }

    std::string sh_err;
    if (!wasapi_.start(wasapi_dev_id, meta.source_rate, 2, 32, false,
                       [this](uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
                           return render_wasapi(dst, frames, fmt);
                       }, sh_err))
    {
        err = sh_err;
        return false;
    }

    auto wf = wasapi_.active_format();
    active_is_exclusive_.store(false, std::memory_order_release);
    active_is_dop_.store(false, std::memory_order_release);
    active_is_bit_perfect_.store(false, std::memory_order_release);
    active_out_rate_.store(wf.sample_rate_hz, std::memory_order_release);
    active_out_bits_.store(wf.valid_bits, std::memory_order_release);
    eq_.set_sample_rate(wf.sample_rate_hz);
    eq_.reset_states();
    crossfeed_.configure(crossfeed_mode_.load(std::memory_order_acquire), wf.sample_rate_hz);
    crossfeed_.reset();

    float s = 1.0f, db = 0.0f; bool m = false;
    use_hw_endpoint_vol_.store(wasapi_.get_endpoint_volume(s, db, m), std::memory_order_release);
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
#ifdef _WIN32
        transport_label_ = meta.is_dsd
            ? ("WASAPI Shared • DSD->PCM " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
            : ("WASAPI Shared • " + std::to_string(wf.sample_rate_hz / 1000) + " kHz");
#else
        transport_label_ = meta.is_dsd
            ? ("ALSA Shared • DSD->PCM " + std::to_string(wf.sample_rate_hz / 1000) + " kHz")
            : ("ALSA Shared • " + std::to_string(wf.sample_rate_hz / 1000) + " kHz");
#endif
        active_device_name_ = wasapi_.active_device_name();
    }
    return true;
}

bool DesktopAudioEngine::play_file(const std::string& utf8_path, int sacd_track_index, bool seamless_if_compatible) {
    std::lock_guard<std::mutex> life_lock(lifecycle_mutex_);
    stop_live_reader();
    is_live_stream_.store(false, std::memory_order_release);

    // Comprobar si podemos hacer transición sin reabrir el DAC (mismo formato PCM FLAC/WAV y mismos canales)
    std::string ext = get_lower_ext(utf8_path);
    bool output_active = (wasapi_.is_running() || asio_.is_running()) && !active_is_dsd_.load(std::memory_order_acquire);
    uint32_t prev_src_rate = active_src_rate_.load(std::memory_order_acquire);
    uint16_t prev_channels = active_channels_.load(std::memory_order_acquire);
    if (seamless_if_compatible && output_active && gapless_enabled_.load(std::memory_order_acquire) &&
        (ext == "flac" || ext == "wav")) {
        OpenMeta meta{};
        std::string err;
        {
            std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
            close_gapless_next_locked();
            close_dj_deck_b_locked();
            if (open_decoder_locked(utf8_path, sacd_track_index, meta, err)) {
                if (!meta.is_dsd && meta.source_rate == prev_src_rate && meta.channels == prev_channels) {
                    played_frames_.store(0, std::memory_order_release);
                    position_sec_.store(0.0, std::memory_order_release);
                    duration_atomic_.store(meta.duration, std::memory_order_release);
                    active_src_rate_.store(meta.source_rate, std::memory_order_release);
                    active_src_bits_.store(meta.source_bits, std::memory_order_release);
                    active_channels_.store(meta.channels, std::memory_order_release);
                    paused_.store(false, std::memory_order_release);
                    {
                        std::lock_guard<std::mutex> ml(meta_mutex_);
                        format_label_ = meta.format_label;
                        last_error_.clear();
                    }
                    state_.store(PlaybackState::PLAYING, std::memory_order_release);
                    return true;
                }
            }
        }
    }

    // 1. Detener salidas SIN sostener decoder_mutex_ (cero deadlock con render_thread_)
    state_.store(PlaybackState::IDLE, std::memory_order_release);
    wasapi_.stop();
    asio_.stop();

    // 2. Abrir decodificador bajo decoder_mutex_ y soltarlo inmediatamente
    OpenMeta meta{};
    std::string err;
    {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_gapless_next_locked();
        close_dj_deck_b_locked();
        if (!open_decoder_locked(utf8_path, sacd_track_index, meta, err)) {
            {
                std::lock_guard<std::mutex> ml(meta_mutex_);
                last_error_ = err;
            }
            state_.store(PlaybackState::FAILED, std::memory_order_release);
            LOGE("play_file failed: %s", err.c_str());
            return false;
        }
    }

    played_frames_.store(0, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_release);
    duration_atomic_.store(meta.duration, std::memory_order_release);
    active_src_rate_.store(meta.is_dsd ? meta.dsd_rate_hz : meta.source_rate, std::memory_order_release);
    active_src_bits_.store(meta.is_dsd ? 1 : meta.source_bits, std::memory_order_release);
    active_channels_.store(meta.channels, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        format_label_ = meta.format_label;
        last_error_.clear();
    }

    // 3. Arrancar salida WASAPI/ASIO SIN sostener decoder_mutex_
    if (!start_output_unlocked(meta, err)) {
        {
            std::lock_guard<std::mutex> ml(meta_mutex_);
            last_error_ = err;
        }
        state_.store(PlaybackState::FAILED, std::memory_order_release);
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_decoder_locked();
        return false;
    }

    // 4. Habilitar reproducción activa (ahora el hilo de audio comenzará a leer el decodificador)
    state_.store(PlaybackState::PLAYING, std::memory_order_release);
    return true;
}

void DesktopAudioEngine::stop_live_reader() {
    live_reader_stop_.store(true, std::memory_order_release);
    if (live_reader_thread_.joinable()) {
        live_reader_thread_.join();
    }
    std::lock_guard<std::mutex> lk(live_fifo_mutex_);
    live_pcm_fifo_.clear();
}

bool DesktopAudioEngine::play_url(const std::string& url, const std::string& format_hint) {
    std::lock_guard<std::mutex> life_lock(lifecycle_mutex_);
    if (url.empty()) return false;

    state_.store(PlaybackState::IDLE, std::memory_order_release);
    wasapi_.stop();
    asio_.stop();
    stop_live_reader();

    OpenMeta meta{};
    std::string err;
    void* reader_ptr = nullptr;
    uint16_t stream_ch = 2;
    {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_gapless_next_locked();
        close_dj_deck_b_locked();
        close_decoder_locked();

        uint32_t mf_rate = 44100;
        uint16_t mf_ch   = 2;
        double   mf_dur  = 0.0;
        if (!open_mf_reader(url, mf_.reader, mf_rate, mf_ch, mf_dur, err)) {
            std::lock_guard<std::mutex> ml(meta_mutex_);
            last_error_ = err;
            state_.store(PlaybackState::FAILED, std::memory_order_release);
            LOGE("play_url failed (%s): %s", url.c_str(), err.c_str());
            return false;
        }
        mf_.sample_rate   = mf_rate;
        mf_.channels      = mf_ch;
        mf_.duration_sec  = 0.0;
        mf_.played_frames = 0;
        mf_.eof           = false;
        reader_ptr        = mf_.reader;
        stream_ch         = mf_ch;

        source_kind_     = SourceKind::MEDIA_FOUNDATION;
        source_rate_hz_  = mf_rate;
        source_bits_     = 16;
        source_channels_ = mf_ch;
        duration_sec_    = 0.0;

        meta.is_dsd       = false;
        meta.source_rate  = mf_rate;
        meta.source_bits  = 16;
        meta.channels     = mf_ch;
        meta.duration     = 0.0;
        meta.format_label = format_hint.empty() ? "RADIO LIVE" : format_hint;
    }

    is_live_stream_.store(true, std::memory_order_release);
    live_reader_eof_.store(false, std::memory_order_release);
    live_reader_stop_.store(false, std::memory_order_release);
    {
        std::lock_guard<std::mutex> lk(live_fifo_mutex_);
        live_pcm_fifo_.clear();
    }

    live_reader_thread_ = std::thread([this, reader_ptr, stream_ch]() {
        std::vector<int32_t> chunk;
        while (!live_reader_stop_.load(std::memory_order_acquire)) {
            size_t buffered = 0;
            {
                std::lock_guard<std::mutex> lk(live_fifo_mutex_);
                buffered = live_pcm_fifo_.size();
            }
            if (buffered >= 192000) {
                std::this_thread::sleep_for(std::chrono::milliseconds(15));
                continue;
            }
            chunk.clear();
            bool eof = false;
            read_mf_float_chunk(reader_ptr, stream_ch, chunk, eof);
            if (!chunk.empty()) {
                std::lock_guard<std::mutex> lk(live_fifo_mutex_);
                live_pcm_fifo_.insert(live_pcm_fifo_.end(), chunk.begin(), chunk.end());
            }
            if (eof) {
                live_reader_eof_.store(true, std::memory_order_release);
                break;
            }
        }
    });

    // Pre-buffer hasta 1.5s para evitar cortes iniciales y confirmar que llegan muestras reales
    for (int i = 0; i < 60; ++i) {
        size_t buffered = 0;
        {
            std::lock_guard<std::mutex> lk(live_fifo_mutex_);
            buffered = live_pcm_fifo_.size();
        }
        if (buffered >= 16384 || live_reader_eof_.load(std::memory_order_acquire)) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(25));
    }

    played_frames_.store(0, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_release);
    duration_atomic_.store(0.0, std::memory_order_release);
    active_src_rate_.store(meta.source_rate, std::memory_order_release);
    active_src_bits_.store(meta.source_bits, std::memory_order_release);
    active_channels_.store(meta.channels, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    {
        std::lock_guard<std::mutex> ml(meta_mutex_);
        format_label_ = meta.format_label;
        last_error_.clear();
    }

    if (!start_output_unlocked(meta, err)) {
        {
            std::lock_guard<std::mutex> ml(meta_mutex_);
            last_error_ = err;
        }
        stop_live_reader();
        is_live_stream_.store(false, std::memory_order_release);
        state_.store(PlaybackState::FAILED, std::memory_order_release);
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_decoder_locked();
        return false;
    }

    state_.store(PlaybackState::PLAYING, std::memory_order_release);
    return true;
}

bool DesktopAudioEngine::select_sacd_track(int track_index) {
    std::lock_guard<std::mutex> life_lock(lifecycle_mutex_);
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    if (!sacd_reader_raw_) return false;
    if (!sacd_reader_raw_->select_track(track_index)) return false;

    const auto& info = sacd_reader_raw_->track_info();
    duration_sec_ = info.duration_seconds();
    cached_sacd_json_ = sacd_reader_raw_->album_metadata().to_json(sacd_reader_raw_->active_track_index());
    duration_atomic_.store(duration_sec_, std::memory_order_release);
    played_frames_.store(0, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_release);
    dop_packer_.reset();
    paused_.store(false, std::memory_order_release);
    state_.store(PlaybackState::PLAYING, std::memory_order_release);
    return true;
}

void DesktopAudioEngine::set_paused(bool paused) {
    paused_.store(paused, std::memory_order_release);
    auto st = state_.load(std::memory_order_acquire);
    if (st == PlaybackState::PLAYING && paused) {
        state_.store(PlaybackState::PAUSED, std::memory_order_release);
    } else if (st == PlaybackState::PAUSED && !paused) {
        state_.store(PlaybackState::PLAYING, std::memory_order_release);
    }
}

bool DesktopAudioEngine::seek_seconds(double seconds) {
    if (is_live_stream_.load(std::memory_order_acquire)) return false;
    std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
    dj_tail_pcm_.clear();
    dj_tail_pos_ = 0;
    double target = std::clamp(seconds, 0.0, std::max(0.0, duration_sec_));
    bool ok = false;

    switch (source_kind_) {
        case SourceKind::DSD:
            if (dsd_reader_) {
                ok = dsd_reader_->seek_seconds(target);
                dop_packer_.reset();
        dsd_fir_.reset();
        dsd_lpf_[0].reset();
        dsd_lpf_[1].reset();
            }
            break;
        case SourceKind::FLAC:
            if (flac_handle_) {
                auto target_frame = static_cast<drflac_uint64>(target * source_rate_hz_);
                ok = (drflac_seek_to_pcm_frame(static_cast<drflac*>(flac_handle_), target_frame) == DRFLAC_TRUE);
                if (ok) played_frames_.store(target_frame, std::memory_order_release);
            }
            break;
        case SourceKind::WAV:
            if (wav_.fp) {
                uint64_t target_frame = std::min<uint64_t>(static_cast<uint64_t>(target * wav_.sample_rate), wav_.total_frames);
                uint64_t byte_off = wav_.data_offset + target_frame * wav_.channels * (wav_.bits / 8);
                if (_fseeki64(wav_.fp, static_cast<int64_t>(byte_off), SEEK_SET) == 0) {
                    wav_.cursor_frame = target_frame;
                    played_frames_.store(target_frame, std::memory_order_release);
                    ok = true;
                }
            }
            break;
        case SourceKind::MEDIA_FOUNDATION:
            if (mf_.reader && seek_mf_reader(mf_.reader, target)) {
                mf_.fifo.clear();
                mf_.fifo_read_pos = 0;
                mf_.eof = false;
                mf_.played_frames = static_cast<uint64_t>(target * mf_.sample_rate);
                played_frames_.store(mf_.played_frames, std::memory_order_release);
                ok = true;
            }
            break;
        default:
            break;
    }

    if (ok) {
        position_sec_.store(target, std::memory_order_release);
        resample_in_frames_ = 0;
        resample_pos_ = 0.0;
        sdm_.reset();
        eq_.reset_states();
        crossfeed_.reset();
        if (state_.load(std::memory_order_acquire) == PlaybackState::ENDED) {
            state_.store(paused_.load() ? PlaybackState::PAUSED : PlaybackState::PLAYING, std::memory_order_release);
        }
    }
    return ok;
}

void DesktopAudioEngine::stop() {
    std::lock_guard<std::mutex> life_lock(lifecycle_mutex_);
    state_.store(PlaybackState::IDLE, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    wasapi_.stop();
    asio_.stop();
    stop_live_reader();
    is_live_stream_.store(false, std::memory_order_release);
    {
        std::lock_guard<std::mutex> dec_lock(decoder_mutex_);
        close_gapless_next_locked();
        close_dj_deck_b_locked();
        close_decoder_locked();
    }
    played_frames_.store(0, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_release);
}

void DesktopAudioEngine::set_volume_percent(int percent) {
    int clamped = std::clamp(percent, 0, 100);
    volume_percent_.store(clamped, std::memory_order_release);
    double db = percent_to_db(clamped);
    volume_db_.store(db, std::memory_order_release);
    volume_gain_.store(clamped <= 0 ? 0.0 : std::pow(10.0, db / 20.0), std::memory_order_release);

    if (use_hw_endpoint_vol_.load(std::memory_order_acquire)) {
        wasapi_.set_endpoint_volume(static_cast<float>(clamped) / 100.0f);
    }
}

void DesktopAudioEngine::set_muted(bool muted) {
    muted_.store(muted, std::memory_order_release);
    if (use_hw_endpoint_vol_.load(std::memory_order_acquire)) {
        wasapi_.set_endpoint_mute(muted);
    }
}

size_t DesktopAudioEngine::read_dsd_as_pcm_s32_locked(int32_t* dst_interleaved, size_t frames) {
    if (!dsd_reader_ || frames == 0) return 0;
    if (dsd_fir_.configured_dsd_rate != dsd_rate_hz_ && dsd_rate_hz_ > 0) {
        dsd_fir_.configure(dsd_rate_hz_);
    }
    if (dsd_lpf_rate_ != source_rate_hz_ && source_rate_hz_ > 0) {
        dsd_lpf_rate_ = source_rate_hz_;
        dsd_lpf_[0].configure(static_cast<double>(source_rate_hz_), 26000.0, 0.5411961);
        dsd_lpf_[1].configure(static_cast<double>(source_rate_hz_), 26000.0, 1.3065630);
        dsd_lpf_[0].reset();
        dsd_lpf_[1].reset();
    }
    dsd_scratch_.resize(frames * 4);
    size_t got = dsd_reader_->read_dop_pairs_msb(dsd_scratch_.data(), frames);
    for (size_t i = 0; i < got; ++i) {
        const uint8_t* p = dsd_scratch_.data() + i * 4;
        double xL = dsd_fir_.push2_and_filter(0, p[0], p[1]);
        double xR = dsd_fir_.push2_and_filter(1, p[2], p[3]);
        dsd_fir_.advance();
        double yL = dsd_lpf_[1].process(dsd_lpf_[0].process(xL, 0), 0);
        double yR = dsd_lpf_[1].process(dsd_lpf_[0].process(xR, 1), 1);
        dst_interleaved[i * 2 + 0] = clamp_s32(yL * 2147483647.0);
        dst_interleaved[i * 2 + 1] = clamp_s32(yR * 2147483647.0);
    }
    position_sec_.store(dsd_reader_->current_position_seconds(), std::memory_order_relaxed);
    return got;
}

size_t DesktopAudioEngine::read_pcm_s32_locked(int32_t* dst_interleaved, size_t frames) {
    if (frames == 0) return 0;

    // Drenar cola residual tras handoff KODA DJ (0.00ms continuidad) antes de continuar con el decodificador
    if (dj_tail_pos_ < dj_tail_pcm_.size() / 2) {
        size_t avail = (dj_tail_pcm_.size() / 2) - dj_tail_pos_;
        size_t take  = std::min(frames, avail);
        std::memcpy(dst_interleaved, dj_tail_pcm_.data() + dj_tail_pos_ * 2, take * 2 * sizeof(int32_t));
        dj_tail_pos_ += take;
        uint64_t pf = played_frames_.fetch_add(take, std::memory_order_relaxed) + take;
        if (source_rate_hz_ > 0) position_sec_.store(static_cast<double>(pf) / source_rate_hz_, std::memory_order_relaxed);
        if (dj_tail_pos_ >= dj_tail_pcm_.size() / 2) {
            dj_tail_pcm_.clear();
            dj_tail_pos_ = 0;
        }
        if (take < frames) {
            take += read_pcm_s32_locked(dst_interleaved + take * 2, frames - take);
        }
        return take;
    }

    if (source_kind_ == SourceKind::DSD) {
        return read_dsd_as_pcm_s32_locked(dst_interleaved, frames);
    }

    if (source_kind_ == SourceKind::FLAC && flac_handle_) {
        auto* flac = static_cast<drflac*>(flac_handle_);
        uint16_t ch = static_cast<uint16_t>(flac->channels);
        if (ch == 0) return 0;
        size_t got = 0;
        if (ch == 2) {
            got = static_cast<size_t>(drflac_read_pcm_frames_s32(flac, frames, dst_interleaved));
        } else {
            std::vector<int32_t> tmp(frames * ch);
            got = static_cast<size_t>(drflac_read_pcm_frames_s32(flac, frames, tmp.data()));
            for (size_t i = 0; i < got; ++i) {
                dst_interleaved[i * 2 + 0] = tmp[i * ch];
                dst_interleaved[i * 2 + 1] = (ch > 1) ? tmp[i * ch + 1] : tmp[i * ch];
            }
        }
        uint64_t pf = played_frames_.fetch_add(got, std::memory_order_relaxed) + got;
        if (source_rate_hz_ > 0) position_sec_.store(static_cast<double>(pf) / source_rate_hz_, std::memory_order_relaxed);
        return got;
    }

    if (source_kind_ == SourceKind::WAV && wav_.fp) {
        uint64_t rem = (wav_.cursor_frame < wav_.total_frames) ? (wav_.total_frames - wav_.cursor_frame) : 0;
        size_t to_read = static_cast<size_t>(std::min<uint64_t>(frames, rem));
        if (to_read == 0) return 0;

        size_t bps = wav_.bits / 8;
        size_t frame_bytes = wav_.channels * bps;
        render_raw_.resize(to_read * frame_bytes);
        size_t n = std::fread(render_raw_.data(), frame_bytes, to_read, wav_.fp);
        wav_.cursor_frame += n;
        uint64_t pf = played_frames_.fetch_add(n, std::memory_order_relaxed) + n;
        if (source_rate_hz_ > 0) position_sec_.store(static_cast<double>(pf) / source_rate_hz_, std::memory_order_relaxed);

        for (size_t i = 0; i < n; ++i) {
            const uint8_t* f = render_raw_.data() + i * frame_bytes;
            int32_t lr[2] = {0, 0};
            for (int c = 0; c < 2; ++c) {
                int sc = (c < wav_.channels) ? c : 0;
                const uint8_t* s = f + sc * bps;
                if (wav_.audio_format == 3 && wav_.bits == 32) {
                    float fv = 0.0f; std::memcpy(&fv, s, 4);
                    lr[c] = clamp_s32(static_cast<double>(fv) * 2147483647.0);
                } else if (wav_.bits == 16) {
                    int16_t v = static_cast<int16_t>(s[0] | (s[1] << 8));
                    lr[c] = static_cast<int32_t>(v) << 16;
                } else if (wav_.bits == 24) {
                    lr[c] = (static_cast<int32_t>(s[0]) << 8) |
                            (static_cast<int32_t>(s[1]) << 16) |
                            (static_cast<int32_t>(s[2]) << 24);
                } else if (wav_.bits == 32) {
                    int32_t v = 0; std::memcpy(&v, s, 4);
                    lr[c] = v;
                }
            }
            dst_interleaved[i * 2 + 0] = lr[0];
            dst_interleaved[i * 2 + 1] = lr[1];
        }
        return n;
    }

    if (source_kind_ == SourceKind::MEDIA_FOUNDATION && is_live_stream_.load(std::memory_order_acquire)) {
        size_t written = 0;
        {
            std::unique_lock<std::mutex> lk(live_fifo_mutex_, std::try_to_lock);
            if (lk.owns_lock()) {
                size_t avail_frames = live_pcm_fifo_.size() / 2;
                size_t take = std::min(avail_frames, frames);
                for (size_t i = 0; i < take * 2; ++i) {
                    dst_interleaved[i] = live_pcm_fifo_.front();
                    live_pcm_fifo_.pop_front();
                }
                written = take;
            }
        }
        if (written < frames) {
            std::memset(dst_interleaved + written * 2, 0, (frames - written) * 2 * sizeof(int32_t));
        }
        const bool eof_empty = (written == 0 && live_reader_eof_.load(std::memory_order_acquire));
        size_t out_frames = eof_empty ? 0 : frames;
        mf_.played_frames += out_frames;
        uint64_t pf = played_frames_.fetch_add(out_frames, std::memory_order_relaxed) + out_frames;
        if (source_rate_hz_ > 0) position_sec_.store(static_cast<double>(pf) / source_rate_hz_, std::memory_order_relaxed);
        return out_frames;
    }

    if (source_kind_ == SourceKind::MEDIA_FOUNDATION && mf_.reader) {
        size_t written = 0;
        while (written < frames) {
            size_t avail_samples = (mf_.fifo.size() > mf_.fifo_read_pos) ? (mf_.fifo.size() - mf_.fifo_read_pos) : 0;
            size_t avail_frames = avail_samples / 2;
            if (avail_frames > 0) {
                size_t take = std::min(avail_frames, frames - written);
                std::memcpy(dst_interleaved + written * 2, mf_.fifo.data() + mf_.fifo_read_pos, take * 2 * sizeof(int32_t));
                mf_.fifo_read_pos += take * 2;
                written += take;
                if (mf_.fifo_read_pos >= mf_.fifo.size()) {
                    mf_.fifo.clear();
                    mf_.fifo_read_pos = 0;
                }
                continue;
            }
            if (mf_.eof) break;
            read_mf_float_chunk(mf_.reader, mf_.channels, mf_.fifo, mf_.eof);
        }
        mf_.played_frames += written;
        uint64_t pf = played_frames_.fetch_add(written, std::memory_order_relaxed) + written;
        if (source_rate_hz_ > 0) position_sec_.store(static_cast<double>(pf) / source_rate_hz_, std::memory_order_relaxed);
        return written;
    }

    return 0;
}

void DesktopAudioEngine::push_waveform_s32(const int32_t* src_s32, uint32_t frames) {
    if (!src_s32 || frames == 0) return;
    constexpr int kBins = 64;
    double sum_l2 = 0.0, sum_r2 = 0.0, sum_lr = 0.0;
    double peak_l = 0.0, peak_r = 0.0;
    uint32_t total_n = 0;
    for (int b = 0; b < kBins; ++b) {
        uint32_t start = (b * frames) / kBins;
        uint32_t end   = std::max(start + 1, ((b + 1) * frames) / kBins);
        if (end > frames) end = frames;
        double acc = 0.0;
        double peak = 0.0;
        for (uint32_t i = start; i < end; ++i) {
            double sl = static_cast<double>(src_s32[i * 2]) * (1.0 / 2147483648.0);
            double sr = static_cast<double>(src_s32[i * 2 + 1]) * (1.0 / 2147483648.0);
            double s = 0.5 * (sl + sr);
            acc += s;
            double a = std::abs(s);
            if (a > peak) peak = a;
            sum_l2 += sl * sl;
            sum_r2 += sr * sr;
            sum_lr += sl * sr;
            if (std::abs(sl) > peak_l) peak_l = std::abs(sl);
            if (std::abs(sr) > peak_r) peak_r = std::abs(sr);
            ++total_n;
        }
        double mean = acc / static_cast<double>(end - start);
        double val = (mean >= 0.0 ? 1.0 : -1.0) * (0.35 * std::abs(mean) + 0.65 * peak);
        wave_bins_[b].store(static_cast<float>(std::clamp(val, -1.0, 1.0)), std::memory_order_relaxed);
    }
    if (total_n > 0) {
        double inv_n = 1.0 / static_cast<double>(total_n);
        double rms_l = std::sqrt(sum_l2 * inv_n);
        double rms_r = std::sqrt(sum_r2 * inv_n);
        double denom = std::sqrt(sum_l2 * sum_r2);
        double phase = (denom > 1e-12) ? std::clamp(sum_lr / denom, -1.0, 1.0) : 1.0;
        meter_rms_l_.store(static_cast<float>(std::clamp(rms_l, 0.0, 1.0)), std::memory_order_relaxed);
        meter_rms_r_.store(static_cast<float>(std::clamp(rms_r, 0.0, 1.0)), std::memory_order_relaxed);
        meter_peak_l_.store(static_cast<float>(std::clamp(peak_l, 0.0, 1.0)), std::memory_order_relaxed);
        meter_peak_r_.store(static_cast<float>(std::clamp(peak_r, 0.0, 1.0)), std::memory_order_relaxed);
        meter_phase_.store(static_cast<float>(phase), std::memory_order_relaxed);
    }
}

void DesktopAudioEngine::push_waveform_dsd(const uint8_t* dop_pairs, uint32_t frames) {
    if (!dop_pairs || frames == 0) return;
    constexpr int kBins = 64;
    double sum_sq = 0.0;
    double pk = 0.0;
    for (int b = 0; b < kBins; ++b) {
        uint32_t idx = (b * frames) / kBins;
        if (idx >= frames) idx = frames - 1;
        const uint8_t* p = dop_pairs + idx * 4;
        double s = (static_cast<double>(kDsdLut.sum[p[0]] + kDsdLut.sum[p[1]] + kDsdLut.sum[p[2]] + kDsdLut.sum[p[3]])) / 32.0;
        double c = std::clamp(s * 1.4, -1.0, 1.0);
        wave_bins_[b].store(static_cast<float>(c), std::memory_order_relaxed);
        sum_sq += c * c;
        if (std::abs(c) > pk) pk = std::abs(c);
    }
    double rms = std::sqrt(sum_sq / static_cast<double>(kBins)) * 0.55;
    meter_rms_l_.store(static_cast<float>(rms), std::memory_order_relaxed);
    meter_rms_r_.store(static_cast<float>(rms), std::memory_order_relaxed);
    meter_peak_l_.store(static_cast<float>(pk * 0.8), std::memory_order_relaxed);
    meter_peak_r_.store(static_cast<float>(pk * 0.8), std::memory_order_relaxed);
    meter_phase_.store(1.0f, std::memory_order_relaxed);
}

std::array<float, 64> DesktopAudioEngine::get_waveform() const {
    std::array<float, 64> out{};
    if (state_.load(std::memory_order_acquire) != PlaybackState::PLAYING ||
        paused_.load(std::memory_order_acquire)) {
        return out;
    }
    for (int i = 0; i < 64; ++i) out[i] = wave_bins_[i].load(std::memory_order_relaxed);
    return out;
}

AudioMeters DesktopAudioEngine::get_meters() const {
    AudioMeters m{};
    if (state_.load(std::memory_order_acquire) != PlaybackState::PLAYING ||
        paused_.load(std::memory_order_acquire)) {
        return m;
    }
    m.rms_l      = meter_rms_l_.load(std::memory_order_relaxed);
    m.rms_r      = meter_rms_r_.load(std::memory_order_relaxed);
    m.peak_l     = meter_peak_l_.load(std::memory_order_relaxed);
    m.peak_r     = meter_peak_r_.load(std::memory_order_relaxed);
    m.phase_corr = meter_phase_.load(std::memory_order_relaxed);
    return m;
}

TrackAnalysis DesktopAudioEngine::analyze_track_file(const std::string& utf8_path) {
    TrackAnalysis res{};
    if (utf8_path.empty()) return res;
    std::string lower = utf8_path;
    std::transform(lower.begin(), lower.end(), lower.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    constexpr int kBins = 120;
    constexpr uint32_t kWin = 2048;
    std::vector<double> block_rms;
    block_rms.reserve(kBins);
    res.envelope.reserve(kBins);
    double global_peak = 0.0;
    double global_sq   = 0.0;
    uint64_t global_n  = 0;

    auto push_window = [&](const std::vector<float>& mono_interleaved, size_t frames, uint32_t ch) {
        if (frames == 0 || ch == 0) return;
        double b_sq = 0.0, b_pk = 0.0;
        size_t n = frames * ch;
        for (size_t i = 0; i < n; ++i) {
            double v = std::abs(static_cast<double>(mono_interleaved[i]));
            b_sq += v * v;
            if (v > b_pk) b_pk = v;
        }
        double r = std::sqrt(b_sq / static_cast<double>(n));
        block_rms.push_back(r);
        res.envelope.push_back(static_cast<float>(std::clamp(r * 1.35 + b_pk * 0.35, 0.0, 1.0)));
        if (b_pk > global_peak) global_peak = b_pk;
        global_sq += b_sq;
        global_n  += n;
    };

    if (lower.ends_with(".flac")) {
        drflac* fl = drflac_open_file(utf8_path.c_str(), nullptr);
        if (fl && fl->totalPCMFrameCount > 0 && fl->channels > 0) {
            uint64_t total = fl->totalPCMFrameCount;
            std::vector<int32_t> buf(static_cast<size_t>(kWin) * fl->channels);
            std::vector<float> fbuf(buf.size());
            for (int b = 0; b < kBins; ++b) {
                uint64_t pos = (static_cast<uint64_t>(b) * (total > kWin ? total - kWin : 0)) / kBins;
                drflac_seek_to_pcm_frame(fl, pos);
                drflac_uint64 got = drflac_read_pcm_frames_s32(fl, kWin, buf.data());
                if (got == 0) continue;
                size_t n = static_cast<size_t>(got) * fl->channels;
                for (size_t i = 0; i < n; ++i) fbuf[i] = static_cast<float>(static_cast<double>(buf[i]) / 2147483648.0);
                push_window(fbuf, static_cast<size_t>(got), fl->channels);
            }
            drflac_close(fl);
        } else if (fl) {
            drflac_close(fl);
        }
    } else if (lower.ends_with(".wav")) {
        FILE* fp = fopen(utf8_path.c_str(), "rb");
        if (fp) {
            uint8_t hdr[12]{};
            if (fread(hdr, 1, 12, fp) == 12 && std::memcmp(hdr, "RIFF", 4) == 0 && std::memcmp(hdr + 8, "WAVE", 4) == 0) {
                uint16_t audio_fmt = 0, ch = 0, bits = 0;
                uint64_t data_off = 0, data_sz = 0;
                while (true) {
                    uint8_t chdr[8]{};
                    if (fread(chdr, 1, 8, fp) != 8) break;
                    uint32_t csz = static_cast<uint32_t>(chdr[4]) | (static_cast<uint32_t>(chdr[5]) << 8) |
                                   (static_cast<uint32_t>(chdr[6]) << 16) | (static_cast<uint32_t>(chdr[7]) << 24);
                    if (std::memcmp(chdr, "fmt ", 4) == 0 && csz >= 16) {
                        uint8_t fmtb[16]{};
                        if (fread(fmtb, 1, 16, fp) == 16) {
                            audio_fmt = static_cast<uint16_t>(fmtb[0] | (fmtb[1] << 8));
                            ch = static_cast<uint16_t>(fmtb[2] | (fmtb[3] << 8));
                            bits = static_cast<uint16_t>(fmtb[14] | (fmtb[15] << 8));
                        }
                        if (csz > 16) fseek(fp, static_cast<long>(csz - 16), SEEK_CUR);
                    } else if (std::memcmp(chdr, "data", 4) == 0) {
                        data_off = static_cast<uint64_t>(ftell(fp));
                        data_sz = csz;
                        break;
                    } else {
                        fseek(fp, static_cast<long>(csz + (csz & 1)), SEEK_CUR);
                    }
                }
                uint32_t bps = bits / 8;
                if ((audio_fmt == 1 || audio_fmt == 3) && ch > 0 && bps >= 2 && bps <= 4 && data_sz > 0) {
                    uint64_t frame_sz = static_cast<uint64_t>(ch) * bps;
                    uint64_t total_frames = data_sz / frame_sz;
                    std::vector<uint8_t> raw(static_cast<size_t>(kWin) * frame_sz);
                    std::vector<float> fbuf(static_cast<size_t>(kWin) * ch);
                    for (int b = 0; b < kBins; ++b) {
                        uint64_t pos = (static_cast<uint64_t>(b) * (total_frames > kWin ? total_frames - kWin : 0)) / kBins;
                        fseek(fp, static_cast<long>(data_off + pos * frame_sz), SEEK_SET);
                        size_t read_bytes = fread(raw.data(), 1, raw.size(), fp);
                        size_t got = read_bytes / frame_sz;
                        if (got == 0) continue;
                        size_t n = got * ch;
                        for (size_t i = 0; i < n; ++i) {
                            const uint8_t* p = raw.data() + i * bps;
                            float v = 0.0f;
                            if (audio_fmt == 3 && bps == 4) {
                                std::memcpy(&v, p, 4);
                            } else if (bps == 2) {
                                int16_t s16 = static_cast<int16_t>(p[0] | (p[1] << 8));
                                v = static_cast<float>(s16) / 32768.0f;
                            } else if (bps == 3) {
                                int32_t s24 = (static_cast<int32_t>(p[0]) << 8) | (static_cast<int32_t>(p[1]) << 16) | (static_cast<int32_t>(p[2]) << 24);
                                v = static_cast<float>(s24) / 2147483648.0f;
                            } else if (bps == 4) {
                                int32_t s32 = 0; std::memcpy(&s32, p, 4);
                                v = static_cast<float>(static_cast<double>(s32) / 2147483648.0);
                            }
                            fbuf[i] = v;
                        }
                        push_window(fbuf, got, ch);
                    }
                }
            }
            fclose(fp);
        }
    }

    if (block_rms.empty() || global_n == 0 || global_peak <= 1e-7) return res;
    std::vector<double> sorted_rms = block_rms;
    std::sort(sorted_rms.begin(), sorted_rms.end(), std::greater<double>());
    size_t top_n = std::max<size_t>(1, sorted_rms.size() / 5);
    double top_sq = 0.0;
    for (size_t i = 0; i < top_n; ++i) top_sq += sorted_rms[i] * sorted_rms[i];
    double rms_top = std::sqrt(top_sq / static_cast<double>(top_n));
    double overall_rms = std::sqrt(global_sq / static_cast<double>(global_n));
    res.true_peak_db = std::round((20.0 * std::log10(std::max(1e-7, global_peak))) * 100.0) / 100.0;
    res.rms_db       = std::round((20.0 * std::log10(std::max(1e-7, overall_rms))) * 100.0) / 100.0;
    double dr        = 20.0 * std::log10(std::max(1e-7, global_peak) / std::max(1e-7, rms_top));
    res.dr_score     = std::round(std::clamp(dr, 1.0, 28.0) * 10.0) / 10.0;
    res.ok           = true;
    return res;
}

void DesktopAudioEngine::write_pcm_to_wasapi(uint8_t* dst, const int32_t* src_s32, uint32_t frames, const WasapiStreamFormat& fmt) {
    push_waveform_s32(src_s32, frames);
    const bool hw_vol = use_hw_endpoint_vol_.load(std::memory_order_relaxed);
    const bool is_muted = muted_.load(std::memory_order_relaxed);
    const double rg_lin = replay_gain_linear_.load(std::memory_order_relaxed);
    const bool apply_rg = (std::abs(rg_lin - 1.0) > 1e-4);
    const bool apply_sw_vol = (!hw_vol && (is_muted || volume_percent_.load(std::memory_order_relaxed) < 100)) || apply_rg;
    const double base_gain = (!hw_vol && (is_muted || volume_percent_.load(std::memory_order_relaxed) < 100))
        ? (is_muted ? 0.0 : volume_gain_.load(std::memory_order_relaxed))
        : 1.0;
    const double gain = base_gain * rg_lin;

    int32_t* active_src = const_cast<int32_t*>(src_s32);
    if (eq_.is_enabled()) {
        render_raw_.resize(frames * 2 * sizeof(int32_t));
        auto* eq_out = reinterpret_cast<int32_t*>(render_raw_.data());
        eq_.process_to_s32(reinterpret_cast<const uint8_t*>(src_s32), eq_out, frames, 2, 4);
        active_src = eq_out;
    }
    if (crossfeed_mode_.load(std::memory_order_relaxed) > 0) {
        if (active_src == src_s32) {
            render_raw_.resize(frames * 2 * sizeof(int32_t));
            std::memcpy(render_raw_.data(), src_s32, frames * 2 * sizeof(int32_t));
            active_src = reinterpret_cast<int32_t*>(render_raw_.data());
        }
        apply_crossfeed_s32(active_src, frames);
    }

    const uint16_t out_ch = fmt.channels;
    for (uint32_t i = 0; i < frames; ++i) {
        int32_t l = active_src[i * 2 + 0];
        int32_t r = active_src[i * 2 + 1];
        if (apply_sw_vol) {
            l = clamp_s32(static_cast<double>(l) * gain);
            r = clamp_s32(static_cast<double>(r) * gain);
        }

        for (uint16_t c = 0; c < out_ch; ++c) {
            int32_t v = (c == 0) ? l : (c == 1 ? r : 0);
            if (fmt.is_float && fmt.container_bits == 32) {
                float fv = static_cast<float>(static_cast<double>(v) / 2147483648.0);
                std::memcpy(dst, &fv, 4);
                dst += 4;
            } else if (fmt.container_bits == 32) {
                std::memcpy(dst, &v, 4);
                dst += 4;
            } else if (fmt.container_bits == 24) {
                dst[0] = static_cast<uint8_t>((v >> 8) & 0xFF);
                dst[1] = static_cast<uint8_t>((v >> 16) & 0xFF);
                dst[2] = static_cast<uint8_t>((v >> 24) & 0xFF);
                dst += 3;
            } else if (fmt.container_bits == 16) {
                int16_t s16 = static_cast<int16_t>(v >> 16);
                std::memcpy(dst, &s16, 2);
                dst += 2;
            }
        }
    }
}

uint32_t DesktopAudioEngine::resample_pcm_s32_locked(int32_t* dst_interleaved, uint32_t frames, uint32_t out_rate_hz, bool& out_ended) {
    out_ended = false;
    if (frames == 0 || source_rate_hz_ == 0 || out_rate_hz == 0) return 0;
    const double ratio = static_cast<double>(source_rate_hz_) / static_cast<double>(out_rate_hz);
    constexpr size_t kChunk = 2048;
    constexpr size_t kKeep  = kSincTaps; // kSincHalf * 2

    if (resample_in_frames_ == 0) {
        resample_in_.assign((kKeep + kChunk) * 2, 0);
        size_t got = read_pcm_s32_locked(resample_in_.data() + kKeep * 2, kChunk);
        if (got < kChunk && try_swap_gapless_locked()) {
            got += read_pcm_s32_locked(resample_in_.data() + (kKeep + got) * 2, kChunk - got);
        }
        if (got == 0) {
            out_ended = true;
            return 0;
        }
        resample_in_frames_ = kKeep + got;
        resample_pos_ = static_cast<double>(kSincHalf - 1);
    }

    uint32_t produced = 0;
    while (produced < frames) {
        size_t idx0 = static_cast<size_t>(resample_pos_);
        while (idx0 + static_cast<size_t>(kSincHalf) >= resample_in_frames_) {
            if (resample_in_frames_ < kKeep) {
                out_ended = true;
                return produced;
            }
            size_t tail_start = resample_in_frames_ - kKeep;
            std::memmove(resample_in_.data(), resample_in_.data() + tail_start * 2, kKeep * 2 * sizeof(int32_t));
            resample_pos_ -= static_cast<double>(tail_start);
            if (resample_pos_ < static_cast<double>(kSincHalf - 1)) {
                resample_pos_ = static_cast<double>(kSincHalf - 1);
            }
            resample_in_.resize((kKeep + kChunk) * 2);
            size_t got = read_pcm_s32_locked(resample_in_.data() + kKeep * 2, kChunk);
            if (got < kChunk && try_swap_gapless_locked()) {
                got += read_pcm_s32_locked(resample_in_.data() + (kKeep + got) * 2, kChunk - got);
            }
            resample_in_frames_ = kKeep + got;
            idx0 = static_cast<size_t>(resample_pos_);
            if (got == 0) {
                out_ended = true;
                return produced;
            }
        }

        double frac = resample_pos_ - static_cast<double>(idx0);
        int phase = static_cast<int>(frac * static_cast<double>(kSincPhases));
        if (phase >= kSincPhases) phase = kSincPhases - 1;
        const double* taps = sinc_table_.data() + static_cast<size_t>(phase) * kSincTaps;
        const int32_t* base = resample_in_.data() + (idx0 - (kSincHalf - 1)) * 2;
        double acc_l = 0.0, acc_r = 0.0;
        for (int t = 0; t < kSincTaps; ++t) {
            double c = taps[t];
            acc_l += static_cast<double>(base[t * 2 + 0]) * c;
            acc_r += static_cast<double>(base[t * 2 + 1]) * c;
        }
        dst_interleaved[produced * 2 + 0] = clamp_s32(acc_l);
        dst_interleaved[produced * 2 + 1] = clamp_s32(acc_r);
        resample_pos_ += ratio;
        ++produced;
    }
    return produced;
}

size_t DesktopAudioEngine::generate_pcm_to_dsd_dop_pairs_locked(uint8_t* dst_dop_pairs, size_t dop_frames, uint32_t dsd_rate_hz) {
    if (dop_frames == 0 || source_rate_hz_ == 0 || dsd_rate_hz == 0) return 0;
    const double step = static_cast<double>(source_rate_hz_) / static_cast<double>(dsd_rate_hz);
    const double rg_lin = replay_gain_linear_.load(std::memory_order_relaxed);
    const double scale = (0.50 / 2147483648.0) * rg_lin; // -6 dB SACD headroom
    size_t produced = 0;
    while (produced < dop_frames) {
        uint8_t bL0 = 0, bL1 = 0, bR0 = 0, bR1 = 0;
        bool eof_hit = false;
        for (int bit = 0; bit < 16; ++bit) {
            sdm_.phase += step;
            while (sdm_.phase >= 1.0) {
                sdm_.phase -= 1.0;
                if (sdm_.pcm_idx >= sdm_.pcm_avail) {
                    constexpr size_t kChunk = 1024;
                    sdm_.pcm_buf.resize(kChunk * 2);
                    size_t got = read_pcm_s32_locked(sdm_.pcm_buf.data(), kChunk);
                    if (got < kChunk && try_swap_gapless_locked()) {
                        got += read_pcm_s32_locked(sdm_.pcm_buf.data() + got * 2, kChunk - got);
                    }
                    sdm_.pcm_idx = 0;
                    sdm_.pcm_avail = got;
                    if (got == 0) { eof_hit = true; break; }
                }
                sdm_.prev_s[0] = sdm_.cur_s[0];
                sdm_.prev_s[1] = sdm_.cur_s[1];
                sdm_.cur_s[0] = static_cast<double>(sdm_.pcm_buf[sdm_.pcm_idx * 2 + 0]) * scale;
                sdm_.cur_s[1] = static_cast<double>(sdm_.pcm_buf[sdm_.pcm_idx * 2 + 1]) * scale;
                ++sdm_.pcm_idx;
            }
            if (eof_hit) break;
            const double f = sdm_.phase;
            uint8_t out_bits[2]{0, 0};
            for (int c = 0; c < 2; ++c) {
                double x = sdm_.prev_s[c] * (1.0 - f) + sdm_.cur_s[c] * f;
                double e1 = x - sdm_.q[c];
                sdm_.i1[c] = std::clamp(sdm_.i1[c] + e1 * 0.5, -1.5, 1.5);
                double e2 = sdm_.i1[c] - sdm_.q[c];
                sdm_.i2[c] = std::clamp(sdm_.i2[c] + e2 * 0.5, -1.5, 1.5);
                uint8_t b = (sdm_.i2[c] >= 0.0) ? 1u : 0u;
                sdm_.q[c] = b ? 1.0 : -1.0;
                out_bits[c] = b;
            }
            if (bit < 8) {
                bL0 = static_cast<uint8_t>((bL0 << 1) | out_bits[0]);
                bR0 = static_cast<uint8_t>((bR0 << 1) | out_bits[1]);
            } else {
                bL1 = static_cast<uint8_t>((bL1 << 1) | out_bits[0]);
                bR1 = static_cast<uint8_t>((bR1 << 1) | out_bits[1]);
            }
        }
        if (eof_hit) break;
        dst_dop_pairs[produced * 4 + 0] = bL0;
        dst_dop_pairs[produced * 4 + 1] = bL1;
        dst_dop_pairs[produced * 4 + 2] = bR0;
        dst_dop_pairs[produced * 4 + 3] = bR1;
        ++produced;
    }
    return produced;
}

bool DesktopAudioEngine::render_wasapi(uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt) {
    const bool is_dop = active_is_dop_.load(std::memory_order_acquire);
    if (paused_.load(std::memory_order_acquire) || state_.load(std::memory_order_acquire) != PlaybackState::PLAYING) {
        if (is_dop) {
            dop_packer_.pack_silence(dst, frames, 2, static_cast<uint8_t>(fmt.container_bits / 8));
            return true;
        }
        return false;
    }

    std::unique_lock<std::mutex> lock(decoder_mutex_, std::try_to_lock);
    if (!lock.owns_lock()) {
        if (is_dop) {
            dop_packer_.pack_silence(dst, frames, 2, static_cast<uint8_t>(fmt.container_bits / 8));
            return true;
        }
        return false;
    }

    const bool is_sdm = active_pcm_to_dsd_.load(std::memory_order_acquire);
    if (is_dop && (dsd_reader_ || is_sdm)) {
        dsd_scratch_.resize(frames * 4);
        size_t got = is_sdm
            ? generate_pcm_to_dsd_dop_pairs_locked(dsd_scratch_.data(), frames, active_sdm_dsd_rate_.load(std::memory_order_relaxed))
            : dsd_reader_->read_dop_pairs_msb(dsd_scratch_.data(), frames);
        uint8_t subslot = static_cast<uint8_t>(fmt.container_bits / 8);
        if (got > 0) {
            push_waveform_dsd(dsd_scratch_.data(), static_cast<uint32_t>(got));
            dop_packer_.pack(dsd_scratch_.data(), dst, got, 2, subslot);
            if (!is_sdm && dsd_reader_) position_sec_.store(dsd_reader_->current_position_seconds(), std::memory_order_relaxed);
        }
        if (got < frames) {
            dop_packer_.pack_silence(dst + got * 2 * subslot, frames - got, 2, subslot);
            state_.store(PlaybackState::ENDED, std::memory_order_release);
        }
        return true;
    }

    render_s32_.resize(frames * 2);
    if (dj_intro_active_.load(std::memory_order_acquire)) {
        render_dj_epic_intro_locked(render_s32_.data(), frames, fmt.sample_rate_hz);
        write_pcm_to_wasapi(dst, render_s32_.data(), frames, fmt);
        return true;
    }
    const bool is_dj_mix = dj_mixing_.load(std::memory_order_acquire);
    if (source_rate_hz_ == fmt.sample_rate_hz || source_rate_hz_ == 0) {
        size_t got = read_pcm_s32_locked(render_s32_.data(), frames);
        if (!is_dj_mix && got < frames && try_swap_gapless_locked()) {
            got += read_pcm_s32_locked(render_s32_.data() + got * 2, frames - got);
        }
        bool a_ended = (got < frames);
        if (a_ended) {
            std::memset(render_s32_.data() + got * 2, 0, (frames - got) * 2 * sizeof(int32_t));
        }
        if (is_dj_mix) {
            apply_dj_mix_locked(render_s32_.data(), frames, fmt.sample_rate_hz, a_ended);
        }
        apply_dj_live_fx_locked(render_s32_.data(), frames, fmt.sample_rate_hz);
        if (a_ended) {
            state_.store(PlaybackState::ENDED, std::memory_order_release);
            if (got == 0 && !is_dj_mix) return false;
        }
        write_pcm_to_wasapi(dst, render_s32_.data(), frames, fmt);
        return true;
    }

    bool ended = false;
    uint32_t produced = resample_pcm_s32_locked(render_s32_.data(), frames, fmt.sample_rate_hz, ended);
    if (produced < frames) {
        std::memset(render_s32_.data() + produced * 2, 0, (frames - produced) * 2 * sizeof(int32_t));
    }
    if (is_dj_mix) {
        apply_dj_mix_locked(render_s32_.data(), frames, fmt.sample_rate_hz, ended);
    }
    apply_dj_live_fx_locked(render_s32_.data(), frames, fmt.sample_rate_hz);
    if (produced < frames && !is_dj_mix) {
        if (ended) state_.store(PlaybackState::ENDED, std::memory_order_release);
        if (produced == 0) return false;
    } else if (ended) {
        state_.store(PlaybackState::ENDED, std::memory_order_release);
    }

    write_pcm_to_wasapi(dst, render_s32_.data(), frames, fmt);
    return true;
}

bool DesktopAudioEngine::render_asio(void* const* ch_bufs, uint32_t frames, const AsioStreamFormat& fmt) {
    if (!ch_bufs || !ch_bufs[0] || !ch_bufs[1] || frames == 0) return false;

#ifdef _WIN32
    // Asegurar COM inicializado en el hilo de callback ASIO (necesario para Media Foundation MP3/AAC)
    thread_local bool tls_com_ready = false;
    if (!tls_com_ready) {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        tls_com_ready = true;
    }
#endif

    auto bytes_per_sample = [](int32_t st) -> size_t {
        switch (st) {
            case 16: return 2; // ASIOSTInt16LSB
            case 17: return 3; // ASIOSTInt24LSB
            case 18: case 19: case 21: case 22: case 23: case 24: return 4;
            case 20: return 8; // ASIOSTFloat64LSB
            default: return 2;
        }
    };

    auto write_sample_to_buf = [](void* base, uint32_t idx, int32_t s32, int32_t st) {
        switch (st) {
            case 16: { // ASIOSTInt16LSB
                static_cast<int16_t*>(base)[idx] = static_cast<int16_t>(s32 >> 16);
                break;
            }
            case 17: { // ASIOSTInt24LSB (3 bytes empaquetados LE)
                auto* b = static_cast<uint8_t*>(base) + static_cast<size_t>(idx) * 3;
                b[0] = static_cast<uint8_t>((s32 >> 8) & 0xFF);
                b[1] = static_cast<uint8_t>((s32 >> 16) & 0xFF);
                b[2] = static_cast<uint8_t>((s32 >> 24) & 0xFF);
                break;
            }
            case 18: { // ASIOSTInt32LSB
                static_cast<int32_t*>(base)[idx] = s32;
                break;
            }
            case 19: { // ASIOSTFloat32LSB
                static_cast<float*>(base)[idx] = static_cast<float>(static_cast<double>(s32) / 2147483648.0);
                break;
            }
            case 20: { // ASIOSTFloat64LSB
                static_cast<double*>(base)[idx] = static_cast<double>(s32) / 2147483648.0;
                break;
            }
            case 21: { // ASIOSTInt32LSB16 (right-aligned in 32-bit)
                static_cast<int32_t*>(base)[idx] = (s32 >> 16);
                break;
            }
            case 22: { // ASIOSTInt32LSB18
                static_cast<int32_t*>(base)[idx] = (s32 >> 14);
                break;
            }
            case 23: { // ASIOSTInt32LSB20
                static_cast<int32_t*>(base)[idx] = (s32 >> 12);
                break;
            }
            case 24: { // ASIOSTInt32LSB24 (24-bit en los 24 LSBs de int32)
                static_cast<int32_t*>(base)[idx] = (s32 >> 8);
                break;
            }
            default: {
                static_cast<int16_t*>(base)[idx] = static_cast<int16_t>(s32 >> 16);
                break;
            }
        }
    };

    const bool is_dop = active_is_dop_.load(std::memory_order_acquire);

    auto write_silence = [&]() {
        if (fmt.is_native_dsd) {
            std::memset(ch_bufs[0], 0x69, frames / 8);
            std::memset(ch_bufs[1], 0x69, frames / 8);
        } else if (is_dop) {
            // Silencio DoP válido (marcador 0x05/0xFA + 0x6969)
            for (uint32_t i = 0; i < frames; ++i) {
                uint8_t mk = (i & 1) ? 0xFA : 0x05;
                int32_t w = static_cast<int32_t>((static_cast<uint32_t>(mk) << 24) | (0x69u << 16) | (0x69u << 8));
                write_sample_to_buf(ch_bufs[0], i, w, fmt.sample_type);
                write_sample_to_buf(ch_bufs[1], i, w, fmt.sample_type);
            }
        } else {
            size_t bsz = static_cast<size_t>(frames) * bytes_per_sample(fmt.sample_type);
            std::memset(ch_bufs[0], 0, bsz);
            std::memset(ch_bufs[1], 0, bsz);
        }
    };

    if (paused_.load(std::memory_order_acquire) || state_.load(std::memory_order_acquire) != PlaybackState::PLAYING) {
        write_silence();
        return true;
    }

    std::unique_lock<std::mutex> lock(decoder_mutex_, std::try_to_lock);
    if (!lock.owns_lock()) {
        write_silence();
        return true;
    }

    const bool is_sdm = active_pcm_to_dsd_.load(std::memory_order_acquire);
    if (fmt.is_native_dsd && (dsd_reader_ || is_sdm)) {
        size_t dop_frames = frames / 16;
        dsd_scratch_.resize(dop_frames * 4);
        size_t got = is_sdm
            ? generate_pcm_to_dsd_dop_pairs_locked(dsd_scratch_.data(), dop_frames, active_sdm_dsd_rate_.load(std::memory_order_relaxed))
            : dsd_reader_->read_dop_pairs_msb(dsd_scratch_.data(), dop_frames);
        auto* dstL = static_cast<uint8_t*>(ch_bufs[0]);
        auto* dstR = static_cast<uint8_t*>(ch_bufs[1]);
        for (size_t i = 0; i < got; ++i) {
            const uint8_t* p = dsd_scratch_.data() + i * 4;
            if (fmt.dsd_lsb_first) {
                dstL[i * 2 + 0] = hifi::dsd::kBitReverseLut[p[0]];
                dstL[i * 2 + 1] = hifi::dsd::kBitReverseLut[p[1]];
                dstR[i * 2 + 0] = hifi::dsd::kBitReverseLut[p[2]];
                dstR[i * 2 + 1] = hifi::dsd::kBitReverseLut[p[3]];
            } else {
                dstL[i * 2 + 0] = p[0]; dstL[i * 2 + 1] = p[1];
                dstR[i * 2 + 0] = p[2]; dstR[i * 2 + 1] = p[3];
            }
        }
        if (got > 0) push_waveform_dsd(dsd_scratch_.data(), static_cast<uint32_t>(got));
        if (got < dop_frames) {
            std::memset(dstL + got * 2, 0x69, (dop_frames - got) * 2);
            std::memset(dstR + got * 2, 0x69, (dop_frames - got) * 2);
            state_.store(PlaybackState::ENDED, std::memory_order_release);
        }
        if (!is_sdm && dsd_reader_) position_sec_.store(dsd_reader_->current_position_seconds(), std::memory_order_relaxed);
        return true;
    }

    if (is_dop && (dsd_reader_ || is_sdm)) {
        dsd_scratch_.resize(static_cast<size_t>(frames) * 4);
        size_t got = is_sdm
            ? generate_pcm_to_dsd_dop_pairs_locked(dsd_scratch_.data(), frames, active_sdm_dsd_rate_.load(std::memory_order_relaxed))
            : dsd_reader_->read_dop_pairs_msb(dsd_scratch_.data(), frames);
        render_raw_.resize(static_cast<size_t>(frames) * 2 * 4);
        if (got > 0) {
            push_waveform_dsd(dsd_scratch_.data(), static_cast<uint32_t>(got));
            dop_packer_.pack(dsd_scratch_.data(), render_raw_.data(), got, 2, 4);
            if (!is_sdm && dsd_reader_) position_sec_.store(dsd_reader_->current_position_seconds(), std::memory_order_relaxed);
        }
        if (got < frames) {
            dop_packer_.pack_silence(render_raw_.data() + got * 8, frames - got, 2, 4);
            state_.store(PlaybackState::ENDED, std::memory_order_release);
        }
        const auto* packed = reinterpret_cast<const int32_t*>(render_raw_.data());
        for (uint32_t i = 0; i < frames; ++i) {
            write_sample_to_buf(ch_bufs[0], i, packed[i * 2 + 0], fmt.sample_type);
            write_sample_to_buf(ch_bufs[1], i, packed[i * 2 + 1], fmt.sample_type);
        }
        return true;
    }

    render_s32_.resize(static_cast<size_t>(frames) * 2);
    size_t got = 0;
    bool resamp_ended = false;
    const bool is_dj_mix_asio = dj_mixing_.load(std::memory_order_acquire);
    if (dj_intro_active_.load(std::memory_order_acquire)) {
        render_dj_epic_intro_locked(render_s32_.data(), frames, fmt.sample_rate_hz);
        got = frames;
    } else if (source_rate_hz_ == fmt.sample_rate_hz || source_rate_hz_ == 0) {
        got = read_pcm_s32_locked(render_s32_.data(), frames);
        if (!is_dj_mix_asio && got < frames && try_swap_gapless_locked()) {
            got += read_pcm_s32_locked(render_s32_.data() + got * 2, frames - got);
        }
        resamp_ended = (got < frames);
    } else {
        got = resample_pcm_s32_locked(render_s32_.data(), frames, fmt.sample_rate_hz, resamp_ended);
    }
    if (got < frames) {
        std::memset(render_s32_.data() + got * 2, 0, (frames - got) * 2 * sizeof(int32_t));
    }
    if (!dj_intro_active_.load(std::memory_order_acquire)) {
        if (is_dj_mix_asio) {
            apply_dj_mix_locked(render_s32_.data(), frames, fmt.sample_rate_hz, resamp_ended);
            got = frames;
        }
        apply_dj_live_fx_locked(render_s32_.data(), frames, fmt.sample_rate_hz);
    }

    int32_t* active_src = render_s32_.data();
    push_waveform_s32(active_src, frames);
    if (eq_.is_enabled()) {
        render_raw_.resize(static_cast<size_t>(frames) * 2 * sizeof(int32_t));
        auto* eq_out = reinterpret_cast<int32_t*>(render_raw_.data());
        eq_.process_to_s32(reinterpret_cast<const uint8_t*>(render_s32_.data()), eq_out, frames, 2, 4);
        active_src = eq_out;
    }
    if (crossfeed_mode_.load(std::memory_order_relaxed) > 0) {
        apply_crossfeed_s32(active_src, frames);
    }

    const bool is_muted = muted_.load(std::memory_order_relaxed);
    const double rg_lin = replay_gain_linear_.load(std::memory_order_relaxed);
    const bool apply_rg = (std::abs(rg_lin - 1.0) > 1e-4);
    const double base_gain = is_muted ? 0.0 : volume_gain_.load(std::memory_order_relaxed);
    const double gain = base_gain * rg_lin;
    const bool apply_vol = is_muted || volume_percent_.load(std::memory_order_relaxed) < 100 || apply_rg;

    for (uint32_t i = 0; i < frames; ++i) {
        int32_t l = active_src[i * 2 + 0];
        int32_t r = active_src[i * 2 + 1];
        if (apply_vol) {
            l = clamp_s32(static_cast<double>(l) * gain);
            r = clamp_s32(static_cast<double>(r) * gain);
        }
        write_sample_to_buf(ch_bufs[0], i, l, fmt.sample_type);
        write_sample_to_buf(ch_bufs[1], i, r, fmt.sample_type);
    }
    if (got < frames) state_.store(PlaybackState::ENDED, std::memory_order_release);
    return true;
}

PlaybackStatus DesktopAudioEngine::get_status() const {
    // 100% LOCK-FREE respecto a lifecycle_mutex_ y decoder_mutex_ (jamás se congela)
    PlaybackStatus st{};
    st.state            = state_.load(std::memory_order_acquire);
    st.is_dsd           = active_is_dsd_.load(std::memory_order_relaxed);
    st.is_dop           = active_is_dop_.load(std::memory_order_relaxed);
    st.is_native_dsd    = active_is_native_dsd_.load(std::memory_order_relaxed);
    st.is_live_stream   = is_live_stream_.load(std::memory_order_relaxed);
    st.is_exclusive     = active_is_exclusive_.load(std::memory_order_relaxed);
    st.is_bit_perfect   = active_is_bit_perfect_.load(std::memory_order_relaxed);
    st.source_rate_hz   = active_src_rate_.load(std::memory_order_relaxed);
    st.output_rate_hz   = active_out_rate_.load(std::memory_order_relaxed);
    st.source_bits      = active_src_bits_.load(std::memory_order_relaxed);
    st.output_bits      = active_out_bits_.load(std::memory_order_relaxed);
    st.channels         = active_channels_.load(std::memory_order_relaxed);
    st.position_seconds = position_sec_.load(std::memory_order_relaxed);
    st.duration_seconds = duration_atomic_.load(std::memory_order_relaxed);
    st.volume_percent   = volume_percent_.load(std::memory_order_relaxed);
    st.volume_db        = volume_db_.load(std::memory_order_relaxed);
    st.muted            = muted_.load(std::memory_order_relaxed);
    st.volume_mode      = use_hw_endpoint_vol_.load(std::memory_order_relaxed) ? "HW WASAPI" : "SW 64-bit";
    st.callbacks        = asio_.is_running() ? asio_.callbacks_completed() : wasapi_.callbacks_completed();
    st.underruns        = wasapi_.is_running() ? wasapi_.underrun_count() : 0;

    std::lock_guard<std::mutex> ml(meta_mutex_);
    st.format_label    = format_label_;
    st.transport_label = transport_label_;
    st.device_name     = active_device_name_;
    st.last_error      = last_error_;
    return st;
}

std::string DesktopAudioEngine::get_sacd_album_json() const {
    std::lock_guard<std::mutex> dec_lock(const_cast<std::mutex&>(decoder_mutex_));
    return cached_sacd_json_;
}

std::string DesktopAudioEngine::probe_sacd_iso_json(const std::string& utf8_path) const {
    // path helper via win_posix_compat.h
    int fd = hifi_open_rdonly_utf8(utf8_path);
    if (fd < 0) return {};
    hifi::dsd::SacdIsoReader reader;
    std::string json;
    if (reader.open(fd)) {
        json = reader.album_metadata().to_json(0);
    }
    hifi_close_fd(fd);
    return json;
}

} // namespace hifi::win
