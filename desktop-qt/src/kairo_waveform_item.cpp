#include "kairo_waveform_item.h"

#include <QLinearGradient>
#include <QPainter>
#include <QPainterPath>
#include <QQuickWindow>
#include <QScreen>
#include <QSGSimpleTextureNode>
#include <QSGTexture>
#include <QWindow>
#include <algorithm>
#include <cmath>

namespace kairo::qt {

WaveformSampleFn KairoWaveformItem::s_sampleProvider_ = nullptr;

void KairoWaveformItem::setSampleProvider(WaveformSampleFn fn) {
    s_sampleProvider_ = std::move(fn);
}

namespace {

// Fast O(1)-per-pixel separable box blur on premultiplied RGBA8888.
// Running on 192x96 takes ~0.08 ms on CPU and produces silky Gaussian-like glow
// when combined with hardware bilinear upscaling.
void fastBoxBlurPremul(QImage& img, std::vector<uint8_t>& scratch, int radius) {
    if (radius <= 0 || img.isNull()) return;
    const int w = img.width();
    const int h = img.height();
    const int bpl = img.bytesPerLine();
    const size_t needed = static_cast<size_t>(w * h * 4);
    if (scratch.size() < needed) scratch.resize(needed);

    uint8_t* px = img.bits();
    uint8_t* tmp = scratch.data();
    const int diam = radius * 2 + 1;

    // Horizontal running-sum pass: px -> tmp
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

    // Vertical running-sum pass: tmp -> px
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

void drawRibbonLayer(
    QPainter& p,
    int w,
    int h,
    float ampScale,
    float phaseOffset,
    double phase,
    const std::array<float, 64>& smooth,
    const std::array<float, 64>& envLut,
    const QColor& c1,
    const QColor& c2,
    float fillAlpha,
    float strokeAlpha,
    float strokeWidth,
    float yOffset)
{
    const float mid = h * 0.50f + yOffset;
    auto withAlpha = [](const QColor& c, float a) {
        QColor out(c);
        out.setAlphaF(std::clamp(static_cast<double>(a), 0.0, 1.0));
        return out;
    };

    QLinearGradient grad(0, 0, w, 0);
    grad.setColorAt(0.00, withAlpha(c1, 0.0f));
    grad.setColorAt(0.18, withAlpha(c1, fillAlpha));
    grad.setColorAt(0.50, withAlpha(c2, fillAlpha * 1.15f));
    grad.setColorAt(0.82, withAlpha(c1, fillAlpha));
    grad.setColorAt(1.00, withAlpha(c2, 0.0f));

    // Smooth symmetric ribbon filled path
    QPainterPath ribbon;
    float prevX = 0.0f;
    float prevY = mid;
    for (int i = 0; i < 64; ++i) {
        const float x = (i / 63.0f) * w;
        const float env = envLut[static_cast<size_t>(i)];
        const float mag = std::min(1.0f, std::abs(smooth[static_cast<size_t>(i)]) * 1.50f
                                             + 0.045f * static_cast<float>(std::abs(std::sin(phase + i * 0.25 + phaseOffset))));
        const float y = mid - std::max(1.2f, mag * h * ampScale * env);
        if (i == 0) {
            ribbon.moveTo(x, y);
        } else {
            ribbon.quadTo(prevX, y, (prevX + x) * 0.5f, y);
        }
        prevX = x;
        prevY = y;
    }
    ribbon.lineTo(prevX, prevY);

    for (int i = 63; i >= 0; --i) {
        const float x = (i / 63.0f) * w;
        const float env = envLut[static_cast<size_t>(i)];
        const float mag = std::min(1.0f, std::abs(smooth[static_cast<size_t>(i)]) * 1.50f
                                             + 0.045f * static_cast<float>(std::abs(std::sin(phase + i * 0.25 + phaseOffset))));
        const float y = mid + std::max(1.2f, mag * h * ampScale * env);
        ribbon.lineTo(x, y);
    }
    ribbon.closeSubpath();

    p.setPen(Qt::NoPen);
    p.setBrush(grad);
    p.drawPath(ribbon);

    // Soft wave centerline stroke (blurred right after this pass!)
    QPainterPath core;
    for (int i = 0; i < 64; ++i) {
        const float x = (i / 63.0f) * w;
        const float env = envLut[static_cast<size_t>(i)];
        const float y = mid + smooth[static_cast<size_t>(i)] * h * ampScale * 0.92f * env;
        if (i == 0) core.moveTo(x, y);
        else core.lineTo(x, y);
    }
    p.setBrush(Qt::NoBrush);
    // Match windows/ui/app.js:675 — stroke always uses c1 with soft alpha so no harsh stripe appears
    p.setPen(QPen(withAlpha(c1, strokeAlpha), strokeWidth, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
    p.drawPath(core);
}

} // namespace

KairoWaveformItem::KairoWaveformItem(QQuickItem* parent)
    : QQuickItem(parent),
      frameImg_(kTexW, kTexH, QImage::Format_RGBA8888_Premultiplied) {
    setFlag(ItemHasContents, true);
    frameImg_.fill(Qt::transparent);

    constexpr double kPi = 3.14159265358979323846;
    for (int i = 0; i < 64; ++i) {
        envLut_[static_cast<size_t>(i)] = static_cast<float>(std::sin((i / 63.0) * kPi));
    }
    frameClock_.start();
}

void KairoWaveformItem::setActive(bool v) {
    if (active_ == v) return;
    active_ = v;
    emit activeChanged();
    frameDirty_ = true;
    frameClock_.restart();
    update();
}

void KairoWaveformItem::setPlaying(bool v) {
    if (playing_ == v) return;
    playing_ = v;
    emit playingChanged();
    if (playing_) frameClock_.restart();
}

void KairoWaveformItem::setColor1(const QColor& c) {
    if (color1_ == c) return;
    color1_ = c;
    emit color1Changed();
    frameDirty_ = true;
    if (isVisible() && active_) update();
}

void KairoWaveformItem::setColor2(const QColor& c) {
    if (color2_ == c) return;
    color2_ = c;
    emit color2Changed();
    frameDirty_ = true;
    if (isVisible() && active_) update();
}

void KairoWaveformItem::itemChange(ItemChange change, const ItemChangeData& value) {
    QQuickItem::itemChange(change, value);
    if (change == ItemVisibleHasChanged && isVisible() && active_) {
        frameClock_.restart();
        update();
    }
}

void KairoWaveformItem::stepFrame() {
    const QQuickWindow* w = window();
    if (!w || !active_ || !playing_ || !isVisible() || w->visibility() == QWindow::Minimized) {
        return;
    }
    const double dt = std::clamp(frameClock_.nsecsElapsed() * 1e-9, 0.004, 0.05);
    frameClock_.restart();
    stepAnimation(dt);
    update();
}

void KairoWaveformItem::stepAnimation(double dtSec) {
    if (s_sampleProvider_) {
        target_ = s_sampleProvider_();
    }
    phase_ += dtSec * 1.35; // Consistent wave drift speed across 60Hz / 144Hz / 165Hz
    const float alpha = static_cast<float>(1.0 - std::exp(-dtSec * 12.0));
    for (int i = 0; i < 64; ++i) {
        smooth_[static_cast<size_t>(i)] +=
            (target_[static_cast<size_t>(i)] - smooth_[static_cast<size_t>(i)]) * alpha;
    }
    frameDirty_ = true;
}

void KairoWaveformItem::renderBlurredFrame() {
    frameImg_.fill(Qt::transparent);

    // Proportional match to windows/ui/app.js:685-686 on 192x96:
    // Pass 1: Wide volumetric cloud ribbon
    {
        QPainter p(&frameImg_);
        p.setRenderHint(QPainter::Antialiasing, true);
        drawRibbonLayer(p, kTexW, kTexH, 0.42f, 0.0f, phase_,
                        smooth_, envLut_, color1_, color2_,
                        0.34f, 0.22f, 1.4f, 0.0f);
    }
    fastBoxBlurPremul(frameImg_, blurScratch_, 7);
    fastBoxBlurPremul(frameImg_, blurScratch_, 7);

    // Pass 2: Soft inner luminous ribbon
    {
        QPainter p(&frameImg_);
        p.setRenderHint(QPainter::Antialiasing, true);
        drawRibbonLayer(p, kTexW, kTexH, 0.28f, 1.4f, phase_,
                        smooth_, envLut_, color1_, color2_,
                        0.26f, 0.35f, 1.3f, 1.2f);
    }
    fastBoxBlurPremul(frameImg_, blurScratch_, 3);
    fastBoxBlurPremul(frameImg_, blurScratch_, 3);
    frameDirty_ = false;
}

QSGNode* KairoWaveformItem::updatePaintNode(QSGNode* oldNode, UpdatePaintNodeData*) {
    if (!active_ || width() < 2.0 || height() < 2.0 || !window()) {
        delete oldNode;
        return nullptr;
    }

    auto* node = static_cast<QSGSimpleTextureNode*>(oldNode);
    if (!node) {
        node = new QSGSimpleTextureNode();
        node->setOwnsTexture(true);
        node->setFiltering(QSGTexture::Linear);
        frameDirty_ = true;
    }

    if (frameDirty_ || !node->texture()) {
        renderBlurredFrame();
        QSGTexture* tex = window()->createTextureFromImage(frameImg_, QQuickWindow::TextureHasAlphaChannel);
        node->setTexture(tex);
    }

    node->setRect(boundingRect());
    return node;
}

} // namespace kairo::qt
