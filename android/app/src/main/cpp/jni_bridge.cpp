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
#include <cmath>
#include <cstring>
#include <mutex>
#include <optional>
#include <string>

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
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqSetSampleRate(
    JNIEnv* /*env*/, jobject /*thiz*/, jint sample_rate)
{
    if (sample_rate > 0) {
        g_system_eq.set_sample_rate(static_cast<uint32_t>(sample_rate));
    }
}

JNIEXPORT void JNICALL
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeSysEqReset(
    JNIEnv* /*env*/, jobject /*thiz*/)
{
    g_system_eq.reset_states();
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
    jint channels,
    jfloatArray out_wave64)
{
    if (!in_buf || !out_float_buf || in_offset < 0 || in_size_bytes <= 0 ||
        channels <= 0 || channels > 8)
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

    const jlong frame_bytes = static_cast<jlong>(channels) * bytes_per_sample;
    const jlong out_frame_bytes = static_cast<jlong>(channels) * static_cast<jlong>(sizeof(float));
    const jlong in_frames = static_cast<jlong>(in_size_bytes) / frame_bytes;
    const jlong max_out_frames = out_cap / out_frame_bytes;
    const size_t frames = static_cast<size_t>(std::max<jlong>(0, std::min(in_frames, max_out_frames)));
    if (frames == 0) return 0;

    const size_t total_samples = frames * static_cast<size_t>(channels);
    const uint8_t* src = in_ptr + in_offset;

    if (pcm_encoding == 4) {
        std::memcpy(out_ptr, src, total_samples * sizeof(float));
    } else if (pcm_encoding == 21) {
        constexpr float kInv24 = 1.0f / 8388608.0f;
        for (size_t i = 0; i < total_samples; ++i) {
            const uint8_t* s = src + i * 3;
            const int32_t sample =
                (static_cast<int32_t>(static_cast<int8_t>(s[2])) << 16) |
                (static_cast<int32_t>(s[1]) << 8) |
                static_cast<int32_t>(s[0]);
            out_ptr[i] = static_cast<float>(sample) * kInv24;
        }
    } else if (pcm_encoding == 22) {
        constexpr float kInv32 = 1.0f / 2147483648.0f;
        for (size_t i = 0; i < total_samples; ++i) {
            int32_t v = 0;
            std::memcpy(&v, src + i * 4, sizeof(v));
            out_ptr[i] = static_cast<float>(v) * kInv32;
        }
    } else {
        constexpr float kInv16 = 1.0f / 32768.0f;
        for (size_t i = 0; i < total_samples; ++i) {
            int16_t v = 0;
            std::memcpy(&v, src + i * 2, sizeof(v));
            out_ptr[i] = static_cast<float>(v) * kInv16;
        }
    }

    g_system_eq.process_float(out_ptr, frames, static_cast<uint8_t>(channels));

    if (out_wave64 != nullptr && env->GetArrayLength(out_wave64) >= 64) {
        float bins[64]{};
        for (size_t b = 0; b < 64; ++b) {
            const size_t f = std::min((b * frames) / 64, frames - 1);
            const size_t base = f * static_cast<size_t>(channels);
            const float s = (channels >= 2)
                ? (out_ptr[base] + out_ptr[base + 1]) * 0.5f
                : out_ptr[base];
            bins[b] = std::clamp(s, -1.0f, 1.0f);
        }
        env->SetFloatArrayRegion(out_wave64, 0, 64, bins);
    }

    return static_cast<jint>(frames);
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
    double process(double x, int ch) {
        double y = b0 * x + z1[ch];
        z1[ch] = b1 * x - a1 * y + z2[ch];
        z2[ch] = b2 * x - a2 * y;
        return y;
    }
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
Java_com_hifi_dacplayer_nativeaudio_NativeUsbBridge_nativeDsdPcmClose(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle)
{
    auto* h = reinterpret_cast<DsdPcmDecoderHandle*>(handle);
    delete h;
}

} // extern "C"
