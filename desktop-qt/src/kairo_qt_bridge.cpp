#include "kairo_qt_bridge.h"
#include "kairo_tonal_palette.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <shobjidl.h>
#include <shellapi.h>
#include <objbase.h>
#endif

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMetaObject>
#include <QPixmapCache>
#include <QRegularExpression>
#include <QSet>
#include <QSettings>
#include <QStandardPaths>
#include <QUrl>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <fstream>
#include <map>
#include <random>
#include <sstream>
#include <thread>
#include <unordered_map>

namespace kairo::qt {

namespace {

#ifdef _WIN32
std::string wideToUtf8(const std::wstring& w);

std::string openNativeSaveEqDialog() {
#ifdef _WIN32
    std::string result;
    IFileSaveDialog* dlg = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_FileSaveDialog, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dlg));
    if (FAILED(hr) || !dlg) return result;
    dlg->SetTitle(L"Exportar perfil Equalizer APO (.txt)");
    dlg->SetFileName(L"KAIRO_ParametricEQ.txt");
    dlg->SetDefaultExtension(L"txt");
    COMDLG_FILTERSPEC filters[] = {{L"Equalizer APO (*.txt)", L"*.txt"}, {L"Todos (*.*)", L"*.*"}};
    dlg->SetFileTypes(2, filters);
    if (SUCCEEDED(dlg->Show(nullptr))) {
        IShellItem* item = nullptr;
        if (SUCCEEDED(dlg->GetResult(&item)) && item) {
            PWSTR path = nullptr;
            if (SUCCEEDED(item->GetDisplayName(SIGDN_FILESYSPATH, &path)) && path) {
                result = wideToUtf8(path);
                CoTaskMemFree(path);
            }
            item->Release();
        }
    }
    dlg->Release();
    return result;
#else
    return {};
#endif
}

std::string openNativeEqFileDialog() {
#ifdef _WIN32
    std::string result;
    IFileOpenDialog* dlg = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dlg));
    if (FAILED(hr) || !dlg) return result;
    DWORD opts = 0;
    dlg->GetOptions(&opts);
    dlg->SetOptions(opts | FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST);
    dlg->SetTitle(L"Importar perfil ParametricEQ (.txt / .eq)");
    COMDLG_FILTERSPEC filters[] = {{L"EQ Profiles (*.txt;*.eq)", L"*.txt;*.eq"}, {L"Todos (*.*)", L"*.*"}};
    dlg->SetFileTypes(2, filters);
    if (SUCCEEDED(dlg->Show(nullptr))) {
        IShellItem* item = nullptr;
        if (SUCCEEDED(dlg->GetResult(&item)) && item) {
            PWSTR path = nullptr;
            if (SUCCEEDED(item->GetDisplayName(SIGDN_FILESYSPATH, &path)) && path) {
                result = wideToUtf8(path);
                CoTaskMemFree(path);
            }
            item->Release();
        }
    }
    dlg->Release();
    return result;
#else
    return {};
#endif
}

std::string wideToUtf8(const std::wstring& w) {
    if (w.empty()) return {};
    int len = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, nullptr, 0, nullptr, nullptr);
    if (len <= 1) return {};
    std::string out(static_cast<size_t>(len - 1), '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, out.data(), len, nullptr, nullptr);
    return out;
}

std::string openNativeDialog(bool pickFolder) {
    std::string result;
    IFileOpenDialog* dlg = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dlg));
    if (FAILED(hr) || !dlg) return result;

    DWORD opts = 0;
    dlg->GetOptions(&opts);
    if (pickFolder) {
        dlg->SetOptions(opts | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST);
        dlg->SetTitle(L"Seleccionar carpeta de música Hi-Fi");
    } else {
        dlg->SetOptions(opts | FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST);
        dlg->SetTitle(L"Abrir archivo de audio Hi-Fi");
        COMDLG_FILTERSPEC filters[] = {
            {L"Hi-Fi Audio (*.dsf, *.dff, *.iso, *.cue, *.flac, *.wav, *.mp3, *.m4a)",
             L"*.dsf;*.dff;*.iso;*.cue;*.flac;*.wav;*.mp3;*.m4a;*.aac;*.alac;*.ogg;*.wma"},
            {L"Todos los archivos", L"*.*"}
        };
        dlg->SetFileTypes(2, filters);
    }

    if (SUCCEEDED(dlg->Show(nullptr))) {
        IShellItem* item = nullptr;
        if (SUCCEEDED(dlg->GetResult(&item)) && item) {
            PWSTR path = nullptr;
            if (SUCCEEDED(item->GetDisplayName(SIGDN_FILESYSPATH, &path)) && path) {
                result = wideToUtf8(path);
                CoTaskMemFree(path);
            }
            item->Release();
        }
    }
    dlg->Release();
    return result;
}
#else
std::string openNativeDialog(bool) { return {}; }
#endif

int64_t nowEpochMs() {
    using namespace std::chrono;
    return duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count();
}

QString formatDurationMs(int64_t ms) {
    int totalSec = static_cast<int>(std::max<int64_t>(0, ms / 1000));
    return QStringLiteral("%1:%2").arg(totalSec / 60).arg(totalSec % 60, 2, 10, QLatin1Char('0'));
}

QString qstr(const std::string& s) {
    return QString::fromUtf8(s.data(), static_cast<qsizetype>(s.size()));
}

QString badgeTextFor(const hifi::native::TrackRecord& t) {
    if (t.isDsd || t.isSacdIso) {
        const std::string b = t.qualityBadge();
        return b.empty() ? QStringLiteral("DSD") : qstr(b);
    }
    const std::string tier = t.qualityTier();
    if (tier == "HIRES" || tier == "HR") return QStringLiteral("HR");
    if (tier == "LOSSLESS" || tier == "SQ") return QStringLiteral("SQ");
    return qstr(t.extension).toUpper();
}

QString tierShortFor(const hifi::native::TrackRecord& t) {
    if (t.isDsd || t.isSacdIso) return QStringLiteral("DSD");
    const std::string tier = t.qualityTier();
    if (tier == "HIRES" || tier == "HR" || t.bitDepth >= 24 || t.sampleRateHz >= 88200) return QStringLiteral("HR");
    if (tier == "LOSSLESS" || tier == "SQ") return QStringLiteral("SQ");
    return QStringLiteral("STD");
}

QVariantMap albumCardMap(const hifi::native::TrackRecord& t) {
    return {
        {"trackId", qstr(t.id)},
        {"album", qstr(t.album.empty() ? t.title : t.album)},
        {"artist", qstr(t.artist)},
        {"badge", badgeTextFor(t)},
        {"tier", tierShortFor(t)},
        {"isDsd", t.isDsd || t.isSacdIso}
    };
}

QVariantList jsonArrayToVariantList(const nlohmann::json& j) {
    QVariantList out;
    if (!j.is_array()) return out;
    for (const auto& el : j) {
        if (el.is_object()) {
            QVariantMap m;
            for (auto it = el.begin(); it != el.end(); ++it) {
                if (it.value().is_string()) m[qstr(it.key())] = qstr(it.value().get<std::string>());
                else if (it.value().is_boolean()) m[qstr(it.key())] = it.value().get<bool>();
                else if (it.value().is_number_integer()) m[qstr(it.key())] = QVariant::fromValue(it.value().get<long long>());
                else if (it.value().is_number_float()) m[qstr(it.key())] = it.value().get<double>();
            }
            out.append(m);
        }
    }
    return out;
}

std::string toLowerUtf8(const std::string& s) {
    std::string out = s;
    std::transform(out.begin(), out.end(), out.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return out;
}

std::string canonicalGenreName(const std::string& raw) {
    if (raw.empty()) return "Sin género";
    std::string low = toLowerUtf8(raw);
    while (!low.empty() && (low.front() == ' ' || low.front() == '\t')) low.erase(low.begin());
    while (!low.empty() && (low.back() == ' ' || low.back() == '\t')) low.pop_back();
    if (low.empty() || low == "unknown" || low == "none" || low == "sin género" || low == "sin genero") return "Sin género";
    if (low.find("hip-hop") != std::string::npos || low.find("hip hop") != std::string::npos || low == "rap" || low.find("rap/") != std::string::npos) return "Hip-Hop / Rap";
    if (low.find("latin") != std::string::npos || low.find("латино") != std::string::npos || low.find("reggaeton") != std::string::npos) return "Latin";
    if (low == "pop" || low.find("поп") != std::string::npos) return "Pop";
    if (low == "rock" || low.find("рок") != std::string::npos || low.find("alt rock") != std::string::npos) return "Rock";
    if (low.find("electronic") != std::string::npos || low.find("electro") != std::string::npos || low == "edm" || low == "techno" || low == "house" || low == "synthwave") return "Electrónica";
    if (low.find("jazz") != std::string::npos) return "Jazz";
    if (low.find("classical") != std::string::npos || low.find("clásica") != std::string::npos || low.find("clasica") != std::string::npos) return "Clásica";
    if (low.find("r&b") != std::string::npos || low.find("soul") != std::string::npos) return "R&B / Soul";
    if (low.find("indie") != std::string::npos || low.find("alternative") != std::string::npos) return "Indie / Alt";
    if (low.find("metal") != std::string::npos) return "Metal";
    if (low.find("soundtrack") != std::string::npos || low == "ost" || low.find("score") != std::string::npos) return "Soundtrack";
    return raw;
}

QVariantMap defaultDesignConfigMap() {
    return {
        {"presetId", "kairo_expressive"},
        {"styleArchitecture", "kairo_expressive"},
        {"glassLevel", "frosted"},
        {"surfaceTheme", "obsidian"},
        {"surfaceMaterial", "normal"},
        {"accentHex", "#F26B3A"},
        {"cornerRadiusDp", 18.0},
        {"borderStrength", "none"},
        {"fontFamilyId", "geometric"},
        {"navBarStyle", "capsule"},
        {"navLabelMode", "active_only"},
        {"npLayoutStyle", "immersive_bleed"},
        {"npSeekbarStyle", "smooth_pill"},
        {"npSeekbarThicknessDp", 4.0},
        {"npArtworkScale", 1.0},
        {"npControlsScale", 1.0},
        {"npTextScale", 1.0},
        {"npIconPack", "rounded"},
        {"npBackgroundStyle", "blur_vivid"},
        {"npBlurReactive", true},
        {"npParallaxEnabled", true},
        {"npParallaxStrength", 0.65},
        {"npWaveformEnabled", true},
        {"npShowQualityBadge", true},
        {"npShowShuffleRepeat", true},
        {"npArtworkStyle", "rounded"},
        {"npPlayStyle", "morphing_pill"},
        {"npBlurIntensity", 0.85},
        {"glassTintLevel", 0.50},
        {"listDensity", "comfortable"},
        {"showQualityBadges", true},
        {"showPlayingEqBars", true},
        {"animationsMode", "expressive"}
    };
}

double qColorRelLuminance(const QColor& c) {
    auto lin = [](double v) { return (v <= 0.04045) ? (v / 12.92) : std::pow((v + 0.055) / 1.055, 2.4); };
    return 0.2126 * lin(c.redF()) + 0.7152 * lin(c.greenF()) + 0.0722 * lin(c.blueF());
}

const std::vector<std::pair<std::string, std::pair<double, std::array<double, 10>>>>& eqPresetsTable() {
    static const std::vector<std::pair<std::string, std::pair<double, std::array<double, 10>>>> kPresets = {
        {"Flat (Bit-Perfect)", {0.0,  {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}}},
        {"Harman IEM Target",  {-3.0, {3, 2.5, 1, -0.5, 0, 0.5, 1.5, 2.5, 1.5, 0.5}}},
        {"Audiophile Warm",    {-2.5, {2.5, 2, 1.5, 0.5, 0, -0.5, -0.5, 0, 0.5, 1}}},
        {"Vocal Clarity",      {-2.0, {-1, -0.5, 0, 0.5, 1.5, 2, 2, 1, 0.5, 0}}},
        {"Sub-Bass Boost",     {-4.5, {4.5, 3.5, 1.5, 0, 0, 0, 0, 0.5, 1, 1}}},
        {"Studio Reference",   {-1.0, {0.5, 0.5, 0, 0, 0, 0, 0.5, 1, 1, 0.5}}}
    };
    return kPresets;
}

} // namespace

// ── TrackListModel ────────────────────────────────────────────────────

TrackListModel::TrackListModel(QObject* parent) : QAbstractListModel(parent) {}

int TrackListModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : static_cast<int>(items_.size());
}

QVariant TrackListModel::data(const QModelIndex& index, int role) const {
    if (!index.isValid() || index.row() < 0 || index.row() >= static_cast<int>(items_.size()))
        return {};
    const auto& t = items_[static_cast<size_t>(index.row())];
    switch (role) {
    case IdRole:           return qstr(t.id);
    case TitleRole:        return qstr(t.title);
    case ArtistRole:       return qstr(t.artist);
    case AlbumRole:        return qstr(t.album);
    case BadgeRole:        return badgeTextFor(t);
    case TierRole:         return tierShortFor(t);
    case ExtensionRole:    return qstr(t.extension).toUpper();
    case DurationTextRole: return formatDurationMs(t.durationMs);
    case IsFavoriteRole:   return favs_.count(t.id) > 0;
    case IsDsdRole:        return t.isDsd || t.isSacdIso;
    case IsCurrentRole:    return qstr(t.id) == currentId_;
    case SampleRateHzRole: return t.sampleRateHz;
    case BitDepthRole:     return t.bitDepth;
    case SpecTextRole: {
        QString ext = qstr(t.extension).toUpper();
        if (t.isDsd || t.isSacdIso) return badgeTextFor(t);
        if (t.sampleRateHz > 0 && t.bitDepth > 0) {
            return QStringLiteral("%1 · %2 kHz / %3-bit")
                .arg(ext)
                .arg(t.sampleRateHz / 1000.0, 0, 'f', (t.sampleRateHz % 1000 == 0) ? 0 : 1)
                .arg(t.bitDepth);
        }
        return ext;
    }
    default:               return {};
    }
}

QHash<int, QByteArray> TrackListModel::roleNames() const {
    return {
        {IdRole,           "trackId"},
        {TitleRole,        "title"},
        {ArtistRole,       "artist"},
        {AlbumRole,        "album"},
        {BadgeRole,        "badge"},
        {TierRole,         "tier"},
        {ExtensionRole,    "extension"},
        {DurationTextRole, "durationText"},
        {IsFavoriteRole,   "isFavorite"},
        {IsDsdRole,        "isDsd"},
        {IsCurrentRole,    "isCurrent"},
        {SampleRateHzRole, "sampleRateHz"},
        {BitDepthRole,     "bitDepth"},
        {SpecTextRole,     "specText"}
    };
}

void TrackListModel::setItems(std::vector<hifi::native::TrackRecord> items,
                              const std::unordered_set<std::string>& favs,
                              const QString& currentId) {
    beginResetModel();
    items_ = std::move(items);
    favs_ = favs;
    currentId_ = currentId;
    endResetModel();
    emit countChanged();
}

void TrackListModel::setCurrentId(const QString& currentId) {
    if (currentId_ == currentId) return;
    currentId_ = currentId;
    if (!items_.empty()) emit dataChanged(index(0), index(static_cast<int>(items_.size()) - 1), {IsCurrentRole});
}

void TrackListModel::setFavorites(const std::unordered_set<std::string>& favs) {
    favs_ = favs;
    if (!items_.empty()) emit dataChanged(index(0), index(static_cast<int>(items_.size()) - 1), {IsFavoriteRole});
}

// ── Lyrics Timeline Helpers (1:1 port from windows/ui/app.js) ────────

int countSyllables(const QString& word) {
    static const QRegularExpression nonAlpha(QStringLiteral("[^a-zàáâäãåèéêëìíîïòóôöõøùúûüñç]"));
    static const QRegularExpression vowelGroups(QStringLiteral("[aeiouyàáâäãåèéêëìíîïòóôöõøùúûü]+"));
    static const QRegularExpression endsSilentE(QStringLiteral("[aeiou]e$"));
    static const QRegularExpression tripleChar(QStringLiteral("(.)\\1{2,}"));

    const QString clean = word.toLower().remove(nonAlpha);
    if (clean.isEmpty()) return 1;
    if (clean.size() <= 3) return 1;

    int syl = 0;
    auto it = vowelGroups.globalMatch(clean);
    while (it.hasNext()) { it.next(); ++syl; }
    if (clean.size() > 3 && clean.endsWith(QLatin1Char('e')) && !endsSilentE.match(clean).hasMatch() && syl > 1) {
        --syl;
    }
    if (tripleChar.match(clean).hasMatch()) ++syl;
    return std::max(1, syl);
}

QVariantList parseWordTimings(const QString& rawText, int64_t lineStart, int64_t lineEnd) {
    static const QRegularExpression tagRx(QStringLiteral("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>"));
    static const QRegularExpression wsRx(QStringLiteral("\\s+"));
    static const QRegularExpression punctClean(QStringLiteral("[^a-záéíóúüñ0-9]"));
    static const QSet<QString> kFastLinks = {
        "a","al","de","del","el","en","la","las","lo","los","me","mi","no","o","se","si","su","te","tu","un","una","y",
        "an","and","at","by","for","in","is","it","of","on","or","the","to","my","me","be","we","so","up"
    };

    auto it = tagRx.globalMatch(rawText);
    struct Mark { qsizetype start; qsizetype end; int64_t t; };
    QVector<Mark> marks;
    while (it.hasNext()) {
        auto m = it.next();
        const int64_t min = m.captured(1).toLongLong();
        const int64_t sec = m.captured(2).toLongLong();
        int64_t ms = 0;
        const QString frac = m.captured(3);
        if (!frac.isEmpty()) {
            if (frac.size() == 1) ms = frac.toLongLong() * 100;
            else if (frac.size() == 2) ms = frac.toLongLong() * 10;
            else ms = frac.left(3).toLongLong();
        }
        marks.push_back({m.capturedStart(), m.capturedEnd(), min * 60000 + sec * 1000 + ms});
    }

    QVariantList segments;
    if (!marks.isEmpty()) {
        for (int i = 0; i < marks.size(); ++i) {
            const qsizetype s = marks[i].end;
            const qsizetype e = (i + 1 < marks.size()) ? marks[i + 1].start : rawText.size();
            const QString chunk = rawText.mid(s, e - s).trimmed();
            if (chunk.isEmpty()) continue;
            const int64_t t0 = marks[i].t;
            const int64_t t1 = (i + 1 < marks.size()) ? marks[i + 1].t : std::max<int64_t>(t0 + 350, lineEnd);
            const QStringList subWords = chunk.split(wsRx, Qt::SkipEmptyParts);
            double totalW = 0.0;
            QVector<double> wts;
            wts.reserve(subWords.size());
            for (const auto& w : subWords) {
                const double wt = countSyllables(w);
                wts.push_back(wt);
                totalW += wt;
            }
            if (totalW <= 0.0) totalW = 1.0;
            double acc = static_cast<double>(t0);
            for (int si = 0; si < subWords.size(); ++si) {
                const double dur = std::max(60.0, (static_cast<double>(t1 - t0) * wts[si]) / totalW);
                segments.append(QVariantMap{{"text", subWords[si]}, {"t0", acc}, {"t1", acc + dur}});
                acc += dur;
            }
        }
        if (!segments.isEmpty()) return segments;
    }

    // Phonetic adaptive distribution matching app.js
    const QStringList words = rawText.trimmed().split(wsRx, Qt::SkipEmptyParts);
    if (words.isEmpty()) return segments;
    const double speechSpan = static_cast<double>(std::max<int64_t>(320, (lineEnd > lineStart ? lineEnd : lineStart + 2600) - lineStart));
    const int lastIdx = static_cast<int>(words.size()) - 1;
    double totalW = 0.0;
    QVector<double> wts;
    wts.reserve(words.size());
    for (int i = 0; i < words.size(); ++i) {
        const QString& w = words[i];
        const QString clean = w.toLower().remove(punctClean);
        double wt = countSyllables(w) + std::min<qsizetype>(4, clean.size()) * 0.18;
        if (kFastLinks.contains(clean) && i < lastIdx) wt *= 0.72;
        if (w.endsWith(',') || w.endsWith(';') || w.endsWith(':')) wt += 0.9;
        else if (w.endsWith('.') || w.endsWith('!') || w.endsWith('?') || w.endsWith(QChar(0x2026))) wt += 1.3;
        if (i == lastIdx) wt *= (words.size() <= 3 ? 1.55 : 1.36);
        wt = std::max(0.55, wt);
        wts.push_back(wt);
        totalW += wt;
    }
    if (totalW <= 0.0) totalW = 1.0;
    double curT = static_cast<double>(lineStart);
    for (int i = 0; i < words.size(); ++i) {
        const double dur = (speechSpan * wts[i]) / totalW;
        segments.append(QVariantMap{{"text", words[i]}, {"t0", curT}, {"t1", curT + dur}});
        curT += dur;
    }
    return segments;
}

std::vector<LyricTimelineItem> buildLyricsTimeline(const std::vector<hifi::native::LyricLineItem>& lines,
                                                   bool synced,
                                                   int64_t durationMs) {
    static const QRegularExpression emptyRx(QStringLiteral("^[•.\\s♪♫\\-~]+$"));
    static const QRegularExpression instRx(QStringLiteral("^\\[?instrumental\\]?$"), QRegularExpression::CaseInsensitiveOption);
    static const QRegularExpression wsRx(QStringLiteral("\\s+"));

    std::vector<LyricTimelineItem> out;
    if (lines.empty()) return out;

    if (!synced) {
        out.reserve(lines.size());
        for (const auto& l : lines) {
            out.push_back({l.t, l.t + 4000, false, qstr(l.text), {}});
        }
        return out;
    }

    // Median vocal tempo (ms per syllable)
    std::vector<double> rates;
    for (size_t i = 0; i + 1 < lines.size(); ++i) {
        const QString txt = qstr(lines[i].text).trimmed();
        if (txt.isEmpty() || emptyRx.match(txt).hasMatch()) continue;
        const int64_t gap = lines[i + 1].t - lines[i].t;
        if (gap < 500 || gap > 8500) continue;
        double syls = 0.0;
        for (const auto& w : txt.split(wsRx, Qt::SkipEmptyParts)) syls += countSyllables(w);
        if (syls < 1.0) syls = 1.0;
        rates.push_back(gap / syls);
    }
    double songMsPerSyl = 220.0;
    if (!rates.empty()) {
        std::sort(rates.begin(), rates.end());
        songMsPerSyl = std::clamp(rates[rates.size() / 2], 115.0, 440.0);
    }

    // Intro instrumental break
    for (const auto& l : lines) {
        const QString txt = qstr(l.text).trimmed();
        if (!txt.isEmpty()) {
            if (l.t > 3200) {
                out.push_back({0, l.t, true, QStringLiteral("•••"), {}});
            }
            break;
        }
    }

    for (size_t i = 0; i < lines.size(); ++i) {
        const auto& cur = lines[i];
        const int64_t nextT = (i + 1 < lines.size()) ? lines[i + 1].t : std::max<int64_t>(cur.t + 4500, durationMs > 0 ? durationMs : cur.t + 4500);
        const QString cleanTxt = qstr(cur.text).trimmed();
        const bool isEmptyMarker = cleanTxt.isEmpty() || emptyRx.match(cleanTxt).hasMatch() || instRx.match(cleanTxt).hasMatch();
        if (isEmptyMarker) {
            if (nextT - cur.t >= 2000 && (out.empty() || !out.back().isBreak)) {
                out.push_back({cur.t, nextT, true, QStringLiteral("•••"), {}});
            }
            continue;
        }
        const int64_t gap = std::max<int64_t>(350, nextT - cur.t);
        double lineSyls = 0.0;
        for (const auto& w : cleanTxt.split(wsRx, Qt::SkipEmptyParts)) lineSyls += countSyllables(w);
        if (lineSyls < 1.0) lineSyls = 1.0;
        const int64_t expectedSingMs = static_cast<int64_t>(std::clamp(lineSyls * songMsPerSyl * 1.18 + 260.0, 700.0, 7200.0));
        const bool hasBreakAfter = (i + 1 < lines.size()) && (gap >= expectedSingMs + 3100);
        const int64_t lineEnd = hasBreakAfter ? (cur.t + expectedSingMs) : (cur.t + static_cast<int64_t>(gap * 0.94));
        const QString qtxt = qstr(cur.text);
        out.push_back({cur.t, lineEnd, false, qtxt, parseWordTimings(qtxt, cur.t, lineEnd)});
        if (hasBreakAfter) {
            out.push_back({cur.t + expectedSingMs, nextT, true, QStringLiteral("•••"), {}});
        }
    }
    return out;
}

// ── LyricsListModel ───────────────────────────────────────────────────

LyricsListModel::LyricsListModel(QObject* parent) : QAbstractListModel(parent) {}

int LyricsListModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : static_cast<int>(items_.size());
}

QVariant LyricsListModel::data(const QModelIndex& index, int role) const {
    if (!index.isValid() || index.row() < 0 || index.row() >= static_cast<int>(items_.size()))
        return {};
    const auto& ln = items_[static_cast<size_t>(index.row())];
    switch (role) {
    case TimestampMsRole: return QVariant::fromValue(static_cast<qlonglong>(ln.t));
    case EndMsRole:       return QVariant::fromValue(static_cast<qlonglong>(ln.endT));
    case IsBreakRole:     return ln.isBreak;
    case TextRole:        return ln.text;
    case WordsRole:       return ln.words;
    default:              return {};
    }
}

QHash<int, QByteArray> LyricsListModel::roleNames() const {
    return {
        {TimestampMsRole, "timestampMs"},
        {EndMsRole,       "endMs"},
        {IsBreakRole,     "isBreak"},
        {TextRole,        "text"},
        {WordsRole,       "words"}
    };
}

void LyricsListModel::setTimeline(std::vector<LyricTimelineItem> items) {
    beginResetModel();
    items_ = std::move(items);
    endResetModel();
    emit countChanged();
}

// ── DeviceListModel ───────────────────────────────────────────────────

DeviceListModel::DeviceListModel(QObject* parent) : QAbstractListModel(parent) {}

int DeviceListModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : static_cast<int>(devs_.size());
}

QVariant DeviceListModel::data(const QModelIndex& index, int role) const {
    if (!index.isValid() || index.row() < 0 || index.row() >= static_cast<int>(devs_.size()))
        return {};
    const auto& d = devs_[static_cast<size_t>(index.row())];
    switch (role) {
    case IdRole:           return qstr(d.id);
    case NameRole:         return qstr(d.name);
    case BackendRole:      return qstr(d.backend);
    case MaxRateKhzRole:   return static_cast<int>(std::round(d.max_rate_hz / 1000.0));
    case IsDefaultRole:    return d.is_default;
    case SupportsAsioRole: return d.supports_asio;
    case SupportsDsdRole:  return d.supports_dsd;
    case HasProfileRole:   return profileIds_.count(d.id) > 0;
    case IsSelectedRole:   return qstr(d.id) == selectedId_;
    default:               return {};
    }
}

QHash<int, QByteArray> DeviceListModel::roleNames() const {
    return {
        {IdRole,           "deviceId"},
        {NameRole,         "name"},
        {BackendRole,      "backend"},
        {MaxRateKhzRole,   "maxRateKhz"},
        {IsDefaultRole,    "isDefault"},
        {SupportsAsioRole, "supportsAsio"},
        {SupportsDsdRole,  "supportsDsd"},
        {HasProfileRole,   "hasProfile"},
        {IsSelectedRole,   "isSelected"}
    };
}

void DeviceListModel::setDevices(std::vector<hifi::win::AudioDeviceDescriptor> devs,
                                 const QString& selectedId,
                                 const std::unordered_set<std::string>& profileIds) {
    beginResetModel();
    devs_ = std::move(devs);
    selectedId_ = selectedId;
    profileIds_ = profileIds;
    endResetModel();
    emit countChanged();
}

void DeviceListModel::setSelectedId(const QString& selectedId) {
    if (selectedId_ == selectedId) return;
    selectedId_ = selectedId;
    if (!devs_.empty()) emit dataChanged(index(0), index(static_cast<int>(devs_.size()) - 1), {IsSelectedRole});
}

void DeviceListModel::setProfileIds(const std::unordered_set<std::string>& profileIds) {
    profileIds_ = profileIds;
    if (!devs_.empty()) emit dataChanged(index(0), index(static_cast<int>(devs_.size()) - 1), {HasProfileRole});
}

// ── KairoQtBridge ─────────────────────────────────────────────────────

KairoQtBridge::KairoQtBridge(QObject* parent)
    : QObject(parent),
      tracksModel_(new TrackListModel(this)),
      queueModel_(new TrackListModel(this)),
      lyricsModel_(new LyricsListModel(this)),
      devicesModel_(new DeviceListModel(this)) {
    hifi::native::WindowHooks hooks;
    hooks.on_pick_folder = []() { return openNativeDialog(true); };
    hooks.on_pick_file   = []() { return openNativeDialog(false); };
    hooks.on_launch_installer = [](const std::string& path, const std::string& /*args*/) -> bool {
#ifdef _WIN32
        const std::wstring wpath = QString::fromStdString(path).toStdWString();
        HINSTANCE rc = ShellExecuteW(nullptr, L"open", wpath.c_str(), nullptr, nullptr, SW_SHOWNORMAL);
        if (reinterpret_cast<intptr_t>(rc) > 32) {
            QMetaObject::invokeMethod(qApp, &QCoreApplication::quit, Qt::QueuedConnection);
            return true;
        }
#else
        (void)path;
#endif
        return false;
    };

    backend_ = std::make_unique<hifi::native::AppBackend>("", std::move(hooks));
    artCache_ = std::make_unique<KairoArtCache>(
        [this](const std::string& id, std::vector<uint8_t>& bytes, std::string& mime, bool thumbnail) {
            return backend_ && backend_->library_.get_artwork_bytes(id, bytes, mime, thumbnail);
        });
    netArtCache_ = std::make_unique<KairoNetArtCache>(
        [](const std::string& url, std::vector<uint8_t>& outBytes) {
            int sc = 0;
            return hifi::native::AppBackend::winhttp_request("GET", url, "", "", outBytes, sc, 6500, "")
                   && sc >= 200 && sc < 300 && !outBytes.empty();
        });

    {
        QSettings settings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"));
        language_ = settings.value(QStringLiteral("language"), QStringLiteral("es")).toString();
        dynamicAccent_ = settings.value(QStringLiteral("dynamicAccent"), false).toBool();
        lyricsStyle_ = settings.value(QStringLiteral("lyricsStyle"), QStringLiteral("dynamic")).toString();
        showObi_ = settings.value(QStringLiteral("showObi"), true).toBool();
        songsGridMode_ = settings.value(QStringLiteral("songsGridMode"), false).toBool();
    }
    loadDesignConfig();
    loadTelegramConfig();
    tdlibAvailable_ = QFile::exists(QCoreApplication::applicationDirPath() + QStringLiteral("/tdjson.dll"));

    lyricClockTimer_.setInterval(33); // 30 FPS smooth lyrics clock, ONLY active when visible & playing
    lyricClockTimer_.setTimerType(Qt::CoarseTimer);
    connect(&lyricClockTimer_, &QTimer::timeout, this, &KairoQtBridge::onLyricClockTick);
    connect(&pollTimer_, &QTimer::timeout, this, &KairoQtBridge::onTick);
}

KairoQtBridge::~KairoQtBridge() {
    stop();
}

bool KairoQtBridge::start() {
    if (!backend_) return false;
    const bool ok = backend_->start(true);
    backendUsingPort_ = (backend_->listen_sock_ != static_cast<uintptr_t>(~0ULL));
    localIp_ = qstr(backend_->local_ip_);
    localDeviceName_ = qstr(backend_->local_device_name_);
    refreshPrefsAndEq();
    refreshDevices();
    rebuildLibraryGroups();
    rebuildTrackModel();
    refreshConnectState();
    syncUpdateState();
    radioFavorites_ = jsonArrayToVariantList(backend_->build_radio_favorites_json());
    restartTelegramBotThread();
    onTick();
    pollTimer_.start(250);
    return ok;
}

void KairoQtBridge::stop() {
    tgStopFlag_.store(true);
    if (tgBotThread_.joinable()) tgBotThread_.join();
    bulkCancel_.store(true);
    lyricClockTimer_.stop();
    pollTimer_.stop();
    if (backend_) backend_->stop();
}

std::array<float, 64> KairoQtBridge::sampleWaveform() const {
    if (!backend_) return {};
    return backend_->engine_.get_waveform();
}

std::unordered_set<std::string> KairoQtBridge::currentFavoritesSet() const {
    std::unordered_set<std::string> favs;
    if (!backend_) return favs;
    auto col = backend_->library_.get_collections_json();
    if (col.contains("favorites") && col["favorites"].is_array()) {
        for (const auto& v : col["favorites"]) {
            if (v.is_string()) favs.insert(v.get<std::string>());
        }
    }
    return favs;
}

void KairoQtBridge::refreshDevices() {
    if (!backend_) return;
    auto devs = backend_->engine_.list_output_devices();
    std::string selId;
    std::unordered_set<std::string> profIds;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        selId = backend_->selected_device_id_;
        selectedOutputMode_ = backend_->selected_output_mode_;
        for (const auto& kv : backend_->gear_profiles_) profIds.insert(kv.first);
    }
    selectedDeviceId_ = qstr(selId);
    selectedDeviceName_.clear();
    for (const auto& d : devs) {
        if (d.id == selId) {
            selectedDeviceName_ = qstr(d.name);
            break;
        }
    }
    devicesModel_->setDevices(std::move(devs), selectedDeviceId_, profIds);
    emit stateChanged();
}

void KairoQtBridge::refreshPrefsAndEq() {
    if (!backend_) return;
    QVariantList bands;
    QVariantList gprofs;
    QVariantMap hkMap;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        gaplessEnabled_ = backend_->gapless_enabled_;
        dsdPcmForced_ = backend_->dsd_pcm_forced_;
        smartRewindEnabled_ = backend_->smart_rewind_enabled_;
        replayGainMode_ = qstr(backend_->replay_gain_mode_);
        crossfeedMode_ = qstr(backend_->crossfeed_mode_);
        resampleMode_ = qstr(backend_->resample_mode_);
        pcmToDsdMode_ = qstr(backend_->pcm_to_dsd_mode_);

        eqEnabled_ = backend_->eq_enabled_;
        eqPreampDb_ = backend_->eq_preamp_db_;
        eqPresetName_ = qstr(backend_->eq_preset_);
        for (size_t i = 0; i < backend_->eq_bands_.size(); ++i) {
            const auto& b = backend_->eq_bands_[i];
            bands.append(QVariantMap{
                {"enabled", b.enabled},
                {"type", static_cast<int>(b.type)},
                {"freqHz", b.freq_hz},
                {"gainDb", b.gain_db},
                {"q", b.q}
            });
        }

        for (const auto& kv : backend_->gear_profiles_) {
            const auto& gp = kv.second;
            gprofs.append(QVariantMap{
                {"deviceId", qstr(gp.deviceId)},
                {"deviceName", qstr(gp.deviceName)},
                {"outputMode", gp.outputMode},
                {"eqEnabled", gp.eqEnabled},
                {"eqPresetName", qstr(gp.eqPresetName)},
                {"crossfeedMode", qstr(gp.crossfeedMode)},
                {"resampleMode", qstr(gp.resampleMode)},
                {"safeVolume", gp.safeVolume}
            });
        }

        for (const auto& kv : backend_->hotkeys_) {
            hkMap[qstr(kv.first)] = qstr(kv.second);
        }
    }

    eqBands_ = std::move(bands);
    ++eqRevision_;
    gearProfiles_ = std::move(gprofs);
    hotkeys_ = std::move(hkMap);

    discordEnabled_ = backend_->discord_rpc_.is_enabled();
    discordConnected_ = backend_->discord_rpc_.is_connected();
    discordClientId_ = qstr(backend_->discord_rpc_.client_id());

    const auto lfm = backend_->lastfm_.status_json();
    lastfmEnabled_ = lfm.value("enabled", false);
    lastfmAuthenticated_ = lfm.value("authenticated", false);
    lastfmUsername_ = qstr(lfm.value("username", std::string()));
    lastfmApiKey_ = qstr(lfm.value("apiKey", std::string()));
    lastfmScrobbleCount_ = lfm.value("scrobbledCount", 0);

    emit prefsChanged();
    emit eqChanged();
}

void KairoQtBridge::refreshConnectState() {
    if (!backend_) return;
    const int64_t now = nowEpochMs();
    QVariantList peerList, savedList, trustedList;
    {
        std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
        connectPin_ = qstr(backend_->connect_pin_);
        controllingRemote_ = backend_->controlling_remote_;
        activeRemoteName_ = controllingRemote_ ? qstr(backend_->active_remote_.deviceName) : QString();

        for (const auto& kv : backend_->peers_) {
            const auto& p = kv.second;
            if (now - p.lastSeenMs > 25000) continue;
            peerList.append(QVariantMap{
                {"deviceId", qstr(p.deviceId)},
                {"deviceName", qstr(p.deviceName)},
                {"platform", qstr(p.platform)},
                {"ip", qstr(p.ip)},
                {"port", p.port},
                {"dacName", qstr(p.dacName)},
                {"trackTitle", qstr(p.trackTitle)},
                {"isPlaying", p.isPlaying},
                {"saved", backend_->saved_peers_.count(p.deviceId) > 0},
                {"controlling", controllingRemote_ && backend_->active_remote_.deviceId == p.deviceId}
            });
        }
        for (const auto& kv : backend_->saved_peers_) {
            const auto& sp = kv.second;
            const bool online = backend_->peers_.count(sp.deviceId) > 0 && (now - backend_->peers_[sp.deviceId].lastSeenMs <= 25000);
            savedList.append(QVariantMap{
                {"deviceId", qstr(sp.deviceId)},
                {"deviceName", qstr(sp.deviceName)},
                {"platform", qstr(sp.platform)},
                {"ip", qstr(sp.ip)},
                {"port", sp.port},
                {"online", online},
                {"controlling", controllingRemote_ && backend_->active_remote_.deviceId == sp.deviceId}
            });
        }
        for (const auto& kv : backend_->trusted_incoming_) {
            trustedList.append(QVariantMap{
                {"deviceId", qstr(kv.second.deviceId)},
                {"deviceName", qstr(kv.second.deviceName)}
            });
        }
    }
    peers_ = std::move(peerList);
    savedPeers_ = std::move(savedList);
    trustedDevices_ = std::move(trustedList);
    emit connectChanged();
}

void KairoQtBridge::rebuildLibraryGroups() {
    if (!backend_) return;
    auto all = backend_->library_.get_tracks_snapshot();
    auto col = backend_->library_.get_collections_json();
    auto favs = currentFavoritesSet();

    std::unordered_map<std::string, hifi::native::TrackRecord> byId;
    byId.reserve(all.size());
    for (const auto& t : all) byId[t.id] = t;

    int hiRes = 0, dsd = 0;
    for (const auto& t : all) {
        if (t.isDsd || t.isSacdIso) ++dsd;
        else if (t.bitDepth >= 24 || t.sampleRateHz >= 88200 || t.qualityTier() == "HIRES") ++hiRes;
    }

    // Recent albums (same logic as renderHome in app.js)
    std::unordered_set<std::string> seenRec;
    QVariantList recentAlb;
    if (col.contains("recent") && col["recent"].is_array()) {
        for (const auto& idj : col["recent"]) {
            if (!idj.is_string()) continue;
            auto it = byId.find(idj.get<std::string>());
            if (it == byId.end()) continue;
            const std::string k = toLowerUtf8(it->second.album.empty() ? it->second.folderName : it->second.album);
            if (seenRec.insert(k).second) recentAlb.append(albumCardMap(it->second));
            if (recentAlb.size() >= 12) break;
        }
    }
    std::vector<hifi::native::TrackRecord> byAdded = all;
    std::sort(byAdded.begin(), byAdded.end(), [](const auto& a, const auto& b) {
        return a.addedEpochMs > b.addedEpochMs;
    });
    for (const auto& t : byAdded) {
        if (recentAlb.size() >= 12) break;
        const std::string k = toLowerUtf8(t.album.empty() ? t.folderName : t.album);
        if (seenRec.insert(k).second) recentAlb.append(albumCardMap(t));
    }

    // Hi-Res / DSD master albums
    std::unordered_set<std::string> seenHr;
    QVariantList hrAlb;
    for (const auto& t : all) {
        if (!(t.isDsd || t.isSacdIso)) continue;
        const std::string k = toLowerUtf8(t.album.empty() ? t.folderName : t.album);
        if (seenHr.insert(k).second) hrAlb.append(albumCardMap(t));
        if (hrAlb.size() >= 10) break;
    }
    for (const auto& t : all) {
        if (hrAlb.size() >= 10) break;
        if (t.isDsd || t.isSacdIso) continue;
        if (t.bitDepth < 24 && t.sampleRateHz < 88200) continue;
        const std::string k = toLowerUtf8(t.album.empty() ? t.folderName : t.album);
        if (seenHr.insert(k).second) hrAlb.append(albumCardMap(t));
    }

    // Quick favorites
    QVariantList favList;
    if (col.contains("favorites") && col["favorites"].is_array()) {
        for (const auto& idj : col["favorites"]) {
            if (!idj.is_string()) continue;
            auto it = byId.find(idj.get<std::string>());
            if (it != byId.end()) favList.append(albumCardMap(it->second));
            if (favList.size() >= 10) break;
        }
    }

    // Groupings: albums, artists, genres, composers
    auto buildGroup = [&all](auto keyFn) -> QVariantList {
        std::map<std::string, std::pair<int, hifi::native::TrackRecord>> grp;
        for (const auto& t : all) {
            std::string k = keyFn(t);
            if (k.empty()) continue;
            auto it = grp.find(k);
            if (it == grp.end()) grp.emplace(k, std::make_pair(1, t));
            else ++it->second.first;
        }
        std::vector<std::pair<std::string, std::pair<int, hifi::native::TrackRecord>>> vec(grp.begin(), grp.end());
        std::sort(vec.begin(), vec.end(), [](const auto& a, const auto& b) { return a.second.first > b.second.first; });
        QVariantList out;
        for (const auto& kv : vec) {
            out.append(QVariantMap{
                {"name", qstr(kv.first)},
                {"subtitle", QString::number(kv.second.first) + (kv.second.first == 1 ? " pista" : " pistas")},
                {"count", kv.second.first},
                {"trackId", qstr(kv.second.second.id)},
                {"badge", badgeTextFor(kv.second.second)},
                {"tier", tierShortFor(kv.second.second)},
                {"isDsd", kv.second.second.isDsd || kv.second.second.isSacdIso}
            });
        }
        return out;
    };

    QVariantList albList = buildGroup([](const auto& t) { return t.album.empty() ? t.folderName : t.album; });
    QVariantList artList = buildGroup([](const auto& t) { return t.artist.empty() ? std::string("Desconocido") : t.artist; });
    QVariantList genList = buildGroup([](const auto& t) { return canonicalGenreName(t.genre); });
    QVariantList cmpList = buildGroup([](const auto& t) { return t.composer.empty() ? std::string("Sin compositor") : t.composer; });

    localTitleArtistKeys_.clear();
    for (const auto& t : all) {
        const QString kt = qstr(t.title).trimmed().toLower();
        const QString ka = qstr(t.artist).trimmed().toLower();
        if (!kt.isEmpty()) localTitleArtistKeys_.insert(kt + "|" + ka);
        if (!t.fileName.empty()) localTitleArtistKeys_.insert(QStringLiteral("fn:") + qstr(t.fileName).trimmed().toLower());
    }

    QVariantList topG;
    for (int i = 0; i < std::min<int>(6, genList.size()); ++i) topG.append(genList[i]);

    // Saved folders
    QVariantList folders;
    if (col.contains("folders") && col["folders"].is_array()) {
        for (const auto& fj : col["folders"]) {
            if (!fj.is_string()) continue;
            const std::string fp = fj.get<std::string>();
            std::string norm = toLowerUtf8(fp);
            while (!norm.empty() && (norm.back() == '\\' || norm.back() == '/')) norm.pop_back();
            int count = 0;
            std::string coverId;
            for (const auto& t : all) {
                if (toLowerUtf8(t.filePath).rfind(norm, 0) == 0) {
                    ++count;
                    if (coverId.empty()) coverId = t.id;
                }
            }
            folders.append(QVariantMap{
                {"path", qstr(fp)},
                {"count", count},
                {"trackId", qstr(coverId)}
            });
        }
    }

    // Playlists
    QVariantList pls;
    if (col.contains("playlists") && col["playlists"].is_array()) {
        for (const auto& pj : col["playlists"]) {
            if (!pj.is_object()) continue;
            int cnt = 0;
            std::string coverId;
            if (pj.contains("trackIds") && pj["trackIds"].is_array()) {
                cnt = static_cast<int>(pj["trackIds"].size());
                if (cnt > 0 && pj["trackIds"][0].is_string()) coverId = pj["trackIds"][0].get<std::string>();
            }
            pls.append(QVariantMap{
                {"id", qstr(pj.value("id", std::string()))},
                {"name", qstr(pj.value("name", std::string("Playlist")))},
                {"count", cnt},
                {"trackId", qstr(coverId)}
            });
        }
    }

    totalTracks_ = static_cast<int>(all.size());
    hiResCount_ = hiRes;
    dsdCount_ = dsd;
    favoriteCount_ = static_cast<int>(favs.size());
    recentAlbums_ = std::move(recentAlb);
    hiResAlbums_ = std::move(hrAlb);
    favoriteTracksList_ = std::move(favList);
    topGenres_ = std::move(topG);
    allAlbums_ = std::move(albList);
    allArtists_ = std::move(artList);
    allGenres_ = std::move(genList);
    allComposers_ = std::move(cmpList);
    savedFolders_ = std::move(folders);
    playlists_ = std::move(pls);
    emit libraryStatsChanged();
}

std::vector<hifi::native::TrackRecord> KairoQtBridge::filterTracksBy(const QString& kind, const QString& value) const {
    if (!backend_) return {};
    auto all = backend_->library_.get_tracks_snapshot();
    const std::string valLow = toLowerUtf8(value.toStdString());
    std::vector<hifi::native::TrackRecord> out;

    if (kind == "playlist") {
        auto col = backend_->library_.get_collections_json();
        std::unordered_map<std::string, hifi::native::TrackRecord> byId;
        for (const auto& t : all) byId[t.id] = t;
        if (col.contains("playlists") && col["playlists"].is_array()) {
            for (const auto& pj : col["playlists"]) {
                if (pj.value("id", std::string()) == value.toStdString() && pj.contains("trackIds")) {
                    for (const auto& idj : pj["trackIds"]) {
                        auto it = byId.find(idj.get<std::string>());
                        if (it != byId.end()) out.push_back(it->second);
                    }
                    break;
                }
            }
        }
        return out;
    }

    for (const auto& t : all) {
        if (kind == "album") {
            const std::string k = toLowerUtf8(t.album.empty() ? t.folderName : t.album);
            if (k == valLow) out.push_back(t);
        } else if (kind == "artist") {
            const std::string k = toLowerUtf8(t.artist.empty() ? std::string("Desconocido") : t.artist);
            if (k == valLow) out.push_back(t);
        } else if (kind == "genre") {
            const std::string k = toLowerUtf8(canonicalGenreName(t.genre));
            if (k == valLow) out.push_back(t);
        } else if (kind == "composer") {
            const std::string k = toLowerUtf8(t.composer.empty() ? std::string("Sin compositor") : t.composer);
            if (k == valLow) out.push_back(t);
        } else if (kind == "folder") {
            std::string norm = valLow;
            while (!norm.empty() && (norm.back() == '\\' || norm.back() == '/')) norm.pop_back();
            if (toLowerUtf8(t.filePath).rfind(norm, 0) == 0) out.push_back(t);
        }
    }
    return out;
}

void KairoQtBridge::rebuildTrackModel() {
    if (!backend_) return;
    auto favs = currentFavoritesSet();
    std::vector<hifi::native::TrackRecord> list;

    if (!drilldownKind_.isEmpty()) {
        list = filterTracksBy(drilldownKind_, drilldownValue_);
    } else {
        auto all = backend_->library_.get_tracks_snapshot();
        if (activeView_ == "recent") {
            std::sort(all.begin(), all.end(), [](const auto& a, const auto& b) {
                return a.addedEpochMs > b.addedEpochMs;
            });
        }
        for (const auto& t : all) {
            if (activeView_ == "favorites" && favs.count(t.id) == 0) continue;
            if (activeView_ == "quality") {
                if (!(t.isDsd || t.isSacdIso || t.qualityTier() == "HIRES" || t.bitDepth >= 24 || t.sampleRateHz >= 88200))
                    continue;
            }
            list.push_back(t);
        }
    }

    const QString q = searchQuery_.trimmed().toLower();
    if (!q.isEmpty()) {
        std::vector<hifi::native::TrackRecord> searched;
        for (const auto& t : list) {
            const QString hay = (qstr(t.title) + " " + qstr(t.artist) + " " + qstr(t.album) + " " + qstr(t.composer) + " " + qstr(t.genre)).toLower();
            if (hay.contains(q)) searched.push_back(t);
        }
        list = std::move(searched);
    }

    if (sortMode_ == "TITLE") {
        std::sort(list.begin(), list.end(), [](const auto& a, const auto& b) {
            return QString::localeAwareCompare(qstr(a.title), qstr(b.title)) < 0;
        });
    } else if (sortMode_ == "ARTIST") {
        std::sort(list.begin(), list.end(), [](const auto& a, const auto& b) {
            return QString::localeAwareCompare(qstr(a.artist), qstr(b.artist)) < 0;
        });
    } else if (sortMode_ == "DURATION") {
        std::sort(list.begin(), list.end(), [](const auto& a, const auto& b) {
            return a.durationMs > b.durationMs;
        });
    } else if (sortMode_ == "QUALITY") {
        auto rank = [](const hifi::native::TrackRecord& t) -> int {
            if (t.isDsd || t.isSacdIso) return 4;
            const std::string qt = t.qualityTier();
            if (qt == "HIRES") return 3;
            if (qt == "LOSSLESS") return 2;
            return 1;
        };
        std::sort(list.begin(), list.end(), [rank](const auto& a, const auto& b) {
            const int ra = rank(a), rb = rank(b);
            if (ra != rb) return ra > rb;
            return a.sampleRateHz > b.sampleRateHz;
        });
    }

    tracksModel_->setItems(std::move(list), favs, currentTrackId_);
}

void KairoQtBridge::rebuildQueueModel() {
    if (!backend_) return;
    std::vector<hifi::native::TrackRecord> combined;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        combined = backend_->up_next_queue_.empty() ? backend_->queue_ : backend_->up_next_queue_;
    }
    queueModel_->setItems(std::move(combined), currentFavoritesSet(), currentTrackId_);
}

void KairoQtBridge::setSortMode(const QString& mode) {
    const QString norm = mode.isEmpty() ? QStringLiteral("DEFAULT") : mode;
    if (sortMode_ == norm) return;
    sortMode_ = norm;
    rebuildTrackModel();
    emit filterChanged();
}

void KairoQtBridge::setLyricsAnimActive(bool active) {
    if (lyricsAnimActive_ == active) return;
    lyricsAnimActive_ = active;
    emit lyricsAnimActiveChanged();
    updateLyricTimerState();
    if (active) forceSyncLyricsNow();
}

void KairoQtBridge::forceSyncLyricsNow() {
    if (!lyricsSynced_ || lyricsModel_->items().empty()) return;
    const double pos = (isPlaying_ && livePositionSec_ > 0.0) ? livePositionSec_ : positionSec_;
    syncLyricClock(pos, isPlaying_);
    updateActiveLyric(pos);
    emit liveLyricPosChanged();
}

void KairoQtBridge::stepProgressClock() {
    if (!isPlaying_) return;
    if (!lyricAnchorClock_.isValid()) {
        lyricAnchorPosMs_ = positionSec_ * 1000.0;
        lyricAnchorClock_.restart();
    }
    const double elapsedMs = static_cast<double>(lyricAnchorClock_.nsecsElapsed()) * 1e-6;
    const double maxDur = (durationSec_ > 0.0) ? durationSec_ : 1e9;
    const double livePosSec = std::clamp((lyricAnchorPosMs_ + elapsedMs) / 1000.0, 0.0, maxDur);
    if (std::abs(livePosSec - livePositionSec_) >= 0.016) {
        livePositionSec_ = livePosSec;
        emit livePositionChanged();
    }
}

void KairoQtBridge::stepMeters() {
    if (!backend_ || !isPlaying_) {
        if (meterRmsL_ > 0.001 || meterRmsR_ > 0.001 || meterPeakL_ > 0.001 || meterPeakR_ > 0.001) {
            meterRmsL_ *= 0.80; meterRmsR_ *= 0.80;
            meterPeakL_ *= 0.82; meterPeakR_ *= 0.82;
            if (meterRmsL_ < 0.002) { meterRmsL_ = 0.0; meterDbL_ = QStringLiteral("-∞ dB"); }
            if (meterRmsR_ < 0.002) { meterRmsR_ = 0.0; meterDbR_ = QStringLiteral("-∞ dB"); }
            if (meterPeakL_ < 0.002) meterPeakL_ = 0.0;
            if (meterPeakR_ < 0.002) meterPeakR_ = 0.0;
            emit metersChanged();
        }
        return;
    }
    const auto m = backend_->engine_.get_meters();
    auto smooth = [](double cur, float target) {
        const double t = std::clamp(static_cast<double>(target), 0.0, 1.0);
        const double k = (t > cur) ? 0.55 : 0.14;
        return cur + (t - cur) * k;
    };
    const double nRmsL = smooth(meterRmsL_, m.rms_l);
    const double nRmsR = smooth(meterRmsR_, m.rms_r);
    const double nPkL  = smooth(meterPeakL_, m.peak_l);
    const double nPkR  = smooth(meterPeakR_, m.peak_r);
    const double nPh   = meterPhaseCorr_ + (std::clamp(static_cast<double>(m.phase_corr), -1.0, 1.0) - meterPhaseCorr_) * 0.25;

    if (std::abs(nRmsL - meterRmsL_) > 0.002 || std::abs(nRmsR - meterRmsR_) > 0.002 ||
        std::abs(nPkL - meterPeakL_) > 0.002 || std::abs(nPkR - meterPeakR_) > 0.002) {
        meterRmsL_ = nRmsL;
        meterRmsR_ = nRmsR;
        meterPeakL_ = nPkL;
        meterPeakR_ = nPkR;
        meterPhaseCorr_ = nPh;
        auto toDbStr = [](double lin) -> QString {
            if (lin < 0.001) return QStringLiteral("-∞ dB");
            const double db = std::max(-60.0, 20.0 * std::log10(lin));
            return QString::number(db, 'f', 1) + QStringLiteral(" dB");
        };
        meterDbL_ = toDbStr(nRmsL);
        meterDbR_ = toDbStr(nRmsR);
        emit metersChanged();
    }
}

void KairoQtBridge::trimMemoryOnMinimize() {
    if (artCache_) artCache_->trimMemory(currentTrackId_);
    if (netArtCache_) netArtCache_->trimMemory();
    QPixmapCache::clear();
#ifdef _WIN32
    SetProcessWorkingSetSize(GetCurrentProcess(), static_cast<SIZE_T>(-1), static_cast<SIZE_T>(-1));
#endif
}

QString KairoQtBridge::netImageUrl(const QString& rawUrl) const {
    const QString u = rawUrl.trimmed();
    if (!u.startsWith(QStringLiteral("http://"), Qt::CaseInsensitive) &&
        !u.startsWith(QStringLiteral("https://"), Qt::CaseInsensitive)) {
        return QString();
    }
    return QStringLiteral("image://kairo-net/") + QString::fromUtf8(QUrl::toPercentEncoding(u));
}

void KairoQtBridge::updateLyricTimerState() {
    // FrameAnimation in Main.qml drives stepLiveClock() at exact native monitor VSync (165Hz),
    // so keep the legacy 33ms CoarseTimer stopped to avoid duplicate timer wakeups.
    if (lyricClockTimer_.isActive()) lyricClockTimer_.stop();
    const bool run = (isPlaying_ || lyricsAnimActive_);
    if (run && !lyricClockRunning_) {
        lyricAnchorPosMs_ = positionSec_ * 1000.0;
        lyricAnchorClock_.restart();
        lyricClockRunning_ = true;
    } else if (!run && lyricClockRunning_) {
        lyricClockRunning_ = false;
    }
}

void KairoQtBridge::stepLiveClock() {
    if (!isPlaying_) return;
    if (!lyricAnchorClock_.isValid()) {
        lyricAnchorPosMs_ = positionSec_ * 1000.0;
        lyricAnchorClock_.restart();
    }
    const double elapsedMs = static_cast<double>(lyricAnchorClock_.nsecsElapsed()) * 1e-6;
    const double maxDur = (durationSec_ > 0.0) ? durationSec_ : 1e9;
    const double livePosSec = std::clamp((lyricAnchorPosMs_ + elapsedMs) / 1000.0, 0.0, maxDur);
    if (std::abs(livePosSec - livePositionSec_) >= 0.002) {
        livePositionSec_ = livePosSec;
        emit livePositionChanged();
    }

    if (!lyricsAnimActive_ || !lyricsSynced_) return;
    const auto& items = lyricsModel_->items();
    if (items.empty()) return;
    const double livePos = lyricAnchorPosMs_ + elapsedMs + 140.0 + (lyricOffsetSec_ * 1000.0);
    if (std::abs(livePos - liveLyricPosMs_) >= 1.5) {
        liveLyricPosMs_ = livePos;
        emit liveLyricPosChanged();
    }
    int best = -1;
    for (size_t i = 0; i < items.size(); ++i) {
        if (static_cast<double>(items[i].t) <= livePos) best = static_cast<int>(i);
        else break;
    }
    if (best != activeLyricIndex_) {
        activeLyricIndex_ = best;
        emit lyricsChanged();
    }
}

void KairoQtBridge::syncLyricClock(double posSec, bool playing) {
    const double posMs = posSec * 1000.0;
    if (!lyricAnchorClock_.isValid() || !playing || !lyricClockRunning_) {
        lyricAnchorPosMs_ = posMs;
        lyricAnchorClock_.restart();
        lyricClockRunning_ = playing;
    } else {
        const double predicted = lyricAnchorPosMs_ + static_cast<double>(lyricAnchorClock_.elapsed());
        const double drift = posMs - predicted;
        if (std::abs(drift) > 380.0) {
            lyricAnchorPosMs_ = posMs;
            lyricAnchorClock_.restart();
        } else {
            lyricAnchorPosMs_ = predicted + drift * 0.35;
            lyricAnchorClock_.restart();
        }
    }
}

void KairoQtBridge::onLyricClockTick() {
    const auto& items = lyricsModel_->items();
    if (items.empty() || !lyricsSynced_) {
        updateLyricTimerState();
        return;
    }
    const double elapsed = (isPlaying_ && lyricAnchorClock_.isValid()) ? static_cast<double>(lyricAnchorClock_.elapsed()) : 0.0;
    const double livePos = lyricAnchorPosMs_ + elapsed + 140.0 + (lyricOffsetSec_ * 1000.0);
    if (std::abs(livePos - liveLyricPosMs_) >= 8.0) {
        liveLyricPosMs_ = livePos;
        emit liveLyricPosChanged();
    }
    int best = -1;
    for (size_t i = 0; i < items.size(); ++i) {
        if (static_cast<double>(items[i].t) <= livePos) best = static_cast<int>(i);
        else break;
    }
    if (best != activeLyricIndex_) {
        activeLyricIndex_ = best;
        emit lyricsChanged();
    }
}

void KairoQtBridge::updateActiveLyric(double posSec) {
    const auto& items = lyricsModel_->items();
    if (items.empty() || !lyricsSynced_) {
        if (activeLyricIndex_ != -1) {
            activeLyricIndex_ = -1;
            emit lyricsChanged();
        }
        return;
    }
    const double livePos = posSec * 1000.0 + 140.0 + (lyricOffsetSec_ * 1000.0);
    liveLyricPosMs_ = livePos;
    int best = -1;
    for (size_t i = 0; i < items.size(); ++i) {
        if (static_cast<double>(items[i].t) <= livePos) best = static_cast<int>(i);
        else break;
    }
    if (best != activeLyricIndex_) {
        activeLyricIndex_ = best;
        emit lyricsChanged();
    }
}

void KairoQtBridge::onTick() {
    if (!backend_) return;

    const auto st = backend_->engine_.get_status();
    const bool playing = benchHoldTrack_ ? isPlaying_ : (st.state == hifi::win::PlaybackState::PLAYING);
    const bool paused  = benchHoldTrack_ ? false : (st.state == hifi::win::PlaybackState::PAUSED);

    const int targetInterval = playing ? 120 : 450;
    if (pollTimer_.interval() != targetInterval) pollTimer_.setInterval(targetInterval);

    bool needTrackEmit = false;
    bool needStateEmit = false;
    bool needLyricsEmit = false;
    bool needQueueRebuild = false;
    bool backendRadio = false;

    hifi::native::TrackRecord cur;
    bool hasCur = false;
    std::string shuf, rep, selDev, scanProg, lyrKey, lyrSrc;
    int selMode = 0, sleepRem = 0;
    bool eqEn = false, scanning = false, lyrSynced = false, lyrLoading = false, sleepEot = false;
    size_t lyrCount = 0;
    bool lyricsStateChanged = false;
    std::vector<hifi::native::LyricLineItem> newLyrics;

    {
        std::lock_guard<std::mutex> rk(backend_->radio_mutex_);
        backendRadio = backend_->is_live_radio_;
    }

    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        hasCur = backend_->has_current_track_;
        if (hasCur) cur = backend_->current_track_;
        shuf = backend_->shuffle_mode_;
        rep = backend_->repeat_mode_;
        selDev = backend_->selected_device_id_;
        selMode = backend_->selected_output_mode_;
        eqEn = backend_->eq_enabled_;
        scanning = backend_->is_scanning_;
        scanProg = backend_->scan_progress_;
        lyrSynced = backend_->lyrics_synced_;
        lyrLoading = backend_->lyrics_loading_;
        lyrKey = backend_->lyrics_cache_key_;
        lyrSrc = backend_->lyrics_source_;
        lyrCount = backend_->lyrics_lines_.size();
        sleepEot = backend_->sleep_timer_end_of_track_;
        if (backend_->sleep_timer_end_ms_ > 0) {
            sleepRem = static_cast<int>(std::max<int64_t>(0, (backend_->sleep_timer_end_ms_ - nowEpochMs()) / 1000));
        }
        lyricsStateChanged = (lyrKey != lastLyricsKey_ || lyrLoading != lyricsLoading_ ||
                              lyrSynced != lyricsSynced_ || lyrSrc != lastLyricsSource_ ||
                              lyrCount != lastLyricsCount_);
        if (lyricsStateChanged) newLyrics = backend_->lyrics_lines_;
        const int qSize = static_cast<int>(backend_->up_next_queue_.empty() ? backend_->queue_.size() : backend_->up_next_queue_.size());
        const std::string qHead = backend_->queue_.empty() ? std::string() : backend_->queue_.front().id;
        if (qSize != lastQueueSize_ || qHead != lastQueueHeadId_) {
            lastQueueSize_ = qSize;
            lastQueueHeadId_ = qHead;
            needQueueRebuild = true;
        }
    }

    const uint64_t lv = backend_->library_version_.load(std::memory_order_acquire);
    if (lv != lastLibraryVersion_) {
        lastLibraryVersion_ = lv;
        rebuildLibraryGroups();
        rebuildTrackModel();
        refreshDevices();
        needQueueRebuild = true;
    }

    if (needQueueRebuild) rebuildQueueModel();

    if (++lastConnectTick_ >= (playing ? 16 : 5)) {
        lastConnectTick_ = 0;
        refreshConnectState();
        const bool dc = backend_->discord_rpc_.is_connected();
        const int lsc = backend_->lastfm_.status_json().value("scrobbledCount", 0);
        if (dc != discordConnected_ || lsc != lastfmScrobbleCount_) {
            discordConnected_ = dc;
            lastfmScrobbleCount_ = lsc;
            needStateEmit = true;
        }
    }

    if (lyricsStateChanged) {
        lastLyricsKey_ = lyrKey;
        lastLyricsSource_ = lyrSrc;
        lastLyricsCount_ = lyrCount;
        cachedLyrics_ = std::move(newLyrics);
        const int64_t trackDurMs = static_cast<int64_t>(
            (durationSec_ > 1.0 ? durationSec_ : (hasCur && cur.durationMs > 0 ? cur.durationMs / 1000.0 : 0.0)) * 1000.0);
        lyricsModel_->setTimeline(buildLyricsTimeline(cachedLyrics_, lyrSynced, trackDurMs));
        activeLyricIndex_ = -1;
        lyricsSynced_ = lyrSynced;
        lyricsLoading_ = lyrLoading;
        needLyricsEmit = true;
        updateLyricTimerState();
    }

    if (hasCur) {
        const QString tid = qstr(cur.id);
        if (tid != currentTrackId_) {
            currentTrackId_ = tid;
            QSettings s(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"));
            lyricOffsetSec_ = std::clamp(s.value(QStringLiteral("lyricOffset/") + tid, 0.0).toDouble(), -10.0, 10.0);
            needLyricsEmit = true;
            title_ = qstr(cur.title);
            artist_ = qstr(cur.artist);
            album_ = qstr(cur.album);
            qualityBadge_ = badgeTextFor(cur);
            QImage art = artCache_->getArt(tid);
            currentHasArt_ = !art.isNull();
            KairoArtCache::extractAccentColors(art, accent1_, accent2_, vibrantAccent_, &artworkLuminance_);
            emit uiPrefsChanged();
            tracksModel_->setCurrentId(tid);
            queueModel_->setCurrentId(tid);
            needTrackEmit = true;
        }
        const bool fav = currentFavoritesSet().count(cur.id) > 0;
        if (fav != isFavorite_) { isFavorite_ = fav; needStateEmit = true; }
    } else if (!currentTrackId_.isEmpty() && !benchHoldTrack_) {
        currentTrackId_.clear();
        currentHasArt_ = false;
        title_ = "KAIRO";
        artist_ = "Bit-Perfect Ready";
        album_.clear();
        qualityBadge_.clear();
        accent1_ = QColor(112, 130, 158);
        accent2_ = QColor(68, 84, 112);
        vibrantAccent_ = QColor(242, 107, 58);
        artworkLuminance_ = 0.08;
        emit uiPrefsChanged();
        tracksModel_->setCurrentId({});
        queueModel_->setCurrentId({});
        needTrackEmit = true;
    }

    const QString fmtLbl = qstr(st.format_label);
    const QString trLbl  = qstr(st.transport_label);
    const QString dName  = !st.device_name.empty()
        ? qstr(st.device_name)
        : (!selectedDeviceName_.isEmpty() ? selectedDeviceName_ : QStringLiteral("System Default"));
    const QString sDev   = qstr(selDev);
    const QString shufQ  = qstr(shuf);
    const QString repQ   = qstr(rep);
    const QString scanQ  = qstr(scanProg);
    const QString vMode  = qstr(st.volume_mode.empty() ? std::string("HW") : st.volume_mode);

    const QString srcNode = !hasCur ? QStringLiteral("IDLE") : (!fmtLbl.isEmpty() ? fmtLbl : qualityBadge_);
    const QString dspNode = eqEn ? QStringLiteral("EQ 64-BIT") : QStringLiteral("BYPASS");
    const QString outNode = (selMode == 2) ? QStringLiteral("ASIO")
        : (st.output_rate_hz > 0 ? QStringLiteral("%1kHz/%2b").arg(st.output_rate_hz / 1000).arg(st.output_bits)
           : (selMode == 0 ? QStringLiteral("WASAPI EX") : QStringLiteral("WASAPI")));
    const QString modeTag = !playing ? QStringLiteral("STANDBY")
        : (st.is_native_dsd ? QStringLiteral("NATIVE DSD")
           : (st.is_bit_perfect ? QStringLiteral("BIT-PERFECT")
              : (st.is_exclusive ? QStringLiteral("EXCLUSIVE") : QStringLiteral("SHARED"))));

    if (isPlaying_ != playing || isPaused_ != paused || isDsd_ != st.is_dsd ||
        isBitPerfect_ != st.is_bit_perfect || isExclusive_ != st.is_exclusive ||
        eqEnabled_ != eqEn || muted_ != st.muted || volumePercent_ != st.volume_percent ||
        outputRateHz_ != static_cast<int>(st.output_rate_hz) || outputBits_ != static_cast<int>(st.output_bits) ||
        callbacks_ != st.callbacks || underruns_ != st.underruns || volumeMode_ != vMode ||
        sleepTimerRemainingSec_ != sleepRem || sleepTimerEndOfTrack_ != sleepEot ||
        formatLabel_ != fmtLbl || transportLabel_ != trLbl || dacName_ != dName ||
        selectedDeviceId_ != sDev || selectedOutputMode_ != selMode ||
        shuffleMode_ != shufQ || repeatMode_ != repQ ||
        scanning_ != scanning || scanProgress_ != scanQ ||
        srcNodeText_ != srcNode || dspNodeText_ != dspNode || outNodeText_ != outNode || modeTagText_ != modeTag) {
        isPlaying_ = playing;
        isPaused_ = paused;
        isDsd_ = st.is_dsd;
        isBitPerfect_ = st.is_bit_perfect;
        isExclusive_ = st.is_exclusive;
        eqEnabled_ = eqEn;
        muted_ = st.muted;
        volumePercent_ = st.volume_percent;
        outputRateHz_ = static_cast<int>(st.output_rate_hz);
        outputBits_ = static_cast<int>(st.output_bits);
        callbacks_ = st.callbacks;
        underruns_ = st.underruns;
        volumeMode_ = vMode;
        sleepTimerRemainingSec_ = sleepRem;
        sleepTimerEndOfTrack_ = sleepEot;
        formatLabel_ = fmtLbl;
        transportLabel_ = trLbl;
        dacName_ = dName;
        if (selectedDeviceId_ != sDev) {
            selectedDeviceId_ = sDev;
            devicesModel_->setSelectedId(sDev);
        }
        selectedOutputMode_ = selMode;
        shuffleMode_ = shufQ;
        repeatMode_ = repQ;
        scanning_ = scanning;
        scanProgress_ = scanQ;
        srcNodeText_ = srcNode;
        dspNodeText_ = dspNode;
        outNodeText_ = outNode;
        modeTagText_ = modeTag;
        needStateEmit = true;
    }

    if (hasCur || !benchHoldTrack_) {
        const double pos = std::max(0.0, st.position_seconds);
        const double dur = std::max(0.0, st.duration_seconds);
        if (std::abs(pos - positionSec_) > 0.04 || std::abs(dur - durationSec_) > 0.04) {
            positionSec_ = pos;
            durationSec_ = dur;
            emit progressChanged();
        }
        if (!playing && std::abs(pos - livePositionSec_) >= 0.002) {
            livePositionSec_ = pos;
            emit livePositionChanged();
        }
        syncLyricClock(pos, playing);
        updateLyricTimerState();
        if (needLyricsEmit && !cachedLyrics_.empty()) {
            updateActiveLyric(pos);
        } else if (!playing) {
            updateActiveLyric(pos);
        }
    } else if (needLyricsEmit && !cachedLyrics_.empty()) {
        updateActiveLyric(positionSec_);
    }

    syncUpdateState();

    if (isLiveRadio_ && !backendRadio && !radioLoading_) {
        isLiveRadio_ = false;
        emit radioChanged();
    }

    if (needTrackEmit) emit trackChanged();
    if (needStateEmit) emit stateChanged();
    if (needLyricsEmit) emit lyricsChanged();
}

// ── Playback & Queue Actions ──────────────────────────────────────────

void KairoQtBridge::playTrack(const QString& trackId) {
    if (!backend_ || trackId.isEmpty()) return;
    if (isLiveRadio_) { isLiveRadio_ = false; emit radioChanged(); }
    { std::lock_guard<std::mutex> rk(backend_->radio_mutex_); backend_->is_live_radio_ = false; }
    if (!drilldownKind_.isEmpty()) {
        auto list = filterTracksBy(drilldownKind_, drilldownValue_);
        std::vector<std::string> ids;
        ids.reserve(list.size());
        for (const auto& t : list) ids.push_back(t.id);
        backend_->play_track_by_id(trackId.toStdString(), ids);
    } else {
        backend_->play_track_by_id(trackId.toStdString());
    }
    onTick();
}

void KairoQtBridge::playShuffleAll() {
    if (!backend_) return;
    if (isLiveRadio_) { isLiveRadio_ = false; emit radioChanged(); }
    { std::lock_guard<std::mutex> rk(backend_->radio_mutex_); backend_->is_live_radio_ = false; }
    auto all = backend_->library_.get_tracks_snapshot();
    if (all.empty()) return;
    std::mt19937 rng(static_cast<uint32_t>(nowEpochMs()));
    std::shuffle(all.begin(), all.end(), rng);
    std::vector<std::string> ids;
    ids.reserve(all.size());
    for (const auto& t : all) ids.push_back(t.id);
    backend_->play_track_by_id(ids.front(), ids);
    emit toastMessage("Reproducción aleatoria Hi-Fi");
    onTick();
}

void KairoQtBridge::playCurrentList(bool shuffle) {
    if (!backend_) return;
    if (isLiveRadio_) { isLiveRadio_ = false; emit radioChanged(); }
    { std::lock_guard<std::mutex> rk(backend_->radio_mutex_); backend_->is_live_radio_ = false; }
    auto list = !drilldownKind_.isEmpty() ? filterTracksBy(drilldownKind_, drilldownValue_) : backend_->library_.get_tracks_snapshot();
    if (list.empty()) return;
    if (shuffle) {
        std::mt19937 rng(static_cast<uint32_t>(nowEpochMs()));
        std::shuffle(list.begin(), list.end(), rng);
    }
    std::vector<std::string> ids;
    ids.reserve(list.size());
    for (const auto& t : list) ids.push_back(t.id);
    backend_->play_track_by_id(ids.front(), ids);
    onTick();
}

void KairoQtBridge::playCollection(const QString& filterKind, const QString& filterValue, bool shuffle) {
    if (!backend_) return;
    if (isLiveRadio_) { isLiveRadio_ = false; emit radioChanged(); }
    { std::lock_guard<std::mutex> rk(backend_->radio_mutex_); backend_->is_live_radio_ = false; }
    auto list = filterTracksBy(filterKind, filterValue);
    if (list.empty()) return;
    if (shuffle) {
        std::mt19937 rng(static_cast<uint32_t>(nowEpochMs()));
        std::shuffle(list.begin(), list.end(), rng);
    }
    std::vector<std::string> ids;
    ids.reserve(list.size());
    for (const auto& t : list) ids.push_back(t.id);
    backend_->play_track_by_id(ids.front(), ids);
    onTick();
}

void KairoQtBridge::togglePlayPause() { if (backend_) { backend_->toggle_play_pause(); onTick(); } }
void KairoQtBridge::nextTrack()       { if (backend_) { backend_->skip_next(); onTick(); } }
void KairoQtBridge::prevTrack()       { if (backend_) { backend_->skip_previous(); onTick(); } }

void KairoQtBridge::seekSeconds(double sec) {
    if (!backend_) return;
    const double clamped = std::max(0.0, sec);
    backend_->seek_seconds(clamped);
    positionSec_ = clamped;
    livePositionSec_ = clamped;
    lyricAnchorPosMs_ = clamped * 1000.0;
    lyricAnchorClock_.restart();
    emit progressChanged();
    emit livePositionChanged();
    updateActiveLyric(positionSec_);
}

void KairoQtBridge::setVolume(int pct) { if (backend_) { backend_->set_volume(std::clamp(pct, 0, 100)); onTick(); } }
void KairoQtBridge::toggleMute()       { if (backend_) { backend_->toggle_mute(); onTick(); } }
void KairoQtBridge::cycleShuffle()     { if (backend_) { backend_->cycle_shuffle(); onTick(); } }
void KairoQtBridge::cycleRepeat()      { if (backend_) { backend_->cycle_repeat(); onTick(); } }

void KairoQtBridge::setFilter(const QString& viewName, const QString& query) {
    const bool viewChanged = (activeView_ != viewName);
    activeView_ = viewName;
    searchQuery_ = query;
    if (viewChanged) {
        drilldownKind_.clear();
        drilldownValue_.clear();
        drilldownTitle_.clear();
    }
    emit filterChanged();
    rebuildTrackModel();
}

void KairoQtBridge::openDrilldown(const QString& title, const QString& filterKind, const QString& filterValue) {
    drilldownTitle_ = title;
    drilldownKind_ = filterKind;
    drilldownValue_ = filterValue;
    emit filterChanged();
    rebuildTrackModel();
}

void KairoQtBridge::closeDrilldown() {
    drilldownKind_.clear();
    drilldownValue_.clear();
    drilldownTitle_.clear();
    emit filterChanged();
    rebuildTrackModel();
}

void KairoQtBridge::toggleFavorite(const QString& trackId) {
    if (!backend_ || trackId.isEmpty()) return;
    const bool added = backend_->library_.toggle_favorite(trackId.toStdString());
    auto favs = currentFavoritesSet();
    tracksModel_->setFavorites(favs);
    queueModel_->setFavorites(favs);
    rebuildLibraryGroups();
    emit toastMessage(added ? "Añadido a Favoritos" : "Quitado de Favoritos");
    onTick();
}

void KairoQtBridge::addToQueue(const QString& trackId) {
    if (!backend_ || trackId.isEmpty()) return;
    hifi::native::TrackRecord tr;
    if (backend_->library_.find_track_by_id(trackId.toStdString(), tr)) {
        {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->up_next_queue_.push_back(tr);
            backend_->staged_gapless_id_.clear();
            backend_->engine_.clear_next_gapless();
        }
        rebuildQueueModel();
        emit toastMessage("Añadido a A continuación");
    }
}

void KairoQtBridge::removeFromQueue(int index) {
    if (!backend_ || index < 0) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        if (!backend_->up_next_queue_.empty() && index < static_cast<int>(backend_->up_next_queue_.size())) {
            backend_->up_next_queue_.erase(backend_->up_next_queue_.begin() + index);
        } else if (index < static_cast<int>(backend_->queue_.size())) {
            backend_->queue_.erase(backend_->queue_.begin() + index);
        }
    }
    rebuildQueueModel();
}

void KairoQtBridge::clearUpNext() {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->up_next_queue_.clear();
    }
    rebuildQueueModel();
    emit toastMessage("Cola limpia");
}

void KairoQtBridge::jumpQueue(int index) {
    if (!backend_ || index < 0) return;
    std::string tid;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        const auto& src = backend_->up_next_queue_.empty() ? backend_->queue_ : backend_->up_next_queue_;
        if (index < static_cast<int>(src.size())) tid = src[static_cast<size_t>(index)].id;
    }
    if (!tid.empty()) playTrack(qstr(tid));
}

void KairoQtBridge::createPlaylist(const QString& name, const QString& initialTrackId) {
    if (!backend_ || name.trimmed().isEmpty()) return;
    backend_->library_.create_playlist(name.trimmed().toStdString(), initialTrackId.toStdString());
    rebuildLibraryGroups();
    emit toastMessage("Playlist creada: " + name.trimmed());
}

void KairoQtBridge::addTrackToPlaylist(const QString& playlistId, const QString& trackId) {
    if (!backend_ || playlistId.isEmpty() || trackId.isEmpty()) return;
    backend_->library_.add_track_to_playlist(playlistId.toStdString(), trackId.toStdString());
    rebuildLibraryGroups();
    emit toastMessage("Pista añadida a la playlist");
}

void KairoQtBridge::deletePlaylist(const QString& playlistId) {
    if (!backend_ || playlistId.isEmpty()) return;
    backend_->library_.delete_playlist(playlistId.toStdString());
    if (drilldownKind_ == "playlist" && drilldownValue_ == playlistId) closeDrilldown();
    rebuildLibraryGroups();
    emit toastMessage("Playlist eliminada");
}

void KairoQtBridge::pickFolder() {
    if (!backend_) return;
    std::string dir = openNativeDialog(true);
    if (dir.empty()) return;
    if (backend_->library_.add_folder(dir)) {
        emit toastMessage("Carpeta añadida — escaneando...");
        rescanLibrary();
    }
}

void KairoQtBridge::removeFolder(const QString& path) {
    if (!backend_ || path.isEmpty()) return;
    backend_->library_.remove_folder(path.toStdString());
    emit toastMessage("Carpeta eliminada — reescaneando...");
    rescanLibrary();
}

void KairoQtBridge::pickFile() {
    if (!backend_) return;
    std::string path = openNativeDialog(false);
    if (path.empty()) return;
    backend_->open_external_file(path);
    rebuildLibraryGroups();
    rebuildTrackModel();
    onTick();
}

void KairoQtBridge::rescanLibrary() {
    if (!backend_) return;
    std::thread([this]() {
        {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->is_scanning_ = true;
            backend_->scan_progress_ = "Actualizando biblioteca...";
        }
        backend_->library_.scan_all_folders([this](int done, int total) {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->scan_progress_ = "Escaneando " + std::to_string(done) + " / " + std::to_string(total);
        });
        {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->is_scanning_ = false;
            backend_->scan_progress_.clear();
        }
        backend_->library_version_.fetch_add(1, std::memory_order_release);
    }).detach();
}

// ── DAC / DSP / EQ / AutoEQ / Prefs ───────────────────────────────────

void KairoQtBridge::setOutput(const QString& deviceId, int mode) {
    if (!backend_) return;
    std::string dev = deviceId.toStdString();
    int effMode = mode;
    if (dev.rfind("asio:", 0) == 0) effMode = 2;
    int safeVol = -1;
    std::string appliedProf;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->selected_device_id_ = dev;
        backend_->selected_output_mode_ = effMode;
        auto it = backend_->gear_profiles_.find(dev);
        if (it != backend_->gear_profiles_.end()) {
            const auto& gp = it->second;
            backend_->eq_enabled_ = gp.eqEnabled;
            backend_->eq_preamp_db_ = gp.eqPreampDb;
            backend_->eq_preset_ = gp.eqPresetName;
            for (size_t i = 0; i < backend_->eq_bands_.size() && i < gp.eqGains.size(); ++i) {
                backend_->eq_bands_[i].gain_db = gp.eqGains[i];
            }
            backend_->engine_.set_eq_config(backend_->eq_enabled_, backend_->eq_preamp_db_, backend_->eq_bands_);
            backend_->crossfeed_mode_ = gp.crossfeedMode;
            backend_->engine_.set_crossfeed_mode(gp.crossfeedMode);
            backend_->resample_mode_ = gp.resampleMode;
            backend_->engine_.set_resample_mode(gp.resampleMode);
            safeVol = gp.safeVolume;
            appliedProf = gp.deviceName;
        }
    }
    if (safeVol >= 0) backend_->engine_.set_volume_percent(safeVol);
    backend_->engine_.set_output_config(dev, static_cast<hifi::win::OutputMode>(effMode));
    const auto st = backend_->engine_.get_status();
    if (st.state == hifi::win::PlaybackState::PLAYING || st.state == hifi::win::PlaybackState::PAUSED) {
        double pos = st.position_seconds;
        bool wasPaused = (st.state == hifi::win::PlaybackState::PAUSED);
        hifi::native::TrackRecord cur;
        { std::lock_guard<std::mutex> lk(backend_->state_mutex_); cur = backend_->current_track_; }
        if (!cur.filePath.empty() && backend_->engine_.play_file(cur.filePath, 0)) {
            if (pos > 0.5) backend_->engine_.seek_seconds(pos);
            if (wasPaused) backend_->engine_.set_paused(true);
        }
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    refreshDevices();
    onTick();
    if (!appliedProf.empty()) emit toastMessage("Perfil cargado: " + qstr(appliedProf));
}

void KairoQtBridge::saveGearProfile() {
    if (!backend_) return;
    const int curVol = backend_->engine_.get_status().volume_percent;
    QString name;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        hifi::native::GearProfile gp;
        gp.deviceId = backend_->selected_device_id_;
        gp.deviceName = dacName_.toStdString();
        gp.outputMode = backend_->selected_output_mode_;
        gp.eqEnabled = backend_->eq_enabled_;
        gp.eqPreampDb = backend_->eq_preamp_db_;
        gp.eqPresetName = backend_->eq_preset_;
        for (const auto& b : backend_->eq_bands_) gp.eqGains.push_back(b.gain_db);
        gp.crossfeedMode = backend_->crossfeed_mode_;
        gp.resampleMode = backend_->resample_mode_;
        gp.safeVolume = curVol;
        name = qstr(gp.deviceName);
        backend_->gear_profiles_[gp.deviceId] = std::move(gp);
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    refreshDevices();
    emit toastMessage("Perfil guardado para " + name);
}

void KairoQtBridge::deleteGearProfile(const QString& deviceId) {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->gear_profiles_.erase(deviceId.toStdString());
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    refreshDevices();
    emit toastMessage("Perfil eliminado");
}

void KairoQtBridge::setGapless(bool enabled) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->gapless_enabled_ = enabled; backend_->engine_.set_gapless_enabled(enabled); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage(enabled ? "Gapless activado (0 ms)" : "Gapless desactivado");
}

void KairoQtBridge::setDsdPcmForced(bool forced) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->dsd_pcm_forced_ = forced; backend_->engine_.set_dsd_pcm_forced(forced); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage(forced ? "DSD→PCM forzado" : "DSD Automático (Nativo/DoP)");
}

void KairoQtBridge::setReplayGain(const QString& mode) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->replay_gain_mode_ = mode.toStdString(); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage("ReplayGain: " + mode);
}

void KairoQtBridge::setCrossfeed(const QString& mode) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->crossfeed_mode_ = mode.toStdString(); backend_->engine_.set_crossfeed_mode(mode.toStdString()); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage("Crossfeed: " + mode);
}

void KairoQtBridge::setResample(const QString& mode) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->resample_mode_ = mode.toStdString(); backend_->engine_.set_resample_mode(mode.toStdString()); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage("Resampler: " + mode);
}

void KairoQtBridge::setPcmToDsd(const QString& mode) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->pcm_to_dsd_mode_ = mode.toStdString(); backend_->engine_.set_pcm_to_dsd_mode(mode.toStdString()); }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage("PCM→DSD: " + mode);
}

void KairoQtBridge::setSmartRewind(bool enabled) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> lk(backend_->state_mutex_); backend_->smart_rewind_enabled_ = enabled; }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage(enabled ? "Rebobinado inteligente activado" : "Rebobinado inteligente desactivado");
}

void KairoQtBridge::setSleepTimer(int minutes) {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        if (minutes == 0) {
            backend_->sleep_timer_end_ms_ = 0;
            backend_->sleep_timer_end_of_track_ = false;
        } else if (minutes < 0) {
            backend_->sleep_timer_end_ms_ = 0;
            backend_->sleep_timer_end_of_track_ = true;
        } else {
            backend_->sleep_timer_end_of_track_ = false;
            backend_->sleep_timer_end_ms_ = nowEpochMs() + static_cast<int64_t>(minutes) * 60000LL;
        }
    }
    onTick();
    emit toastMessage(minutes == 0 ? "Sleep Timer desactivado" : (minutes < 0 ? "Pausa al terminar la pista" : QStringLiteral("Sleep Timer: %1 min").arg(minutes)));
}

void KairoQtBridge::setEqEnabled(bool enabled) {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->eq_enabled_ = enabled;
        backend_->engine_.set_eq_config(backend_->eq_enabled_, backend_->eq_preamp_db_, backend_->eq_bands_);
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    onTick();
}

void KairoQtBridge::setEqPreamp(double preampDb) {
    if (!backend_) return;
    const double v = std::clamp(preampDb, -15.0, 6.0);
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->eq_preamp_db_ = v;
        backend_->engine_.set_eq_config(backend_->eq_enabled_, backend_->eq_preamp_db_, backend_->eq_bands_);
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
}

void KairoQtBridge::setEqBand(int idx, bool enabled, int type, double freqHz, double gainDb, double q) {
    if (!backend_ || idx < 0 || idx >= 10) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        auto& b = backend_->eq_bands_[static_cast<size_t>(idx)];
        b.enabled = enabled;
        b.type = static_cast<hifi::audio::EqFilterType>(std::clamp(type, 0, 4));
        b.freq_hz = std::clamp(freqHz, 20.0, 20000.0);
        b.gain_db = std::clamp(gainDb, -15.0, 15.0);
        b.q = std::clamp(q, 0.1, 18.0);
        backend_->eq_preset_ = "Personalizado";
        backend_->engine_.set_eq_config(backend_->eq_enabled_, backend_->eq_preamp_db_, backend_->eq_bands_);
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
}

void KairoQtBridge::applyEqPreset(const QString& presetName) {
    if (!backend_) return;
    const std::string target = presetName.toStdString();
    for (const auto& kv : eqPresetsTable()) {
        if (kv.first == target) {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->eq_preset_ = kv.first;
            backend_->eq_preamp_db_ = kv.second.first;
            constexpr double kFreqs[10] = {31.5, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
            for (size_t i = 0; i < 10; ++i) {
                backend_->eq_bands_[i].enabled = true;
                backend_->eq_bands_[i].type = (i == 0) ? hifi::audio::EqFilterType::LOW_SHELF
                                             : (i == 9 ? hifi::audio::EqFilterType::HIGH_SHELF : hifi::audio::EqFilterType::PEAK);
                backend_->eq_bands_[i].freq_hz = kFreqs[i];
                backend_->eq_bands_[i].gain_db = kv.second.second[i];
                backend_->eq_bands_[i].q = 1.414;
            }
            backend_->eq_enabled_ = (target != "Flat (Bit-Perfect)");
            backend_->engine_.set_eq_config(backend_->eq_enabled_, backend_->eq_preamp_db_, backend_->eq_bands_);
            break;
        }
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    onTick();
    emit toastMessage("Preset: " + presetName);
}

void KairoQtBridge::autoHeadroomEq() {
    if (!backend_) return;
    double maxPeak = 0.0;
    for (int f = 0; f < 100; ++f) {
        const double hz = 20.0 * std::pow(1000.0, f / 99.0);
        maxPeak = std::max(maxPeak, eqResponseAt(hz) - eqPreampDb_);
    }
    setEqPreamp(std::min(0.0, -std::ceil((maxPeak + 0.3) * 10.0) / 10.0));
    emit toastMessage(QStringLiteral("Auto-Headroom ajustado a %1 dB").arg(eqPreampDb_, 0, 'f', 1));
}

void KairoQtBridge::importEqText(const QString& rawTxt) {
    if (!backend_ || rawTxt.trimmed().isEmpty()) return;
    double preamp = 0.0;
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands> bands{};
    if (!hifi::native::AutoEqDatabase::parse_parametric_eq_txt(rawTxt.toStdString(), preamp, bands)) {
        emit toastMessage("No se encontraron filtros válidos en el texto");
        return;
    }
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->eq_preamp_db_ = preamp;
        backend_->eq_bands_ = bands;
        backend_->eq_preset_ = "APO / AutoEQ";
        backend_->eq_enabled_ = true;
        backend_->engine_.set_eq_config(true, preamp, bands);
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    onTick();
    emit toastMessage("Perfil ParametricEQ importado");
}

void KairoQtBridge::importEqFile() {
    const std::string path = openNativeEqFileDialog();
    if (path.empty()) return;
    QFile f(qstr(path));
    if (!f.open(QIODevice::ReadOnly | QIODevice::Text)) {
        emit toastMessage("No se pudo abrir el archivo EQ");
        return;
    }
    importEqText(QString::fromUtf8(f.readAll()));
}

void KairoQtBridge::exportEqFile() {
    if (!backend_) return;
    const std::string path = openNativeSaveEqDialog();
    if (path.empty()) return;
    QString out;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        out += QStringLiteral("Preamp: %1 dB\n").arg(backend_->eq_preamp_db_, 0, 'f', 1);
        static const char* kTypes[] = {"PK", "LSC", "HSC", "LP", "HP"};
        for (size_t i = 0; i < backend_->eq_bands_.size(); ++i) {
            const auto& b = backend_->eq_bands_[i];
            int tIdx = std::clamp(static_cast<int>(b.type), 0, 4);
            out += QStringLiteral("Filter %1: %2 %3 Fc %4 Hz Gain %5 dB Q %6\n")
                       .arg(i + 1)
                       .arg(b.enabled ? QStringLiteral("ON") : QStringLiteral("OFF"))
                       .arg(QLatin1String(kTypes[tIdx]))
                       .arg(b.freq_hz, 0, 'f', 1)
                       .arg(b.gain_db, 0, 'f', 1)
                       .arg(b.q, 0, 'f', 2);
        }
    }
    QFile f(qstr(path));
    if (f.open(QIODevice::WriteOnly | QIODevice::Truncate | QIODevice::Text)) {
        f.write(out.toUtf8());
        f.close();
        emit toastMessage("EQ exportado (.txt)");
    } else {
        emit toastMessage("Error al guardar archivo EQ");
    }
}

void KairoQtBridge::setHotkey(const QString& action, const QString& spec) {
    if (!backend_ || action.isEmpty()) return;
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->hotkeys_[action.toStdString()] = spec.toStdString();
        if (backend_->hooks_.on_set_hotkeys) {
            backend_->hooks_.on_set_hotkeys(backend_->hotkeys_);
        }
    }
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage(spec.isEmpty() ? QStringLiteral("Atajo eliminado")
                                     : QStringLiteral("Atajo guardado: %1").arg(spec));
}

void KairoQtBridge::setLanguage(const QString& lang) {
    if (lang.isEmpty() || language_ == lang) return;
    language_ = lang;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("language"), language_);
    emit uiPrefsChanged();
    emit toastMessage(QStringLiteral("Idioma actualizado"));
}

void KairoQtBridge::setDynamicAccent(bool enabled) {
    if (dynamicAccent_ == enabled) return;
    dynamicAccent_ = enabled;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("dynamicAccent"), dynamicAccent_);
    emit uiPrefsChanged();
    emit toastMessage(dynamicAccent_ ? QStringLiteral("Acento dinámico activado")
                                     : QStringLiteral("Acento clásico Crimson"));
}

void KairoQtBridge::setLyricsStyle(const QString& style) {
    const QString norm = (style == QStringLiteral("basic")) ? QStringLiteral("basic") : QStringLiteral("dynamic");
    if (lyricsStyle_ == norm) return;
    lyricsStyle_ = norm;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("lyricsStyle"), lyricsStyle_);
    emit uiPrefsChanged();
    emit toastMessage(norm == QStringLiteral("basic") ? QStringLiteral("Letras: Estilo Básico")
                                                      : QStringLiteral("Letras: Estilo Dinámico"));
}

void KairoQtBridge::setShowObi(bool enabled) {
    if (showObi_ == enabled) return;
    showObi_ = enabled;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("showObi"), showObi_);
    emit uiPrefsChanged();
    emit toastMessage(showObi_ ? QStringLiteral("Bandas Obi vintage activadas")
                               : QStringLiteral("Bandas Obi ocultadas"));
}

void KairoQtBridge::setSongsGridMode(bool enabled) {
    if (songsGridMode_ == enabled) return;
    songsGridMode_ = enabled;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("songsGridMode"), songsGridMode_);
    emit uiPrefsChanged();
}

void KairoQtBridge::loadDemoLyricsForBench(std::vector<hifi::native::LyricLineItem> rawLines, double posSec, double durSec) {
    cachedLyrics_ = std::move(rawLines);
    lyricsSynced_ = true;
    lyricsLoading_ = false;
    positionSec_ = posSec;
    livePositionSec_ = posSec;
    durationSec_ = durSec;
    lyricsModel_->setTimeline(buildLyricsTimeline(cachedLyrics_, true, static_cast<int64_t>(durSec * 1000.0)));
    liveLyricPosMs_ = posSec * 1000.0 + 140.0;
    lyricAnchorPosMs_ = posSec * 1000.0;
    lyricAnchorClock_.restart();
    isPlaying_ = true;
    lyricClockRunning_ = true;
    lyricsAnimActive_ = true;
    activeLyricIndex_ = -1;
    updateActiveLyric(posSec);
    emit progressChanged();
    emit livePositionChanged();
    emit lyricsChanged();
    emit liveLyricPosChanged();
    emit stateChanged();
    updateLyricTimerState();
}

void KairoQtBridge::startBenchPlaybackAt(double posSec) {
    const double clamped = std::clamp(posSec, 0.0, durationSec_ > 0.0 ? durationSec_ : 1e9);
    positionSec_ = clamped;
    livePositionSec_ = clamped;
    lyricAnchorPosMs_ = clamped * 1000.0;
    lyricAnchorClock_.restart();
    isPlaying_ = true;
    lyricsAnimActive_ = true;
    lyricClockRunning_ = true;
    activeLyricIndex_ = -1;
    updateActiveLyric(clamped);
    emit progressChanged();
    emit livePositionChanged();
    emit lyricsChanged();
    emit liveLyricPosChanged();
    emit stateChanged();
}

QVariantList KairoQtBridge::eqPresetNames() const {
    QVariantList out;
    for (const auto& kv : eqPresetsTable()) out.append(qstr(kv.first));
    return out;
}

double KairoQtBridge::eqResponseAt(double freqHz) const {
    // Analytic magnitude sum matching RBJ cookbook biquads at fs = 48000 Hz
    constexpr double kPi = 3.14159265358979323846;
    constexpr double fs = 48000.0;
    const double w = 2.0 * kPi * freqHz / fs;
    const double cw = std::cos(w);
    const double sw = std::sin(w);
    double totalDb = eqPreampDb_;

    for (const auto& bv : eqBands_) {
        const QVariantMap m = bv.toMap();
        if (!m.value("enabled", true).toBool()) continue;
        const int type = m.value("type", 0).toInt();
        const double f0 = std::clamp(m.value("freqHz", 1000.0).toDouble(), 20.0, 20000.0);
        const double gain = m.value("gainDb", 0.0).toDouble();
        const double q = std::max(0.1, m.value("q", 1.414).toDouble());
        if ((type == 0 || type == 1 || type == 2) && std::abs(gain) < 0.01) continue;

        const double A = std::pow(10.0, gain / 40.0);
        const double w0 = 2.0 * kPi * f0 / fs;
        const double cos0 = std::cos(w0);
        const double sin0 = std::sin(w0);
        const double alpha = sin0 / (2.0 * q);
        double b0 = 1, b1 = 0, b2 = 0, a0 = 1, a1 = 0, a2 = 0;

        if (type == 0) { // PEAK
            b0 = 1 + alpha * A; b1 = -2 * cos0; b2 = 1 - alpha * A;
            a0 = 1 + alpha / A; a1 = -2 * cos0; a2 = 1 - alpha / A;
        } else if (type == 1) { // LOW_SHELF
            const double sq = 2.0 * std::sqrt(A) * alpha;
            b0 = A * ((A + 1) - (A - 1) * cos0 + sq); b1 = 2 * A * ((A - 1) - (A + 1) * cos0); b2 = A * ((A + 1) - (A - 1) * cos0 - sq);
            a0 = (A + 1) + (A - 1) * cos0 + sq;       a1 = -2 * ((A - 1) + (A + 1) * cos0);     a2 = (A + 1) + (A - 1) * cos0 - sq;
        } else if (type == 2) { // HIGH_SHELF
            const double sq = 2.0 * std::sqrt(A) * alpha;
            b0 = A * ((A + 1) + (A - 1) * cos0 + sq); b1 = -2 * A * ((A - 1) + (A + 1) * cos0); b2 = A * ((A + 1) + (A - 1) * cos0 - sq);
            a0 = (A + 1) - (A - 1) * cos0 + sq;       a1 = 2 * ((A - 1) - (A + 1) * cos0);      a2 = (A + 1) - (A - 1) * cos0 - sq;
        } else if (type == 3) { // LOW_PASS
            b0 = (1 - cos0) / 2; b1 = 1 - cos0; b2 = (1 - cos0) / 2;
            a0 = 1 + alpha;      a1 = -2 * cos0; a2 = 1 - alpha;
        } else { // HIGH_PASS
            b0 = (1 + cos0) / 2; b1 = -(1 + cos0); b2 = (1 + cos0) / 2;
            a0 = 1 + alpha;      a1 = -2 * cos0;   a2 = 1 - alpha;
        }

        const double numR = b0 + b1 * cw + b2 * (2 * cw * cw - 1);
        const double numI = -b1 * sw - b2 * (2 * cw * sw);
        const double denR = a0 + a1 * cw + a2 * (2 * cw * cw - 1);
        const double denI = -a1 * sw - a2 * (2 * cw * sw);
        const double mag2 = (numR * numR + numI * numI) / std::max(1e-18, denR * denR + denI * denI);
        totalDb += 10.0 * std::log10(std::max(1e-12, mag2));
    }
    return totalDb;
}

void KairoQtBridge::searchAutoEqAsync(const QString& query) {
    if (!backend_) return;
    const std::string q = query.toStdString();
    std::thread([this, q]() {
        auto httpGet = [](const std::string& url, std::string& body) -> bool {
            std::vector<uint8_t> resp;
            int stc = 0;
            if (hifi::native::AppBackend::winhttp_request("GET", url, "", "", resp, stc, 6000) && stc == 200) {
                body.assign(resp.begin(), resp.end());
                return true;
            }
            return false;
        };
        auto j = backend_->autoeq_db_.search(q, httpGet, 30);
        QVariantList list = jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, list]() { emit autoEqResultsReady(list); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::applyAutoEqAsync(const QString& id, const QString& rawUrl, const QString& name) {
    if (!backend_) return;
    const std::string sid = id.toStdString();
    const std::string surl = rawUrl.toStdString();
    const std::string sname = name.toStdString();
    std::thread([this, sid, surl, sname]() {
        auto httpGet = [](const std::string& url, std::string& body) -> bool {
            std::vector<uint8_t> resp;
            int stc = 0;
            if (hifi::native::AppBackend::winhttp_request("GET", url, "", "", resp, stc, 6000) && stc == 200) {
                body.assign(resp.begin(), resp.end());
                return true;
            }
            return false;
        };
        hifi::native::AutoEqProfile prof;
        const bool ok = backend_->autoeq_db_.resolve_profile(sid, surl, httpGet, prof);
        if (ok) {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            backend_->eq_enabled_ = true;
            backend_->eq_preamp_db_ = prof.preampDb;
            backend_->eq_bands_ = prof.bands;
            backend_->eq_preset_ = prof.name.empty() ? sname : prof.name;
            backend_->engine_.set_eq_config(true, prof.preampDb, prof.bands);
        }
        backend_->save_integrations_config();
        QMetaObject::invokeMethod(this, [this, ok, sname]() {
            refreshPrefsAndEq();
            onTick();
            emit toastMessage(ok ? ("AutoEQ aplicado: " + qstr(sname)) : "No se pudo descargar perfil AutoEQ");
        }, Qt::QueuedConnection);
    }).detach();
}

// ── Integrations ──────────────────────────────────────────────────────

void KairoQtBridge::setDiscordConfig(bool enabled, const QString& clientId) {
    if (!backend_) return;
    backend_->discord_rpc_.set_config(clientId.trimmed().toStdString(), enabled);
    backend_->save_integrations_config();
    refreshPrefsAndEq();
    emit toastMessage(enabled ? "Discord Rich Presence activado" : "Discord Rich Presence desactivado");
}

void KairoQtBridge::setLastfmEnabled(bool enabled) {
    if (!backend_) return;
    const auto st = backend_->lastfm_.status_json();
    const auto sv = backend_->lastfm_.save_json();
    backend_->lastfm_.configure(enabled, sv.value("apiKey", std::string()), sv.value("apiSecret", std::string()),
                                st.value("username", std::string()), sv.value("sessionKey", std::string()));
    backend_->save_integrations_config();
    refreshPrefsAndEq();
}

void KairoQtBridge::loginLastfmAsync(const QString& apiKey, const QString& secret, const QString& user, const QString& pass) {
    if (!backend_) return;
    const std::string k = apiKey.toStdString(), s = secret.toStdString(), u = user.toStdString(), p = pass.toStdString();
    std::thread([this, k, s, u, p]() {
        auto postFn = [](const std::string& url, const std::string& form, std::string& outResp) -> bool {
            std::vector<uint8_t> resp; int stc = 0;
            bool ok = hifi::native::AppBackend::winhttp_request("POST", url, form, "application/x-www-form-urlencoded", resp, stc, 6000);
            outResp.assign(resp.begin(), resp.end());
            return ok && stc == 200;
        };
        std::string err;
        const bool ok = backend_->lastfm_.authenticate(k, s, u, p, postFn, err);
        if (ok) backend_->save_integrations_config();
        QMetaObject::invokeMethod(this, [this, ok, err]() {
            refreshPrefsAndEq();
            emit toastMessage(ok ? "Last.fm conectado" : ("Error Last.fm: " + qstr(err)));
        }, Qt::QueuedConnection);
    }).detach();
}

// ── Lyrics / LRCLIB ───────────────────────────────────────────────────

void KairoQtBridge::triggerRealLyricsForBench(const QString& trackId) {
    if (!backend_ || trackId.isEmpty()) return;
    auto all = backend_->library_.get_tracks_snapshot();
    for (const auto& t : all) {
        if (qstr(t.id) == trackId) {
            benchHoldTrack_ = true;
            currentTrackId_ = trackId;
            title_ = qstr(t.title);
            artist_ = qstr(t.artist);
            album_ = qstr(t.album);
            qualityBadge_ = badgeTextFor(t);
            const double durSec = t.durationMs > 0 ? (t.durationMs / 1000.0) : 224.0;
            durationSec_ = durSec;
            positionSec_ = 4.0;
            QImage art = artCache_->getArt(trackId);
            currentHasArt_ = !art.isNull();
            KairoArtCache::extractAccentColors(art, accent1_, accent2_, vibrantAccent_, &artworkLuminance_);
            emit uiPrefsChanged();
            emit trackChanged();
            emit progressChanged();
            backend_->load_lyrics_async(t, t.title, t.artist, durSec, t.id);
            break;
        }
    }
}

void KairoQtBridge::adjustLyricOffset(double deltaSec) {
    if (std::abs(deltaSec) < 0.001) lyricOffsetSec_ = 0.0;
    else lyricOffsetSec_ = std::clamp(lyricOffsetSec_ + deltaSec, -10.0, 10.0);
    if (!currentTrackId_.isEmpty()) {
        QSettings s(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"));
        const QString key = QStringLiteral("lyricOffset/") + currentTrackId_;
        if (std::abs(lyricOffsetSec_) < 0.001) s.remove(key);
        else s.setValue(key, lyricOffsetSec_);
    }
    emit lyricsChanged();
    updateActiveLyric(positionSec_);
}

void KairoQtBridge::searchLrclibAsync(const QString& title, const QString& artist) {
    if (!backend_) return;
    const std::string t = title.toStdString(), a = artist.toStdString();
    std::thread([this, t, a]() {
        auto j = backend_->search_lrclib(t, a);
        QVariantList list;
        if (j.is_object() && j.contains("results")) list = jsonArrayToVariantList(j["results"]);
        else if (j.is_array()) list = jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, list]() { emit lrclibResultsReady(list); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::selectLrclibCandidate(const QString& syncedLyrics, const QString& plainLyrics) {
    if (!backend_) return;
    std::vector<hifi::native::LyricLineItem> lines;
    bool synced = false;
    const std::string sy = syncedLyrics.toStdString();
    const std::string pl = plainLyrics.toStdString();
    if (!sy.empty() && backend_->parse_lrc(sy, lines)) {
        synced = true;
    } else if (!pl.empty()) {
        std::istringstream iss(pl);
        std::string ln;
        int64_t idx = 0;
        while (std::getline(iss, ln)) {
            if (!ln.empty()) lines.push_back({idx++, ln});
        }
    }
    {
        std::lock_guard<std::mutex> lk(backend_->state_mutex_);
        backend_->lyrics_lines_ = lines;
        backend_->lyrics_synced_ = synced;
        backend_->lyrics_source_ = "LRCLIB";
    }
    lastLyricsCount_ = lines.size();
    lastLyricsSource_ = "LRCLIB";
    cachedLyrics_ = lines;
    lyricsSynced_ = synced;
    lyricsModel_->setTimeline(buildLyricsTimeline(cachedLyrics_, synced, static_cast<int64_t>(durationSec_ * 1000.0)));
    activeLyricIndex_ = -1;
    emit lyricsChanged();
    updateActiveLyric(positionSec_);
    updateLyricTimerState();
    emit toastMessage("Letra actualizada desde LRCLIB");
}

// ── KAIRO Connect LAN ─────────────────────────────────────────────────

void KairoQtBridge::regeneratePin() {
    if (!backend_) return;
    std::mt19937 rng(static_cast<uint32_t>(nowEpochMs()));
    const std::string pin = std::to_string(100000 + (rng() % 900000));
    { std::lock_guard<std::mutex> ck(backend_->connect_mutex_); backend_->connect_pin_ = pin; }
    backend_->save_integrations_config();
    refreshConnectState();
    emit toastMessage("Nuevo PIN generado: " + qstr(pin));
}

void KairoQtBridge::revokeTrustedDevice(const QString& deviceId) {
    if (!backend_) return;
    { std::lock_guard<std::mutex> ck(backend_->connect_mutex_); backend_->trusted_incoming_.erase(deviceId.toStdString()); }
    backend_->save_integrations_config();
    refreshConnectState();
}

void KairoQtBridge::selectLocalDevice() {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
        backend_->controlling_remote_ = false;
        backend_->remote_snapshot_ = nullptr;
        backend_->remote_art_bytes_.clear();
    }
    refreshConnectState();
    emit toastMessage("Reproduciendo en esta PC");
}

void KairoQtBridge::connectPeer(const QString& deviceId) {
    if (!backend_) return;
    const std::string dev = deviceId.toStdString();
    std::thread([this, dev]() {
        bool found = false;
        hifi::native::ConnectPeerInfo peer{};
        {
            std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
            auto it = backend_->peers_.find(dev);
            if (it != backend_->peers_.end()) {
                backend_->active_remote_ = it->second;
                backend_->controlling_remote_ = true;
                peer = it->second;
                found = true;
            }
        }
        bool reqPair = false;
        if (found) {
            backend_->poll_remote_peer();
            std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
            if (backend_->remote_snapshot_.is_object() && backend_->remote_snapshot_.value("requiresPairing", false)) {
                reqPair = true;
                backend_->controlling_remote_ = false;
            }
        }
        QMetaObject::invokeMethod(this, [this, found, reqPair, peer]() {
            refreshConnectState();
            if (!found) emit toastMessage("Dispositivo sin conexión en la red");
            else if (reqPair) emit pairingRequired(qstr(peer.deviceId), qstr(peer.deviceName));
            else emit toastMessage("Conectado a " + qstr(peer.deviceName));
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::pairPeerWithPin(const QString& deviceId, const QString& pin) {
    if (!backend_) return;
    const std::string dev = deviceId.toStdString(), p = pin.toStdString();
    std::thread([this, dev, p]() {
        hifi::native::ConnectPeerInfo peer{};
        bool found = false;
        {
            std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
            auto it = backend_->peers_.find(dev);
            if (it != backend_->peers_.end()) { peer = it->second; found = true; }
        }
        bool ok = false;
        if (found) {
            nlohmann::json body = {{"deviceId", backend_->local_device_id_}, {"deviceName", backend_->local_device_name_}, {"pin", p}};
            std::vector<uint8_t> resp; int stc = 0;
            std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) + "/api/connect/pair";
            if (hifi::native::AppBackend::winhttp_request("POST", url, body.dump(), "application/json", resp, stc, 3500) && stc == 200) {
                try {
                    auto rj = nlohmann::json::parse(resp.begin(), resp.end());
                    std::string tok = rj.value("token", std::string());
                    if (!tok.empty()) {
                        std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
                        backend_->saved_peer_tokens_[peer.deviceId] = tok;
                        backend_->saved_peers_[peer.deviceId] = {peer.deviceId, peer.deviceName, peer.platform, peer.ip, peer.port, peer.dacName};
                        backend_->active_remote_ = peer;
                        backend_->controlling_remote_ = true;
                        ok = true;
                    }
                } catch (...) {}
            }
        }
        if (ok) backend_->save_integrations_config();
        QMetaObject::invokeMethod(this, [this, ok]() {
            refreshConnectState();
            emit toastMessage(ok ? "Dispositivo emparejado" : "PIN incorrecto o sin respuesta");
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::connectManualIp(const QString& ip) {
    if (!backend_ || ip.trimmed().isEmpty()) return;
    const std::string sip = ip.trimmed().toStdString();
    std::thread([this, sip]() {
        std::vector<uint8_t> resp; int stc = 0;
        std::string url = "http://" + sip + ":" + std::to_string(hifi::native::AppBackend::kHttpPort) + "/api/state";
        bool ok = false; bool reqPair = false;
        std::string id, name;
        if (hifi::native::AppBackend::winhttp_request("GET", url, "", "", resp, stc, 2500) && stc == 200) {
            try {
                auto snap = nlohmann::json::parse(resp.begin(), resp.end());
                hifi::native::ConnectPeerInfo p;
                p.deviceId = snap.value("deviceId", sip);
                p.deviceName = snap.value("deviceName", std::string("Android"));
                p.platform = snap.value("platform", std::string("ANDROID"));
                p.ip = sip; p.port = hifi::native::AppBackend::kHttpPort;
                p.lastSeenMs = nowEpochMs() + 120000;
                reqPair = snap.value("requiresPairing", false);
                id = p.deviceId; name = p.deviceName;
                std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
                backend_->peers_[p.deviceId] = p;
                if (!reqPair) {
                    backend_->active_remote_ = p;
                    backend_->controlling_remote_ = true;
                }
                ok = true;
            } catch (...) {}
        }
        QMetaObject::invokeMethod(this, [this, ok, reqPair, id, name]() {
            refreshConnectState();
            if (!ok) emit toastMessage("No respondió ningún KAIRO Player en esa IP");
            else if (reqPair) emit pairingRequired(qstr(id), qstr(name));
            else emit toastMessage("Conectado a " + qstr(name));
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::savePeer(const QString& deviceId) {
    if (!backend_) return;
    {
        std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
        auto it = backend_->peers_.find(deviceId.toStdString());
        if (it != backend_->peers_.end()) {
            const auto& p = it->second;
            backend_->saved_peers_[p.deviceId] = {p.deviceId, p.deviceName, p.platform, p.ip, p.port, p.dacName};
        }
    }
    backend_->save_integrations_config();
    refreshConnectState();
}

void KairoQtBridge::forgetPeer(const QString& deviceId) {
    if (!backend_) return;
    const std::string dev = deviceId.toStdString();
    {
        std::lock_guard<std::mutex> ck(backend_->connect_mutex_);
        backend_->saved_peers_.erase(dev);
        backend_->saved_peer_tokens_.erase(dev);
        backend_->trusted_incoming_.erase(dev);
        if (backend_->controlling_remote_ && backend_->active_remote_.deviceId == dev) {
            backend_->controlling_remote_ = false;
            backend_->remote_snapshot_ = nullptr;
        }
    }
    backend_->save_integrations_config();
    refreshConnectState();
}

void KairoQtBridge::handoffPush() {
    if (!backend_) return;
    std::thread([this]() {
        std::string msg;
        const bool ok = backend_->handoff_push_to_peer(msg);
        QMetaObject::invokeMethod(this, [this, ok, msg]() {
            emit toastMessage(msg.empty() ? (ok ? "Handoff enviado" : "No hay dispositivo activo") : qstr(msg));
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::handoffPull() {
    if (!backend_) return;
    std::thread([this]() {
        std::string msg;
        const bool ok = backend_->handoff_pull_from_peer(msg);
        QMetaObject::invokeMethod(this, [this, ok, msg]() {
            emit toastMessage(msg.empty() ? (ok ? "Continuando en PC" : "No se pudo hacer handoff") : qstr(msg));
            onTick();
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::syncCollectionsWithPeer() {
    if (!backend_) return;
    std::thread([this]() {
        int merged = 0;
        const bool ok = backend_->sync_collections_with_peer(merged);
        QMetaObject::invokeMethod(this, [this, ok, merged]() {
            rebuildLibraryGroups();
            emit toastMessage(ok ? QStringLiteral("Sincronizado (%1 cambios)").arg(merged) : "No se pudo sincronizar");
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::closeRemoteLibrary() {
    browsedPeerId_.clear();
    browsedPeerName_.clear();
    remoteLibrary_.clear();
    remoteLibraryLoading_ = false;
    emit remoteLibraryChanged();
}

void KairoQtBridge::browsePeerLibrary(const QString& deviceId, const QString& query) {
    if (!backend_ || deviceId.trimmed().isEmpty()) return;
    const std::string dev = deviceId.trimmed().toStdString();
    const std::string qEnc = QUrl::toPercentEncoding(query.trimmed()).toStdString();

    hifi::native::ConnectPeerInfo peer{};
    if (!backend_->resolve_connect_peer(dev, peer)) {
        emit toastMessage("Dispositivo no disponible en tu red");
        return;
    }

    browsedPeerId_ = qstr(peer.deviceId);
    browsedPeerName_ = qstr(peer.deviceName);
    remoteLibraryLoading_ = true;
    emit remoteLibraryChanged();

    std::thread([this, peer, qEnc]() {
        std::vector<uint8_t> resp;
        int stc = 0;
        const std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) +
                                "/api/library?q=" + qEnc + "&limit=500";
        QVariantList out;
        bool ok = false;
        if (hifi::native::AppBackend::winhttp_request(
                "GET", url, "", "", resp, stc, 4500, backend_->peer_auth_header(peer.deviceId)) && stc == 200) {
            nlohmann::json parsed = nlohmann::json::parse(resp.begin(), resp.end(), nullptr, false);
            nlohmann::json arr = nlohmann::json::array();
            if (parsed.is_array()) arr = std::move(parsed);
            else if (parsed.is_object() && parsed.contains("items") && parsed["items"].is_array()) arr = std::move(parsed["items"]);

            std::unordered_set<std::string> localKeys;
            for (const auto& lt : backend_->library_.get_tracks_snapshot()) {
                localKeys.insert(toLowerUtf8(lt.title) + "|" + toLowerUtf8(lt.artist));
            }
            for (const auto& item : arr) {
                if (!item.is_object()) continue;
                QVariantMap m;
                const std::string t = item.value("title", std::string());
                const std::string a = item.value("artist", std::string());
                m["id"] = qstr(item.value("id", std::string()));
                m["title"] = qstr(t);
                m["artist"] = qstr(a);
                m["album"] = qstr(item.value("album", std::string()));
                m["extension"] = qstr(item.value("extension", std::string()));
                m["fileName"] = qstr(item.value("fileName", std::string()));
                m["qualityBadge"] = qstr(item.value("qualityBadge", item.value("quality", std::string())));
                m["alreadyLocal"] = (localKeys.count(toLowerUtf8(t) + "|" + toLowerUtf8(a)) > 0);
                out.append(m);
            }
            ok = true;
        }
        QMetaObject::invokeMethod(this, [this, peer, out, ok]() {
            if (browsedPeerId_ == qstr(peer.deviceId)) {
                remoteLibrary_ = out;
                remoteLibraryLoading_ = false;
                emit remoteLibraryChanged();
            }
            if (!ok) emit toastMessage("No se pudo leer la biblioteca de " + qstr(peer.deviceName));
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::streamRemoteTrackLocally(const QString& peerId, const QString& trackId,
                                             const QString& title, const QString& artist,
                                             const QString& album, const QString& extension) {
    if (!backend_ || trackId.isEmpty()) return;
    hifi::native::ConnectPeerInfo peer{};
    if (!backend_->resolve_connect_peer(peerId.toStdString(), peer)) {
        emit toastMessage("Dispositivo no disponible");
        return;
    }
    remoteStreamingTrackId_ = trackId;
    emit remoteLibraryChanged();
    emit toastMessage("Streaming Lossless: " + title + "...");

    const std::string tid = trackId.toStdString();
    const std::string ttl = title.toStdString();
    const std::string art = artist.toStdString();
    const std::string alb = album.toStdString();
    const std::string ext = extension.toStdString();

    std::thread([this, peer, tid, ttl, art, alb, ext]() {
        const bool ok = backend_->play_from_remote_stream(peer, tid, ttl, art, alb, 0, ext);
        QMetaObject::invokeMethod(this, [this, ok, ttl, peer]() {
            remoteStreamingTrackId_.clear();
            emit remoteLibraryChanged();
            emit toastMessage(ok ? ("Streaming en PC: " + qstr(ttl)) : ("Error transmitiendo desde " + qstr(peer.deviceName)));
            onTick();
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::downloadRemoteTrack(const QString& peerId, const QString& trackId,
                                        const QString& title, const QString& artist,
                                        const QString& extension, const QString& fileName) {
    if (!backend_ || trackId.isEmpty()) return;
    hifi::native::ConnectPeerInfo peer{};
    if (!backend_->resolve_connect_peer(peerId.toStdString(), peer)) {
        emit toastMessage("Dispositivo no disponible");
        return;
    }
    remoteDownloadStates_[trackId] = QStringLiteral("downloading");
    emit remoteLibraryChanged();

    const std::string tid = trackId.toStdString();
    const std::string ttl = title.toStdString();
    const std::string art = artist.toStdString();
    const std::string ext = extension.toStdString();
    const std::string fn  = fileName.toStdString();

    std::thread([this, peer, tid, ttl, art, ext, fn, trackId, title]() {
        std::string outPath;
        hifi::native::TrackRecord outTrack;
        const bool ok = backend_->download_remote_track(peer, tid, ttl, art, ext, fn, outPath, outTrack);
        if (ok) {
            backend_->library_version_.fetch_add(1, std::memory_order_release);
        }
        QMetaObject::invokeMethod(this, [this, ok, trackId, title]() {
            remoteDownloadStates_[trackId] = ok ? QStringLiteral("done") : QStringLiteral("error");
            if (ok) {
                for (int i = 0; i < remoteLibrary_.size(); ++i) {
                    QVariantMap m = remoteLibrary_[i].toMap();
                    if (m.value("id").toString() == trackId) {
                        m["alreadyLocal"] = true;
                        remoteLibrary_[i] = m;
                        break;
                    }
                }
                rebuildLibraryGroups();
                rebuildTrackModel();
            }
            emit remoteLibraryChanged();
            emit toastMessage(ok ? ("Descargada: " + title) : ("Error al descargar: " + title));
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::bulkDownloadMissingRemoteTracks() {
    if (!backend_ || bulkSyncActive_ || browsedPeerId_.isEmpty()) return;
    hifi::native::ConnectPeerInfo peer{};
    if (!backend_->resolve_connect_peer(browsedPeerId_.toStdString(), peer)) {
        emit toastMessage("Dispositivo no disponible");
        return;
    }

    QVariantList missing;
    for (const auto& v : remoteLibrary_) {
        const QVariantMap m = v.toMap();
        if (!m.value("alreadyLocal").toBool()) missing.append(m);
    }
    if (missing.isEmpty()) {
        emit toastMessage("Ya tienes todas estas canciones en tu PC");
        return;
    }

    bulkCancel_.store(false);
    bulkSyncActive_ = true;
    bulkSyncStatus_ = QStringLiteral("Preparando %1 descargas...").arg(missing.size());
    emit remoteLibraryChanged();

    std::thread([this, peer, missing]() {
        int done = 0;
        int failed = 0;
        const int total = missing.size();
        for (int i = 0; i < total; ++i) {
            if (bulkCancel_.load()) break;
            const QVariantMap m = missing[i].toMap();
            const QString tid = m.value("id").toString();
            const QString ttl = m.value("title").toString();
            const QString art = m.value("artist").toString();
            const QString ext = m.value("extension").toString();
            const QString fn  = m.value("fileName").toString();

            QMetaObject::invokeMethod(this, [this, i, total, ttl, tid]() {
                bulkSyncStatus_ = QStringLiteral("Descargando %1/%2: %3").arg(i + 1).arg(total).arg(ttl);
                remoteDownloadStates_[tid] = QStringLiteral("downloading");
                emit remoteLibraryChanged();
            }, Qt::QueuedConnection);

            std::string outPath;
            hifi::native::TrackRecord outTrack;
            const bool ok = backend_->download_remote_track(
                peer, tid.toStdString(), ttl.toStdString(), art.toStdString(),
                ext.toStdString(), fn.toStdString(), outPath, outTrack);
            if (ok) ++done;
            else ++failed;

            QMetaObject::invokeMethod(this, [this, ok, tid]() {
                remoteDownloadStates_[tid] = ok ? QStringLiteral("done") : QStringLiteral("error");
                if (ok) {
                    for (int r = 0; r < remoteLibrary_.size(); ++r) {
                        QVariantMap rm = remoteLibrary_[r].toMap();
                        if (rm.value("id").toString() == tid) {
                            rm["alreadyLocal"] = true;
                            remoteLibrary_[r] = rm;
                            break;
                        }
                    }
                }
                emit remoteLibraryChanged();
            }, Qt::QueuedConnection);
        }
        if (done > 0) backend_->library_version_.fetch_add(1, std::memory_order_release);
        const bool cancelled = bulkCancel_.load();
        QMetaObject::invokeMethod(this, [this, done, failed, cancelled]() {
            bulkSyncActive_ = false;
            bulkSyncStatus_ = cancelled
                ? QStringLiteral("Cancelado (%1 descargadas)").arg(done)
                : QStringLiteral("Completado: %1 descargadas%2").arg(done).arg(failed > 0 ? QStringLiteral(" · %1 fallos").arg(failed) : QString());
            if (done > 0) {
                rebuildLibraryGroups();
                rebuildTrackModel();
            }
            emit remoteLibraryChanged();
            emit toastMessage(bulkSyncStatus_);
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::cancelBulkDownload() {
    bulkCancel_.store(true);
    bulkSyncStatus_ = QStringLiteral("Cancelando...");
    emit remoteLibraryChanged();
}

// ── Auto-Updater (GitHub Releases) ────────────────────────────────────

QString KairoQtBridge::appVersion() const {
    return qstr(hifi::native::AppBackend::kAppVersion);
}

void KairoQtBridge::syncUpdateState() {
    if (!backend_) return;
    const auto j = backend_->build_update_status_json();
    QVariantMap next;
    next["checking"] = j.value("checking", false);
    next["downloading"] = j.value("downloading", false);
    next["hasUpdate"] = j.value("hasUpdate", false);
    next["currentVersion"] = qstr(j.value("currentVersion", std::string(hifi::native::AppBackend::kAppVersion)));
    next["latestVersion"] = qstr(j.value("latestVersion", std::string()));
    next["assetName"] = qstr(j.value("assetName", std::string()));
    next["assetSizeBytes"] = QVariant::fromValue(static_cast<qlonglong>(j.value("assetSizeBytes", static_cast<int64_t>(0))));
    next["downloadedBytes"] = QVariant::fromValue(static_cast<qlonglong>(j.value("downloadedBytes", static_cast<int64_t>(0))));
    next["releasePageUrl"] = qstr(j.value("releasePageUrl", std::string()));
    next["statusMessage"] = qstr(j.value("statusMessage", std::string("Sin comprobar")));
    next["error"] = qstr(j.value("error", std::string()));

    if (updateState_.value("checking") != next.value("checking") ||
        updateState_.value("downloading") != next.value("downloading") ||
        updateState_.value("hasUpdate") != next.value("hasUpdate") ||
        updateState_.value("downloadedBytes") != next.value("downloadedBytes") ||
        updateState_.value("statusMessage") != next.value("statusMessage") ||
        updateState_.value("error") != next.value("error") ||
        updateState_.value("latestVersion") != next.value("latestVersion")) {
        updateState_ = std::move(next);
        emit updateChanged();
    }
}

void KairoQtBridge::checkForUpdates() {
    if (!backend_) return;
    backend_->start_update_check();
    syncUpdateState();
}

void KairoQtBridge::downloadAndInstallUpdate() {
    if (!backend_) return;
    backend_->start_update_install();
    syncUpdateState();
}

// ── Repositories ──────────────────────────────────────────────────────

void KairoQtBridge::searchArchiveLosslessAsync(const QString& query) {
    if (!backend_) return;
    const std::string q = query.toStdString();
    std::thread([this, q]() {
        auto j = backend_->search_archive_lossless(q);
        QVariantList out = j.is_object() && j.contains("items") ? jsonArrayToVariantList(j["items"]) : jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, out]() { emit repoResultsReady(out); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::fetchCustomRepoAsync(const QString& url) {
    if (!backend_) return;
    const std::string u = url.toStdString();
    std::thread([this, u]() {
        auto j = backend_->fetch_custom_repo(u);
        QVariantList out = j.is_object() && j.contains("items") ? jsonArrayToVariantList(j["items"]) : jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, out]() { emit repoResultsReady(out); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::fetchSubsonicAsync(const QString& url, const QString& user, const QString& pass, const QString& query) {
    if (!backend_) return;
    const std::string u = url.toStdString(), usr = user.toStdString(), pw = pass.toStdString(), q = query.toStdString();
    std::thread([this, u, usr, pw, q]() {
        auto j = backend_->fetch_subsonic_repo(u, usr, pw, q);
        QVariantList out = j.is_object() && j.contains("items") ? jsonArrayToVariantList(j["items"]) : jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, out]() { emit repoResultsReady(out); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::fetchWebdavAsync(const QString& url, const QString& user, const QString& pass) {
    if (!backend_) return;
    const std::string u = url.toStdString(), usr = user.toStdString(), pw = pass.toStdString();
    std::thread([this, u, usr, pw]() {
        auto j = backend_->fetch_webdav_repo(u, usr, pw);
        QVariantList out = j.is_object() && j.contains("items") ? jsonArrayToVariantList(j["items"]) : jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, out]() { emit repoResultsReady(out); }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::downloadRepoTrackAsync(const QString& url, const QString& fileName, const QString& authHeader) {
    if (!backend_) return;
    const std::string u = url.toStdString(), fn = fileName.toStdString(), auth = authHeader.toStdString();
    std::thread([this, u, fn, auth]() {
        std::string outPath;
        const bool ok = backend_->download_repo_track(u, fn, outPath, auth);
        if (ok) {
            backend_->library_version_.fetch_add(1, std::memory_order_release);
        }
        QMetaObject::invokeMethod(this, [this, ok, fn]() {
            emit toastMessage(ok ? ("Descargado: " + qstr(fn)) : "Error al descargar pista");
        }, Qt::QueuedConnection);
    }).detach();
}

QString KairoQtBridge::formatTime(double seconds) {
    int total = std::max(0, static_cast<int>(std::floor(seconds)));
    return QStringLiteral("%1:%2").arg(total / 60, 2, 10, QLatin1Char('0')).arg(total % 60, 2, 10, QLatin1Char('0'));
}

// ── Design Studio & OKLCH Color System ───────────────────────────────

QVariantMap KairoQtBridge::tonalPalette() const {
    const QColor seed = dynamicAccent_
        ? vibrantAccent_
        : QColor::fromString(designConfig_.value(QStringLiteral("accentHex"), QStringLiteral("#F26B3A")).toString());
    const QString arch = designConfig_.value(QStringLiteral("styleArchitecture"), QStringLiteral("kairo_expressive")).toString();
    const QString theme = designConfig_.value(QStringLiteral("surfaceTheme"), QStringLiteral("obsidian")).toString();
    const QString border = designConfig_.value(QStringLiteral("borderStrength"), QStringLiteral("subtle")).toString();
    const QString gLevel = designConfig_.value(QStringLiteral("glassLevel"), QStringLiteral("frosted")).toString();
    return buildTonalPalette(seed, arch, theme, border, gLevel, dynamicAccent_).toVariantMap();
}

QColor KairoQtBridge::effectiveAccent() const {
    return tonalPalette().value(QStringLiteral("primary")).value<QColor>();
}

QColor KairoQtBridge::accentOnFill() const {
    return tonalPalette().value(QStringLiteral("text_on_primary")).value<QColor>();
}

void KairoQtBridge::loadDesignConfig() {
    designConfig_ = defaultDesignConfigMap();
    const QString dir = QStandardPaths::writableLocation(QStandardPaths::AppDataLocation);
    const QString path = dir + QStringLiteral("/design_config.json");
    QFile f(path);
    if (!f.open(QIODevice::ReadOnly)) return;
    const QJsonDocument doc = QJsonDocument::fromJson(f.readAll());
    if (!doc.isObject()) return;
    const QVariantMap loaded = doc.object().toVariantMap();
    for (auto it = loaded.begin(); it != loaded.end(); ++it) {
        designConfig_[it.key()] = it.value();
    }
    designConfig_[QStringLiteral("styleArchitecture")] = migrateStyleArchitecture(designConfig_);
    if (!designConfig_.contains(QStringLiteral("glassLevel"))) {
        designConfig_[QStringLiteral("glassLevel")] = QStringLiteral("frosted");
    }
}

void KairoQtBridge::saveDesignConfig() const {
    const QString dir = QStandardPaths::writableLocation(QStandardPaths::AppDataLocation);
    QDir().mkpath(dir);
    QFile f(dir + QStringLiteral("/design_config.json"));
    if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) return;
    f.write(QJsonDocument(QJsonObject::fromVariantMap(designConfig_)).toJson(QJsonDocument::Indented));
}

void KairoQtBridge::updateDesign(const QVariantMap& patch) {
    for (auto it = patch.begin(); it != patch.end(); ++it) {
        designConfig_[it.key()] = it.value();
    }
    saveDesignConfig();
    emit uiPrefsChanged();
}

void KairoQtBridge::applyStyleArchitecture(const QString& archId) {
    if (archId == QLatin1String("kairo_expressive")) {
        designConfig_[QStringLiteral("styleArchitecture")] = QStringLiteral("kairo_expressive");
        designConfig_[QStringLiteral("surfaceMaterial")] = QStringLiteral("normal");
        designConfig_[QStringLiteral("borderStrength")] = QStringLiteral("none");
        designConfig_[QStringLiteral("cornerRadiusDp")] = 18.0;
        designConfig_[QStringLiteral("fontFamilyId")] = QStringLiteral("geometric");
        designConfig_[QStringLiteral("npIconPack")] = QStringLiteral("rounded");
        designConfig_[QStringLiteral("animationsMode")] = QStringLiteral("expressive");
    } else if (archId == QLatin1String("kairo_glass")) {
        designConfig_[QStringLiteral("styleArchitecture")] = QStringLiteral("kairo_glass");
        designConfig_[QStringLiteral("surfaceMaterial")] = QStringLiteral("liquid_glass");
        if (!designConfig_.contains(QStringLiteral("glassLevel")) || designConfig_.value(QStringLiteral("glassLevel")).toString().isEmpty()) {
            designConfig_[QStringLiteral("glassLevel")] = QStringLiteral("frosted");
        }
        designConfig_[QStringLiteral("surfaceTheme")] = QStringLiteral("midnight");
        designConfig_[QStringLiteral("borderStrength")] = QStringLiteral("subtle");
        designConfig_[QStringLiteral("cornerRadiusDp")] = 20.0;
        designConfig_[QStringLiteral("fontFamilyId")] = QStringLiteral("geometric");
        designConfig_[QStringLiteral("npIconPack")] = QStringLiteral("rounded");
        designConfig_[QStringLiteral("animationsMode")] = QStringLiteral("subtle");
    } else if (archId == QLatin1String("kairo_amoled")) {
        designConfig_[QStringLiteral("styleArchitecture")] = QStringLiteral("kairo_amoled");
        designConfig_[QStringLiteral("surfaceTheme")] = QStringLiteral("amoled");
        designConfig_[QStringLiteral("surfaceMaterial")] = QStringLiteral("normal");
        designConfig_[QStringLiteral("borderStrength")] = QStringLiteral("none");
        designConfig_[QStringLiteral("cornerRadiusDp")] = 18.0;
        designConfig_[QStringLiteral("fontFamilyId")] = QStringLiteral("sans");
        designConfig_[QStringLiteral("npIconPack")] = QStringLiteral("outlined");
    } else {
        designConfig_[QStringLiteral("styleArchitecture")] = QStringLiteral("kairo_studio");
        designConfig_[QStringLiteral("surfaceTheme")] = QStringLiteral("obsidian");
        designConfig_[QStringLiteral("surfaceMaterial")] = QStringLiteral("normal");
        designConfig_[QStringLiteral("borderStrength")] = QStringLiteral("subtle");
        designConfig_[QStringLiteral("cornerRadiusDp")] = 6.0;
        designConfig_[QStringLiteral("fontFamilyId")] = QStringLiteral("sans");
        designConfig_[QStringLiteral("npIconPack")] = QStringLiteral("rounded");
        designConfig_[QStringLiteral("animationsMode")] = QStringLiteral("subtle");
    }
    saveDesignConfig();
    emit uiPrefsChanged();
}

void KairoQtBridge::applyDesignPreset(const QString& presetId) {
    static const QHash<QString, QVariantMap> kPresets = {
        {"kairo_expressive", {{"styleArchitecture","kairo_expressive"},{"surfaceTheme","obsidian"},{"surfaceMaterial","normal"},{"accentHex","#F26B3A"},{"cornerRadiusDp",18.0},{"borderStrength","none"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","squiggly_wave"},{"npIconPack","rounded"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.85},{"glassTintLevel",0.50}}},
        {"kairo_studio",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","obsidian"},{"surfaceMaterial","normal"},{"accentHex","#F26B3A"},{"cornerRadiusDp",6.0},{"borderStrength","subtle"},{"fontFamilyId","sans"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","rounded"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.85},{"glassTintLevel",0.50}}},
        {"sunset_poster",   {{"styleArchitecture","kairo_glass"},{"surfaceTheme","plum"},{"surfaceMaterial","liquid_glass"},{"accentHex","#FFAEBC"},{"cornerRadiusDp",22.0},{"borderStrength","subtle"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","dual_wave"},{"npIconPack","rounded"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.95},{"glassTintLevel",0.48}}},
        {"liquid_crystal",  {{"styleArchitecture","kairo_glass"},{"surfaceTheme","frosted"},{"surfaceMaterial","liquid_glass"},{"accentHex","#7CE8FF"},{"cornerRadiusDp",22.0},{"borderStrength","subtle"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","outlined"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","glow"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",1.0},{"glassTintLevel",0.42}}},
        {"glossy_2000s",    {{"styleArchitecture","kairo_glass"},{"surfaceTheme","midnight"},{"surfaceMaterial","glossy_2000s"},{"accentHex","#38C6FF"},{"cornerRadiusDp",16.0},{"borderStrength","strong"},{"fontFamilyId","sans"},{"npLayoutStyle","classic_card"},{"npSeekbarStyle","gradient_ribbon"},{"npIconPack","bold_glyph"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","glow"},{"npPlayStyle","circle"},{"npBlurIntensity",0.85},{"glassTintLevel",0.55}}},
        {"prism_iridescent",{{"styleArchitecture","kairo_glass"},{"surfaceTheme","indigo"},{"surfaceMaterial","holo_prism"},{"accentHex","#B388FF"},{"cornerRadiusDp",20.0},{"borderStrength","subtle"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","dual_wave"},{"npIconPack","outlined"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","glow"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.95},{"glassTintLevel",0.50}}},
        {"amber_drawer",    {{"styleArchitecture","kairo_glass"},{"surfaceTheme","espresso"},{"surfaceMaterial","smoked_glass"},{"accentHex","#F4D06F"},{"cornerRadiusDp",14.0},{"borderStrength","subtle"},{"fontFamilyId","sans"},{"npLayoutStyle","sheet_drawer"},{"npSeekbarStyle","pill_stem"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.80},{"glassTintLevel",0.58}}},
        {"analog_tape",     {{"styleArchitecture","kairo_studio"},{"surfaceTheme","graphite"},{"surfaceMaterial","normal"},{"accentHex","#FF8C42"},{"cornerRadiusDp",8.0},{"borderStrength","strong"},{"fontFamilyId","mono"},{"npLayoutStyle","cassette_deck"},{"npSeekbarStyle","retro_track"},{"npIconPack","tonal_boxes"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.45},{"glassTintLevel",0.65}}},
        {"modular_bento",   {{"styleArchitecture","kairo_expressive"},{"surfaceTheme","slate"},{"surfaceMaterial","normal"},{"accentHex","#7CE8FF"},{"cornerRadiusDp",16.0},{"borderStrength","none"},{"fontFamilyId","geometric"},{"npLayoutStyle","bento_studio"},{"npSeekbarStyle","vu_leds"},{"npIconPack","split_capsule"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.65},{"glassTintLevel",0.55}}},
        {"hairline_nordic", {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#E8ECF2"},{"cornerRadiusDp",12.0},{"borderStrength","none"},{"fontFamilyId","sans"},{"npLayoutStyle","tonal_poster"},{"npSeekbarStyle","dotted_rail"},{"npIconPack","wire_minimal"},{"npBackgroundStyle","amoled_pure"},{"npArtworkStyle","rounded"},{"npPlayStyle","minimal_icon"},{"npBlurIntensity",0.30},{"glassTintLevel",0.65}}},
        {"glass_vinyl",     {{"styleArchitecture","kairo_glass"},{"surfaceTheme","frosted"},{"surfaceMaterial","smoked_glass"},{"accentHex","#7FFFD4"},{"cornerRadiusDp",20.0},{"borderStrength","subtle"},{"fontFamilyId","editorial"},{"npLayoutStyle","vinyl_stage"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","outlined"},{"npBackgroundStyle","blur_vivid"},{"npArtworkStyle","circle"},{"npPlayStyle","circle"},{"npBlurIntensity",0.90},{"glassTintLevel",0.50}}},
        {"expressive",      {{"styleArchitecture","kairo_expressive"},{"surfaceTheme","obsidian"},{"surfaceMaterial","normal"},{"accentHex","#F26B3A"},{"cornerRadiusDp",18.0},{"borderStrength","none"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","squiggly_wave"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.85}}},
        {"frosted_glass",   {{"styleArchitecture","kairo_glass"},{"surfaceTheme","frosted"},{"surfaceMaterial","liquid_glass"},{"accentHex","#FF4D6D"},{"cornerRadiusDp",16.0},{"borderStrength","subtle"},{"fontFamilyId","sans"},{"npLayoutStyle","classic_card"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","outlined"},{"npBackgroundStyle","blur"},{"npArtworkStyle","glow"},{"npPlayStyle","minimal_icon"},{"npBlurIntensity",1.0}}},
        {"acrylic_mica",    {{"styleArchitecture","kairo_glass"},{"surfaceTheme","mica"},{"surfaceMaterial","frosted_acrylic"},{"accentHex","#60CDFF"},{"cornerRadiusDp",12.0},{"borderStrength","subtle"},{"fontFamilyId","sans"},{"npLayoutStyle","compact_deck"},{"npSeekbarStyle","needle_bar"},{"npIconPack","outlined"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.90}}},
        {"one_reach",       {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#3E91FF"},{"cornerRadiusDp",24.0},{"borderStrength","none"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","rounded"},{"npPlayStyle","circle"},{"npBlurIntensity",0.70}}},
        {"dot_matrix",      {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#E52421"},{"cornerRadiusDp",20.0},{"borderStrength","subtle"},{"fontFamilyId","mono"},{"npLayoutStyle","compact_deck"},{"npSeekbarStyle","segmented_bars"},{"npIconPack","sharp"},{"npBackgroundStyle","amoled_pure"},{"npArtworkStyle","rounded"},{"npPlayStyle","circle"},{"npBlurIntensity",0.25}}},
        {"braun",           {{"styleArchitecture","kairo_studio"},{"surfaceTheme","graphite"},{"surfaceMaterial","normal"},{"accentHex","#E65C2E"},{"cornerRadiusDp",4.0},{"borderStrength","strong"},{"fontFamilyId","mono"},{"npLayoutStyle","compact_deck"},{"npSeekbarStyle","needle_bar"},{"npIconPack","tonal_boxes"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","square"},{"npPlayStyle","circle"},{"npBlurIntensity",0.35}}},
        {"pure_utility",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","slate"},{"surfaceMaterial","normal"},{"accentHex","#A8B5C8"},{"cornerRadiusDp",2.0},{"borderStrength","strong"},{"fontFamilyId","mono"},{"npLayoutStyle","compact_deck"},{"npSeekbarStyle","needle_bar"},{"npIconPack","sharp"},{"npBackgroundStyle","amoled_pure"},{"npArtworkStyle","square"},{"npPlayStyle","minimal_icon"},{"npBlurIntensity",0.0}}},
        {"warm_collector",  {{"styleArchitecture","kairo_studio"},{"surfaceTheme","espresso"},{"surfaceMaterial","normal"},{"accentHex","#E5B546"},{"cornerRadiusDp",10.0},{"borderStrength","subtle"},{"fontFamilyId","editorial"},{"npLayoutStyle","vinyl_stage"},{"npSeekbarStyle","segmented_bars"},{"npIconPack","outlined"},{"npBackgroundStyle","blur"},{"npArtworkStyle","circle"},{"npPlayStyle","circle"},{"npBlurIntensity",0.65}}},
        {"emerald",         {{"styleArchitecture","kairo_expressive"},{"surfaceTheme","graphite"},{"surfaceMaterial","normal"},{"accentHex","#38C976"},{"cornerRadiusDp",16.0},{"borderStrength","none"},{"fontFamilyId","sans"},{"npLayoutStyle","classic_card"},{"npSeekbarStyle","segmented_bars"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.50}}},
        {"amoled",          {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#FFFFFF"},{"cornerRadiusDp",18.0},{"borderStrength","none"},{"fontFamilyId","sans"},{"npLayoutStyle","classic_card"},{"npSeekbarStyle","smooth_pill"},{"npIconPack","outlined"},{"npBackgroundStyle","amoled_pure"},{"npArtworkStyle","rounded"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.40}}},
        {"ocean",           {{"styleArchitecture","kairo_glass"},{"surfaceTheme","midnight"},{"surfaceMaterial","liquid_glass"},{"accentHex","#56B4FF"},{"cornerRadiusDp",18.0},{"borderStrength","subtle"},{"fontFamilyId","geometric"},{"npLayoutStyle","immersive_bleed"},{"npSeekbarStyle","squiggly_wave"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","glow"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.95}}},
        {"velvet",          {{"styleArchitecture","kairo_glass"},{"surfaceTheme","plum"},{"surfaceMaterial","smoked_glass"},{"accentHex","#FF8AB8"},{"cornerRadiusDp",22.0},{"borderStrength","subtle"},{"fontFamilyId","editorial"},{"npLayoutStyle","vinyl_stage"},{"npSeekbarStyle","squiggly_wave"},{"npIconPack","rounded"},{"npBackgroundStyle","blur"},{"npArtworkStyle","circle"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",1.0}}},
        {"tactical_hud",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","cyber"},{"surfaceMaterial","normal"},{"accentHex","#00F0FF"},{"cornerRadiusDp",3.0},{"borderStrength","strong"},{"fontFamilyId","cyber"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","neon_glow"},{"npIconPack","sharp"},{"npBackgroundStyle","cyber_grid"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.45}}},
        {"crimson_phantom", {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#FF2A42"},{"cornerRadiusDp",4.0},{"borderStrength","strong"},{"fontFamilyId","impact"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","neon_glow"},{"npIconPack","sharp"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","glow"},{"npPlayStyle","block"},{"npBlurIntensity",0.70}}},
        {"cyber_2099",      {{"styleArchitecture","kairo_studio"},{"surfaceTheme","neon_void"},{"surfaceMaterial","normal"},{"accentHex","#FCEE0A"},{"cornerRadiusDp",2.0},{"borderStrength","strong"},{"fontFamilyId","cyber"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","neon_glow"},{"npIconPack","sharp"},{"npBackgroundStyle","cyber_grid"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.30}}},
        {"acid_brutal",     {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#CCFF00"},{"cornerRadiusDp",0.0},{"borderStrength","strong"},{"fontFamilyId","impact"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","segmented_bars"},{"npIconPack","sharp"},{"npBackgroundStyle","amoled_pure"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.0}}},
        {"mech_cockpit",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","graphite"},{"surfaceMaterial","normal"},{"accentHex","#FF6B00"},{"cornerRadiusDp",2.0},{"borderStrength","strong"},{"fontFamilyId","cyber"},{"npLayoutStyle","compact_deck"},{"npSeekbarStyle","needle_bar"},{"npIconPack","tonal_boxes"},{"npBackgroundStyle","cyber_grid"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.25}}},
        {"blood_moon",      {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#FF0F39"},{"cornerRadiusDp",2.0},{"borderStrength","strong"},{"fontFamilyId","impact"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","neon_glow"},{"npIconPack","sharp"},{"npBackgroundStyle","gradient"},{"npArtworkStyle","glow"},{"npPlayStyle","block"},{"npBlurIntensity",0.65}}},
        {"handheld_retro",  {{"styleArchitecture","kairo_studio"},{"surfaceTheme","forest"},{"surfaceMaterial","normal"},{"accentHex","#B8E986"},{"cornerRadiusDp",8.0},{"borderStrength","strong"},{"fontFamilyId","pixel"},{"npLayoutStyle","pixel_retro"},{"npSeekbarStyle","pixel_blocks"},{"npIconPack","pixel_retro"},{"npBackgroundStyle","crt_scanlines"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.10}}},
        {"synth_arcade",    {{"styleArchitecture","kairo_glass"},{"surfaceTheme","indigo"},{"surfaceMaterial","holo_prism"},{"accentHex","#C77DFF"},{"cornerRadiusDp",16.0},{"borderStrength","subtle"},{"fontFamilyId","cyber"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","segmented_bars"},{"npIconPack","outlined"},{"npBackgroundStyle","cyber_grid"},{"npArtworkStyle","glow"},{"npPlayStyle","morphing_pill"},{"npBlurIntensity",0.85}}},
        {"pixel_8bit",      {{"styleArchitecture","kairo_amoled"},{"surfaceTheme","amoled"},{"surfaceMaterial","normal"},{"accentHex","#FF3864"},{"cornerRadiusDp",0.0},{"borderStrength","strong"},{"fontFamilyId","pixel"},{"npLayoutStyle","pixel_retro"},{"npSeekbarStyle","pixel_blocks"},{"npIconPack","pixel_retro"},{"npBackgroundStyle","crt_scanlines"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.0}}},
        {"arcade_16bit",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","arcade_navy"},{"surfaceMaterial","normal"},{"accentHex","#FFD13B"},{"cornerRadiusDp",2.0},{"borderStrength","strong"},{"fontFamilyId","arcade"},{"npLayoutStyle","pixel_retro"},{"npSeekbarStyle","pixel_blocks"},{"npIconPack","pixel_retro"},{"npBackgroundStyle","crt_scanlines"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.0}}},
        {"crt_phosphor",    {{"styleArchitecture","kairo_studio"},{"surfaceTheme","crt_green"},{"surfaceMaterial","normal"},{"accentHex","#00FF66"},{"cornerRadiusDp",0.0},{"borderStrength","strong"},{"fontFamilyId","crt"},{"npLayoutStyle","pixel_retro"},{"npSeekbarStyle","pixel_blocks"},{"npIconPack","pixel_retro"},{"npBackgroundStyle","crt_scanlines"},{"npArtworkStyle","square"},{"npPlayStyle","block"},{"npBlurIntensity",0.0}}},
        {"vapor_drive",     {{"styleArchitecture","kairo_glass"},{"surfaceTheme","neon_void"},{"surfaceMaterial","holo_prism"},{"accentHex","#FF2EC4"},{"cornerRadiusDp",6.0},{"borderStrength","strong"},{"fontFamilyId","cyber"},{"npLayoutStyle","cyber_hud"},{"npSeekbarStyle","neon_glow"},{"npIconPack","sharp"},{"npBackgroundStyle","cyber_grid"},{"npArtworkStyle","glow"},{"npPlayStyle","block"},{"npBlurIntensity",0.75}}}
    };
    if (!kPresets.contains(presetId)) return;
    const QVariantMap p = kPresets.value(presetId);
    for (auto it = p.begin(); it != p.end(); ++it) designConfig_[it.key()] = it.value();
    designConfig_[QStringLiteral("presetId")] = presetId;
    saveDesignConfig();
    emit uiPrefsChanged();
    emit toastMessage(QStringLiteral("Estilo aplicado: ") + presetId);
}

void KairoQtBridge::resetDesign() {
    designConfig_ = defaultDesignConfigMap();
    dynamicAccent_ = false;
    QSettings(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"))
        .setValue(QStringLiteral("dynamicAccent"), false);
    saveDesignConfig();
    emit uiPrefsChanged();
    emit toastMessage(QStringLiteral("Diseño restaurado a KAIRO Expressive"));
}

// ── Live Radio ───────────────────────────────────────────────────────

void KairoQtBridge::fetchRadioStationsAsync(const QString& country, const QString& tag, const QString& query) {
    if (!backend_) return;
    radioLoading_ = true;
    emit radioChanged();
    const std::string c = country.toStdString(), t = tag.toStdString(), q = query.toStdString();
    std::thread([this, c, t, q]() {
        auto j = backend_->fetch_radio_stations(c, t, q, 60);
        QVariantList list = jsonArrayToVariantList(j);
        QMetaObject::invokeMethod(this, [this, list]() {
            radioLoading_ = false;
            radioStations_ = list;
            emit radioChanged();
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::playRadioStation(const QVariantMap& station) {
    if (!backend_) return;
    hifi::native::RadioStationEntry rs;
    rs.uuid     = station.value(QStringLiteral("uuid")).toString().toStdString();
    rs.name     = station.value(QStringLiteral("name")).toString().toStdString();
    rs.url      = station.value(QStringLiteral("url")).toString().toStdString();
    rs.favicon  = station.value(QStringLiteral("favicon")).toString().toStdString();
    rs.country  = station.value(QStringLiteral("country")).toString().toStdString();
    rs.tags     = station.value(QStringLiteral("tags")).toString().toStdString();
    rs.codec    = station.value(QStringLiteral("codec")).toString().toStdString();
    rs.bitrate  = station.value(QStringLiteral("bitrate")).toInt();
    rs.isCustom = station.value(QStringLiteral("isCustom")).toBool();

    const QString nameQ = station.value(QStringLiteral("name")).toString();
    const QString urlQ  = station.value(QStringLiteral("url")).toString();
    for (int i = 0; i < radioStations_.size(); ++i) {
        if (radioStations_[i].toMap().value(QStringLiteral("url")).toString() == urlQ) {
            activeRadioIndex_ = i;
            break;
        }
    }

    isLiveRadio_ = true;
    activeRadioName_ = nameQ;
    activeRadioCountry_ = station.value(QStringLiteral("country")).toString();
    activeRadioCodec_ = station.value(QStringLiteral("codec")).toString();
    activeRadioBitrate_ = station.value(QStringLiteral("bitrate")).toInt();
    activeRadioFavicon_ = station.value(QStringLiteral("favicon")).toString();
    emit radioChanged();
    emit toastMessage(QStringLiteral("Sintonizando: ") + nameQ);

    std::thread([this, rs, nameQ]() {
        std::string resolved, err;
        const bool ok = backend_->play_radio_station(rs, resolved, err);
        QMetaObject::invokeMethod(this, [this, ok, err, nameQ]() {
            if (!ok) {
                isLiveRadio_ = false;
                emit radioChanged();
                emit toastMessage(err.empty() ? QStringLiteral("No se pudo abrir la radio") : qstr(err));
            } else {
                emit toastMessage(QStringLiteral("En vivo: ") + nameQ);
            }
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::toggleRadioFavorite(const QVariantMap& station) {
    if (!backend_) return;
    const std::string url = station.value(QStringLiteral("url")).toString().toStdString();
    const std::string uuid = station.value(QStringLiteral("uuid")).toString().toStdString();
    bool added = false;
    {
        std::lock_guard<std::mutex> rk(backend_->radio_mutex_);
        auto it = std::find_if(backend_->radio_favorites_.begin(), backend_->radio_favorites_.end(),
                               [&](const hifi::native::RadioStationEntry& f) {
                                   return (!uuid.empty() && f.uuid == uuid) || f.url == url;
                               });
        if (it != backend_->radio_favorites_.end()) {
            backend_->radio_favorites_.erase(it);
        } else {
            hifi::native::RadioStationEntry rs;
            rs.uuid = uuid;
            rs.name = station.value(QStringLiteral("name")).toString().toStdString();
            rs.url = url;
            rs.favicon = station.value(QStringLiteral("favicon")).toString().toStdString();
            rs.country = station.value(QStringLiteral("country")).toString().toStdString();
            rs.tags = station.value(QStringLiteral("tags")).toString().toStdString();
            rs.codec = station.value(QStringLiteral("codec")).toString().toStdString();
            rs.bitrate = station.value(QStringLiteral("bitrate")).toInt();
            rs.isCustom = station.value(QStringLiteral("isCustom")).toBool();
            backend_->radio_favorites_.push_back(std::move(rs));
            added = true;
        }
    }
    radioFavorites_ = jsonArrayToVariantList(backend_->build_radio_favorites_json());
    backend_->save_integrations_config();
    for (int i = 0; i < radioStations_.size(); ++i) {
        QVariantMap m = radioStations_[i].toMap();
        if (m.value(QStringLiteral("url")).toString().toStdString() == url) {
            m[QStringLiteral("isFavorite")] = added;
            radioStations_[i] = m;
        }
    }
    emit radioChanged();
    emit toastMessage(added ? QStringLiteral("Radio añadida a favoritos") : QStringLiteral("Radio quitada de favoritos"));
}

void KairoQtBridge::addCustomRadioStation(const QString& name, const QString& url) {
    if (!backend_ || name.trimmed().isEmpty() || url.trimmed().isEmpty()) return;
    QVariantMap st{
        {"uuid", QStringLiteral("custom_") + QString::number(nowEpochMs())},
        {"name", name.trimmed()},
        {"url", url.trimmed()},
        {"favicon", ""},
        {"country", "Personalizada"},
        {"tags", "custom"},
        {"codec", "STREAM"},
        {"bitrate", 0},
        {"isCustom", true},
        {"isFavorite", true}
    };
    toggleRadioFavorite(st);
    playRadioStation(st);
}

void KairoQtBridge::nextRadioStation() {
    if (radioStations_.isEmpty()) return;
    activeRadioIndex_ = (activeRadioIndex_ + 1) % radioStations_.size();
    playRadioStation(radioStations_[activeRadioIndex_].toMap());
}

void KairoQtBridge::prevRadioStation() {
    if (radioStations_.isEmpty()) return;
    activeRadioIndex_ = (activeRadioIndex_ - 1 + radioStations_.size()) % radioStations_.size();
    playRadioStation(radioStations_[activeRadioIndex_].toMap());
}

// ── Open Discovery Catalog (Música Libre) ────────────────────────────

void KairoQtBridge::fetchDiscoveryCatalogAsync(const QString& genre, const QString& query) {
    if (!backend_) return;
    discoveryLoading_ = true;
    discoveryGenre_ = genre;
    discoveryError_.clear();
    emit discoveryChanged();
    const std::string g = genre.toStdString();
    const std::string q = query.trimmed().toStdString();

    std::thread([this, g, q]() {
        auto enc = [](const std::string& s) {
            return QString::fromUtf8(QUrl::toPercentEncoding(QString::fromStdString(s))).toStdString();
        };
        static const char* kMirrors[] = {
            "https://api.audius.co",
            "https://discoveryprovider.audius.co",
            "https://discoveryprovider2.audius.co"
        };
        std::string path;
        if (!q.empty()) {
            path = "/v1/tracks/search?app_name=KAIROPlayer&limit=30&query=" + enc(q);
        } else if (!g.empty()) {
            path = "/v1/tracks/trending?app_name=KAIROPlayer&limit=30&genre=" + enc(g);
        } else {
            path = "/v1/tracks/trending?app_name=KAIROPlayer&limit=30";
        }

        std::vector<uint8_t> resp;
        int sc = 0;
        std::string usedHost;
        for (const char* host : kMirrors) {
            resp.clear();
            sc = 0;
            const std::string url = std::string(host) + path;
            if (hifi::native::AppBackend::winhttp_request("GET", url, "", "", resp, sc, 7000, "") && sc == 200) {
                usedHost = host;
                break;
            }
        }

        QVariantList out;
        QString err;
        if (!usedHost.empty()) {
            auto j = nlohmann::json::parse(resp.begin(), resp.end(), nullptr, false);
            if (j.is_object() && j.contains("data") && j["data"].is_array()) {
                for (const auto& t : j["data"]) {
                    if (!t.is_object()) continue;
                    const std::string id = t.value("id", "");
                    if (id.empty()) continue;
                    const std::string title = t.value("title", "Sin título");
                    std::string artist = "Independiente";
                    if (t.contains("user") && t["user"].is_object()) {
                        artist = t["user"].value("name", artist);
                    }
                    std::string cover;
                    if (t.contains("artwork") && t["artwork"].is_object()) {
                        cover = t["artwork"].value("480x480", t["artwork"].value("150x150", ""));
                    }
                    const std::string streamUrl = usedHost + "/v1/tracks/" + id + "/stream?app_name=KAIROPlayer";
                    out.append(QVariantMap{
                        {"id", qstr("disc_" + id)},
                        {"title", qstr(title)},
                        {"artist", qstr(artist)},
                        {"album", qstr(t.value("genre", "Catálogo Abierto"))},
                        {"format", "STREAM"},
                        {"coverUrl", qstr(cover)},
                        {"url", qstr(streamUrl)},
                        {"downloadUrl", qstr(streamUrl)},
                        {"fileName", qstr(title + ".mp3")},
                        {"duration", t.value("duration", 0)}
                    });
                }
            }
        } else {
            err = QStringLiteral("No se pudo conectar al catálogo abierto.");
        }
        QMetaObject::invokeMethod(this, [this, out, err]() {
            discoveryLoading_ = false;
            discoveryTracks_ = out;
            discoveryError_ = err;
            emit discoveryChanged();
        }, Qt::QueuedConnection);
    }).detach();
}

void KairoQtBridge::playRemoteUrlTrack(const QString& url, const QString& title, const QString& artist, const QString& album, const QString& format) {
    if (!backend_ || url.isEmpty()) return;
    isLiveRadio_ = false;
    emit radioChanged();
    const std::string u = url.toStdString();
    const std::string fmt = format.isEmpty() ? "STREAM" : format.toStdString();
    emit toastMessage(QStringLiteral("Reproduciendo: ") + title);
    std::thread([this, u, fmt, title, artist, album]() {
        const bool ok = backend_->engine_.play_url(u, fmt);
        if (ok) {
            std::lock_guard<std::mutex> lk(backend_->state_mutex_);
            hifi::native::TrackRecord tr;
            tr.id = "stream_" + std::to_string(std::hash<std::string>{}(u));
            tr.title = title.toStdString();
            tr.artist = artist.toStdString();
            tr.album = album.toStdString();
            tr.extension = "stream";
            backend_->current_track_ = tr;
            backend_->has_current_track_ = true;
        }
        QMetaObject::invokeMethod(this, [this, ok]() {
            if (!ok) emit toastMessage(QStringLiteral("No se pudo abrir el stream remoto"));
        }, Qt::QueuedConnection);
    }).detach();
}

bool KairoQtBridge::isTrackOwnedLocally(const QString& title, const QString& artist, const QString& fileName) const {
    const QString kt = title.trimmed().toLower();
    const QString ka = artist.trimmed().toLower();
    if (!kt.isEmpty() && localTitleArtistKeys_.contains(kt + "|" + ka)) return true;
    if (!fileName.trimmed().isEmpty() && localTitleArtistKeys_.contains(QStringLiteral("fn:") + fileName.trimmed().toLower())) return true;
    return false;
}

// ── Telegram (Bot remoto + lista neutral MTProto) ────────────────────

void KairoQtBridge::loadTelegramConfig() {
    QSettings s(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"));
    telegramBotEnabled_ = s.value(QStringLiteral("tgBotEnabled"), false).toBool();
    telegramBotToken_ = s.value(QStringLiteral("tgBotToken"), QString()).toString();
    telegramSavedBots_ = s.value(QStringLiteral("tgSavedBots")).toList();
    telegramBotStatus_ = telegramBotEnabled_ && !telegramBotToken_.isEmpty()
        ? QStringLiteral("Iniciando bot...") : QStringLiteral("Desactivado");
}

void KairoQtBridge::saveTelegramConfig() const {
    QSettings s(QStringLiteral("KAIRO"), QStringLiteral("KAIROPlayerQt"));
    s.setValue(QStringLiteral("tgBotEnabled"), telegramBotEnabled_);
    s.setValue(QStringLiteral("tgBotToken"), telegramBotToken_);
    s.setValue(QStringLiteral("tgSavedBots"), telegramSavedBots_);
}

void KairoQtBridge::setTelegramBotConfig(bool enabled, const QString& token) {
    telegramBotEnabled_ = enabled;
    telegramBotToken_ = token.trimmed();
    saveTelegramConfig();
    restartTelegramBotThread();
    emit telegramChanged();
    emit toastMessage(enabled ? QStringLiteral("Bot de Telegram activado") : QStringLiteral("Bot de Telegram desactivado"));
}

void KairoQtBridge::addTelegramBotTarget(const QString& username) {
    QString clean = username.trimmed();
    if (clean.isEmpty()) return;
    if (!clean.startsWith(QLatin1Char('@'))) clean.prepend(QLatin1Char('@'));
    for (const auto& v : telegramSavedBots_) {
        if (v.toString().compare(clean, Qt::CaseInsensitive) == 0) return;
    }
    telegramSavedBots_.append(clean);
    saveTelegramConfig();
    emit telegramChanged();
    emit toastMessage(QStringLiteral("Guardado: ") + clean);
}

void KairoQtBridge::removeTelegramBotTarget(const QString& username) {
    for (int i = telegramSavedBots_.size() - 1; i >= 0; --i) {
        if (telegramSavedBots_[i].toString().compare(username, Qt::CaseInsensitive) == 0) {
            telegramSavedBots_.removeAt(i);
        }
    }
    saveTelegramConfig();
    emit telegramChanged();
}

void KairoQtBridge::restartTelegramBotThread() {
    tgStopFlag_.store(true);
    if (tgBotThread_.joinable()) tgBotThread_.join();
    if (!telegramBotEnabled_ || telegramBotToken_.isEmpty() || !backend_) {
        telegramBotStatus_ = QStringLiteral("Desactivado");
        emit telegramChanged();
        return;
    }
    tgStopFlag_.store(false);
    telegramBotStatus_ = QStringLiteral("Conectando...");
    emit telegramChanged();
    const std::string token = telegramBotToken_.toStdString();
    tgBotThread_ = std::thread([this, token]() {
        int64_t offset = 0;
        std::vector<uint8_t> resp;
        int sc = 0;
        const std::string meUrl = "https://api.telegram.org/bot" + token + "/getMe";
        if (hifi::native::AppBackend::winhttp_request("GET", meUrl, "", "", resp, sc, 6000, "") && sc == 200) {
            auto j = nlohmann::json::parse(resp.begin(), resp.end(), nullptr, false);
            const std::string uname = (j.is_object() && j.contains("result")) ? j["result"].value("username", "bot") : "bot";
            QMetaObject::invokeMethod(this, [this, uname]() {
                telegramBotStatus_ = QStringLiteral("Conectado (@%1)").arg(qstr(uname));
                emit telegramChanged();
            }, Qt::QueuedConnection);
        } else {
            QMetaObject::invokeMethod(this, [this]() {
                telegramBotStatus_ = QStringLiteral("Error: token inválido o sin red");
                emit telegramChanged();
            }, Qt::QueuedConnection);
            return;
        }
        auto sendMsg = [&](int64_t chatId, const std::string& text) {
            std::vector<uint8_t> r2; int s2 = 0;
            nlohmann::json body = {{"chat_id", chatId}, {"text", text}};
            hifi::native::AppBackend::winhttp_request(
                "POST", "https://api.telegram.org/bot" + token + "/sendMessage",
                body.dump(), "application/json", r2, s2, 5000, "");
        };
        while (!tgStopFlag_.load()) {
            resp.clear(); sc = 0;
            const std::string url = "https://api.telegram.org/bot" + token + "/getUpdates?timeout=15&offset=" + std::to_string(offset);
            if (!hifi::native::AppBackend::winhttp_request("GET", url, "", "", resp, sc, 20000, "") || sc != 200) {
                std::this_thread::sleep_for(std::chrono::seconds(3));
                continue;
            }
            auto j = nlohmann::json::parse(resp.begin(), resp.end(), nullptr, false);
            if (!j.is_object() || !j.contains("result") || !j["result"].is_array()) continue;
            for (const auto& upd : j["result"]) {
                offset = std::max<int64_t>(offset, upd.value("update_id", 0LL) + 1);
                if (!upd.contains("message") || !upd["message"].is_object()) continue;
                const auto& msg = upd["message"];
                const int64_t chatId = msg.contains("chat") ? msg["chat"].value("id", 0LL) : 0LL;
                const std::string text = msg.value("text", "");
                if (chatId == 0 || text.empty()) continue;
                if (text == "/play" || text == "/pause") {
                    QMetaObject::invokeMethod(this, [this]() { togglePlayPause(); }, Qt::QueuedConnection);
                    sendMsg(chatId, "Play/Pause ejecutado");
                } else if (text == "/next") {
                    QMetaObject::invokeMethod(this, [this]() { nextTrack(); }, Qt::QueuedConnection);
                    sendMsg(chatId, "Siguiente pista");
                } else if (text == "/prev") {
                    QMetaObject::invokeMethod(this, [this]() { prevTrack(); }, Qt::QueuedConnection);
                    sendMsg(chatId, "Pista anterior");
                } else if (text == "/np") {
                    sendMsg(chatId, title_.toStdString() + " — " + artist_.toStdString());
                } else if (text.rfind("/vol ", 0) == 0) {
                    int v = std::clamp(std::atoi(text.c_str() + 5), 0, 100);
                    QMetaObject::invokeMethod(this, [this, v]() { setVolume(v); }, Qt::QueuedConnection);
                    sendMsg(chatId, "Volumen: " + std::to_string(v) + "%");
                } else if (text == "/start" || text == "/help") {
                    sendMsg(chatId, "KAIRO Player PC\n/play /pause /next /prev /np /vol <0-100>");
                }
            }
        }
    });
}

} // namespace kairo::qt
