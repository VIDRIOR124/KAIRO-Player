#include "kairo_blurred_text_item.h"

#include <QFont>
#include <QFontMetricsF>
#include <QImage>
#include <QPainter>
#include <QQuickWindow>
#include <QSGSimpleTextureNode>
#include <QSGTexture>
#include <QTextLayout>
#include <QTextLine>
#include <QTextOption>
#include <algorithm>
#include <cmath>

namespace kairo::qt {

namespace {

void boxBlurPremul(QImage& img, std::vector<uint8_t>& scratch, int radius) {
    if (radius <= 0 || img.isNull()) return;
    const int w = img.width();
    const int h = img.height();
    const int bpl = img.bytesPerLine();
    const size_t needed = static_cast<size_t>(w * h * 4);
    if (scratch.size() < needed) scratch.resize(needed);

    uint8_t* px = img.bits();
    uint8_t* tmp = scratch.data();
    const int diam = radius * 2 + 1;

    for (int y = 0; y < h; ++y) {
        const uint8_t* row = px + static_cast<size_t>(y * bpl);
        uint8_t* dstRow = tmp + static_cast<size_t>(y * w * 4);
        int sr = 0, sg = 0, sb = 0, sa = 0;
        for (int dx = -radius; dx <= radius; ++dx) {
            const int sx = std::clamp(dx, 0, w - 1);
            const size_t i = static_cast<size_t>(sx * 4);
            sr += row[i];
            sg += row[i + 1];
            sb += row[i + 2];
            sa += row[i + 3];
        }
        for (int x = 0; x < w; ++x) {
            const size_t d = static_cast<size_t>(x * 4);
            dstRow[d]     = static_cast<uint8_t>(sr / diam);
            dstRow[d + 1] = static_cast<uint8_t>(sg / diam);
            dstRow[d + 2] = static_cast<uint8_t>(sb / diam);
            dstRow[d + 3] = static_cast<uint8_t>(sa / diam);

            const int xOut = std::clamp(x - radius, 0, w - 1);
            const int xIn  = std::clamp(x + radius + 1, 0, w - 1);
            sr += row[xIn * 4]     - row[xOut * 4];
            sg += row[xIn * 4 + 1] - row[xOut * 4 + 1];
            sb += row[xIn * 4 + 2] - row[xOut * 4 + 2];
            sa += row[xIn * 4 + 3] - row[xOut * 4 + 3];
        }
    }

    for (int x = 0; x < w; ++x) {
        int sr = 0, sg = 0, sb = 0, sa = 0;
        for (int dy = -radius; dy <= radius; ++dy) {
            const int sy = std::clamp(dy, 0, h - 1);
            const size_t i = static_cast<size_t>((sy * w + x) * 4);
            sr += tmp[i];
            sg += tmp[i + 1];
            sb += tmp[i + 2];
            sa += tmp[i + 3];
        }
        for (int y = 0; y < h; ++y) {
            uint8_t* dst = px + static_cast<size_t>(y * bpl + x * 4);
            dst[0] = static_cast<uint8_t>(sr / diam);
            dst[1] = static_cast<uint8_t>(sg / diam);
            dst[2] = static_cast<uint8_t>(sb / diam);
            dst[3] = static_cast<uint8_t>(sa / diam);

            const int yOut = std::clamp(y - radius, 0, h - 1);
            const int yIn  = std::clamp(y + radius + 1, 0, h - 1);
            const size_t o = static_cast<size_t>((yOut * w + x) * 4);
            const size_t n = static_cast<size_t>((yIn  * w + x) * 4);
            sr += tmp[n]     - tmp[o];
            sg += tmp[n + 1] - tmp[o + 1];
            sb += tmp[n + 2] - tmp[o + 2];
            sa += tmp[n + 3] - tmp[o + 3];
        }
    }
}

} // namespace

KairoBlurredTextItem::KairoBlurredTextItem(QQuickItem* parent)
    : QQuickItem(parent) {
    setFlag(ItemHasContents, true);
}

void KairoBlurredTextItem::setText(const QString& v) {
    if (text_ == v) return;
    text_ = v;
    dirty_ = true;
    emit textChanged();
    update();
}

void KairoBlurredTextItem::setFontFamily(const QString& f) {
    if (fontFamily_ == f) return;
    fontFamily_ = f;
    dirty_ = true;
    emit fontFamilyChanged();
    update();
}

void KairoBlurredTextItem::setFontPixelSize(int v) {
    if (fontPixelSize_ == v) return;
    fontPixelSize_ = v;
    dirty_ = true;
    emit fontPixelSizeChanged();
    update();
}

void KairoBlurredTextItem::setColor(const QColor& c) {
    if (color_ == c) return;
    color_ = c;
    dirty_ = true;
    emit colorChanged();
    update();
}

void KairoBlurredTextItem::setBlurRadius(int r) {
    const int clamped = std::clamp(r, 1, 10);
    if (blurRadius_ == clamped) return;
    blurRadius_ = clamped;
    dirty_ = true;
    emit blurRadiusChanged();
    update();
}

void KairoBlurredTextItem::setPad(qreal p) {
    if (qFuzzyCompare(pad_, p)) return;
    pad_ = p;
    dirty_ = true;
    emit padChanged();
    update();
}

void KairoBlurredTextItem::geometryChange(const QRectF& newGeometry, const QRectF& oldGeometry) {
    QQuickItem::geometryChange(newGeometry, oldGeometry);
    const int nw = qRound(newGeometry.width());
    const int nh = qRound(newGeometry.height());
    if (nw != lastW_ || nh != lastH_) {
        lastW_ = nw;
        lastH_ = nh;
        dirty_ = true;
        update();
    }
}

QImage KairoBlurredTextItem::renderBlurredTexture() const {
    const double iw = width();
    const double ih = height();
    const int texW = std::clamp(qRound(iw * 0.45), 2, 512);
    const int texH = std::clamp(qRound(ih * 0.45), 2, 160);

    QImage img(texW, texH, QImage::Format_RGBA8888_Premultiplied);
    img.fill(Qt::transparent);

    if (text_.isEmpty() || iw < 4.0 || ih < 4.0) return img;

    {
        QPainter p(&img);
        p.setRenderHint(QPainter::Antialiasing, true);
        p.setRenderHint(QPainter::TextAntialiasing, true);
        const double sx = texW / iw;
        const double sy = texH / ih;
        p.scale(sx, sy);

        QFont font(fontFamily_.isEmpty() ? QStringLiteral("IBM Plex Sans") : fontFamily_);
        font.setPixelSize(std::max(8, fontPixelSize_));
        font.setBold(true);
        p.setFont(font);
        p.setPen(color_);

        const qreal lineW = std::max(10.0, iw - 2.0 * pad_);
        QTextOption opt;
        opt.setWrapMode(QTextOption::WordWrap);
        QTextLayout layout(text_, font);
        layout.setTextOption(opt);

        const QFontMetricsF fm(font);
        const qreal lineAdvance = fm.height() * 1.24;
        qreal y = pad_;
        layout.beginLayout();
        while (true) {
            QTextLine line = layout.createLine();
            if (!line.isValid()) break;
            line.setLineWidth(lineW);
            line.setPosition(QPointF(pad_, y));
            y += lineAdvance;
        }
        layout.endLayout();
        layout.draw(&p, QPointF(0.0, 0.0));
    }

    std::vector<uint8_t> scratch;
    boxBlurPremul(img, scratch, blurRadius_);
    boxBlurPremul(img, scratch, blurRadius_);
    return img;
}

QSGNode* KairoBlurredTextItem::updatePaintNode(QSGNode* oldNode, UpdatePaintNodeData*) {
    if (text_.isEmpty() || width() < 2.0 || height() < 2.0 || !window()) {
        delete oldNode;
        return nullptr;
    }

    auto* node = static_cast<QSGSimpleTextureNode*>(oldNode);
    if (!node) {
        node = new QSGSimpleTextureNode();
        node->setOwnsTexture(true);
        node->setFiltering(QSGTexture::Linear);
        dirty_ = true;
    }

    if (dirty_ || !node->texture()) {
        QImage img = renderBlurredTexture();
        QSGTexture* tex = window()->createTextureFromImage(img, QQuickWindow::TextureHasAlphaChannel);
        node->setTexture(tex);
        dirty_ = false;
    }

    node->setRect(boundingRect());
    return node;
}

} // namespace kairo::qt
