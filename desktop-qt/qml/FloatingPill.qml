import QtQuick
import QtQuick.Layouts

KairoSurface {
    id: root
    property bool lyricsOpen: false
    property bool queueOpen: false
    property bool volumeOpen: false
    signal openNowPlaying()
    signal toggleConnect()
    signal toggleLyrics()
    signal toggleQueue()
    signal toggleVolume()

    isFloating: true
    baseColor: KairoTheme.surface_container_high
    customRadius: KairoTheme.is_studio ? Math.max(6, KairoTheme.card_radius) : 24
    height: 70
    width: Math.min(parent ? parent.width - 36 : 640, 700)

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 12
        anchors.rightMargin: 12
        anchors.bottomMargin: 10
        spacing: 12
        z: 4

        // Asymmetric Connected Transport Group (Prev | Wide Primary Play Pill | Next)
        Row {
            spacing: 3
            Rectangle {
                width: 34; height: 38
                topLeftRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 18
                bottomLeftRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 18
                topRightRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 8
                bottomRightRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 8
                color: pMa.containsMouse ? Qt.lighter(KairoTheme.surface_container, 1.18) : KairoTheme.surface_container
                Behavior on color { ColorAnimation { duration: 120 } }
                KairoIcon { anchors.centerIn: parent; name: "prev"; size: 17; color: KairoTheme.textPrimary }
                MouseArea {
                    id: pMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                    onClicked: kairo.isLiveRadio ? kairo.prevRadioStation() : kairo.prevTrack()
                }
            }
            Rectangle {
                width: KairoTheme.is_studio ? 42 : 54
                height: 40
                radius: KairoTheme.npPlayStyle === "block" || KairoTheme.is_studio ? Math.max(4, KairoTheme.control_radius)
                    : (KairoTheme.npPlayStyle === "circle" ? 20 : (kairo.isPlaying ? 12 : 20))
                color: KairoTheme.npPlayStyle === "minimal_icon" ? "transparent" : (playMa.containsMouse ? Qt.lighter(KairoTheme.accent, 1.08) : KairoTheme.accent)
                scale: (playMa.pressed && KairoTheme.expressive_motion) ? 0.94 : 1.0
                Behavior on radius { NumberAnimation { duration: KairoTheme.expressive_motion ? 180 : 0; easing.type: Easing.OutCubic } }
                Behavior on scale { NumberAnimation { duration: KairoTheme.expressive_motion ? 140 : 0; easing.type: Easing.OutBack; easing.overshoot: 1.4 } }
                KairoIcon {
                    anchors.centerIn: parent
                    name: kairo.isPlaying ? "pause" : "play"
                    size: 20
                    color: KairoTheme.npPlayStyle === "minimal_icon" ? KairoTheme.accent : KairoTheme.text_on_accent
                }
                MouseArea { id: playMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.togglePlayPause() }
            }
            Rectangle {
                width: 34; height: 38
                topLeftRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 8
                bottomLeftRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 8
                topRightRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 18
                bottomRightRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 18
                color: nMa.containsMouse ? Qt.lighter(KairoTheme.surface_container, 1.18) : KairoTheme.surface_container
                Behavior on color { ColorAnimation { duration: 120 } }
                KairoIcon { anchors.centerIn: parent; name: "next"; size: 17; color: KairoTheme.textPrimary }
                MouseArea {
                    id: nMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                    onClicked: kairo.isLiveRadio ? kairo.nextRadioStation() : kairo.nextTrack()
                }
            }
        }

        // Track / Radio artwork + metadata
        Item {
            Layout.fillWidth: true
            Layout.preferredHeight: 44

            RowLayout {
                anchors.fill: parent; spacing: 11

                Rectangle {
                    width: 42; height: 42; radius: Math.max(4, KairoTheme.artwork_radius * 0.78)
                    color: KairoTheme.surface_container
                    border.color: KairoTheme.borderSubtle; border.width: KairoTheme.tonal_containment ? 0 : 1
                    clip: true
                    Image {
                        id: fpArtImg
                        anchors.fill: parent
                        source: kairo.isLiveRadio ? kairo.netImageUrl(kairo.activeRadioFavicon) : (kairo.currentTrackId.length > 0 ? ("image://kairo-art/" + kairo.currentTrackId) : "")
                        sourceSize: Qt.size(84, 84)
                        fillMode: Image.PreserveAspectCrop; asynchronous: true; cache: true
                        visible: status === Image.Ready
                    }
                    KairoIcon {
                        anchors.centerIn: parent
                        name: kairo.isLiveRadio ? "radio" : "music"
                        size: 18; color: kairo.isLiveRadio ? KairoTheme.accent : KairoTheme.textMuted
                        visible: fpArtImg.status !== Image.Ready
                    }
                }

                ColumnLayout {
                    Layout.fillWidth: true; spacing: 1
                    RowLayout {
                        Layout.fillWidth: true; spacing: 6
                        Text {
                            text: kairo.isLiveRadio ? kairo.activeRadioName : (kairo.currentTrackId.length > 0 ? kairo.title : KairoTheme.tr("not_playing"))
                            color: KairoTheme.textPrimary
                            font.family: KairoTheme.uiFont; font.pixelSize: 13; font.weight: Font.DemiBold
                            elide: Text.ElideRight; Layout.fillWidth: true
                        }
                        Rectangle {
                            visible: kairo.isLiveRadio || (kairo.currentTrackId.length > 0 && (kairo.isBitPerfect || kairo.qualityBadge.length > 0))
                            height: 16; radius: KairoTheme.is_studio ? 3 : 8
                            color: kairo.isLiveRadio ? "#2a1212" : KairoTheme.surface_container_low
                            border.color: kairo.isLiveRadio ? KairoTheme.accentError : (kairo.isDsd ? KairoTheme.accentDsd : KairoTheme.borderStrong)
                            border.width: (KairoTheme.is_studio || kairo.isLiveRadio || kairo.isDsd) ? 1 : 0
                            implicitWidth: pbTxt.implicitWidth + 10
                            Text {
                                id: pbTxt; anchors.centerIn: parent
                                text: kairo.isLiveRadio ? "● LIVE" : (kairo.isDsd ? "◆ " + kairo.qualityBadge : (kairo.isBitPerfect ? "● BP" : kairo.qualityBadge))
                                color: kairo.isLiveRadio ? KairoTheme.accentErrorInk : (kairo.isDsd ? KairoTheme.accentDsd : (kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary))
                                font.family: KairoTheme.monoFont; font.pixelSize: 8; font.bold: true
                            }
                        }
                    }
                    Text {
                        text: kairo.isLiveRadio
                            ? (kairo.activeRadioCountry + (kairo.activeRadioCodec.length > 0 ? " · " + kairo.activeRadioCodec.toUpperCase() : ""))
                            : (kairo.currentTrackId.length > 0 ? kairo.artist : KairoTheme.tr("ready_bp"))
                        color: KairoTheme.textSecondary
                        font.family: KairoTheme.uiFont; font.pixelSize: 11
                        elide: Text.ElideRight; Layout.fillWidth: true
                    }
                }
            }

            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.openNowPlaying() }
        }

        // Right icon-only action buttons with ToolTips
        Row {
            spacing: 2
            KairoButton {
                variant: "icon"; iconName: "devices"; buttonHeight: 32; iconSize: 16
                active: kairo.controllingRemote
                tooltipText: KairoTheme.tr("devices")
                onClicked: root.toggleConnect()
            }
            KairoButton {
                variant: "icon"; iconName: "lyrics"; buttonHeight: 32; iconSize: 16
                active: root.lyricsOpen
                tooltipText: KairoTheme.tr("lyrics")
                onClicked: root.toggleLyrics()
            }
            KairoButton {
                variant: "icon"; iconName: "queue"; buttonHeight: 32; iconSize: 16
                active: root.queueOpen
                tooltipText: KairoTheme.tr("queue")
                onClicked: root.toggleQueue()
            }
            KairoButton {
                variant: "icon"; iconName: kairo.muted || kairo.volumePercent === 0 ? "mute" : "volume"; buttonHeight: 32; iconSize: 16
                active: root.volumeOpen
                tooltipText: "Volumen"
                onClicked: root.toggleVolume()
            }
        }
    }

    // Bottom customizable seekbar (glides smoothly via livePositionSec)
    KairoSeekbar {
        z: 4
        visible: !kairo.isLiveRadio
        anchors.left: parent.left; anchors.right: parent.right; anchors.bottom: parent.bottom
        anchors.leftMargin: 12; anchors.rightMargin: 12; anchors.bottomMargin: 0
        height: 14
        thickness: Math.min(4.5, Math.max(2.5, KairoTheme.npSeekbarThickness * 0.8))
        value: kairo.durationSec > 0 ? Math.min(1, Math.max(0, kairo.livePositionSec / kairo.durationSec)) : 0
        playing: kairo.isPlaying
        onSeekRequested: (ratio) => { if (kairo.durationSec > 0) kairo.seekSeconds(ratio * kairo.durationSec) }
    }
}
