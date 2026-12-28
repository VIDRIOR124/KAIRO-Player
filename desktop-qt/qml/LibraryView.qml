import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Item {
    id: root
    signal addToPlaylistRequested(string trackId)

    readonly property bool isGroupView: !kairo.inDrilldown && (
        kairo.activeView === "albums" ||
        kairo.activeView === "artists" ||
        kairo.activeView === "genres" ||
        kairo.activeView === "composers"
    )
    readonly property bool isTrackView: !root.isGroupView && kairo.activeView !== "folders" && kairo.activeView !== "playlists"
    readonly property string groupKind: {
        if (kairo.activeView === "albums") return "album"
        if (kairo.activeView === "artists") return "artist"
        if (kairo.activeView === "genres") return "genre"
        if (kairo.activeView === "composers") return "composer"
        return ""
    }
    readonly property var groupModel: {
        if (kairo.activeView === "albums") return kairo.allAlbums
        if (kairo.activeView === "artists") return kairo.allArtists
        if (kairo.activeView === "genres") return kairo.allGenres
        if (kairo.activeView === "composers") return kairo.allComposers
        return []
    }
    readonly property string pageHeading: {
        if (kairo.inDrilldown) return kairo.drilldownTitle
        switch (kairo.activeView) {
        case "search":    return KairoTheme.tr("search")
        case "recent":    return KairoTheme.tr("recent")
        case "artists":   return KairoTheme.tr("artists")
        case "albums":    return KairoTheme.tr("albums")
        case "songs":     return KairoTheme.tr("songs")
        case "genres":    return KairoTheme.tr("genres")
        case "composers": return KairoTheme.tr("composers")
        case "folders":   return KairoTheme.tr("folders")
        case "quality":   return KairoTheme.tr("quality")
        case "favorites": return KairoTheme.tr("favorites")
        case "playlists": return KairoTheme.tr("playlists")
        default:          return KairoTheme.tr("library")
        }
    }
    readonly property var sortOptions: [
        { k: "DEFAULT",  label: "Original" },
        { k: "TITLE",    label: "Título A–Z" },
        { k: "ARTIST",   label: "Artista A–Z" },
        { k: "DURATION", label: "Duración" },
        { k: "QUALITY",  label: "Calidad Hi-Res" }
    ]
    readonly property string sortLabel: {
        for (var i = 0; i < sortOptions.length; i++) {
            if (sortOptions[i].k === kairo.sortMode) return sortOptions[i].label
        }
        return "Original"
    }

    function cycleSort() {
        var idx = 0
        for (var i = 0; i < sortOptions.length; i++) {
            if (sortOptions[i].k === kairo.sortMode) { idx = i; break }
        }
        kairo.sortMode = sortOptions[(idx + 1) % sortOptions.length].k
    }

    ColumnLayout {
        anchors.fill: parent
        anchors.leftMargin: 24
        anchors.rightMargin: 24
        anchors.topMargin: 18
        spacing: 12

        // Header bar
        RowLayout {
            Layout.fillWidth: true
            spacing: 8

            KairoButton {
                visible: kairo.inDrilldown
                variant: "subtle"
                iconName: "back"
                label: KairoTheme.tr("back")
                buttonHeight: 32
                onClicked: kairo.closeDrilldown()
            }

            ColumnLayout {
                spacing: 1
                Text {
                    text: root.pageHeading
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.displayFont
                    font.pixelSize: Math.round(26 * KairoTheme.displayScale)
                    font.bold: true
                    elide: Text.ElideRight
                    Layout.maximumWidth: 460
                }
                Text {
                    visible: root.isTrackView
                    text: kairo.tracks.count + " " + KairoTheme.tr("songs_count")
                    color: KairoTheme.textMuted
                    font.family: KairoTheme.uiFont
                    font.pixelSize: 11
                }
            }

            Item { Layout.fillWidth: true }

            KairoButton {
                visible: root.isTrackView && kairo.tracks.count > 0
                variant: "tonal"
                active: kairo.sortMode !== "DEFAULT"
                iconName: "sort"
                label: KairoTheme.tr("sort") + ": " + root.sortLabel
                buttonHeight: 32
                onClicked: root.cycleSort()
            }

            KairoButton {
                visible: root.isTrackView
                variant: "icon"
                iconName: kairo.songsGridMode ? "list" : "grid"
                active: kairo.songsGridMode
                buttonHeight: 32
                iconSize: 16
                tooltipText: kairo.songsGridMode ? "Vista lista" : "Vista cuadrícula"
                onClicked: kairo.songsGridMode = !kairo.songsGridMode
            }

            KairoButton {
                visible: root.isTrackView && kairo.tracks.count > 0
                variant: "primary"
                iconName: "play"
                label: KairoTheme.tr("play_all")
                buttonHeight: 32
                onClicked: kairo.playCurrentList(false)
            }

            KairoButton {
                visible: root.isTrackView && kairo.tracks.count > 0
                variant: "subtle"
                iconName: "shuffle"
                label: KairoTheme.tr("shuffle")
                buttonHeight: 32
                onClicked: kairo.playCurrentList(true)
            }

            KairoButton {
                visible: kairo.activeView === "folders" && !kairo.inDrilldown
                variant: "primary"
                iconName: "folderPlus"
                label: KairoTheme.tr("add_folder")
                buttonHeight: 32
                onClicked: kairo.pickFolder()
            }

            KairoButton {
                visible: kairo.activeView === "folders" && !kairo.inDrilldown
                variant: "subtle"
                iconName: "refresh"
                label: "Reescanear"
                buttonHeight: 32
                onClicked: kairo.rescanLibrary()
            }
        }

        // Inline search filter bar for track collections (and Search view)
        Rectangle {
            visible: root.isTrackView && !kairo.inDrilldown
            Layout.fillWidth: true
            height: 40; radius: KairoTheme.is_studio ? KairoTheme.control_radius : 20
            color: KairoTheme.surface_container
            border.color: localSearch.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle
            border.width: (localSearch.activeFocus || !KairoTheme.tonal_containment) ? 1 : 0
            Behavior on border.color { ColorAnimation { duration: 140 } }

            RowLayout {
                anchors.fill: parent; anchors.leftMargin: 14; anchors.rightMargin: 8; spacing: 8
                KairoIcon { name: "search"; size: 16; color: KairoTheme.textMuted }
                TextInput {
                    id: localSearch
                    Layout.fillWidth: true
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.uiFont
                    font.pixelSize: 13
                    selectByMouse: true
                    clip: true
                    onTextChanged: if (!kairo.inDrilldown) kairo.setFilter(kairo.activeView, text)
                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        visible: !localSearch.text.length
                        text: "Buscar dentro de " + root.pageHeading + "..."
                        color: KairoTheme.textMuted
                        font.family: KairoTheme.uiFont
                        font.pixelSize: 12
                    }
                }
                KairoButton {
                    visible: localSearch.text.length > 0
                    variant: "icon"
                    iconName: "close"
                    buttonHeight: 26
                    iconSize: 13
                    tooltipText: KairoTheme.tr("clear")
                    onClicked: localSearch.text = ""
                }
            }
        }

        // ── Folders View ──────────────────────────────────────────────
        ListView {
            id: foldersList
            visible: kairo.activeView === "folders" && !kairo.inDrilldown
            Layout.fillWidth: true
            Layout.fillHeight: true
            bottomMargin: 96
            clip: true
            spacing: 8
            model: kairo.savedFolders
            SmoothWheel { flickable: foldersList }

            delegate: Rectangle {
                width: ListView.view.width
                height: 60; radius: KairoTheme.card_radius
                color: flMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
                border.color: KairoTheme.borderSubtle
                border.width: KairoTheme.tonal_containment ? 0 : 1
                Behavior on color { ColorAnimation { duration: 120 } }
                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 14; anchors.rightMargin: 12
                    spacing: 12
                    KairoIcon { name: "folder"; size: 22; filled: true; color: KairoTheme.accent }
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text { text: modelData.path; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; elide: Text.ElideMiddle; Layout.fillWidth: true }
                        Text { text: modelData.count + " pistas indexadas"; color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                    }
                    KairoButton {
                        variant: "icon"; iconName: "trash"; buttonHeight: 30; iconSize: 15
                        tooltipText: "Quitar carpeta"
                        onClicked: kairo.removeFolder(modelData.path)
                    }
                }
                MouseArea { id: flMa; anchors.fill: parent; hoverEnabled: true; z: -1; cursorShape: Qt.PointingHandCursor; onClicked: kairo.openDrilldown(modelData.path, "folder", modelData.path) }
            }
        }

        // ── Playlists View ────────────────────────────────────────────
        ColumnLayout {
            visible: kairo.activeView === "playlists" && !kairo.inDrilldown
            Layout.fillWidth: true
            Layout.fillHeight: true
            spacing: 12

            RowLayout {
                Layout.fillWidth: true
                spacing: 8
                TextField {
                    id: newPlName
                    Layout.fillWidth: true
                    placeholderText: "Nombre de nueva playlist..."
                    placeholderTextColor: KairoTheme.textMuted
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.uiFont
                    font.pixelSize: 12
                    background: Rectangle {
                        radius: KairoTheme.is_studio ? KairoTheme.control_radius : 18
                        color: KairoTheme.surface_container
                        border.color: newPlName.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle
                        border.width: (newPlName.activeFocus || !KairoTheme.tonal_containment) ? 1 : 0
                    }
                    onAccepted: {
                        if (text.trim().length > 0) { kairo.createPlaylist(text, ""); text = "" }
                    }
                }
                KairoButton {
                    variant: "primary"
                    iconName: "plAdd"
                    label: "Crear"
                    buttonHeight: 34
                    onClicked: { if (newPlName.text.trim().length > 0) { kairo.createPlaylist(newPlName.text, ""); newPlName.text = "" } }
                }
            }

            ListView {
                id: playlistsList
                Layout.fillWidth: true
                Layout.fillHeight: true
                bottomMargin: 96
                clip: true
                spacing: 8
                model: kairo.playlists
                SmoothWheel { flickable: playlistsList }

                delegate: Rectangle {
                    width: ListView.view.width
                    height: 60; radius: KairoTheme.card_radius
                    color: plCardMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
                    border.color: KairoTheme.borderSubtle
                    border.width: KairoTheme.tonal_containment ? 0 : 1
                    Behavior on color { ColorAnimation { duration: 120 } }
                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 12; anchors.rightMargin: 12
                        spacing: 12
                        Rectangle {
                            width: 40; height: 40; radius: KairoTheme.artwork_radius * 0.7; color: KairoTheme.surface_container_low; clip: true
                            Image { anchors.fill: parent; source: modelData.trackId ? ("image://kairo-art/" + modelData.trackId) : ""; sourceSize: Qt.size(80, 80); fillMode: Image.PreserveAspectCrop; asynchronous: true; cache: true }
                            KairoIcon { anchors.centerIn: parent; name: "playlist"; size: 18; color: KairoTheme.textMuted; visible: !modelData.trackId }
                        }
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 2
                            Text { text: modelData.name; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.weight: Font.DemiBold }
                            Text { text: modelData.count + " pistas"; color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                        }
                        KairoButton {
                            variant: "icon"; iconName: "trash"; buttonHeight: 30; iconSize: 15
                            tooltipText: "Eliminar playlist"
                            onClicked: kairo.deletePlaylist(modelData.id)
                        }
                    }
                    MouseArea { id: plCardMa; anchors.fill: parent; hoverEnabled: true; z: -1; cursorShape: Qt.PointingHandCursor; onClicked: kairo.openDrilldown(modelData.name, "playlist", modelData.id) }
                }
            }
        }

        // ── Virtualized Grouped Card Grid (Albums / Artists / Genres / Composers) ──
        GridView {
            id: groupGrid
            visible: root.isGroupView
            Layout.fillWidth: true
            Layout.fillHeight: true
            clip: true
            cacheBuffer: 320
            bottomMargin: 96
            readonly property int cols: Math.max(2, Math.floor(width / 188))
            cellWidth: Math.floor(width / cols)
            cellHeight: 238
            model: root.isGroupView ? root.groupModel : []
            SmoothWheel { flickable: groupGrid }

            delegate: Item {
                width: groupGrid.cellWidth
                height: groupGrid.cellHeight

                Rectangle {
                    anchors.fill: parent
                    anchors.rightMargin: 12
                    anchors.bottomMargin: 12
                    radius: KairoTheme.card_radius
                    color: gMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container
                    border.color: gMa.containsMouse ? KairoTheme.borderStrong : KairoTheme.borderSubtle
                    border.width: KairoTheme.tonal_containment ? 0 : 1
                    scale: (gMa.containsMouse && KairoTheme.animationsMode !== "reduced") ? 1.02 : 1.0
                    Behavior on scale { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }
                    Behavior on color { ColorAnimation { duration: 140 } }

                    ColumnLayout {
                        anchors.fill: parent
                        anchors.margins: 10
                        spacing: 7
                        Rectangle {
                            Layout.fillWidth: true
                            Layout.fillHeight: true
                            radius: KairoTheme.artwork_radius; color: KairoTheme.surface_container_low; clip: true
                            Image {
                                anchors.fill: parent
                                source: modelData.trackId ? ("image://kairo-art/" + modelData.trackId) : ""
                                sourceSize: Qt.size(220, 220)
                                fillMode: Image.PreserveAspectCrop
                                asynchronous: true; cache: true
                            }
                            KairoIcon {
                                anchors.centerIn: parent; name: "music"; size: 32; color: KairoTheme.textMuted
                                visible: !modelData.trackId
                            }
                        }
                        Text { text: modelData.name; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.weight: Font.DemiBold; elide: Text.ElideRight; Layout.fillWidth: true }
                        Text { text: modelData.subtitle; color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                    }
                    MouseArea { id: gMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: kairo.openDrilldown(modelData.name, root.groupKind, modelData.name) }
                }
            }
        }

        // ── Virtualized Songs Grid Mode (matches app.js songsGridMode) ──
        GridView {
            id: songsGrid
            visible: root.isTrackView && kairo.songsGridMode
            Layout.fillWidth: true
            Layout.fillHeight: true
            clip: true
            cacheBuffer: 320
            bottomMargin: 96
            readonly property int cols: Math.max(2, Math.floor(width / 188))
            cellWidth: Math.floor(width / cols)
            cellHeight: 242
            model: kairo.songsGridMode ? kairo.tracks : null
            SmoothWheel { flickable: songsGrid }

            delegate: Item {
                width: songsGrid.cellWidth
                height: songsGrid.cellHeight

                Rectangle {
                    anchors.fill: parent
                    anchors.rightMargin: 12
                    anchors.bottomMargin: 12
                    radius: KairoTheme.card_radius
                    color: model.isCurrent ? KairoTheme.secondary_container : (sgMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container)
                    border.color: model.isCurrent ? KairoTheme.accent : (sgMa.containsMouse ? KairoTheme.borderStrong : KairoTheme.borderSubtle)
                    border.width: (KairoTheme.tonal_containment && !model.isCurrent) ? 0 : (model.isCurrent ? 1.5 : 1)
                    scale: (sgMa.containsMouse && KairoTheme.animationsMode !== "reduced") ? 1.02 : 1.0
                    Behavior on scale { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }
                    Behavior on color { ColorAnimation { duration: 140 } }

                    ColumnLayout {
                        anchors.fill: parent
                        anchors.margins: 10
                        spacing: 7

                        Rectangle {
                            Layout.fillWidth: true
                            Layout.fillHeight: true
                            radius: KairoTheme.artwork_radius; color: KairoTheme.surface_container_low; clip: true

                            Image {
                                anchors.fill: parent
                                source: model.trackId ? ("image://kairo-art/" + model.trackId) : ""
                                sourceSize: Qt.size(220, 220)
                                fillMode: Image.PreserveAspectCrop
                                asynchronous: true; cache: true
                            }
                            KairoIcon {
                                anchors.centerIn: parent; name: "music"; size: 32; color: KairoTheme.textMuted
                                visible: !model.trackId
                            }

                            // Vintage Japanese Obi Strip
                            Rectangle {
                                visible: kairo.showObi && model.badge.length > 0
                                anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom
                                width: 20
                                color: model.isDsd ? KairoTheme.accentDsd : (model.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                                opacity: 0.94
                                Text {
                                    anchors.centerIn: parent; rotation: -90
                                    text: model.isDsd ? "SACD" : (model.tier === "HR" ? "HI-RES" : "LOSSLESS")
                                    color: KairoTheme.bg; font.family: KairoTheme.monoFont; font.pixelSize: 8; font.bold: true; font.letterSpacing: 1.0
                                }
                            }

                            // Hover Play FAB
                            Rectangle {
                                anchors.right: parent.right; anchors.bottom: parent.bottom
                                anchors.rightMargin: 8
                                anchors.bottomMargin: sgMa.containsMouse ? 8 : 2
                                width: 34; height: 34; radius: KairoTheme.is_studio ? 6 : 17
                                color: KairoTheme.accent
                                opacity: sgMa.containsMouse ? 1.0 : 0.0
                                Behavior on opacity { NumberAnimation { duration: 150; easing.type: Easing.OutCubic } }
                                Behavior on anchors.bottomMargin { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                                KairoIcon { anchors.centerIn: parent; name: "play"; size: 16; color: KairoTheme.text_on_accent }
                            }
                        }

                        Text {
                            text: model.title
                            color: model.isCurrent ? KairoTheme.accent : KairoTheme.textPrimary
                            font.family: KairoTheme.uiFont; font.pixelSize: 12; font.weight: Font.DemiBold
                            elide: Text.ElideRight; Layout.fillWidth: true
                        }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 6
                            Text { text: model.artist; color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                            Rectangle {
                                visible: model.badge.length > 0
                                height: 16; radius: KairoTheme.is_studio ? 2 : 8
                                color: model.isDsd ? "#2f2612" : (model.tier === "HR" ? "#262112" : "#251a30")
                                border.color: model.isDsd ? KairoTheme.accentDsd : (model.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                                border.width: KairoTheme.is_studio ? 1 : 0
                                implicitWidth: gbt.implicitWidth + 10
                                Text {
                                    id: gbt; anchors.centerIn: parent
                                    text: model.badge
                                    color: model.isDsd ? KairoTheme.accentDsd : (model.tier === "HR" ? KairoTheme.badgeHr : KairoTheme.badgeSq)
                                    font.family: KairoTheme.monoFont; font.pixelSize: 8; font.bold: true
                                }
                            }
                        }
                    }

                    MouseArea {
                        id: sgMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor
                        onClicked: kairo.playTrack(model.trackId)
                    }
                }
            }

            KairoEmptyState {
                anchors.centerIn: parent
                visible: kairo.tracks.count === 0 && !kairo.scanning
                iconName: "search"
                title: "Sin resultados aquí"
                subtitle: "Prueba otro filtro o limpia tu búsqueda."
            }
        }

        // ── Virtualized Track ListView (100% transparent rows at rest!) ──
        ListView {
            id: songsList
            visible: root.isTrackView && !kairo.songsGridMode
            Layout.fillWidth: true
            Layout.fillHeight: true
            bottomMargin: 96
            cacheBuffer: 320
            clip: true
            spacing: 2
            model: !kairo.songsGridMode ? kairo.tracks : null
            SmoothWheel { flickable: songsList }

            delegate: Rectangle {
                width: ListView.view.width
                height: KairoTheme.rowHeight
                radius: KairoTheme.is_studio ? 3 : 10
                color: model.isCurrent ? KairoTheme.secondary_container : (rMa.containsMouse ? KairoTheme.surface_container : "transparent")
                Behavior on color { ColorAnimation { duration: 110 } }

                Rectangle {
                    visible: model.isCurrent && KairoTheme.is_studio
                    anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom
                    width: 2; color: KairoTheme.accent
                }

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 12; anchors.rightMargin: 10
                    spacing: 12

                    Rectangle {
                        width: 40; height: 40; radius: Math.max(3, KairoTheme.artwork_radius * 0.7); color: KairoTheme.surface_container; clip: true
                        Image {
                            id: rowArtImg
                            anchors.fill: parent
                            source: model.trackId ? ("image://kairo-art/" + model.trackId) : ""
                            sourceSize: Qt.size(80, 80)
                            fillMode: Image.PreserveAspectCrop
                            asynchronous: true; cache: true
                            visible: !!model.trackId && status === Image.Ready
                        }
                        KairoIcon { anchors.centerIn: parent; name: "music"; size: 16; color: KairoTheme.textMuted; visible: !model.trackId || rowArtImg.status !== Image.Ready }
                        // Real animated playing EQ bars overlay on active track
                        Rectangle {
                            anchors.fill: parent
                            color: Qt.rgba(KairoTheme.bg.r, KairoTheme.bg.g, KairoTheme.bg.b, 0.65)
                            visible: KairoTheme.showPlayingEqBars && model.isCurrent && kairo.isPlaying
                            Row {
                                anchors.centerIn: parent; spacing: 2
                                Repeater {
                                    model: 3
                                    Rectangle {
                                        width: 3; height: 14; radius: 1.5; color: KairoTheme.accent
                                        anchors.bottom: parent.bottom
                                        SequentialAnimation on height {
                                            loops: Animation.Infinite
                                            running: KairoTheme.showPlayingEqBars && model.isCurrent && kairo.isPlaying && KairoTheme.animationsMode !== "reduced"
                                            NumberAnimation { from: 4 + index * 2; to: 16 - index; duration: 280 + index * 90; easing.type: Easing.InOutSine }
                                            NumberAnimation { from: 16 - index; to: 4 + index * 2; duration: 260 + index * 80; easing.type: Easing.InOutSine }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 1
                        Text { text: model.title; color: model.isCurrent ? KairoTheme.text_on_secondary_container : KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.weight: model.isCurrent ? Font.DemiBold : Font.Normal; elide: Text.ElideRight; Layout.fillWidth: true }
                        Text { text: model.artist + (model.album.length > 0 ? (" · " + model.album) : ""); color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                    }

                    Text {
                        visible: (model.specText || "").length > 0
                        text: model.specText || ""
                        color: KairoTheme.textMuted
                        font.family: KairoTheme.monoFont
                        font.pixelSize: 10
                        Layout.preferredWidth: 136
                        horizontalAlignment: Text.AlignRight
                        elide: Text.ElideRight
                    }

                    Rectangle {
                        visible: KairoTheme.showQualityBadges && model.badge.length > 0
                        height: 17; radius: KairoTheme.is_studio ? 2 : 8
                        color: model.isDsd ? "#2f2612" : (model.tier === "HR" ? "#262112" : (model.tier === "SQ" ? "#251a30" : KairoTheme.surface_container_high))
                        border.color: model.isDsd ? KairoTheme.accentDsd : (model.tier === "HR" ? KairoTheme.badgeHr : (model.tier === "SQ" ? KairoTheme.badgeSq : KairoTheme.borderStrong))
                        border.width: KairoTheme.is_studio ? 1 : 0
                        implicitWidth: bt.implicitWidth + 10
                        Text {
                            id: bt; anchors.centerIn: parent
                            text: {
                                var g = KairoTheme.qualityGlyph(model.tier || "", Boolean(model.isDsd))
                                return g.length > 0 ? (g + " " + model.badge) : model.badge
                            }
                            color: model.isDsd ? KairoTheme.accentDsd : (model.tier === "HR" ? KairoTheme.badgeHr : (model.tier === "SQ" ? KairoTheme.badgeSq : KairoTheme.textSecondary))
                            font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true
                        }
                    }

                    // Action icons visible on hover or favorite
                    Row {
                        spacing: 2
                        opacity: (rMa.containsMouse || model.isFavorite) ? 1.0 : 0.0
                        Behavior on opacity { NumberAnimation { duration: 120 } }
                        KairoButton {
                            variant: "icon"; iconName: model.isFavorite ? "heartFilled" : "heart"; filledIcon: model.isFavorite
                            active: model.isFavorite; buttonHeight: 28; iconSize: 15
                            tooltipText: "Favorito"
                            onClicked: kairo.toggleFavorite(model.trackId)
                        }
                        KairoButton {
                            visible: rMa.containsMouse
                            variant: "icon"; iconName: "plus"; buttonHeight: 28; iconSize: 15
                            tooltipText: "Añadir a la cola"
                            onClicked: kairo.addToQueue(model.trackId)
                        }
                        KairoButton {
                            visible: rMa.containsMouse
                            variant: "icon"; iconName: "plAdd"; buttonHeight: 28; iconSize: 15
                            tooltipText: "Añadir a playlist"
                            onClicked: root.addToPlaylistRequested(model.trackId)
                        }
                    }

                    Text {
                        text: model.durationText
                        color: KairoTheme.textMuted
                        font.family: KairoTheme.monoFont
                        font.pixelSize: 11
                        Layout.preferredWidth: 42
                        horizontalAlignment: Text.AlignRight
                    }
                }

                MouseArea {
                    id: rMa
                    anchors.fill: parent
                    hoverEnabled: true
                    z: -1
                    cursorShape: Qt.PointingHandCursor
                    onClicked: kairo.playTrack(model.trackId)
                }
            }

            KairoEmptyState {
                anchors.centerIn: parent
                visible: kairo.tracks.count === 0 && !kairo.scanning
                iconName: "search"
                title: "Sin resultados aquí"
                subtitle: "Prueba otro filtro o limpia tu búsqueda."
            }
        }
    }
}
