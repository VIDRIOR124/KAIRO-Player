#include "kairo_tonal_palette.h"

#include <algorithm>
#include <cmath>

namespace kairo::qt {

namespace {

inline double srgbToLin(double v) {
    return (v <= 0.04045) ? (v / 12.92) : std::pow((v + 0.055) / 1.055, 2.4);
}

inline double linToSrgb(double v) {
    const double c = std::clamp(v, 0.0, 1.0);
    return (c <= 0.0031308) ? (c * 12.92) : (1.055 * std::pow(c, 1.0 / 2.4) - 0.055);
}

struct Oklch {
    double L;
    double C;
    double h; // radians
};

inline Oklch colorToOklch(const QColor& col) {
    const double rl = srgbToLin(col.redF());
    const double gl = srgbToLin(col.greenF());
    const double bl = srgbToLin(col.blueF());
    const double l = std::cbrt(0.4122214708 * rl + 0.5363325363 * gl + 0.0514459929 * bl);
    const double m = std::cbrt(0.2119034982 * rl + 0.6806995451 * gl + 0.1073969566 * bl);
    const double s = std::cbrt(0.0883024619 * rl + 0.2817188376 * gl + 0.6299787005 * bl);
    const double okL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
    const double okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
    const double okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
    return {okL, std::sqrt(okA * okA + okB * okB), std::atan2(okB, okA)};
}

inline void oklchToLinRgb(double L, double C, double hRad, double out[3]) {
    const double a = C * std::cos(hRad);
    const double b = C * std::sin(hRad);
    const double l_ = L + 0.3963377774 * a + 0.2158037573 * b;
    const double m_ = L - 0.1055613458 * a - 0.0638541728 * b;
    const double s_ = L - 0.0894841775 * a - 1.2914855480 * b;
    const double l = l_ * l_ * l_;
    const double m = m_ * m_ * m_;
    const double s = s_ * s_ * s_;
    out[0] = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
    out[1] = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
    out[2] = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
}

inline QColor oklchToColor(double L, double targetC, double hRad) {
    double lo = 0.0;
    double hi = std::max(0.0, targetC);
    double rgb[3]{};
    for (int i = 0; i < 12; ++i) {
        const double mid = (lo + hi) * 0.5;
        oklchToLinRgb(L, mid, hRad, rgb);
        if (rgb[0] >= 0.0 && rgb[0] <= 1.0 &&
            rgb[1] >= 0.0 && rgb[1] <= 1.0 &&
            rgb[2] >= 0.0 && rgb[2] <= 1.0) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    oklchToLinRgb(L, lo, hRad, rgb);
    return QColor(
        std::clamp(static_cast<int>(std::round(linToSrgb(rgb[0]) * 255.0)), 0, 255),
        std::clamp(static_cast<int>(std::round(linToSrgb(rgb[1]) * 255.0)), 0, 255),
        std::clamp(static_cast<int>(std::round(linToSrgb(rgb[2]) * 255.0)), 0, 255)
    );
}

inline QColor pickBestInk(const QColor& fill) {
    const QColor darkInk(17, 18, 22);
    const QColor lightInk(248, 248, 250);
    return (contrastRatioWcag(fill, darkInk) >= contrastRatioWcag(fill, lightInk)) ? darkInk : lightInk;
}

inline QColor ensureContrastAgainst(QColor c, const QColor& bg, double minRatio, bool lighten) {
    if (contrastRatioWcag(c, bg) >= minRatio) return c;
    Oklch lch = colorToOklch(c);
    for (int i = 0; i < 16; ++i) {
        lch.L = lighten ? std::min(0.96, lch.L + 0.025) : std::max(0.06, lch.L - 0.025);
        QColor cand = oklchToColor(lch.L, lch.C, lch.h);
        if (contrastRatioWcag(cand, bg) >= minRatio) return cand;
        c = cand;
    }
    return c;
}

struct WorldTriplet {
    const char* id;
    const char* bg;
    const char* surf;
    const char* elev;
    const char* borderSub;
    const char* borderStr;
};

constexpr WorldTriplet kSurfaceWorlds[] = {
    {"obsidian",    "#0d0e11", "#14161b", "#1c1f26", "#262a34", "#353b48"},
    {"amoled",      "#000000", "#0b0c0e", "#15161a", "#1f2128", "#353b48"},
    {"graphite",    "#121214", "#1a1b1f", "#23252a", "#262a34", "#353b48"},
    {"midnight",    "#0b0f19", "#121826", "#1a2236", "#263147", "#3a4a68"},
    {"frosted",     "#101015", "#1b1c24", "#252732", "#2a2d3a", "#3c4154"},
    {"mica",        "#14171e", "#1d212b", "#262c3a", "#263147", "#3a4a68"},
    {"slate",       "#181a1f", "#20232a", "#2a2e38", "#2d323e", "#3e4554"},
    {"espresso",    "#141210", "#1e1b18", "#282420", "#332d27", "#483f37"},
    {"plum",        "#130d14", "#1e1520", "#291d2c", "#34243a", "#4a3352"},
    {"cyber",       "#070b12", "#0e1624", "#152236", "#1a2e47", "#2b4d75"},
    {"forest",      "#0d1410", "#16221b", "#1e2f25", "#24382b", "#375542"},
    {"indigo",      "#0d0a1a", "#17122b", "#221b3d", "#2f2552", "#453778"},
    {"neon_void",   "#080510", "#120b24", "#1c1238", "#352063", "#4d2e91"},
    {"arcade_navy", "#070b1e", "#10183b", "#182457", "#293d8a", "#3b56ba"},
    {"crt_green",   "#030a05", "#08160c", "#0e2414", "#184523", "#216332"}
};

const WorldTriplet& findWorld(const QString& id) {
    for (const auto& w : kSurfaceWorlds) {
        if (id == QLatin1String(w.id)) return w;
    }
    return kSurfaceWorlds[0];
}

inline QColor mixColors(const QColor& a, const QColor& b, double t) {
    const double u = std::clamp(t, 0.0, 1.0);
    return QColor(
        std::clamp(static_cast<int>(std::round(a.red()   * (1.0 - u) + b.red()   * u)), 0, 255),
        std::clamp(static_cast<int>(std::round(a.green() * (1.0 - u) + b.green() * u)), 0, 255),
        std::clamp(static_cast<int>(std::round(a.blue()  * (1.0 - u) + b.blue()  * u)), 0, 255)
    );
}

} // namespace

double relativeLuminance(const QColor& c) {
    return 0.2126 * srgbToLin(c.redF()) + 0.7152 * srgbToLin(c.greenF()) + 0.0722 * srgbToLin(c.blueF());
}

double contrastRatioWcag(const QColor& a, const QColor& b) {
    const double l1 = std::max(relativeLuminance(a), relativeLuminance(b));
    const double l2 = std::min(relativeLuminance(a), relativeLuminance(b));
    return (l1 + 0.05) / (l2 + 0.05);
}

QVariantMap TonalPaletteResult::toVariantMap() const {
    return {
        {"bg", bg},
        {"surface_container_low", surfaceContainerLow},
        {"surface_container", surfaceContainer},
        {"surface_container_high", surfaceContainerHigh},
        {"secondary_container", secondaryContainer},
        {"text_on_secondary_container", textOnSecondaryContainer},
        {"primary", primary},
        {"text_on_primary", textOnPrimary},
        {"text_primary", textPrimary},
        {"text_secondary", textSecondary},
        {"text_muted", textMuted},
        {"outline_subtle", outlineSubtle},
        {"outline_strong", outlineStrong}
    };
}

QString migrateStyleArchitecture(const QVariantMap& cfg) {
    const QString existing = cfg.value(QStringLiteral("styleArchitecture")).toString();
    if (existing == QLatin1String("kairo_expressive") ||
        existing == QLatin1String("kairo_glass") ||
        existing == QLatin1String("kairo_studio") ||
        existing == QLatin1String("kairo_amoled")) {
        return existing;
    }
    const QString theme = cfg.value(QStringLiteral("surfaceTheme")).toString();
    const QString mat = cfg.value(QStringLiteral("surfaceMaterial")).toString();
    const QString preset = cfg.value(QStringLiteral("presetId")).toString();
    if (theme == QLatin1String("amoled")) return QStringLiteral("kairo_amoled");
    if (!mat.isEmpty() && mat != QLatin1String("normal")) return QStringLiteral("kairo_glass");
    if (preset == QLatin1String("expressive") || preset == QLatin1String("kairo_expressive")) {
        return QStringLiteral("kairo_expressive");
    }
    return QStringLiteral("kairo_studio");
}

TonalPaletteResult buildTonalPalette(const QColor& seedAccent,
                                     const QString& styleArchitecture,
                                     const QString& surfaceTheme,
                                     const QString& borderStrength,
                                     const QString& glassLevel,
                                     bool dynamicSeed) {
    (void)glassLevel;
    const QColor safeSeed = seedAccent.isValid() ? seedAccent : QColor(242, 107, 58);
    const Oklch seedLch = colorToOklch(safeSeed);
    const bool neutralSeed = seedLch.C < 0.03;
    const double tintHue = neutralSeed ? 4.4 : seedLch.h; // subtle cool indigo-slate tint if seed is white/gray

    TonalPaletteResult r;

    if (styleArchitecture == QLatin1String("kairo_expressive")) {
        // Softly tinted 5-step dark tonal ladder (zero harsh 1px box dependency)
        const double cBase = neutralSeed ? 0.008 : 0.011;
        const double cMid  = neutralSeed ? 0.011 : 0.015;
        const double cHigh = neutralSeed ? 0.014 : 0.019;
        r.bg                   = oklchToColor(0.180, cBase, tintHue);
        r.surfaceContainerLow  = oklchToColor(0.218, cMid,  tintHue);
        r.surfaceContainer     = oklchToColor(0.246, cMid,  tintHue);
        r.surfaceContainerHigh = oklchToColor(0.285, cHigh, tintHue);
        r.secondaryContainer   = oklchToColor(0.352, neutralSeed ? 0.025 : std::clamp(seedLch.C * 0.42, 0.042, 0.072), tintHue);
        r.primary              = dynamicSeed
            ? oklchToColor(std::clamp(seedLch.L, 0.74, 0.83), std::clamp(seedLch.C, 0.09, 0.16), seedLch.h)
            : safeSeed;
        r.primary = ensureContrastAgainst(r.primary, r.surfaceContainer, 4.6, true);
        r.textPrimary   = oklchToColor(0.955, 0.008, tintHue);
        r.textSecondary = oklchToColor(0.835, 0.012, tintHue);
        r.textMuted     = oklchToColor(0.715, 0.012, tintHue);
        r.outlineSubtle = oklchToColor(0.335, cMid, tintHue);
        r.outlineStrong = oklchToColor(0.420, cHigh, tintHue);
    } else if (styleArchitecture == QLatin1String("kairo_amoled")) {
        // True #000000 OLED canvas with tight neutral-tinted dark containers
        const double cLow = neutralSeed ? 0.0 : 0.009;
        r.bg                   = QColor(0, 0, 0);
        r.surfaceContainerLow  = oklchToColor(0.135, cLow, tintHue);
        r.surfaceContainer     = oklchToColor(0.175, cLow, tintHue);
        r.surfaceContainerHigh = oklchToColor(0.220, cLow * 1.3, tintHue);
        r.secondaryContainer   = oklchToColor(0.305, neutralSeed ? 0.015 : std::clamp(seedLch.C * 0.45, 0.038, 0.068), tintHue);
        r.primary              = ensureContrastAgainst(safeSeed, r.surfaceContainer, 4.8, true);
        r.textPrimary          = QColor(244, 243, 240);
        r.textSecondary        = QColor(198, 202, 212);
        r.textMuted            = QColor(160, 166, 180);
        r.outlineSubtle        = QColor(34, 37, 45);
        r.outlineStrong        = QColor(58, 63, 76);
    } else if (styleArchitecture == QLatin1String("kairo_glass")) {
        // Cool frosted slate/world base built for layered translucency
        const WorldTriplet& w = findWorld(surfaceTheme == QLatin1String("obsidian") ? QStringLiteral("midnight") : surfaceTheme);
        r.bg                   = QColor(w.bg);
        r.surfaceContainerLow  = mixColors(QColor(w.bg), QColor(w.surf), 0.72);
        r.surfaceContainer     = QColor(w.surf);
        r.surfaceContainerHigh = QColor(w.elev);
        r.secondaryContainer   = mixColors(r.surfaceContainerHigh, safeSeed, 0.24);
        r.primary              = ensureContrastAgainst(safeSeed, r.surfaceContainer, 4.6, true);
        r.textPrimary          = QColor(244, 245, 248);
        r.textSecondary        = QColor(200, 206, 218);
        r.textMuted            = QColor(160, 168, 184);
        r.outlineSubtle        = QColor(w.borderSub);
        r.outlineStrong        = QColor(w.borderStr);
    } else {
        // kairo_studio: Neo-Hardware Editorial precision surfaces across all 15 worlds
        const WorldTriplet& w = findWorld(surfaceTheme);
        r.bg                   = QColor(w.bg);
        r.surfaceContainerLow  = mixColors(QColor(w.bg), QColor(w.surf), 0.65);
        r.surfaceContainer     = QColor(w.surf);
        r.surfaceContainerHigh = QColor(w.elev);
        r.secondaryContainer   = mixColors(r.surfaceContainer, safeSeed, 0.18);
        r.primary              = ensureContrastAgainst(safeSeed, r.surfaceContainer, 4.5, true);
        r.textPrimary          = QColor(241, 239, 234);
        r.textSecondary        = QColor(194, 198, 209);
        r.textMuted            = QColor(156, 162, 176);
        r.outlineSubtle        = QColor(w.borderSub);
        r.outlineStrong        = QColor(w.borderStr);
    }

    if (borderStrength == QLatin1String("none") && styleArchitecture == QLatin1String("kairo_studio")) {
        r.outlineSubtle = Qt::transparent;
    } else if (borderStrength == QLatin1String("strong")) {
        r.outlineSubtle = r.outlineStrong;
        r.outlineStrong = mixColors(r.outlineStrong, QColor(255, 255, 255), 0.16);
    }

    r.textMuted = ensureContrastAgainst(r.textMuted, r.surfaceContainer, 4.5, true);
    r.textSecondary = ensureContrastAgainst(r.textSecondary, r.surfaceContainerHigh, 6.2, true);
    r.textOnPrimary = pickBestInk(r.primary);
    r.textOnSecondaryContainer = ensureContrastAgainst(
        neutralSeed ? r.textPrimary : oklchToColor(0.935, std::clamp(seedLch.C * 0.25, 0.015, 0.045), tintHue),
        r.secondaryContainer,
        7.0,
        true
    );

    return r;
}

} // namespace kairo::qt
