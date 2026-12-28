import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Item {
    id: root
    objectName: "dacEqView"
    signal openAutoEqTxtRequested()
    signal openAbxRequested()
    signal openTutorialRequested()

    readonly property bool isEqMode: kairo.activeView === "eq"
    property int selectedBand: 0
    property int dragBand: -1
    property var autoEqResults: []
    property bool autoEqLoading: false

    Connections {
        target: kairo
        function onAutoEqResultsReady(list) {
            root.autoEqLoading = false
            root.autoEqResults = list
        }
        function onEqChanged() {
            eqCanvas.requestPaint()
        }
    }

    component OptionBtn: Rectangle {
        property string label: ""
        property string iconName: ""
        property bool active: false
        signal clicked()
        height: 32; radius: KairoTheme.is_studio ? KairoTheme.control_radius : 16
        color: active ? KairoTheme.accent : (obMa.containsMouse ? KairoTheme.surface_container_high : KairoTheme.surface_container)
        border.color: active ? KairoTheme.accent : KairoTheme.borderSubtle
        border.width: (!KairoTheme.tonal_containment && !active) ? 1 : 0
        implicitWidth: Math.max(46, obRow.implicitWidth + 22)
        Row {
            id: obRow; anchors.centerIn: parent; spacing: 6
            KairoIcon {
                visible: parent.parent.iconName.length > 0
                name: parent.parent.iconName; size: 14
                filled: parent.parent.active
                color: parent.parent.active ? KairoTheme.text_on_accent : KairoTheme.textSecondary
                anchors.verticalCenter: parent.verticalCenter
            }
            Text {
                text: parent.parent.label
                color: parent.parent.active ? KairoTheme.text_on_accent : KairoTheme.textSecondary
                font.family: KairoTheme.uiFont; font.pixelSize: 11; font.bold: parent.parent.active
                anchors.verticalCenter: parent.verticalCenter
            }
        }
        MouseArea { id: obMa; anchors.fill: parent; hoverEnabled: true; cursorShape: Qt.PointingHandCursor; onClicked: parent.clicked() }
    }

    component MatteSlider: Slider {
        id: ds
        implicitHeight: 22
        background: Rectangle {
            x: ds.leftPadding; y: ds.topPadding + ds.availableHeight / 2 - height / 2
            width: ds.availableWidth; height: 3; radius: 1.5; color: KairoTheme.borderSubtle
            Rectangle {
                width: ds.visualPosition * parent.width; height: parent.height; radius: 1.5
                color: ds.enabled ? KairoTheme.accent : KairoTheme.textMuted
            }
        }
        handle: Rectangle {
            x: ds.leftPadding + ds.visualPosition * (ds.availableWidth - width)
            y: ds.topPadding + ds.availableHeight / 2 - height / 2
            width: 12; height: 18; radius: 2
            color: ds.pressed ? KairoTheme.accent : KairoTheme.textPrimary
            border.color: ds.enabled ? KairoTheme.accent : KairoTheme.textMuted; border.width: 1.5
            Rectangle { anchors.centerIn: parent; width: 2; height: 8; color: KairoTheme.bg }
        }
    }

    // Frequency <-> X helpers for interactive 64-bit EQ curve
    function freqToX(f, w) {
        var pad = 28
        var minL = Math.log(20) / Math.LN10
        var maxL = Math.log(20000) / Math.LN10
        return pad + ((Math.log(Math.max(20, Math.min(20000, f))) / Math.LN10 - minL) / (maxL - minL)) * (w - pad * 2)
    }
    function xToFreq(x, w) {
        var pad = 28
        var t = Math.max(0, Math.min(1, (x - pad) / Math.max(1, w - pad * 2)))
        var minL = Math.log(20) / Math.LN10
        var maxL = Math.log(20000) / Math.LN10
        return Math.pow(10, minL + t * (maxL - minL))
    }
    function dbToY(db, h) {
        var pad = 16
        return pad + ((15.0 - Math.max(-15.0, Math.min(15.0, db))) / 30.0) * (h - pad * 2)
    }
    function yToDb(y, h) {
        var pad = 16
        return 15.0 - Math.max(0, Math.min(1, (y - pad) / Math.max(1, h - pad * 2))) * 30.0
    }

    ScrollView {
        id: dacScroll
        anchors.fill: parent
        clip: true
        contentWidth: availableWidth
        SmoothWheel { flickable: dacScroll.contentItem }

        ColumnLayout {
            id: mainCol
            width: parent.width - 48
            x: 24; y: 20
            spacing: 14

            // Modular header with DAC & Salida | Ecualizador 64-bit switcher
            RowLayout {
                Layout.fillWidth: true; spacing: 12
                Text {
                    text: root.isEqMode ? KairoTheme.tr("eq") + " 64-bit" : KairoTheme.tr("dac")
                    color: KairoTheme.textPrimary
                    font.family: KairoTheme.displayFont
                    font.pixelSize: Math.round(24 * KairoTheme.displayScale)
                    font.bold: true
                }
                Item { Layout.fillWidth: true }
                KairoSurface {
                    height: 40; customRadius: KairoTheme.is_studio ? KairoTheme.control_radius : 20; baseColor: KairoTheme.surface_container
                    implicitWidth: modeRow.implicitWidth + 8
                    Row {
                        id: modeRow; anchors.centerIn: parent; spacing: 4
                        OptionBtn { iconName: "headphones"; label: KairoTheme.tr("dac"); active: !root.isEqMode; onClicked: kairo.setFilter("dac", "") }
                        OptionBtn { iconName: "sliders"; label: KairoTheme.tr("eq") + " 64-bit"; active: root.isEqMode; onClicked: kairo.setFilter("eq", "") }
                    }
                }
            }

            // ── VIEW 1: DAC & OUTPUT ──
            ColumnLayout {
                visible: !root.isEqMode
                Layout.fillWidth: true; spacing: 12

                // Output Mode Card
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: outCol.implicitHeight + 28; baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: outCol; anchors.fill: parent; anchors.margins: 14; spacing: 10
                        RowLayout {
                            Layout.fillWidth: true
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 2
                                Text { text: kairo.dacName; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 15; font.bold: true }
                                Text {
                                    text: kairo.modeTagText + " · " + (kairo.outputRateHz > 0 ? (kairo.outputRateHz / 1000).toFixed(1) + " kHz / " + kairo.outputBits + "-bit" : "Auto") + " · Underruns: " + kairo.underruns
                                    color: kairo.isBitPerfect ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary
                                    font.family: KairoTheme.monoFont; font.pixelSize: 11
                                }
                            }
                            Item { Layout.fillWidth: true }
                            OptionBtn { iconName: "refresh"; label: KairoTheme.tr("refresh"); onClicked: kairo.refreshDevices() }
                            OptionBtn { iconName: "bookmarkAdd"; label: KairoTheme.tr("save_profile"); active: true; onClicked: kairo.saveGearProfile() }
                        }

                        RowLayout {
                            spacing: 8
                            OptionBtn { iconName: "verified"; label: "WASAPI Exclusive"; active: kairo.selectedOutputMode === 0; onClicked: kairo.setOutput(kairo.selectedDeviceId, 0) }
                            OptionBtn { iconName: "speaker"; label: "WASAPI Shared"; active: kairo.selectedOutputMode === 1; onClicked: kairo.setOutput(kairo.selectedDeviceId, 1) }
                            OptionBtn { iconName: "bolt"; label: "ASIO Native"; active: kairo.selectedOutputMode === 2; onClicked: kairo.setOutput(kairo.selectedDeviceId, 2) }
                        }
                    }
                }

                // Devices list
                Text { text: "DISPOSITIVOS DE AUDIO DETECTADOS"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                Repeater {
                    model: kairo.devices
                    KairoSurface {
                        Layout.fillWidth: true; height: 54
                        baseColor: model.isSelected ? KairoTheme.surfaceElev : KairoTheme.surface
                        customBorder: model.isSelected ? KairoTheme.accentBitPerfect : KairoTheme.borderSubtle
                        RowLayout {
                            anchors.fill: parent; anchors.leftMargin: 14; anchors.rightMargin: 12; spacing: 10
                            Rectangle { width: 8; height: 8; radius: 4; color: model.isSelected ? KairoTheme.accentBitPerfect : KairoTheme.textMuted }
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: model.name; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: model.isSelected; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: model.backend + " · max " + model.maxRateKhz + " kHz" + (model.supportsDsd ? " · DSD" : ""); color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10 }
                            }
                            Text { visible: model.isSelected; text: "ACTIVO"; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                        }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setOutput(model.deviceId, kairo.selectedOutputMode) }
                    }
                }

                // DSP Pipeline options
                Text { text: "RUTA DE SEÑAL & DSP"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: dspCol.implicitHeight + 28; baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: dspCol; anchors.fill: parent; anchors.margins: 14; spacing: 10
                        RowLayout {
                            spacing: 8
                            OptionBtn { iconName: "allInclusive"; label: kairo.gaplessEnabled ? "Gapless: ON" : "Gapless: OFF"; active: kairo.gaplessEnabled; onClicked: kairo.setGapless(!kairo.gaplessEnabled) }
                            OptionBtn { iconName: "graphicEq"; label: kairo.dsdPcmForced ? "DSD→PCM: ON" : "DSD Nativo / DoP"; active: !kairo.dsdPcmForced; onClicked: kairo.setDsdPcmForced(!kairo.dsdPcmForced) }
                            OptionBtn { iconName: "replay"; label: kairo.smartRewindEnabled ? "Smart Rewind: ON" : "Smart Rewind: OFF"; active: kairo.smartRewindEnabled; onClicked: kairo.setSmartRewind(!kairo.smartRewindEnabled) }
                            OptionBtn { iconName: "science"; label: "Test ABX doble ciego"; onClicked: root.openAbxRequested() }
                        }
                        RowLayout {
                            spacing: 8
                            Text { text: "ReplayGain:"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 96 }
                            Repeater { model: ["OFF", "TRACK", "ALBUM"]; OptionBtn { label: modelData; active: kairo.replayGainMode === modelData; onClicked: kairo.setReplayGain(modelData) } }
                        }
                        RowLayout {
                            spacing: 8
                            Text { text: "Crossfeed:"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 96 }
                            Repeater { model: ["OFF", "SOFT", "BAUER", "MEIER"]; OptionBtn { label: modelData; active: kairo.crossfeedMode === modelData; onClicked: kairo.setCrossfeed(modelData) } }
                        }
                        RowLayout {
                            spacing: 8
                            Text { text: "Resample:"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 96 }
                            Repeater { model: ["NATIVE", "X2", "X4", "96000", "192000"]; OptionBtn { label: modelData; active: kairo.resampleMode === modelData; onClicked: kairo.setResample(modelData) } }
                        }
                        RowLayout {
                            spacing: 8
                            Text { text: "PCM→DSD:"; color: KairoTheme.textSecondary; font.pixelSize: 12; Layout.preferredWidth: 96 }
                            Repeater { model: ["OFF", "DSD64", "DSD128", "DSD256"]; OptionBtn { label: modelData; active: kairo.pcmToDsdMode === modelData; onClicked: kairo.setPcmToDsd(modelData) } }
                        }
                    }
                }
            }

            // ── VIEW 2: INTERACTIVE 64-BIT PARAMETRIC EQ ──
            ColumnLayout {
                visible: root.isEqMode
                Layout.fillWidth: true; spacing: 12

                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: eqCard.implicitHeight + 28; baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: eqCard; anchors.fill: parent; anchors.margins: 14; spacing: 12

                        RowLayout {
                            Layout.fillWidth: true; spacing: 8
                            OptionBtn { iconName: "tune"; label: kairo.eqEnabled ? "EQ 64-BIT: ACTIVO" : "EQ 64-BIT: BYPASS"; active: kairo.eqEnabled; onClicked: kairo.setEqEnabled(!kairo.eqEnabled) }
                            OptionBtn { iconName: "autoFix"; label: "Auto-Headroom"; onClicked: kairo.autoHeadroomEq() }
                            OptionBtn { iconName: "uploadFile"; label: "Importar .txt"; onClicked: kairo.importEqFile() }
                            OptionBtn { iconName: "paste"; label: "Pegar AutoEQ"; onClicked: root.openAutoEqTxtRequested() }
                            OptionBtn { iconName: "download"; label: "Exportar"; onClicked: kairo.exportEqFile() }
                            Item { Layout.fillWidth: true }
                            OptionBtn { iconName: "science"; label: "Test ABX"; onClicked: root.openAbxRequested() }
                        }

                        // Preset chips
                        Flow {
                            Layout.fillWidth: true; spacing: 6
                            Repeater {
                                model: kairo.eqPresetNames()
                                OptionBtn { label: modelData; active: kairo.eqPresetName === modelData; onClicked: kairo.applyEqPreset(modelData) }
                            }
                        }

                        // Interactive Draggable Parametric EQ Curve (drag nodes + mouse wheel for Q!)
                        Rectangle {
                            Layout.fillWidth: true; height: 220; radius: 4
                            color: KairoTheme.bg; border.color: KairoTheme.borderSubtle; border.width: 1; clip: true
                            Canvas {
                                id: eqCanvas
                                anchors.fill: parent
                                onWidthChanged: requestPaint()
                                onPaint: {
                                    var ctx = getContext("2d")
                                    ctx.reset()
                                    var w = width; var h = height
                                    // Grid
                                    ctx.strokeStyle = "#1f232c"; ctx.lineWidth = 1
                                    var freqs = [31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]
                                    ctx.font = "9px 'JetBrains Mono'"
                                    ctx.fillStyle = "#767b87"
                                    for (var i = 0; i < freqs.length; i++) {
                                        var gx = root.freqToX(freqs[i], w)
                                        ctx.beginPath(); ctx.moveTo(gx, 8); ctx.lineTo(gx, h - 18); ctx.stroke()
                                        ctx.fillText(freqs[i] >= 1000 ? (freqs[i] / 1000) + "k" : String(freqs[i]), gx - 8, h - 5)
                                    }
                                    var dbs = [-12, -6, 0, 6, 12]
                                    for (var j = 0; j < dbs.length; j++) {
                                        var gy = root.dbToY(dbs[j], h)
                                        ctx.strokeStyle = dbs[j] === 0 ? "#383e4d" : "#1f232c"
                                        ctx.beginPath(); ctx.moveTo(28, gy); ctx.lineTo(w - 28, gy); ctx.stroke()
                                        ctx.fillText((dbs[j] > 0 ? "+" : "") + dbs[j], 4, gy + 3)
                                    }

                                    // Response curve with subtle gradient fill
                                    var accStr = kairo.eqEnabled ? KairoTheme.accent.toString() : KairoTheme.textMuted.toString()
                                    var zeroY = root.dbToY(0, h)
                                    ctx.beginPath()
                                    ctx.moveTo(28, zeroY)
                                    for (var x = 28; x <= w - 28; x += 3) {
                                        var f = root.xToFreq(x, w)
                                        var db = kairo.eqResponseAt(f)
                                        ctx.lineTo(x, root.dbToY(db, h))
                                    }
                                    ctx.lineTo(w - 28, zeroY)
                                    ctx.closePath()
                                    ctx.globalAlpha = kairo.eqEnabled ? 0.16 : 0.06
                                    ctx.fillStyle = accStr
                                    ctx.fill()
                                    ctx.globalAlpha = 1.0

                                    ctx.strokeStyle = accStr; ctx.lineWidth = 2.4
                                    ctx.beginPath()
                                    for (var x2 = 28; x2 <= w - 28; x2 += 3) {
                                        var f2 = root.xToFreq(x2, w)
                                        var db2 = kairo.eqResponseAt(f2)
                                        var y2 = root.dbToY(db2, h)
                                        if (x2 === 28) ctx.moveTo(x2, y2); else ctx.lineTo(x2, y2)
                                    }
                                    ctx.stroke()

                                    // Draggable band nodes
                                    var bands = kairo.eqBands || []
                                    for (var b = 0; b < bands.length; b++) {
                                        var bd = bands[b]
                                        var bx = root.freqToX(bd.freqHz, w)
                                        var by = root.dbToY(bd.gainDb, h)
                                        var sel = (b === root.selectedBand)
                                        ctx.beginPath()
                                        ctx.arc(bx, by, sel ? 7.5 : 5.5, 0, Math.PI * 2)
                                        ctx.fillStyle = sel ? KairoTheme.accent.toString() : (bd.enabled ? "#f1efea" : "#4a4e5a")
                                        ctx.fill()
                                        ctx.strokeStyle = "#0d0e11"; ctx.lineWidth = 1.8; ctx.stroke()
                                    }

                                    // Live drag coordinate tooltip
                                    if (root.dragBand >= 0 && bands[root.dragBand]) {
                                        var dbd = bands[root.dragBand]
                                        var tx = Math.min(w - 138, Math.max(32, root.freqToX(dbd.freqHz, w) + 12))
                                        var ty = Math.max(20, root.dbToY(dbd.gainDb, h) - 24)
                                        var lbl = (dbd.freqHz >= 1000 ? (dbd.freqHz / 1000).toFixed(2) + " kHz" : Math.round(dbd.freqHz) + " Hz")
                                                  + " · " + (dbd.gainDb >= 0 ? "+" : "") + Number(dbd.gainDb).toFixed(1) + " dB · Q " + Number(dbd.q).toFixed(2)
                                        ctx.fillStyle = "#e614161b"
                                        ctx.fillRect(tx, ty, 134, 19)
                                        ctx.strokeStyle = KairoTheme.accent.toString()
                                        ctx.lineWidth = 1
                                        ctx.strokeRect(tx, ty, 134, 19)
                                        ctx.fillStyle = "#f1efea"
                                        ctx.font = "9px 'JetBrains Mono'"
                                        ctx.fillText(lbl, tx + 5, ty + 12)
                                    }
                                }
                            }
                            MouseArea {
                                anchors.fill: parent
                                cursorShape: Qt.CrossCursor
                                onPressed: (m) => {
                                    var bands = kairo.eqBands || []
                                    var best = -1; var bestD = 22
                                    for (var i = 0; i < bands.length; i++) {
                                        var dx = m.x - root.freqToX(bands[i].freqHz, width)
                                        var dy = m.y - root.dbToY(bands[i].gainDb, height)
                                        var d = Math.sqrt(dx * dx + dy * dy)
                                        if (d < bestD) { bestD = d; best = i }
                                    }
                                    if (best >= 0) { root.selectedBand = best; root.dragBand = best }
                                }
                                onPositionChanged: (m) => {
                                    if (root.dragBand < 0) return
                                    var bd = (kairo.eqBands || [])[root.dragBand]
                                    if (!bd) return
                                    var nf = Math.round(root.xToFreq(m.x, width))
                                    var ng = Math.round(root.yToDb(m.y, height) * 10) / 10
                                    kairo.setEqBand(root.dragBand, true, bd.type, nf, ng, bd.q)
                                }
                                onReleased: root.dragBand = -1
                            }
                            WheelHandler {
                                onWheel: (ev) => {
                                    var bd = (kairo.eqBands || [])[root.selectedBand]
                                    if (!bd) return
                                    var nq = Math.max(0.1, Math.min(12, bd.q + (ev.angleDelta.y > 0 ? 0.2 : -0.2)))
                                    kairo.setEqBand(root.selectedBand, bd.enabled, bd.type, bd.freqHz, bd.gainDb, nq)
                                }
                            }
                        }

                        // Preamp + Band selector + Custom matte faders (0 native blue browser sliders!)
                        RowLayout {
                            Layout.fillWidth: true; spacing: 10
                            Text { text: "PREAMP"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; Layout.preferredWidth: 56 }
                            MatteSlider { Layout.fillWidth: true; from: -18; to: 6; stepSize: 0.5; value: kairo.eqPreampDb; onMoved: kairo.setEqPreamp(value) }
                            Text { text: kairo.eqPreampDb.toFixed(1) + " dB"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 62; horizontalAlignment: Text.AlignRight }
                        }

                        Row {
                            spacing: 4
                            Repeater {
                                model: kairo.eqBands ? kairo.eqBands.length : 0
                                OptionBtn {
                                    label: "B" + (index + 1)
                                    active: root.selectedBand === index
                                    onClicked: { root.selectedBand = index; eqCanvas.requestPaint() }
                                }
                            }
                        }

                        ColumnLayout {
                            id: bandEd
                            readonly property var sb: (kairo.eqBands && kairo.eqBands[root.selectedBand]) ? kairo.eqBands[root.selectedBand] : ({ enabled:true, type:0, freqHz:1000, gainDb:0, q:1.41 })
                            Layout.fillWidth: true; spacing: 6
                            RowLayout {
                                Layout.fillWidth: true; spacing: 6
                                OptionBtn {
                                    label: bandEd.sb.enabled ? ("B" + (root.selectedBand + 1) + " ON") : ("B" + (root.selectedBand + 1) + " OFF")
                                    active: Boolean(bandEd.sb.enabled)
                                    onClicked: kairo.setEqBand(root.selectedBand, !bandEd.sb.enabled, bandEd.sb.type, bandEd.sb.freqHz, bandEd.sb.gainDb, bandEd.sb.q)
                                }
                                Repeater {
                                    model: [{ t: 0, l: "PK" }, { t: 1, l: "LSC" }, { t: 2, l: "HSC" }, { t: 3, l: "LPF" }, { t: 4, l: "HPF" }]
                                    OptionBtn {
                                        label: modelData.l
                                        active: Number(bandEd.sb.type) === modelData.t
                                        onClicked: kairo.setEqBand(root.selectedBand, bandEd.sb.enabled, modelData.t, bandEd.sb.freqHz, bandEd.sb.gainDb, bandEd.sb.q)
                                    }
                                }
                            }
                            RowLayout {
                                Layout.fillWidth: true; spacing: 10
                                Text { text: "FREQ"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; Layout.preferredWidth: 56 }
                                // True logarithmic 20 Hz .. 20 kHz slider (0..1 mapped to 20 * 1000^v)
                                MatteSlider {
                                    Layout.fillWidth: true; from: 0; to: 1
                                    value: Math.max(0, Math.min(1, Math.log(Math.max(20, Number(bandEd.sb.freqHz)) / 20.0) / Math.log(1000.0)))
                                    onMoved: kairo.setEqBand(root.selectedBand, bandEd.sb.enabled, bandEd.sb.type, Math.round(20.0 * Math.pow(1000.0, value)), bandEd.sb.gainDb, bandEd.sb.q)
                                }
                                Text { text: Number(bandEd.sb.freqHz) >= 1000 ? (Number(bandEd.sb.freqHz) / 1000).toFixed(2) + " kHz" : Math.round(Number(bandEd.sb.freqHz)) + " Hz"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 68; horizontalAlignment: Text.AlignRight }
                            }
                            RowLayout {
                                Layout.fillWidth: true; spacing: 10
                                Text { text: "GAIN"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; Layout.preferredWidth: 56 }
                                MatteSlider { Layout.fillWidth: true; from: -15; to: 15; stepSize: 0.1; value: bandEd.sb.gainDb; onMoved: kairo.setEqBand(root.selectedBand, bandEd.sb.enabled, bandEd.sb.type, bandEd.sb.freqHz, value, bandEd.sb.q) }
                                Text { text: Number(bandEd.sb.gainDb).toFixed(1) + " dB"; color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 62; horizontalAlignment: Text.AlignRight }
                            }
                            RowLayout {
                                Layout.fillWidth: true; spacing: 10
                                Text { text: "Q"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; Layout.preferredWidth: 56 }
                                MatteSlider { Layout.fillWidth: true; from: 0.1; to: 12; stepSize: 0.05; value: bandEd.sb.q; onMoved: kairo.setEqBand(root.selectedBand, bandEd.sb.enabled, bandEd.sb.type, bandEd.sb.freqHz, bandEd.sb.gainDb, value) }
                                Text { text: Number(bandEd.sb.q).toFixed(2); color: KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 11; Layout.preferredWidth: 62; horizontalAlignment: Text.AlignRight }
                            }
                        }
                    }
                }

                // Unified AutoEQ Finder (same AccentNowPlaying palette!)
                KairoSurface {
                    Layout.fillWidth: true; implicitHeight: aeqCol.implicitHeight + 28; baseColor: KairoTheme.surface
                    ColumnLayout {
                        id: aeqCol; anchors.fill: parent; anchors.margins: 14; spacing: 10
                        Text { text: "AUTOEQ · BUSCADOR DE AURICULARES / IEM"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                        RowLayout {
                            Layout.fillWidth: true; spacing: 8
                            TextField {
                                id: aeqIn; Layout.fillWidth: true
                                placeholderText: "Ej: HD 600, Chu II, Aria, XM5..."
                                color: KairoTheme.textPrimary
                                background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle }
                                onAccepted: { root.autoEqLoading = true; kairo.searchAutoEqAsync(text) }
                            }
                            OptionBtn { iconName: "search"; label: root.autoEqLoading ? "Buscando..." : KairoTheme.tr("search"); active: true; onClicked: { root.autoEqLoading = true; kairo.searchAutoEqAsync(aeqIn.text) } }
                        }
                        Repeater {
                            model: root.autoEqResults
                            Rectangle {
                                Layout.fillWidth: true; height: 44; radius: KairoTheme.control_radius; color: KairoTheme.surface_container_high
                                RowLayout {
                                    anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 8
                                    Text { text: modelData.name || ""; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; elide: Text.ElideRight; Layout.fillWidth: true }
                                    OptionBtn { iconName: "check"; label: KairoTheme.tr("apply"); active: true; onClicked: kairo.applyAutoEqAsync(modelData.id || "", modelData.rawUrl || "", modelData.name || "") }
                                }
                            }
                        }
                    }
                }
            }

            Item { height: 120; width: 1 }
        }
    }
}
