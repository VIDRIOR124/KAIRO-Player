#pragma once
// ═══════════════════════════════════════════════════════════════════════
// autoeq_db.h — Buscador AutoEQ (GitHub jaakkopasanen/AutoEq + Offline DB)
//               + Parser universal ParametricEQ.txt (AutoEQ / squig.link)
// ═══════════════════════════════════════════════════════════════════════

#include "parametric_eq.h"
#include <array>
#include <functional>
#include <nlohmann/json.hpp>
#include <string>
#include <vector>

namespace hifi::native {

struct AutoEqProfile {
    std::string id;
    std::string name;
    std::string source;     // ej. "oratory1990", "Crinacle", "AutoEQ Offline"
    std::string rawUrl;     // URL al ParametricEQ.txt si es remoto
    double      preampDb = 0.0;
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands> bands{};
    bool        hasBands = false;
};

using HttpGetFn = std::function<bool(const std::string& url, std::string& out_body)>;

class AutoEqDatabase {
public:
    explicit AutoEqDatabase(std::string cache_dir);

    /** Busca modelos de audífonos/IEMs en la base offline + índice oficial de AutoEQ. */
    nlohmann::json search(const std::string& query, const HttpGetFn& http_get, int max_results = 30);

    /** Obtiene/descarga los 10 filtros paramétricos reales para un perfil seleccionado. */
    bool resolve_profile(const std::string& id, const std::string& raw_url,
                         const HttpGetFn& http_get, AutoEqProfile& out);

    /** Parsea cualquier texto ParametricEQ.txt de AutoEQ o squig.link. */
    static bool parse_parametric_eq_txt(
        const std::string& text,
        double& out_preamp_db,
        std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands>& out_bands
    );

private:
    bool ensure_online_index(const HttpGetFn& http_get);
    std::string cache_dir_;
    std::vector<AutoEqProfile> offline_profiles_;
    std::vector<AutoEqProfile> online_index_;
    bool index_loaded_ = false;
};

} // namespace hifi::native
