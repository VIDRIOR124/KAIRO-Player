#pragma once

#include <QColor>
#include <QHash>
#include <QImage>
#include <QMutex>
#include <QQuickAsyncImageProvider>
#include <QSet>
#include <QStringList>
#include <QThreadPool>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace kairo::qt {

using ArtworkFetchFn = std::function<bool(const std::string& track_id, std::vector<uint8_t>& out_bytes, std::string& out_mime, bool thumbnail)>;
using NetFetchFn = std::function<bool(const std::string& url, std::vector<uint8_t>& out_bytes)>;

class KairoArtCache {
public:
    explicit KairoArtCache(ArtworkFetchFn fetcher);

    QImage getArt(const QString& trackId);       // 512x512 HD for Now Playing (?hd)
    QImage getThumb(const QString& trackId);     // 180x180 fast thumb for grids/lists
    QImage getBlurred(const QString& trackId);   // 160x90 vivid bokeh atmospheric texture

    bool tryGetCachedArt(const QString& trackId, bool hd, QImage& out, bool& isKnownMissing);
    bool tryGetCachedBlurred(const QString& trackId, QImage& out, bool& isKnownMissing);
    void trimMemory(const QString& keepTrackId = QString());

    static QImage musicNotePlaceholder();
    static QImage whiteWordGlowTexture();
    static void extractAccentColors(const QImage& img, QColor& c1, QColor& c2);
    static void extractAccentColors(const QImage& img, QColor& c1, QColor& c2, QColor& vibrantAccent, double* outLuminance = nullptr);

private:
    static QImage boxBlur3PassWithAura(const QImage& src, int radius, const QColor& c1, const QColor& c2);

    ArtworkFetchFn fetcher_;
    QMutex mutex_;
    QStringList thumbLru_;
    QHash<QString, QImage> thumbCache_;
    qsizetype thumbBytes_ = 0;
    QStringList hdLru_;
    QHash<QString, QImage> hdCache_;
    qsizetype hdBytes_ = 0;
    QStringList blurLru_;
    QHash<QString, QImage> blurCache_;
    qsizetype blurBytes_ = 0;
    QSet<QString> missingArt_;

    static constexpr qsizetype kMaxThumbBytes = 10 * 1024 * 1024;
    static constexpr qsizetype kMaxHdBytes    =  6 * 1024 * 1024;
    static constexpr qsizetype kMaxBlurBytes  =  2 * 1024 * 1024;
};

class KairoNetArtCache {
public:
    explicit KairoNetArtCache(NetFetchFn fetcher);

    QImage getNetImage(const QString& url);
    bool tryGetCached(const QString& url, QImage& out, bool& isKnownMissing);
    void trimMemory();

private:
    NetFetchFn fetcher_;
    QMutex mutex_;
    QStringList lru_;
    QHash<QString, QImage> cache_;
    qsizetype bytes_ = 0;
    QSet<QString> failedUrls_;

    static constexpr qsizetype kMaxNetBytes = 8 * 1024 * 1024;
    static constexpr int kMaxFailedUrls = 256;
};

class KairoNetImageProvider : public QQuickAsyncImageProvider {
public:
    explicit KairoNetImageProvider(KairoNetArtCache* cache);
    QQuickImageResponse* requestImageResponse(const QString& id, const QSize& requestedSize) override;
private:
    KairoNetArtCache* cache_;
    QThreadPool netPool_;
};

class KairoArtProvider : public QQuickAsyncImageProvider {
public:
    explicit KairoArtProvider(KairoArtCache* cache);
    QQuickImageResponse* requestImageResponse(const QString& id, const QSize& requestedSize) override;
private:
    KairoArtCache* cache_;
};

class KairoBlurProvider : public QQuickAsyncImageProvider {
public:
    explicit KairoBlurProvider(KairoArtCache* cache);
    QQuickImageResponse* requestImageResponse(const QString& id, const QSize& requestedSize) override;
private:
    KairoArtCache* cache_;
};

} // namespace kairo::qt
