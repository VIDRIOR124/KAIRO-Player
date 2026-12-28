import QtQuick
import QtQuick.Layouts

Rectangle {
    id: root
    required property var targetWindow
    property bool miniMode: false
    property bool isFullscreen: false
    property bool sidebarCollapsed: false
    property bool rightPanelOpen: false
    signal toggleSidebarClicked()
    signal toggleRightPanelClicked()
    signal openSettingsClicked()
    signal openDesignClicked()
    signal shuffleAllClicked()
    signal openSearchClicked()
    signal openSignalPathClicked()
    signal toggleMiniClicked()
    signal toggleFullscreenClicked()

    height: 40
    color: KairoTheme.bg

    Rectangle {
        visible: KairoTheme.is_studio
        anchors.left: parent.left; anchors.right: parent.right; anchors.bottom: parent.bottom
        height: 1; color: KairoTheme.borderSubtle
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 10
        spacing: 4

        // Collapse / Expand Sidebar Rail
        KairoButton {
            visible: !root.miniMode
            variant: "icon"
            iconName: "sidebar"
            buttonHeight: 30
            iconSize: 15
            respectPack: false
            active: root.sidebarCollapsed
            tooltipText: KairoTheme.tr("sidebar_toggle")
            shortcutHint: "Ctrl+B"
            onClicked: root.toggleSidebarClicked()
        }

        // Drag area (brand + live Signal Path LED pill)
        Item {
            Layout.fillWidth: true
            Layout.fillHeight: true

            Row {
                anchors.left: parent.left
                anchors.leftMargin: 6
                anchors.verticalCenter: parent.verticalCenter
                spacing: 9

                KairoIcon {
                    name: "music"
                    size: 16
                    filled: true
                    respectPack: false
                    color: KairoTheme.accent
                    anchors.verticalCenter: parent.verticalCenter
                }

                Text {
                    text: "KAIRO"
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.monoFont
                    font.pixelSize: 12; font.bold: true; font.letterSpacing: 1.8
                    anchors.verticalCenter: parent.verticalCenter
                }

                Text {
                    text: "v" + kairo.appVersion
                    color: KairoTheme.textMuted
                    font.family: KairoTheme.monoFont
                    font.pixelSize: 10
                    anchors.verticalCenter: parent.verticalCenter
                }

                // Interactive Signal Path LED pill with protected redundant shape glyph
                Rectangle {
                    visible: !root.miniMode
                    height: 22; radius: KairoTheme.is_studio ? 3 : 11
                    anchors.verticalCenter: parent.verticalCenter
                    color: kairo.isLiveRadio ? "#2a1212" : ((kairo.isBitPerfect || kairo.isDsd) ? "#13261b" : KairoTheme.surface_container)
                    border.color: kairo.isLiveRadio ? KairoTheme.accentError : ((kairo.isBitPerfect || kairo.isDsd) ? KairoTheme.accentBitPerfect : KairoTheme.borderSubtle)
                    border.width: (KairoTheme.is_studio || kairo.isLiveRadio || kairo.isBitPerfect || kairo.isDsd) ? 1 : 0
                    implicitWidth: tpRow.implicitWidth + 16

                    Row {
                        id: tpRow; anchors.centerIn: parent; spacing: 6
                        Rectangle {
                            width: 6; height: 6; radius: 3; anchors.verticalCenter: parent.verticalCenter
                            color: kairo.isLiveRadio ? KairoTheme.accentErrorInk : (kairo.isDsd ? KairoTheme.accentDsd : (kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textMuted))
                        }
                        Text {
                            text: kairo.isLiveRadio ? "LIVE"
                                : (kairo.isDsd ? "◆ DSD"
                                   : (kairo.isBitPerfect ? (kairo.selectedOutputMode === 2 ? "● ASIO BP" : "● BIT-PERFECT")
                                      : (kairo.transportLabel.length > 0 ? kairo.transportLabel : "PCM")))
                            color: kairo.isLiveRadio ? KairoTheme.accentErrorInk : (kairo.isDsd ? KairoTheme.accentDsd : (kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary))
                            font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                        }
                    }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.openSignalPathClicked() }
                }
            }

            DragHandler {
                grabPermissions: TapHandler.TakeOverForbidden
                onActiveChanged: if (active) root.targetWindow.startSystemMove()
            }
            MouseArea {
                anchors.fill: parent
                acceptedButtons: Qt.LeftButton
                z: -1
                onDoubleClicked: {
                    if (root.miniMode) return
                    if (root.targetWindow.visibility === Window.Maximized) root.targetWindow.showNormal()
                    else root.targetWindow.showMaximized()
                }
            }
        }

        // Icon-only quick actions with tooltips & keyboard hints
        Row {
            visible: !root.miniMode
            spacing: 4
            Layout.rightMargin: 8

            KairoButton {
                visible: kairo.totalTracks > 0
                variant: "tonal"
                iconName: "shuffle"
                buttonHeight: 30
                iconSize: 15
                tooltipText: KairoTheme.tr("shuffle_hifi")
                onClicked: root.shuffleAllClicked()
            }
            KairoButton {
                variant: "icon"
                iconName: "search"
                buttonHeight: 30
                iconSize: 15
                respectPack: false
                tooltipText: KairoTheme.tr("search")
                shortcutHint: "Ctrl+K"
                onClicked: root.openSearchClicked()
            }
            KairoButton {
                variant: "icon"
                iconName: "palette"
                buttonHeight: 30
                iconSize: 15
                respectPack: false
                active: kairo.activeView === "design"
                tooltipText: KairoTheme.tr("design")
                onClicked: root.openDesignClicked()
            }
            KairoButton {
                variant: "icon"
                iconName: "settings"
                buttonHeight: 30
                iconSize: 15
                respectPack: false
                tooltipText: KairoTheme.tr("settings")
                onClicked: root.openSettingsClicked()
            }
            KairoButton {
                variant: "icon"
                iconName: "panelRight"
                buttonHeight: 30
                iconSize: 15
                respectPack: false
                active: root.rightPanelOpen
                tooltipText: KairoTheme.tr("panel_right")
                onClicked: root.toggleRightPanelClicked()
            }
        }

        // Window controls (pixel-crisp Shape.CurveRenderer, 0 FBO)
        Row {
            Layout.fillHeight: true
            spacing: 0

            Rectangle {
                visible: !root.miniMode
                width: 40; height: root.height
                color: fsMa.containsMouse ? KairoTheme.surface_container_high : "transparent"
                KairoIcon { anchors.centerIn: parent; name: "fullscreen"; size: 12; strokeWidth: 1.2; respectPack: false; color: root.isFullscreen ? KairoTheme.accent : KairoTheme.textSecondary }
                MouseArea { id: fsMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.toggleFullscreenClicked() }
            }
            Rectangle {
                width: 40; height: root.height
                color: cmpMa.containsMouse ? KairoTheme.surface_container_high : "transparent"
                KairoIcon { anchors.centerIn: parent; name: "compact"; size: 12; strokeWidth: 1.2; respectPack: false; color: root.miniMode ? KairoTheme.accent : KairoTheme.textSecondary }
                MouseArea { id: cmpMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.toggleMiniClicked() }
            }
            Rectangle {
                width: 40; height: root.height
                color: minMa.containsMouse ? KairoTheme.surface_container_high : "transparent"
                KairoIcon { anchors.centerIn: parent; name: "min"; size: 12; strokeWidth: 1.2; respectPack: false; color: KairoTheme.textSecondary }
                MouseArea { id: minMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.targetWindow.showMinimized() }
            }
            Rectangle {
                visible: !root.miniMode
                width: 40; height: root.height
                color: maxMa.containsMouse ? KairoTheme.surface_container_high : "transparent"
                KairoIcon { anchors.centerIn: parent; name: "max"; size: 12; strokeWidth: 1.2; respectPack: false; color: KairoTheme.textSecondary }
                MouseArea {
                    id: maxMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (root.targetWindow.visibility === Window.Maximized) root.targetWindow.showNormal()
                        else root.targetWindow.showMaximized()
                    }
                }
            }
            Rectangle {
                width: 44; height: root.height
                color: clsMa.containsMouse ? "#c42b1c" : "transparent"
                KairoIcon { anchors.centerIn: parent; name: "close12"; size: 12; strokeWidth: 1.3; respectPack: false; color: clsMa.containsMouse ? "#ffffff" : KairoTheme.textSecondary }
                MouseArea { id: clsMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.targetWindow.close() }
            }
        }
    }
}
