#pragma once
// ═══════════════════════════════════════════════════════════════════════
// desktop_audio_engine.h — Motor de Audio Audiófilo Nativo para Windows
//                          Arquitectura Lock-Safe (cero deadlocks)
// ═══════════════════════════════════════════════════════════════════════

#include "wasapi_output.h"
#include "asio_output.h"
#include "parametric_eq.h"
#include "dsd_types.h"
#include "dop_packer.h"
#include "sacd_iso_reader.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace hifi::win {

enum class PlaybackState : int {
    IDLE    = 0,
    PLAYING = 1,
    PAUSED  = 2,
    ENDED   = 3,
    FAILED  = 4
};

struct PlaybackStatus {
    PlaybackState state            = PlaybackState::IDLE;
    bool          is_dsd           = false;
    bool          is_bit_perfect   = false;
    bool          is_exclusive     = false;
    bool          is_dop           = false;
    bool          is_native_dsd    = false;
    bool          is_live_stream   = false;
    uint32_t      source_rate_hz   = 0;
    uint32_t      output_rate_hz   = 0;
    uint16_t      source_bits      = 0;
    uint16_t      output_bits      = 0;
    uint16_t      channels         = 2;
    double        position_seconds = 0.0;
    double        duration_seconds = 0.0;
    int           volume_percent   = 100;
    double        volume_db        = 0.0;
    bool          muted            = false;
    std::string   volume_mode      = "HW";
    std::string   format_label;
    std::string   transport_label;
    std::string   device_name;
    std::string   last_error;
    uint64_t      callbacks        = 0;
    uint32_t      underruns        = 0;
};

enum class DjTransitionType : int {
    BASS_SWAP    = 0, // EQ 3-bandas + Bass Swap en Compás 9 Tiempo 1 + Beatmatch
    FILTER_SWEEP = 1, // Pioneer Color FX Resonant HPF en A + LPF Warm Reveal en B
    ECHO_OUT     = 2, // Dub Echo estéreo sincronizado al BPM (3/4 beat) + corte limpio
    LOOP_ROLL    = 3, // Loop automático 4->2->1 beats + HPF build-up + Drop en B
    VINYL_BRAKE  = 4, // Freno físico de tornamesa en A + Echo tail + Drop en B
    DROP_CUT     = 5, // Build-up rápido 4 beats + corte quirúrgico al Drop de B
    REVERB_WASH  = 6, // Reverb Wash-Out filtrada >300 Hz (estela atmosférica sin ensuciar sub-graves)
    BACKSPIN     = 7, // Spinback / Rewind rápido hacia atrás del vinilo + Drop en B
    VOCAL_MASHUP = 8, // Stem Vocal/Acapella de B sobre el Ritmo/Instrumental de A -> Drop B
    BEAT_SWAP    = 9  // Stem Ritmo/Batería de B bajo la Voz/Melodía de A -> Relevo B
};

struct DjMixStatus {
    bool        dj_mode_enabled = false;
    bool        staged          = false;
    bool        mixing          = false;
    double      crossfade_pos   = 0.0;   // 0.0 (Deck A) .. 1.0 (Deck B)
    double      active_pitch_b  = 1.0;   // Ratio actual de pitch/beatmatch en Deck B
    bool        bass_swapped    = false; // True cuando Deck B ya tomó los graves
    double      a_eq_lo         = 1.0;
    double      a_eq_mid        = 1.0;
    double      a_eq_hi         = 1.0;
    double      b_eq_lo         = 0.0;
    double      b_eq_mid        = 0.0;
    double      b_eq_hi         = 0.0;
    double      vu_a            = 0.0;   // 0..1 nivel pico canal A (Gain Staging VU)
    double      vu_b            = 0.0;   // 0..1 nivel pico canal B
    double      live_filter     = 0.0;   // -1.0 (LPF) .. 0.0 (OFF) .. +1.0 (HPF)
    bool        live_echo       = false;
    double      live_echo_beats = 0.75;
    int         live_loop_beats = 0;     // 0=OFF, 1, 2, 4
    bool        auto_fx_enabled = true;
    std::string auto_fx_label;
    bool        epic_intro_active   = false;
    double      epic_intro_progress = 0.0; // 0..1
    std::string epic_intro_phase;
    bool        stem_layer_ready    = false;
    std::string stem_layer_mode     = "OFF"; // "OFF", "VOCAL", "RHYTHM"
    std::string stem_layer_label;
    uint64_t    transitions     = 0;
    std::string transition_type = "BASS_SWAP";
    std::string phase_label;
    std::string staged_path;
    std::string last_mixed_path;
};

struct AudioMeters {
    float rms_l      = 0.0f;
    float rms_r      = 0.0f;
    float peak_l     = 0.0f;
    float peak_r     = 0.0f;
    float phase_corr = 1.0f;
};

struct TrackAnalysis {
    bool               ok           = false;
    double             dr_score     = 0.0;
    double             true_peak_db = -99.0;
    double             rms_db       = -99.0;
    std::vector<float> envelope;
};

class DesktopAudioEngine {
public:
    DesktopAudioEngine();
    ~DesktopAudioEngine();

    std::vector<AudioDeviceDescriptor> list_output_devices();

    void set_output_config(const std::string& device_id, OutputMode mode);
    void set_eq_config(bool enabled, double preamp_db,
                       const std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands>& bands);
    void set_eq_solo_band(int band_idx);
    void set_replay_gain_db(double gain_db);
    void set_crossfeed_mode(const std::string& mode); // "OFF", "SOFT", "BAUER", "MEIER"
    void set_resample_mode(const std::string& mode);  // "NATIVE", "X2", "X4", "96000", "192000", "384000"
    void set_pcm_to_dsd_mode(const std::string& mode); // "OFF", "DSD64", "DSD128", "DSD256"
    void set_gapless_enabled(bool enabled);
    void set_dsd_pcm_forced(bool force_pcm);
    bool is_dsd_pcm_forced() const { return dsd_pcm_forced_.load(std::memory_order_acquire); }

    // KODA DJ PRO Dual-Deck Mixer (10 técnicas de club + 3-Band EQ + Color FX + Stems + Epic Intro + Deck C Teaser)
    void set_dj_mode_enabled(bool enabled);
    bool is_dj_mode_enabled() const { return dj_mode_enabled_.load(std::memory_order_acquire); }
    void set_dj_auto_fx_enabled(bool enabled);
    void set_dj_deck_a_bpm(double bpm, double beat_phase_sec);
    void set_dj_deck_a_structure(double bpm, double beat_phase_sec, double drop_sec, double chorus_sec, int energy);
    void set_dj_live_fx(double filter_val, bool echo_on, double echo_beats, int live_loop_beats);
    bool start_dj_epic_intro(const std::string& utf8_path, double hook_sec, double bpm,
                             double root_hz, bool cinematic_soft);
    void cancel_dj_epic_intro();
    bool stage_dj_stem_layer(const std::string& utf8_path, double vocal_sec, double groove_sec,
                             double bpm_a, double pitch_ratio, const std::string& track_title);
    void set_dj_stem_layer_mode(int mode); // 0=OFF, 1=VOCAL TEASER, 2=RHYTHM LAYER
    void clear_dj_stem_layer();
    bool stage_dj_next(const std::string& utf8_path, double cue_in_sec, double mix_duration_sec,
                       double pitch_start_ratio, double auto_gain_linear,
                       DjTransitionType trans_type = DjTransitionType::BASS_SWAP,
                       double bpm_a = 120.0, bool vocal_clash = false);
    bool trigger_dj_mix_now();
    void clear_dj_next();
    [[nodiscard]] DjMixStatus get_dj_status() const;

    bool play_file(const std::string& utf8_path, int sacd_track_index = 0, bool seamless_if_compatible = false);
    bool play_url(const std::string& url, const std::string& format_hint = "RADIO LIVE");
    bool prepare_next_gapless(const std::string& utf8_path);
    void clear_next_gapless();
    [[nodiscard]] uint64_t gapless_transitions() const noexcept { return gapless_transitions_.load(std::memory_order_acquire); }
    [[nodiscard]] std::string last_gapless_path() const;
    bool select_sacd_track(int track_index);
    void set_paused(bool paused);
    bool seek_seconds(double seconds);
    void stop();

    void set_volume_percent(int percent);
    void set_muted(bool muted);

    [[nodiscard]] PlaybackStatus get_status() const;
    [[nodiscard]] std::array<float, 64> get_waveform() const;
    [[nodiscard]] AudioMeters get_meters() const;
    static TrackAnalysis analyze_track_file(const std::string& utf8_path);
    [[nodiscard]] std::string get_sacd_album_json() const;
    [[nodiscard]] std::string probe_sacd_iso_json(const std::string& utf8_path) const;

private:
    enum class SourceKind {
        NONE,
        DSD,
        FLAC,
        WAV,
        MEDIA_FOUNDATION
    };

    struct OpenMeta {
        bool     is_dsd      = false;
        uint32_t dsd_rate_hz = 0;
        uint32_t source_rate = 44100;
        uint16_t source_bits = 16;
        uint16_t channels    = 2;
        double   duration    = 0.0;
        std::string format_label;
    };

    void close_decoder_locked();
    void stop_live_reader();
    bool open_decoder_locked(const std::string& utf8_path, int sacd_track_index, OpenMeta& out_meta, std::string& err);
    bool start_output_unlocked(const OpenMeta& meta, std::string& err);

    bool render_wasapi(uint8_t* dst, uint32_t frames, const WasapiStreamFormat& fmt);
    bool render_asio(void* const* ch_bufs, uint32_t frames, const AsioStreamFormat& fmt);

    size_t read_pcm_s32_locked(int32_t* dst_interleaved, size_t frames);
    uint32_t resample_pcm_s32_locked(int32_t* dst_interleaved, uint32_t frames, uint32_t out_rate_hz, bool& out_ended);
    size_t generate_pcm_to_dsd_dop_pairs_locked(uint8_t* dst_dop_pairs, size_t dop_frames, uint32_t dsd_rate_hz);
    void apply_crossfeed_s32(int32_t* buf, uint32_t frames);
    uint32_t compute_target_pcm_rate(uint32_t src_rate_hz) const noexcept;
    bool try_swap_gapless_locked();
    void close_gapless_next_locked();
    void close_dj_deck_b_locked();
    void apply_dj_mix_locked(int32_t* buf_a, uint32_t frames, uint32_t out_rate_hz, bool& a_ended);
    void apply_dj_live_fx_locked(int32_t* buf, uint32_t frames, uint32_t out_rate_hz);
    void render_dj_epic_intro_locked(int32_t* buf, uint32_t frames, uint32_t out_rate_hz);
    void complete_dj_swap_locked();
    size_t read_dsd_as_pcm_s32_locked(int32_t* dst_interleaved, size_t frames);
    void push_waveform_s32(const int32_t* src_s32, uint32_t frames);
    void push_waveform_dsd(const uint8_t* dop_pairs, uint32_t frames);
    void write_pcm_to_wasapi(uint8_t* dst, const int32_t* src_s32, uint32_t frames, const WasapiStreamFormat& fmt);

    // Jerarquía estricta de locks (CERO deadlocks):
    // 1. lifecycle_mutex_: serializa play_file/stop/config. NUNCA tomado por audio callback ni get_status.
    // 2. decoder_mutex_: protege solo estado del decodificador. NUNCA retenido al llamar wasapi_.start/stop.
    // 3. meta_mutex_: micro-lock solo para strings de snapshot de estado.
    std::mutex lifecycle_mutex_;
    std::mutex decoder_mutex_;
    mutable std::mutex meta_mutex_;

    WasapiOutput wasapi_;
    AsioOutput   asio_;
    hifi::audio::ParametricEq64 eq_;

    // Configuración elegida
    std::string selected_device_id_ = "default";
    OutputMode  selected_mode_      = OutputMode::WASAPI_EXCLUSIVE;

    // Estado del decodificador (protegido exclusivamente por decoder_mutex_)
    SourceKind source_kind_ = SourceKind::NONE;
    int opened_fd_ = -1;

    std::unique_ptr<hifi::dsd::DsdReader> dsd_reader_;
    hifi::dsd::SacdIsoReader* sacd_reader_raw_ = nullptr;
    hifi::dsd::DopPacker dop_packer_;
    std::vector<uint8_t> dsd_scratch_;
    uint32_t dsd_rate_hz_ = 0;

    struct DsdLpfBiquad {
        double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
        double z1[2] = {0.0, 0.0};
        double z2[2] = {0.0, 0.0};
        void reset() { z1[0] = z1[1] = z2[0] = z2[1] = 0.0; }
        void configure(double fs, double fc, double q);
        double process(double x, int ch) {
            double y = b0 * x + z1[ch];
            z1[ch] = b1 * x - a1 * y + z2[ch];
            z2[ch] = b2 * x - a2 * y;
            return y;
        }
    };
    struct DsdFirDecimator {
        static constexpr int kBytes = 16; // 128 taps a frecuencia nativa DSD (2.8224 MHz)
        float lut[kBytes][256]{};
        uint8_t hist[2][kBytes]{};
        int pos = 0;
        uint32_t configured_dsd_rate = 0;
        void reset() {
            for (int c = 0; c < 2; ++c)
                for (int i = 0; i < kBytes; ++i) hist[c][i] = 0x69; // silencio DSD
            pos = 0;
        }
        void configure(uint32_t dsd_rate_hz);
        inline double push2_and_filter(int ch, uint8_t b0, uint8_t b1) {
            hist[ch][pos] = b0;
            hist[ch][(pos + 1) & 15] = b1;
            double acc = 0.0;
            int idx = (pos + 2) & 15; // byte más antiguo
            for (int k = 0; k < kBytes; ++k) {
                acc += lut[k][hist[ch][(idx + k) & 15]];
            }
            return acc;
        }
        inline void advance() { pos = (pos + 2) & 15; }
    };
    DsdFirDecimator dsd_fir_{};
    DsdLpfBiquad dsd_lpf_[2]{};
    uint32_t dsd_lpf_rate_ = 0;
    std::atomic<bool> dsd_pcm_forced_{false};

    void* flac_handle_ = nullptr;

    struct WavState {
        FILE*    fp            = nullptr;
        uint64_t data_offset   = 0;
        uint64_t data_bytes    = 0;
        uint64_t cursor_frame  = 0;
        uint64_t total_frames  = 0;
        uint32_t sample_rate   = 44100;
        uint16_t channels      = 2;
        uint16_t bits          = 16;
        uint16_t audio_format  = 1;
    } wav_{};

    struct MfState {
        void*    reader        = nullptr;
        uint32_t sample_rate   = 44100;
        uint16_t channels      = 2;
        double   duration_sec  = 0.0;
        uint64_t played_frames = 0;
        std::vector<int32_t> fifo;
        size_t   fifo_read_pos = 0;
        bool     eof           = false;
    } mf_{};

    std::vector<int32_t> resample_in_;
    size_t   resample_in_frames_ = 0;
    double   resample_pos_       = 0.0;
    static constexpr int kSincTaps   = 16;
    static constexpr int kSincHalf   = 8;
    static constexpr int kSincPhases = 512;
    std::vector<double> sinc_table_; // kSincPhases * kSincTaps

    // Crossfeed para audífonos (Bauer / Meier)
    std::atomic<int> crossfeed_mode_{0}; // 0=OFF, 1=SOFT, 2=BAUER, 3=MEIER
    struct CrossfeedState {
        double   delay_buf[2][256]{};
        uint32_t delay_pos   = 0;
        uint32_t delay_len   = 12;
        double   lpf_state[2]{0.0, 0.0};
        double   lpf_alpha   = 0.1;
        double   feed_gain   = 0.0;
        double   direct_gain = 1.0;
        uint32_t rate_hz     = 0;
        int      mode        = 0;
        void configure(int m, uint32_t sr);
        void reset();
    } crossfeed_{};

    // Upsampling / Resampling Sinc configurable
    std::atomic<int> resample_mode_{0}; // 0=NATIVE, 1=X2, 2=X4, 3=96k, 4=192k, 5=384k

    // Conversión PCM -> DSD en tiempo real (2nd-order Sigma-Delta Modulator)
    std::atomic<int> pcm_to_dsd_mode_{0}; // 0=OFF, 1=DSD64, 2=DSD128, 3=DSD256
    std::atomic<bool> active_pcm_to_dsd_{false};
    std::atomic<uint32_t> active_sdm_dsd_rate_{0};
    struct SdmState {
        double i1[2]{0.0, 0.0};
        double i2[2]{0.0, 0.0};
        double q[2]{0.0, 0.0};
        double phase = 0.0;
        double prev_s[2]{0.0, 0.0};
        double cur_s[2]{0.0, 0.0};
        std::vector<int32_t> pcm_buf;
        size_t pcm_idx = 0;
        size_t pcm_avail = 0;
        void reset() {
            i1[0] = i1[1] = i2[0] = i2[1] = q[0] = q[1] = 0.0;
            prev_s[0] = prev_s[1] = cur_s[0] = cur_s[1] = 0.0;
            phase = 0.0;
            pcm_idx = pcm_avail = 0;
        }
    } sdm_{};

    uint32_t source_rate_hz_  = 0;
    uint16_t source_bits_     = 16;
    uint16_t source_channels_ = 2;
    double   duration_sec_    = 0.0;
    std::string cached_sacd_json_;

    // Telemetría lock-free (leída por get_status() sin bloquear jamás)
    std::atomic<PlaybackState> state_{PlaybackState::IDLE};
    std::atomic<bool>          paused_{false};
    std::atomic<double>        position_sec_{0.0};
    std::atomic<double>        duration_atomic_{0.0};
    std::atomic<bool>          active_is_dsd_{false};
    std::array<std::atomic<float>, 64> wave_bins_{};
    std::atomic<float>         meter_rms_l_{0.0f};
    std::atomic<float>         meter_rms_r_{0.0f};
    std::atomic<float>         meter_peak_l_{0.0f};
    std::atomic<float>         meter_peak_r_{0.0f};
    std::atomic<float>         meter_phase_{1.0f};
    std::atomic<bool>          active_is_dop_{false};
    std::atomic<bool>          active_is_native_dsd_{false};
    std::atomic<bool>          active_is_exclusive_{false};
    std::atomic<bool>          active_is_bit_perfect_{false};
    std::atomic<uint32_t>      active_src_rate_{0};
    std::atomic<uint32_t>      active_out_rate_{0};
    std::atomic<uint16_t>      active_src_bits_{0};
    std::atomic<uint16_t>      active_out_bits_{0};
    std::atomic<uint16_t>      active_channels_{2};
    std::atomic<uint64_t>      played_frames_{0};

    // Strings protegidas por meta_mutex_
    std::string format_label_;
    std::string transport_label_;
    std::string active_device_name_;
    std::string last_error_;

    // Pre-decodificador Gapless (abierto fuera del hilo de audio, swappeado en 0.00ms en EOF)
    struct GaplessPrepared {
        bool        valid        = false;
        SourceKind  kind         = SourceKind::NONE;
        std::string utf8_path;
        void*       flac_handle  = nullptr;
        WavState    wav{};
        uint32_t    sample_rate  = 0;
        uint16_t    bits         = 16;
        uint16_t    channels     = 2;
        double      duration_sec = 0.0;
        std::string format_label;
    } gapless_next_{};
    std::atomic<bool>     gapless_enabled_{true};
    std::atomic<uint64_t> gapless_transitions_{0};
    std::string           last_gapless_path_;

    // ReplayGain opcional (0.0 dB = bypass Bit-Perfect)
    std::atomic<double>   replay_gain_db_{0.0};
    std::atomic<double>   replay_gain_linear_{1.0};

    // Volumen
    std::atomic<int>    volume_percent_{100};
    std::atomic<double> volume_gain_{1.0};
    std::atomic<double> volume_db_{0.0};
    std::atomic<bool>   muted_{false};
    std::atomic<bool>   use_hw_endpoint_vol_{false};

    // Buffers scratch exclusivos del hilo de renderizado
    std::vector<int32_t> render_s32_;
    std::vector<uint8_t> render_raw_;

    // ── KODA DJ PRO Dual-Deck Mixer (cero overhead cuando dj_mode_enabled_ == false) ──
    struct DjSvfFilter {
        double ic1[2] = {0.0, 0.0};
        double ic2[2] = {0.0, 0.0};
        void reset() { ic1[0] = ic1[1] = ic2[0] = ic2[1] = 0.0; }
        // Cytomic SVF estable en sweeps rápidos (mode: -1=LPF, +1=HPF)
        double process(double v0, int ch, double fc, double q, double sr, bool is_hpf) {
            double f = std::clamp(fc, 25.0, sr * 0.44);
            double g = std::tan(3.14159265358979323846 * f / sr);
            double k = 1.0 / std::max(0.5, q);
            double a1 = 1.0 / (1.0 + g * (g + k));
            double a2 = g * a1;
            double a3 = g * a2;
            double v3 = v0 - ic2[ch];
            double v1 = a1 * ic1[ch] + a2 * v3;
            double v2 = ic2[ch] + a2 * ic1[ch] + a3 * v3;
            ic1[ch] = 2.0 * v1 - ic1[ch];
            ic2[ch] = 2.0 * v2 - ic2[ch];
            return is_hpf ? (v0 - k * v1 - v2) : v2;
        }
    };

    struct DjEchoUnit {
        static constexpr size_t kMaxFrames = 384000; // 2.0s @ 192 kHz (8s @ 48 kHz)
        std::vector<float> buf; // interleaved L/R
        size_t write_pos = 0;
        double damp_lp[2] = {0.0, 0.0};
        void ensure_allocated() {
            if (buf.size() != kMaxFrames * 2) {
                buf.assign(kMaxFrames * 2, 0.0f);
                write_pos = 0;
                damp_lp[0] = damp_lp[1] = 0.0;
            }
        }
        void clear() {
            if (!buf.empty()) std::fill(buf.begin(), buf.end(), 0.0f);
            write_pos = 0;
            damp_lp[0] = damp_lp[1] = 0.0;
        }
        inline void process_stereo(double in_l, double in_r, double send_gain, double feedback,
                                   size_t delay_frames, double& out_l, double& out_r) {
            if (buf.empty()) { out_l = 0.0; out_r = 0.0; return; }
            size_t d = std::clamp<size_t>(delay_frames, 64, kMaxFrames - 2);
            size_t rd = (write_pos + kMaxFrames - d) % kMaxFrames;
            // Sutil ping-pong estéreo para amplitud de club
            double tap_l = buf[rd * 2 + 0];
            double tap_r = buf[rd * 2 + 1];
            double fb_l = in_l * send_gain + tap_r * feedback * 0.94 + tap_l * feedback * 0.06;
            double fb_r = in_r * send_gain + tap_l * feedback * 0.94 + tap_r * feedback * 0.06;
            // Damping cálido (~3.5 kHz) en la cola de eco estilo DJM-900NXS2
            damp_lp[0] += 0.28 * (fb_l - damp_lp[0]);
            damp_lp[1] += 0.28 * (fb_r - damp_lp[1]);
            buf[write_pos * 2 + 0] = static_cast<float>(std::clamp(damp_lp[0], -1.5, 1.5));
            buf[write_pos * 2 + 1] = static_cast<float>(std::clamp(damp_lp[1], -1.5, 1.5));
            write_pos = (write_pos + 1) % kMaxFrames;
            out_l = tap_l;
            out_r = tap_r;
        }
    };

    // Reverb Wash-Out algorítmica estéreo (Schroeder 4-Comb + 2-Allpass con HPF >320 Hz en entrada para no enturbiar subgraves)
    struct DjReverbUnit {
        static constexpr int kNumCombs = 4;
        static constexpr int kNumAp    = 2;
        static constexpr size_t kMaxComb = 8192; // soporta hasta 192 kHz sin realloc
        static constexpr size_t kMaxAp   = 2560;
        std::vector<float> comb_l[kNumCombs], comb_r[kNumCombs];
        std::vector<float> ap_l[kNumAp], ap_r[kNumAp];
        size_t comb_pos[kNumCombs]{}, ap_pos[kNumAp]{};
        double comb_lp_l[kNumCombs]{}, comb_lp_r[kNumCombs]{};
        double hpf_x[2]{}, hpf_y[2]{};
        bool ready = false;

        void ensure_allocated() {
            if (ready) return;
            for (int i = 0; i < kNumCombs; ++i) {
                comb_l[i].assign(kMaxComb, 0.0f);
                comb_r[i].assign(kMaxComb, 0.0f);
            }
            for (int i = 0; i < kNumAp; ++i) {
                ap_l[i].assign(kMaxAp, 0.0f);
                ap_r[i].assign(kMaxAp, 0.0f);
            }
            clear();
            ready = true;
        }
        void clear() {
            for (int i = 0; i < kNumCombs; ++i) {
                if (!comb_l[i].empty()) std::fill(comb_l[i].begin(), comb_l[i].end(), 0.0f);
                if (!comb_r[i].empty()) std::fill(comb_r[i].begin(), comb_r[i].end(), 0.0f);
                comb_pos[i] = 0; comb_lp_l[i] = comb_lp_r[i] = 0.0;
            }
            for (int i = 0; i < kNumAp; ++i) {
                if (!ap_l[i].empty()) std::fill(ap_l[i].begin(), ap_l[i].end(), 0.0f);
                if (!ap_r[i].empty()) std::fill(ap_r[i].begin(), ap_r[i].end(), 0.0f);
                ap_pos[i] = 0;
            }
            hpf_x[0] = hpf_x[1] = hpf_y[0] = hpf_y[1] = 0.0;
        }
        inline void process_stereo(double in_l, double in_r, double send_gain, double decay,
                                   uint32_t sr, double& out_l, double& out_r) {
            if (!ready) { out_l = 0.0; out_r = 0.0; return; }
            // HPF 320 Hz obligatorio en entrada (evita que bombos/subgraves ensucien el PA)
            double a_hp = std::exp(-2.0 * 3.14159265358979323846 * 320.0 / std::max(8000.0, double(sr)));
            hpf_y[0] = a_hp * (hpf_y[0] + in_l - hpf_x[0]); hpf_x[0] = in_l;
            hpf_y[1] = a_hp * (hpf_y[1] + in_r - hpf_x[1]); hpf_x[1] = in_r;
            double xl = hpf_y[0] * send_gain;
            double xr = hpf_y[1] * send_gain;

            static constexpr size_t kBaseCombL[kNumCombs] = { 1116, 1188, 1277, 1356 };
            static constexpr size_t kBaseCombR[kNumCombs] = { 1139, 1211, 1300, 1379 };
            static constexpr size_t kBaseApL[kNumAp]      = { 556, 441 };
            static constexpr size_t kBaseApR[kNumAp]      = { 579, 464 };
            double scale = std::clamp(double(sr) / 44100.0, 0.5, 4.5);
            double fb = std::clamp(decay, 0.55, 0.94);

            double sum_l = 0.0, sum_r = 0.0;
            for (int i = 0; i < kNumCombs; ++i) {
                size_t len_l = std::clamp<size_t>(static_cast<size_t>(kBaseCombL[i] * scale), 64, kMaxComb - 1);
                size_t len_r = std::clamp<size_t>(static_cast<size_t>(kBaseCombR[i] * scale), 64, kMaxComb - 1);
                size_t pl = comb_pos[i] % len_l;
                size_t pr = comb_pos[i] % len_r;
                double yl = comb_l[i][pl];
                double yr = comb_r[i][pr];
                comb_lp_l[i] = yl * 0.72 + comb_lp_l[i] * 0.28;
                comb_lp_r[i] = yr * 0.72 + comb_lp_r[i] * 0.28;
                comb_l[i][pl] = static_cast<float>(std::clamp(xl + comb_lp_l[i] * fb, -1.5, 1.5));
                comb_r[i][pr] = static_cast<float>(std::clamp(xr + comb_lp_r[i] * fb, -1.5, 1.5));
                comb_pos[i] = (comb_pos[i] + 1) % kMaxComb;
                sum_l += yl;
                sum_r += yr;
            }
            sum_l *= 0.28; sum_r *= 0.28;
            for (int i = 0; i < kNumAp; ++i) {
                size_t len_l = std::clamp<size_t>(static_cast<size_t>(kBaseApL[i] * scale), 32, kMaxAp - 1);
                size_t len_r = std::clamp<size_t>(static_cast<size_t>(kBaseApR[i] * scale), 32, kMaxAp - 1);
                size_t pl = ap_pos[i] % len_l;
                size_t pr = ap_pos[i] % len_r;
                double bl = ap_l[i][pl];
                double br = ap_r[i][pr];
                ap_l[i][pl] = static_cast<float>(std::clamp(sum_l + bl * 0.5, -1.5, 1.5));
                ap_r[i][pr] = static_cast<float>(std::clamp(sum_r + br * 0.5, -1.5, 1.5));
                sum_l = bl - sum_l * 0.5;
                sum_r = br - sum_r * 0.5;
                ap_pos[i] = (ap_pos[i] + 1) % kMaxAp;
            }
            out_l = sum_l;
            out_r = sum_r;
        }
    };

    // Extractor de Stems en tiempo real (Mid-Side + Formantes Vocales 280Hz-3.8kHz -> Stem Vocal + Stem Ritmo)
    struct DjStemExtractor {
        DsdLpfBiquad lp_lo{}, lp_hi{};
        double mid_env = 0.0, side_env = 0.0;
        uint32_t rate = 0;

        void configure(uint32_t sr) {
            if (sr == 0) sr = 44100;
            if (rate != sr) {
                lp_lo.configure(sr, 280.0, 0.7071);
                lp_hi.configure(sr, 3800.0, 0.7071);
                rate = sr;
            }
        }
        void reset() { lp_lo.reset(); lp_hi.reset(); mid_env = side_env = 0.0; }

        inline void split(double l, double r, uint32_t sr,
                          double& voc_l, double& voc_r,
                          double& beat_l, double& beat_r) {
            configure(sr);
            double mid  = 0.5 * (l + r);
            double side = 0.5 * (l - r);
            double m_lo  = lp_lo.process(mid, 0);
            double m_lhi = lp_hi.process(mid, 0);
            double m_voc = m_lhi - m_lo;
            double m_hi  = mid - m_lhi;

            double s_lo  = lp_lo.process(side, 1);
            double s_lhi = lp_hi.process(side, 1);
            double s_voc = s_lhi - s_lo;
            double s_hi  = side - s_lhi;

            double a = 0.015;
            mid_env  += a * (std::abs(m_voc) - mid_env);
            side_env += a * (std::abs(s_voc) - side_env);
            double center_dom = std::clamp((mid_env - side_env * 0.45) / (mid_env + side_env + 1e-5), 0.14, 1.0);

            double v_core = m_voc * center_dom * 1.48;
            voc_l = v_core + s_voc * 0.14;
            voc_r = v_core - s_voc * 0.14;

            double b_mid  = m_lo + m_voc * 0.11 + m_hi;
            double b_side = s_lo + s_voc * 1.06 + s_hi;
            beat_l = b_mid + b_side;
            beat_r = b_mid - b_side;
        }
    };

    // Intro Épica de Set (Pad armónico afinado a la clave + Vocal Tease con Reverb + Riser + Snare Roll -> Drop!)
    struct DjEpicIntroState {
        std::vector<int32_t> hook_pcm;
        size_t   hook_frames = 0;
        uint32_t hook_rate   = 44100;
        double   bpm         = 124.0;
        double   root_hz     = 55.0;
        double   dur_sec     = 8.0;
        bool     soft_mode   = false;
        uint64_t frame_idx   = 0;
        uint64_t total_frames = 0;
        double   hook_pos    = 0.0;
        double   ph1 = 0.0, ph2 = 0.0, ph3 = 0.0;
        uint32_t rng_state   = 0x9E3779B9u;
        DjSvfFilter svf_hook{}, svf_noise{};
        DjStemExtractor stem{};
    } dj_intro_{};

    // Deck C: Capa viva de Stems (Vocal Teaser / Rhythm Layer tomado de Deck B o pista compatible)
    struct DjStemLayerState {
        bool     ready       = false;
        std::vector<int32_t> vocal_pcm;
        size_t   vocal_frames = 0;
        uint32_t vocal_rate   = 44100;
        std::vector<int32_t> rhythm_pcm;
        size_t   rhythm_frames = 0;
        uint32_t rhythm_rate   = 44100;
        double   pitch_ratio = 1.0;
        double   bpm_a       = 120.0;
        double   pos         = 0.0;
        double   env         = 0.0;
        std::string title;
        DjStemExtractor stem_c{};
        DjStemExtractor stem_a{};
    } dj_stem_c_{};

    struct DjDeckB {
        bool             valid            = false;
        SourceKind       kind             = SourceKind::NONE;
        std::string      utf8_path;
        void*            flac_handle      = nullptr;
        WavState         wav{};
        MfState          mf{};
        int              opened_fd        = -1;
        std::unique_ptr<hifi::dsd::DsdReader> dsd_reader;
        uint32_t         dsd_rate_hz      = 0;
        uint32_t         sample_rate      = 44100;
        uint16_t         bits             = 16;
        uint16_t         channels         = 2;
        double           duration_sec     = 0.0;
        double           cue_in_sec       = 0.0;
        double           mix_duration_sec = 10.0;
        double           pitch_start      = 1.0;
        double           auto_gain_lin    = 1.0;
        DjTransitionType trans_type       = DjTransitionType::BASS_SWAP;
        double           bpm_a            = 120.0;
        bool             vocal_clash      = false;
        std::string      format_label;
        std::vector<int32_t> mix_pcm; // Frames pre-decodificados de la transición (0 I/O en audio callback)
        size_t           mix_pcm_frames   = 0;
        uint64_t         frames_before_tail = 0; // Frames de Deck B desde 0 hasta el inicio de mix_pcm
    } dj_deck_b_{};

    std::atomic<bool>     dj_mode_enabled_{false};
    std::atomic<bool>     dj_staged_{false};
    std::atomic<bool>     dj_mixing_{false};
    std::atomic<double>   dj_crossfade_pos_{0.0};
    std::atomic<double>   dj_active_pitch_b_{1.0};
    std::atomic<bool>     dj_bass_swapped_{false};
    std::atomic<double>   dj_a_eq_lo_{1.0}, dj_a_eq_mid_{1.0}, dj_a_eq_hi_{1.0};
    std::atomic<double>   dj_b_eq_lo_{0.0}, dj_b_eq_mid_{0.0}, dj_b_eq_hi_{0.0};
    std::atomic<double>   dj_vu_a_{0.0}, dj_vu_b_{0.0};
    std::atomic<double>   dj_deck_a_bpm_{120.0};
    std::atomic<double>   dj_deck_a_phase_{0.0};
    std::atomic<double>   dj_deck_a_drop_sec_{0.0};
    std::atomic<double>   dj_deck_a_chorus_sec_{0.0};
    std::atomic<int>      dj_deck_a_energy_{5};
    std::atomic<bool>     dj_auto_fx_enabled_{true};
    std::atomic<int>      dj_auto_fx_code_{0};
    std::atomic<bool>     dj_intro_active_{false};
    std::atomic<double>   dj_intro_progress_{0.0};
    std::atomic<int>      dj_intro_phase_code_{0};
    std::atomic<bool>     dj_stem_layer_ready_{false};
    std::atomic<int>      dj_stem_layer_mode_{0}; // 0=OFF, 1=VOCAL, 2=RHYTHM
    std::string           dj_stem_layer_title_;
    DjStemExtractor       dj_stem_trans_a_{}, dj_stem_trans_b_{};
    std::atomic<double>   dj_live_filter_{0.0};    // -1..+1 Color FX
    std::atomic<bool>     dj_live_echo_{false};
    std::atomic<double>   dj_live_echo_beats_{0.75};
    std::atomic<int>      dj_live_loop_beats_{0};  // 0, 1, 2, 4
    std::atomic<int>      dj_active_trans_type_{0};
    std::atomic<uint64_t> dj_transitions_{0};
    std::atomic<bool>     is_live_stream_{false};
    std::thread           live_reader_thread_;
    std::atomic<bool>     live_reader_stop_{false};
    std::atomic<bool>     live_reader_eof_{false};
    std::mutex            live_fifo_mutex_;
    std::deque<int32_t>   live_pcm_fifo_;
    std::string           dj_phase_label_;
    std::string           dj_staged_path_;
    std::string           dj_last_mixed_path_;

    uint64_t              dj_mix_frame_       = 0;
    uint64_t              dj_mix_total_frames_ = 0;
    double                dj_b_pos_           = 0.0;
    // 3-Band Isolator EQ biquads (220 Hz y 3200 Hz) para A y B
    DsdLpfBiquad          dj_lpf_lo_a_{}, dj_lpf_hi_a_{};
    DsdLpfBiquad          dj_lpf_lo_b_{}, dj_lpf_hi_b_{};
    uint32_t              dj_lpf_rate_        = 0;
    // Color FX Resonant SVF + Stereo Beat Echo + Reverb Wash + Auto-Loop / Vinyl-Brake / Backspin Buffer
    DjSvfFilter           dj_svf_a_{}, dj_svf_b_{}, dj_svf_master_{};
    DjEchoUnit            dj_echo_trans_{}, dj_echo_live_{};
    DjReverbUnit          dj_reverb_trans_{};
    std::vector<float>    dj_loop_buf_;       // Captura estéreo de 4 beats para Loop Roll / Vinyl Brake / Live Loop
    size_t                dj_loop_cap_frames_ = 0;
    size_t                dj_loop_write_      = 0;
    double                dj_loop_read_       = 0.0;
    bool                  dj_loop_captured_   = false;
    int                   dj_prev_live_loop_  = 0;
    double                dj_live_filter_sm_  = 0.0;
    double                dj_auto_echo_tail_  = 0.0;
    double                dj_auto_echo_beats_ = 0.75;

    // Cola PCM residual tras handoff de Deck B -> Deck A (garantiza continuidad 0.00ms)
    std::vector<int32_t>  dj_tail_pcm_;
    size_t                dj_tail_pos_        = 0;
};

} // namespace hifi::win
