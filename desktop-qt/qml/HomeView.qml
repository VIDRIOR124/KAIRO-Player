import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

ScrollView {
    id: root
    clip: true
    contentWidth: availableWidth

    SmoothWheel { flickable: root.contentItem }

    signal navigateView(string viewName)

    component AlbumCard: Rectangle {
        property var itemData
        property string kind: "album"
        property bool playDirect: false

        width: 176
        height: 228
        radius: KairoTheme.card_radius
        color: cardMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
        border.color: cardMa.containsMouse ? KairoTheme.borderStrong : KairoTheme.borderSubtle
        border.width: KairoTheme.tonal_containment ? 0 : 1
        scale: (cardMa.containsMouse && KairoTheme.animationsMode !== "reduced") ? 1.02 : 1.0
        Behavior on scale { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }
        Behavior on color { ColorAnimation { duration: 140 } }

        ColumnLayout {
            anchors.fill: parent
            anchors.margins: 10
            spacing: 7

            Rectangle {
                Layout.fillWidth: true
                Layout.preferredHeight: 154
                radius: KairoTheme.artwork_radius
                color: KairoTheme.surface_container_low
                clip: true

                Image {
                    id: cardArtImg
                    anchors.fill: parent
                    source: itemData.trackId ? ("image://kairo-art/" + itemData.trackId) : ""
                    sourceSize: Qt.size(200, 200)
                    fillMode: Image.PreserveAspectCrop
                    asynchronous: true
                    cache: true
                    visible: !!itemData.trackId && status === Image.Ready
                }
                KairoIcon {
                    anchors.centerIn: parent
                    name: "music"
                    size: 36
                    color: KairoTheme.textMuted
                    visible: !itemData.trackId || cardArtImg.status !== Image.Ready
                }

                // Vintage Japanese Obi Strip (active signature identity!)
                Rectangle {
                    visible: kairo.showObi && (itemData.badge || "").length > 0
                    anchors.left: parent.left
                    anchors.top: parent.top
                    anchors.bottom: parent.bottom
                    width: 22
                    color: itemData.isDsd ? KairoTheme.accentDsd : (itemData.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                    opacity: 0.94
                    Text {
                        anchors.centerIn: parent
                        rotation: -90
                        text: itemData.isDsd ? "SACD" : (itemData.tier === "HR" ? "HI-RES" : "LOSSLESS")
                        color: KairoTheme.bg
                        font.family: KairoTheme.monoFont
                        font.pixelSize: 8
                        font.bold: true
                        font.letterSpacing: 1.2
                    }
                }

                // Hover Play FAB
                Rectangle {
                    anchors.right: parent.right
                    anchors.bottom: parent.bottom
                    anchors.rightMargin: 8
                    anchors.bottomMargin: cardMa.containsMouse ? 8 : 2
                    width: 36; height: 36
                    radius: KairoTheme.is_studio ? 6 : 18
                    color: KairoTheme.accent
                    opacity: cardMa.containsMouse ? 1.0 : 0.0
                    Behavior on opacity { NumberAnimation { duration: 150; easing.type: Easing.OutCubic } }
                    Behavior on anchors.bottomMargin { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                    KairoIcon { anchors.centerIn: parent; name: "play"; size: 17; color: KairoTheme.text_on_accent }
                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (playDirect) kairo.playTrack(itemData.trackId)
                            else kairo.playCollection(kind, itemData.album || itemData.name, false)
                        }
                    }
                }
            }

            Text {
                text: itemData.album || itemData.name || ""
                color: KairoTheme.textPrimary
                font.family: KairoTheme.uiFont
                font.pixelSize: 12
                font.weight: Font.DemiBold
                elide: Text.ElideRight
                Layout.fillWidth: true
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 6
                Text {
                    text: itemData.artist || itemData.subtitle || ""
                    color: KairoTheme.textMuted
                    font.family: KairoTheme.uiFont
                    font.pixelSize: 11
                    elide: Text.ElideRight
                    Layout.fillWidth: true
                }
                Rectangle {
                    visible: KairoTheme.showQualityBadges && (itemData.badge || "").length > 0
                    height: 16; radius: KairoTheme.is_studio ? 2 : 8
                    color: itemData.isDsd ? "#2f2612" : (itemData.tier === "HR" ? "#262112" : "#251a30")
                    border.color: itemData.isDsd ? KairoTheme.accentDsd : (itemData.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                    border.width: KairoTheme.is_studio ? 1 : 0
                    implicitWidth: bTxt.implicitWidth + 10
                    Text {
                        id: bTxt
                        anchors.centerIn: parent
                        text: {
                            var g = KairoTheme.qualityGlyph(itemData.tier || "", Boolean(itemData.isDsd))
                            var b = itemData.badge || ""
                            return g.length > 0 ? (g + " " + b) : b
                        }
                        color: itemData.isDsd ? KairoTheme.accentDsd : (itemData.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                        font.family: KairoTheme.monoFont
                        font.pixelSize: 8
                        font.bold: true
                    }
                }
            }
        }

        MouseArea {
            id: cardMa
            anchors.fill: parent
            hoverEnabled: true
            cursorShape: Qt.PointingHandCursor
            z: -1
            onClicked: {
                if (playDirect) kairo.playTrack(itemData.trackId)
                else kairo.openDrilldown(itemData.album || itemData.name, kind, itemData.album || itemData.name)
            }
        }
    }

    ColumnLayout {
        width: root.availableWidth - 48
        x: 24
        y: 20
        spacing: 20

        // Header row with icon-backed actions (zero text-only buttons!)
        RowLayout {
            Layout.fillWidth: true
            spacing: 8

            Text {
                text: KairoTheme.tr("home")
                color: KairoTheme.textPrimary
                font.family: KairoTheme.displayFont
                font.pixelSize: Math.round(28 * KairoTheme.displayScale)
                font.bold: true
            }

            Item { Layout.fillWidth: true }

            KairoButton {
                visible: kairo.totalTracks > 0
                variant: "primary"
                iconName: "shuffle"
                label: KairoTheme.tr("shuffle_hifi")
                onClicked: kairo.playShuffleAll()
            }

            KairoButton {
                variant: "tonal"
                iconName: "folderPlus"
                label: KairoTheme.tr("add_folder")
                onClicked: kairo.pickFolder()
            }

            KairoButton {
                variant: "subtle"
                iconName: "audioFile"
                label: KairoTheme.tr("open_file")
                onClicked: kairo.pickFile()
            }
        }

        // 4 Stat Cards separated cleanly via tonal containment
        RowLayout {
            Layout.fillWidth: true
            spacing: 12
            visible: kairo.totalTracks > 0

            Repeater {
                model: [
                    { k: "BIBLIOTECA",     v: String(kairo.totalTracks),   c: KairoTheme.textPrimary, view: "songs", ic: "libraryMusic" },
                    { k: "DSD / SACD",     v: String(kairo.dsdCount),      c: KairoTheme.accentDsd,   view: "quality", ic: "disc" },
                    { k: "HI-RES 24-BIT+", v: String(kairo.hiResCount),    c: KairoTheme.accentBitPerfect, view: "quality", ic: "highQuality" },
                    { k: "FAVORITOS",      v: String(kairo.favoriteCount), c: KairoTheme.accent,      view: "favorites", ic: "heart" }
                ]
                Rectangle {
                    Layout.fillWidth: true
                    height: 74; radius: KairoTheme.card_radius
                    color: stMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
                    border.color: stMa.containsMouse ? KairoTheme.borderStrong : KairoTheme.borderSubtle
                    border.width: KairoTheme.tonal_containment ? 0 : 1
                    Behavior on color { ColorAnimation { duration: 140 } }
                    RowLayout {
                        anchors.fill: parent
                        anchors.margins: 14
                        spacing: 10
                        ColumnLayout {
                            Layout.fillWidth: true
                            spacing: 2
                            Text { text: modelData.k; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 0.7 }
                            Text { text: modelData.v; color: modelData.c; font.family: KairoTheme.monoFont; font.pixelSize: 22; font.bold: true }
                        }
                        KairoIcon {
                            name: modelData.ic
                            size: 20
                            filled: true
                            color: Qt.rgba(modelData.c.r, modelData.c.g, modelData.c.b, 0.55)
                        }
                    }
                    MouseArea { id: stMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: root.navigateView(modelData.view) }
                }
            }
        }

        // Scanning progress
        Text {
            visible: kairo.scanning
            text: kairo.scanProgress
            color: KairoTheme.accentDsd
            font.family: KairoTheme.monoFont
            font.pixelSize: 11
        }

        // Expressive empty state with 12-lobe Cookie/Sunny polygon
        KairoEmptyState {
            Layout.fillWidth: true
            Layout.preferredHeight: 280
            visible: kairo.totalTracks === 0 && !kairo.scanning
            iconName: "libraryMusic"
            title: KairoTheme.tr("empty_lib_title")
            subtitle: KairoTheme.tr("empty_lib_sub")
            actionLabel: KairoTheme.tr("add_folder")
            actionIcon: "folderPlus"
            onActionClicked: kairo.pickFolder()
        }

        // Recently played / added
        ColumnLayout {
            Layout.fillWidth: true
            spacing: 10
            visible: kairo.recentAlbums.length > 0

            Text { text: "REPRODUCIDO Y AGREGADO RECIENTEMENTE"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0 }
            Rectangle { visible: KairoTheme.is_studio; Layout.fillWidth: true; height: 1; color: KairoTheme.borderSubtle }

            ListView {
                id: recentList
                Layout.fillWidth: true
                height: 236
                orientation: ListView.Horizontal
                spacing: 14
                clip: true
                cacheBuffer: 320
                model: kairo.recentAlbums
                delegate: AlbumCard { itemData: modelData; kind: "album" }
                SmoothWheel { flickable: recentList; horizontal: true }
            }
        }

        // Masters DSD & Hi-Res
        ColumnLayout {
            Layout.fillWidth: true
            spacing: 10
            visible: kairo.hiResAlbums.length > 0

            Text { text: "MASTERS DSD & HI-RES"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0 }
            Rectangle { visible: KairoTheme.is_studio; Layout.fillWidth: true; height: 1; color: KairoTheme.borderSubtle }

            ListView {
                id: hiResList
                Layout.fillWidth: true
                height: 236
                orientation: ListView.Horizontal
                spacing: 14
                clip: true
                cacheBuffer: 320
                model: kairo.hiResAlbums
                delegate: AlbumCard { itemData: modelData; kind: "album" }
                SmoothWheel { flickable: hiResList; horizontal: true }
            }
        }

        // Quick favorites
        ColumnLayout {
            Layout.fillWidth: true
            spacing: 10
            visible: kairo.favoriteTracksList.length > 0

            Text { text: "FAVORITOS RÁPIDOS"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0 }
            Rectangle { visible: KairoTheme.is_studio; Layout.fillWidth: true; height: 1; color: KairoTheme.borderSubtle }

            ListView {
                id: favsList
                Layout.fillWidth: true
                height: 236
                orientation: ListView.Horizontal
                spacing: 14
                clip: true
                cacheBuffer: 320
                model: kairo.favoriteTracksList
                delegate: AlbumCard { itemData: modelData; playDirect: true }
                SmoothWheel { flickable: favsList; horizontal: true }
            }
        }

        // Explore by Genre
        ColumnLayout {
            Layout.fillWidth: true
            spacing: 10
            visible: kairo.topGenres.length > 0

            Text { text: "EXPLORAR POR GÉNERO"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0 }
            Rectangle { visible: KairoTheme.is_studio; Layout.fillWidth: true; height: 1; color: KairoTheme.borderSubtle }

            Flow {
                Layout.fillWidth: true
                spacing: 14
                Repeater {
                    model: kairo.topGenres
                    AlbumCard { itemData: modelData; kind: "genre" }
                }
            }
        }

        // Bottom clearance for floating pill
        Item { height: 96; width: 1 }
    }
}
