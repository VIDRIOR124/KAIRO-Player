import QtQuick
import QtQuick.Layouts

Rectangle {
    id: root
    signal expandRequested()

    color: KairoTheme.bg

    // Pre-blurred subtle cover ambient
    Image {
        anchors.fill: parent
        source: kairo.currentTrackId.length > 0 ? ("image://kairo-blur/" + kairo.currentTrackId) : ""
        fillMode: Image.PreserveAspectCrop
        asynchronous: true
        cache: true
        opacity: 0.35
    }

    RowLayout {
        anchors.fill: parent
        anchors.margins: 10
        spacing: 12

        // Cover art (click expands)
        Rectangle {
            width: 84; height: 84; radius: 3
            color: "#1c1e24"
            border.color: "#2c303a"
            clip: true
            Image {
                anchors.fill: parent
                source: kairo.currentTrackId.length > 0 ? ("image://kairo-art/" + kairo.currentTrackId) : ""
                sourceSize: Qt.size(168, 168)
                fillMode: Image.PreserveAspectCrop
                asynchronous: true
                cache: true
                visible: status === Image.Ready
            }
            KairoIcon { anchors.centerIn: parent; name: "music"; size: 28; color: "#5e6370"; visible: kairo.currentTrackId.length === 0 }
            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.expandRequested() }
        }

        ColumnLayout {
            Layout.fillWidth: true
            Layout.fillHeight: true
            spacing: 4

            RowLayout {
                Layout.fillWidth: true
                spacing: 6
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: kairo.title; color: "#f1efea"; font.pixelSize: 13; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                    Text { text: kairo.artist; color: "#9699a2"; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                }
                KairoIcon {
                    name: kairo.isFavorite ? "heartFilled" : "heart"
                    size: 14
                    color: kairo.isFavorite ? KairoTheme.accent : KairoTheme.textMuted
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.toggleFavorite(kairo.currentTrackId) }
                }
            }

            // Seekbar + time
            RowLayout {
                Layout.fillWidth: true
                spacing: 8
                Item {
                    Layout.fillWidth: true
                    height: 10
                    Rectangle {
                        anchors.verticalCenter: parent.verticalCenter
                        width: parent.width; height: 3; radius: 1; color: "#252831"
                        Rectangle {
                            height: parent.height
                            width: kairo.durationSec > 0 ? parent.width * Math.min(1, Math.max(0, kairo.positionSec / kairo.durationSec)) : 0
                            color: KairoTheme.accent
                        }
                    }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: (m) => { if (kairo.durationSec > 0) kairo.seekSeconds((m.x / width) * kairo.durationSec) } }
                }
            Text {
                text: kairo.formatTime(kairo.livePositionSec) + " / " + kairo.formatTime(kairo.durationSec)
                color: KairoTheme.textMuted
                font.family: KairoTheme.monoFont
                font.pixelSize: 9
            }
            }

            // Controls
            RowLayout {
                Layout.fillWidth: true
                spacing: 12
                Item { Layout.fillWidth: true }
                KairoIcon { name: "shuffle"; size: 13; color: kairo.shuffleMode !== "OFF" ? KairoTheme.accent : KairoTheme.textMuted; MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.cycleShuffle() } }
                KairoIcon { name: "prev"; size: 16; color: KairoTheme.textPrimary; MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.prevTrack() } }
                Rectangle {
                    width: 30; height: 30; radius: KairoTheme.controlRadius
                    color: KairoTheme.accent
                    KairoIcon { anchors.centerIn: parent; name: kairo.isPlaying ? "pause" : "play"; size: 15; color: KairoTheme.accentOnFill }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.togglePlayPause() }
                }
                KairoIcon { name: "next"; size: 16; color: KairoTheme.textPrimary; MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.nextTrack() } }
                KairoIcon { name: "repeat"; size: 13; color: kairo.repeatMode !== "OFF" ? KairoTheme.accent : KairoTheme.textMuted; MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.cycleRepeat() } }
                Item { Layout.fillWidth: true }
            }
        }
    }
}
