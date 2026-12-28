#pragma once

#include <QColor>
#include <QQuickItem>
#include <QString>
#include <cstdint>
#include <vector>

namespace kairo::qt {

class KairoBlurredTextItem : public QQuickItem {
    Q_OBJECT
    Q_PROPERTY(QString text READ text WRITE setText NOTIFY textChanged)
    Q_PROPERTY(QString fontFamily READ fontFamily WRITE setFontFamily NOTIFY fontFamilyChanged)
    Q_PROPERTY(int fontPixelSize READ fontPixelSize WRITE setFontPixelSize NOTIFY fontPixelSizeChanged)
    Q_PROPERTY(QColor color READ color WRITE setColor NOTIFY colorChanged)
    Q_PROPERTY(int blurRadius READ blurRadius WRITE setBlurRadius NOTIFY blurRadiusChanged)
    Q_PROPERTY(qreal pad READ pad WRITE setPad NOTIFY padChanged)

public:
    explicit KairoBlurredTextItem(QQuickItem* parent = nullptr);

    QString text() const { return text_; }
    void setText(const QString& v);

    QString fontFamily() const { return fontFamily_; }
    void setFontFamily(const QString& f);

    int fontPixelSize() const { return fontPixelSize_; }
    void setFontPixelSize(int v);

    QColor color() const { return color_; }
    void setColor(const QColor& c);

    int blurRadius() const { return blurRadius_; }
    void setBlurRadius(int r);

    qreal pad() const { return pad_; }
    void setPad(qreal p);

signals:
    void textChanged();
    void fontFamilyChanged();
    void fontPixelSizeChanged();
    void colorChanged();
    void blurRadiusChanged();
    void padChanged();

protected:
    QSGNode* updatePaintNode(QSGNode* oldNode, UpdatePaintNodeData*) override;
    void geometryChange(const QRectF& newGeometry, const QRectF& oldGeometry) override;

private:
    QImage renderBlurredTexture() const;

    QString text_;
    QString fontFamily_{QStringLiteral("IBM Plex Sans")};
    int fontPixelSize_ = 28;
    QColor color_{0xe2, 0xe6, 0xf0};
    int blurRadius_ = 3;
    qreal pad_ = 12.0;

    bool dirty_ = true;
    int lastW_ = 0;
    int lastH_ = 0;
};

} // namespace kairo::qt
