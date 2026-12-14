// ═══════════════════════════════════════════════════════════════════════
// autoeq_db.cpp — Buscador de Perfiles AutoEQ (Offline + GitHub Live DB)
// ═══════════════════════════════════════════════════════════════════════

#include "autoeq_db.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <sstream>

namespace fs = std::filesystem;
using json = nlohmann::json;

namespace hifi::native {

namespace {

std::string lower_str(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

std::string url_encode_path(const std::string& p) {
    std::ostringstream oss;
    for (unsigned char c : p) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~' || c == '/') {
            oss << static_cast<char>(c);
        } else {
            char buf[4];
            std::snprintf(buf, sizeof(buf), "%%%02X", c);
            oss << buf;
        }
    }
    return oss.str();
}

std::array<hifi::audio::EqBandConfig, 10> default_bands() {
    static constexpr double freqs[10] = {31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0};
    std::array<hifi::audio::EqBandConfig, 10> b{};
    for (size_t i = 0; i < 10; ++i) {
        b[i].enabled = true;
        b[i].type    = hifi::audio::EqFilterType::PEAK;
        b[i].freq_hz = freqs[i];
        b[i].gain_db = 0.0;
        b[i].q       = 1.414;
    }
    return b;
}

AutoEqProfile make_offline(const std::string& id, const std::string& name, const std::string& src, const std::string& peq_txt) {
    AutoEqProfile p;
    p.id = id;
    p.name = name;
    p.source = src;
    p.hasBands = AutoEqDatabase::parse_parametric_eq_txt(peq_txt, p.preampDb, p.bands);
    return p;
}

} // namespace

AutoEqDatabase::AutoEqDatabase(std::string cache_dir) : cache_dir_(std::move(cache_dir)) {
    // Catálogo curado offline de modelos populares (funciona instantáneo incluso sin Internet)
    offline_profiles_ = {
        make_offline("off_hd600", "Sennheiser HD 600", "oratory1990 (Harman)",
            "Preamp: -5.6 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.71\n"
            "Filter 2: ON PK Fc 210 Hz Gain -1.2 dB Q 1.40\n"
            "Filter 3: ON PK Fc 1150 Hz Gain -1.0 dB Q 1.80\n"
            "Filter 4: ON PK Fc 3200 Hz Gain -2.2 dB Q 2.50\n"
            "Filter 5: ON PK Fc 5400 Hz Gain 1.8 dB Q 3.00\n"
            "Filter 6: ON HSC Fc 10000 Hz Gain 1.5 dB Q 0.71\n"),
        make_offline("off_hd650", "Sennheiser HD 650 / HD 6XX", "oratory1990 (Harman)",
            "Preamp: -6.2 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 6.0 dB Q 0.71\n"
            "Filter 2: ON PK Fc 190 Hz Gain -2.0 dB Q 1.20\n"
            "Filter 3: ON PK Fc 1100 Hz Gain -0.8 dB Q 2.00\n"
            "Filter 4: ON PK Fc 3500 Hz Gain -1.4 dB Q 2.80\n"
            "Filter 5: ON PK Fc 6500 Hz Gain 2.4 dB Q 2.50\n"
            "Filter 6: ON HSC Fc 10000 Hz Gain 2.2 dB Q 0.71\n"),
        make_offline("off_hd800s", "Sennheiser HD 800 S", "oratory1990 (Harman)",
            "Preamp: -6.4 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 6.2 dB Q 0.71\n"
            "Filter 2: ON PK Fc 180 Hz Gain -1.6 dB Q 1.20\n"
            "Filter 3: ON PK Fc 2100 Hz Gain 2.8 dB Q 1.80\n"
            "Filter 4: ON PK Fc 5800 Hz Gain -4.5 dB Q 3.50\n"
            "Filter 5: ON PK Fc 10200 Hz Gain -2.0 dB Q 4.00\n"),
        make_offline("off_xm5", "Sony WH-1000XM5", "oratory1990 (Harman)",
            "Preamp: -3.2 dB\n"
            "Filter 1: ON PK Fc 125 Hz Gain -4.8 dB Q 0.80\n"
            "Filter 2: ON PK Fc 280 Hz Gain -2.4 dB Q 1.40\n"
            "Filter 3: ON PK Fc 850 Hz Gain 1.6 dB Q 1.50\n"
            "Filter 4: ON PK Fc 2600 Hz Gain 3.2 dB Q 1.60\n"
            "Filter 5: ON PK Fc 4900 Hz Gain -2.1 dB Q 3.20\n"
            "Filter 6: ON HSC Fc 9500 Hz Gain 2.0 dB Q 0.71\n"),
        make_offline("off_xm4", "Sony WH-1000XM4", "oratory1990 (Harman)",
            "Preamp: -3.5 dB\n"
            "Filter 1: ON PK Fc 110 Hz Gain -5.2 dB Q 0.75\n"
            "Filter 2: ON PK Fc 320 Hz Gain -1.8 dB Q 1.50\n"
            "Filter 3: ON PK Fc 2700 Hz Gain 3.4 dB Q 1.80\n"
            "Filter 4: ON PK Fc 5600 Hz Gain -2.5 dB Q 3.50\n"
            "Filter 5: ON HSC Fc 10000 Hz Gain 1.8 dB Q 0.71\n"),
        make_offline("off_chu2", "Moondrop Chu II (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -2.6 dB\n"
            "Filter 1: ON LSC Fc 80 Hz Gain 1.8 dB Q 0.71\n"
            "Filter 2: ON PK Fc 220 Hz Gain -1.4 dB Q 1.40\n"
            "Filter 3: ON PK Fc 1600 Hz Gain 1.2 dB Q 1.80\n"
            "Filter 4: ON PK Fc 3100 Hz Gain -1.6 dB Q 2.60\n"
            "Filter 5: ON PK Fc 5800 Hz Gain -2.2 dB Q 4.00\n"
            "Filter 6: ON PK Fc 11500 Hz Gain 2.5 dB Q 2.20\n"),
        make_offline("off_blessing3", "Moondrop Blessing 3 (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -4.2 dB\n"
            "Filter 1: ON LSC Fc 95 Hz Gain 4.0 dB Q 0.71\n"
            "Filter 2: ON PK Fc 260 Hz Gain -1.0 dB Q 1.50\n"
            "Filter 3: ON PK Fc 3000 Hz Gain -1.4 dB Q 2.50\n"
            "Filter 4: ON PK Fc 6400 Hz Gain -2.2 dB Q 4.20\n"
            "Filter 5: ON HSC Fc 11000 Hz Gain 1.5 dB Q 0.71\n"),
        make_offline("off_zerored", "Truthear x Crinacle ZERO:RED (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -2.4 dB\n"
            "Filter 1: ON LSC Fc 85 Hz Gain 2.2 dB Q 0.71\n"
            "Filter 2: ON PK Fc 250 Hz Gain -0.8 dB Q 1.40\n"
            "Filter 3: ON PK Fc 2800 Hz Gain 1.2 dB Q 2.20\n"
            "Filter 4: ON PK Fc 6200 Hz Gain -1.5 dB Q 3.80\n"
            "Filter 5: ON HSC Fc 12000 Hz Gain 1.6 dB Q 0.71\n"),
        make_offline("off_hexa", "Truthear HEXA (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -3.8 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 3.6 dB Q 0.71\n"
            "Filter 2: ON PK Fc 290 Hz Gain -1.1 dB Q 1.50\n"
            "Filter 3: ON PK Fc 3200 Hz Gain -0.9 dB Q 2.40\n"
            "Filter 4: ON PK Fc 8200 Hz Gain -1.8 dB Q 4.50\n"),
        make_offline("off_fh3", "FiiO FH3 (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -3.0 dB\n"
            "Filter 1: ON PK Fc 110 Hz Gain -1.8 dB Q 1.00\n"
            "Filter 2: ON PK Fc 360 Hz Gain 1.4 dB Q 1.40\n"
            "Filter 3: ON PK Fc 1550 Hz Gain -2.4 dB Q 2.40\n"
            "Filter 4: ON PK Fc 3200 Hz Gain 2.6 dB Q 1.90\n"
            "Filter 5: ON PK Fc 6000 Hz Gain -3.2 dB Q 3.60\n"
            "Filter 6: ON HSC Fc 10500 Hz Gain 2.2 dB Q 0.71\n"),
        make_offline("off_ft1", "FiiO FT1", "AutoEQ (Harman Over-Ear)",
            "Preamp: -2.8 dB\n"
            "Filter 1: ON PK Fc 90 Hz Gain -2.2 dB Q 0.90\n"
            "Filter 2: ON PK Fc 240 Hz Gain -1.4 dB Q 1.50\n"
            "Filter 3: ON PK Fc 1800 Hz Gain 2.0 dB Q 1.60\n"
            "Filter 4: ON PK Fc 4800 Hz Gain -2.6 dB Q 3.40\n"
            "Filter 5: ON HSC Fc 10000 Hz Gain 1.5 dB Q 0.71\n"),
        make_offline("off_dt770", "Beyerdynamic DT 770 Pro (80/250 Ohm)", "oratory1990 (Harman)",
            "Preamp: -4.8 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 3.0 dB Q 0.71\n"
            "Filter 2: ON PK Fc 210 Hz Gain 3.8 dB Q 2.20\n"
            "Filter 3: ON PK Fc 3800 Hz Gain 2.4 dB Q 2.50\n"
            "Filter 4: ON PK Fc 6100 Hz Gain -4.5 dB Q 4.00\n"
            "Filter 5: ON PK Fc 8400 Hz Gain -5.2 dB Q 4.50\n"
            "Filter 6: ON HSC Fc 11000 Hz Gain -2.0 dB Q 0.71\n"),
        make_offline("off_dt990", "Beyerdynamic DT 990 Pro", "oratory1990 (Harman)",
            "Preamp: -5.4 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 5.2 dB Q 0.71\n"
            "Filter 2: ON PK Fc 175 Hz Gain -3.4 dB Q 1.10\n"
            "Filter 3: ON PK Fc 2400 Hz Gain 1.8 dB Q 1.80\n"
            "Filter 4: ON PK Fc 8300 Hz Gain -6.8 dB Q 3.80\n"
            "Filter 5: ON HSC Fc 11500 Hz Gain -2.5 dB Q 0.71\n"),
        make_offline("off_sundara", "HiFiMAN Sundara (2020)", "oratory1990 (Harman)",
            "Preamp: -6.0 dB\n"
            "Filter 1: ON LSC Fc 105 Hz Gain 5.8 dB Q 0.71\n"
            "Filter 2: ON PK Fc 2100 Hz Gain 2.8 dB Q 1.90\n"
            "Filter 3: ON PK Fc 4800 Hz Gain -1.8 dB Q 3.50\n"
            "Filter 4: ON PK Fc 8600 Hz Gain -2.6 dB Q 4.20\n"),
        make_offline("off_m50x", "Audio-Technica ATH-M50x", "oratory1990 (Harman)",
            "Preamp: -3.2 dB\n"
            "Filter 1: ON PK Fc 125 Hz Gain -3.6 dB Q 0.85\n"
            "Filter 2: ON PK Fc 320 Hz Gain 2.2 dB Q 1.60\n"
            "Filter 3: ON PK Fc 1450 Hz Gain -1.8 dB Q 2.20\n"
            "Filter 4: ON PK Fc 3500 Hz Gain 2.8 dB Q 2.00\n"
            "Filter 5: ON PK Fc 5100 Hz Gain -3.5 dB Q 3.80\n"),
        make_offline("off_app2", "Apple AirPods Pro 2", "oratory1990 (Harman IEM)",
            "Preamp: -2.0 dB\n"
            "Filter 1: ON LSC Fc 75 Hz Gain 1.2 dB Q 0.71\n"
            "Filter 2: ON PK Fc 220 Hz Gain -1.6 dB Q 1.20\n"
            "Filter 3: ON PK Fc 1800 Hz Gain 1.1 dB Q 1.80\n"
            "Filter 4: ON PK Fc 5400 Hz Gain -2.0 dB Q 3.50\n"
            "Filter 5: ON HSC Fc 10500 Hz Gain 1.8 dB Q 0.71\n"),
        make_offline("off_apmax", "Apple AirPods Max", "oratory1990 (Harman)",
            "Preamp: -3.4 dB\n"
            "Filter 1: ON PK Fc 150 Hz Gain -2.4 dB Q 0.90\n"
            "Filter 2: ON PK Fc 1100 Hz Gain -1.5 dB Q 1.80\n"
            "Filter 3: ON PK Fc 3100 Hz Gain 3.2 dB Q 1.90\n"
            "Filter 4: ON PK Fc 6200 Hz Gain 2.0 dB Q 3.00\n"),
        make_offline("off_7hz_zero", "7Hz Salnotes Zero (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -3.5 dB\n"
            "Filter 1: ON LSC Fc 100 Hz Gain 3.4 dB Q 0.71\n"
            "Filter 2: ON PK Fc 280 Hz Gain -0.8 dB Q 1.40\n"
            "Filter 3: ON PK Fc 3100 Hz Gain -1.2 dB Q 2.60\n"
            "Filter 4: ON PK Fc 11500 Hz Gain -2.8 dB Q 4.50\n"),
        make_offline("off_waner", "Tangzu Wan'er S.G (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -2.2 dB\n"
            "Filter 1: ON LSC Fc 85 Hz Gain 1.6 dB Q 0.71\n"
            "Filter 2: ON PK Fc 240 Hz Gain -1.8 dB Q 1.20\n"
            "Filter 3: ON PK Fc 2600 Hz Gain 1.4 dB Q 2.00\n"
            "Filter 4: ON PK Fc 7200 Hz Gain -2.0 dB Q 4.00\n"),
        make_offline("off_kzzsn", "KZ ZSN Pro / ZSN Pro X (IEM)", "Crinacle (Harman IEM)",
            "Preamp: -2.0 dB\n"
            "Filter 1: ON PK Fc 90 Hz Gain -2.8 dB Q 0.90\n"
            "Filter 2: ON PK Fc 550 Hz Gain 2.4 dB Q 1.20\n"
            "Filter 3: ON PK Fc 2600 Hz Gain -3.8 dB Q 2.20\n"
            "Filter 4: ON PK Fc 4800 Hz Gain -4.5 dB Q 3.20\n"
            "Filter 5: ON PK Fc 8200 Hz Gain -4.0 dB Q 4.00\n"),
        make_offline("off_koss", "Koss Porta Pro / KSC75", "oratory1990 (Harman)",
            "Preamp: -5.0 dB\n"
            "Filter 1: ON LSC Fc 65 Hz Gain 4.8 dB Q 0.71\n"
            "Filter 2: ON PK Fc 190 Hz Gain -4.2 dB Q 0.90\n"
            "Filter 3: ON PK Fc 4200 Hz Gain 3.6 dB Q 2.00\n"
            "Filter 4: ON HSC Fc 9500 Hz Gain 3.0 dB Q 0.71\n"),
        make_offline("off_boseqc", "Bose QuietComfort 45 / Ultra", "oratory1990 (Harman)",
            "Preamp: -2.8 dB\n"
            "Filter 1: ON PK Fc 140 Hz Gain -2.2 dB Q 1.00\n"
            "Filter 2: ON PK Fc 2400 Hz Gain 2.4 dB Q 1.80\n"
            "Filter 3: ON PK Fc 5600 Hz Gain -3.6 dB Q 3.20\n"
            "Filter 4: ON PK Fc 8500 Hz Gain -2.2 dB Q 4.00\n")
    };
}

bool AutoEqDatabase::parse_parametric_eq_txt(
    const std::string& text,
    double& out_preamp_db,
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands>& out_bands
) {
    out_preamp_db = 0.0;
    out_bands = default_bands();
    // Inicialmente apagamos todas y solo encendemos las bandas parseadas
    for (auto& b : out_bands) b.enabled = false;

    std::istringstream iss(text);
    std::string line;
    size_t idx = 0;
    int parsed_count = 0;

    while (std::getline(iss, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        std::string low = lower_str(line);

        if (low.rfind("preamp:", 0) == 0) {
            double v = 0.0;
            if (std::sscanf(line.c_str() + 7, "%lf", &v) == 1) {
                out_preamp_db = std::clamp(v, -24.0, 12.0);
            }
            continue;
        }

        if (low.rfind("filter", 0) == 0 && idx < out_bands.size()) {
            // Formato estándar Equalizer APO / Peace / AutoEQ / squig.link / REW:
            // Filter 1: ON PK Fc 105 Hz Gain 5.5 dB Q 0.71
            // Filter 2: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.71
            // Filter 3: ON HPQ Fc 30 Hz Q 0.71  (LP/HP no requieren Gain)
            bool is_on = (low.find(" on ") != std::string::npos || low.find(":on ") != std::string::npos);
            auto fc_pos = low.find("fc ");
            auto g_pos  = low.find("gain ");
            auto q_pos  = low.find(" q ");
            if (fc_pos != std::string::npos) {
                double fc = 1000.0, g = 0.0, q = 1.414;
                std::sscanf(line.c_str() + fc_pos + 3, "%lf", &fc);
                if (g_pos != std::string::npos) std::sscanf(line.c_str() + g_pos + 5, "%lf", &g);
                if (q_pos != std::string::npos) std::sscanf(line.c_str() + q_pos + 3, "%lf", &q);

                hifi::audio::EqFilterType ftype = hifi::audio::EqFilterType::PEAK;
                bool is_pass = false;
                if (low.find(" lsc ") != std::string::npos || low.find(" ls ") != std::string::npos || low.find(" lsq ") != std::string::npos) {
                    ftype = hifi::audio::EqFilterType::LOW_SHELF;
                } else if (low.find(" hsc ") != std::string::npos || low.find(" hs ") != std::string::npos || low.find(" hsq ") != std::string::npos) {
                    ftype = hifi::audio::EqFilterType::HIGH_SHELF;
                } else if (low.find(" lpq ") != std::string::npos || low.find(" lp ") != std::string::npos) {
                    ftype = hifi::audio::EqFilterType::LOW_PASS;
                    is_pass = true;
                    if (q_pos == std::string::npos) q = 0.707;
                } else if (low.find(" hpq ") != std::string::npos || low.find(" hp ") != std::string::npos) {
                    ftype = hifi::audio::EqFilterType::HIGH_PASS;
                    is_pass = true;
                    if (q_pos == std::string::npos) q = 0.707;
                }
                if (g_pos == std::string::npos && !is_pass) continue;

                out_bands[idx].enabled = is_on;
                out_bands[idx].type    = ftype;
                out_bands[idx].freq_hz = std::clamp(fc, 20.0, 20000.0);
                out_bands[idx].gain_db = std::clamp(g, -20.0, 20.0);
                out_bands[idx].q       = std::clamp(q, 0.1, 18.0);
                ++idx;
                ++parsed_count;
            }
        }
    }

    if (parsed_count == 0) return false;

    // Rellenar bandas sobrantes con frecuencias limpias a 0 dB (deshabilitadas)
    static constexpr double fallback_freqs[10] = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    for (size_t i = idx; i < out_bands.size(); ++i) {
        out_bands[i].enabled = false;
        out_bands[i].type    = hifi::audio::EqFilterType::PEAK;
        out_bands[i].freq_hz = fallback_freqs[i];
        out_bands[i].gain_db = 0.0;
        out_bands[i].q       = 1.414;
    }
    return true;
}

bool AutoEqDatabase::ensure_online_index(const HttpGetFn& http_get) {
    if (index_loaded_) return !online_index_.empty();
    index_loaded_ = true;

    fs::path idx_file = fs::path(cache_dir_) / "autoeq_index.md";
    std::string body;
    std::error_code ec;
    if (fs::is_regular_file(idx_file, ec) && fs::file_size(idx_file, ec) > 10000) {
        std::ifstream f(idx_file);
        body.assign(std::istreambuf_iterator<char>(f), std::istreambuf_iterator<char>());
    } else if (http_get) {
        if (http_get("https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md", body) && body.size() > 10000) {
            std::ofstream of(idx_file, std::ios::binary);
            if (of.is_open()) of.write(body.data(), static_cast<std::streamsize>(body.size()));
        }
    }

    if (body.empty()) return false;

    // Formato de cada línea en INDEX.md:
    // - [Sennheiser HD 600](./oratory1990/over-ear/Sennheiser%20HD%20600) by oratory1990
    std::istringstream iss(body);
    std::string line;
    int seq = 0;
    while (std::getline(iss, line)) {
        if (line.size() < 12 || line[0] != '-') continue;
        auto b1 = line.find('[');
        auto b2 = (b1 != std::string::npos) ? line.find("](", b1 + 1) : std::string::npos;
        auto p2 = (b2 != std::string::npos) ? line.find(')', b2 + 2) : std::string::npos;
        if (b1 == std::string::npos || b2 == std::string::npos || p2 == std::string::npos) continue;

        std::string name = line.substr(b1 + 1, b2 - b1 - 1);
        std::string rel  = line.substr(b2 + 2, p2 - b2 - 2);
        if (rel.rfind("./", 0) == 0) rel = rel.substr(2);
        std::string src = "AutoEQ";
        auto by_pos = line.find(" by ", p2);
        if (by_pos != std::string::npos) src = line.substr(by_pos + 4);
        while (!src.empty() && (src.back() == '\r' || src.back() == '\n' || src.back() == ' ')) src.pop_back();

        // Extraer el nombre de carpeta final ya codificado en URL para armar <rel>/<folder>%20ParametricEQ.txt
        auto sl = rel.find_last_of('/');
        std::string leaf = (sl != std::string::npos) ? rel.substr(sl + 1) : rel;
        std::string raw_url = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/" +
                              rel + "/" + leaf + "%20ParametricEQ.txt";

        AutoEqProfile prof;
        prof.id = "aeq_" + std::to_string(++seq);
        prof.name = name;
        prof.source = src;
        prof.rawUrl = raw_url;
        online_index_.push_back(std::move(prof));
    }
    return !online_index_.empty();
}

json AutoEqDatabase::search(const std::string& query, const HttpGetFn& http_get, int max_results) {
    std::string q = lower_str(query);
    std::vector<std::string> tokens;
    {
        std::istringstream iss(q);
        std::string tok;
        while (iss >> tok) tokens.push_back(tok);
    }

    auto matches = [&](const AutoEqProfile& p) -> int {
        if (tokens.empty()) return 10;
        std::string hay = lower_str(p.name + " " + p.source);
        int score = 0;
        for (const auto& tk : tokens) {
            if (hay.find(tk) == std::string::npos) return 0;
            score += 10;
        }
        if (lower_str(p.name).rfind(q, 0) == 0) score += 25;
        if (lower_str(p.source).find("oratory1990") != std::string::npos) score += 8;
        else if (lower_str(p.source).find("crinacle") != std::string::npos) score += 6;
        return score;
    };

    struct Scored { int score; const AutoEqProfile* prof; };
    std::vector<Scored> hits;

    // 1. Offline profiles (siempre instantáneos)
    for (const auto& p : offline_profiles_) {
        int s = matches(p);
        if (s > 0) hits.push_back({s + 5, &p});
    }

    // 2. Índice online completo de AutoEQ (si el usuario escribió búsqueda)
    if (!tokens.empty() && ensure_online_index(http_get)) {
        for (const auto& p : online_index_) {
            int s = matches(p);
            if (s > 0) hits.push_back({s, &p});
        }
    }

    std::sort(hits.begin(), hits.end(), [](const Scored& a, const Scored& b) {
        if (a.score != b.score) return a.score > b.score;
        return a.prof->name < b.prof->name;
    });

    json out = json::array();
    int added = 0;
    for (const auto& h : hits) {
        if (added >= max_results) break;
        out.push_back({
            {"id", h.prof->id},
            {"name", h.prof->name},
            {"source", h.prof->source},
            {"rawUrl", h.prof->rawUrl},
            {"isOffline", h.prof->hasBands}
        });
        ++added;
    }
    return out;
}

bool AutoEqDatabase::resolve_profile(const std::string& id, const std::string& raw_url,
                                     const HttpGetFn& http_get, AutoEqProfile& out) {
    for (const auto& p : offline_profiles_) {
        if (p.id == id) { out = p; return true; }
    }
    std::string url = raw_url;
    if (url.empty()) {
        for (const auto& p : online_index_) {
            if (p.id == id) { out = p; url = p.rawUrl; break; }
        }
    } else {
        out.id = id;
        out.rawUrl = url;
    }
    if (url.empty() || !http_get) return false;

    std::string txt;
    if (!http_get(url, txt) || txt.empty()) return false;
    out.hasBands = parse_parametric_eq_txt(txt, out.preampDb, out.bands);
    return out.hasBands;
}

} // namespace hifi::native
