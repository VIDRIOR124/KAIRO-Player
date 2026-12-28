import QtQuick
import QtQuick.Controls.Basic

Rectangle {
    id: root
    property string iconName: ""
    property string label: ""
    property string variant: "subtle"   // "primary" | "tonal" | "subtle" | "ghost" | "icon"
    property bool active: false
    property bool filledIcon: false
    property bool respectPack: true
    property string tooltipText: ""
    property string shortcutHint: ""
    property int buttonHeight: 34
    property real iconSize: variant === "icon" ? 16 : 14
    property real horizontalPad: variant === "icon" ? 0 : 14
    property bool enabledState: true
    signal clicked()

    readonly property bool isIconOnly: variant === "icon" || label.length === 0
    readonly property bool isPrimary: variant === "primary" || (variant === "subtle" && active) || (variant === "tonal" && active)
    readonly property color fgColor: {
        if (!enabledState) return KairoTheme.textMuted
        if (variant === "primary") return KairoTheme.text_on_accent
        if (active && (variant === "tonal" || variant === "icon" || variant === "ghost")) return KairoTheme.text_on_secondary_container
        if (active && variant === "subtle") return KairoTheme.text_on_accent
        if (variant === "tonal") return KairoTheme.text_on_secondary_container
        return ma.containsMouse ? KairoTheme.textPrimary : KairoTheme.textSecondary
    }
    readonly property real baseRadius: {
        if (KairoTheme.is_studio) return KairoTheme.control_radius
        if (isIconOnly) return ma.pressed && KairoTheme.expressive_motion ? height * 0.28 : height * 0.5
        if (variant === "primary" || variant === "tonal") {
            return ma.pressed && KairoTheme.expressive_motion ? Math.max(8, height * 0.28) : height * 0.5
        }
        return KairoTheme.control_radius
    }

    height: buttonHeight
    implicitHeight: buttonHeight
    implicitWidth: isIconOnly ? buttonHeight : Math.max(buttonHeight, row.implicitWidth + horizontalPad * 2)
    radius: baseRadius
    opacity: enabledState ? 1.0 : 0.45
    scale: (ma.pressed && enabledState && KairoTheme.expressive_motion) ? 0.95 : 1.0

    color: {
        if (variant === "primary") return ma.containsMouse ? Qt.lighter(KairoTheme.accent, 1.08) : KairoTheme.accent
        if (variant === "tonal") {
            if (active) return ma.containsMouse ? Qt.lighter(KairoTheme.secondary_container, 1.12) : KairoTheme.secondary_container
            return ma.containsMouse ? Qt.lighter(KairoTheme.surface_container_high, 1.12) : KairoTheme.surface_container_high
        }
        if (variant === "icon" || variant === "ghost") {
            if (active) return KairoTheme.secondary_container
            return ma.containsMouse ? KairoTheme.surface_container_high : "transparent"
        }
        // subtle
        if (active) return ma.containsMouse ? Qt.lighter(KairoTheme.accent, 1.08) : KairoTheme.accent
        return ma.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
    }

    border.width: (!KairoTheme.tonal_containment && variant !== "ghost" && variant !== "icon" && variant !== "primary") ? 1 : 0
    border.color: active ? KairoTheme.accent : KairoTheme.borderSubtle

    Behavior on radius { NumberAnimation { duration: KairoTheme.expressive_motion ? 180 : 0; easing.type: Easing.OutCubic } }
    Behavior on scale { NumberAnimation { duration: KairoTheme.expressive_motion ? 150 : 0; easing.type: Easing.OutBack; easing.overshoot: 1.4 } }

    Row {
        id: row
        anchors.centerIn: parent
        spacing: (root.iconName.length > 0 && root.label.length > 0) ? 7 : 0
        KairoIcon {
            visible: root.iconName.length > 0
            name: root.iconName
            size: root.iconSize
            color: root.fgColor
            filled: root.filledIcon || (root.active && root.variant !== "subtle")
            respectPack: root.respectPack
            anchors.verticalCenter: parent.verticalCenter
        }
        Text {
            visible: root.label.length > 0
            text: root.label
            color: root.fgColor
            font.family: KairoTheme.uiFont
            font.pixelSize: 12
            font.bold: root.variant === "primary" || root.active
            anchors.verticalCenter: parent.verticalCenter
        }
    }

    ToolTip {
        id: btnTip
        visible: ma.containsMouse && root.tooltipText.length > 0
        delay: 420
        text: root.shortcutHint.length > 0 ? (root.tooltipText + " (" + root.shortcutHint + ")") : root.tooltipText
        contentItem: Text {
            text: btnTip.text
            color: KairoTheme.textPrimary
            font.family: KairoTheme.uiFont
            font.pixelSize: 11
        }
        background: Rectangle {
            color: KairoTheme.surface_container_high
            radius: Math.max(4, KairoTheme.control_radius * 0.7)
            border.width: KairoTheme.tonal_containment ? 0 : 1
            border.color: KairoTheme.borderStrong
        }
    }

    MouseArea {
        id: ma
        anchors.fill: parent
        enabled: root.enabledState
        hoverEnabled: true
        cursorShape: root.enabledState ? Qt.PointingHandCursor : Qt.ArrowCursor
        onClicked: root.clicked()
    }
}
