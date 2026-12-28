// ═══════════════════════════════════════════════════════════════════════
// jni_bridge.cpp — Puente JNI entre Kotlin y el motor USB/UAC2 en C++20
// ═══════════════════════════════════════════════════════════════════════
//
// Expone a com.hifi.dacplayer.nativeaudio.NativeUsbBridge:
//  - Fase 2: Apertura del fd USB, parseo UAC2 y control de Clock Source.
//  - Fase 3: Motor de audio isócrono UAC2 (start/stop, escritura PCM
//            Bit-Perfect al RingBuffer lock-free, tono de prueba y stats).
// ═══════════════════════════════════════════════════════════════════════

#include <jni.h>
#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cmath>
#include <cstring>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

#define DR_FLAC_NO_STDIO
#include "third_party/dr_flac.h"

#include "audio/audio_engine.h"
#include "audio/flac_player.h"
#include "audio/parametric_eq.h"
#include "audio/wav_player.h"
#include "dsd/dff_reader.h"
#include "dsd/dsd_player.h"
#include "dsd/dsf_reader.h"
#include "dsd/sacd_iso_reader.h"
#include "logging.h"
#include <unistd.h>
#include "usb/uac2_parser.h"
#include "usb/uac2_types.h"
#include "usb/usb_device.h"
#include "usb/usb_types.h"

namespace {

struct NativeUsbSession {
    std::mutex mutex;
    hifi::usb::UsbDevice device;
    std::optional<hifi::uac2::DeviceCapabilities> capabilities;
    uint8_t ac_interface_num = 0;
    hifi::audio::AudioEngine engine;
    hifi::dsd::DsdPlayer dsd_player;
    hifi::audio::WavPlayer wav_player;
    hifi::audio::FlacPlayer flac_player;

    void stop_all_players() {
        dsd_player.stop();
        wav_player.stop();
        flac_player.stop();
    }
};

NativeUsbSession g_session;
hifi::audio::ParametricEq64 g_system_eq;

bool parse_eq_bands_from_jni(
    JNIEnv* env,
    jintArray band_types,
    jdoubleArray band_freqs,
    jdoubleArray band_gains,
    jdoubleArray band_qs,
    jbooleanArray band_enabled,
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands>& out_cfg)
{
    constexpr size_t N = hifi::audio::ParametricEq64::kNumBands;
    if (!band_types || !band_freqs || !band_gains || !band_qs || !band_enabled) {
        return false;
    }
    if (env->GetArrayLength(band_types) < static_cast<jsize>(N) ||
        env->GetArrayLength(band_freqs) < static_cast<jsize>(N) ||
        env->GetArrayLength(band_gains) < static_cast<jsize>(N) ||
        env->GetArrayLength(band_qs) < static_cast<jsize>(N) ||
        env->GetArrayLength(band_enabled) < static_cast<jsize>(N))
    {
        return false;
    }

    jint types[N]{};
    jdouble freqs[N]{};
    jdouble gains[N]{};
    jdouble qs[N]{};
    jboolean en[N]{};

    env->GetIntArrayRegion(band_types, 0, N, types);
    env->GetDoubleArrayRegion(band_freqs, 0, N, freqs);
    env->GetDoubleArrayRegion(band_gains, 0, N, gains);
    env->GetDoubleArrayRegion(band_qs, 0, N, qs);
    env->GetBooleanArrayRegion(band_enabled, 0, N, en);

    for (size_t i = 0; i < N; ++i) {
        out_cfg[i].enabled = (en[i] == JNI_TRUE);
        const int t = types[i];
        out_cfg[i].type = (t >= 0 && t <= 4)
            ? static_cast<hifi::audio::EqFilterType>(t)
            : hifi::audio::EqFilterType::PEAK;
        out_cfg[i].freq_hz = freqs[i];
        out_cfg[i].gain_db = gains[i];
        out_cfg[i].q       = qs[i];
    }
    return true;
}

uint8_t find_ac_interface_number(const hifi::usb::UsbDevice& device) {
    auto config_data = device.config_descriptor_raw();
    size_t offset = 0;

    while (offset + 2 <= config_data.size()) {
        uint8_t len  = config_data[offset];
        uint8_t type = config_data[offset + 1];

        if (len < 2 || offset + len > config_data.size()) break;

        if (type == hifi::usb::USB_DT_INTERFACE &&
            len >= sizeof(hifi::usb::InterfaceDescriptor))
        {
            const auto* iface = reinterpret_cast<const hifi::usb::InterfaceDescriptor*>(
                config_data.data() + offset);
            if (iface->bInterfaceClass == hifi::usb::USB_CLASS_AUDIO &&
                iface->bInterfaceSubClass == hifi::usb::USB_SUBCLASS_AUDIO_CONTROL)
            {
                return iface->bInterfaceNumber;
            }
        }
        offset += len;
    }

    return 0;
}

} // anonymous namespace

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* /*vm*/, void* /*reserved*/) {
    LOGI("libhifi_native.so loaded (C++20 UAC2 Isochronous Engine)");
    return JNI_VERSION_1_6;
}

extern "C" {

// ═══════════════════════════════════════════════════════════════════════
// Fase 2 — Dispositivo USB, Descriptores UAC2 y Reloj
// ═══════════════════════════════════════════════════════════════════════

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeOpenDevice(
    JNIEnv* env,
    jobject /*thiz*/,
    jint fd,
    jbyteArray raw_descriptors)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    LOGI("JNI nativeOpenDevice(fd=%d, hasRawDesc=%s)",
         fd, raw_descriptors != nullptr ? "true" : "false");
    if (fd < 0) {
        LOGE("Invalid file descriptor: %d", fd);
        return JNI_FALSE;
    }

    g_session.stop_all_players();
    g_session.engine.stop_stream();
    g_session.device.close();
    g_session.capabilities.reset();
    g_session.ac_interface_num = 0;

    std::vector<uint8_t> raw_copy;
    if (raw_descriptors != nullptr) {
        const jsize len = env->GetArrayLength(raw_descriptors);
        if (len > 0) {
            raw_copy.resize(static_cast<size_t>(len));
            env->GetByteArrayRegion(
                raw_descriptors, 0, len,
                reinterpret_cast<jbyte*>(raw_copy.data())
            );
        }
    }

    if (!g_session.device.open(static_cast<int>(fd), raw_copy)) {
        LOGE("UsbDevice::open() failed for fd=%d", fd);
        return JNI_FALSE;
    }

    g_session.ac_interface_num = find_ac_interface_number(g_session.device);

    hifi::uac2::DeviceCapabilities caps;
    if (!hifi::uac2::Uac2Parser::parse(g_session.device, caps)) {
        LOGW("Uac2Parser::parse() found no valid output audio formats");
        g_session.capabilities = std::move(caps);
        return JNI_FALSE;
    }

    g_session.capabilities = std::move(caps);
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetCapabilitiesJson(
    JNIEnv* env,
    jobject /*thiz*/)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.capabilities.has_value()) {
        return nullptr;
    }

    const std::string json = g_session.capabilities->to_json();
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeCloseDevice(
    JNIEnv* /*env*/,
    jobject /*thiz*/)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    LOGI("JNI nativeCloseDevice()");
    g_session.stop_all_players();
    g_session.engine.stop_stream();
    g_session.device.close();
    g_session.capabilities.reset();
    g_session.ac_interface_num = 0;
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSetSampleRate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint clock_id,
    jint sample_rate)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.device.is_open() || sample_rate <= 0) {
        return JNI_FALSE;
    }

    const uint8_t ac_iface = g_session.ac_interface_num;
    const bool claimed = g_session.device.claim_interface(ac_iface);

    constexpr uint8_t bm_request_type =
        hifi::usb::USB_DIR_OUT | hifi::usb::USB_TYPE_CLASS | hifi::usb::USB_RECIP_INTERFACE;
    constexpr uint8_t b_request = hifi::uac2::UAC2_CUR;
    constexpr uint16_t w_value  = (hifi::uac2::CS_SAM_FREQ_CONTROL << 8);
    const uint16_t w_index      = static_cast<uint16_t>(
        ((clock_id & 0xFF) << 8) | ac_iface);

    uint32_t rate_le = static_cast<uint32_t>(sample_rate);
    int result = g_session.device.control_transfer(
        bm_request_type, b_request, w_value, w_index,
        &rate_le, sizeof(rate_le), 2000
    );

    if (claimed) {
        g_session.device.release_interface(ac_iface);
    }

    return result >= static_cast<int>(sizeof(rate_le)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetSampleRate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint clock_id)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.device.is_open()) {
        return -1;
    }

    const uint8_t ac_iface = g_session.ac_interface_num;
    const bool claimed = g_session.device.claim_interface(ac_iface);

    constexpr uint8_t bm_request_type =
        hifi::usb::USB_DIR_IN | hifi::usb::USB_TYPE_CLASS | hifi::usb::USB_RECIP_INTERFACE;
    constexpr uint8_t b_request = hifi::uac2::UAC2_CUR;
    constexpr uint16_t w_value  = (hifi::uac2::CS_SAM_FREQ_CONTROL << 8);
    const uint16_t w_index      = static_cast<uint16_t>(
        ((clock_id & 0xFF) << 8) | ac_iface);

    uint32_t current_rate = 0;
    int result = g_session.device.control_transfer(
        bm_request_type, b_request, w_value, w_index,
        &current_rate, sizeof(current_rate), 2000
    );

    if (claimed) {
        g_session.device.release_interface(ac_iface);
    }

    return result >= static_cast<int>(sizeof(current_rate))
        ? static_cast<jint>(current_rate)
        : -1;
}

// ═══════════════════════════════════════════════════════════════════════
// Fase 3 — Motor de Audio Isócrono UAC2 + RingBuffer Lock-Free
// ═══════════════════════════════════════════════════════════════════════

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeStartStream(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sample_rate,
    jint bit_depth,
    jint channels,
    jboolean is_dop)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.device.is_open() || !g_session.capabilities.has_value()) {
        LOGE("nativeStartStream: device or capabilities not initialized");
        return JNI_FALSE;
    }

    g_session.stop_all_players();

    hifi::audio::StreamRequest req{};
    req.sample_rate = static_cast<uint32_t>(sample_rate);
    req.bit_depth   = static_cast<uint8_t>(bit_depth);
    req.channels    = static_cast<uint8_t>(channels);
    req.is_dop      = (is_dop == JNI_TRUE);

    const bool ok = g_session.engine.start_stream(
        g_session.device,
        *g_session.capabilities,
        g_session.ac_interface_num,
        req
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeStopStream(
    JNIEnv* /*env*/,
    jobject /*thiz*/)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);
    g_session.stop_all_players();
    g_session.engine.stop_stream();
}

/**
 * Empuja muestras PCM interleaved little-endian al RingBuffer lock-free.
 * NOTA: No toma `g_session.mutex` para mantener el camino del productor
 * completamente libre de contención con consultas de UI/stats.
 */
JNIEXPORT jint JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeWritePcm(
    JNIEnv* env,
    jobject /*thiz*/,
    jbyteArray pcm_buffer,
    jint byte_offset,
    jint frame_count,
    jint bytes_per_sample,
    jint channels)
{
    if (pcm_buffer == nullptr || frame_count <= 0 || bytes_per_sample < 2 ||
        bytes_per_sample > 4 || channels <= 0)
    {
        return 0;
    }

    const jsize array_len = env->GetArrayLength(pcm_buffer);
    const jsize needed_bytes = frame_count * bytes_per_sample * channels;
    if (byte_offset < 0 || byte_offset + needed_bytes > array_len) {
        return 0;
    }

    jboolean is_copy = JNI_FALSE;
    jbyte* raw_ptr = env->GetByteArrayElements(pcm_buffer, &is_copy);
    if (raw_ptr == nullptr) {
        return 0;
    }

    const size_t written = g_session.engine.write_pcm_frames(
        reinterpret_cast<const uint8_t*>(raw_ptr) + byte_offset,
        static_cast<size_t>(frame_count),
        static_cast<uint8_t>(bytes_per_sample)
    );

    env->ReleaseByteArrayElements(pcm_buffer, raw_ptr, JNI_ABORT);
    return static_cast<jint>(written);
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeStartTestTone(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sample_rate,
    jint bit_depth,
    jdouble frequency_hz)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.device.is_open() || !g_session.capabilities.has_value()) {
        LOGE("nativeStartTestTone: device or capabilities not initialized");
        return JNI_FALSE;
    }

    g_session.stop_all_players();

    const bool ok = g_session.engine.start_test_tone(
        g_session.device,
        *g_session.capabilities,
        g_session.ac_interface_num,
        static_cast<uint32_t>(sample_rate),
        static_cast<uint8_t>(bit_depth),
        static_cast<double>(frequency_hz)
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

/**
 * Devuelve un snapshot instantáneo (lock-free) de las métricas del motor.
 */
JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetEngineStatsJson(
    JNIEnv* env,
    jobject /*thiz*/)
{
    const auto stats = g_session.engine.get_stats();
    const std::string json = stats.to_json();
    return env->NewStringUTF(json.c_str());
}

/**
 * Rellena un LongArray(17) pre-alocado sin generar std::string ni JSONObject.
 */
JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFillEngineStats(
    JNIEnv* env,
    jobject /*thiz*/,
    jlongArray out_arr)
{
    if (!out_arr || env->GetArrayLength(out_arr) < 17) return JNI_FALSE;
    const auto st = g_session.engine.get_stats();
    jlong vals[17] = {
        st.running ? 1LL : 0LL,
        st.test_tone_active ? 1LL : 0LL,
        st.is_dop ? 1LL : 0LL,
        st.is_dsd_raw ? 1LL : 0LL,
        static_cast<jlong>(st.target_sample_rate),
        static_cast<jlong>(st.feedback_rate_hz),
        static_cast<jlong>(st.source_bit_depth),
        static_cast<jlong>(st.dac_bit_resolution),
        static_cast<jlong>(st.dac_subslot_bytes),
        static_cast<jlong>(st.channels),
        static_cast<jlong>(st.active_interface),
        static_cast<jlong>(st.active_alt_setting),
        static_cast<jlong>(st.endpoint_address),
        static_cast<jlong>(st.buffer_fill_ratio * 1000000.0f),
        static_cast<jlong>(st.frames_transmitted),
        static_cast<jlong>(st.urbs_completed),
        static_cast<jlong>(st.underrun_events)
    };
    env->SetLongArrayRegion(out_arr, 0, 17, vals);
    return JNI_TRUE;
}

// ═══════════════════════════════════════════════════════════════════════
// Fase 4 — Decodificador DSD (.dsf / .dff) + Empaquetador DoP v1.1
// ═══════════════════════════════════════════════════════════════════════

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativePlayDsdFile(
    JNIEnv* env,
    jobject /*thiz*/,
    jint file_fd)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (file_fd < 0 || !g_session.device.is_open() || !g_session.capabilities.has_value()) {
        LOGE("nativePlayDsdFile: invalid file_fd (%d) or DAC not ready", file_fd);
        return nullptr;
    }

    g_session.wav_player.stop();
    g_session.flac_player.stop();

    const bool ok = g_session.dsd_player.play(
        static_cast<int>(file_fd),
        g_session.device,
        *g_session.capabilities,
        g_session.ac_interface_num,
        g_session.engine
    );

    if (!ok) {
        return nullptr;
    }

    const std::string json = g_session.dsd_player.current_track_info().to_json();
    return env->NewStringUTF(json.c_str());
}

// ═══════════════════════════════════════════════════════════════════════
// Fase 6 — Reproductor unificado (.dsf / .dff DSD Raw & DoP + .wav PCM)
// ═══════════════════════════════════════════════════════════════════════

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativePlayAudioFileTrack(
    JNIEnv* env,
    jobject /*thiz*/,
    jint file_fd,
    jint track_index)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (file_fd < 0 || !g_session.device.is_open() || !g_session.capabilities.has_value()) {
        LOGE("nativePlayAudioFileTrack: invalid fd (%d) or DAC not ready", file_fd);
        return nullptr;
    }

    g_session.stop_all_players();

    char magic[4]{};
    if (pread(static_cast<int>(file_fd), magic, 4, 0) != 4) {
        LOGE("nativePlayAudioFileTrack: cannot read 4-byte magic header");
        return nullptr;
    }

    if (std::memcmp(magic, "RIFF", 4) == 0) {
        const bool ok = g_session.wav_player.play(
            static_cast<int>(file_fd),
            g_session.device,
            *g_session.capabilities,
            g_session.ac_interface_num,
            g_session.engine
        );
        if (!ok) return nullptr;
        const std::string json = g_session.wav_player.status_json();
        return env->NewStringUTF(json.c_str());
    }

    if (std::memcmp(magic, "fLaC", 4) == 0 || std::memcmp(magic, "OggS", 4) == 0) {
        const bool ok = g_session.flac_player.play(
            static_cast<int>(file_fd),
            g_session.device,
            *g_session.capabilities,
            g_session.ac_interface_num,
            g_session.engine
        );
        if (!ok) return nullptr;
        const std::string json = g_session.flac_player.status_json();
        return env->NewStringUTF(json.c_str());
    }

    const bool ok = g_session.dsd_player.play(
        static_cast<int>(file_fd),
        g_session.device,
        *g_session.capabilities,
        g_session.ac_interface_num,
        g_session.engine,
        static_cast<int>(track_index)
    );
    if (!ok) return nullptr;

    const std::string json = g_session.dsd_player.status_json();
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativePlayAudioFile(
    JNIEnv* env,
    jobject thiz,
    jint file_fd)
{
    return Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativePlayAudioFileTrack(
        env, thiz, file_fd, 0);
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetSacdAlbumJson(
    JNIEnv* env,
    jobject /*thiz*/)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);
    const std::string json = g_session.dsd_player.sacd_album_json();
    if (json.empty()) return nullptr;
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeProbeSacdIso(
    JNIEnv* env,
    jobject /*thiz*/,
    jint file_fd)
{
    if (file_fd < 0 || !hifi::dsd::SacdIsoReader::probe_is_sacd_iso(file_fd)) {
        return nullptr;
    }
    hifi::dsd::SacdIsoReader reader;
    if (!reader.open(file_fd)) {
        return nullptr;
    }
    const std::string json = reader.album_metadata().to_json(0);
    reader.close();
    if (json.empty()) return nullptr;
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSetDsdPaused(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jboolean paused)
{
    if (g_session.flac_player.is_active()) {
        g_session.flac_player.set_paused(paused == JNI_TRUE);
    } else if (g_session.wav_player.is_active()) {
        g_session.wav_player.set_paused(paused == JNI_TRUE);
    } else {
        g_session.dsd_player.set_paused(paused == JNI_TRUE);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSeekDsd(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jdouble position_seconds)
{
    if (g_session.flac_player.is_active()) {
        return g_session.flac_player.seek(static_cast<double>(position_seconds))
            ? JNI_TRUE : JNI_FALSE;
    }
    if (g_session.wav_player.is_active()) {
        return g_session.wav_player.seek(static_cast<double>(position_seconds))
            ? JNI_TRUE : JNI_FALSE;
    }
    return g_session.dsd_player.seek(static_cast<double>(position_seconds))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeStopDsd(
    JNIEnv* /*env*/,
    jobject /*thiz*/)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);
    g_session.stop_all_players();
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetDsdStatusJson(
    JNIEnv* env,
    jobject /*thiz*/)
{
    if (g_session.flac_player.is_active()) {
        const std::string json = g_session.flac_player.status_json();
        return env->NewStringUTF(json.c_str());
    }
    if (g_session.wav_player.is_active()) {
        const std::string json = g_session.wav_player.status_json();
        return env->NewStringUTF(json.c_str());
    }
    const std::string json = g_session.dsd_player.status_json();
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetDiagnosticLog(
    JNIEnv* env,
    jobject /*thiz*/)
{
    const std::string log_text = hifi::log::dump_recent_logs();
    return env->NewStringUTF(log_text.c_str());
}

/**
 * Configura el Ecualizador Paramétrico 64-bit en C++20.
 * Puede llamarse en vivo mientras se reproduce sin interrumpir el stream USB.
 */
JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeConfigureEq(
    JNIEnv* env,
    jobject /*thiz*/,
    jboolean enabled,
    jdouble preamp_db,
    jintArray band_types,
    jdoubleArray band_freqs,
    jdoubleArray band_gains,
    jdoubleArray band_qs,
    jbooleanArray band_enabled)
{
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands> cfg{};
    if (!parse_eq_bands_from_jni(env, band_types, band_freqs, band_gains, band_qs, band_enabled, cfg)) {
        return;
    }

    g_session.engine.configure_eq(enabled == JNI_TRUE, static_cast<double>(preamp_db), cfg);
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSetEqSoloBand(
    JNIEnv* /*env*/, jobject /*thiz*/, jint band_idx)
{
    g_session.engine.set_eq_solo_band(static_cast<int>(band_idx));
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqSetSoloBand(
    JNIEnv* /*env*/, jobject /*thiz*/, jint band_idx)
{
    g_system_eq.set_solo_band(static_cast<int>(band_idx));
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqSetSampleRate(
    JNIEnv* /*env*/, jobject /*thiz*/, jint sample_rate)
{
    if (sample_rate > 0) {
        g_system_eq.set_sample_rate(static_cast<uint32_t>(sample_rate));
    }
}

namespace {

struct BiquadLpf {
    double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
    double z1[2] = {0.0, 0.0};
    double z2[2] = {0.0, 0.0};
    void reset() { z1[0] = z1[1] = z2[0] = z2[1] = 0.0; }
    void configure(double fs, double fc, double q) {
        if (fs <= 0.0) fs = 176400.0;
        double w0 = 2.0 * 3.14159265358979323846 * std::min(fc, fs * 0.42) / fs;
        double cw = std::cos(w0), sw = std::sin(w0);
        double alpha = sw / (2.0 * q);
        double a0 = 1.0 + alpha;
        b0 = ((1.0 - cw) * 0.5) / a0;
        b1 = (1.0 - cw) / a0;
        b2 = ((1.0 - cw) * 0.5) / a0;
        a1 = (-2.0 * cw) / a0;
        a2 = (1.0 - alpha) / a0;
        reset();
    }
    inline double process(double x, int ch) {
        double y = b0 * x + z1[ch];
        z1[ch] = b1 * x - a1 * y + z2[ch];
        z2[ch] = b2 * x - a2 * y;
        if (std::abs(z1[ch]) < 1e-30) z1[ch] = 0.0;
        if (std::abs(z2[ch]) < 1e-30) z2[ch] = 0.0;
        return y;
    }
};

struct StereoResampler {
    uint32_t src_rate = 48000;
    uint32_t out_rate = 48000;
    uint8_t channels = 2;
    bool bypass = true;
    bool use_lpf = false;
    double ratio = 1.0;
    double pos = 0.0;
    bool primed = false;
    double h[2][4]{};
    BiquadLpf lpf[2]{};

    void reset() {
        lpf[0].reset();
        lpf[1].reset();
        std::memset(h, 0, sizeof(h));
        pos = 0.0;
        primed = false;
    }

    void configure(uint32_t in_sr, uint32_t out_sr, uint8_t ch) {
        src_rate = std::max<uint32_t>(8000, in_sr);
        out_rate = std::max<uint32_t>(8000, out_sr);
        channels = std::clamp<uint8_t>(ch, 1, 2);
        bypass = (src_rate == out_rate);
        ratio = static_cast<double>(src_rate) / static_cast<double>(out_rate);
        use_lpf = (src_rate > out_rate);
        if (use_lpf) {
            const double fc = std::min(static_cast<double>(out_rate) * 0.43,
                                       static_cast<double>(src_rate) * 0.43);
            lpf[0].configure(static_cast<double>(src_rate), fc, 0.5411961);
            lpf[1].configure(static_cast<double>(src_rate), fc, 1.3065630);
        }
        reset();
    }

    inline void push_frame(double inL, double inR) {
        if (use_lpf) {
            inL = lpf[1].process(lpf[0].process(inL, 0), 0);
            if (channels == 2) {
                inR = lpf[1].process(lpf[0].process(inR, 1), 1);
            } else {
                inR = inL;
            }
        }
        if (!primed) {
            for (int i = 0; i < 4; ++i) {
                h[0][i] = inL;
                h[1][i] = inR;
            }
            pos = 0.0;
            primed = true;
            return;
        }
        h[0][0] = h[0][1]; h[0][1] = h[0][2]; h[0][2] = h[0][3]; h[0][3] = inL;
        h[1][0] = h[1][1]; h[1][1] = h[1][2]; h[1][2] = h[1][3]; h[1][3] = inR;
        pos -= 1.0;
    }

    inline bool can_emit() const {
        return primed && pos < 1.0;
    }

    inline double catmull_rom(const double y[4], double t) const {
        const double a0 = -0.5 * y[0] + 1.5 * y[1] - 1.5 * y[2] + 0.5 * y[3];
        const double a1 = y[0] - 2.5 * y[1] + 2.0 * y[2] - 0.5 * y[3];
        const double a2 = -0.5 * y[0] + 0.5 * y[2];
        const double a3 = y[1];
        const double val = ((a0 * t + a1) * t + a2) * t + a3;
        return std::isfinite(val) ? std::clamp(val, -1.0, 1.0) : 0.0;
    }

    inline void emit_frame(float& outL, float& outR) {
        const double t = std::clamp(pos, 0.0, 1.0);
        outL = static_cast<float>(catmull_rom(h[0], t));
        outR = (channels == 2) ? static_cast<float>(catmull_rom(h[1], t)) : outL;
        pos += ratio;
    }
};

static inline void downmix_to_out(const float* frame, uint32_t src_ch, uint8_t out_ch, double& outL, double& outR) {
    if (src_ch == 1) {
        outL = outR = frame[0];
    } else if (src_ch == 2) {
        outL = frame[0];
        outR = (out_ch == 1) ? frame[0] : frame[1];
    } else if (src_ch == 6) {
        outL = 0.5 * (frame[0] + 0.70710678 * frame[2] + 0.70710678 * frame[4]);
        outR = 0.5 * (frame[1] + 0.70710678 * frame[2] + 0.70710678 * frame[5]);
        if (out_ch == 1) outL = outR = 0.5 * (outL + outR);
    } else {
        double sumL = 0.0, sumR = 0.0;
        uint32_t cntL = 0, cntR = 0;
        for (uint32_t c = 0; c < src_ch; ++c) {
            if ((c & 1u) == 0u) { sumL += frame[c]; ++cntL; }
            else { sumR += frame[c]; ++cntR; }
        }
        outL = (cntL > 0) ? (sumL / static_cast<double>(cntL)) : 0.0;
        outR = (cntR > 0) ? (sumR / static_cast<double>(cntR)) : outL;
        if (out_ch == 1) outL = outR = 0.5 * (outL + outR);
    }
}

static inline void float_to_pcm16_inplace(float* buf, size_t total_samples) {
    auto* dst = reinterpret_cast<int16_t*>(buf);
    for (size_t i = 0; i < total_samples; ++i) {
        const float s = std::isfinite(buf[i]) ? std::clamp(buf[i], -1.0f, 1.0f) : 0.0f;
        dst[i] = static_cast<int16_t>(std::lrintf(s * 32767.0f));
    }
}

static inline void fill_wave64(JNIEnv* env, const float* out_ptr, size_t frames, uint8_t channels, jfloatArray out_wave64) {
    if (out_wave64 == nullptr || frames == 0 || env->GetArrayLength(out_wave64) < 64) return;
    float bins[64]{};
    for (size_t b = 0; b < 64; ++b) {
        const size_t f = std::min((b * frames) / 64, frames - 1);
        const size_t base = f * static_cast<size_t>(channels);
        const float s = (channels >= 2)
            ? (out_ptr[base] + out_ptr[base + 1]) * 0.5f
            : out_ptr[base];
        bins[b] = std::isfinite(s) ? std::clamp(s, -1.0f, 1.0f) : 0.0f;
    }
    env->SetFloatArrayRegion(out_wave64, 0, 64, bins);
}

std::mutex g_sys_resampler_mutex;
StereoResampler g_sys_resampler;
std::vector<float> g_sys_decode_scratch;

struct FlacFdStreamCtx {
    int fd = -1;
    uint64_t size = 0;
    uint64_t pos = 0;
};

struct FlacPcmDecoderHandle {
    std::mutex mutex;
    FlacFdStreamCtx io{};
    drflac* flac = nullptr;
    uint32_t src_rate = 44100;
    uint32_t out_rate = 44100;
    uint32_t src_channels = 2;
    uint32_t bits_per_sample = 16;
    uint8_t out_channels = 2;
    uint64_t total_frames = 0;
    uint64_t frames_read = 0;
    StereoResampler resampler{};
    std::vector<float> src_chunk;
    size_t src_pos = 0;
    size_t src_count = 0;

    ~FlacPcmDecoderHandle() {
        if (flac != nullptr) {
            drflac_close(flac);
            flac = nullptr;
        }
        if (io.fd >= 0) {
            ::close(io.fd);
            io.fd = -1;
        }
    }
};

} // anonymous namespace

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqReset(
    JNIEnv* /*env*/, jobject /*thiz*/)
{
    g_system_eq.reset_states();
    std::lock_guard<std::mutex> lk(g_sys_resampler_mutex);
    g_sys_resampler.reset();
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysResamplerConfigure(
    JNIEnv* /*env*/, jobject /*thiz*/, jint src_rate, jint out_rate, jint out_channels)
{
    if (src_rate <= 0 || out_rate <= 0 || out_channels <= 0) return;
    std::lock_guard<std::mutex> lk(g_sys_resampler_mutex);
    g_sys_resampler.configure(
        static_cast<uint32_t>(src_rate),
        static_cast<uint32_t>(out_rate),
        static_cast<uint8_t>(std::clamp<jint>(out_channels, 1, 2))
    );
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqConfigure(
    JNIEnv* env,
    jobject /*thiz*/,
    jboolean enabled,
    jdouble preamp_db,
    jintArray band_types,
    jdoubleArray band_freqs,
    jdoubleArray band_gains,
    jdoubleArray band_qs,
    jbooleanArray band_enabled)
{
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands> cfg{};
    if (!parse_eq_bands_from_jni(env, band_types, band_freqs, band_gains, band_qs, band_enabled, cfg)) {
        return;
    }
    g_system_eq.configure(enabled == JNI_TRUE, static_cast<double>(preamp_db), cfg);
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqProcessFloat(
    JNIEnv* env,
    jobject /*thiz*/,
    jfloatArray pcm_buffer,
    jint frame_count,
    jint channels)
{
    if (!pcm_buffer || frame_count <= 0 || channels <= 0 || !g_system_eq.is_enabled()) {
        return;
    }
    const jsize len = env->GetArrayLength(pcm_buffer);
    const jlong needed = static_cast<jlong>(frame_count) * static_cast<jlong>(channels);
    if (needed <= 0 || needed > len) return;

    jfloat* data = env->GetFloatArrayElements(pcm_buffer, nullptr);
    if (!data) return;

    g_system_eq.process_float(
        data,
        static_cast<size_t>(frame_count),
        static_cast<uint8_t>(std::min<jint>(channels, 8))
    );

    env->ReleaseFloatArrayElements(pcm_buffer, data, 0);
}

JNIEXPORT jint JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqProcessDirect(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject in_buf,
    jint in_offset,
    jint in_size_bytes,
    jint pcm_encoding,
    jobject out_float_buf,
    jint in_channels,
    jint out_channels,
    jboolean out_is_16bit,
    jfloatArray out_wave64)
{
    if (!in_buf || !out_float_buf || in_offset < 0 || in_size_bytes <= 0 ||
        in_channels <= 0 || in_channels > 8 || out_channels <= 0 || out_channels > 2)
    {
        return 0;
    }

    auto* in_ptr  = static_cast<uint8_t*>(env->GetDirectBufferAddress(in_buf));
    auto* out_ptr = static_cast<float*>(env->GetDirectBufferAddress(out_float_buf));
    const jlong in_cap  = env->GetDirectBufferCapacity(in_buf);
    const jlong out_cap = env->GetDirectBufferCapacity(out_float_buf);
    if (!in_ptr || !out_ptr || in_cap < 0 || out_cap < 0) return 0;
    if (static_cast<jlong>(in_offset) + static_cast<jlong>(in_size_bytes) > in_cap) return 0;

    // Android AudioFormat encoding constants: 4=FLOAT, 21=24BIT_PACKED, 22=32BIT, 2=16BIT
    jlong bytes_per_sample = 2;
    if (pcm_encoding == 4 || pcm_encoding == 22) {
        bytes_per_sample = 4;
    } else if (pcm_encoding == 21) {
        bytes_per_sample = 3;
    }

    const uint32_t src_ch = static_cast<uint32_t>(in_channels);
    const uint8_t dst_ch = static_cast<uint8_t>(out_channels);
    const jlong frame_bytes = static_cast<jlong>(src_ch) * bytes_per_sample;
    const jlong out_frame_bytes = static_cast<jlong>(dst_ch) * static_cast<jlong>(sizeof(float));
    const jlong in_frames_j = static_cast<jlong>(in_size_bytes) / frame_bytes;
    const jlong max_out_frames_j = out_cap / out_frame_bytes;
    if (in_frames_j <= 0 || max_out_frames_j <= 0) return 0;

    const size_t in_frames = static_cast<size_t>(in_frames_j);
    const size_t max_out_frames = static_cast<size_t>(max_out_frames_j);
    const uint8_t* src = in_ptr + in_offset;

    auto decode_samples = [&](float* dst, size_t frames_to_decode) {
        const size_t total_samples = frames_to_decode * src_ch;
        if (pcm_encoding == 4) {
            std::memcpy(dst, src, total_samples * sizeof(float));
        } else if (pcm_encoding == 21) {
            constexpr float kInv24 = 1.0f / 8388608.0f;
            for (size_t i = 0; i < total_samples; ++i) {
                const uint8_t* s = src + i * 3;
                const int32_t sample =
                    (static_cast<int32_t>(static_cast<int8_t>(s[2])) << 16) |
                    (static_cast<int32_t>(s[1]) << 8) |
                    static_cast<int32_t>(s[0]);
                dst[i] = static_cast<float>(sample) * kInv24;
            }
        } else if (pcm_encoding == 22) {
            constexpr float kInv32 = 1.0f / 2147483648.0f;
            for (size_t i = 0; i < total_samples; ++i) {
                int32_t v = 0;
                std::memcpy(&v, src + i * 4, sizeof(v));
                dst[i] = static_cast<float>(v) * kInv32;
            }
        } else {
            constexpr float kInv16 = 1.0f / 32768.0f;
            for (size_t i = 0; i < total_samples; ++i) {
                int16_t v = 0;
                std::memcpy(&v, src + i * 2, sizeof(v));
                dst[i] = static_cast<float>(v) * kInv16;
            }
        }
    };

    size_t out_frames = 0;
    {
        std::lock_guard<std::mutex> lk(g_sys_resampler_mutex);
        if (g_sys_resampler.bypass && src_ch == dst_ch) {
            out_frames = std::min(in_frames, max_out_frames);
            decode_samples(out_ptr, out_frames);
        } else {
            const size_t total_in_samples = in_frames * src_ch;
            if (g_sys_decode_scratch.size() < total_in_samples) {
                g_sys_decode_scratch.resize(total_in_samples);
            }
            decode_samples(g_sys_decode_scratch.data(), in_frames);
            if (g_sys_resampler.bypass) {
                out_frames = std::min(in_frames, max_out_frames);
                for (size_t i = 0; i < out_frames; ++i) {
                    double l = 0.0, r = 0.0;
                    downmix_to_out(&g_sys_decode_scratch[i * src_ch], src_ch, dst_ch, l, r);
                    if (dst_ch == 1) out_ptr[i] = static_cast<float>(l);
                    else { out_ptr[i * 2] = static_cast<float>(l); out_ptr[i * 2 + 1] = static_cast<float>(r); }
                }
            } else {
                size_t in_pos = 0;
                while (out_frames < max_out_frames) {
                    if (g_sys_resampler.can_emit()) {
                        float l = 0.0f, r = 0.0f;
                        g_sys_resampler.emit_frame(l, r);
                        if (dst_ch == 1) out_ptr[out_frames] = l;
                        else { out_ptr[out_frames * 2] = l; out_ptr[out_frames * 2 + 1] = r; }
                        ++out_frames;
                    } else {
                        if (in_pos >= in_frames) break;
                        double l = 0.0, r = 0.0;
                        downmix_to_out(&g_sys_decode_scratch[in_pos * src_ch], src_ch, dst_ch, l, r);
                        ++in_pos;
                        g_sys_resampler.push_frame(l, r);
                    }
                }
            }
        }
    }

    if (out_frames == 0) return 0;

    g_system_eq.process_float(out_ptr, out_frames, dst_ch);
    fill_wave64(env, out_ptr, out_frames, dst_ch, out_wave64);

    if (out_is_16bit == JNI_TRUE) {
        float_to_pcm16_inplace(out_ptr, out_frames * static_cast<size_t>(dst_ch));
    }

    return static_cast<jint>(out_frames);
}

// ═══════════════════════════════════════════════════════════════════════
// Decodificador nativo FLAC -> PCM Float / 16-bit (dr_flac + ZDF SVF + Resampler)
// ═══════════════════════════════════════════════════════════════════════

JNIEXPORT jlong JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmOpen(
    JNIEnv* /*env*/, jobject /*thiz*/, jint raw_fd)
{
    if (raw_fd < 0) return 0;
    const int dup_fd = dup(raw_fd);
    if (dup_fd < 0) return 0;

    const off_t end_off = lseek(dup_fd, 0, SEEK_END);
    if (end_off <= 0) {
        ::close(dup_fd);
        return 0;
    }

    auto* h = new FlacPcmDecoderHandle();
    h->io.fd = dup_fd;
    h->io.size = static_cast<uint64_t>(end_off);
    h->io.pos = 0;

    auto on_read = [](void* pUserData, void* pBufferOut, size_t bytesToRead) -> size_t {
        auto* ctx = static_cast<FlacFdStreamCtx*>(pUserData);
        if (ctx->pos >= ctx->size || bytesToRead == 0) return 0;

        const size_t max_avail = static_cast<size_t>(
            std::min<uint64_t>(bytesToRead, ctx->size - ctx->pos));
        auto* dst = static_cast<uint8_t*>(pBufferOut);
        size_t total = 0;

        while (total < max_avail) {
            const ssize_t n = pread(
                ctx->fd,
                dst + total,
                max_avail - total,
                static_cast<off_t>(ctx->pos + total)
            );
            if (n < 0) {
                if (errno == EINTR) continue;
                break;
            }
            if (n == 0) break;
            total += static_cast<size_t>(n);
        }
        ctx->pos += total;
        return total;
    };

    auto on_seek = [](void* pUserData, int offset, drflac_seek_origin origin) -> drflac_bool32 {
        auto* ctx = static_cast<FlacFdStreamCtx*>(pUserData);
        int64_t target = 0;
        switch (origin) {
            case DRFLAC_SEEK_SET: target = offset; break;
            case DRFLAC_SEEK_CUR: target = static_cast<int64_t>(ctx->pos) + offset; break;
            case DRFLAC_SEEK_END: target = static_cast<int64_t>(ctx->size) + offset; break;
            default: return DRFLAC_FALSE;
        }
        if (target < 0 || static_cast<uint64_t>(target) > ctx->size) {
            return DRFLAC_FALSE;
        }
        ctx->pos = static_cast<uint64_t>(target);
        return DRFLAC_TRUE;
    };

    auto on_tell = [](void* pUserData, drflac_int64* pCursor) -> drflac_bool32 {
        auto* ctx = static_cast<FlacFdStreamCtx*>(pUserData);
        *pCursor = static_cast<drflac_int64>(ctx->pos);
        return DRFLAC_TRUE;
    };

    drflac* flac = drflac_open(on_read, on_seek, on_tell, &h->io, nullptr);
    if (flac == nullptr) {
        LOGE("nativeFlacPcmOpen: drflac_open failed");
        delete h;
        return 0;
    }

    if (flac->channels == 0 || flac->channels > 8 ||
        flac->sampleRate < 8000 || flac->sampleRate > 1536000 ||
        flac->bitsPerSample < 4 || flac->bitsPerSample > 32 ||
        flac->totalPCMFrameCount > (1ULL << 40)) {
        LOGE("nativeFlacPcmOpen: invalid FLAC header (ch=%u sr=%u bits=%u frames=%llu)",
             flac->channels, flac->sampleRate, flac->bitsPerSample,
             static_cast<unsigned long long>(flac->totalPCMFrameCount));
        drflac_close(flac);
        delete h;
        return 0;
    }

    h->flac = flac;
    h->src_rate = flac->sampleRate;
    h->out_rate = flac->sampleRate;
    h->src_channels = flac->channels;
    h->bits_per_sample = flac->bitsPerSample;
    h->out_channels = (flac->channels == 1) ? 1 : 2;
    h->total_frames = flac->totalPCMFrameCount;
    h->frames_read = 0;
    h->resampler.configure(h->src_rate, h->out_rate, h->out_channels);

    LOGI("FLAC->PCM native opened: %u Hz / %u-bit / %u ch -> out %u ch (frames=%llu)",
         h->src_rate, h->bits_per_sample, h->src_channels,
         static_cast<unsigned>(h->out_channels),
         static_cast<unsigned long long>(h->total_frames));
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT jdoubleArray JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmGetInfo(
    JNIEnv* env, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    jdoubleArray arr = env->NewDoubleArray(6);
    if (!h || !arr) return arr;
    std::lock_guard<std::mutex> lk(h->mutex);
    const double sr = (h->src_rate > 0) ? static_cast<double>(h->src_rate) : 44100.0;
    double vals[6] = {
        static_cast<double>(h->src_rate),
        static_cast<double>(h->out_rate),
        static_cast<double>(h->out_channels),
        static_cast<double>(h->bits_per_sample),
        static_cast<double>(h->total_frames) / sr,
        static_cast<double>(h->frames_read) / sr
    };
    env->SetDoubleArrayRegion(arr, 0, 6, vals);
    return arr;
}

/**
 * Consulta cero-asignaciones de la posición actual en segundos para el hilo RT FLAC.
 */
JNIEXPORT jdouble JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmGetPositionSec(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    if (!h) return 0.0;
    std::lock_guard<std::mutex> lk(h->mutex);
    const double sr = (h->src_rate > 0) ? static_cast<double>(h->src_rate) : 44100.0;
    return static_cast<double>(h->frames_read) / sr;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmSetOutputRate(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint target_rate)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    if (!h || target_rate <= 0) return;
    std::lock_guard<std::mutex> lk(h->mutex);
    h->out_rate = static_cast<uint32_t>(target_rate);
    h->resampler.configure(h->src_rate, h->out_rate, h->out_channels);
}

JNIEXPORT jint JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmReadDirect(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jobject out_direct_buf,
    jint max_out_frames,
    jboolean out_is_16bit,
    jfloatArray out_wave64)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    if (!h || !out_direct_buf || max_out_frames <= 0) return 0;

    auto* out_ptr = static_cast<float*>(env->GetDirectBufferAddress(out_direct_buf));
    const jlong out_cap = env->GetDirectBufferCapacity(out_direct_buf);
    if (!out_ptr || out_cap <= 0) return 0;

    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->flac) return 0;

    const uint8_t dst_ch = h->out_channels;
    const jlong out_frame_bytes = static_cast<jlong>(dst_ch) * static_cast<jlong>(sizeof(float));
    if (out_cap < static_cast<jlong>(max_out_frames) * out_frame_bytes) return 0;

    const size_t max_frames = static_cast<size_t>(max_out_frames);
    size_t out_written = 0;

    if (h->resampler.bypass && h->src_channels == dst_ch) {
        out_written = static_cast<size_t>(
            drflac_read_pcm_frames_f32(h->flac, max_frames, out_ptr)
        );
        h->frames_read += out_written;
    } else {
        while (out_written < max_frames) {
            if (h->resampler.bypass) {
                if (h->src_pos >= h->src_count) {
                    h->src_chunk.resize(2048 * h->src_channels);
                    const auto got = static_cast<size_t>(
                        drflac_read_pcm_frames_f32(h->flac, 2048, h->src_chunk.data())
                    );
                    h->src_pos = 0;
                    h->src_count = got;
                    if (got == 0) break;
                }
                double l = 0.0, r = 0.0;
                downmix_to_out(&h->src_chunk[h->src_pos * h->src_channels], h->src_channels, dst_ch, l, r);
                ++h->src_pos;
                ++h->frames_read;
                if (dst_ch == 1) out_ptr[out_written] = static_cast<float>(l);
                else { out_ptr[out_written * 2] = static_cast<float>(l); out_ptr[out_written * 2 + 1] = static_cast<float>(r); }
                ++out_written;
            } else {
                if (h->resampler.can_emit()) {
                    float l = 0.0f, r = 0.0f;
                    h->resampler.emit_frame(l, r);
                    if (dst_ch == 1) out_ptr[out_written] = l;
                    else { out_ptr[out_written * 2] = l; out_ptr[out_written * 2 + 1] = r; }
                    ++out_written;
                } else {
                    if (h->src_pos >= h->src_count) {
                        h->src_chunk.resize(2048 * h->src_channels);
                        const auto got = static_cast<size_t>(
                            drflac_read_pcm_frames_f32(h->flac, 2048, h->src_chunk.data())
                        );
                        h->src_pos = 0;
                        h->src_count = got;
                        if (got == 0) break;
                    }
                    double l = 0.0, r = 0.0;
                    downmix_to_out(&h->src_chunk[h->src_pos * h->src_channels], h->src_channels, dst_ch, l, r);
                    ++h->src_pos;
                    ++h->frames_read;
                    h->resampler.push_frame(l, r);
                }
            }
        }
    }

    if (out_written == 0) return 0;

    g_system_eq.process_float(out_ptr, out_written, dst_ch);
    fill_wave64(env, out_ptr, out_written, dst_ch, out_wave64);

    if (out_is_16bit == JNI_TRUE) {
        float_to_pcm16_inplace(out_ptr, out_written * static_cast<size_t>(dst_ch));
    }

    return static_cast<jint>(out_written);
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmSeek(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jdouble seconds)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    if (!h) return JNI_FALSE;
    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->flac) return JNI_FALSE;

    const double clamped_sec = std::max(0.0, static_cast<double>(seconds));
    uint64_t target_frame = static_cast<uint64_t>(clamped_sec * static_cast<double>(h->src_rate));
    if (h->total_frames > 0 && target_frame >= h->total_frames) {
        target_frame = h->total_frames - 1;
    }

    const bool ok = (drflac_seek_to_pcm_frame(h->flac, target_frame) == DRFLAC_TRUE);
    if (ok) {
        h->frames_read = target_frame;
        h->src_pos = 0;
        h->src_count = 0;
        h->resampler.reset();
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeFlacPcmClose(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<FlacPcmDecoderHandle*>(handle);
    delete h;
}

/**
 * Controla el volumen y mute directamente en el chip del DAC (UAC1/UAC2 Feature Unit)
 * sin tocar los bits de audio (funciona también con DSD64/DSD128 Nativo).
 * Devuelve los dB aplicados, o -999.0 si el DAC no está abierto o no soporta HW volume.
 */
JNIEXPORT jdouble JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSetHardwareVolume(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint volume_percent,
    jboolean muted)
{
    std::lock_guard<std::mutex> lock(g_session.mutex);

    if (!g_session.device.is_open() || !g_session.capabilities.has_value()) {
        return -999.0;
    }

    const auto& hw = g_session.capabilities->hw_volume;
    if (!hw.supported) {
        return -999.0;
    }

    const uint8_t ac_iface = g_session.ac_interface_num;
    const uint16_t w_index = static_cast<uint16_t>((hw.feature_unit_id << 8) | ac_iface);
    constexpr uint8_t bm_out =
        hifi::usb::USB_DIR_OUT | hifi::usb::USB_TYPE_CLASS | hifi::usb::USB_RECIP_INTERFACE;

    const int pct = std::clamp(static_cast<int>(volume_percent), 0, 100);
    const bool is_muted = (muted == JNI_TRUE) || (pct <= 0);

    // 1. Actualizar MUTE en hardware
    uint8_t mute_val = is_muted ? 0x01 : 0x00;
    if (hw.use_master_channel) {
        const uint16_t w_val_mute = static_cast<uint16_t>((hifi::uac2::FU_MUTE_CONTROL << 8) | 0);
        (void)g_session.device.control_transfer(bm_out, hifi::uac2::UAC2_CUR, w_val_mute, w_index,
                                                &mute_val, sizeof(mute_val), 400);
    }
    if (hw.use_stereo_channels || !hw.use_master_channel) {
        for (uint8_t ch = 1; ch <= 2; ++ch) {
            uint8_t m = mute_val;
            const uint16_t w_val_mute = static_cast<uint16_t>((hifi::uac2::FU_MUTE_CONTROL << 8) | ch);
            (void)g_session.device.control_transfer(bm_out, hifi::uac2::UAC2_CUR, w_val_mute, w_index,
                                                    &m, sizeof(m), 400);
        }
    }

    if (is_muted) {
        g_session.engine.notify_hw_volume_state(hw.min_raw, true);
        return -120.0;
    }

    // 2. Calcular valor en 1/256 dB con curva audiófila
    int16_t target_raw = hw.max_raw;
    if (pct < 100) {
        const double min_db = std::max(hw.min_raw / 256.0, -60.0);
        const double max_db = hw.max_raw / 256.0;
        const double t = static_cast<double>(pct) / 100.0;
        const double db = min_db + (max_db - min_db) * std::pow(t, 0.58);
        int32_t raw_i = static_cast<int32_t>(std::llround(db * 256.0));
        if (hw.res_raw > 1) {
            raw_i = (raw_i / hw.res_raw) * hw.res_raw;
        }
        target_raw = static_cast<int16_t>(
            std::clamp(raw_i, static_cast<int32_t>(hw.min_raw), static_cast<int32_t>(hw.max_raw)));
    }

    bool sent_ok = false;
    if (hw.use_master_channel) {
        int16_t v = target_raw;
        const uint16_t w_val_vol = static_cast<uint16_t>((hifi::uac2::FU_VOLUME_CONTROL << 8) | 0);
        const int rc = g_session.device.control_transfer(
            bm_out, hifi::uac2::UAC2_CUR, w_val_vol, w_index, &v, sizeof(v), 500);
        sent_ok = (rc >= static_cast<int>(sizeof(v)));
    }
    if (!sent_ok || hw.use_stereo_channels) {
        for (uint8_t ch = 1; ch <= 2; ++ch) {
            int16_t v = target_raw;
            const uint16_t w_val_vol = static_cast<uint16_t>((hifi::uac2::FU_VOLUME_CONTROL << 8) | ch);
            const int rc = g_session.device.control_transfer(
                bm_out, hifi::uac2::UAC2_CUR, w_val_vol, w_index, &v, sizeof(v), 500);
            if (rc >= static_cast<int>(sizeof(v))) sent_ok = true;
        }
    }

    g_session.engine.notify_hw_volume_state(target_raw, false);
    g_session.capabilities->hw_volume.cur_raw = target_raw;
    return sent_ok ? (static_cast<double>(target_raw) / 256.0) : -999.0;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSetSoftwareVolume(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jdouble linear_gain,
    jboolean muted)
{
    g_session.engine.set_software_volume(static_cast<double>(linear_gain), muted == JNI_TRUE);
}

// ═══════════════════════════════════════════════════════════════════════
// Decodificador DSD -> PCM Float (88.2 kHz) para Bluetooth / Bocinas / DAC sin DSD
// ═══════════════════════════════════════════════════════════════════════
namespace {

struct DsdFirDecimator {
    static constexpr int kBytes = 16; // 128 taps a frecuencia nativa DSD (2.8224 MHz)
    float lut[kBytes][256]{};
    uint8_t hist[2][kBytes]{};
    int pos = 0;

    void reset() {
        for (int c = 0; c < 2; ++c)
            for (int i = 0; i < kBytes; ++i) hist[c][i] = 0x69; // silencio DSD
        pos = 0;
    }

    void configure(uint32_t dsd_rate_hz) {
        if (dsd_rate_hz == 0) dsd_rate_hz = 2822400;
        constexpr int N = kBytes * 8;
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
        const double gain = (sum > 1e-12) ? (1.4125 / sum) : 1.0;
        for (int n = 0; n < N; ++n) h[n] *= gain;

        for (int k = 0; k < kBytes; ++k) {
            for (int b = 0; b < 256; ++b) {
                double v = 0.0;
                for (int bit = 0; bit < 8; ++bit) {
                    double s = ((b >> (7 - bit)) & 1) ? 1.0 : -1.0;
                    v += s * h[k * 8 + bit];
                }
                lut[k][b] = static_cast<float>(v);
            }
        }
        reset();
    }

    inline double push2_and_filter(int ch, uint8_t b0, uint8_t b1) {
        hist[ch][pos] = b0;
        hist[ch][(pos + 1) & 15] = b1;
        double acc = 0.0;
        int idx = (pos + 2) & 15;
        for (int k = 0; k < kBytes; ++k) {
            acc += lut[k][hist[ch][(idx + k) & 15]];
        }
        return acc;
    }

    inline void advance() { pos = (pos + 2) & 15; }
};

struct DsdPcmDecoderHandle {
    std::mutex mutex;
    int fd = -1;
    std::unique_ptr<hifi::dsd::DsdReader> reader;
    hifi::dsd::SacdIsoReader* sacd_raw = nullptr;
    uint32_t dop_rate = 176400;
    uint32_t out_rate = 88200;
    uint32_t decim = 2;
    uint32_t dsd_rate = 2822400;
    DsdFirDecimator fir{};
    BiquadLpf lpf[2]{};
    std::vector<uint8_t> scratch;

    ~DsdPcmDecoderHandle() {
        reader.reset();
        sacd_raw = nullptr;
        if (fd >= 0) { close(fd); fd = -1; }
    }
};

} // namespace

JNIEXPORT jlong JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmOpen(
    JNIEnv* env, jobject /*thiz*/, jint raw_fd, jstring jhint, jint sacd_track_index)
{
    if (raw_fd < 0) return 0;
    int dup_fd = dup(raw_fd);
    if (dup_fd < 0) return 0;

    std::string hint;
    if (jhint != nullptr) {
        const char* chars = env->GetStringUTFChars(jhint, nullptr);
        if (chars) { hint = chars; env->ReleaseStringUTFChars(jhint, chars); }
    }
    for (char& c : hint) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));

    auto* h = new DsdPcmDecoderHandle();
    h->fd = dup_fd;

    bool ok = false;
    if (hint == "dsf") {
        auto r = std::make_unique<hifi::dsd::DsfReader>();
        ok = r->open(dup_fd);
        if (ok) h->reader = std::move(r);
    } else if (hint == "dff") {
        auto r = std::make_unique<hifi::dsd::DffReader>();
        ok = r->open(dup_fd);
        if (ok) h->reader = std::move(r);
    } else if (hint == "iso") {
        auto r = std::make_unique<hifi::dsd::SacdIsoReader>();
        ok = r->open(dup_fd);
        if (ok) {
            if (sacd_track_index > 0) r->select_track(sacd_track_index);
            h->sacd_raw = r.get();
            h->reader = std::move(r);
        }
    }
    if (!ok || !h->reader) {
        delete h;
        return 0;
    }

    const auto& info = h->reader->track_info();
    h->dsd_rate = info.dsd_sample_rate;
    h->dop_rate = info.dop_pcm_rate();
    h->out_rate = 88200;
    h->decim = std::max<uint32_t>(1, h->dop_rate / h->out_rate);
    h->out_rate = h->dop_rate / h->decim;
    h->fir.configure(h->dsd_rate);
    h->lpf[0].configure(static_cast<double>(h->dop_rate), 26000.0, 0.5411961);
    h->lpf[1].configure(static_cast<double>(h->dop_rate), 26000.0, 1.3065630);

    LOGI("DSD->PCM opened (%s): dsd=%u Hz dop=%u Hz -> pcm=%u Hz (decim=%u)",
         hint.c_str(), h->dsd_rate, h->dop_rate, h->out_rate, h->decim);
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT jdoubleArray JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmGetInfo(
    JNIEnv* env, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    jdoubleArray arr = env->NewDoubleArray(5);
    if (!h || !arr) return arr;
    std::lock_guard<std::mutex> lk(h->mutex);
    double vals[5] = {
        static_cast<double>(h->out_rate),
        2.0,
        h->reader ? h->reader->track_info().duration_seconds() : 0.0,
        static_cast<double>(h->dsd_rate),
        h->reader ? h->reader->current_position_seconds() : 0.0
    };
    env->SetDoubleArrayRegion(arr, 0, 5, vals);
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmReadFloat(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jfloatArray out_buf, jint max_frames)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    if (!h || !out_buf || max_frames <= 0) return 0;

    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->reader) return 0;

    const size_t dop_frames_needed = static_cast<size_t>(max_frames) * h->decim;
    h->scratch.resize(dop_frames_needed * 4);
    const size_t got_dop = h->reader->read_dop_pairs_msb(h->scratch.data(), dop_frames_needed);
    const size_t out_frames = got_dop / h->decim;
    if (out_frames == 0) return 0;

    jfloat* dst = env->GetFloatArrayElements(out_buf, nullptr);
    if (!dst) return 0;

    const uint32_t dec = h->decim;
    for (size_t i = 0; i < out_frames; ++i) {
        double yL = 0.0, yR = 0.0;
        for (uint32_t k = 0; k < dec; ++k) {
            const uint8_t* p = h->scratch.data() + (i * dec + k) * 4;
            double xL = h->fir.push2_and_filter(0, p[0], p[1]);
            double xR = h->fir.push2_and_filter(1, p[2], p[3]);
            h->fir.advance();
            yL = h->lpf[1].process(h->lpf[0].process(xL, 0), 0);
            yR = h->lpf[1].process(h->lpf[0].process(xR, 1), 1);
        }
        dst[i * 2 + 0] = static_cast<float>(std::clamp(yL, -0.999, 0.999));
        dst[i * 2 + 1] = static_cast<float>(std::clamp(yR, -0.999, 0.999));
    }

    env->ReleaseFloatArrayElements(out_buf, dst, 0);
    return static_cast<jint>(out_frames);
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmSeek(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jdouble seconds)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    if (!h) return JNI_FALSE;
    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->reader) return JNI_FALSE;
    bool ok = h->reader->seek_seconds(static_cast<double>(seconds));
    if (ok) { h->fir.reset(); h->lpf[0].reset(); h->lpf[1].reset(); }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmGetSacdJson(
    JNIEnv* env, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    if (!h) return env->NewStringUTF("");
    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->sacd_raw) return env->NewStringUTF("");
    std::string j = h->sacd_raw->album_metadata().to_json(h->sacd_raw->active_track_index());
    return env->NewStringUTF(j.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmSelectSacdTrack(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint track_index)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    if (!h) return JNI_FALSE;
    std::lock_guard<std::mutex> lk(h->mutex);
    if (!h->sacd_raw) return JNI_FALSE;
    bool ok = h->sacd_raw->select_track(static_cast<int>(track_index));
    if (ok) { h->fir.reset(); h->lpf[0].reset(); h->lpf[1].reset(); }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeGetWaveform(
    JNIEnv* env, jobject /*thiz*/, jfloatArray out_buf)
{
    if (!out_buf || env->GetArrayLength(out_buf) < 64) return;
    float bins[64]{};
    g_session.engine.get_waveform(bins);
    env->SetFloatArrayRegion(out_buf, 0, 64, bins);
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmSetOutputRate(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint target_rate)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    if (!h || target_rate <= 0) return;
    std::lock_guard<std::mutex> lk(h->mutex);
    const uint32_t tr = static_cast<uint32_t>(target_rate);
    if (tr == h->out_rate) return;
    if (h->dop_rate > 0 && (h->dop_rate % tr) == 0) {
        h->decim = std::max<uint32_t>(1, h->dop_rate / tr);
        h->out_rate = h->dop_rate / h->decim;
        h->fir.reset();
        h->lpf[0].reset();
        h->lpf[1].reset();
    }
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmClose(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    delete h;
}

} // extern "C"
