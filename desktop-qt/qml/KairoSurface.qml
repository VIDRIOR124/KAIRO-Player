import QtQuick

Rectangle {
    id: root
    property color baseColor: KairoTheme.surface_container
    property color accentTint: KairoTheme.accent
    property color customBorder: KairoTheme.borderSubtle
    property bool forceBorder: false
    property real customRadius: KairoTheme.card_radius
    property bool isFloating: false
    property var backdropSource: null
    property var backdropRoot: null

    readonly property string mat: KairoTheme.surfaceMaterial
    readonly property bool isGlassSurface: KairoTheme.is_glass || mat !== "normal"
    readonly property string gLevel: KairoTheme.glass_level
    readonly property bool useGpuBlur: isGlassSurface && gLevel !== "flat" && isFloating && (backdropRoot !== null || backdropSource !== null) && visible
    readonly property bool showBorder: forceBorder || (KairoTheme.is_studio && KairoTheme.borderStrength !== "none") || (isGlassSurface && gLevel !== "flat")

    radius: customRadius
    clip: true
    color: "transparent"

    Behavior on customRadius { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }

    // 1) Zero-shader-compiler hardware mipmap frosted glass (0 ms in normal / flat mode)
    Loader {
        id: blurLoader
        active: root.useGpuBlur
        anchors.fill: parent
        z: -3
        sourceComponent: ShaderEffectSource {
            anchors.fill: parent
            readonly property var srcItem: root.backdropRoot ? root.backdropRoot : root.backdropSource
            sourceItem: srcItem
            sourceRect: {
                if (!srcItem) return Qt.rect(0, 0, 1, 1)
                var _ = root.x + root.y + root.width + root.height + srcItem.width + srcItem.height
                var p = root.mapToItem(srcItem, 0, 0)
                return Qt.rect(p.x, p.y, Math.max(4, root.width), Math.max(4, root.height))
            }
            textureSize: Qt.size(
                Math.max(16, Math.round(root.width / (root.gLevel === "liquid" || root.mat === "liquid_glass" ? 10 : 8))),
                Math.max(8,  Math.round(root.height / (root.gLevel === "liquid" || root.mat === "liquid_glass" ? 10 : 8)))
            )
            live: root.useGpuBlur
            smooth: true
            mipmap: true
            hideSource: false
        }
    }

    // 2) Tonal fill or adaptive luminance scrim for glass (z: -2 so all children sit cleanly above)
    Rectangle {
        anchors.fill: parent
        radius: root.radius
        z: -2
        color: {
            var a = 1.0
            if (root.isGlassSurface && root.gLevel !== "flat") {
                if (root.mat === "liquid_glass" || root.gLevel === "liquid")
                    a = root.isFloating ? KairoTheme.adaptiveScrimAlpha : Math.min(0.92, KairoTheme.adaptiveScrimAlpha + 0.08)
                else if (root.mat === "glossy_2000s")
                    a = root.isFloating ? Math.min(0.90, KairoTheme.adaptiveScrimAlpha + 0.04) : 0.88
                else if (root.mat === "frosted_acrylic")
                    a = root.isFloating ? Math.min(0.86, KairoTheme.adaptiveScrimAlpha + 0.02) : 0.88
                else if (root.mat === "smoked_glass")
                    a = root.isFloating ? Math.max(0.70, KairoTheme.adaptiveScrimAlpha) : 0.86
                else if (root.mat === "holo_prism")
                    a = root.isFloating ? KairoTheme.adaptiveScrimAlpha : 0.88
                else
                    a = root.isFloating ? KairoTheme.adaptiveScrimAlpha : 0.90
            }
            return Qt.rgba(root.baseColor.r, root.baseColor.g, root.baseColor.b, a)
        }
    }

    border.width: showBorder ? 1 : 0
    border.color: {
        if (forceBorder) return customBorder
        if (isGlassSurface && gLevel !== "flat") {
            if (mat === "holo_prism")      return Qt.rgba(accentTint.r, accentTint.g, accentTint.b, 0.48)
            if (mat === "liquid_glass")    return "#2effffff"
            if (mat === "glossy_2000s")    return "#3bffffff"
            if (mat === "frosted_acrylic") return "#22ffffff"
            if (mat === "smoked_glass")    return "#1affffff"
            return "#24ffffff"
        }
        return customBorder
    }

    // 3) Glossy 2000s top bevel sheen (upper 24% only)
    Rectangle {
        visible: root.isGlassSurface && root.mat === "glossy_2000s" && root.gLevel !== "flat"
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        height: Math.min(26, parent.height * 0.24)
        radius: root.radius
        z: -1
        gradient: Gradient {
            GradientStop { position: 0.0; color: "#2effffff" }
            GradientStop { position: 1.0; color: "#00ffffff" }
        }
    }

    // 4) Subtle prism spectral wash
    Rectangle {
        visible: root.isGlassSurface && root.mat === "holo_prism" && root.gLevel !== "flat"
        anchors.fill: parent
        radius: root.radius
        z: -1
        gradient: Gradient {
            orientation: Gradient.Horizontal
            GradientStop { position: 0.0; color: Qt.rgba(0.45, 0.90, 1.0, 0.09) }
            GradientStop { position: 0.5; color: Qt.rgba(0.75, 0.50, 1.0, 0.06) }
            GradientStop { position: 1.0; color: Qt.rgba(1.0, 0.45, 0.78, 0.09) }
        }
    }

    // 5) Crisp hairline inner top specular edge (glass + studio subtle bevel)
    Rectangle {
        visible: (root.isGlassSurface && root.mat !== "smoked_glass" && root.gLevel !== "flat") || KairoTheme.is_studio
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.leftMargin: Math.min(root.radius, 16)
        anchors.rightMargin: Math.min(root.radius, 16)
        height: 1
        z: -1
        color: {
            if (root.isGlassSurface && root.mat === "holo_prism") return Qt.rgba(root.accentTint.r, root.accentTint.g, root.accentTint.b, 0.58)
            if (root.isGlassSurface && (root.mat === "liquid_glass" || root.gLevel === "liquid")) return "#42ffffff"
            if (root.isGlassSurface && root.mat === "glossy_2000s") return "#52ffffff"
            if (root.isGlassSurface && root.mat === "frosted_acrylic") return "#26ffffff"
            return "#0cffffff"
        }
    }
}
