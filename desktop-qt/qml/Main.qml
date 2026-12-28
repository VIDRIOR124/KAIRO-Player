import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

ApplicationWindow {
    id: win
    visible: true
    width: 1360
    height: 860
    minimumWidth: miniMode ? 380 : 980
    minimumHeight: miniMode ? 148 : 640
    flags: Qt.Window | Qt.FramelessWindowHint | (miniMode ? Qt.WindowStaysOnTopHint : 0)
    title: "KAIRO Player"
    color: KairoTheme.bg

    property bool miniMode: false
    property bool isFullscreen: win.visibility === Window.FullScreen
    property int savedW: 1360
    property int savedH: 860
    property bool nowPlayingOpen: false
    property bool settingsOpen: false
    property bool showcaseOpen: false
    property bool userSidebarCollapsed: false
    readonly property bool sidebarCollapsed: userSidebarCollapsed || win.width < 1120
    property bool userRightPanelPin: false
    property bool showRightPanel: userRightPanelPin || kairo.lyrics.count > 0 || kairo.queue.count > 0
    property string rightMode: "lyrics" // "lyrics" | "queue" | "vu"
    property bool volumeOpen: false
    property string toastText: ""

    readonly property bool isTextInputFocused: (win.activeFocusItem instanceof TextInput) || (win.activeFocusItem instanceof TextEdit)

    Binding {
        target: kairo
        property: "lyricsAnimActive"
        value: kairo.isPlaying && kairo.lyricsSynced && (
            (win.nowPlayingOpen && npView.npMode === "lyrics") ||
            (!win.nowPlayingOpen && !win.miniMode && win.showRightPanel && win.rightMode === "lyrics")
        )
    }

    // Smart VSync clock: 0% CPU/GPU when paused or minimized!
    FrameAnimation {
        id: playbackClock
        property real waveAcc: 0
        property real meterAcc: 0
        property real progAcc: 0
        running: kairo.isPlaying && win.visibility !== Window.Minimized
        onTriggered: {
            if (kairo.lyricsAnimActive) {
                kairo.stepLiveClock()
            } else {
                progAcc += frameTime
                if (progAcc >= 0.032) {
                    progAcc = 0
                    kairo.stepProgressClock()
                }
            }
            if (win.nowPlayingOpen || (!win.miniMode && win.showRightPanel && win.rightMode === "vu")) {
                meterAcc += frameTime
                if (meterAcc >= 0.030) {
                    meterAcc = 0
                    kairo.stepMeters()
                }
            }
            if (win.nowPlayingOpen) {
                waveAcc += frameTime
                if (waveAcc >= 0.030) {
                    waveAcc = 0
                    npView.stepWaveform()
                }
            }
        }
    }

    onRightModeChanged: {
        if (rightMode === "lyrics") {
            sideScrollGuard.stop()
            kairo.forceSyncLyricsNow()
        }
    }

    function toggleFullscreen() {
        if (miniMode) toggleMini()
        if (win.visibility === Window.FullScreen) win.showNormal()
        else win.showFullScreen()
    }

    function toggleMini() {
        if (!miniMode) {
            if (win.visibility === Window.FullScreen) win.showNormal()
            savedW = width; savedH = height
            nowPlayingOpen = false
            miniMode = true
            width = 400; height = 148
        } else {
            miniMode = false
            width = savedW; height = savedH
        }
    }

    Shortcut { sequence: "F11";    onActivated: win.toggleFullscreen() }
    Shortcut { sequence: "Ctrl+M"; onActivated: win.toggleMini() }
    Shortcut { sequence: "Ctrl+K"; onActivated: kairo.setFilter("search", "") }
    Shortcut { sequence: "Ctrl+B"; onActivated: win.userSidebarCollapsed = !win.userSidebarCollapsed }
    // Never hijack Spacebar while typing in any search/input field!
    Shortcut { sequence: "Space";  enabled: !win.isTextInputFocused; onActivated: kairo.togglePlayPause() }

    Connections {
        target: kairo
        function onToastMessage(msg) {
            win.toastText = msg
            toastTimer.restart()
        }
    }
    Timer { id: toastTimer; interval: 2400; onTriggered: win.toastText = "" }
    Timer { id: sideScrollGuard; interval: 3400 }

    // Outer hairline border
    Rectangle {
        anchors.fill: parent; color: "transparent"
        border.color: KairoTheme.borderSubtle; border.width: 1; z: 500
    }

    ColumnLayout {
        id: mainCol
        anchors.fill: parent
        spacing: 0

        TitleBar {
            id: titleBar
            Layout.fillWidth: true
            Layout.preferredHeight: 36
            targetWindow: win
            miniMode: win.miniMode
            isFullscreen: win.isFullscreen
            sidebarCollapsed: win.sidebarCollapsed
            rightPanelOpen: win.showRightPanel
            onToggleSidebarClicked: win.userSidebarCollapsed = !win.userSidebarCollapsed
            onToggleRightPanelClicked: {
                win.userRightPanelPin = !win.showRightPanel
                win.showRightPanel = !win.showRightPanel
                if (win.showRightPanel && win.rightMode === "lyrics") kairo.forceSyncLyricsNow()
            }
            onOpenSettingsClicked: win.settingsOpen = true
            onOpenDesignClicked: { win.nowPlayingOpen = false; kairo.setFilter("design", "") }
            onShuffleAllClicked: kairo.playShuffleAll()
            onOpenSearchClicked: kairo.setFilter("search", "")
            onOpenSignalPathClicked: modals.openSignalPath()
            onToggleMiniClicked: win.toggleMini()
            onToggleFullscreenClicked: win.toggleFullscreen()
        }

        Item {
            Layout.fillWidth: true; Layout.fillHeight: true
            visible: !win.miniMode && npView.opacity >= 0.99
        }

        MiniPlayerView {
            Layout.fillWidth: true; Layout.fillHeight: true
            visible: win.miniMode
            onExpandRequested: win.toggleMini()
        }

        // Debug / Golden Regression Matrix View (--capture-matrix)
        ComponentShowcaseView {
            id: showcaseView
            Layout.fillWidth: true
            Layout.fillHeight: true
            visible: !win.miniMode && !win.nowPlayingOpen && win.showcaseOpen
        }

        // Main 3-column floating desktop shell
        RowLayout {
            Layout.fillWidth: true
            Layout.fillHeight: true
            Layout.leftMargin: KairoTheme.is_studio ? 0 : 10
            Layout.rightMargin: KairoTheme.is_studio ? 0 : 10
            Layout.bottomMargin: KairoTheme.is_studio ? 0 : 10
            Layout.topMargin: KairoTheme.is_studio ? 0 : 4
            visible: !win.miniMode && !win.nowPlayingOpen && !win.showcaseOpen
            spacing: KairoTheme.is_studio ? 0 : 10

            // ── Column 1: Floating Rounded Sidebar / Rail (100% i18n) ──
            KairoSurface {
                Layout.fillHeight: true
                Layout.preferredWidth: win.sidebarCollapsed ? 66 : 222
                baseColor: KairoTheme.surface_container_low
                customRadius: KairoTheme.container_radius
                isFloating: KairoTheme.is_glass
                backdropRoot: stageContent
                Behavior on Layout.preferredWidth { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }

                Rectangle {
                    visible: KairoTheme.is_studio
                    anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.right: parent.right
                    width: 1; color: KairoTheme.borderSubtle
                }

                ColumnLayout {
                    anchors.fill: parent
                    anchors.margins: 10
                    spacing: 4
                    z: 4

                    ScrollView {
                        Layout.fillWidth: true; Layout.fillHeight: true; clip: true; contentWidth: availableWidth
                        ColumnLayout {
                            width: parent.width; spacing: 3

                            KairoNavItem { viewKey: "home";   iconName: "home";   label: KairoTheme.tr("home");   collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("home", "") }
                            KairoNavItem { viewKey: "search"; iconName: "search"; label: KairoTheme.tr("search"); collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("search", "") }

                            Text { visible: !win.sidebarCollapsed; text: KairoTheme.tr("library"); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0; Layout.topMargin: 14; Layout.bottomMargin: 4; Layout.leftMargin: 12 }
                            KairoNavItem { viewKey: "recent";    iconName: "clock";    label: KairoTheme.tr("recent");    collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("recent", "") }
                            KairoNavItem { viewKey: "artists";   iconName: "user";     label: KairoTheme.tr("artists");   collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("artists", "") }
                            KairoNavItem { viewKey: "albums";    iconName: "disc";     label: KairoTheme.tr("albums");    collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("albums", "") }
                            KairoNavItem { viewKey: "songs";     iconName: "music";    label: KairoTheme.tr("songs");     collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("songs", "") }
                            KairoNavItem { viewKey: "genres";    iconName: "grid";     label: KairoTheme.tr("genres");    collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("genres", "") }
                            KairoNavItem { viewKey: "composers"; iconName: "composer"; label: KairoTheme.tr("composers"); collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("composers", "") }
                            KairoNavItem { viewKey: "folders";   iconName: "folder";   label: KairoTheme.tr("folders");   collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("folders", "") }
                            KairoNavItem { viewKey: "quality";   iconName: "layers";   label: KairoTheme.tr("quality");   collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("quality", "") }

                            Text { visible: !win.sidebarCollapsed; text: KairoTheme.tr("collections"); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0; Layout.topMargin: 14; Layout.bottomMargin: 4; Layout.leftMargin: 12 }
                            KairoNavItem { viewKey: "favorites"; iconName: "heart";    label: KairoTheme.tr("favorites"); collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("favorites", "") }
                            KairoNavItem { viewKey: "playlists"; iconName: "playlist"; label: KairoTheme.tr("playlists"); collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("playlists", "") }
                        }
                    }

                    Rectangle {
                        Layout.fillWidth: true; Layout.leftMargin: 8; Layout.rightMargin: 8; height: 1
                        color: KairoTheme.tonal_containment ? Qt.rgba(KairoTheme.textPrimary.r, KairoTheme.textPrimary.g, KairoTheme.textPrimary.b, 0.08) : KairoTheme.borderSubtle
                        Layout.topMargin: 6; Layout.bottomMargin: 4
                    }
                    KairoNavItem { viewKey: "radio";   iconName: "radio";   label: KairoTheme.tr("radio");   collapsed: win.sidebarCollapsed; showDot: kairo.isLiveRadio; dotColor: KairoTheme.accentErrorInk; onClicked: kairo.setFilter("radio", "") }
                    KairoNavItem { viewKey: "network"; iconName: "globe";   label: KairoTheme.tr("network"); collapsed: win.sidebarCollapsed; showDot: kairo.controllingRemote; dotColor: KairoTheme.accentBitPerfect; onClicked: kairo.setFilter("network", "") }

                    Text { visible: !win.sidebarCollapsed; text: KairoTheme.tr("audio"); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; font.letterSpacing: 1.0; Layout.topMargin: 10; Layout.bottomMargin: 2; Layout.leftMargin: 12 }
                    KairoNavItem { viewKey: "dac";    iconName: "headphones"; label: KairoTheme.tr("dac");    collapsed: win.sidebarCollapsed; showDot: kairo.isBitPerfect; dotColor: KairoTheme.accentBitPerfect; onClicked: kairo.setFilter("dac", "") }
                    KairoNavItem { viewKey: "eq";     iconName: "sliders";    label: KairoTheme.tr("eq");     collapsed: win.sidebarCollapsed; showDot: kairo.eqEnabled; dotColor: KairoTheme.accentPcm; onClicked: kairo.setFilter("eq", "") }
                    KairoNavItem { viewKey: "design"; iconName: "palette";    label: KairoTheme.tr("design"); collapsed: win.sidebarCollapsed; onClicked: kairo.setFilter("design", "") }
                }
            }

            // ── Column 2: Main Stage (rounded container with tonal separation) ──
            Rectangle {
                Layout.fillWidth: true
                Layout.fillHeight: true
                radius: KairoTheme.is_studio ? 0 : KairoTheme.container_radius
                color: "transparent"
                clip: true

                Item {
                    id: stageContent
                    anchors.fill: parent

                    Rectangle {
                        anchors.fill: parent
                        radius: KairoTheme.is_studio ? 0 : KairoTheme.container_radius
                        color: KairoTheme.surface_container_low
                    }

                    // Subtle pre-blurred ambient wash (0% live blur GPU cost!)
                    Image {
                        anchors.fill: parent
                        source: kairo.currentTrackId.length > 0 ? ("image://kairo-blur/" + kairo.currentTrackId) : ""
                        fillMode: Image.PreserveAspectCrop; asynchronous: true; cache: true
                        opacity: KairoTheme.surfaceMaterial === "normal" ? 0.08 : 0.34
                    }

                    SignalPathBar {
                        id: signalBar
                        anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right
                        onSignalPathClicked: modals.openSignalPath()
                    }

                    HomeView {
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: kairo.activeView === "home" && !kairo.inDrilldown
                        onNavigateView: (v) => kairo.setFilter(v, "")
                    }

                    LibraryView {
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: (kairo.activeView !== "home" && kairo.activeView !== "dac" && kairo.activeView !== "eq" && kairo.activeView !== "design" && kairo.activeView !== "radio" && kairo.activeView !== "network" && kairo.activeView !== "connect" && kairo.activeView !== "repos") || kairo.inDrilldown
                        onAddToPlaylistRequested: (tid) => modals.openPlaylistPicker(tid)
                    }

                    RadioView {
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: kairo.activeView === "radio" && !kairo.inDrilldown
                    }

                    NetworkView {
                        id: netView
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: (kairo.activeView === "network" || kairo.activeView === "connect" || kairo.activeView === "repos") && !kairo.inDrilldown
                        mainTab: kairo.activeView === "connect" ? "devices" : (kairo.activeView === "repos" ? "repos" : netView.mainTab)
                    }

                    DacEqView {
                        id: dacEqView
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: (kairo.activeView === "dac" || kairo.activeView === "eq") && !kairo.inDrilldown
                        onOpenAutoEqTxtRequested: modals.openAutoEqTxt()
                        onOpenAbxRequested: modals.openAbx()
                        onOpenTutorialRequested: modals.openOnboarding()
                    }

                    DesignStudioView {
                        anchors.top: signalBar.bottom; anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right
                        visible: kairo.activeView === "design" && !kairo.inDrilldown
                    }
                }

                // Smooth bottom gradient fade so scrolling cards dissolve softly behind FloatingPill
                Rectangle {
                    anchors.left: parent.left; anchors.right: parent.right; anchors.bottom: parent.bottom
                    height: 86; z: 14
                    gradient: Gradient {
                        GradientStop { position: 0.0; color: Qt.rgba(KairoTheme.bg.r, KairoTheme.bg.g, KairoTheme.bg.b, 0.0) }
                        GradientStop { position: 0.65; color: Qt.rgba(KairoTheme.bg.r, KairoTheme.bg.g, KairoTheme.bg.b, 0.68) }
                        GradientStop { position: 1.0; color: Qt.rgba(KairoTheme.bg.r, KairoTheme.bg.g, KairoTheme.bg.b, 0.94) }
                    }
                }

                // Vertical Volume Popover
                KairoSurface {
                    id: volPopover
                    isFloating: true
                    backdropRoot: stageContent
                    anchors.bottom: pill.top; anchors.bottomMargin: win.volumeOpen ? 10 : 2
                    anchors.right: pill.right
                    width: 48; height: 174; customRadius: 6
                    opacity: win.volumeOpen ? 1.0 : 0.0
                    scale: win.volumeOpen ? 1.0 : 0.92
                    visible: opacity > 0.01; z: 25
                    Behavior on opacity { NumberAnimation { duration: 150 } }
                    Behavior on scale   { NumberAnimation { duration: 170; easing.type: Easing.OutCubic } }

                    ColumnLayout {
                        anchors.fill: parent; anchors.margins: 8; spacing: 6; z: 4
                        Text { Layout.alignment: Qt.AlignHCenter; text: String(kairo.muted ? 0 : kairo.volumePercent); color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                        Slider {
                            Layout.fillHeight: true; Layout.alignment: Qt.AlignHCenter
                            orientation: Qt.Vertical; from: 0; to: 100
                            value: kairo.muted ? 0 : kairo.volumePercent
                            onMoved: kairo.setVolume(Math.round(value))
                        }
                        Rectangle {
                            Layout.alignment: Qt.AlignHCenter; width: 28; height: 26; radius: 4; color: KairoTheme.bg
                            KairoIcon { anchors.centerIn: parent; name: kairo.muted ? "mute" : "volume"; size: 14; color: kairo.muted ? KairoTheme.accent : KairoTheme.textSecondary }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.toggleMute() }
                        }
                    }
                }

                // Toast banner
                KairoSurface {
                    isFloating: true
                    backdropRoot: stageContent
                    anchors.bottom: pill.top; anchors.bottomMargin: win.toastText.length > 0 ? 12 : 4
                    anchors.horizontalCenter: parent.horizontalCenter
                    height: 34; customRadius: 5
                    implicitWidth: tstTxt.implicitWidth + 28
                    opacity: win.toastText.length > 0 ? 1.0 : 0.0
                    visible: opacity > 0.01; z: 30
                    Behavior on opacity { NumberAnimation { duration: 150 } }
                    Text { id: tstTxt; anchors.centerIn: parent; z: 4; text: win.toastText; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12 }
                }

                // Floating Transport Pill (zero-compiler hardware mipmap frosted glass!)
                FloatingPill {
                    id: pill
                    backdropRoot: stageContent
                    anchors.bottom: parent.bottom; anchors.bottomMargin: 16
                    anchors.horizontalCenter: parent.horizontalCenter
                    lyricsOpen: win.showRightPanel && win.rightMode === "lyrics"
                    queueOpen: win.showRightPanel && win.rightMode === "queue"
                    volumeOpen: win.volumeOpen
                    z: 20
                    onOpenNowPlaying: { win.volumeOpen = false; win.nowPlayingOpen = true }
                    onToggleConnect:  { win.volumeOpen = false; kairo.setFilter("connect", "") }
                    onToggleLyrics:   {
                        if (win.showRightPanel && win.rightMode === "lyrics") { win.userRightPanelPin = false; win.showRightPanel = false }
                        else { win.userRightPanelPin = true; win.showRightPanel = true; win.rightMode = "lyrics"; kairo.forceSyncLyricsNow() }
                    }
                    onToggleQueue:    {
                        if (win.showRightPanel && win.rightMode === "queue") { win.userRightPanelPin = false; win.showRightPanel = false }
                        else { win.userRightPanelPin = true; win.showRightPanel = true; win.rightMode = "queue" }
                    }
                    onToggleVolume:   { win.volumeOpen = !win.volumeOpen }
                }
            }

            // ── Column 3: Floating Auto-collapsible Right Panel (Lyrics | Queue | Real VU) ──
            KairoSurface {
                Layout.fillHeight: true
                Layout.preferredWidth: win.showRightPanel ? 320 : 0
                visible: win.showRightPanel
                baseColor: KairoTheme.surface_container_low
                customRadius: KairoTheme.container_radius
                isFloating: KairoTheme.is_glass
                backdropRoot: stageContent
                Behavior on Layout.preferredWidth { NumberAnimation { duration: KairoTheme.animMs; easing.type: Easing.OutCubic } }

                Rectangle { visible: KairoTheme.is_studio; anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.left: parent.left; width: 1; color: KairoTheme.borderSubtle }

                Image {
                    anchors.fill: parent
                    source: kairo.currentTrackId.length > 0 ? ("image://kairo-blur/" + kairo.currentTrackId) : ""
                    fillMode: Image.PreserveAspectCrop; asynchronous: true; cache: true
                    opacity: KairoTheme.is_amoled ? 0.14 : 0.28
                }
                Rectangle {
                    anchors.fill: parent
                    gradient: Gradient {
                        GradientStop { position: 0.0; color: Qt.rgba(KairoTheme.surface_container_low.r, KairoTheme.surface_container_low.g, KairoTheme.surface_container_low.b, 0.72) }
                        GradientStop { position: 1.0; color: Qt.rgba(KairoTheme.surface_container_low.r, KairoTheme.surface_container_low.g, KairoTheme.surface_container_low.b, 0.92) }
                    }
                }

                // Compact top switcher with semantic icons (Letras | Cola | VU) + LRCLIB search
                RowLayout {
                    anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right
                    anchors.margins: 10; height: 32; spacing: 4; z: 6
                    Repeater {
                        model: [
                            { k: "lyrics", l: KairoTheme.tr("lyrics"), ic: "lyrics" },
                            { k: "queue",  l: KairoTheme.tr("queue"),  ic: "queue" },
                            { k: "vu",     l: KairoTheme.tr("vu"),     ic: "waveBars" }
                        ]
                        KairoButton {
                            Layout.fillWidth: true
                            buttonHeight: 30
                            horizontalPad: 8
                            variant: win.rightMode === modelData.k ? "tonal" : "ghost"
                            active: win.rightMode === modelData.k
                            iconName: modelData.ic
                            iconSize: 13
                            label: modelData.l
                            onClicked: win.rightMode = modelData.k
                        }
                    }
                    KairoButton {
                        variant: "icon"
                        iconName: "search"
                        buttonHeight: 30
                        iconSize: 14
                        respectPack: false
                        tooltipText: KairoTheme.tr("search_lrclib")
                        onClicked: modals.openLrclib()
                    }
                }

                // Restored Full Karaoke Synced Lyrics list (+ crisp unsynced support!)
                ListView {
                    id: sideLyrics
                    anchors.fill: parent
                    anchors.leftMargin: 16; anchors.rightMargin: 16; anchors.topMargin: 48; anchors.bottomMargin: 16
                    visible: win.rightMode === "lyrics"
                    model: kairo.lyrics; clip: true
                    spacing: kairo.lyricsSynced ? 16 : 10
                    topMargin: kairo.lyricsSynced ? height * 0.22 : 12
                    bottomMargin: kairo.lyricsSynced ? height * 0.40 : 28
                    preferredHighlightBegin: height * 0.30; preferredHighlightEnd: height * 0.40
                    highlightRangeMode: (!kairo.lyricsSynced || sideScrollGuard.running) ? ListView.NoHighlightRange : ListView.StrictlyEnforceRange
                    highlightMoveDuration: 420
                    currentIndex: (kairo.lyricsSynced && kairo.activeLyricIndex >= 0) ? kairo.activeLyricIndex : 0
                    SmoothWheel { flickable: sideLyrics; onUserScrolled: sideScrollGuard.restart() }

                    delegate: Item {
                        id: sDel
                        width: sideLyrics.width - 8
                        readonly property bool synced: kairo.lyricsSynced
                        readonly property bool isActive: synced && index === kairo.activeLyricIndex
                        readonly property int dist: (synced && kairo.activeLyricIndex >= 0) ? Math.abs(index - kairo.activeLyricIndex) : 0
                        readonly property var lineWords: model.words
                        readonly property bool useWordSweep: isActive && kairo.lyricsStyle !== "basic" && !model.isBreak && lineWords && lineWords.length > 0
                        height: model.isBreak ? 30 : (useWordSweep ? Math.max(24, sWordFlow.implicitHeight + 6) : Math.max(22, sTxt.implicitHeight + 6))

                        // 3-dot instrumental break pill
                        Rectangle {
                            visible: model.isBreak === true
                            anchors.verticalCenter: parent.verticalCenter
                            height: 24; width: 54; radius: 12
                            color: sDel.isActive ? "#26ffffff" : "#12ffffff"
                            readonly property double prog: sDel.isActive ? Math.max(0, Math.min(1, (kairo.liveLyricPosMs - model.timestampMs) / Math.max(1000, model.endMs - model.timestampMs))) : 0
                            Row {
                                anchors.centerIn: parent; spacing: 7
                                Repeater {
                                    model: 3
                                    Rectangle {
                                        readonly property double lp: Math.max(0, Math.min(1, (parent.parent.prog - index / 3.0) * 3.0))
                                        width: 7; height: 7; radius: 3.5; color: "#ffffff"
                                        opacity: sDel.isActive ? (0.28 + 0.72 * lp) : 0.40
                                    }
                                }
                            }
                        }

                        // Word-by-word karaoke sweep on active line
                        Flow {
                            id: sWordFlow
                            visible: sDel.useWordSweep
                            width: parent.width; spacing: 5
                            Repeater {
                                model: sDel.useWordSweep ? sDel.lineWords : []
                                Item {
                                    readonly property double wp: Math.max(0, Math.min(1, (kairo.liveLyricPosMs - Number(modelData.t0)) / Math.max(60, Number(modelData.t1) - Number(modelData.t0))))
                                    width: sbW.implicitWidth; height: sbW.implicitHeight
                                    Text { id: sbW; text: modelData.text; font.family: KairoTheme.uiFont; font.pixelSize: 18; font.weight: Font.Bold; color: "#5cffffff" }
                                    Item {
                                        width: sbW.implicitWidth * wp; height: sbW.implicitHeight; clip: true
                                        Text { text: modelData.text; font.family: KairoTheme.uiFont; font.pixelSize: 18; font.weight: Font.Bold; color: "#ffffff" }
                                    }
                                }
                            }
                        }

                        Text {
                            id: sTxt; width: parent.width; text: model.text; wrapMode: Text.WordWrap
                            visible: !model.isBreak && !sDel.useWordSweep
                            font.family: KairoTheme.uiFont
                            font.pixelSize: !sDel.synced ? 14 : (sDel.isActive ? 18 : 15)
                            font.weight: sDel.synced ? Font.Bold : Font.DemiBold
                            color: !sDel.synced ? KairoTheme.textPrimary : (sDel.isActive ? "#ffffff" : KairoTheme.textSecondary)
                            opacity: !sDel.synced ? 0.88 : (sDel.isActive ? 1.0 : (sDel.dist === 1 ? 0.60 : 0.36))
                            Behavior on opacity { NumberAnimation { duration: 220 } }
                        }

                        MouseArea {
                            anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                            onClicked: if (kairo.lyricsSynced) { sideScrollGuard.stop(); kairo.seekSeconds(Math.max(0, model.timestampMs / 1000.0 - kairo.lyricOffsetSec)) }
                        }
                    }

                    Column {
                        anchors.centerIn: parent; spacing: 10; visible: kairo.lyrics.count === 0
                        Text { anchors.horizontalCenter: parent.horizontalCenter; text: kairo.lyricsLoading ? "Buscando letras..." : KairoTheme.tr("no_lyrics"); color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 12 }
                        Rectangle {
                            anchors.horizontalCenter: parent.horizontalCenter; visible: !kairo.lyricsLoading
                            height: 30; radius: 4; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; implicitWidth: blTxt.implicitWidth + 24
                            Text { id: blTxt; anchors.centerIn: parent; text: KairoTheme.tr("search_lrclib"); color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: modals.openLrclib() }
                        }
                    }
                }

                // Queue
                ColumnLayout {
                    anchors.fill: parent; anchors.margins: 12; anchors.topMargin: 48
                    visible: win.rightMode === "queue"; spacing: 8
                    RowLayout {
                        Layout.fillWidth: true
                        Text { text: KairoTheme.tr("up_next"); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; Layout.fillWidth: true }
                        Rectangle {
                            height: 24; radius: 3; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; implicitWidth: clTxt.implicitWidth + 14
                            Text { id: clTxt; anchors.centerIn: parent; text: KairoTheme.tr("clear"); color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 10 }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.clearUpNext() }
                        }
                    }
                    ListView {
                        id: sideQueue; Layout.fillWidth: true; Layout.fillHeight: true
                        model: kairo.queue; clip: true; spacing: 4; cacheBuffer: 260
                        SmoothWheel { flickable: sideQueue }
                        delegate: Rectangle {
                            width: ListView.view.width; height: 46; radius: 4
                            color: model.isCurrent ? Qt.rgba(KairoTheme.accent.r, KairoTheme.accent.g, KairoTheme.accent.b, 0.16) : (sqMa.containsMouse ? KairoTheme.surface : "transparent")
                            RowLayout {
                                anchors.fill: parent; anchors.leftMargin: 8; anchors.rightMargin: 6; spacing: 8
                                ColumnLayout {
                                    Layout.fillWidth: true; spacing: 1
                                    Text { text: model.title; color: model.isCurrent ? KairoTheme.accent : KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; elide: Text.ElideRight; Layout.fillWidth: true }
                                    Text { text: model.artist; color: KairoTheme.textMuted; font.family: KairoTheme.uiFont; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true }
                                }
                                Rectangle {
                                    width: 22; height: 22; radius: 3; color: "transparent"; visible: sqMa.containsMouse
                                    KairoIcon { anchors.centerIn: parent; name: "close"; size: 11; color: KairoTheme.textSecondary }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.removeFromQueue(index) }
                                }
                            }
                            MouseArea { id: sqMa; anchors.fill: parent; hoverEnabled: true; z: -1; cursorShape: Qt.PointingHandCursor; onClicked: kairo.jumpQueue(index) }
                        }
                    }
                }

                // REAL Hardware-Derived IEC Stereo VU Meters + Phase Correlation
                ColumnLayout {
                    anchors.fill: parent; anchors.margins: 16; anchors.topMargin: 56
                    visible: win.rightMode === "vu"; spacing: 14
                    Text { text: "MEDIDOR VU ESTÉREO (REAL)"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    Repeater {
                        model: [{ label: "CH L", idx: 0 }, { label: "CH R", idx: 1 }]
                        KairoSurface {
                            Layout.fillWidth: true; height: 84; baseColor: KairoTheme.surface
                            ColumnLayout {
                                anchors.fill: parent; anchors.margins: 12; spacing: 6; z: 4
                                RowLayout {
                                    Text { text: modelData.label; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; Layout.fillWidth: true }
                                    Text { text: modelData.idx === 0 ? kairo.meterDbL : kairo.meterDbR; color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                                }
                                Row {
                                    Layout.fillWidth: true; spacing: 3
                                    Repeater {
                                        model: 24
                                        Rectangle {
                                            readonly property real level: modelData.idx === 0 ? kairo.meterRmsL : kairo.meterRmsR
                                            readonly property real peak:  modelData.idx === 0 ? kairo.meterPeakL : kairo.meterPeakR
                                            readonly property real seg:   index / 24.0
                                            readonly property bool lit:   seg < level || (peak > 0.04 && Math.abs(seg - peak) < 0.042)
                                            width: 8; height: 24; radius: 2
                                            color: lit
                                                ? (index >= 20 ? KairoTheme.accentErrorInk : (index >= 16 ? KairoTheme.accentDsd : KairoTheme.accentBitPerfect))
                                                : KairoTheme.surfaceElev
                                        }
                                    }
                                }
                            }
                        }
                    }
                    KairoSurface {
                        Layout.fillWidth: true; height: 68; baseColor: KairoTheme.surface
                        ColumnLayout {
                            anchors.fill: parent; anchors.margins: 12; spacing: 6; z: 4
                            RowLayout {
                                Text { text: "CORRELACIÓN FASE"; color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true; Layout.fillWidth: true }
                                Text { text: (kairo.meterPhaseCorr >= 0 ? "+" : "") + kairo.meterPhaseCorr.toFixed(2); color: kairo.meterPhaseCorr >= 0 ? KairoTheme.accentBitPerfect : KairoTheme.accentErrorInk; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                            }
                            Item {
                                Layout.fillWidth: true; height: 10
                                Rectangle { anchors.fill: parent; radius: 3; color: KairoTheme.surfaceElev }
                                Rectangle { anchors.horizontalCenter: parent.horizontalCenter; width: 2; height: 10; color: KairoTheme.textMuted }
                                Rectangle {
                                    width: 10; height: 10; radius: 5
                                    x: Math.max(0, Math.min(parent.width - 10, ((kairo.meterPhaseCorr + 1.0) * 0.5) * (parent.width - 10)))
                                    color: kairo.meterPhaseCorr >= 0 ? KairoTheme.accentBitPerfect : KairoTheme.accentErrorInk
                                }
                            }
                        }
                    }
                    Item { Layout.fillHeight: true }
                }
            }
        }
    }

    // Fullscreen Now Playing Overlay
    NowPlayingView {
        id: npView
        objectName: "npView"
        anchors.left: parent.left; anchors.right: parent.right
        height: Math.max(0, parent.height - titleBar.height)
        baseY: titleBar.height
        z: 100
        open: win.nowPlayingOpen
        onCloseRequested: win.nowPlayingOpen = false
        onOpenDacRequested: { win.nowPlayingOpen = false; kairo.setFilter("dac", "") }
        onOpenLrclibRequested: modals.openLrclib()
    }

    SettingsModal {
        id: settingsModal
        anchors.fill: parent
        open: win.settingsOpen
        onCloseRequested: win.settingsOpen = false
        onOpenTutorialRequested: modals.openOnboarding()
    }

    Modals { id: modals; anchors.fill: parent }

    // Frameless resize edges
    readonly property bool canResizeWindow: !win.miniMode && win.visibility === Window.Windowed
    MouseArea { anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right; height: 5; cursorShape: Qt.SizeVerCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.TopEdge); z: 400 }
    MouseArea { anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right; height: 5; cursorShape: Qt.SizeVerCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.BottomEdge); z: 400 }
    MouseArea { anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom; width: 5; cursorShape: Qt.SizeHorCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.LeftEdge); z: 400 }
    MouseArea { anchors.right: parent.right; anchors.top: parent.top; anchors.bottom: parent.bottom; width: 5; cursorShape: Qt.SizeHorCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.RightEdge); z: 400 }
    MouseArea { anchors.left: parent.left; anchors.top: parent.top; width: 10; height: 10; cursorShape: Qt.SizeFDiagCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.LeftEdge | Qt.TopEdge); z: 401 }
    MouseArea { anchors.right: parent.right; anchors.top: parent.top; width: 10; height: 10; cursorShape: Qt.SizeBDiagCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.RightEdge | Qt.TopEdge); z: 401 }
    MouseArea { anchors.left: parent.left; anchors.bottom: parent.bottom; width: 10; height: 10; cursorShape: Qt.SizeBDiagCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.LeftEdge | Qt.BottomEdge); z: 401 }
    MouseArea { anchors.right: parent.right; anchors.bottom: parent.bottom; width: 10; height: 10; cursorShape: Qt.SizeFDiagCursor; enabled: win.canResizeWindow; onPressed: win.startSystemResize(Qt.RightEdge | Qt.BottomEdge); z: 401 }
}
