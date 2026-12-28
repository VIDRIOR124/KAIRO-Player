import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts
import Kairo 1.0

Rectangle {
    id: root
    signal closeRequested()
    signal openDacRequested()
    signal openLrclibRequested()

    property bool open: false
    property real baseY: 36
    property bool waveEnabled: KairoTheme.npWaveformEnabled
    property string npMode: "lyrics" // "album" | "lyrics" | "queue"
    property bool volPopupOpen: false
    property bool styleMenuOpen: false
    property real pMouseX: 0.0
    property real pMouseY: 0.0

    // Active layout shorthand
    readonly property string layoutId: KairoTheme.npLayoutStyle
    readonly property bool isPosterBleed: layoutId === "immersive_bleed"
    readonly property bool isVinyl:       layoutId === "vinyl_stage"
    readonly property bool isCassette:    layoutId === "cassette_deck"
    readonly property bool isBento:       layoutId === "bento_studio"
    readonly property bool isCompactDeck: layoutId === "compact_deck"
    readonly property bool isCyberHud:    layoutId === "cyber_hud"
    readonly property bool isPixelRetro:  layoutId === "pixel_retro"
    readonly property bool isTonalPoster: layoutId === "tonal_poster"
    readonly property bool isSheetDrawer: layoutId === "sheet_drawer"
    readonly property real meterEnergy:   (KairoTheme.npBlurReactive && kairo.isPlaying && KairoTheme.animationsMode !== "reduced")
                                          ? Math.min(1.0, (kairo.meterRmsL + kairo.meterRmsR) * 0.65) : 0.0

    // Resolve artwork URL (supports real WinHTTP Radio favicons!)
    readonly property string coverSource: {
        if (kairo.isLiveRadio) return kairo.netImageUrl(kairo.activeRadioFavicon)
        if (kairo.currentTrackId.length > 0 && kairo.currentHasArt) return "image://kairo-art/" + kairo.currentTrackId + "?hd"
        return ""
    }

    // A/B crossfading pre-blurred atmospheric backdrop (ZERO live GPU blur passes!)
    property bool useBlurA: true
    property string blurSourceA: ""
    property string blurSourceB: ""

    function applyBackdropSource(src) {
        if (src === (useBlurA ? blurSourceA : blurSourceB)) return
        if (useBlurA) { blurSourceB = src; useBlurA = false }
        else          { blurSourceA = src; useBlurA = true }
    }

    Connections {
        target: kairo
        function onTrackChanged() {
            root.applyBackdropSource(kairo.currentTrackId.length > 0 ? ("image://kairo-blur/" + kairo.currentTrackId) : "")
        }
    }

    Component.onCompleted: {
        if (kairo.currentTrackId.length > 0) {
            blurSourceA = "image://kairo-blur/" + kairo.currentTrackId
            useBlurA = true
        }
    }

    onOpenChanged: {
        if (open) {
            userScrollGuardTimer.stop()
            kairo.forceSyncLyricsNow()
        }
    }

    function stepWaveform() { if (waveEnabled) waveform.stepFrame() }

    color: KairoTheme.npBackgroundStyle === "amoled_pure" ? "#000000" : KairoTheme.bg
    opacity: open ? 1.0 : 0.0
    y: open ? baseY : baseY + 26
    scale: open ? 1.0 : 0.985
    visible: open || opacity > 0.005
    focus: open
    clip: true

    Behavior on opacity { NumberAnimation { duration: KairoTheme.animationsMode === "reduced" ? 0 : 180; easing.type: Easing.OutCubic } }
    Behavior on y       { NumberAnimation { duration: KairoTheme.animationsMode === "reduced" ? 0 : 220; easing.type: Easing.OutCubic } }
    Behavior on scale   { NumberAnimation { duration: KairoTheme.animationsMode === "reduced" ? 0 : 220; easing.type: Easing.OutCubic } }

    Keys.onEscapePressed: root.closeRequested()

    // Parallax cursor tracker
    MouseArea {
        anchors.fill: parent
        hoverEnabled: true
        acceptedButtons: Qt.NoButton
        z: 0
        onPositionChanged: (m) => {
            if (!KairoTheme.npParallaxEnabled) return
            root.pMouseX = ((m.x / Math.max(1, width)) - 0.5) * 2.0
            root.pMouseY = ((m.y / Math.max(1, height)) - 0.5) * 2.0
        }
    }

    // ── 1. BACKGROUND LAYERS (6 styles + audio-reactive breathing + zero live blur!) ──
    Item {
        anchors.fill: parent
        z: 0

        // Gradient style fallback
        Rectangle {
            anchors.fill: parent
            visible: KairoTheme.npBackgroundStyle === "gradient"
            gradient: Gradient {
                GradientStop { position: 0.0; color: Qt.rgba(kairo.accent1.r, kairo.accent1.g, kairo.accent1.b, 0.42) }
                GradientStop { position: 0.55; color: Qt.rgba(kairo.accent2.r, kairo.accent2.g, kairo.accent2.b, 0.22) }
                GradientStop { position: 1.0; color: KairoTheme.bg }
            }
        }

        // Vivid pre-blurred atmospheric texture A/B
        Image {
            id: blurImgA
            objectName: "npBlurImg"
            anchors.fill: parent
            anchors.margins: -36
            source: (KairoTheme.npBackgroundStyle === "amoled_pure" || KairoTheme.npBackgroundStyle === "gradient") ? "" : root.blurSourceA
            fillMode: Image.PreserveAspectCrop
            asynchronous: true; cache: true; smooth: true
            readonly property real baseOp: KairoTheme.npBackgroundStyle === "blur_vivid" ? 0.78
                : (KairoTheme.npBackgroundStyle === "blur" ? 0.52
                   : (KairoTheme.npBackgroundStyle === "cyber_grid" ? 0.28 : 0.24))
            opacity: (root.useBlurA ? 1.0 : 0.0) * baseOp * Math.max(0.15, KairoTheme.npBlurIntensity)
            scale: (KairoTheme.npParallaxEnabled ? 1.07 : 1.02) + root.meterEnergy * 0.055
            visible: open || opacity > 0.005
            transform: Translate {
                x: KairoTheme.npParallaxEnabled ? -root.pMouseX * 16 * KairoTheme.npParallaxStrength : 0
                y: KairoTheme.npParallaxEnabled ? -root.pMouseY * 14 * KairoTheme.npParallaxStrength : 0
            }
            Behavior on opacity { NumberAnimation { duration: 600; easing.type: Easing.InOutQuad } }
        }
        Image {
            id: blurImgB
            anchors.fill: parent
            anchors.margins: -36
            source: (KairoTheme.npBackgroundStyle === "amoled_pure" || KairoTheme.npBackgroundStyle === "gradient") ? "" : root.blurSourceB
            fillMode: Image.PreserveAspectCrop
            asynchronous: true; cache: true; smooth: true
            readonly property real baseOp: blurImgA.baseOp
            opacity: (root.useBlurA ? 0.0 : 1.0) * baseOp * Math.max(0.15, KairoTheme.npBlurIntensity)
            scale: (KairoTheme.npParallaxEnabled ? 1.07 : 1.02) + root.meterEnergy * 0.055
            visible: open || opacity > 0.005
            transform: Translate {
                x: KairoTheme.npParallaxEnabled ? -root.pMouseX * 16 * KairoTheme.npParallaxStrength : 0
                y: KairoTheme.npParallaxEnabled ? -root.pMouseY * 14 * KairoTheme.npParallaxStrength : 0
            }
            Behavior on opacity { NumberAnimation { duration: 600; easing.type: Easing.InOutQuad } }
        }

        // Subtle poster tint fading completely to bokeh before right lyrics column (ZERO seam!)
        Item {
            anchors.fill: parent
            visible: root.isPosterBleed && root.coverSource.length > 0 && KairoTheme.npBackgroundStyle !== "amoled_pure"
            Image {
                anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom
                width: parent.width * 0.52
                source: root.coverSource
                fillMode: Image.PreserveAspectCrop; asynchronous: true; smooth: true
                opacity: 0.14
            }
            Rectangle {
                anchors.fill: parent
                gradient: Gradient {
                    orientation: Gradient.Horizontal
                    GradientStop { position: 0.00; color: "#120d0e11" }
                    GradientStop { position: 0.28; color: "#6a0d0e11" }
                    GradientStop { position: 0.52; color: "#ff0d0e11" }
                    GradientStop { position: 1.00; color: "#ff0d0e11" }
                }
                opacity: 0.85
            }
        }

        // Clean calibrated readability scrim (7-stop smooth vertical S-curve!)
        Rectangle {
            anchors.fill: parent
            visible: KairoTheme.npBackgroundStyle !== "amoled_pure"
            gradient: Gradient {
                GradientStop { position: 0.00; color: "#550d0e11" }
                GradientStop { position: 0.18; color: "#2a0d0e11" }
                GradientStop { position: 0.42; color: "#2e0d0e11" }
                GradientStop { position: 0.62; color: "#5a0d0e11" }
                GradientStop { position: 0.78; color: "#8c0d0e11" }
                GradientStop { position: 0.90; color: "#b80d0e11" }
                GradientStop { position: 1.00; color: "#d80d0e11" }
            }
        }

        // Cyber tactical grid background
        Canvas {
            anchors.fill: parent
            visible: KairoTheme.npBackgroundStyle === "cyber_grid" || root.isCyberHud
            opacity: 0.22
            onWidthChanged: requestPaint()
            onPaint: {
                var ctx = getContext("2d"); ctx.reset()
                ctx.strokeStyle = KairoTheme.accent.toString()
                ctx.lineWidth = 1
                var step = 44
                for (var x = 0; x < width; x += step) { ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, height); ctx.stroke() }
                for (var y = 0; y < height; y += step) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(width, y); ctx.stroke() }
            }
        }

        // CRT scanlines veil for retro presets
        Canvas {
            anchors.fill: parent
            visible: KairoTheme.npBackgroundStyle === "crt_scanlines" || root.isPixelRetro
            opacity: 0.22
            onPaint: {
                var ctx = getContext("2d"); ctx.reset()
                ctx.fillStyle = "#000000"
                for (var y = 0; y < height; y += 4) ctx.fillRect(0, y, width, 1.5)
            }
        }
    }

    // ── 2. Live volumetric audio waveform (zero CPU when hidden/paused) ──
    KairoWaveform {
        id: waveform
        objectName: "npWaveform"
        anchors.left: parent.left; anchors.right: parent.right
        y: Math.round(parent.height * 0.22)
        height: Math.round(parent.height * 0.64)
        active: root.visible && root.waveEnabled && KairoTheme.npWaveformEnabled && !root.isPixelRetro
        playing: kairo.isPlaying
        color1: kairo.accent1
        color2: kairo.accent2
        opacity: 0.80
        z: 1
    }

    // Cyber HUD corner reticles
    Item {
        anchors.fill: parent; anchors.margins: 18; visible: root.isCyberHud; z: 5
        Repeater {
            model: [[0,0,1,1],[1,0,-1,1],[0,1,1,-1],[1,1,-1,-1]]
            Item {
                x: modelData[0] === 0 ? 0 : parent.width - 24
                y: modelData[1] === 0 ? 0 : parent.height - 24
                width: 24; height: 24
                Rectangle { x: modelData[2] > 0 ? 0 : 22; y: 0; width: 2; height: 24; color: KairoTheme.accent }
                Rectangle { x: 0; y: modelData[3] > 0 ? 0 : 22; width: 24; height: 2; color: KairoTheme.accent }
            }
        }
    }

    // ── 3. Top utility bar (LRCLIB offset + Appearance + Wave + Collapse) ──
    Item {
        id: topBar
        anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right
        height: 54; z: 12

        // Left layout tag pill (in Cyber / Retro / Editorial modes)
        Rectangle {
            visible: root.isCyberHud || root.isPixelRetro || root.isTonalPoster || root.isCompactDeck
            anchors.left: parent.left; anchors.leftMargin: 24; anchors.verticalCenter: parent.verticalCenter
            height: 24; radius: root.isPixelRetro ? 0 : 3
            color: "#b012141a"; border.color: KairoTheme.accent; border.width: 1
            implicitWidth: ltTxt.implicitWidth + 16
            Text {
                id: ltTxt; anchors.centerIn: parent
                text: root.isCyberHud ? "HUD // TELEMETRY"
                    : (root.isPixelRetro ? "DECK 8-BIT"
                       : (root.isCompactDeck ? "CONSOLE REF." : "EDITORIAL EDITION"))
                color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0
            }
        }

        // Centered LRCLIB sync control
        Rectangle {
            anchors.centerIn: parent
            height: 28; radius: root.isPixelRetro ? 0 : 5
            color: "#b814161c"; border.color: "#2cffffff"; border.width: 1
            implicitWidth: syncRow.implicitWidth + 18
            Row {
                id: syncRow; anchors.centerIn: parent; spacing: 10
                Text {
                    text: "-0.5s"; color: smM.containsMouse ? "#ffffff" : KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10
                    MouseArea { id: smM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.adjustLyricOffset(-0.5) }
                }
                Text {
                    text: (kairo.lyricOffsetSec > 0 ? "+" : "") + kairo.lyricOffsetSec.toFixed(1) + "s"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.adjustLyricOffset(0) }
                }
                Text {
                    text: "+0.5s"; color: spM.containsMouse ? "#ffffff" : KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10
                    MouseArea { id: spM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.adjustLyricOffset(0.5) }
                }
                Rectangle { width: 1; height: 12; color: "#32ffffff"; anchors.verticalCenter: parent.verticalCenter }
                Text {
                    text: "LRCLIB"; color: lrM.containsMouse ? "#ffffff" : KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                    MouseArea { id: lrM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.openLrclibRequested() }
                }
            }
        }

        Row {
            anchors.right: parent.right; anchors.rightMargin: 24; anchors.verticalCenter: parent.verticalCenter
            spacing: 8
            Rectangle {
                width: 34; height: 34; radius: root.isPixelRetro ? 0 : 5
                color: root.styleMenuOpen ? KairoTheme.accent : "#b814161c"
                border.color: root.styleMenuOpen ? KairoTheme.accent : "#2cffffff"; border.width: 1
                KairoIcon { anchors.centerIn: parent; name: "palette"; size: 16; respectPack: false; color: root.styleMenuOpen ? KairoTheme.accentOnFill : KairoTheme.textPrimary }
                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.styleMenuOpen = !root.styleMenuOpen }
            }
            Rectangle {
                width: 34; height: 34; radius: root.isPixelRetro ? 0 : 5
                color: root.waveEnabled ? Qt.rgba(KairoTheme.accent.r, KairoTheme.accent.g, KairoTheme.accent.b, 0.22) : "#b814161c"
                border.color: root.waveEnabled ? KairoTheme.accent : "#2cffffff"; border.width: 1
                KairoIcon { anchors.centerIn: parent; name: "wave"; size: 16; color: root.waveEnabled ? KairoTheme.accent : KairoTheme.textSecondary }
                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.waveEnabled = !root.waveEnabled }
            }
            Rectangle {
                width: 34; height: 34; radius: root.isPixelRetro ? 0 : 5
                color: clMa.containsMouse ? "#28ffffff" : "#b814161c"
                border.color: "#2cffffff"; border.width: 1
                KairoIcon { anchors.centerIn: parent; name: "chevronDown"; size: 17; color: KairoTheme.textPrimary }
                MouseArea { id: clMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.closeRequested() }
            }
        }
    }

    // Live inline appearance popover
    KairoSurface {
        visible: root.styleMenuOpen
        isFloating: true
        anchors.top: topBar.bottom; anchors.right: parent.right; anchors.rightMargin: 24
        width: 320; implicitHeight: npPopCol.implicitHeight + 24; z: 40
        ColumnLayout {
            id: npPopCol; anchors.fill: parent; anchors.margins: 12; spacing: 8
            Text { text: "APARIENCIA EN VIVO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
            Flow {
                Layout.fillWidth: true; spacing: 4
                Repeater {
                    model: KairoTheme.npLayouts
                    Rectangle {
                        readonly property bool sel: KairoTheme.npLayoutStyle === modelData.id
                        height: 24; radius: 4; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: lpTx.implicitWidth + 12
                        Text { id: lpTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10; font.bold: sel }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npLayoutStyle: modelData.id, presetId: "custom" }) }
                    }
                }
            }
            Text { text: "FONDO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
            Flow {
                Layout.fillWidth: true; spacing: 4
                Repeater {
                    model: KairoTheme.npBackgroundStyles
                    Rectangle {
                        readonly property bool sel: KairoTheme.npBackgroundStyle === modelData.id
                        height: 22; radius: 3; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: bgTx.implicitWidth + 10
                        Text { id: bgTx; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10; font.bold: sel }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npBackgroundStyle: modelData.id, presetId: "custom" }) }
                    }
                }
            }
            Text { text: "BARRA DE PROGRESO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
            Flow {
                Layout.fillWidth: true; spacing: 4
                Repeater {
                    model: KairoTheme.seekbarStyles
                    Rectangle {
                        readonly property bool sel: KairoTheme.npSeekbarStyle === modelData.id
                        height: 22; radius: 3; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: sbTx2.implicitWidth + 10
                        Text { id: sbTx2; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10; font.bold: sel }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npSeekbarStyle: modelData.id, presetId: "custom" }) }
                    }
                }
            }
            Text { text: "ÍCONOS"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
            Flow {
                Layout.fillWidth: true; spacing: 4
                Repeater {
                    model: KairoTheme.iconPacks
                    Rectangle {
                        readonly property bool sel: KairoTheme.npIconPack === modelData.id
                        height: 22; radius: 3; color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: icTx2.implicitWidth + 10
                        Text { id: icTx2; anchors.centerIn: parent; text: modelData.name; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10; font.bold: sel }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.updateDesign({ npIconPack: modelData.id, presetId: "custom" }) }
                    }
                }
            }
        }
    }

    Timer { id: userScrollGuardTimer; interval: 3400 }

    // ── 4. MAIN ADAPTIVE STAGE (All 10 layouts!) ──
    Item {
        id: splitStage
        anchors.top: topBar.bottom
        anchors.bottom: parent.bottom
        anchors.bottomMargin: 22
        anchors.horizontalCenter: parent.horizontalCenter
        width: root.npMode === "album" ? Math.min(620, parent.width - 80) : Math.min(1380, parent.width * 0.90)
        z: 2
        Behavior on width { NumberAnimation { duration: KairoTheme.animMs + 120; easing.type: Easing.OutCubic } }

        // Framed container backing for sheet_drawer / compact_deck / cyber_hud / pixel_retro
        Rectangle {
            id: leftCardBg
            visible: root.isSheetDrawer || root.isCompactDeck || root.isCyberHud || root.isPixelRetro
            x: leftCol.x - 16
            y: leftCol.y - 16
            width: leftCol.width + 32
            height: leftCol.height + 32
            radius: root.isPixelRetro ? 0 : (root.isCyberHud ? 3 : (root.isCompactDeck ? 6 : 16))
            color: root.isPixelRetro ? "#e605080a" : (root.isCyberHud ? "#c0070c14" : "#b814161c")
            border.color: root.isCyberHud || root.isPixelRetro ? KairoTheme.accent : "#26ffffff"
            border.width: root.isPixelRetro || root.isCyberHud ? 2 : 1
        }

        // Left / Primary Column (Artwork Deck + Metadata + Seekbar + Transport + Utilities)
        Item {
            id: leftCol
            anchors.left: parent.left
            anchors.verticalCenter: parent.verticalCenter
            height: leftInner.implicitHeight
            width: root.npMode === "album" ? parent.width : Math.max(390, Math.min(500, root.width * 0.36))
            Behavior on width { NumberAnimation { duration: KairoTheme.animMs + 120; easing.type: Easing.OutCubic } }

            ColumnLayout {
                id: leftInner
                width: Math.min(parent.width, npCoverWrap.boxSize)
                anchors.horizontalCenter: parent.horizontalCenter
                spacing: root.isCompactDeck ? 12 : 15

                // Editorial top hairline rule for tonal_poster
                Rectangle {
                    visible: root.isTonalPoster
                    Layout.fillWidth: true; height: 2; color: KairoTheme.accent
                }

                // ── ARTWORK STAGE (Adapts to Vinyl, Cassette, Bento, Poster, Pixel, Cyber, Rounded/Square/Glow/Circle!) ──
                Item {
                    id: npCoverWrap
                    readonly property int boxSize: root.isCompactDeck
                        ? Math.max(240, Math.min(340, Math.round(root.height * 0.34)))
                        : (root.npMode === "album"
                           ? Math.max(340, Math.min(500, Math.round(root.height * 0.50)))
                           : Math.max(300, Math.min(430, Math.round(root.height * 0.44))))
                    Layout.alignment: Qt.AlignHCenter
                    Layout.preferredWidth: boxSize
                    Layout.preferredHeight: root.isCassette ? Math.round(boxSize * 0.68) : (root.isBento ? Math.round(boxSize * 0.86) : boxSize)
                    scale: kairo.isPlaying ? 1.0 : 0.94
                    Behavior on scale { NumberAnimation { duration: 360; easing.type: Easing.OutCubic } }

                    // Glow aura for artworkStyle === "glow"
                    Rectangle {
                        visible: KairoTheme.npArtworkStyle === "glow" && !root.isCassette
                        anchors.centerIn: parent
                        width: parent.width + 28; height: parent.height + 28
                        radius: (root.isVinyl || KairoTheme.npArtworkStyle === "circle") ? width * 0.5 : Math.max(12, KairoTheme.artworkRadius + 10)
                        color: Qt.rgba(KairoTheme.accent.r, KairoTheme.accent.g, KairoTheme.accent.b, 0.22 + root.meterEnergy * 0.22)
                    }

                    // A) Standard / Vinyl / Poster / Editorial / Cyber / Pixel Artwork Container
                    Rectangle {
                        id: npCoverBox
                        visible: !root.isCassette && !root.isBento
                        anchors.fill: parent
                        radius: root.isPixelRetro ? 0
                            : ((root.isVinyl || KairoTheme.npArtworkStyle === "circle") ? width * 0.5
                               : (KairoTheme.npArtworkStyle === "square" ? 2 : Math.max(6, KairoTheme.artworkRadius)))
                        color: "#111318"
                        border.color: (root.isCyberHud || root.isPixelRetro) ? KairoTheme.accent : (root.isTonalPoster ? "#33ffffff" : "#22ffffff")
                        border.width: (root.isCyberHud || root.isPixelRetro) ? 2 : 1
                        clip: true
                        scale: Math.max(0.85, Math.min(1.12, KairoTheme.npArtworkScale))
                        transform: Translate {
                            x: KairoTheme.npParallaxEnabled ? root.pMouseX * 8 * KairoTheme.npParallaxStrength : 0
                            y: KairoTheme.npParallaxEnabled ? root.pMouseY * 8 * KairoTheme.npParallaxStrength : 0
                        }
                        RotationAnimator on rotation {
                            from: 0; to: 360; duration: 16000; loops: Animation.Infinite
                            running: root.visible && kairo.isPlaying && root.isVinyl && KairoTheme.animationsMode !== "reduced"
                        }

                        // Realistic LP grooves behind label in vinyl_stage
                        Rectangle {
                            visible: root.isVinyl
                            anchors.fill: parent
                            radius: width * 0.5
                            color: "#090a0d"
                            Repeater {
                                model: 8
                                Rectangle {
                                    anchors.centerIn: parent
                                    width: parent.width * (0.94 - index * 0.065); height: width; radius: width * 0.5
                                    color: "transparent"
                                    border.color: index % 2 === 0 ? "#1affffff" : "#0bffffff"
                                    border.width: 1
                                }
                            }
                            Rectangle {
                                anchors.centerIn: parent; width: parent.width * 0.90; height: width; radius: width * 0.5
                                color: "transparent"; border.color: "#14ffffff"; border.width: 1
                            }
                        }

                        Image {
                            id: npArtImg
                            objectName: "npArtImg"
                            anchors.centerIn: parent
                            width: root.isVinyl ? parent.width * 0.54 : parent.width
                            height: root.isVinyl ? parent.height * 0.54 : parent.height
                            source: (root.isVinyl && !kairo.isLiveRadio && kairo.currentTrackId.length > 0 && kairo.currentHasArt)
                                ? ("image://kairo-art/" + kairo.currentTrackId + "?circle")
                                : root.coverSource
                            sourceSize: root.isVinyl ? Qt.size(320, 320) : Qt.size(512, 512)
                            fillMode: Image.PreserveAspectCrop
                            asynchronous: true; cache: true; smooth: true
                            visible: root.coverSource.length > 0 && status === Image.Ready
                        }

                        // Vinyl center metallic spindle
                        Rectangle {
                            visible: root.isVinyl
                            anchors.centerIn: parent
                            width: 16; height: 16; radius: 8
                            color: "#0d0e11"; border.color: "#b0b4bf"; border.width: 2
                        }

                        // Fallback disc art when no artwork exists
                        Item {
                            objectName: "npVinylFallback"
                            anchors.fill: parent
                            visible: root.coverSource.length === 0 || npArtImg.status !== Image.Ready
                            Rectangle {
                                anchors.centerIn: parent; width: parent.width * 0.62; height: width; radius: width * 0.5
                                color: "#0b0c10"; border.color: "#2a2d36"; border.width: 2
                                Rectangle {
                                    anchors.centerIn: parent; width: parent.width * 0.42; height: width; radius: width * 0.5
                                    color: KairoTheme.accent
                                    Text {
                                        anchors.centerIn: parent
                                        text: kairo.isLiveRadio ? "LIVE" : (kairo.isDsd ? "DSD" : "KAIRO")
                                        color: KairoTheme.accentOnFill; font.family: KairoTheme.monoFont; font.pixelSize: 11; font.bold: true
                                    }
                                }
                            }
                        }

                        // Japanese Collector Obi Strip
                        Rectangle {
                            visible: kairo.showObi && !root.isVinyl && !kairo.isLiveRadio && kairo.qualityBadge.length > 0
                            anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom
                            width: 24
                            color: kairo.isDsd ? KairoTheme.accentDsd : KairoTheme.badgeSq
                            opacity: 0.94
                            Text {
                                anchors.centerIn: parent; rotation: -90
                                text: kairo.isDsd ? "SACD · DSD" : "HI-RES · MASTER"
                                color: "#0d0e11"; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true; font.letterSpacing: 1.2
                            }
                        }
                    }

                    // Tonearm swinging onto vinyl when playing!
                    Item {
                        visible: root.isVinyl
                        anchors.top: parent.top; anchors.right: parent.right
                        anchors.topMargin: 12; anchors.rightMargin: 8
                        width: 26; height: parent.height * 0.52
                        transformOrigin: Item.Top
                        rotation: kairo.isPlaying ? 26 : 6
                        Behavior on rotation { NumberAnimation { duration: 480; easing.type: Easing.OutCubic } }
                        Rectangle { anchors.horizontalCenter: parent.horizontalCenter; width: 22; height: 22; radius: 11; color: "#2b2f3a"; border.color: "#8a90a0"; border.width: 2 }
                        Rectangle { anchors.horizontalCenter: parent.horizontalCenter; y: 12; width: 4; height: parent.height - 22; radius: 2; color: "#c2c6d1" }
                        Rectangle { anchors.horizontalCenter: parent.horizontalCenter; anchors.bottom: parent.bottom; width: 10; height: 18; radius: 2; color: KairoTheme.accent }
                    }

                    // B) Authentic 1989 Retro Cassette Deck Layout
                    Rectangle {
                        visible: root.isCassette
                        anchors.fill: parent
                        radius: 10
                        color: "#1a1b20"
                        border.color: "#3f4452"; border.width: 2
                        // Screw corners
                        Repeater {
                            model: [[8,8],[1,8],[8,1],[1,1]]
                            Rectangle {
                                x: modelData[0] === 8 ? 8 : parent.width - 14
                                y: modelData[1] === 8 ? 8 : parent.height - 14
                                width: 6; height: 6; radius: 3; color: "#4d5260"
                            }
                        }
                        // Metallic cassette label strip
                        Rectangle {
                            anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right
                            anchors.margins: 18; height: parent.height * 0.34; radius: 4
                            color: KairoTheme.surfaceElev; border.color: KairoTheme.accent; border.width: 1
                            RowLayout {
                                anchors.fill: parent; anchors.margins: 10; spacing: 10
                                Rectangle {
                                    width: 44; height: 44; radius: 3; color: KairoTheme.bg; clip: true
                                    Image { anchors.fill: parent; source: root.coverSource; fillMode: Image.PreserveAspectCrop; asynchronous: true; visible: root.coverSource.length > 0 && status === Image.Ready }
                                    KairoIcon { anchors.centerIn: parent; name: "music"; size: 18; color: KairoTheme.accent; visible: root.coverSource.length === 0 }
                                }
                                ColumnLayout {
                                    Layout.fillWidth: true; spacing: 2
                                    Text { text: "TYPE II · CrO2 · " + (kairo.qualityBadge || "HI-RES"); color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                    Text { text: kairo.isLiveRadio ? kairo.activeRadioName : kairo.title; color: KairoTheme.textPrimary; font.family: KairoTheme.displayFont; font.pixelSize: 13; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                }
                                Text { text: kairo.formatTime(kairo.livePositionSec); color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 12; font.bold: true }
                            }
                        }
                        // Tape viewing window with dual rotating reels
                        Rectangle {
                            anchors.bottom: parent.bottom; anchors.bottomMargin: 24; anchors.horizontalCenter: parent.horizontalCenter
                            width: parent.width * 0.78; height: parent.height * 0.42; radius: 8
                            color: "#0b0c10"; border.color: "#383d4a"; border.width: 1.5
                            Row {
                                anchors.centerIn: parent; spacing: parent.width * 0.20
                                Repeater {
                                    model: 2
                                    Rectangle {
                                        width: parent.parent.height * 0.66; height: width; radius: width * 0.5
                                        color: "#1c1f28"; border.color: KairoTheme.accent; border.width: 2
                                        Rectangle { anchors.centerIn: parent; width: parent.width * 0.72; height: 3; color: "#f1efea" }
                                        Rectangle { anchors.centerIn: parent; width: 3; height: parent.height * 0.72; color: "#f1efea" }
                                        Rectangle { anchors.centerIn: parent; width: parent.width * 0.28; height: width; radius: width * 0.5; color: "#0b0c10" }
                                        RotationAnimator on rotation {
                                            from: 0; to: 360; duration: 3600; loops: Animation.Infinite
                                            running: root.visible && kairo.isPlaying && root.isCassette && KairoTheme.animationsMode !== "reduced"
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // C) Modular Bento Studio Telemetry Grid Layout
                    GridLayout {
                        visible: root.isBento
                        anchors.fill: parent; columns: 2; rowSpacing: 8; columnSpacing: 8
                        Rectangle {
                            Layout.rowSpan: 2; Layout.fillWidth: true; Layout.fillHeight: true; radius: 10
                            color: KairoTheme.surface; border.color: KairoTheme.borderSubtle; clip: true
                            Image { anchors.fill: parent; source: root.coverSource; fillMode: Image.PreserveAspectCrop; asynchronous: true; visible: root.coverSource.length > 0 && status === Image.Ready }
                            KairoIcon { anchors.centerIn: parent; name: "disc"; size: 42; color: KairoTheme.accent; visible: root.coverSource.length === 0 }
                        }
                        Rectangle {
                            Layout.fillWidth: true; Layout.preferredHeight: 92; radius: 10
                            color: "#c814161c"; border.color: KairoTheme.borderSubtle
                            ColumnLayout {
                                anchors.fill: parent; anchors.margins: 10; spacing: 3
                                Text { text: "SIGNAL PATH"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                Text { text: kairo.srcNodeText; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 11; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: kairo.dspNodeText; color: KairoTheme.accentPcm; font.family: KairoTheme.monoFont; font.pixelSize: 10 }
                                Text { text: kairo.outNodeText; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 10 }
                            }
                        }
                        Rectangle {
                            Layout.fillWidth: true; Layout.fillHeight: true; radius: 10
                            color: "#c814161c"; border.color: KairoTheme.borderSubtle
                            ColumnLayout {
                                anchors.fill: parent; anchors.margins: 10; spacing: 6
                                Text { text: "REAL VU ESTÉREO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                RowLayout {
                                    Layout.fillWidth: true; spacing: 6
                                    Text { text: "L"; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 9; Layout.preferredWidth: 10 }
                                    Rectangle {
                                        Layout.fillWidth: true; height: 8; radius: 3; color: KairoTheme.bg; clip: true
                                        Rectangle { width: parent.width * Math.min(1, kairo.meterRmsL); height: parent.height; radius: 3; color: kairo.meterPeakL > 0.9 ? KairoTheme.accentErrorInk : KairoTheme.accentBitPerfect }
                                    }
                                }
                                RowLayout {
                                    Layout.fillWidth: true; spacing: 6
                                    Text { text: "R"; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 9; Layout.preferredWidth: 10 }
                                    Rectangle {
                                        Layout.fillWidth: true; height: 8; radius: 3; color: KairoTheme.bg; clip: true
                                        Rectangle { width: parent.width * Math.min(1, kairo.meterRmsR); height: parent.height; radius: 3; color: kairo.meterPeakR > 0.9 ? KairoTheme.accentErrorInk : KairoTheme.accentBitPerfect }
                                    }
                                }
                                Text { text: "L " + kairo.meterDbL + " · R " + kairo.meterDbR; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9 }
                            }
                        }
                    }
                }

                // Title / Artist / Heart
                RowLayout {
                    Layout.fillWidth: true; spacing: 12
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text {
                            text: kairo.isLiveRadio ? kairo.activeRadioName : (kairo.currentTrackId.length > 0 ? kairo.title : KairoTheme.tr("not_playing"))
                            color: KairoTheme.textPrimary
                            font.family: KairoTheme.displayFont
                            font.pixelSize: Math.round((root.isTonalPoster ? 27 : 22) * KairoTheme.displayScale * KairoTheme.npTextScale)
                            font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true
                        }
                        Text {
                            text: kairo.isLiveRadio
                                ? (kairo.activeRadioCountry + (kairo.activeRadioCodec.length > 0 ? " · " + kairo.activeRadioCodec.toUpperCase() + (kairo.activeRadioBitrate > 0 ? " " + kairo.activeRadioBitrate + "k" : "") : ""))
                                : (kairo.currentTrackId.length > 0 ? kairo.artist : KairoTheme.tr("ready_bp"))
                            color: KairoTheme.textSecondary
                            font.family: KairoTheme.uiFont
                            font.pixelSize: Math.round(14 * KairoTheme.npTextScale)
                            elide: Text.ElideRight; Layout.fillWidth: true
                        }
                    }
                    Rectangle {
                        width: 36; height: 36; radius: root.isPixelRetro ? 0 : 6
                        color: favMa.containsMouse ? "#20ffffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: kairo.isFavorite ? "heartFilled" : "heart"; size: 20; color: kairo.isFavorite ? KairoTheme.accent : KairoTheme.textSecondary }
                        MouseArea { id: favMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.toggleFavorite(kairo.currentTrackId) }
                    }
                }

                // Customizable Seekbar + Bit-Perfect Pill
                ColumnLayout {
                    Layout.fillWidth: true; spacing: 6
                    KairoSeekbar {
                        visible: !kairo.isLiveRadio
                        Layout.fillWidth: true
                        height: Math.max(24, KairoTheme.npSeekbarThickness + 16)
                        value: kairo.durationSec > 0 ? Math.min(1, Math.max(0, kairo.livePositionSec / kairo.durationSec)) : 0
                        playing: kairo.isPlaying
                        onSeekRequested: (r) => { if (kairo.durationSec > 0) kairo.seekSeconds(r * kairo.durationSec) }
                    }
                    Rectangle {
                        visible: kairo.isLiveRadio
                        Layout.fillWidth: true; height: 26; radius: 4
                        color: "#2a1212"; border.color: KairoTheme.accentError; border.width: 1
                        Text { anchors.centerIn: parent; text: "● TRANSMISIÓN EN VIVO"; color: KairoTheme.accentErrorInk; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    }
                    RowLayout {
                        Layout.fillWidth: true
                        Text { visible: !kairo.isLiveRadio; text: kairo.formatTime(kairo.livePositionSec); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                        Item { Layout.fillWidth: true }
                        Rectangle {
                            visible: KairoTheme.npShowQualityBadge
                            height: 22; radius: root.isPixelRetro ? 0 : 4
                            color: "#b814161c"
                            border.color: (kairo.isBitPerfect || kairo.isDsd) ? KairoTheme.accentBitPerfect : KairoTheme.borderStrong; border.width: 1
                            implicitWidth: capRow.implicitWidth + 18
                            Row {
                                id: capRow; anchors.centerIn: parent; spacing: 6
                                KairoIcon { name: "waveBars"; size: 12; color: (kairo.isBitPerfect || kairo.isDsd) ? KairoTheme.accentBitPerfect : KairoTheme.textMuted; anchors.verticalCenter: parent.verticalCenter }
                                Text {
                                    text: kairo.isLiveRadio ? (kairo.activeRadioCodec.toUpperCase() || "LIVE")
                                        : (kairo.isDsd ? "◆ " + kairo.qualityBadge
                                           : (kairo.isBitPerfect ? (kairo.selectedOutputMode === 2 ? "● ASIO Bit-Perfect" : "● WASAPI Bit-Perfect")
                                              : (kairo.transportLabel || "PCM")))
                                    color: kairo.isDsd ? KairoTheme.accentDsd : (kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary)
                                    font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                                    anchors.verticalCenter: parent.verticalCenter
                                }
                            }
                        }
                        Item { Layout.fillWidth: true }
                        Text { visible: !kairo.isLiveRadio; text: "-" + kairo.formatTime(Math.max(0, kairo.durationSec - kairo.livePositionSec)); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                    }
                }

                // Transport Controls (respects npPlayStyle & npControlsScale & npShowShuffleRepeat)
                RowLayout {
                    Layout.fillWidth: true
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        visible: KairoTheme.npShowShuffleRepeat && !kairo.isLiveRadio
                        width: 40; height: 40; radius: 20; color: shM.containsMouse ? "#1affffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "shuffle"; size: 18; color: kairo.shuffleMode !== "OFF" ? KairoTheme.accent : KairoTheme.textSecondary }
                        MouseArea { id: shM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.cycleShuffle() }
                    }
                    Item { Layout.preferredWidth: 16 }
                    Rectangle {
                        width: 44; height: 44; radius: 22; color: prM.containsMouse ? "#1affffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "prev"; size: Math.round(24 * KairoTheme.npControlsScale); color: KairoTheme.textPrimary }
                        MouseArea { id: prM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.isLiveRadio ? kairo.prevRadioStation() : kairo.prevTrack() }
                    }
                    Item { Layout.preferredWidth: 18 }
                    Rectangle {
                        width: Math.round(60 * KairoTheme.npControlsScale); height: width
                        radius: (root.isPixelRetro || KairoTheme.npPlayStyle === "block") ? 4 : (KairoTheme.npPlayStyle === "circle" ? width * 0.5 : (kairo.isPlaying ? 16 : width * 0.5))
                        color: KairoTheme.npPlayStyle === "minimal_icon" ? "transparent" : (plM.containsMouse ? Qt.lighter(KairoTheme.accent, 1.1) : KairoTheme.accent)
                        scale: plM.pressed ? 0.90 : (plM.containsMouse ? 1.06 : 1.0)
                        Behavior on scale  { NumberAnimation { duration: 130; easing.type: Easing.OutCubic } }
                        Behavior on radius { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                        KairoIcon {
                            anchors.centerIn: parent
                            name: kairo.isPlaying ? "pause" : "play"
                            size: Math.round(28 * KairoTheme.npControlsScale)
                            color: KairoTheme.npPlayStyle === "minimal_icon" ? KairoTheme.accent : KairoTheme.accentOnFill
                        }
                        MouseArea { id: plM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.togglePlayPause() }
                    }
                    Item { Layout.preferredWidth: 18 }
                    Rectangle {
                        width: 44; height: 44; radius: 22; color: nxM.containsMouse ? "#1affffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "next"; size: Math.round(24 * KairoTheme.npControlsScale); color: KairoTheme.textPrimary }
                        MouseArea { id: nxM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.isLiveRadio ? kairo.nextRadioStation() : kairo.nextTrack() }
                    }
                    Item { Layout.preferredWidth: 16 }
                    Rectangle {
                        visible: KairoTheme.npShowShuffleRepeat && !kairo.isLiveRadio
                        width: 40; height: 40; radius: 20; color: rpM.containsMouse ? "#1affffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "repeat"; size: 18; color: kairo.repeatMode !== "OFF" ? KairoTheme.accent : KairoTheme.textSecondary }
                        Text { visible: kairo.repeatMode === "ONE"; anchors.top: parent.top; anchors.right: parent.right; anchors.margins: 4; text: "1"; color: KairoTheme.accent; font.pixelSize: 9; font.bold: true }
                        MouseArea { id: rpM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.cycleRepeat() }
                    }
                    Item { Layout.fillWidth: true }
                }

                // Bottom Utility Row
                RowLayout {
                    Layout.fillWidth: true; spacing: 12
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        width: 34; height: 34; radius: 17; color: lyM.containsMouse ? "#20ffffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "lyricsSolid"; size: 18; color: root.npMode === "lyrics" ? KairoTheme.accent : KairoTheme.textSecondary }
                        MouseArea {
                            id: lyM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                root.npMode = (root.npMode === "lyrics" ? "album" : "lyrics")
                                if (root.npMode === "lyrics") kairo.forceSyncLyricsNow()
                            }
                        }
                    }
                    Rectangle {
                        height: 32; radius: root.isPixelRetro ? 0 : 16
                        color: kairo.isBitPerfect ? "#162d20" : "#b0181a22"
                        border.color: kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.borderStrong; border.width: 1
                        implicitWidth: Math.min(240, dacPillRow.implicitWidth + 24)
                        Row {
                            id: dacPillRow; anchors.centerIn: parent; spacing: 6
                            KairoIcon { name: "devices"; size: 13; color: kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary; anchors.verticalCenter: parent.verticalCenter }
                            Text {
                                text: kairo.dacName
                                color: kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textPrimary
                                font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                                elide: Text.ElideRight; width: Math.min(implicitWidth, 180)
                                anchors.verticalCenter: parent.verticalCenter
                            }
                        }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.openDacRequested() }
                    }
                    Rectangle {
                        width: 34; height: 34; radius: 17; color: vlM.containsMouse ? "#20ffffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: kairo.muted ? "mute" : "volSolid"; size: 18; color: root.volPopupOpen ? KairoTheme.accent : KairoTheme.textSecondary }
                        MouseArea { id: vlM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.volPopupOpen = !root.volPopupOpen }
                    }
                    Rectangle {
                        width: 34; height: 34; radius: 17; color: qqM.containsMouse ? "#20ffffff" : "transparent"
                        KairoIcon { anchors.centerIn: parent; name: "queueSolid"; size: 18; color: root.npMode === "queue" ? KairoTheme.accent : KairoTheme.textSecondary }
                        MouseArea { id: qqM; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.npMode = (root.npMode === "queue" ? "album" : "queue") }
                    }
                    Item { Layout.fillWidth: true }
                }

                // Inline volume slider when toggled
                RowLayout {
                    Layout.fillWidth: true; visible: root.volPopupOpen; spacing: 10
                    Text { text: "Vol"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                    Slider { Layout.fillWidth: true; from: 0; to: 100; value: kairo.muted ? 0 : kairo.volumePercent; onMoved: kairo.setVolume(Math.round(value)) }
                    Text { text: (kairo.muted ? 0 : kairo.volumePercent) + "%"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 38; horizontalAlignment: Text.AlignRight }
                }
            }
        }

        // Right Column: Perfected Lyrics (word sweep + crisp unsynced + KairoTheme.uiFont!) OR Queue
        Item {
            id: rightCol
            anchors.left: leftCol.right
            anchors.leftMargin: Math.max(44, Math.min(78, root.width * 0.045))
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.bottom: parent.bottom
            visible: root.npMode !== "album"
            opacity: root.npMode !== "album" ? 1.0 : 0.0
            Behavior on opacity { NumberAnimation { duration: 240; easing.type: Easing.OutCubic } }

            // Docked sheet backdrop in sheet_drawer mode
            Rectangle {
                visible: root.isSheetDrawer
                anchors.fill: parent; anchors.margins: -8
                radius: 16; color: "#a814161c"; border.color: "#1fffffff"; border.width: 1; z: -1
            }

            ListView {
                id: lyricsList
                anchors.fill: parent
                anchors.margins: root.isSheetDrawer ? 12 : 0
                visible: root.npMode === "lyrics"
                model: kairo.lyrics
                clip: true
                spacing: kairo.lyricsSynced ? 22 : 12
                topMargin: kairo.lyricsSynced ? height * 0.28 : 24
                bottomMargin: kairo.lyricsSynced ? height * 0.44 : 48
                preferredHighlightBegin: height * 0.30
                preferredHighlightEnd: height * 0.40
                highlightRangeMode: (!kairo.lyricsSynced || userScrollGuardTimer.running) ? ListView.NoHighlightRange : ListView.StrictlyEnforceRange
                highlightMoveDuration: 460
                currentIndex: (kairo.lyricsSynced && kairo.activeLyricIndex >= 0) ? kairo.activeLyricIndex : 0

                SmoothWheel {
                    flickable: lyricsList
                    onUserScrolled: userScrollGuardTimer.restart()
                }

                delegate: Item {
                    id: lyrDel
                    width: lyricsList.width - 16
                    readonly property bool synced: kairo.lyricsSynced
                    readonly property bool isActive: synced && index === kairo.activeLyricIndex
                    readonly property bool isPast: synced && kairo.activeLyricIndex >= 0 && index < kairo.activeLyricIndex
                    readonly property int dist: (synced && kairo.activeLyricIndex >= 0) ? Math.abs(index - kairo.activeLyricIndex) : 0
                    readonly property bool basicMode: kairo.lyricsStyle === "basic" || !synced
                    readonly property int fontPx: Math.round(Math.max(19, Math.min(32, root.height * (synced ? 0.030 : 0.022))) * KairoTheme.npTextScale)
                    readonly property var lineWords: model.words
                    readonly property bool useWordSweep: isActive && !basicMode && !model.isBreak && lineWords && lineWords.length > 0
                    readonly property real relY: (lyrDel.y + lyrDel.height * 0.5 - lyricsList.contentY) / Math.max(1, lyricsList.height)
                    readonly property real edgeFade: !synced ? 1.0 : (relY < 0.14 ? Math.max(0, relY / 0.14) : (relY > 0.80 ? Math.max(0, (1.0 - relY) / 0.20) : 1.0))
                    readonly property real depthOffsetY: isActive ? -2 : (basicMode ? 0 : (isPast ? -4 : (dist === 1 ? 2 : 5)))

                    opacity: edgeFade
                    height: model.isBreak
                        ? 42
                        : (useWordSweep ? Math.max(fontPx + 12, wordFlow.implicitHeight + 10) : Math.max(fontPx + 8, staticWrap.implicitHeight + 8))

                    // 1) Instrumental 3-dot breathing pill
                    Rectangle {
                        id: breakPill
                        visible: model.isBreak === true
                        anchors.verticalCenter: parent.verticalCenter
                        height: 34; width: 76; radius: 17
                        color: lyrDel.isActive ? "#26ffffff" : "#12ffffff"
                        border.color: lyrDel.isActive ? "#30ffffff" : "transparent"; border.width: 1
                        opacity: lyrDel.isActive ? 1.0 : (lyrDel.isPast ? 0.16 : 0.26)
                        readonly property double span: Math.max(1000, model.endMs - model.timestampMs)
                        readonly property double prog: lyrDel.isActive ? Math.max(0, Math.min(1, (kairo.liveLyricPosMs - model.timestampMs) / span)) : 0
                        scale: lyrDel.isActive ? (1.02 + 0.03 * Math.sin(kairo.liveLyricPosMs * 0.0042)) : 0.86
                        transformOrigin: Item.Left
                        Row {
                            anchors.centerIn: parent; spacing: 10
                            Repeater {
                                model: 3
                                Rectangle {
                                    readonly property double segStart: index / 3.0
                                    readonly property double segEnd: (index + 1) / 3.0
                                    readonly property double localP: Math.max(0, Math.min(1, (breakPill.prog - segStart) / (segEnd - segStart)))
                                    width: 10; height: 10; radius: 5; color: "#ffffff"
                                    opacity: lyrDel.isActive ? (0.28 + 0.72 * localP) : 0.45
                                    scale: lyrDel.isActive ? (0.80 + 0.28 * localP) : 0.80
                                }
                            }
                        }
                    }

                    // 2) Active line: Word-by-word karaoke sweep + luminous zero-FBO bloom halo
                    Flow {
                        id: wordFlow
                        visible: lyrDel.useWordSweep
                        width: parent.width
                        spacing: 7
                        scale: lyrDel.isActive ? 1.04 : 1.0
                        transformOrigin: Item.Left
                        transform: Translate {
                            y: lyrDel.depthOffsetY
                            Behavior on y { NumberAnimation { duration: 480; easing.type: Easing.OutBack; easing.overshoot: 1.08 } }
                        }
                        Behavior on scale { NumberAnimation { duration: 480; easing.type: Easing.OutBack; easing.overshoot: 1.08 } }

                        Repeater {
                            model: lyrDel.useWordSweep ? lyrDel.lineWords : []
                            Item {
                                id: wItem
                                readonly property double t0: Number(modelData.t0)
                                readonly property double t1: Number(modelData.t1)
                                readonly property double wp: Math.max(0, Math.min(1, (kairo.liveLyricPosMs - t0) / Math.max(60, t1 - t0)))
                                readonly property double arc: (wp > 0 && wp < 1) ? Math.sin(wp * Math.PI) : 0
                                width: baseWord.implicitWidth
                                height: baseWord.implicitHeight
                                scale: 1.0 + 0.04 * arc
                                transform: Translate { y: (wp > 0 && wp < 1) ? (-2.8 * arc - 0.5 * wp) : (wp >= 1 ? -0.5 : 0) }

                                Image {
                                    source: "image://kairo-art/__glow"
                                    x: -16; y: -10
                                    width: baseWord.implicitWidth + 32; height: baseWord.implicitHeight + 20
                                    smooth: true; cache: true
                                    opacity: Math.min(0.65, 0.50 * wItem.arc + 0.16 * wItem.wp)
                                    visible: opacity > 0.01
                                }
                                Text {
                                    id: baseWord
                                    text: modelData.text
                                    font.family: KairoTheme.uiFont
                                    font.pixelSize: lyrDel.fontPx
                                    font.weight: Font.Bold
                                    color: "#5cffffff"
                                }
                                Item {
                                    width: baseWord.implicitWidth * Math.min(1.0, wItem.wp + 0.14)
                                    height: baseWord.implicitHeight; clip: true
                                    opacity: wItem.wp > 0.001 ? 0.48 : 0.0
                                    Text { text: modelData.text; font.family: KairoTheme.uiFont; font.pixelSize: lyrDel.fontPx; font.weight: Font.Bold; color: "#ffffff" }
                                }
                                Item {
                                    width: baseWord.implicitWidth * wItem.wp
                                    height: baseWord.implicitHeight; clip: true
                                    Text { text: modelData.text; font.family: KairoTheme.uiFont; font.pixelSize: lyrDel.fontPx; font.weight: Font.Bold; color: "#ffffff" }
                                }
                            }
                        }
                    }

                    // 3) Inactive lines / Basic mode / Crisp UNSYNCED lyrics (NEVER blurred when unsynced!)
                    Item {
                        id: staticWrap
                        width: parent.width
                        readonly property bool useBlurSprite: lyrDel.synced && kairo.activeLyricIndex >= 0 && lyrDel.edgeFade > 0.01 && !lyrDel.isActive && !lineMa.containsMouse && !lyrDel.basicMode && !model.isBreak
                        implicitHeight: staticText.implicitHeight
                        height: implicitHeight
                        visible: !model.isBreak && !lyrDel.useWordSweep
                        opacity: !lyrDel.synced ? 0.90
                            : (lyrDel.isActive ? 1.0
                               : (lineMa.containsMouse ? 0.96
                                  : (lyrDel.basicMode ? 0.52
                                     : (lyrDel.isPast ? 0.34 : (lyrDel.dist === 1 ? 0.64 : 0.32)))))
                        scale: !lyrDel.synced ? 1.0 : (lyrDel.isActive ? 1.04 : (lyrDel.basicMode ? 1.0 : (lyrDel.isPast ? 0.96 : (lyrDel.dist === 1 ? 0.97 : 0.95))))
                        transformOrigin: Item.Left
                        Behavior on opacity { NumberAnimation { duration: 360; easing.type: Easing.OutCubic } }
                        Behavior on scale   { NumberAnimation { duration: 420; easing.type: Easing.OutCubic } }

                        Text {
                            id: staticText
                            width: staticWrap.width
                            visible: !staticWrap.useBlurSprite
                            text: model.text
                            wrapMode: Text.WordWrap
                            lineHeight: 1.24
                            font.family: KairoTheme.uiFont
                            font.pixelSize: lyrDel.fontPx
                            font.weight: lyrDel.synced ? Font.Bold : Font.DemiBold
                            color: lyrDel.synced ? "#e6e9f2" : KairoTheme.textPrimary
                        }

                        KairoBlurredText {
                            visible: staticWrap.useBlurSprite
                            x: -12; y: -12
                            width: staticWrap.width + 24
                            height: staticText.implicitHeight + 24
                            pad: 12
                            text: model.text
                            fontFamily: KairoTheme.uiFont
                            fontPixelSize: lyrDel.fontPx
                            color: "#e6e9f2"
                            blurRadius: (lyrDel.dist === 1 && !lyrDel.isPast) ? 1 : 2
                        }
                    }

                    MouseArea {
                        id: lineMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (kairo.lyricsSynced) {
                                userScrollGuardTimer.stop()
                                kairo.seekSeconds(Math.max(0, model.timestampMs / 1000.0 - kairo.lyricOffsetSec))
                            }
                        }
                    }
                }

                Column {
                    anchors.centerIn: parent; spacing: 12
                    visible: kairo.lyrics.count === 0
                    Text { anchors.horizontalCenter: parent.horizontalCenter; text: kairo.lyricsLoading ? "Buscando letras sincronizadas..." : KairoTheme.tr("no_lyrics"); color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 15 }
                    Rectangle {
                        anchors.horizontalCenter: parent.horizontalCenter; visible: !kairo.lyricsLoading
                        height: 32; radius: 4; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderStrong
                        implicitWidth: srTxt.implicitWidth + 24
                        Text { id: srTxt; anchors.centerIn: parent; text: KairoTheme.tr("search_lrclib"); color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.openLrclibRequested() }
                    }
                }
            }

            ListView {
                id: npQueueList
                anchors.fill: parent
                anchors.margins: root.isSheetDrawer ? 12 : 0
                visible: root.npMode === "queue"
                model: kairo.queue
                clip: true; spacing: 6
                cacheBuffer: 320
                SmoothWheel { flickable: npQueueList }
                delegate: Rectangle {
                    width: npQueueList.width; height: 52; radius: KairoTheme.controlRadius
                    color: model.isCurrent ? Qt.rgba(KairoTheme.accent.r, KairoTheme.accent.g, KairoTheme.accent.b, 0.20) : (nqMa.containsMouse ? "#1effffff" : "#12ffffff")
                    border.color: model.isCurrent ? KairoTheme.accent : "transparent"
                    RowLayout {
                        anchors.fill: parent; anchors.margins: 8; spacing: 12
                        Rectangle {
                            width: 36; height: 36; radius: 4; color: KairoTheme.bg; clip: true
                            Image { anchors.fill: parent; source: model.trackId ? ("image://kairo-art/" + model.trackId) : ""; sourceSize: Qt.size(72, 72); fillMode: Image.PreserveAspectCrop; asynchronous: true; cache: true }
                        }
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 1
                            Text { text: model.title; color: model.isCurrent ? KairoTheme.accent : KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: model.isCurrent; elide: Text.ElideRight; Layout.fillWidth: true }
                            Text { text: model.artist; color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                        }
                        Text { text: model.durationText; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                    }
                    MouseArea { id: nqMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.jumpQueue(index) }
                }
            }
        }
    }
}
