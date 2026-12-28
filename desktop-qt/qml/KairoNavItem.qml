import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Rectangle {
    id: root
    property string viewKey: ""
    property string iconName: ""
    property string label: ""
    property bool collapsed: false
    property bool showDot: false
    property color dotColor: KairoTheme.accentBitPerfect
    property bool activeOverride: false
    property bool useOverride: false

    readonly property bool active: useOverride ? activeOverride : (
        kairo.activeView === viewKey
        || (viewKey === "network" && (kairo.activeView === "connect" || kairo.activeView === "repos"))
    )

    signal clicked()

    Layout.fillWidth: true
    height: 36
    radius: KairoTheme.is_studio ? Math.max(4, KairoTheme.control_radius) : (collapsed ? 18 : 18)
    color: active ? KairoTheme.secondary_container : (ma.containsMouse ? KairoTheme.surface_container_high : "transparent")
    border.width: (KairoTheme.is_studio && active) ? 1 : 0
    border.color: KairoTheme.accent
    scale: (ma.pressed && KairoTheme.expressive_motion) ? 0.97 : 1.0

    Behavior on scale { NumberAnimation { duration: KairoTheme.expressive_motion ? 130 : 0; easing.type: Easing.OutCubic } }

    // Studio Pro left accent notch
    Rectangle {
        visible: KairoTheme.is_studio && root.active
        anchors.left: parent.left
        anchors.verticalCenter: parent.verticalCenter
        width: 3
        height: 16
        radius: 1.5
        color: KairoTheme.accent
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: root.collapsed ? 0 : 12
        anchors.rightMargin: root.collapsed ? 0 : 12
        spacing: 11

        KairoIcon {
            Layout.alignment: Qt.AlignCenter
            name: root.iconName
            size: 17
            filled: root.active
            color: root.active ? KairoTheme.text_on_secondary_container : (ma.containsMouse ? KairoTheme.textPrimary : KairoTheme.textSecondary)
        }
        Text {
            visible: !root.collapsed
            text: root.label
            color: root.active ? KairoTheme.text_on_secondary_container : (ma.containsMouse ? KairoTheme.textPrimary : KairoTheme.textSecondary)
            font.family: KairoTheme.uiFont
            font.pixelSize: 13
            font.weight: root.active ? Font.DemiBold : Font.Normal
            elide: Text.ElideRight
            Layout.fillWidth: true
        }
        Rectangle {
            visible: !root.collapsed && root.showDot
            width: 7; height: 7; radius: 3.5
            color: root.dotColor
        }
    }

    // Small status dot on collapsed rail
    Rectangle {
        visible: root.collapsed && root.showDot
        anchors.right: parent.right
        anchors.top: parent.top
        anchors.margins: 6
        width: 6; height: 6; radius: 3
        color: root.dotColor
    }

    ToolTip {
        id: navTip
        visible: root.collapsed && ma.containsMouse && root.label.length > 0
        delay: 300
        text: root.label
        contentItem: Text {
            text: navTip.text
            color: KairoTheme.textPrimary
            font.family: KairoTheme.uiFont
            font.pixelSize: 11
        }
        background: Rectangle {
            color: KairoTheme.surface_container_high
            radius: 6
        }
    }

    MouseArea {
        id: ma
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        onClicked: root.clicked()
    }
}
