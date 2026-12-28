#pragma once

#include <QColor>
#include <QString>
#include <QVariantMap>

namespace kairo::qt {

struct TonalPaletteResult {
    QColor bg;
    QColor surfaceContainerLow;
    QColor surfaceContainer;
    QColor surfaceContainerHigh;
    QColor secondaryContainer;
    QColor textOnSecondaryContainer;
    QColor primary;
    QColor textOnPrimary;
    QColor textPrimary;
    QColor textSecondary;
    QColor textMuted;
    QColor outlineSubtle;
    QColor outlineStrong;

    QVariantMap toVariantMap() const;
};

TonalPaletteResult buildTonalPalette(const QColor& seedAccent,
                                     const QString& styleArchitecture,
                                     const QString& surfaceTheme,
                                     const QString& borderStrength,
                                     const QString& glassLevel,
                                     bool dynamicSeed);

QString migrateStyleArchitecture(const QVariantMap& cfg);

double relativeLuminance(const QColor& c);
double contrastRatioWcag(const QColor& a, const QColor& b);

} // namespace kairo::qt
