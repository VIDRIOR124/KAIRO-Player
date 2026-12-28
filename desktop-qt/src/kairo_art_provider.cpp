#include "kairo_art_provider.h"

#include <QBuffer>
#include <QImageReader>
#include <QMutexLocker>
#include <QPainter>
#include <QPainterPath>
#include <QRunnable>
#include <QThreadPool>
#include <QUrl>
#include <algorithm>
#include <cmath>

namespace kairo::qt {

namespace {

QImage decodeScaledImage(const std::vector<uint8_t>& bytes, int maxDim, Qt::AspectRatioMode aspect = Qt::KeepAspectRatio) {
    if (bytes.empty()) return {};
    QByteArray ba = QByteArray::fromRawData(reinterpret_cast<const char*>(bytes.data()), static_cast<int>(bytes.size()));
    QBuffer buf(&ba);
    if (!buf.open(QIODevice::ReadOnly)) return {};
    QImageReader reader(&buf);
    reader.setAutoTransform(true);
    const QSize sz = reader.size();
    if (sz.isValid() && (sz.width() > maxDim || sz.height() > maxDim)) {
        reader.setScaledSize(sz.scaled(maxDim, maxDim, aspect));
    }
    QImage img = reader.read();
    if (img.isNull()) return {};
    if (img.width() > maxDim * 2 || img.height() > maxDim * 2) {
        img = img.scaled(maxDim, maxDim, aspect, Qt::SmoothTransformation);
    }
    return img.convertToFormat(QImage::Format_RGBA8888);
}

inline double srgbToLinear(double v) {
    return (v <= 0.04045) ? (v / 12.92) : std::pow((v + 0.055) / 1.055, 2.4);
}

inline double linearToSrgb(double v) {
    const double c = std::clamp(v, 0.0, 1.0);
    return (c <= 0.0031308) ? (c * 12.92) : (1.055 * std::pow(c, 1.0 / 2.4) - 0.055);
}

inline double relLuminance(const QColor& c) {
    const double rl = srgbToLinear(c.redF());
    const double gl = srgbToLinear(c.greenF());
    const double bl = srgbToLinear(c.blueF());
    return 0.2126 * rl + 0.7152 * gl + 0.0722 * bl;
}

inline double contrastRatio(const QColor& a, const QColor& b) {
    const double l1 = std::max(relLuminance(a), relLuminance(b));
    const double l2 = std::min(relLuminance(a), relLuminance(b));
    return (l1 + 0.05) / (l2 + 0.05);
}

inline void oklchToLinearSrgb(double L, double C, double hRad, double outRgb[3]) {
    const double a = C * std::cos(hRad);
    const double b = C * std::sin(hRad);
    const double l_ = L + 0.3963377774 * a + 0.2158037573 * b;
    const double m_ = L - 0.1055613458 * a - 0.0638541728 * b;
    const double s_ = L - 0.0894841775 * a - 1.2914855480 * b;
    const double l = l_ * l_ * l_;
    const double m = m_ * m_ * m_;
    const double s = s_ * s_ * s_;
    outRgb[0] = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
    outRgb[1] = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
    outRgb[2] = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
}

inline QColor oklchToColorClamped(double L, double targetC, double hRad) {
    double lo = 0.0;
    double hi = targetC;
    double rgb[3]{};
    for (int i = 0; i < 10; ++i) {
        const double mid = (lo + hi) * 0.5;
        oklchToLinearSrgb(L, mid, hRad, rgb);
        if (rgb[0] >= 0.0 && rgb[0] <= 1.0 &&
            rgb[1] >= 0.0 && rgb[1] <= 1.0 &&
            rgb[2] >= 0.0 && rgb[2] <= 1.0) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    oklchToLinearSrgb(L, lo, hRad, rgb);
    return QColor(
        std::clamp(static_cast<int>(std::round(linearToSrgb(rgb[0]) * 255.0)), 0, 255),
        std::clamp(static_cast<int>(std::round(linearToSrgb(rgb[1]) * 255.0)), 0, 255),
        std::clamp(static_cast<int>(std::round(linearToSrgb(rgb[2]) * 255.0)), 0, 255)
    );
}

class SyncDoneResponse : public QQuickImageResponse {
public:
    explicit SyncDoneResponse(QImage img) : img_(std::move(img)) {
        QMetaObject::invokeMethod(this, [this]() { emit finished(); }, Qt::QueuedConnection);
    }
    QQuickTextureFactory* textureFactory() const override {
        return img_.isNull() ? nullptr : QQuickTextureFactory::textureFactoryForImage(img_);
    }
private:
    QImage img_;
};

QImage toCircularLabel(const QImage& src) {
    if (src.isNull()) return src;
    const int side = std::min(src.width(), src.height());
    QImage sq = (src.width() == src.height())
        ? src
        : src.copy((src.width() - side) / 2, (src.height() - side) / 2, side, side);
    constexpr int kOut = 320;
    QImage scaled = sq.scaled(kOut, kOut, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
    QImage out(kOut, kOut, QImage::Format_RGBA8888_Premultiplied);
    out.fill(Qt::transparent);
    QPainter p(&out);
    p.setRenderHint(QPainter::Antialiasing, true);
    p.setRenderHint(QPainter::SmoothPixmapTransform, true);
    QPainterPath clip;
    clip.addEllipse(0.0, 0.0, static_cast<qreal>(kOut), static_cast<qreal>(kOut));
    p.setClipPath(clip);
    p.drawImage(QRect(0, 0, kOut, kOut), scaled);
    p.setClipping(false);
    p.setPen(QPen(QColor(255, 255, 255, 48), 2.0));
    p.setBrush(Qt::NoBrush);
    p.drawEllipse(QRectF(1.0, 1.0, kOut - 2.0, kOut - 2.0));
    return out;
}

class AsyncArtResponse : public QQuickImageResponse, public QRunnable {
public:
    AsyncArtResponse(KairoArtCache* cache, QString id, QSize requestedSize, bool isBlur, bool isHd, bool isCircle = false)
        : cache_(cache), id_(std::move(id)), reqSize_(requestedSize), isBlur_(isBlur), isHd_(isHd), isCircle_(isCircle) {
        setAutoDelete(false);
        QThreadPool::globalInstance()->start(this);
    }

    void run() override {
        QImage img;
        if (cache_) {
            if (isBlur_) {
                img = cache_->getBlurred(id_);
                if (img.isNull()) {
                    img = QImage(16, 16, QImage::Format_RGBA8888);
                    img.fill(QColor(13, 14, 17));
                }
            } else {
                img = isHd_ ? cache_->getArt(id_) : cache_->getThumb(id_);
                if (img.isNull()) {
                    img = KairoArtCache::musicNotePlaceholder();
                } else if (isCircle_) {
                    img = toCircularLabel(img);
                } else if (!isHd_ && reqSize_.isValid() && reqSize_.width() > 0 && reqSize_.height() > 0
                           && reqSize_.width() < img.width() && reqSize_.height() < img.height()) {
                    img = img.scaled(reqSize_, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
                }
            }
        }
        {
            QMutexLocker lk(&resMutex_);
            result_ = std::move(img);
        }
        emit finished();
    }

    QQuickTextureFactory* textureFactory() const override {
        QMutexLocker lk(&resMutex_);
        return result_.isNull() ? nullptr : QQuickTextureFactory::textureFactoryForImage(result_);
    }

private:
    KairoArtCache* cache_;
    QString id_;
    QSize reqSize_;
    bool isBlur_;
    bool isHd_;
    bool isCircle_;
    mutable QMutex resMutex_;
    QImage result_;
};

} // namespace

KairoArtCache::KairoArtCache(ArtworkFetchFn fetcher)
    : fetcher_(std::move(fetcher)) {}

QImage KairoArtCache::whiteWordGlowTexture() {
    static const QImage glow = []() {
        constexpr int kSize = 64;
        QImage img(kSize, kSize, QImage::Format_RGBA8888_Premultiplied);
        uint8_t* bits = img.bits();
        const int bpl = img.bytesPerLine();
        for (int y = 0; y < kSize; ++y) {
            const double dy = (y + 0.5) / kSize * 2.0 - 1.0;
            uint8_t* row = bits + y * bpl;
            for (int x = 0; x < kSize; ++x) {
                const double dx = (x + 0.5) / kSize * 2.0 - 1.0;
                const double r2 = dx * dx + dy * dy;
                // Soft Gaussian radial white bloom fading cleanly to 0 before edges
                const double a = (r2 >= 1.0) ? 0.0 : std::exp(-3.6 * r2) * (1.0 - r2);
                const uint8_t v = static_cast<uint8_t>(std::clamp(std::round(a * 255.0), 0.0, 255.0));
                row[x * 4]     = v;
                row[x * 4 + 1] = v;
                row[x * 4 + 2] = v;
                row[x * 4 + 3] = v;
            }
        }
        return img;
    }();
    return glow;
}

QImage KairoArtCache::musicNotePlaceholder() {
    static const QImage placeholder = []() {
        QImage img(160, 160, QImage::Format_RGBA8888);
        img.fill(QColor(0x20, 0x23, 0x2c));
        QPainter p(&img);
        p.setRenderHint(QPainter::Antialiasing, true);
        const double box = 52.0;
        const double s = box / 24.0;
        p.translate((160.0 - box) * 0.5, (160.0 - box) * 0.5);
        p.scale(s, s);
        QPen pen(QColor(0x4a, 0x4e, 0x5a), 1.8, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin);
        p.setPen(pen);
        p.setBrush(Qt::NoBrush);
        QPainterPath path;
        path.moveTo(9, 18);
        path.lineTo(9, 5);
        path.lineTo(21, 3);
        path.lineTo(21, 16);
        p.drawPath(path);
        p.drawEllipse(QPointF(6, 18), 3.0, 3.0);
        p.drawEllipse(QPointF(18, 16), 3.0, 3.0);
        return img;
    }();
    return placeholder;
}

bool KairoArtCache::tryGetCachedArt(const QString& trackId, bool hd, QImage& out, bool& isKnownMissing) {
    const QString key = trackId.section('?', 0, 0);
    isKnownMissing = false;
    if (key.isEmpty()) { isKnownMissing = true; return true; }

    QMutexLocker lk(&mutex_);
    if (missingArt_.contains(key)) {
        isKnownMissing = true;
        return true;
    }
    if (hd) {
        auto it = hdCache_.find(key);
        if (it != hdCache_.end()) {
            hdLru_.removeAll(key);
            hdLru_.prepend(key);
            out = it.value();
            return true;
        }
    } else {
        auto it = thumbCache_.find(key);
        if (it != thumbCache_.end()) {
            thumbLru_.removeAll(key);
            thumbLru_.prepend(key);
            out = it.value();
            return true;
        }
    }
    return false;
}

bool KairoArtCache::tryGetCachedBlurred(const QString& trackId, QImage& out, bool& isKnownMissing) {
    const QString key = trackId.section('?', 0, 0);
    isKnownMissing = false;
    if (key.isEmpty()) { isKnownMissing = true; return true; }

    QMutexLocker lk(&mutex_);
    if (missingArt_.contains(key)) {
        isKnownMissing = true;
        return true;
    }
    auto it = blurCache_.find(key);
    if (it != blurCache_.end()) {
        blurLru_.removeAll(key);
        blurLru_.prepend(key);
        out = it.value();
        return true;
    }
    return false;
}

QImage KairoArtCache::getArt(const QString& trackId) {
    if (trackId.isEmpty()) return {};
    const QString key = trackId.section('?', 0, 0);

    {
        QMutexLocker lk(&mutex_);
        if (missingArt_.contains(key)) return {};
        auto it = hdCache_.find(key);
        if (it != hdCache_.end()) {
            hdLru_.removeAll(key);
            hdLru_.prepend(key);
            return it.value();
        }
    }

    // Never hold mutex_ during disk I/O or image decoding!
    std::vector<uint8_t> bytes;
    std::string mime;
    if (!fetcher_ || !fetcher_(key.toStdString(), bytes, mime, false) || bytes.empty()) {
        QMutexLocker lk(&mutex_);
        missingArt_.insert(key);
        return {};
    }

    QImage img = decodeScaledImage(bytes, 512, Qt::KeepAspectRatioByExpanding);
    if (img.isNull()) {
        QMutexLocker lk(&mutex_);
        missingArt_.insert(key);
        return {};
    }

    // Opportunistically populate fast thumbnail cache while decoded in memory
    QImage thumb = (img.width() > 180 || img.height() > 180)
        ? img.scaled(180, 180, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation)
        : img;

    {
        QMutexLocker lk(&mutex_);
        if (auto old = hdCache_.find(key); old != hdCache_.end()) hdBytes_ -= old.value().sizeInBytes();
        hdCache_.insert(key, img);
        hdBytes_ += img.sizeInBytes();
        hdLru_.removeAll(key);
        hdLru_.prepend(key);
        while (hdBytes_ > kMaxHdBytes && !hdLru_.isEmpty()) {
            const QString evict = hdLru_.takeLast();
            auto it = hdCache_.find(evict);
            if (it != hdCache_.end()) { hdBytes_ -= it.value().sizeInBytes(); hdCache_.erase(it); }
        }

        if (!thumbCache_.contains(key)) {
            thumbCache_.insert(key, thumb);
            thumbBytes_ += thumb.sizeInBytes();
            thumbLru_.removeAll(key);
            thumbLru_.prepend(key);
            while (thumbBytes_ > kMaxThumbBytes && !thumbLru_.isEmpty()) {
                const QString evict = thumbLru_.takeLast();
                auto it = thumbCache_.find(evict);
                if (it != thumbCache_.end()) { thumbBytes_ -= it.value().sizeInBytes(); thumbCache_.erase(it); }
            }
        }
    }
    return img;
}

QImage KairoArtCache::getThumb(const QString& trackId) {
    if (trackId.isEmpty()) return {};
    const QString key = trackId.section('?', 0, 0);

    {
        QMutexLocker lk(&mutex_);
        if (missingArt_.contains(key)) return {};
        auto it = thumbCache_.find(key);
        if (it != thumbCache_.end()) {
            thumbLru_.removeAll(key);
            thumbLru_.prepend(key);
            return it.value();
        }
        auto hIt = hdCache_.find(key);
        if (hIt != hdCache_.end()) {
            QImage th = hIt.value();
            lk.unlock();
            if (th.width() > 180 || th.height() > 180) {
                th = th.scaled(180, 180, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
            }
            QMutexLocker lk2(&mutex_);
            if (!thumbCache_.contains(key)) {
                thumbCache_.insert(key, th);
                thumbBytes_ += th.sizeInBytes();
            }
            thumbLru_.removeAll(key);
            thumbLru_.prepend(key);
            while (thumbBytes_ > kMaxThumbBytes && !thumbLru_.isEmpty()) {
                const QString evict = thumbLru_.takeLast();
                auto it = thumbCache_.find(evict);
                if (it != thumbCache_.end()) { thumbBytes_ -= it.value().sizeInBytes(); thumbCache_.erase(it); }
            }
            return th;
        }
    }

    // Never hold mutex_ during disk I/O or decode
    std::vector<uint8_t> bytes;
    std::string mime;
    if (!fetcher_ || !fetcher_(key.toStdString(), bytes, mime, true) || bytes.empty()) {
        QMutexLocker lk(&mutex_);
        missingArt_.insert(key);
        return {};
    }

    QImage img = decodeScaledImage(bytes, 180, Qt::KeepAspectRatioByExpanding);
    if (img.isNull()) {
        QMutexLocker lk(&mutex_);
        missingArt_.insert(key);
        return {};
    }

    {
        QMutexLocker lk(&mutex_);
        if (auto old = thumbCache_.find(key); old != thumbCache_.end()) thumbBytes_ -= old.value().sizeInBytes();
        thumbCache_.insert(key, img);
        thumbBytes_ += img.sizeInBytes();
        thumbLru_.removeAll(key);
        thumbLru_.prepend(key);
        while (thumbBytes_ > kMaxThumbBytes && !thumbLru_.isEmpty()) {
            const QString evict = thumbLru_.takeLast();
            auto it = thumbCache_.find(evict);
            if (it != thumbCache_.end()) { thumbBytes_ -= it.value().sizeInBytes(); thumbCache_.erase(it); }
        }
    }
    return img;
}

QImage KairoArtCache::boxBlur3PassWithAura(const QImage& input, int radius, const QColor& c1, const QColor& c2) {
    if (input.isNull() || radius <= 0) return input;
    QImage img = input.convertToFormat(QImage::Format_RGBA8888);
    const int w = img.width();
    const int h = img.height();
    std::vector<uint8_t> a(static_cast<size_t>(w * h * 4));
    std::vector<uint8_t> b(static_cast<size_t>(w * h * 4));
    std::copy_n(img.constBits(), a.size(), a.begin());

    const int diam = radius * 2 + 1;
    for (int pass = 0; pass < 3; ++pass) {
        for (int y = 0; y < h; ++y) {
            const uint8_t* row = a.data() + static_cast<size_t>(y * w * 4);
            uint8_t* dstRow = b.data() + static_cast<size_t>(y * w * 4);
            int r = 0, g = 0, bl = 0;
            for (int dx = -radius; dx <= radius; ++dx) {
                int sx = std::clamp(dx, 0, w - 1);
                r  += row[sx * 4];
                g  += row[sx * 4 + 1];
                bl += row[sx * 4 + 2];
            }
            for (int x = 0; x < w; ++x) {
                dstRow[x * 4]     = static_cast<uint8_t>(r / diam);
                dstRow[x * 4 + 1] = static_cast<uint8_t>(g / diam);
                dstRow[x * 4 + 2] = static_cast<uint8_t>(bl / diam);
                dstRow[x * 4 + 3] = 255;

                int xOut = std::clamp(x - radius, 0, w - 1);
                int xIn  = std::clamp(x + radius + 1, 0, w - 1);
                r  += row[xIn * 4]     - row[xOut * 4];
                g  += row[xIn * 4 + 1] - row[xOut * 4 + 1];
                bl += row[xIn * 4 + 2] - row[xOut * 4 + 2];
            }
        }
        for (int x = 0; x < w; ++x) {
            int r = 0, g = 0, bl = 0;
            for (int dy = -radius; dy <= radius; ++dy) {
                int sy = std::clamp(dy, 0, h - 1);
                size_t idx = static_cast<size_t>((sy * w + x) * 4);
                r  += b[idx];
                g  += b[idx + 1];
                bl += b[idx + 2];
            }
            for (int y = 0; y < h; ++y) {
                size_t didx = static_cast<size_t>((y * w + x) * 4);
                a[didx]     = static_cast<uint8_t>(r / diam);
                a[didx + 1] = static_cast<uint8_t>(g / diam);
                a[didx + 2] = static_cast<uint8_t>(bl / diam);
                a[didx + 3] = 255;

                int yOut = std::clamp(y - radius, 0, h - 1);
                int yIn  = std::clamp(y + radius + 1, 0, h - 1);
                size_t oidx = static_cast<size_t>((yOut * w + x) * 4);
                size_t iidx = static_cast<size_t>((yIn  * w + x) * 4);
                r  += b[iidx]     - b[oidx];
                g  += b[iidx + 1] - b[oidx + 1];
                bl += b[iidx + 2] - b[oidx + 2];
            }
        }
    }

    // Lush vivid atmospheric backdrop (Android v0.6.19-alpha parity):
    // Keep rich album colors saturated (1.38x) with subtle dual-aura bloom & highlight clamp,
    // and let NowPlayingView.qml layer its clean scrim according to npBackgroundStyle.
    // Includes 2x2 Bayer ordered dithering (±0.5 LSB) to prevent 8-bit dark banding.
    static constexpr double kBayer2x2[2][2] = {
        { -0.375,  0.125 },
        {  0.375, -0.125 }
    };
    const double c1r = c1.redF(), c1g = c1.greenF(), c1b = c1.blueF();
    const double c2r = c2.redF(), c2g = c2.greenF(), c2b = c2.blueF();

    QImage out(w, h, QImage::Format_RGBA8888);
    uint8_t* dst = out.bits();
    for (int y = 0; y < h; ++y) {
        const double v = static_cast<double>(y) / std::max(1, h - 1);
        for (int x = 0; x < w; ++x) {
            const double u = static_cast<double>(x) / std::max(1, w - 1);
            const size_t idx = static_cast<size_t>((y * w + x) * 4);
            double r  = a[idx] / 255.0;
            double g  = a[idx + 1] / 255.0;
            double bl = a[idx + 2] / 255.0;

            // Saturation lift (keeps pastel/dark covers atmospheric & alive)
            const double lum = 0.2126 * r + 0.7152 * g + 0.0722 * bl;
            r  = std::clamp(lum + (r  - lum) * 1.38, 0.0, 1.0);
            g  = std::clamp(lum + (g  - lum) * 1.38, 0.0, 1.0);
            bl = std::clamp(lum + (bl - lum) * 1.38, 0.0, 1.0);

            // Soft dual harmonic corner aura (subtle depth without washing out art)
            const double d1 = (u - 0.22) * (u - 0.22) + (v - 0.28) * (v - 0.28);
            const double d2 = (u - 0.80) * (u - 0.80) + (v - 0.76) * (v - 0.76);
            const double w1 = std::exp(-d1 * 3.8) * 0.22;
            const double w2 = std::exp(-d2 * 4.2) * 0.20;
            r  = r  * (1.0 - w1 * 0.45) + c1r * w1;
            g  = g  * (1.0 - w1 * 0.45) + c1g * w1;
            bl = bl * (1.0 - w1 * 0.45) + c1b * w1;
            r  = r  * (1.0 - w2 * 0.45) + c2r * w2;
            g  = g  * (1.0 - w2 * 0.45) + c2g * w2;
            bl = bl * (1.0 - w2 * 0.45) + c2b * w2;

            // Gentle highlight roll-off so white covers still read cleanly under scrim
            const double outLum = 0.2126 * r + 0.7152 * g + 0.0722 * bl;
            if (outLum > 0.62) {
                const double scale = (0.62 + (outLum - 0.62) * 0.35) / outLum;
                r *= scale; g *= scale; bl *= scale;
            }
            const double vignette = 1.0 - 0.24 * v;
            r = std::clamp(r * vignette, 0.0, 1.0);
            g = std::clamp(g * vignette, 0.0, 1.0);
            bl = std::clamp(bl * vignette, 0.0, 1.0);

            const double dither = kBayer2x2[y & 1][x & 1];
            dst[idx]     = static_cast<uint8_t>(std::clamp(std::round(r  * 255.0 + dither), 0.0, 255.0));
            dst[idx + 1] = static_cast<uint8_t>(std::clamp(std::round(g  * 255.0 + dither), 0.0, 255.0));
            dst[idx + 2] = static_cast<uint8_t>(std::clamp(std::round(bl * 255.0 + dither), 0.0, 255.0));
            dst[idx + 3] = 255;
        }
    }
    return out;
}

QImage KairoArtCache::getBlurred(const QString& trackId) {
    if (trackId.isEmpty()) return {};
    const QString key = trackId.section('?', 0, 0);

    {
        QMutexLocker lk(&mutex_);
        if (missingArt_.contains(key)) return {};
        auto it = blurCache_.find(key);
        if (it != blurCache_.end()) {
            blurLru_.removeAll(key);
            blurLru_.prepend(key);
            return it.value();
        }
    }

    QImage art = getThumb(key);
    if (art.isNull()) return {};

    QColor c1, c2;
    extractAccentColors(art, c1, c2);

    // Pre-blur at widescreen 16:9 (160x90 = 57.6 KB each) — zero live GPU blur passes per frame!
    const int cw = std::max(1, static_cast<int>(art.width() * 0.84));
    const int ch = std::max(1, static_cast<int>(art.height() * 0.84));
    QImage zoomed = art.copy((art.width() - cw) / 2, (art.height() - ch) / 2, cw, ch);
    QImage small = zoomed.scaled(160, 90, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
    if (small.width() != 160 || small.height() != 90) {
        small = small.copy((small.width() - 160) / 2, (small.height() - 90) / 2, 160, 90);
    }
    QImage blurred = boxBlur3PassWithAura(small, 12, c1, c2);

    {
        QMutexLocker lk(&mutex_);
        if (auto old = blurCache_.find(key); old != blurCache_.end()) blurBytes_ -= old.value().sizeInBytes();
        blurCache_.insert(key, blurred);
        blurBytes_ += blurred.sizeInBytes();
        blurLru_.removeAll(key);
        blurLru_.prepend(key);
        while (blurBytes_ > kMaxBlurBytes && !blurLru_.isEmpty()) {
            const QString evict = blurLru_.takeLast();
            auto it = blurCache_.find(evict);
            if (it != blurCache_.end()) { blurBytes_ -= it.value().sizeInBytes(); blurCache_.erase(it); }
        }
    }
    return blurred;
}

void KairoArtCache::trimMemory(const QString& keepTrackId) {
    const QString keepKey = keepTrackId.section('?', 0, 0);
    QMutexLocker lk(&mutex_);
    auto trimMap = [&](QHash<QString, QImage>& map, QStringList& lru, qsizetype& bytes) {
        if (!keepKey.isEmpty() && map.contains(keepKey)) {
            QImage saved = map.value(keepKey);
            map.clear(); lru.clear();
            map.insert(keepKey, saved);
            lru.append(keepKey);
            bytes = saved.sizeInBytes();
        } else {
            map.clear(); lru.clear(); bytes = 0;
        }
    };
    trimMap(thumbCache_, thumbLru_, thumbBytes_);
    trimMap(hdCache_, hdLru_, hdBytes_);
    trimMap(blurCache_, blurLru_, blurBytes_);
}

void KairoArtCache::extractAccentColors(const QImage& img, QColor& c1, QColor& c2) {
    QColor vib;
    extractAccentColors(img, c1, c2, vib);
}

void KairoArtCache::extractAccentColors(const QImage& img, QColor& c1, QColor& c2, QColor& vibrantAccent, double* outLuminance) {
    // Atmospheric slate fallback for dark/monochrome covers
    c1 = QColor(112, 130, 158);
    c2 = QColor(68, 84, 112);
    vibrantAccent = QColor(242, 107, 58);
    if (outLuminance) *outLuminance = 0.08;
    if (img.isNull()) return;

    QImage tiny = img.scaled(32, 32, Qt::IgnoreAspectRatio, Qt::SmoothTransformation)
                     .convertToFormat(QImage::Format_RGBA8888);
    double sumLum = 0.0;
    double binW[24]{};
    double binSin[24]{};
    double binCos[24]{};
    double binC[24]{};
    int chromaticPixels = 0;

    constexpr double kPi = 3.14159265358979323846;
    const uint8_t* bits = tiny.constBits();
    const int bpl = tiny.bytesPerLine();
    for (int y = 0; y < 32; ++y) {
        const uint8_t* row = bits + y * bpl;
        for (int x = 0; x < 32; ++x) {
            const int r = row[x * 4];
            const int g = row[x * 4 + 1];
            const int b = row[x * 4 + 2];
            const double rl = srgbToLinear(r / 255.0);
            const double gl = srgbToLinear(g / 255.0);
            const double bl = srgbToLinear(b / 255.0);
            sumLum += 0.2126 * rl + 0.7152 * gl + 0.0722 * bl;

            // sRGB linear -> OKLab perceptual histogram
            const double l = std::cbrt(0.4122214708 * rl + 0.5363325363 * gl + 0.0514459929 * bl);
            const double m = std::cbrt(0.2119034982 * rl + 0.6806995451 * gl + 0.1073969566 * bl);
            const double s = std::cbrt(0.0883024619 * rl + 0.2817188376 * gl + 0.6299787005 * bl);
            const double okL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
            const double okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
            const double okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
            const double okC = std::sqrt(okA * okA + okB * okB);

            if (okL < 0.16 || okL > 0.94 || okC < 0.045) continue;

            const double hRad = std::atan2(okB, okA);
            double hDeg = (hRad * 180.0 / kPi) + 360.0;
            while (hDeg >= 360.0) hDeg -= 360.0;
            const int bin = std::clamp(static_cast<int>(hDeg / 15.0), 0, 23);

            const double chromaW = std::clamp(okC / 0.18, 0.15, 1.80);
            const double lightW = std::clamp(1.0 - std::abs(okL - 0.56) * 1.15, 0.25, 1.0);
            const double centerW = (x >= 5 && x <= 26 && y >= 5 && y <= 26) ? 1.25 : 0.75;
            const double w = chromaW * lightW * centerW;

            binW[bin] += w;
            binSin[bin] += w * std::sin(hRad);
            binCos[bin] += w * std::cos(hRad);
            binC[bin] += w * okC;
            ++chromaticPixels;
        }
    }

    if (outLuminance) {
        *outLuminance = std::clamp(sumLum / (32.0 * 32.0), 0.0, 1.0);
    }

    if (chromaticPixels < 28) return;

    int bestBin = -1;
    double bestSmooth = -1.0;
    for (int i = 0; i < 24; ++i) {
        const int prev = (i + 23) % 24;
        const int next = (i + 1) % 24;
        const double smooth = binW[i] + 0.5 * (binW[prev] + binW[next]);
        if (smooth > bestSmooth) {
            bestSmooth = smooth;
            bestBin = i;
        }
    }
    if (bestBin < 0 || bestSmooth < 3.5) return;

    const int pB = (bestBin + 23) % 24;
    const int nB = (bestBin + 1) % 24;
    const double totalSin = binSin[bestBin] + 0.5 * (binSin[pB] + binSin[nB]);
    const double totalCos = binCos[bestBin] + 0.5 * (binCos[pB] + binCos[nB]);
    const double totalC = binC[bestBin] + 0.5 * (binC[pB] + binC[nB]);
    const double totalW = binW[bestBin] + 0.5 * (binW[pB] + binW[nB]);
    if (totalW <= 1e-6) return;

    const double domRad = std::atan2(totalSin, totalCos);
    double hDeg = domRad * 180.0 / kPi;
    if (hDeg < 0.0) hDeg += 360.0;
    const double coverChroma = totalC / totalW;

    double baseL = 0.67;
    double maxC = 0.19;
    if (hDeg < 42.0 || hDeg >= 315.0) { baseL = 0.65; maxC = 0.21; }
    else if (hDeg < 75.0)              { baseL = 0.70; maxC = 0.19; }
    else if (hDeg < 115.0)             { baseL = 0.76; maxC = 0.16; }
    else if (hDeg < 170.0)             { baseL = 0.71; maxC = 0.17; }
    else if (hDeg < 215.0)             { baseL = 0.73; maxC = 0.15; }
    else                               { baseL = 0.67; maxC = 0.19; }
    const double targetC = std::clamp(coverChroma * 1.18, 0.11, maxC);

    const QColor bgObsidian(13, 14, 17);
    double curL = baseL;
    QColor chosen = vibrantAccent;
    for (int step = 0; step < 8; ++step) {
        const QColor cand = oklchToColorClamped(curL, targetC, domRad);
        chosen = cand;
        if (contrastRatio(cand, bgObsidian) >= 4.6) break;
        curL = std::min(0.80, curL + 0.02);
    }
    vibrantAccent = chosen;

    // Harmonic aura colors c1 / c2 for backdrop
    c1 = oklchToColorClamped(std::clamp(baseL - 0.12, 0.42, 0.62), std::min(targetC, 0.17), domRad);
    int secondBin = -1;
    double secondScore = -1.0;
    for (int i = 0; i < 24; ++i) {
        const int dist = std::min(std::abs(i - bestBin), 24 - std::abs(i - bestBin));
        if (dist < 3) continue;
        if (binW[i] > secondScore) {
            secondScore = binW[i];
            secondBin = i;
        }
    }
    if (secondBin >= 0 && secondScore >= 2.0) {
        const double sRad = std::atan2(binSin[secondBin], binCos[secondBin]);
        c2 = oklchToColorClamped(0.46, 0.13, sRad);
    } else {
        c2 = oklchToColorClamped(0.40, std::min(targetC * 0.85, 0.14), domRad + 0.65);
    }
}

KairoArtProvider::KairoArtProvider(KairoArtCache* cache) : cache_(cache) {}

QQuickImageResponse* KairoArtProvider::requestImageResponse(const QString& id, const QSize& requestedSize) {
    if (id == QStringLiteral("__glow")) {
        return new SyncDoneResponse(KairoArtCache::whiteWordGlowTexture());
    }
    const bool isCircle = id.contains(QStringLiteral("?circle"));
    const bool isHd = isCircle || id.contains(QStringLiteral("?hd"));
    QImage cached;
    bool knownMissing = false;
    if (cache_ && cache_->tryGetCachedArt(id, isHd, cached, knownMissing)) {
        if (knownMissing || cached.isNull()) {
            return new SyncDoneResponse(KairoArtCache::musicNotePlaceholder());
        }
        if (isCircle) {
            cached = toCircularLabel(cached);
        } else if (!isHd && requestedSize.isValid() && requestedSize.width() > 0 && requestedSize.height() > 0
            && requestedSize.width() < cached.width() && requestedSize.height() < cached.height()) {
            cached = cached.scaled(requestedSize, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
        }
        return new SyncDoneResponse(std::move(cached));
    }
    return new AsyncArtResponse(cache_, id, requestedSize, false, isHd, isCircle);
}

KairoBlurProvider::KairoBlurProvider(KairoArtCache* cache) : cache_(cache) {}

QQuickImageResponse* KairoBlurProvider::requestImageResponse(const QString& id, const QSize& requestedSize) {
    QImage cached;
    bool knownMissing = false;
    if (cache_ && cache_->tryGetCachedBlurred(id, cached, knownMissing)) {
        if (knownMissing || cached.isNull()) {
            QImage bg(16, 16, QImage::Format_RGBA8888);
            bg.fill(QColor(13, 14, 17));
            return new SyncDoneResponse(std::move(bg));
        }
        return new SyncDoneResponse(std::move(cached));
    }
    return new AsyncArtResponse(cache_, id, requestedSize, true, false);
}

// ── KairoNetArtCache & KairoNetImageProvider (WinHTTP Schannel) ───────

namespace {

class AsyncNetArtResponse : public QQuickImageResponse, public QRunnable {
public:
    AsyncNetArtResponse(KairoNetArtCache* cache, QThreadPool* pool, QString url, QSize reqSize)
        : cache_(cache), url_(std::move(url)), reqSize_(reqSize) {
        setAutoDelete(false);
        (pool ? pool : QThreadPool::globalInstance())->start(this);
    }

    void run() override {
        QImage img;
        if (cache_) {
            img = cache_->getNetImage(url_);
            if (!img.isNull() && reqSize_.isValid() && reqSize_.width() > 0 && reqSize_.height() > 0
                && reqSize_.width() < img.width() && reqSize_.height() < img.height()) {
                img = img.scaled(reqSize_, Qt::KeepAspectRatio, Qt::SmoothTransformation);
            }
        }
        {
            QMutexLocker lk(&resMutex_);
            result_ = std::move(img);
        }
        emit finished();
    }

    QQuickTextureFactory* textureFactory() const override {
        QMutexLocker lk(&resMutex_);
        return result_.isNull() ? nullptr : QQuickTextureFactory::textureFactoryForImage(result_);
    }

private:
    KairoNetArtCache* cache_;
    QString url_;
    QSize reqSize_;
    mutable QMutex resMutex_;
    QImage result_;
};

} // namespace

KairoNetArtCache::KairoNetArtCache(NetFetchFn fetcher)
    : fetcher_(std::move(fetcher)) {}

bool KairoNetArtCache::tryGetCached(const QString& url, QImage& out, bool& isKnownMissing) {
    isKnownMissing = false;
    if (url.isEmpty()) { isKnownMissing = true; return true; }
    QMutexLocker lk(&mutex_);
    if (failedUrls_.contains(url)) { isKnownMissing = true; return true; }
    auto it = cache_.find(url);
    if (it != cache_.end()) {
        lru_.removeAll(url);
        lru_.prepend(url);
        out = it.value();
        return true;
    }
    return false;
}

QImage KairoNetArtCache::getNetImage(const QString& url) {
    if (url.isEmpty()) return {};
    {
        QMutexLocker lk(&mutex_);
        if (failedUrls_.contains(url)) return {};
        auto it = cache_.find(url);
        if (it != cache_.end()) {
            lru_.removeAll(url);
            lru_.prepend(url);
            return it.value();
        }
    }
    std::vector<uint8_t> bytes;
    constexpr size_t kMaxRemoteBytes = 4 * 1024 * 1024; // 4 MiB payload guard
    if (!fetcher_ || !fetcher_(url.toStdString(), bytes) || bytes.empty() || bytes.size() > kMaxRemoteBytes) {
        QMutexLocker lk(&mutex_);
        if (failedUrls_.size() >= kMaxFailedUrls) failedUrls_.clear();
        failedUrls_.insert(url);
        return {};
    }
    QImage img = decodeScaledImage(bytes, 256, Qt::KeepAspectRatio);
    if (img.isNull()) {
        QMutexLocker lk(&mutex_);
        if (failedUrls_.size() >= kMaxFailedUrls) failedUrls_.clear();
        failedUrls_.insert(url);
        return {};
    }
    {
        QMutexLocker lk(&mutex_);
        if (auto old = cache_.find(url); old != cache_.end()) bytes_ -= old.value().sizeInBytes();
        cache_.insert(url, img);
        bytes_ += img.sizeInBytes();
        lru_.removeAll(url);
        lru_.prepend(url);
        while (bytes_ > kMaxNetBytes && !lru_.isEmpty()) {
            const QString evict = lru_.takeLast();
            auto it = cache_.find(evict);
            if (it != cache_.end()) { bytes_ -= it.value().sizeInBytes(); cache_.erase(it); }
        }
    }
    return img;
}

void KairoNetArtCache::trimMemory() {
    QMutexLocker lk(&mutex_);
    cache_.clear();
    lru_.clear();
    bytes_ = 0;
}

KairoNetImageProvider::KairoNetImageProvider(KairoNetArtCache* cache) : cache_(cache) {
    netPool_.setMaxThreadCount(8); // Bound concurrent WinHTTP TLS handshakes while keeping grids snappy
}

QQuickImageResponse* KairoNetImageProvider::requestImageResponse(const QString& id, const QSize& requestedSize) {
    const QString url = QUrl::fromPercentEncoding(id.toUtf8());
    if (!url.startsWith(QStringLiteral("http://"), Qt::CaseInsensitive) &&
        !url.startsWith(QStringLiteral("https://"), Qt::CaseInsensitive)) {
        return new SyncDoneResponse(QImage());
    }
    QImage cached;
    bool knownMissing = false;
    if (cache_ && cache_->tryGetCached(url, cached, knownMissing)) {
        return new SyncDoneResponse(knownMissing ? QImage() : std::move(cached));
    }
    return new AsyncNetArtResponse(cache_, &netPool_, url, requestedSize);
}

} // namespace kairo::qt
