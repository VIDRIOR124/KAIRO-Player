#pragma once

#include <QColor>
#include <QElapsedTimer>
#include <QImage>
#include <QMetaObject>
#include <QQuickItem>
#include <array>
#include <functional>
#include <vector>

namespace kairo::qt {

using WaveformSampleFn = std::function<std::array<float, 64>()>;

class KairoWaveformItem : public QQuickItem {
    Q_OBJECT
    Q_PROPERTY(bool active READ active WRITE setActive NOTIFY activeChanged)
    Q_PROPERTY(bool playing READ playing WRITE setPlaying NOTIFY playingChanged)
    Q_PROPERTY(QColor color1 READ color1 WRITE setColor1 NOTIFY color1Changed)
    Q_PROPERTY(QColor color2 READ color2 WRITE setColor2 NOTIFY color2Changed)

public:
    explicit KairoWaveformItem(QQuickItem* parent = nullptr);

    static void setSampleProvider(WaveformSampleFn fn);

    bool active() const { return active_; }
    void setActive(bool v);

    bool playing() const { return playing_; }
    void setPlaying(bool v);

    QColor color1() const { return color1_; }
    void setColor1(const QColor& c);

    QColor color2() const { return color2_; }
    void setColor2(const QColor& c);

    Q_INVOKABLE void stepFrame();

signals:
    void activeChanged();
    void playingChanged();
    void color1Changed();
    void color2Changed();

protected:
    QSGNode* updatePaintNode(QSGNode* oldNode, UpdatePaintNodeData*) override;
    void itemChange(ItemChange change, const ItemChangeData& value) override;

private:
    void stepAnimation(double dtSec);
    void renderBlurredFrame();

    bool active_ = true;
    bool playing_ = false;
    bool frameDirty_ = true;
    QColor color1_{230, 92, 46};
    QColor color2_{56, 201, 118};

    QElapsedTimer frameClock_;
    double phase_ = 0.0;
    std::array<float, 64> smooth_{};
    std::array<float, 64> target_{};
    std::array<float, 64> envLut_{};

    static constexpr int kTexW = 192;
    static constexpr int kTexH = 96;
    QImage frameImg_;
    std::vector<uint8_t> blurScratch_;

    static WaveformSampleFn s_sampleProvider_;
};

} // namespace kairo::qt
