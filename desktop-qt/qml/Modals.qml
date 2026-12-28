import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Rectangle {
    id: root
    property string modalType: "" // "" | "signalPath" | "lrclib" | "playlist" | "autoeqTxt" | "abx" | "onboarding"
    property string targetTrackId: ""
    property var lrclibResults: []
    property bool lrclibLoading: false

    // ABX state
    property string abxMode: "eq" // "eq" | "crossfeed" | "rg"
    property string abxSlot: "A"
    property bool abxXIsB: false
    property int abxTrials: 0
    property int abxCorrect: 0
    property string abxLastResult: ""
    property bool abxSavedEq: false
    property string abxSavedCf: "OFF"
    property string abxSavedRg: "OFF"

    // Onboarding state
    property int obStep: 0

    visible: modalType.length > 0
    color: "#b8000000"
    z: 200

    function abxBinomP(k, n) {
        if (n <= 0) return 1.0
        var sum = 0.0
        for (var i = k; i <= n; i++) {
            var res = 1.0
            for (var j = 1; j <= i; j++) res = (res * (n - j + 1)) / j
            sum += res * Math.pow(0.5, n)
        }
        return sum
    }

    function abxApply(isB) {
        if (abxMode === "eq") kairo.setEqEnabled(isB)
        else if (abxMode === "crossfeed") kairo.setCrossfeed(isB ? "BAUER" : "OFF")
        else kairo.setReplayGain(isB ? "TRACK" : "OFF")
    }

    function openAbx() {
        abxSavedEq = kairo.eqEnabled
        abxSavedCf = kairo.crossfeedMode
        abxSavedRg = kairo.replayGainMode
        abxMode = "eq"; abxSlot = "A"; abxXIsB = Math.random() >= 0.5
        abxTrials = 0; abxCorrect = 0; abxLastResult = ""
        abxApply(false)
        modalType = "abx"
    }

    function closeAbx() {
        kairo.setEqEnabled(abxSavedEq)
        kairo.setCrossfeed(abxSavedCf)
        kairo.setReplayGain(abxSavedRg)
        modalType = ""
    }

    function openOnboarding() {
        obStep = 0
        modalType = "onboarding"
    }

    Connections {
        target: kairo
        function onLrclibResultsReady(list) {
            root.lrclibLoading = false
            root.lrclibResults = list
        }
    }

    function openSignalPath() { modalType = "signalPath" }
    function openLrclib() {
        modalType = "lrclib"
        lrclibTitle.text = kairo.title
        lrclibArtist.text = kairo.artist
        lrclibLoading = true
        kairo.searchLrclibAsync(kairo.title, kairo.artist)
    }
    function openPlaylistPicker(trackId) {
        targetTrackId = trackId
        modalType = "playlist"
    }
    function openAutoEqTxt() { modalType = "autoeqTxt" }

    MouseArea {
        anchors.fill: parent
        onClicked: { if (root.modalType === "abx") root.closeAbx(); else root.modalType = "" }
    }

    Rectangle {
        anchors.centerIn: parent
        width: Math.min(parent.width - 60, 560)
        implicitHeight: Math.min(parent.height - 80, contentCol.implicitHeight + 36)
        radius: Math.max(6, KairoTheme.cardRadius)
        color: KairoTheme.surfaceElev
        border.color: KairoTheme.borderStrong
        border.width: 1

        MouseArea { anchors.fill: parent }

        ColumnLayout {
            id: contentCol
            anchors.fill: parent
            anchors.margins: 18
            spacing: 12

            RowLayout {
                Layout.fillWidth: true
                Text {
                    text: root.modalType === "signalPath" ? "Ruta de Señal (Signal Path)"
                        : (root.modalType === "lrclib" ? "Buscar letra en LRCLIB"
                           : (root.modalType === "playlist" ? "Añadir a Playlist"
                              : (root.modalType === "abx" ? "Test ABX Ciego"
                                 : (root.modalType === "onboarding" ? "Bienvenido a KAIRO Player" : "Importar ParametricEQ (.txt)"))))
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.displayFont
                    font.pixelSize: Math.round(18 * KairoTheme.displayScale)
                    font.bold: true
                    Layout.fillWidth: true
                }
                Rectangle {
                    width: 28; height: 28; radius: 4; color: cm.containsMouse ? "#282c36" : "transparent"
                    KairoIcon { anchors.centerIn: parent; name: "close"; size: 15; color: "#a8acb6" }
                    MouseArea { id: cm; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: { if (root.modalType === "abx") root.closeAbx(); else root.modalType = "" } }
                }
            }

            // 1. Signal Path modal
            ColumnLayout {
                visible: root.modalType === "signalPath"
                Layout.fillWidth: true; spacing: 8
                Repeater {
                    model: [
                        { step: "1. FUENTE (SRC)", val: kairo.formatLabel.length > 0 ? kairo.formatLabel : (kairo.qualityBadge || "Sin reproducir"), c: kairo.isDsd ? "#e5b546" : "#38c976" },
                        { step: "2. DSP 64-BIT",   val: kairo.eqEnabled ? ("Parametric EQ 10-band (" + kairo.eqPresetName + ")") : "Bypass Total (Bit-Perfect)", c: kairo.eqEnabled ? "#4a9eff" : "#38c976" },
                        { step: "3. CROSSFEED",    val: kairo.crossfeedMode + " · Resample: " + kairo.resampleMode + " · RG: " + kairo.replayGainMode, c: "#c7cad2" },
                        { step: "4. TRANSPORTE",   val: kairo.transportLabel + " · " + kairo.outputRateHz + " Hz / " + kairo.outputBits + "-bit", c: kairo.isBitPerfect ? "#38c976" : "#e5b546" },
                        { step: "5. HARDWARE DAC", val: kairo.dacName + " · Vol " + kairo.volumeMode + " (" + kairo.volumePercent + "%) · Underruns: " + kairo.underruns, c: "#f1efea" }
                    ]
                    Rectangle {
                        Layout.fillWidth: true; height: 48; radius: 4; color: "#121318"; border.color: "#262930"
                        RowLayout {
                            anchors.fill: parent; anchors.margins: 12; spacing: 10
                            Rectangle { width: 8; height: 8; radius: 4; color: modelData.c }
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: modelData.step; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                                Text { text: modelData.val; color: "#f1efea"; font.pixelSize: 12; elide: Text.ElideRight; Layout.fillWidth: true }
                            }
                        }
                    }
                }
            }

            // 2. LRCLIB search modal
            ColumnLayout {
                visible: root.modalType === "lrclib"
                Layout.fillWidth: true; spacing: 8
                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    TextField { id: lrclibTitle; Layout.fillWidth: true; placeholderText: "Título"; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
                    TextField { id: lrclibArtist; Layout.fillWidth: true; placeholderText: "Artista"; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
                    Rectangle {
                        height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 78
                        Text { anchors.centerIn: parent; text: "Buscar"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { root.lrclibLoading = true; kairo.searchLrclibAsync(lrclibTitle.text, lrclibArtist.text) } }
                    }
                }
                Text { visible: root.lrclibLoading; text: "Buscando en LRCLIB..."; color: "#e5b546"; font.pixelSize: 11 }
                ListView {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 260
                    clip: true; spacing: 6
                    model: root.lrclibResults
                    delegate: Rectangle {
                        width: ListView.view.width; height: 50; radius: 4; color: "#121318"; border.color: "#262930"
                        RowLayout {
                            anchors.fill: parent; anchors.margins: 10; spacing: 10
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: (modelData.trackName || modelData.name || "—") + " — " + (modelData.artistName || ""); color: "#f1efea"; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: (modelData.syncedLyrics ? "SINCRONIZADA (.lrc)" : "TEXTO PLANO") + (modelData.albumName ? (" · " + modelData.albumName) : ""); color: modelData.syncedLyrics ? KairoTheme.accentBitPerfect : KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 9 }
                            }
                            Rectangle {
                                height: 24; radius: 3; color: KairoTheme.accent; implicitWidth: 68
                                Text { anchors.centerIn: parent; text: "Usar"; color: KairoTheme.accentOnFill; font.pixelSize: 11; font.bold: true }
                            }
                        }
                        MouseArea {
                            anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                kairo.selectLrclibCandidate(modelData.syncedLyrics || "", modelData.plainLyrics || "")
                                root.modalType = ""
                            }
                        }
                    }
                }
            }

            // 3. Playlist picker modal
            ColumnLayout {
                visible: root.modalType === "playlist"
                Layout.fillWidth: true; spacing: 8
                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    TextField { id: quickPlName; Layout.fillWidth: true; placeholderText: "Nueva playlist..."; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
                    Rectangle {
                        height: 32; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 88
                        Text { anchors.centerIn: parent; text: "+ Crear"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { if (quickPlName.text.trim().length > 0) { kairo.createPlaylist(quickPlName.text, root.targetTrackId); quickPlName.text = ""; root.modalType = "" } } }
                    }
                }
                Repeater {
                    model: kairo.playlists
                    Rectangle {
                        Layout.fillWidth: true; height: 42; radius: 4; color: "#121318"; border.color: "#262930"
                        RowLayout {
                            anchors.fill: parent; anchors.margins: 10
                            Text { text: modelData.name; color: "#f1efea"; font.pixelSize: 12; Layout.fillWidth: true }
                            Text { text: modelData.count + " pistas"; color: "#8e929e"; font.pixelSize: 11 }
                        }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { kairo.addTrackToPlaylist(modelData.id, root.targetTrackId); root.modalType = "" } }
                    }
                }
            }

            // 4. Import AutoEQ / Equalizer APO .txt modal
            ColumnLayout {
                visible: root.modalType === "autoeqTxt"
                Layout.fillWidth: true; spacing: 8
                Text { text: "Pega contenido de ParametricEQ.txt (AutoEQ / Equalizer APO / squig.link):"; color: "#9699a2"; font.pixelSize: 12; wrapMode: Text.WordWrap; Layout.fillWidth: true }
                ScrollView {
                    Layout.fillWidth: true; Layout.preferredHeight: 200
                    TextArea {
                        id: eqTxtArea
                        color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11
                        placeholderText: "Preamp: -6.2 dB\nFilter 1: ON PK Fc 105 Hz Gain 3.1 dB Q 0.71"
                        background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" }
                    }
                }
                RowLayout {
                    Layout.fillWidth: true
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 110
                        Text { anchors.centerIn: parent; text: "Importar EQ"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { kairo.importEqText(eqTxtArea.text); eqTxtArea.text = ""; root.modalType = "" } }
                    }
                }
            }

            // 5. Blind ABX Test modal
            ColumnLayout {
                visible: root.modalType === "abx"
                Layout.fillWidth: true; spacing: 10
                readonly property double pval: root.abxBinomP(root.abxCorrect, root.abxTrials)
                readonly property int pct: root.abxTrials > 0 ? Math.round((root.abxCorrect / root.abxTrials) * 100) : 0

                RowLayout {
                    Layout.fillWidth: true; spacing: 6
                    Repeater {
                        model: [["eq","EQ 64-bit"],["crossfeed","Crossfeed Bauer"],["rg","ReplayGain Track"]]
                        Rectangle {
                            height: 28; radius: 4
                            color: root.abxMode === modelData[0] ? KairoTheme.accent : KairoTheme.surfaceElev
                            border.color: root.abxMode === modelData[0] ? KairoTheme.accent : KairoTheme.borderSubtle
                            implicitWidth: amT.implicitWidth + 18
                            Text { id: amT; anchors.centerIn: parent; text: modelData[1]; color: root.abxMode === modelData[0] ? KairoTheme.accentOnFill : KairoTheme.textPrimary; font.pixelSize: 11; font.bold: root.abxMode === modelData[0] }
                            MouseArea {
                                anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.abxMode = modelData[0]; root.abxSlot = "A"
                                    root.abxXIsB = Math.random() >= 0.5
                                    root.abxTrials = 0; root.abxCorrect = 0; root.abxLastResult = ""
                                    root.abxApply(false)
                                }
                            }
                        }
                    }
                }
                Text {
                    text: "Reproduce una pista, alterna en vivo entre A, B y X (incógnita) y adivina si X corresponde a A o B:"
                    color: "#9699a2"; font.pixelSize: 12; wrapMode: Text.WordWrap; Layout.fillWidth: true
                }
                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    Repeater {
                        model: [
                            ["A", root.abxMode === "eq" ? "A: Bypass" : (root.abxMode === "crossfeed" ? "A: OFF" : "A: Unitaria")],
                            ["B", root.abxMode === "eq" ? "B: EQ ON" : (root.abxMode === "crossfeed" ? "B: Bauer" : "B: RG Track")],
                            ["X", "Escuchar X (?)"]
                        ]
                        Rectangle {
                            Layout.fillWidth: true; height: 34; radius: 4
                            color: root.abxSlot === modelData[0] ? KairoTheme.accent : KairoTheme.surfaceElev
                            border.color: root.abxSlot === modelData[0] ? KairoTheme.accent : KairoTheme.borderSubtle
                            Text { anchors.centerIn: parent; text: modelData[1]; color: root.abxSlot === modelData[0] ? KairoTheme.accentOnFill : KairoTheme.textPrimary; font.pixelSize: 12; font.bold: true }
                            MouseArea {
                                anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.abxSlot = modelData[0]
                                    root.abxApply(modelData[0] === "B" ? true : (modelData[0] === "A" ? false : root.abxXIsB))
                                }
                            }
                        }
                    }
                }
                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    Repeater {
                        model: [[false, "Creo que X es A"], [true, "Creo que X es B"]]
                        Rectangle {
                            Layout.fillWidth: true; height: 34; radius: 4
                            color: "#22252f"; border.color: "#363b48"
                            Text { anchors.centerIn: parent; text: modelData[1]; color: "#f1efea"; font.pixelSize: 12; font.bold: true }
                            MouseArea {
                                anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    var ok = (modelData[0] === root.abxXIsB)
                                    root.abxTrials++
                                    if (ok) root.abxCorrect++
                                    root.abxLastResult = "Ronda " + root.abxTrials + ": " + (ok ? "¡Correcto!" : "Fallaste") + " (X era " + (root.abxXIsB ? "B" : "A") + ")"
                                    root.abxXIsB = Math.random() >= 0.5
                                    root.abxSlot = "X"
                                    root.abxApply(root.abxXIsB)
                                }
                            }
                        }
                    }
                }
                Rectangle {
                    Layout.fillWidth: true; implicitHeight: arCol.implicitHeight + 20; radius: 4; color: "#121318"; border.color: "#262930"
                    ColumnLayout {
                        id: arCol; anchors.fill: parent; anchors.margins: 10; spacing: 4
                        RowLayout {
                            Layout.fillWidth: true
                            Text { text: "Aciertos: " + root.abxCorrect + " / " + root.abxTrials + " (" + parent.parent.parent.pct + "%)"; color: "#f1efea"; font.pixelSize: 13; font.bold: true; Layout.fillWidth: true }
                            Text {
                                text: root.abxTrials >= 5 ? ("p=" + parent.parent.parent.pval.toFixed(3) + (parent.parent.parent.pval < 0.05 ? " (Significativo)" : " (No concluyente)")) : "Mínimo 5 rondas para p-value"
                                color: (root.abxTrials >= 5 && parent.parent.parent.pval < 0.05) ? "#38c976" : "#8e929e"
                                font.pixelSize: 11
                            }
                        }
                        Text { visible: root.abxLastResult.length > 0; text: root.abxLastResult; color: "#9699a2"; font.pixelSize: 12 }
                    }
                }
                RowLayout {
                    Layout.fillWidth: true
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        height: 32; radius: 4; color: "#22252f"; border.color: "#363b48"; implicitWidth: 150
                        Text { anchors.centerIn: parent; text: "Cerrar y restaurar"; color: "#f1efea"; font.pixelSize: 12 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.closeAbx() }
                    }
                }
            }

            // 6. 4-Step Onboarding Tutorial modal
            ColumnLayout {
                visible: root.modalType === "onboarding"
                Layout.fillWidth: true; spacing: 12
                readonly property var steps: [
                    { tag: "PASO 1 / 4 · MOTOR DE AUDIO", title: "Audio Bit-Perfect, DSD y EQ 64-bit", desc: "Usa WASAPI Exclusive o ASIO Native para saltar el mezclador de Windows y enviar PCM o DSD puro a tu DAC. También tienes EQ paramétrico de 64 bits, AutoEQ y Crossfeed." },
                    { tag: "PASO 2 / 4 · TU BIBLIOTECA", title: "Carpetas locales, NAS y Personalización", desc: "Agrega tus carpetas de música o conecta Navidrome/Subsonic/WebDAV en Repositorios. En DAC & EQ puedes activar bandas Obi vintage y elegir letras Dinámicas o Básicas." },
                    { tag: "PASO 3 / 4 · KAIRO CONNECT LAN", title: "PC ↔ Android con PIN de confianza", desc: "Controla tu música entre celular y PC, transfiere la pista en el segundo exacto (Handoff) y sincroniza tu biblioteca por Wi-Fi local." },
                    { tag: "PASO 4 / 4 · ESCUCHA SIN FRICCIÓN", title: "Letras, Sleep Timer y Mini-Reproductor", desc: "Disfruta letras sincronizadas (LRCLIB), temporizador de apagado, rebobinado inteligente, atajos globales y modo compacto Ctrl+M." }
                ]
                readonly property var cur: steps[Math.max(0, Math.min(3, root.obStep))]
                RowLayout {
                    Layout.fillWidth: true
                    Text { text: parent.parent.cur.tag; color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true; Layout.fillWidth: true }
                    Rectangle {
                        height: 24; radius: 3; color: "#22252f"; border.color: "#303542"; implicitWidth: 64
                        Text { anchors.centerIn: parent; text: "Saltar"; color: "#c7cad2"; font.pixelSize: 11 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.modalType = "" }
                    }
                }
                Text { text: parent.cur.title; color: KairoTheme.textPrimary; font.family: KairoTheme.displayFont; font.pixelSize: Math.round(18 * KairoTheme.displayScale); font.bold: true }
                Text { text: parent.cur.desc; color: "#9c9fa8"; font.pixelSize: 13; wrapMode: Text.WordWrap; Layout.fillWidth: true; lineHeight: 1.35 }
                RowLayout {
                    Layout.fillWidth: true
                    Row { spacing: 6
                        Repeater {
                            model: 4
                            Rectangle { width: index === root.obStep ? 18 : 6; height: 6; radius: 3; color: index === root.obStep ? KairoTheme.accent : KairoTheme.borderStrong }
                        }
                    }
                    Item { Layout.fillWidth: true }
                    Rectangle {
                        visible: root.obStep > 0
                        height: 32; radius: 4; color: "#22252f"; border.color: "#303542"; implicitWidth: 74
                        Text { anchors.centerIn: parent; text: "Atrás"; color: "#f1efea"; font.pixelSize: 12 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.obStep-- }
                    }
                    Rectangle {
                        height: 32; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 96
                        Text { anchors.centerIn: parent; text: root.obStep === 3 ? "Empezar" : "Siguiente"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { if (root.obStep < 3) root.obStep++; else root.modalType = "" } }
                    }
                }
            }
        }
    }
}
