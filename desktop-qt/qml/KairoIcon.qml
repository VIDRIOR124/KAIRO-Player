import QtQuick
import QtQuick.Shapes
import "KairoIconGlyphs.js" as IconGlyphs

Item {
    id: root
    property string name: "music"
    property color color: KairoTheme.textPrimary
    property real size: 16
    property real strokeWidth: 1.8
    property bool respectPack: true
    property bool filled: false

    width: size
    height: size

    readonly property string pack: respectPack ? KairoTheme.npIconPack : "rounded"
    readonly property bool isWindowCtrl: name === "compact" || name === "min" || name === "max" || name === "close12" || name === "fullscreen"
    readonly property bool isSolidGlyph: name === "play" || name === "pause" || name === "prev" || name === "next" || name === "heartFilled" || name === "lyricsSolid" || name === "volSolid" || name === "eqSolid" || name === "queueSolid"
    readonly property bool useFontGlyph: !isWindowCtrl && IconGlyphs.has(name) && pack !== "pixel_retro" && pack !== "sharp"
    readonly property bool effFilled: (filled || isSolidGlyph || pack === "bold_glyph") && pack !== "wire_minimal" && pack !== "outlined"
    readonly property real effWght: {
        if (pack === "wire_minimal") return 260
        if (pack === "bold_glyph")   return 620
        if (pack === "outlined")     return 380
        return effFilled ? 520 : 400
    }
    readonly property real effFillAxis: effFilled ? 1.0 : 0.0
    readonly property bool hasBackdrop: !isWindowCtrl && (pack === "tonal_boxes" || pack === "split_capsule")
    readonly property real innerSize: hasBackdrop ? size * 0.72 : size

    readonly property real effStroke: {
        if (isWindowCtrl) return strokeWidth
        if (pack === "wire_minimal") return Math.max(1.1, strokeWidth * 0.68)
        if (pack === "pixel_retro")  return Math.max(2.0, strokeWidth * 1.15)
        if (pack === "bold_glyph")   return strokeWidth * 1.25
        if (pack === "sharp")        return strokeWidth * 0.95
        return strokeWidth
    }
    readonly property int capMode: (pack === "sharp" || pack === "pixel_retro") ? ShapePath.FlatCap : ShapePath.RoundCap
    readonly property int joinMode: (pack === "sharp" || pack === "pixel_retro") ? ShapePath.MiterJoin : ShapePath.RoundJoin
    readonly property string viewBoxSize: isWindowCtrl ? "12" : "24"
    readonly property real s: innerSize / Number(viewBoxSize)

    // Optional tonal / capsule backdrop for modular & split_capsule packs
    Rectangle {
        visible: root.hasBackdrop
        anchors.fill: parent
        radius: root.pack === "split_capsule" ? width * 0.5 : Math.max(2, KairoTheme.controlRadius * 0.55)
        color: Qt.rgba(root.color.r, root.color.g, root.color.b, 0.14)
        border.width: root.pack === "tonal_boxes" ? 1 : 0
        border.color: Qt.rgba(root.color.r, root.color.g, root.color.b, 0.28)
    }

    // Primary path: Zero-FBO DirectWrite variable font atlas (Material Symbols Rounded subset)
    Text {
        visible: root.useFontGlyph
        anchors.centerIn: parent
        text: IconGlyphs.glyph(root.name)
        color: root.color
        font.family: kairo.iconFontFamily
        font.pixelSize: Math.max(10, Math.round(root.innerSize * 1.06))
        font.variableAxes: ({ "FILL": root.effFillAxis, "wght": root.effWght })
        renderType: Text.QtRendering
        verticalAlignment: Text.AlignVCenter
        horizontalAlignment: Text.AlignHCenter
    }

    // Fallback + crisp pixel-aligned window controls: zero offscreen FBO CurveRenderer
    Item {
        visible: !root.useFontGlyph
        width: root.s * Number(root.viewBoxSize)
        height: root.s * Number(root.viewBoxSize)
        anchors.centerIn: parent

        Shape {
            anchors.fill: parent
            preferredRendererType: Shape.CurveRenderer
            transform: Scale { xScale: root.s; yScale: root.s }

            ShapePath {
                strokeColor: (!root.isWindowCtrl && root.effFilled) ? "transparent" : root.color
                fillColor: (!root.isWindowCtrl && root.effFilled) ? root.color : "transparent"
                strokeWidth: (!root.isWindowCtrl && root.effFilled) ? 0 : root.effStroke
                capStyle: root.capMode
                joinStyle: root.joinMode

                PathSvg {
                    path: {
                        switch (root.name) {
                        case "music":       return "M9 18V5l12-2v13 M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M15 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0";
                        case "search":      return "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0 M21 21l-4.35-4.35";
                        case "home":        return "M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z";
                        case "clock":       return "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M12 7v5l3 3";
                        case "user":        return "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2 M8 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0";
                        case "disc":        return "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0";
                        case "grid":        return "M4.5 3h4a1.5 1.5 0 0 1 1.5 1.5v4A1.5 1.5 0 0 1 8.5 10h-4A1.5 1.5 0 0 1 3 8.5v-4A1.5 1.5 0 0 1 4.5 3z M15.5 3h4A1.5 1.5 0 0 1 21 4.5v4a1.5 1.5 0 0 1-1.5 1.5h-4A1.5 1.5 0 0 1 14 8.5v-4A1.5 1.5 0 0 1 15.5 3z M4.5 14h4a1.5 1.5 0 0 1 1.5 1.5v4A1.5 1.5 0 0 1 8.5 21h-4A1.5 1.5 0 0 1 3 19.5v-4A1.5 1.5 0 0 1 4.5 14z M15.5 14h4a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-4a1.5 1.5 0 0 1-1.5-1.5v-4a1.5 1.5 0 0 1 1.5-1.5z";
                        case "composer":    return "M9 18V5l12-2v13 M12 10h9 M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0";
                        case "folder":      return "M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z";
                        case "layers":      return "M12 2L2 7l10 5 10-5-10-5z M2 17l10 5 10-5 M2 12l10 5 10-5";
                        case "heart":
                        case "heartFilled": return "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z";
                        case "playlist":    return "M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01";
                        case "download":    return "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5 M12 15V3";
                        case "devices":     return "M3.8 4h9.4A1.8 1.8 0 0 1 15 5.8v5.4a1.8 1.8 0 0 1-1.8 1.8H3.8A1.8 1.8 0 0 1 2 11.2V5.8A1.8 1.8 0 0 1 3.8 4z M5 16h7 M17.9 8h2.7A1.4 1.4 0 0 1 22 9.4v8.2a1.4 1.4 0 0 1-1.4 1.4h-2.7a1.4 1.4 0 0 1-1.4-1.4V9.4A1.4 1.4 0 0 1 17.9 8z";
                        case "sliders":     return "M4 21v-7 M4 10V3 M12 21v-9 M12 8V3 M20 21v-5 M20 12V3 M1 14h6 M9 8h6 M17 16h6";
                        case "radio":       return "M4.9 19.1C1 15.2 1 8.8 4.9 4.9 M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5 M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5 M19.1 4.9C23 8.8 23 15.1 19.1 19 M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0";
                        case "settings":    return "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6 M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c0 .66.39 1.26 1 1.51H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z";
                        case "palette":     return "M12 2a10 10 0 0 0 0 20c1.38 0 2.5-1.12 2.5-2.5 0-.62-.23-1.2-.62-1.64-.38-.42-.6-.96-.6-1.56 0-1.38 1.12-2.5 2.5-2.5H18c2.2 0 4-1.8 4-4 0-4.42-4.48-8-10-8z";
                        case "send":        return "M22 2L11 13 M22 2l-7 20-4-9-9-4 20-7z";
                        case "globe":       return "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M3 12h18 M12 3a14 14 0 0 1 0 18 M12 3a14 14 0 0 0 0 18";
                        case "sidebar":     return "M3 4h18v16H3z M9 4v16";
                        case "panelRight":  return "M3 4h18v16H3z M15 4v16";
                        case "refresh":     return "M21 12a9 9 0 1 1-3-6.7L21 8 M21 3v5h-5";
                        case "headphones":  return "M3 18v-6a9 9 0 0 1 18 0v6 M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3z M3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z";
                        case "play":        return "M7.5 4.8v14.4c0 .9.95 1.45 1.72.98l11.4-7.2a1.15 1.15 0 0 0 0-1.96l-11.4-7.2c-.77-.47-1.72.08-1.72.98z";
                        case "pause":       return "M6 4h4v16H6z M14 4h4v16h-4z";
                        case "prev":        return "M6 6h2v12H6z M9.5 12l8.5 6V6z";
                        case "next":        return "M6 18l8.5-6L6 6v12z M16 6h2v12h-2z";
                        case "shuffle":     return "M16 3h5v5 M4 20L21 3 M21 16v5h-5 M15 15l6 6 M4 4l5 5";
                        case "repeat":      return "M17 1l4 4-4 4 M3 11V9a4 4 0 0 1 4-4h14 M7 23l-4-4 4-4 M21 13v2a4 4 0 0 1-4 4H3";
                        case "lyrics":      return "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z";
                        case "queue":       return "M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01";
                        case "volume":      return "M11 5L6 9H2v6h4l5 4V5z M15.54 8.46a5 5 0 0 1 0 7.07 M19.07 4.93a10 10 0 0 1 0 14.14";
                        case "mute":        return "M11 5L6 9H2v6h4l5 4V5z M23 9l-6 6 M17 9l6 6";
                        case "chevronDown": return "M6 9l6 6 6-6";
                        case "back":        return "M15 18l-6-6 6-6";
                        case "plus":        return "M12 5v14 M5 12h14";
                        case "trash":       return "M3 6h18 M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6 M10 11v6 M14 11v6";
                        case "close":       return "M18 6L6 18 M6 6l12 12";
                        case "list":        return "M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01";
                        case "compact":     return "M2.7 2h6.6A1.2 1.2 0 0 1 10.5 3.2v5.6A1.2 1.2 0 0 1 9.3 10H2.7A1.2 1.2 0 0 1 1.5 8.8V3.2A1.2 1.2 0 0 1 2.7 2z M6 5.5h3v2.7H6z";
                        case "min":         return "M2 6h8";
                        case "max":         return "M3.2 2.2h5.6a1 1 0 0 1 1 1v5.6a1 1 0 0 1-1 1H3.2a1 1 0 0 1-1-1V3.2a1 1 0 0 1 1-1z";
                        case "fullscreen":  return "M1.5 4.5v-3h3 M7.5 1.5h3v3 M10.5 7.5v3h-3 M4.5 10.5h-3v-3";
                        case "check":       return "M20 6L9 17l-5-5";
                        case "close12":     return "M2.5 2.5l7 7 M9.5 2.5l-7 7";
                        default:            return "M9 18V5l12-2v13";
                        }
                    }
                }
            }
        }
    }
}
