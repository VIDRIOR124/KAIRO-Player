import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Rectangle {
    id: root
    color: KairoTheme.bg

    // Subtle test shapes so kairo_glass mipmap frosted glass is visibly exercised
    Item {
        id: glassBackdrop
        anchors.fill: parent
        visible: KairoTheme.is_glass
        Rectangle { x: width * 0.14; y: height * 0.16; width: 220; height: 220; radius: 110; color: KairoTheme.accent; opacity: 0.22 }
        Rectangle { x: width * 0.62; y: height * 0.42; width: 260; height: 260; radius: 48; rotation: 18; color: KairoTheme.accentPcm; opacity: 0.18 }
        Rectangle { x: width * 0.34; y: height * 0.68; width: 190; height: 190; radius: 95; color: KairoTheme.badgeSq; opacity: 0.18 }
    }

    ScrollView {
        anchors.fill: parent
        clip: true
        contentWidth: availableWidth

        ColumnLayout {
            width: root.width - 48
            x: 24
            y: 18
            spacing: 16

            // Header + active architecture badge
            RowLayout {
                Layout.fillWidth: true
                spacing: 12
                ColumnLayout {
                    spacing: 2
                    Text {
                        text: KairoTheme.tr("showcase_title")
                        color: KairoTheme.textPrimary
                        font.family: KairoTheme.displayFont
                        font.pixelSize: Math.round(24 * KairoTheme.displayScale)
                        font.bold: true
                    }
                    Text {
                        text: KairoTheme.style_architecture + " · " + kairo.language.toUpperCase() + " · glass=" + KairoTheme.glass_level + " · font=" + kairo.iconFontFamily
                        color: KairoTheme.textMuted
                        font.family: KairoTheme.monoFont
                        font.pixelSize: 11
                    }
                }
                Item { Layout.fillWidth: true }
                // 5-level Tonal Ladder Swatch Bar
                Row {
                    spacing: 6
                    Repeater {
                        model: [
                            { l: "bg",   c: KairoTheme.bg },
                            { l: "low",  c: KairoTheme.surface_container_low },
                            { l: "mid",  c: KairoTheme.surface_container },
                            { l: "high", c: KairoTheme.surface_container_high },
                            { l: "sec",  c: KairoTheme.secondary_container },
                            { l: "pri",  c: KairoTheme.accent }
                        ]
                        Column {
                            spacing: 2
                            Rectangle {
                                width: 42; height: 22; radius: KairoTheme.is_studio ? 3 : 8
                                color: modelData.c
                                border.width: 1; border.color: "#22ffffff"
                            }
                            Text {
                                anchors.horizontalCenter: parent.horizontalCenter
                                text: modelData.l; color: KairoTheme.textMuted
                                font.family: KairoTheme.monoFont; font.pixelSize: 8
                            }
                        }
                    }
                }
            }

            // Grid of the 10 key anatomical blocks
            GridLayout {
                Layout.fillWidth: true
                columns: 3
                columnSpacing: 14
                rowSpacing: 14

                // 1) Mini-rail Expanded & Collapsed
                KairoSurface {
                    Layout.fillWidth: true; Layout.preferredHeight: 204
                    baseColor: KairoTheme.surface_container_low
                    customRadius: KairoTheme.container_radius
                    isFloating: KairoTheme.is_glass
                    backdropRoot: glassBackdrop
                    RowLayout {
                        anchors.fill: parent; anchors.margins: 12; spacing: 10; z: 4
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 4
                            Text { text: "1. Rail / Nav"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                            KairoNavItem { useOverride: true; activeOverride: true;  iconName: "home";     label: KairoTheme.tr("home") }
                            KairoNavItem { useOverride: true; activeOverride: false; iconName: "disc";     label: KairoTheme.tr("albums") }
                            KairoNavItem { useOverride: true; activeOverride: false; iconName: "radio";    label: KairoTheme.tr("radio"); showDot: true; dotColor: KairoTheme.accentErrorInk }
                            KairoNavItem { useOverride: true; activeOverride: false; iconName: "headphones"; label: KairoTheme.tr("dac"); showDot: true }
                        }
                        Rectangle {
                            Layout.preferredWidth: 52; Layout.fillHeight: true
                            radius: KairoTheme.container_radius * 0.7; color: KairoTheme.bg
                            ColumnLayout {
                                anchors.fill: parent; anchors.margins: 6; spacing: 4
                                KairoNavItem { useOverride: true; activeOverride: true;  collapsed: true; iconName: "home" }
                                KairoNavItem { useOverride: true; activeOverride: false; collapsed: true; iconName: "music" }
                                KairoNavItem { useOverride: true; activeOverride: false; collapsed: true; iconName: "sliders"; showDot: true; dotColor: KairoTheme.accentPcm }
                                Item { Layout.fillHeight: true }
                            }
                        }
                    }
                }

                // 2) Buttons (Primary / Tonal / Subtle / Icon) + 3) Chips
                KairoSurface {
                    Layout.fillWidth: true; Layout.preferredHeight: 204
                    baseColor: KairoTheme.surface_container
                    customRadius: KairoTheme.container_radius
                    isFloating: KairoTheme.is_glass
                    backdropRoot: glassBackdrop
                    ColumnLayout {
                        anchors.fill: parent; anchors.margins: 14; spacing: 10; z: 4
                        Text { text: "2. Botones & 3. Iconografía"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                        Flow {
                            Layout.fillWidth: true; spacing: 8
                            KairoButton { variant: "primary"; iconName: "shuffle";    label: KairoTheme.tr("shuffle_hifi") }
                            KairoButton { variant: "tonal";   iconName: "folderPlus"; label: KairoTheme.tr("add_folder") }
                            KairoButton { variant: "subtle";  iconName: "refresh";    label: KairoTheme.tr("refresh") }
                            KairoButton { variant: "subtle";  iconName: "verified";   label: "WASAPI BP"; active: true }
                        }
                        Row {
                            spacing: 6
                            Repeater {
                                model: ["search", "heart", "queue", "lyrics", "sliders", "palette", "qrCode", "sync", "bolt"]
                                KairoButton {
                                    variant: index === 1 ? "tonal" : "icon"
                                    active: index === 1
                                    iconName: modelData
                                    filledIcon: index === 1
                                    buttonHeight: 34; iconSize: 16
                                    tooltipText: modelData
                                }
                            }
                        }
                        Flow {
                            Layout.fillWidth: true; spacing: 6
                            KairoButton { variant: "primary"; iconName: "explore"; label: "Música Libre"; buttonHeight: 28 }
                            KairoButton { variant: "tonal";   iconName: "dns";     label: "NAS"; buttonHeight: 28 }
                            KairoButton { variant: "subtle";  iconName: "code";    label: "JSON"; buttonHeight: 28 }
                        }
                    }
                }

                // 4) Empty State with Cookie12 shape
                KairoSurface {
                    Layout.fillWidth: true; Layout.preferredHeight: 204
                    baseColor: KairoTheme.surface_container
                    customRadius: KairoTheme.container_radius
                    KairoEmptyState {
                        anchors.fill: parent
                        iconName: "libraryMusic"
                        title: KairoTheme.tr("empty_lib_title")
                        subtitle: ""
                        actionLabel: KairoTheme.tr("add_folder")
                    }
                }

                // 5) Track Row Hi-Res / DSD + 6) EQ Slider
                KairoSurface {
                    Layout.fillWidth: true; Layout.columnSpan: 2; Layout.preferredHeight: 158
                    baseColor: KairoTheme.surface_container
                    customRadius: KairoTheme.container_radius
                    ColumnLayout {
                        anchors.fill: parent; anchors.margins: 14; spacing: 10; z: 4
                        Text { text: "5. Pista Hi-Res / DSD & 6. Slider Paramétrico"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                        Rectangle {
                            Layout.fillWidth: true; height: 50; radius: KairoTheme.is_studio ? 4 : 12
                            color: KairoTheme.secondary_container
                            RowLayout {
                                anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 12; spacing: 12
                                Rectangle {
                                    width: 36; height: 36; radius: KairoTheme.artwork_radius * 0.7; color: KairoTheme.bg
                                    KairoIcon { anchors.centerIn: parent; name: "disc"; size: 18; filled: true; color: KairoTheme.accent }
                                }
                                ColumnLayout {
                                    Layout.fillWidth: true; spacing: 1
                                    Text { text: "Night Drive (Master Tape)"; color: KairoTheme.text_on_secondary_container; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.weight: Font.DemiBold }
                                    Text { text: "KAIRO Reference · 24-bit / 192 kHz FLAC"; color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                                }
                                Rectangle {
                                    height: 18; radius: KairoTheme.is_studio ? 2 : 9; color: "#2f2612"; border.color: KairoTheme.accentDsd; border.width: 1
                                    implicitWidth: 66
                                    Text { anchors.centerIn: parent; text: "◆ DSD256"; color: KairoTheme.accentDsd; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                }
                                KairoIcon { name: "heartFilled"; filled: true; size: 16; color: KairoTheme.accent }
                                Text { text: "04:18"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                            }
                        }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 10
                            KairoIcon { name: "sliders"; size: 16; color: KairoTheme.accent }
                            Text { text: "FREQ 1.25 kHz · +3.5 dB · Q 1.41"; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                            KairoSeekbar { Layout.fillWidth: true; value: 0.64; playing: true; interactive: false }
                        }
                    }
                }

                // 7) Modal Card + Grouped Settings Card
                KairoSurface {
                    Layout.fillWidth: true; Layout.preferredHeight: 158
                    baseColor: KairoTheme.surface_container_high
                    customRadius: KairoTheme.container_radius
                    ColumnLayout {
                        anchors.fill: parent; anchors.margins: 14; spacing: 8; z: 4
                        RowLayout {
                            KairoIcon { name: "shield"; size: 16; filled: true; color: KairoTheme.accentBitPerfect }
                            Text { text: "7. Signal Path / Modal"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true; Layout.fillWidth: true }
                            Rectangle {
                                height: 18; radius: 9; color: "#13261b"; border.color: KairoTheme.accentBitPerfect; border.width: 1; implicitWidth: 52
                                Text { anchors.centerIn: parent; text: "● BP"; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                            }
                        }
                        Text { text: "SRC 24/192 › DSP 64-bit › WASAPI Excl."; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                        Item { Layout.fillHeight: true }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 8
                            Item { Layout.fillWidth: true }
                            KairoButton { variant: "subtle"; iconName: "close"; label: KairoTheme.tr("clear"); buttonHeight: 30 }
                            KairoButton { variant: "primary"; iconName: "check"; label: KairoTheme.tr("apply"); buttonHeight: 30 }
                        }
                    }
                }
            }

            // 8) Connected Floating Transport Pill showcase
            Item {
                Layout.fillWidth: true
                Layout.preferredHeight: 82
                FloatingPill {
                    anchors.centerIn: parent
                    width: Math.min(parent.width, 720)
                    backdropRoot: glassBackdrop
                    lyricsOpen: true
                }
            }
        }
    }
}
