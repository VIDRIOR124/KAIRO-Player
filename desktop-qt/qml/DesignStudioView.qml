import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

RowLayout {
    id: root
    spacing: 18

    property int studioTab: 0           // 0 Mundos | 1 Atmósfera | 2 Precisión
    property bool lightPreview: false
    property bool showAllPresets: false
    property string presetCat: "all"
    property real customHue: 0.04
    property real customSat: 0.76

    function hsvToHex(h, s, v) {
        var c = Qt.hsva(h, s, v, 1.0)
        return c.toString()
    }

    readonly property var visiblePresets: {
        var list = showAllPresets ? KairoTheme.presets : KairoTheme.presets.filter(function(p) { return KairoTheme.masterWorldIds.indexOf(p.id) >= 0 })
        if (showAllPresets && presetCat !== "all") {
            return list.filter(function(p) { return p.cat === presetCat })
        }
        return list
    }

    // ── LEFT: Sticky live interactive preview (verify Liquid Glass scrim on dark/light backdrop!) ──
    Item {
        Layout.preferredWidth: Math.min(390, Math.max(300, parent.width * 0.34))
        Layout.fillHeight: true

        ColumnLayout {
            anchors.fill: parent
            anchors.leftMargin: 24; anchors.topMargin: 20; anchors.bottomMargin: 96
            spacing: 12

            RowLayout {
                Layout.fillWidth: true
                Text {
                    text: KairoTheme.tr("design")
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.displayFont
                    font.pixelSize: Math.round(24 * KairoTheme.displayScale)
                    font.bold: true
                }
                Item { Layout.fillWidth: true }
                KairoButton {
                    variant: "subtle"
                    iconName: "restore"
                    label: KairoTheme.tr("restore")
                    buttonHeight: 30
                    onClicked: kairo.resetDesign()
                }
            }

            // Live Stage Card (with real 1/4-res glass blur backdrop!)
            Rectangle {
                Layout.fillWidth: true
                Layout.fillHeight: true
                radius: Math.max(6, KairoTheme.cardRadius)
                clip: true
                border.color: KairoTheme.borderSubtle; border.width: 1

                Item {
                    id: previewBg
                    anchors.fill: parent
                    Rectangle {
                        anchors.fill: parent
                        color: root.lightPreview ? "#e4e8f0" : KairoTheme.bg
                    }
                    Rectangle {
                        anchors.fill: parent
                        gradient: Gradient {
                            GradientStop { position: 0.0; color: root.lightPreview ? "#f1f3f7" : KairoTheme.bg }
                            GradientStop { position: 0.55; color: root.lightPreview ? "#dde3ef" : KairoTheme.surface }
                            GradientStop { position: 1.0; color: root.lightPreview ? "#c9d2e4" : Qt.rgba(KairoTheme.accent.r, KairoTheme.accent.g, KairoTheme.accent.b, 0.28) }
                        }
                    }
                    // High-contrast test shapes behind glass preview card
                    Rectangle { x: 24; y: 24; width: 92; height: 92; radius: 46; color: root.lightPreview ? "#ff6b35" : KairoTheme.accent; opacity: 0.72 }
                    Rectangle { x: parent.width - 120; y: 70; width: 100; height: 100; radius: 18; rotation: 18; color: root.lightPreview ? "#3b82f6" : "#5ca8ff"; opacity: 0.55 }
                }

                ColumnLayout {
                    anchors.fill: parent; anchors.margins: 18; spacing: 14

                    // Floating preview surface (tests zero-compiler mipmap glass + adaptive scrim!)
                    KairoSurface {
                        Layout.fillWidth: true; Layout.preferredHeight: 170
                        isFloating: true; backdropRoot: previewBg; baseColor: KairoTheme.surfaceElev
                        ColumnLayout {
                            anchors.fill: parent; anchors.margins: 14; spacing: 10; z: 4
                            RowLayout {
                                spacing: 12
                                Rectangle {
                                    width: 64; height: 64
                                    radius: KairoTheme.npArtworkStyle === "circle" ? 32 : (KairoTheme.npArtworkStyle === "square" ? 2 : KairoTheme.artworkRadius)
                                    color: KairoTheme.accent; clip: true
                                    Image {
                                        anchors.fill: parent
                                        source: kairo.currentTrackId.length > 0 ? ("image://kairo-art/" + kairo.currentTrackId) : ""
                                        fillMode: Image.PreserveAspectCrop; asynchronous: true
                                        visible: kairo.currentTrackId.length > 0 && status === Image.Ready
                                    }
                                    KairoIcon { anchors.centerIn: parent; name: "disc"; size: 28; color: KairoTheme.accentOnFill; visible: kairo.currentTrackId.length === 0 }
                                }
                                ColumnLayout {
                                    Layout.fillWidth: true; spacing: 3
                                    Text {
                                        text: kairo.currentTrackId.length > 0 ? kairo.title : "Studio Reference"
                                        color: KairoTheme.textPrimary
                                        font.family: KairoTheme.displayFont
                                        font.pixelSize: Math.round(15 * KairoTheme.displayScale)
                                        font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true
                                    }
                                    Text {
                                        text: kairo.currentTrackId.length > 0 ? kairo.artist : "24-bit / 192 kHz · FLAC"
                                        color: KairoTheme.textSecondary
                                        font.family: KairoTheme.uiFont; font.pixelSize: 12; elide: Text.ElideRight; Layout.fillWidth: true
                                    }
                                    Row {
                                        spacing: 6
                                        Rectangle {
                                            height: 16; radius: 2; color: "#142a1d"; border.color: KairoTheme.accentBitPerfect; implicitWidth: 52
                                            Text { anchors.centerIn: parent; text: "● BP"; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 8; font.bold: true }
                                        }
                                        Rectangle {
                                            height: 16; radius: 2; color: "#2b2310"; border.color: KairoTheme.accentDsd; implicitWidth: 46
                                            Text { anchors.centerIn: parent; text: "◆ DSD"; color: KairoTheme.accentDsd; font.family: KairoTheme.monoFont; font.pixelSize: 8; font.bold: true }
                                        }
                                    }
                                }
                            }
                            KairoSeekbar { Layout.fillWidth: true; value: 0.62; interactive: false }
                            RowLayout {
                                Layout.alignment: Qt.AlignHCenter; spacing: 18
                                KairoIcon { name: "shuffle"; size: 15; color: KairoTheme.textMuted }
                                KairoIcon { name: "prev"; size: 18; color: KairoTheme.textPrimary }
                                Rectangle {
                                    width: 40; height: 40
                                    radius: KairoTheme.npPlayStyle === "block" ? 4 : 20
                                    color: KairoTheme.npPlayStyle === "minimal_icon" ? "transparent" : KairoTheme.accent
                                    KairoIcon { anchors.centerIn: parent; name: "play"; size: 18; color: KairoTheme.npPlayStyle === "minimal_icon" ? KairoTheme.accent : KairoTheme.accentOnFill }
                                }
                                KairoIcon { name: "next"; size: 18; color: KairoTheme.textPrimary }
                                KairoIcon { name: "repeat"; size: 15; color: KairoTheme.textMuted }
                            }
                        }
                    }

                    // Active summary tokens
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: sumTxt.implicitHeight + 18
                        baseColor: KairoTheme.surface
                        Text {
                            id: sumTxt; anchors.fill: parent; anchors.margins: 9; wrapMode: Text.WordWrap
                            text: "Mundo: " + KairoTheme.surfaceTheme + " · Material: " + KairoTheme.surfaceMaterial
                                + "\nFuente: " + KairoTheme.fontFamilyId + " · Íconos: " + KairoTheme.npIconPack
                                + "\nBarra: " + KairoTheme.npSeekbarStyle + " (" + Math.round(KairoTheme.npSeekbarThickness) + " px) · Radio: " + Math.round(KairoTheme.cornerRadius) + " px"
                            color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 10
                        }
                    }

                    Item { Layout.fillHeight: true }

                    // Test glass contrast on dark vs light backdrop
                    Rectangle {
                        Layout.alignment: Qt.AlignHCenter
                        height: 30; radius: 15; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderStrong
                        implicitWidth: pvLbl.implicitWidth + 24
                        Text { id: pvLbl; anchors.centerIn: parent; text: root.lightPreview ? "Fondo claro (prueba scrim)" : "Fondo oscuro (prueba scrim)"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 11; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.lightPreview = !root.lightPreview }
                    }
                }
            }
        }
    }

    // ── RIGHT: 3 Progressive tabs (Mundos | Atmósfera | Precisión) ──
    ColumnLayout {
        Layout.fillWidth: true; Layout.fillHeight: true
        Layout.rightMargin: 24; Layout.topMargin: 20; Layout.bottomMargin: 96
        spacing: 12

        KairoSurface {
            Layout.fillWidth: true; height: 40; customRadius: Math.max(6, KairoTheme.controlRadius)
            RowLayout {
                anchors.fill: parent; anchors.margins: 4; spacing: 4
                Repeater {
                    model: ["Mundos", "Atmósfera", "Precisión"]
                    Rectangle {
                        readonly property bool sel: root.studioTab === index
                        Layout.fillWidth: true; Layout.fillHeight: true; radius: Math.max(4, KairoTheme.controlRadius - 2)
                        color: sel ? KairoTheme.accent : "transparent"
                        Text { anchors.centerIn: parent; text: modelData; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: sel }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.studioTab = index }
                    }
                }
            }
        }

        ScrollView {
            Layout.fillWidth: true; Layout.fillHeight: true; clip: true; contentWidth: availableWidth

            ColumnLayout {
                width: parent.width; spacing: 14

                // ── TAB 0: MUNDOS (6 Master Worlds + expandable 34-preset drawer) ──
                ColumnLayout {
                    visible: root.studioTab === 0
                    Layout.fillWidth: true; spacing: 10

                    // 4 Closed Style Architectures (core system contract)
                    Text {
                        text: KairoTheme.tr("architectures")
                        color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 0.9
                    }

                    GridLayout {
                        Layout.fillWidth: true; columns: 2; columnSpacing: 10; rowSpacing: 10
                        Repeater {
                            model: KairoTheme.styleArchitectures
                            Rectangle {
                                readonly property bool sel: KairoTheme.style_architecture === modelData.id
                                Layout.fillWidth: true; height: 84; radius: Math.max(6, Math.min(16, modelData.r))
                                color: modelData.low
                                border.color: sel ? KairoTheme.accent : (KairoTheme.tonal_containment ? "transparent" : KairoTheme.borderSubtle)
                                border.width: sel ? 2 : 1
                                ColumnLayout {
                                    anchors.fill: parent; anchors.margins: 12; spacing: 6
                                    RowLayout {
                                        Layout.fillWidth: true; spacing: 8
                                        Text { text: modelData.name; color: "#f1efea"; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true; Layout.fillWidth: true; elide: Text.ElideRight }
                                        KairoIcon { visible: sel; name: "checkCircle"; size: 16; filled: true; color: KairoTheme.accent }
                                    }
                                    Text {
                                        text: (kairo.language === "en" ? modelData.sub_en : modelData.sub)
                                        color: "#c2c6d1"; font.family: KairoTheme.uiFont; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true
                                    }
                                    // Mini 5-step tonal ladder swatch
                                    Row {
                                        spacing: 4
                                        Rectangle { width: 18; height: 8; radius: 3; color: modelData.bg }
                                        Rectangle { width: 18; height: 8; radius: 3; color: modelData.low }
                                        Rectangle { width: 18; height: 8; radius: 3; color: modelData.mid }
                                        Rectangle { width: 18; height: 8; radius: 3; color: modelData.high }
                                        Rectangle { width: 22; height: 8; radius: 3; color: modelData.acc }
                                    }
                                }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.applyStyleArchitecture(modelData.id) }
                            }
                        }
                    }

                    // Glass level selector (flat | frosted | liquid) shown when Liquid Glass architecture is active
                    RowLayout {
                        visible: KairoTheme.is_glass
                        Layout.fillWidth: true; spacing: 8
                        Text { text: KairoTheme.tr("glass_level"); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                        Item { Layout.fillWidth: true }
                        Repeater {
                            model: KairoTheme.glassLevels
                            KairoButton {
                                variant: KairoTheme.glass_level === modelData.id ? "primary" : "subtle"
                                iconName: modelData.id === "flat" ? "contrast" : (modelData.id === "frosted" ? "blurOn" : "autoAwesome")
                                label: kairo.language === "en" ? modelData.label_en : modelData.label
                                buttonHeight: 28
                                onClicked: kairo.updateDesign({ glassLevel: modelData.id })
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; Layout.topMargin: 6
                        Text { text: root.showAllPresets ? "COLECCIONES Y SEMILLAS (35)" : "COLECCIONES DESTACADAS"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                        Item { Layout.fillWidth: true }
                        KairoButton {
                            variant: "tonal"
                            iconName: root.showAllPresets ? "chevronDown" : "explore"
                            label: root.showAllPresets ? "Ocultar catálogo" : "Ver 35 semillas"
                            buttonHeight: 28
                            onClicked: root.showAllPresets = !root.showAllPresets
                        }
                    }

                    Flickable {
                        visible: root.showAllPresets
                        Layout.fillWidth: true; Layout.preferredHeight: 30; clip: true; contentWidth: pcRow.implicitWidth
                        Row {
                            id: pcRow; spacing: 6
                            Repeater {
                                model: KairoTheme.presetCategories
                                Rectangle {
                                    readonly property bool sel: root.presetCat === modelData.k
                                    height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: pcTx.implicitWidth + 16
                                    Text { id: pcTx; anchors.centerIn: parent; text: modelData.label; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.presetCat = modelData.k }
                                }
                            }
                        }
                    }

                    GridLayout {
                        Layout.fillWidth: true; columns: 2; columnSpacing: 10; rowSpacing: 10
                        Repeater {
                            model: root.visiblePresets
                            Rectangle {
                                readonly property bool sel: KairoTheme.presetId === modelData.id
                                Layout.fillWidth: true; height: 74; radius: Math.max(4, Math.min(12, modelData.r))
                                color: modelData.surf; border.color: sel ? modelData.acc : KairoTheme.borderSubtle; border.width: sel ? 2 : 1
                                RowLayout {
                                    anchors.fill: parent; anchors.margins: 12; spacing: 10
                                    Rectangle { width: 32; height: 32; radius: Math.max(2, Math.min(8, modelData.r * 0.5)); color: modelData.bg; border.color: modelData.acc; border.width: 2; Rectangle { anchors.centerIn: parent; width: 10; height: 10; radius: 5; color: modelData.acc } }
                                    ColumnLayout {
                                        Layout.fillWidth: true; spacing: 2
                                        Text { text: modelData.name; color: "#f1efea"; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                        Text { text: modelData.sub; color: "#c2c6d1"; font.family: KairoTheme.uiFont; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true }
                                    }
                                }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.applyDesignPreset(modelData.id) }
                            }
                        }
                    }
                }

                // ── TAB 1: ATMÓSFERA (Materiales, 15 superficies, OKLCH Dinámico, Swatches, Blur & Parallax) ──
                ColumnLayout {
                    visible: root.studioTab === 1
                    Layout.fillWidth: true; spacing: 12

                    Text { text: "MATERIAL TRANSLÚCIDO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.materials
                            Rectangle {
                                readonly property bool sel: KairoTheme.surfaceMaterial === modelData.id
                                height: 30; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: mtTx.implicitWidth + 20
                                Text { id: mtTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ surfaceMaterial: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Tinte de cristal (contraste)"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 165 }
                        Slider { Layout.fillWidth: true; from: 0; to: 1; value: KairoTheme.glassTintLevel; onMoved: kairo.updateDesign({ glassTintLevel: value }) }
                        Text { text: Math.round(KairoTheme.glassTintLevel * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 42; horizontalAlignment: Text.AlignRight }
                    }

                    Text { text: "15 MUNDOS DE SUPERFICIE"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.surfaceWorlds
                            Rectangle {
                                readonly property bool sel: KairoTheme.surfaceTheme === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: swTx.implicitWidth + 18
                                Text { id: swTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ surfaceTheme: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Color automático de carátula (OKLCH 24-bin)"; color: KairoTheme.textPrimary; font.pixelSize: 12; font.bold: true; Layout.fillWidth: true }
                        Rectangle {
                            height: 28; radius: KairoTheme.controlRadius; color: kairo.dynamicAccent ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 110
                            Text { anchors.centerIn: parent; text: kairo.dynamicAccent ? "DINÁMICO: ON" : "DINÁMICO: OFF"; color: kairo.dynamicAccent ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setDynamicAccent(!kairo.dynamicAccent) }
                        }
                    }

                    Row {
                        spacing: 8
                        Repeater {
                            model: KairoTheme.accentSwatches
                            Rectangle {
                                width: 28; height: 28; radius: 14; color: modelData
                                border.color: (!kairo.dynamicAccent && KairoTheme.cfg.accentHex === modelData) ? "#ffffff" : "#40000000"
                                border.width: (!kairo.dynamicAccent && KairoTheme.cfg.accentHex === modelData) ? 2.5 : 1
                                MouseArea {
                                    anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                    onClicked: { kairo.setDynamicAccent(false); kairo.updateDesign({ accentHex: modelData, presetId: "custom" }) }
                                }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Tono acento (Hue)"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 165 }
                        Slider {
                            Layout.fillWidth: true; from: 0; to: 1; value: root.customHue
                            onMoved: { root.customHue = value; kairo.setDynamicAccent(false); kairo.updateDesign({ accentHex: root.hsvToHex(value, root.customSat, 0.92), presetId: "custom" }) }
                        }
                        Text { text: Math.round(root.customHue * 360) + "°"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 42; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Saturación acento"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 165 }
                        Slider {
                            Layout.fillWidth: true; from: 0.2; to: 1.0; value: root.customSat
                            onMoved: { root.customSat = value; kairo.setDynamicAccent(false); kairo.updateDesign({ accentHex: root.hsvToHex(root.customHue, value, 0.92), presetId: "custom" }) }
                        }
                        Text { text: Math.round(root.customSat * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 42; horizontalAlignment: Text.AlignRight }
                    }

                    Text { text: "FONDO DE NOW PLAYING"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.npBackgroundStyles
                            Rectangle {
                                readonly property bool sel: KairoTheme.npBackgroundStyle === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: nbgTx.implicitWidth + 16
                                Text { id: nbgTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npBackgroundStyle: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Fuerza de bordes:"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        Repeater {
                            model: KairoTheme.borderStrengths
                            Rectangle {
                                readonly property bool sel: KairoTheme.borderStrength === modelData.id
                                height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: bsTx.implicitWidth + 14
                                Text { id: bsTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ borderStrength: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Blur de fondo Now Playing"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 165 }
                        Slider { Layout.fillWidth: true; from: 0; to: 1; value: KairoTheme.npBlurIntensity; onMoved: kairo.updateDesign({ npBlurIntensity: value }) }
                        Text { text: Math.round(KairoTheme.npBlurIntensity * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 42; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Intensidad Parallax (cursor)"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 165 }
                        Slider { Layout.fillWidth: true; from: 0.2; to: 1.4; value: KairoTheme.npParallaxStrength; onMoved: kairo.updateDesign({ npParallaxStrength: value }) }
                        Text { text: Math.round(KairoTheme.npParallaxStrength * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 42; horizontalAlignment: Text.AlignRight }
                    }
                    Flow {
                        Layout.fillWidth: true; spacing: 8
                        Rectangle {
                            height: 28; radius: 4; color: KairoTheme.npBlurReactive ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 138
                            Text { anchors.centerIn: parent; text: KairoTheme.npBlurReactive ? "Blur reactivo: ON" : "Blur reactivo: OFF"; color: KairoTheme.npBlurReactive ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npBlurReactive: !KairoTheme.npBlurReactive }) }
                        }
                        Rectangle {
                            height: 28; radius: 4; color: KairoTheme.npParallaxEnabled ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 118
                            Text { anchors.centerIn: parent; text: KairoTheme.npParallaxEnabled ? "Parallax: ON" : "Parallax: OFF"; color: KairoTheme.npParallaxEnabled ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npParallaxEnabled: !KairoTheme.npParallaxEnabled }) }
                        }
                        Rectangle {
                            height: 28; radius: 4; color: kairo.showObi ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 130
                            Text { anchors.centerIn: parent; text: kairo.showObi ? "Bandas Obi: ON" : "Bandas Obi: OFF"; color: kairo.showObi ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setShowObi(!kairo.showObi) }
                        }
                        Rectangle {
                            height: 28; radius: 4; color: kairo.lyricsStyle === "dynamic" ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 146
                            Text { anchors.centerIn: parent; text: kairo.lyricsStyle === "dynamic" ? "Letras: Dinámicas" : "Letras: Básicas"; color: kairo.lyricsStyle === "dynamic" ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setLyricsStyle(kairo.lyricsStyle === "dynamic" ? "basic" : "dynamic") }
                        }
                    }
                }

                // ── TAB 2: PRECISIÓN (9 fuentes, 8 íconos, 10 layouts, 12 barras, escalas & radios) ──
                ColumnLayout {
                    visible: root.studioTab === 2
                    Layout.fillWidth: true; spacing: 12

                    Text { text: "9 TIPOGRAFÍAS (Display · UI siempre legible)"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.fonts
                            Rectangle {
                                readonly property bool sel: KairoTheme.fontFamilyId === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: fnTx.implicitWidth + 18
                                Text { id: fnTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ fontFamilyId: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    Text { text: "8 PACKS DE ÍCONOS"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.iconPacks
                            Rectangle {
                                readonly property bool sel: KairoTheme.npIconPack === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: ipTx.implicitWidth + 18
                                Text { id: ipTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npIconPack: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    Text { text: "10 LAYOUTS DE NOW PLAYING"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.npLayouts
                            Rectangle {
                                readonly property bool sel: KairoTheme.npLayoutStyle === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: lyTx.implicitWidth + 18
                                Text { id: lyTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npLayoutStyle: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    Text { text: "12 ESTILOS DE BARRA DE REPRODUCCIÓN"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Flow {
                        Layout.fillWidth: true; spacing: 6
                        Repeater {
                            model: KairoTheme.seekbarStyles
                            Rectangle {
                                readonly property bool sel: KairoTheme.npSeekbarStyle === modelData.id
                                height: 28; radius: KairoTheme.controlRadius; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; implicitWidth: sbTx.implicitWidth + 18
                                Text { id: sbTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npSeekbarStyle: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Grosor barra"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 120 }
                        Slider { Layout.fillWidth: true; from: 2; to: 10; stepSize: 0.5; value: KairoTheme.npSeekbarThickness; onMoved: kairo.updateDesign({ npSeekbarThicknessDp: value }) }
                        Text { text: KairoTheme.npSeekbarThickness.toFixed(1) + " px"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 50; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Radio de esquinas"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 120 }
                        Slider { Layout.fillWidth: true; from: 0; to: 24; stepSize: 1; value: KairoTheme.cornerRadius; onMoved: kairo.updateDesign({ cornerRadiusDp: value, presetId: "custom" }) }
                        Text { text: Math.round(KairoTheme.cornerRadius) + " px"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 50; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Escala portada"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 120 }
                        Slider { Layout.fillWidth: true; from: 0.8; to: 1.25; stepSize: 0.05; value: KairoTheme.npArtworkScale; onMoved: kairo.updateDesign({ npArtworkScale: value }) }
                        Text { text: Math.round(KairoTheme.npArtworkScale * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 50; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Escala controles"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 120 }
                        Slider { Layout.fillWidth: true; from: 0.8; to: 1.25; stepSize: 0.05; value: KairoTheme.npControlsScale; onMoved: kairo.updateDesign({ npControlsScale: value }) }
                        Text { text: Math.round(KairoTheme.npControlsScale * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 50; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        Layout.fillWidth: true; spacing: 10
                        Text { text: "Escala texto NP"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 120 }
                        Slider { Layout.fillWidth: true; from: 0.85; to: 1.25; stepSize: 0.05; value: KairoTheme.npTextScale; onMoved: kairo.updateDesign({ npTextScale: value }) }
                        Text { text: Math.round(KairoTheme.npTextScale * 100) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 50; horizontalAlignment: Text.AlignRight }
                    }
                    RowLayout {
                        spacing: 8
                        Text { text: "Portada:"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        Repeater {
                            model: KairoTheme.npArtworkStyles
                            Rectangle {
                                readonly property bool sel: KairoTheme.npArtworkStyle === modelData.id
                                height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: asTx.implicitWidth + 14
                                Text { id: asTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npArtworkStyle: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }
                    RowLayout {
                        spacing: 8
                        Text { text: "Botón Play:"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        Repeater {
                            model: KairoTheme.npPlayStyles
                            Rectangle {
                                readonly property bool sel: KairoTheme.npPlayStyle === modelData.id
                                height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: psTx.implicitWidth + 14
                                Text { id: psTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npPlayStyle: modelData.id, presetId: "custom" }) }
                            }
                        }
                    }
                    RowLayout {
                        spacing: 8
                        Text { text: "Animaciones:"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        Repeater {
                            model: KairoTheme.animationModes
                            Rectangle {
                                readonly property bool sel: KairoTheme.animationsMode === modelData.id
                                height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: amTx.implicitWidth + 14
                                Text { id: amTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ animationsMode: modelData.id }) }
                            }
                        }
                    }
                    RowLayout {
                        spacing: 8
                        Rectangle {
                            height: 28; radius: 4; color: KairoTheme.showPlayingEqBars ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 138
                            Text { anchors.centerIn: parent; text: KairoTheme.showPlayingEqBars ? "Barras EQ lista: ON" : "Barras EQ lista: OFF"; color: KairoTheme.showPlayingEqBars ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ showPlayingEqBars: !KairoTheme.showPlayingEqBars }) }
                        }
                        Rectangle {
                            height: 28; radius: 4; color: KairoTheme.showQualityBadges ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: 146
                            Text { anchors.centerIn: parent; text: KairoTheme.showQualityBadges ? "Badges calidad: ON" : "Badges calidad: OFF"; color: KairoTheme.showQualityBadges ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ showQualityBadges: !KairoTheme.showQualityBadges }) }
                        }
                    }
                    RowLayout {
                        spacing: 8
                        Text { text: "Densidad lista:"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        Repeater {
                            model: [{ k: "compact", l: "Compacta" }, { k: "comfortable", l: "Cómoda" }, { k: "spacious", l: "Amplia" }]
                            Rectangle {
                                readonly property bool sel: KairoTheme.listDensity === modelData.k
                                height: 26; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: dnTx.implicitWidth + 16
                                Text { id: dnTx; anchors.centerIn: parent; text: modelData.l; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: sel }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ listDensity: modelData.k }) }
                            }
                        }
                    }
                }
            }
        }
    }
}
