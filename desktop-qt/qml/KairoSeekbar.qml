import QtQuick

Item {
    id: root
    property real value: 0.0
    property string styleId: KairoTheme.npSeekbarStyle
    property real thickness: KairoTheme.npSeekbarThickness
    property color accentColor: KairoTheme.accent
    property color trackColor: "#2e3340"
    property bool interactive: true
    property bool playing: false
    property real phase: 0.0
    signal seekRequested(real ratio)

    readonly property real pad: 6
    readonly property real clamped: Math.max(0, Math.min(1, value))
    readonly property real th: Math.max(2, Math.min(10, thickness))
    readonly property bool isWaveStyle: styleId === "squiggly_wave" || styleId === "dual_wave"
    readonly property bool isCanvasStyle: isWaveStyle || styleId === "segmented_bars" || styleId === "vu_leds" || styleId === "pixel_blocks" || styleId === "dotted_rail"

    implicitHeight: Math.max(18, th + 14)

    // ── PURE SCENEGRAPH PATH (0 Canvas FBO/texture memory, native 165 Hz GPU!) ──
    Item {
        id: fastBar
        visible: !root.isCanvasStyle
        anchors.fill: parent

        readonly property real usable: Math.max(1, width - root.pad * 2)
        readonly property real fillW: usable * root.clamped
        readonly property real thumbX: root.pad + fillW
        readonly property real trackR: (root.styleId === "retro_track" || root.styleId === "needle_bar") ? 0 : root.th * 0.5

        // Track background
        Rectangle {
            x: root.pad
            anchors.verticalCenter: parent.verticalCenter
            width: fastBar.usable
            height: root.styleId === "retro_track" ? root.th * 2.1 : (root.styleId === "needle_bar" ? root.th * 0.65 : root.th)
            radius: fastBar.trackR
            color: root.styleId === "retro_track" ? KairoTheme.bg : root.trackColor
            border.width: root.styleId === "retro_track" ? 1 : 0
            border.color: root.trackColor
        }

        // Neon glow halo
        Rectangle {
            visible: root.styleId === "neon_glow"
            x: root.pad
            anchors.verticalCenter: parent.verticalCenter
            width: fastBar.fillW
            height: root.th * 2.6
            radius: root.th * 1.3
            color: Qt.rgba(root.accentColor.r, root.accentColor.g, root.accentColor.b, 0.28)
        }

        // Active fill bar
        Rectangle {
            x: root.styleId === "retro_track" ? root.pad + 2 : root.pad
            anchors.verticalCenter: parent.verticalCenter
            width: root.styleId === "retro_track" ? Math.max(0, fastBar.fillW - 4) : fastBar.fillW
            height: root.styleId === "retro_track" ? root.th * 1.35 : (root.styleId === "needle_bar" ? root.th * 0.85 : root.th)
            radius: fastBar.trackR
            color: root.accentColor
            gradient: root.styleId === "gradient_ribbon" ? gradRibbon : null
            Gradient {
                id: gradRibbon
                orientation: Gradient.Horizontal
                GradientStop { position: 0.0; color: root.accentColor }
                GradientStop { position: 1.0; color: "#f1efea" }
            }
        }

        // Thumb / Stem / Needle
        Rectangle {
            visible: root.interactive || root.styleId === "pill_stem" || root.styleId === "needle_bar" || root.styleId === "retro_track"
            readonly property real tw: root.styleId === "pill_stem" ? 6
                : (root.styleId === "needle_bar" ? 3
                   : (root.styleId === "retro_track" ? 4
                      : (seekMa.containsMouse || seekMa.pressed ? Math.max(11, root.th * 2.0) : Math.max(9, root.th * 1.6))))
            readonly property real thH: root.styleId === "pill_stem" ? root.th * 3.0
                : (root.styleId === "needle_bar" ? root.th * 3.6
                   : (root.styleId === "retro_track" ? root.th * 2.7 : tw))
            x: fastBar.thumbX - tw * 0.5
            anchors.verticalCenter: parent.verticalCenter
            width: tw; height: thH
            radius: (root.styleId === "needle_bar" || root.styleId === "retro_track") ? 0 : (root.styleId === "pill_stem" ? 3 : tw * 0.5)
            color: root.styleId === "pill_stem" ? root.accentColor : "#f1efea"
            border.width: (root.styleId === "needle_bar" || root.styleId === "retro_track" || root.styleId === "pill_stem") ? 0 : 2
            border.color: root.accentColor
            Behavior on width { NumberAnimation { duration: 110; easing.type: Easing.OutCubic } }
            Behavior on height { NumberAnimation { duration: 110; easing.type: Easing.OutCubic } }
        }
    }

    // ── CONDITIONAL CANVAS PATH (loaded ONLY for wave/segmented/dotted/pixel/vu styles) ──
    Timer {
        interval: 42
        repeat: true
        running: root.playing && root.visible && root.isWaveStyle && KairoTheme.animationsMode !== "reduced"
        onTriggered: root.phase += 0.22
    }

    Loader {
        active: root.isCanvasStyle && root.visible
        anchors.fill: parent
        sourceComponent: Canvas {
            id: cv
            anchors.fill: parent
            Connections {
                target: root
                function onValueChanged() { cv.requestPaint() }
                function onStyleIdChanged() { cv.requestPaint() }
                function onThicknessChanged() { cv.requestPaint() }
                function onAccentColorChanged() { cv.requestPaint() }
                function onPhaseChanged() { cv.requestPaint() }
                function onWidthChanged() { cv.requestPaint() }
            }
            onPaint: {
                var ctx = getContext("2d")
                ctx.reset()
                var w = width; var h = height
                if (w <= 4 || h <= 4) return
                var cy = h * 0.5
                var th = root.th
                var ratio = root.clamped
                var pad = root.pad
                var usable = Math.max(1, w - pad * 2)
                var px = pad + usable * ratio
                var acc = root.accentColor.toString()
                var trk = root.trackColor.toString()
                var st = root.styleId

                if (st === "segmented_bars" || st === "vu_leds" || st === "pixel_blocks") {
                    var gap = st === "pixel_blocks" ? 4 : 3
                    var segW = st === "pixel_blocks" ? Math.max(6, th + 2) : 4
                    var count = Math.max(8, Math.floor(usable / (segW + gap)))
                    var activeCnt = Math.round(count * ratio)
                    for (var i = 0; i < count; i++) {
                        var sx = pad + i * (segW + gap)
                        var frac = i / Math.max(1, count - 1)
                        var barH = st === "segmented_bars"
                            ? (th * 0.9 + Math.abs(Math.sin(i * 0.7)) * (th * 1.45))
                            : (th * 1.6)
                        if (i < activeCnt) {
                            ctx.fillStyle = st === "vu_leds"
                                ? (frac > 0.85 ? "#ff4d4d" : (frac > 0.65 ? "#e5b546" : "#38c976"))
                                : acc
                        } else {
                            ctx.fillStyle = trk
                        }
                        if (st === "pixel_blocks") ctx.fillRect(sx, cy - barH * 0.5, segW, barH)
                        else { ctx.beginPath(); ctx.roundedRect(sx, cy - barH * 0.5, segW, barH, 2, 2); ctx.fill() }
                    }
                    return
                }

                if (st === "dotted_rail") {
                    var step = Math.max(8, th + 5)
                    var dots = Math.floor(usable / step)
                    for (var d = 0; d <= dots; d++) {
                        var dx = pad + d * step
                        ctx.fillStyle = dx <= px ? acc : trk
                        ctx.beginPath()
                        ctx.arc(dx, cy, dx <= px ? th * 0.58 : th * 0.38, 0, Math.PI * 2)
                        ctx.fill()
                    }
                    return
                }

                // squiggly_wave / dual_wave
                ctx.lineCap = "round"
                ctx.strokeStyle = trk
                ctx.lineWidth = Math.max(2, th * 0.7)
                ctx.beginPath(); ctx.moveTo(px, cy); ctx.lineTo(w - pad, cy); ctx.stroke()
                var drawWave = function(amp, freq, off, alpha) {
                    ctx.globalAlpha = alpha
                    ctx.strokeStyle = acc
                    ctx.lineWidth = Math.max(2, th * 0.85)
                    ctx.beginPath()
                    for (var x = pad; x <= px; x += 3) {
                        var y = cy + Math.sin(x * freq - root.phase + off) * amp
                        if (x === pad) ctx.moveTo(x, y)
                        else ctx.lineTo(x, y)
                    }
                    ctx.stroke()
                }
                drawWave(Math.max(3, th * 0.9), 0.14, 0, 1.0)
                if (st === "dual_wave") drawWave(Math.max(2, th * 0.7), 0.21, 1.8, 0.52)
                ctx.globalAlpha = 1.0
                ctx.fillStyle = acc
                ctx.beginPath(); ctx.arc(px, cy, Math.max(4, th * 0.95), 0, Math.PI * 2); ctx.fill()
            }
        }
    }

    MouseArea {
        id: seekMa
        anchors.fill: parent
        hoverEnabled: root.interactive
        enabled: root.interactive
        cursorShape: Qt.PointingHandCursor
        function emitAt(mx) {
            var r = Math.max(0, Math.min(1, (mx - root.pad) / Math.max(1, width - root.pad * 2)))
            root.seekRequested(r)
        }
        onPressed: (m) => emitAt(m.x)
        onPositionChanged: (m) => { if (pressed) emitAt(m.x) }
    }
}
