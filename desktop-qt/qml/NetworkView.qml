import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Item {
    id: root
    property string mainTab: "repos"   // "repos" | "devices" | "telegram"
    property string repoSub: "free"    // "free" | "nas" | "json"
    property string freeMode: "open"   // "open" | "flac"
    property string nasType: "subsonic"
    property var repoResults: []
    property bool repoLoading: false
    property bool discoveryLoaded: false

    readonly property var discoveryGenres: [
        { k: "",           label: "Tendencias" },
        { k: "Electronic", label: "Electrónica" },
        { k: "Hip-Hop/Rap",label: "Hip-Hop" },
        { k: "Pop",        label: "Pop" },
        { k: "Rock",       label: "Rock" },
        { k: "Lo-Fi",      label: "Lo-Fi" },
        { k: "House",      label: "House" },
        { k: "Jazz",       label: "Jazz" },
        { k: "Classical",  label: "Clásica" }
    ]

    readonly property var flacGenres: [
        { k: "24bit Jazz",        label: "Jazz 24-bit" },
        { k: "Classical FLAC",    label: "Clásica" },
        { k: "Rock FLAC live",    label: "Rock Live" },
        { k: "Electronic FLAC",   label: "Electrónica" },
        { k: "Ambient FLAC",      label: "Ambient" },
        { k: "Live Acoustic",     label: "Acústico" }
    ]

    onVisibleChanged: {
        if (visible && !discoveryLoaded) {
            discoveryLoaded = true
            kairo.fetchDiscoveryCatalogAsync("", "")
        }
    }

    Connections {
        target: kairo
        function onRepoResultsReady(list) {
            root.repoLoading = false
            root.repoResults = list
        }
    }

    ColumnLayout {
        anchors.fill: parent
        anchors.margins: 24
        anchors.bottomMargin: 86
        spacing: 12

        // Top section header + KairoSubTabBar (Repos / NAS | Dispositivos | Telegram)
        RowLayout {
            Layout.fillWidth: true; spacing: 14
            Text {
                text: KairoTheme.tr("network")
                color: KairoTheme.textPrimary
                font.family: KairoTheme.displayFont
                font.pixelSize: Math.round(26 * KairoTheme.displayScale)
                font.bold: true
            }
            Item { Layout.fillWidth: true }
            KairoSurface {
                height: 40; customRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 20
                baseColor: KairoTheme.surface_container
                implicitWidth: subRow.implicitWidth + 8
                Row {
                    id: subRow; anchors.centerIn: parent; spacing: 4
                    Repeater {
                        model: [
                            { k: "repos",    label: KairoTheme.tr("repos"),    ic: "cloud" },
                            { k: "devices",  label: KairoTheme.tr("devices"),  ic: "devices" },
                            { k: "telegram", label: KairoTheme.tr("telegram"), ic: "send" }
                        ]
                        KairoButton {
                            variant: root.mainTab === modelData.k ? "primary" : "ghost"
                            active: root.mainTab === modelData.k
                            iconName: modelData.ic
                            label: modelData.label
                            buttonHeight: 32
                            onClicked: root.mainTab = modelData.k
                        }
                    }
                }
            }
        }

        // ── TAB 1: REPOS / NAS (Editorial underline tabs matching Android v0.6.19-alpha) ──
        ColumnLayout {
            visible: root.mainTab === "repos"
            Layout.fillWidth: true; Layout.fillHeight: true; spacing: 10

            // Editorial underline selector (no competing double capsule)
            ColumnLayout {
                Layout.fillWidth: true; spacing: 0
                RowLayout {
                    spacing: 24
                    Repeater {
                        model: [
                            { k: "free", label: "Música Libre", ic: "explore" },
                            { k: "nas",  label: "NAS",          ic: "dns" },
                            { k: "json", label: "Repos JSON",   ic: "code" }
                        ]
                        Item {
                            readonly property bool sel: root.repoSub === modelData.k
                            implicitWidth: tabCol.implicitWidth
                            implicitHeight: tabCol.implicitHeight
                            ColumnLayout {
                                id: tabCol
                                spacing: 6
                                Row {
                                    spacing: 6
                                    KairoIcon { name: modelData.ic; size: 15; filled: parent.parent.parent.sel; color: parent.parent.parent.sel ? KairoTheme.accent : KairoTheme.textMuted; anchors.verticalCenter: parent.verticalCenter }
                                    Text {
                                        text: modelData.label
                                        color: parent.parent.parent.sel ? KairoTheme.accent : KairoTheme.textMuted
                                        font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: parent.parent.parent.sel
                                        anchors.verticalCenter: parent.verticalCenter
                                    }
                                }
                                Rectangle {
                                    Layout.fillWidth: true; height: 2; radius: 1
                                    color: parent.parent.sel ? KairoTheme.accent : "transparent"
                                }
                            }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.repoSub = modelData.k }
                        }
                    }
                    Item { Layout.fillWidth: true }
                }
                Rectangle { Layout.fillWidth: true; height: 1; color: KairoTheme.borderSubtle }
            }

            // SUB: Música Libre (single-piece search + single chip row + inline Abierto | FLAC)
            ColumnLayout {
                visible: root.repoSub === "free"
                Layout.fillWidth: true; Layout.fillHeight: true; spacing: 10

                // Single-piece search field with embedded search button
                Rectangle {
                    Layout.fillWidth: true; height: 42
                    radius: Math.max(8, KairoTheme.controlRadius)
                    color: KairoTheme.bg
                    border.color: freeSearch.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle
                    RowLayout {
                        anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 6; spacing: 8
                        KairoIcon { name: "search"; size: 16; color: KairoTheme.textMuted }
                        TextInput {
                            id: freeSearch; Layout.fillWidth: true
                            color: KairoTheme.textPrimary
                            font.family: KairoTheme.uiFont; font.pixelSize: 12
                            clip: true
                            Text {
                                anchors.verticalCenter: parent.verticalCenter
                                visible: freeSearch.text.length === 0
                                text: root.freeMode === "open" ? "Buscar canción o artista..." : "Buscar álbum FLAC público..."
                                color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 12
                            }
                            onAccepted: doFreeSearch()
                        }
                        Rectangle {
                            visible: freeSearch.text.length > 0
                            width: 24; height: 24; radius: 12; color: "transparent"
                            KairoIcon { anchors.centerIn: parent; name: "close"; size: 13; color: KairoTheme.textMuted }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { freeSearch.text = ""; if (root.freeMode === "open") kairo.fetchDiscoveryCatalogAsync("", "") } }
                        }
                        Rectangle {
                            width: 30; height: 30; radius: 6; color: KairoTheme.accent
                            KairoIcon { anchors.centerIn: parent; name: "search"; size: 15; color: KairoTheme.accentOnFill }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: doFreeSearch() }
                        }
                    }
                    function doFreeSearch() {
                        if (root.freeMode === "open") kairo.fetchDiscoveryCatalogAsync("", freeSearch.text)
                        else if (freeSearch.text.length > 0) { root.repoLoading = true; kairo.searchArchiveLosslessAsync(freeSearch.text) }
                    }
                }

                // Single chip row (no duplicate Tendencias!)
                Flickable {
                    Layout.fillWidth: true; Layout.preferredHeight: 32; clip: true
                    contentWidth: freeChipsRow.implicitWidth; contentHeight: 32
                    Row {
                        id: freeChipsRow; spacing: 6; anchors.verticalCenter: parent.verticalCenter
                        Repeater {
                            model: root.freeMode === "open" ? root.discoveryGenres : root.flacGenres
                            Rectangle {
                                readonly property bool sel: root.freeMode === "open"
                                    ? (kairo.discoveryGenre === modelData.k && freeSearch.text.length === 0)
                                    : (freeSearch.text === modelData.k)
                                height: 28; radius: KairoTheme.cornerRadius <= 6 ? 5 : 14
                                color: sel ? KairoTheme.accent : KairoTheme.surfaceElev
                                border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; border.width: 1
                                implicitWidth: fcLbl.implicitWidth + 18
                                Text {
                                    id: fcLbl; anchors.centerIn: parent; text: modelData.label
                                    color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary
                                    font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: sel
                                }
                                MouseArea {
                                    anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                    onClicked: {
                                        if (root.freeMode === "open") {
                                            freeSearch.text = ""
                                            kairo.fetchDiscoveryCatalogAsync(modelData.k, "")
                                        } else {
                                            freeSearch.text = modelData.k
                                            root.repoLoading = true
                                            kairo.searchArchiveLosslessAsync(modelData.k)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Section label + inline Abierto | FLAC toggle
                RowLayout {
                    Layout.fillWidth: true
                    Text {
                        text: root.freeMode === "open"
                            ? ("CATÁLOGO ABIERTO (" + kairo.discoveryTracks.length + ")")
                            : ("ARCHIVO LOSSLESS (" + root.repoResults.length + ")")
                        color: KairoTheme.textMuted
                        font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 0.8
                    }
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        height: 26; radius: KairoTheme.cornerRadius <= 6 ? 5 : 13
                        color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; border.width: 1
                        implicitWidth: fmRow.implicitWidth + 4
                        Row {
                            id: fmRow; anchors.centerIn: parent; spacing: 2
                            Repeater {
                                model: [{ k: "open", l: "Abierto" }, { k: "flac", l: "FLAC" }]
                                Rectangle {
                                    readonly property bool act: root.freeMode === modelData.k
                                    height: 22; radius: KairoTheme.cornerRadius <= 6 ? 4 : 11
                                    color: act ? KairoTheme.accent : "transparent"
                                    implicitWidth: fmTxt.implicitWidth + 18
                                    Text { id: fmTxt; anchors.centerIn: parent; text: modelData.l; color: act ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10; font.bold: act }
                                    MouseArea {
                                        anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                        onClicked: {
                                            root.freeMode = modelData.k
                                            if (modelData.k === "flac" && root.repoResults.length === 0) {
                                                root.repoLoading = true
                                                kairo.searchArchiveLosslessAsync("24bit Jazz")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Text {
                    visible: root.freeMode === "open" && kairo.discoveryError.length > 0 && !kairo.discoveryLoading
                    text: kairo.discoveryError
                    color: KairoTheme.accentWarning
                    font.family: KairoTheme.uiFont; font.pixelSize: 12
                }

                // Open Catalog Cards Grid (shows matte skeleton cards while loading)
                GridView {
                    id: discGrid
                    visible: root.freeMode === "open"
                    Layout.fillWidth: true; Layout.fillHeight: true; clip: true
                    cacheBuffer: 280
                    cellWidth: Math.max(176, Math.floor(width / Math.max(3, Math.floor(width / 186))))
                    cellHeight: 236
                    model: kairo.discoveryLoading ? 10 : kairo.discoveryTracks.length
                    SmoothWheel { flickable: discGrid }
                    delegate: Item {
                        width: GridView.view.cellWidth; height: GridView.view.cellHeight
                        readonly property var trk: kairo.discoveryLoading ? null : kairo.discoveryTracks[index]
                        readonly property bool owned: trk ? kairo.isTrackOwnedLocally(trk.title, trk.artist, trk.fileName) : false
                        KairoSurface {
                            anchors.fill: parent; anchors.margins: 5
                            baseColor: KairoTheme.surface
                            customBorder: owned ? KairoTheme.accentBitPerfect : KairoTheme.borderSubtle
                            ColumnLayout {
                                visible: !kairo.discoveryLoading && trk !== null
                                anchors.fill: parent; anchors.margins: 8; spacing: 6
                                Rectangle {
                                    Layout.fillWidth: true; Layout.preferredHeight: width
                                    radius: Math.max(3, KairoTheme.artworkRadius)
                                    color: KairoTheme.surfaceElev; clip: true
                                    Image {
                                        id: discCovImg
                                        anchors.fill: parent; source: (trk && trk.coverUrl) ? kairo.netImageUrl(trk.coverUrl) : ""
                                        fillMode: Image.PreserveAspectCrop; asynchronous: true; smooth: true
                                        visible: trk && !!trk.coverUrl && status === Image.Ready
                                    }
                                    KairoIcon { anchors.centerIn: parent; name: "music"; size: 32; color: KairoTheme.textMuted; visible: !trk || !trk.coverUrl || discCovImg.status !== Image.Ready }
                                    Rectangle {
                                        visible: owned
                                        anchors.top: parent.top; anchors.left: parent.left; anchors.margins: 6
                                        height: 18; radius: 3; color: KairoTheme.accentBitPerfect
                                        implicitWidth: owTx.implicitWidth + 10
                                        Text { id: owTx; anchors.centerIn: parent; text: "✓ LOCAL"; color: "#0d0e11"; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                    }
                                    // Dark translucent play overlay (no neon green clash)
                                    Rectangle {
                                        anchors.right: parent.right; anchors.bottom: parent.bottom; anchors.margins: 6
                                        width: 30; height: 30; radius: 15
                                        color: "#cc0d0e11"; border.color: "#33ffffff"; border.width: 1
                                        KairoIcon { anchors.centerIn: parent; name: "play"; size: 13; color: KairoTheme.textPrimary }
                                    }
                                }
                                Text {
                                    text: trk ? (trk.title || "") : ""
                                    color: KairoTheme.textPrimary
                                    font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true
                                    elide: Text.ElideRight; Layout.fillWidth: true
                                }
                                RowLayout {
                                    Layout.fillWidth: true
                                    Text {
                                        text: trk ? (trk.artist || "") : ""
                                        color: KairoTheme.textSecondary
                                        font.family: KairoTheme.uiFont; font.pixelSize: 10
                                        elide: Text.ElideRight; Layout.fillWidth: true
                                    }
                                    KairoIcon {
                                        visible: !owned
                                        name: "download"; size: 14; color: KairoTheme.textMuted
                                        MouseArea {
                                            anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                            onClicked: if (trk) kairo.downloadRepoTrackAsync(trk.downloadUrl, trk.fileName, "")
                                        }
                                    }
                                }
                            }
                            ColumnLayout {
                                visible: kairo.discoveryLoading
                                anchors.fill: parent; anchors.margins: 8; spacing: 8
                                Rectangle { Layout.fillWidth: true; Layout.preferredHeight: width; radius: Math.max(3, KairoTheme.artworkRadius); color: KairoTheme.surfaceElev }
                                Rectangle { Layout.fillWidth: true; height: 12; radius: 3; color: KairoTheme.surfaceElev }
                                Rectangle { Layout.preferredWidth: 96; height: 9; radius: 3; color: KairoTheme.surfaceElev }
                            }
                            MouseArea {
                                anchors.fill: parent; anchors.bottomMargin: 28; z: -1; cursorShape: Qt.PointingHandCursor
                                onClicked: if (trk) kairo.playRemoteUrlTrack(trk.url, trk.title, trk.artist, trk.album, trk.format)
                            }
                        }
                    }
                }

                // FLAC Lossless Archive results
                ListView {
                    visible: root.freeMode === "flac"
                    Layout.fillWidth: true; Layout.fillHeight: true; clip: true; spacing: 6
                    model: root.repoResults
                    delegate: KairoSurface {
                        width: ListView.view.width; height: 54
                        baseColor: KairoTheme.surface
                        RowLayout {
                            anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 10; spacing: 10
                            Rectangle {
                                height: 20; radius: 3; color: "#142a1d"; border.color: KairoTheme.accentBitPerfect; implicitWidth: 44
                                Text { anchors.centerIn: parent; text: "FLAC"; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                            }
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: modelData.title || modelData.fileName || "Track"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: (modelData.artist || "") + " " + (modelData.format || ""); color: KairoTheme.textSecondary; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true }
                            }
                            Rectangle {
                                height: 28; radius: KairoTheme.controlRadius; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; implicitWidth: 88
                                Text { anchors.centerIn: parent; text: "Descargar"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 11; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.downloadRepoTrackAsync(modelData.downloadUrl || modelData.url || "", modelData.fileName || "track.flac", modelData.authHeader || "") }
                            }
                        }
                    }
                }
            }

            // SUB: NAS & JSON Custom
            ColumnLayout {
                visible: root.repoSub !== "free"
                Layout.fillWidth: true; Layout.fillHeight: true; spacing: 10
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: nCol.implicitHeight + 24
                    baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: nCol; anchors.fill: parent; anchors.margins: 12; spacing: 8
                        RowLayout {
                            visible: root.repoSub === "nas"
                            spacing: 8
                            Repeater {
                                model: [{ k: "subsonic", l: "Navidrome / Subsonic" }, { k: "webdav", l: "WebDAV" }]
                                Rectangle {
                                    readonly property bool sel: root.nasType === modelData.k
                                    height: 28; radius: KairoTheme.controlRadius
                                    color: sel ? KairoTheme.accent : KairoTheme.surfaceElev; implicitWidth: nt.implicitWidth + 20
                                    Text { id: nt; anchors.centerIn: parent; text: modelData.l; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 12; font.bold: sel }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.nasType = modelData.k }
                                }
                            }
                        }
                        TextField {
                            id: nasUrl; Layout.fillWidth: true
                            placeholderText: root.repoSub === "json" ? "https://.../registry.json" : "http://192.168.1.50:4533"
                            color: KairoTheme.textPrimary
                            background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle }
                        }
                        RowLayout {
                            visible: root.repoSub === "nas"
                            Layout.fillWidth: true; spacing: 8
                            TextField { id: nasUser; Layout.fillWidth: true; placeholderText: "Usuario"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                            TextField { id: nasPass; Layout.fillWidth: true; echoMode: TextInput.Password; placeholderText: "Contraseña"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                        }
                        Rectangle {
                            height: 32; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 130
                            Text { anchors.centerIn: parent; text: "Explorar servidor"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                            MouseArea {
                                anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.repoLoading = true
                                    if (root.repoSub === "json") kairo.fetchCustomRepoAsync(nasUrl.text)
                                    else if (root.nasType === "subsonic") kairo.fetchSubsonicAsync(nasUrl.text, nasUser.text, nasPass.text, "")
                                    else kairo.fetchWebdavAsync(nasUrl.text, nasUser.text, nasPass.text)
                                }
                            }
                        }
                    }
                }
                ListView {
                    Layout.fillWidth: true; Layout.fillHeight: true; clip: true; spacing: 6
                    model: root.repoResults
                    delegate: KairoSurface {
                        width: ListView.view.width; height: 52; baseColor: KairoTheme.surface
                        RowLayout {
                            anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 10; spacing: 10
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: modelData.title || modelData.fileName || "Track"; color: KairoTheme.textPrimary; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: (modelData.artist || "") + " " + (modelData.format || ""); color: KairoTheme.textSecondary; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true }
                            }
                            Rectangle {
                                height: 28; radius: KairoTheme.controlRadius; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; implicitWidth: 88
                                Text { anchors.centerIn: parent; text: "Descargar"; color: KairoTheme.textPrimary; font.pixelSize: 11; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.downloadRepoTrackAsync(modelData.downloadUrl || modelData.url || "", modelData.fileName || "track.flac", modelData.authHeader || "") }
                            }
                        }
                    }
                }
            }
        }

        // ── TAB 2: DISPOSITIVOS (reuses ConnectView with QR pairing badge!) ──
        ConnectView {
            visible: root.mainTab === "devices"
            Layout.fillWidth: true; Layout.fillHeight: true
        }

        // ── TAB 3: TELEGRAM (Bot remoto + lista neutral MTProto) ──
        ScrollView {
            visible: root.mainTab === "telegram"
            Layout.fillWidth: true; Layout.fillHeight: true; clip: true; contentWidth: availableWidth
            ColumnLayout {
                width: parent.width; spacing: 12

                // Privacy notice
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: privTxt.implicitHeight + 20
                    baseColor: KairoTheme.surface; accentTint: KairoTheme.accentWarning
                    Text {
                        id: privTxt; anchors.fill: parent; anchors.margins: 10; wrapMode: Text.WordWrap
                        text: "Integración no oficial mediante la API de Telegram. KAIRO Player no está afiliado a Telegram ni a ningún bot, no aloja ni provee música y no precarga bots de terceros."
                        color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 12
                    }
                }

                // Bot de control remoto (Bot API token)
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: botCol.implicitHeight + 28
                    baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: botCol; anchors.fill: parent; anchors.margins: 14; spacing: 10
                        RowLayout {
                            Layout.fillWidth: true
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 2
                                Text { text: "Bot de control remoto (/play /pause /next /prev /np /vol)"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 14; font.bold: true }
                                Text { text: kairo.telegramBotStatus; color: kairo.telegramBotEnabled ? KairoTheme.accentBitPerfect : KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 11 }
                            }
                            Rectangle {
                                height: 30; radius: KairoTheme.controlRadius
                                color: kairo.telegramBotEnabled ? KairoTheme.accentBitPerfect : KairoTheme.surfaceElev
                                implicitWidth: 96
                                Text { anchors.centerIn: parent; text: kairo.telegramBotEnabled ? "BOT ON" : "BOT OFF"; color: kairo.telegramBotEnabled ? "#0d0e11" : KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 11; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setTelegramBotConfig(!kairo.telegramBotEnabled, tgTok.text) }
                            }
                        }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 8
                            TextField {
                                id: tgTok; Layout.fillWidth: true; echoMode: TextInput.Password
                                text: kairo.telegramBotToken; placeholderText: "Token de @BotFather"
                                color: KairoTheme.textPrimary
                                background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle }
                            }
                            Rectangle {
                                height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 96
                                Text { anchors.centerIn: parent; text: "Guardar"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setTelegramBotConfig(kairo.telegramBotEnabled, tgTok.text) }
                            }
                        }
                    }
                }

                // Bots y Chats MTProto (neutral, lazy-load tdjson.dll detection)
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: mtCol.implicitHeight + 28
                    baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: mtCol; anchors.fill: parent; anchors.margins: 14; spacing: 10
                        RowLayout {
                            Layout.fillWidth: true
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 2
                                Text { text: "Telegram (Bots y Chats MTProto)"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 14; font.bold: true }
                                Text {
                                    text: kairo.tdlibAvailable
                                        ? "Módulo nativo tdjson.dll detectado junto al ejecutable."
                                        : "Opcional: coloca tdjson.dll junto a KAIROPlayerQt.exe para habilitar sesión MTProto (0 MB extra de RAM mientras no se instale)."
                                    color: kairo.tdlibAvailable ? KairoTheme.accentBitPerfect : KairoTheme.textMuted
                                    font.family: KairoTheme.uiFont; font.pixelSize: 11; wrapMode: Text.WordWrap; Layout.fillWidth: true
                                }
                            }
                        }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 8
                            TextField {
                                id: tgTarget; Layout.fillWidth: true; placeholderText: "@usuario_bot o canal elegido por ti"
                                color: KairoTheme.textPrimary
                                background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle }
                            }
                            Rectangle {
                                height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 100
                                Text { anchors.centerIn: parent; text: "+ Guardar"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { kairo.addTelegramBotTarget(tgTarget.text); tgTarget.text = "" } }
                            }
                        }
                        Repeater {
                            model: kairo.telegramSavedBots
                            Rectangle {
                                Layout.fillWidth: true; height: 38; radius: 4; color: KairoTheme.surfaceElev
                                RowLayout {
                                    anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 8
                                    KairoIcon { name: "send"; size: 14; color: KairoTheme.accent }
                                    Text { text: modelData; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 12; Layout.fillWidth: true }
                                    Rectangle {
                                        width: 26; height: 26; radius: 4; color: "transparent"
                                        KairoIcon { anchors.centerIn: parent; name: "trash"; size: 13; color: KairoTheme.accentErrorInk }
                                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.removeTelegramBotTarget(modelData) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
