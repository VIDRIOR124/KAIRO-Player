import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Item {
    id: root
    property string activeTag: "trending"
    property string searchQuery: ""
    property bool showCustomDialog: false
    property real dialOffset: 0.0
    property bool loadedOnce: false
    readonly property int activeStationIdx: {
        var list = displayStations
        if (!list) return -1
        for (var i = 0; i < list.length; i++) {
            if (list[i].name === kairo.activeRadioName) return i
        }
        return -1
    }

    readonly property var tagOptions: [
        { k: "trending",   label: "Tendencias" },
        { k: "jazz",       label: "Jazz" },
        { k: "lofi",       label: "Lo-Fi" },
        { k: "classical",  label: "Clásica" },
        { k: "electronic", label: "Electrónica" },
        { k: "rock",       label: "Rock" },
        { k: "flac",       label: "FLAC" },
        { k: "favorites",  label: "Favoritas" }
    ]

    readonly property var displayStations: activeTag === "favorites" ? kairo.radioFavorites : kairo.radioStations

    onVisibleChanged: {
        if (visible && !loadedOnce) {
            loadedOnce = true
            kairo.fetchRadioStationsAsync("", "", "")
        }
    }

    function selectTag(k) {
        activeTag = k
        if (k === "favorites") return
        var tagArg = k === "trending" ? "" : k
        kairo.fetchRadioStationsAsync("", tagArg, searchQuery)
    }

    function tuneByDelta(delta) {
        var list = displayStations
        if (!list || list.length === 0) return
        var curIdx = -1
        for (var i = 0; i < list.length; i++) {
            if (list[i].name === kairo.activeRadioName) { curIdx = i; break }
        }
        var nextIdx = (curIdx + delta + list.length) % list.length
        dialOffset = Math.max(-1, Math.min(1, (nextIdx / Math.max(1, list.length - 1)) * 2 - 1))
        kairo.playRadioStation(list[nextIdx])
    }

    ColumnLayout {
        anchors.fill: parent
        anchors.margins: 24
        anchors.bottomMargin: 86
        spacing: 14

        // Header + Search + Add Custom URL
        RowLayout {
            Layout.fillWidth: true
            spacing: 10
            Text {
                text: KairoTheme.tr("radio")
                color: KairoTheme.textPrimary
                font.family: KairoTheme.displayFont
                font.pixelSize: Math.round(26 * KairoTheme.displayScale)
                font.bold: true
            }
            Rectangle {
                visible: kairo.isLiveRadio
                height: 22; radius: 3
                color: "#2a1212"; border.color: KairoTheme.accentError; border.width: 1
                implicitWidth: liveRow.implicitWidth + 14
                Row {
                    id: liveRow; anchors.centerIn: parent; spacing: 5
                    Rectangle { width: 6; height: 6; radius: 3; color: KairoTheme.accentErrorInk; anchors.verticalCenter: parent.verticalCenter }
                    Text { text: "LIVE"; color: KairoTheme.accentErrorInk; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                }
            }
            Item { Layout.fillWidth: true }
            KairoButton {
                variant: "tonal"
                iconName: "addCircle"
                label: "URL"
                buttonHeight: 34
                onClicked: root.showCustomDialog = true
            }
        }

        // Interactive Analog Radio Dial (drag or scroll wheel to tune stations; no fake MHz text!)
        KairoSurface {
            Layout.fillWidth: true
            Layout.preferredHeight: 112
            baseColor: KairoTheme.surface
            accentTint: KairoTheme.accent

            RowLayout {
                anchors.fill: parent
                anchors.margins: 16
                spacing: 16

                // Station art (anti-pixelated rounded container)
                Rectangle {
                    width: 78; height: 78; radius: Math.max(4, KairoTheme.artworkRadius)
                    color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; border.width: 1; clip: true
                    Image {
                        id: dialFavImg
                        anchors.fill: parent
                        source: kairo.netImageUrl(kairo.activeRadioFavicon)
                        fillMode: Image.PreserveAspectCrop
                        smooth: true; asynchronous: true
                        visible: kairo.activeRadioFavicon.length > 0 && status === Image.Ready
                    }
                    KairoIcon {
                        anchors.centerIn: parent
                        name: "radio"; size: 30; color: KairoTheme.accent
                        visible: dialFavImg.status !== Image.Ready
                    }
                }

                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 8
                    RowLayout {
                        Layout.fillWidth: true
                        spacing: 8
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 1
                            Text {
                                text: kairo.isLiveRadio ? kairo.activeRadioName : "Dial de Sintonía"
                                color: KairoTheme.textPrimary
                                font.family: KairoTheme.uiFont; font.pixelSize: 15; font.bold: true
                                elide: Text.ElideRight; Layout.fillWidth: true
                            }
                            Text {
                                text: kairo.isLiveRadio
                                    ? (kairo.activeRadioCountry + (kairo.activeRadioCodec.length > 0 ? " · " + kairo.activeRadioCodec.toUpperCase() + (kairo.activeRadioBitrate > 0 ? " " + kairo.activeRadioBitrate + "k" : "") : ""))
                                    : "Arrastra las líneas o gira la rueda para cambiar de estación"
                                color: KairoTheme.textSecondary
                                font.family: KairoTheme.uiFont; font.pixelSize: 12
                                elide: Text.ElideRight; Layout.fillWidth: true
                            }
                        }
                        // Live station index badge
                        Rectangle {
                            visible: root.activeStationIdx >= 0 && root.displayStations.length > 0
                            height: 20; radius: 3; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle
                            implicitWidth: siTx.implicitWidth + 12
                            Text {
                                id: siTx; anchors.centerIn: parent
                                text: (root.activeStationIdx + 1) + " / " + root.displayStations.length
                                color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
                            }
                        }
                        // Direct transport controls for radio
                        Rectangle {
                            width: 30; height: 30; radius: KairoTheme.controlRadius
                            color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle
                            KairoIcon { anchors.centerIn: parent; name: "prev"; size: 13; color: KairoTheme.textPrimary }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.tuneByDelta(-1) }
                        }
                        Rectangle {
                            width: 34; height: 34; radius: KairoTheme.controlRadius
                            color: KairoTheme.accent
                            KairoIcon { anchors.centerIn: parent; name: kairo.isPlaying && kairo.isLiveRadio ? "pause" : "play"; size: 15; color: KairoTheme.accentOnFill }
                            MouseArea {
                                anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    if (kairo.isLiveRadio) kairo.togglePlayPause()
                                    else root.tuneByDelta(1)
                                }
                            }
                        }
                        Rectangle {
                            width: 30; height: 30; radius: KairoTheme.controlRadius
                            color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle
                            KairoIcon { anchors.centerIn: parent; name: "next"; size: 13; color: KairoTheme.textPrimary }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.tuneByDelta(1) }
                        }
                    }

                    // Tactile analog ruler canvas
                    Item {
                        Layout.fillWidth: true
                        Layout.preferredHeight: 34
                        clip: true
                        Canvas {
                            id: dialCv
                            anchors.fill: parent
                            property real shift: root.dialOffset
                            Behavior on shift { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                            onShiftChanged: requestPaint()
                            onWidthChanged: requestPaint()
                            onPaint: {
                                var ctx = getContext("2d")
                                ctx.reset()
                                var w = width; var h = height
                                var mid = w * 0.5
                                var step = 12
                                var offsetPx = shift * 140
                                for (var x = (offsetPx % step); x < w; x += step) {
                                    var dist = Math.abs(x - mid) / Math.max(1, mid)
                                    var isMajor = (Math.round((x - offsetPx) / step) % 5 === 0)
                                    var lineH = isMajor ? h * 0.68 : h * 0.36
                                    ctx.globalAlpha = Math.max(0.14, 1.0 - dist * 0.85)
                                    ctx.fillStyle = isMajor ? KairoTheme.textSecondary.toString() : KairoTheme.textMuted.toString()
                                    ctx.fillRect(x, h - lineH, isMajor ? 2 : 1, lineH)
                                }
                                ctx.globalAlpha = 1.0
                                ctx.fillStyle = KairoTheme.accent.toString()
                                ctx.fillRect(mid - 1.5, 2, 3, h - 2)
                            }
                        }
                        WheelHandler {
                            onWheel: (ev) => {
                                root.dialOffset = Math.max(-1, Math.min(1, root.dialOffset + (ev.angleDelta.y > 0 ? 0.14 : -0.14)))
                                if (Math.abs(ev.angleDelta.y) >= 60) root.tuneByDelta(ev.angleDelta.y > 0 ? 1 : -1)
                            }
                        }
                        MouseArea {
                            anchors.fill: parent
                            property real lastX: 0
                            property real accum: 0
                            cursorShape: Qt.SizeHorCursor
                            onPressed: (m) => { lastX = m.x; accum = 0 }
                            onPositionChanged: (m) => {
                                if (!pressed) return
                                var dx = m.x - lastX; lastX = m.x; accum += dx
                                root.dialOffset = Math.max(-1, Math.min(1, root.dialOffset + dx / 180))
                                if (Math.abs(accum) > 48) {
                                    root.tuneByDelta(accum > 0 ? -1 : 1)
                                    accum = 0
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single-piece search + tags row
        RowLayout {
            Layout.fillWidth: true
            spacing: 10
            TextField {
                id: rSearch
                Layout.preferredWidth: 260
                placeholderText: "Buscar emisora o país..."
                placeholderTextColor: KairoTheme.textMuted
                color: KairoTheme.textPrimary
                font.family: KairoTheme.uiFont; font.pixelSize: 12
                onAccepted: { root.searchQuery = text; root.selectTag(root.activeTag) }
                background: Rectangle {
                    radius: Math.max(4, KairoTheme.controlRadius)
                    color: KairoTheme.bg; border.color: rSearch.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle
                }
            }
            Flickable {
                Layout.fillWidth: true; Layout.preferredHeight: 34; clip: true
                contentWidth: tagRow.implicitWidth; contentHeight: 34
                Row {
                    id: tagRow; spacing: 6; anchors.verticalCenter: parent.verticalCenter
                    Repeater {
                        model: root.tagOptions
                        Rectangle {
                            readonly property bool sel: root.activeTag === modelData.k
                            height: 30; radius: KairoTheme.cornerRadius <= 6 ? 4 : 15
                            color: sel ? KairoTheme.accent : KairoTheme.surfaceElev
                            border.color: sel ? KairoTheme.accent : KairoTheme.borderSubtle; border.width: 1
                            implicitWidth: tTx.implicitWidth + 20
                            Text {
                                id: tTx; anchors.centerIn: parent; text: modelData.label
                                color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary
                                font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: sel
                            }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.selectTag(modelData.k) }
                        }
                    }
                }
            }
        }

        // Loading skeletons OR Matte stations grid with 3px vertical accent strip
        GridView {
            id: radioGrid
            Layout.fillWidth: true
            Layout.fillHeight: true
            clip: true
            cacheBuffer: 280
            cellWidth: Math.max(240, Math.floor(width / Math.max(2, Math.floor(width / 260))))
            cellHeight: 82
            model: kairo.radioLoading ? 8 : root.displayStations.length
            SmoothWheel { flickable: radioGrid }

            delegate: Item {
                width: GridView.view.cellWidth
                height: GridView.view.cellHeight
                readonly property var st: kairo.radioLoading ? null : root.displayStations[index]
                readonly property bool isCur: st && kairo.isLiveRadio && kairo.activeRadioName === st.name

                KairoSurface {
                    anchors.fill: parent; anchors.margins: 4
                    baseColor: isCur ? KairoTheme.surfaceElev : KairoTheme.surface
                    customBorder: isCur ? KairoTheme.accent : KairoTheme.borderSubtle
                    customRadius: Math.max(4, Math.min(8, KairoTheme.cardRadius))

                    // 3px vertical identification strip (Neo-Hardware style, no saturated rainbow gradients)
                    Rectangle {
                        anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom
                        width: 3
                        color: isCur ? KairoTheme.accent : (st && st.codec && st.codec.toUpperCase() === "FLAC" ? KairoTheme.accentBitPerfect : KairoTheme.borderStrong)
                    }

                    RowLayout {
                        visible: !kairo.radioLoading && st !== null
                        anchors.fill: parent; anchors.leftMargin: 14; anchors.rightMargin: 10; spacing: 10
                        Rectangle {
                            width: 44; height: 44; radius: 4; color: KairoTheme.surfaceElev; clip: true
                            Image {
                                id: stFavImg
                                anchors.fill: parent
                                source: (st && st.favicon) ? kairo.netImageUrl(st.favicon) : ""
                                fillMode: Image.PreserveAspectCrop; asynchronous: true; smooth: true
                                visible: st && st.favicon && status === Image.Ready
                            }
                            KairoIcon { anchors.centerIn: parent; name: "radio"; size: 18; color: isCur ? KairoTheme.accent : KairoTheme.textMuted; visible: !st || !st.favicon || stFavImg.status !== Image.Ready }
                        }
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 2
                            Text {
                                text: st ? st.name : ""
                                color: isCur ? KairoTheme.accent : KairoTheme.textPrimary
                                font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true
                                elide: Text.ElideRight; Layout.fillWidth: true
                            }
                            Text {
                                text: st ? ((st.country || "Global") + (st.codec ? " · " + st.codec.toUpperCase() + (st.bitrate > 0 ? " " + st.bitrate + "k" : "") : "")) : ""
                                color: KairoTheme.textMuted
                                font.family: KairoTheme.monoFont; font.pixelSize: 10
                                elide: Text.ElideRight; Layout.fillWidth: true
                            }
                        }
                        Rectangle {
                            width: 28; height: 28; radius: 4; color: "transparent"
                            KairoIcon { anchors.centerIn: parent; name: (st && st.isFavorite) ? "heartFilled" : "heart"; size: 14; color: (st && st.isFavorite) ? KairoTheme.accent : KairoTheme.textMuted }
                            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: if (st) kairo.toggleRadioFavorite(st) }
                        }
                    }

                    // Skeleton placeholder while loading
                    RowLayout {
                        visible: kairo.radioLoading
                        anchors.fill: parent; anchors.margins: 14; spacing: 10
                        Rectangle { width: 44; height: 44; radius: 4; color: KairoTheme.surfaceElev }
                        ColumnLayout {
                            Layout.fillWidth: true; spacing: 6
                            Rectangle { Layout.fillWidth: true; height: 12; radius: 3; color: KairoTheme.surfaceElev }
                            Rectangle { Layout.preferredWidth: 110; height: 9; radius: 3; color: KairoTheme.surfaceElev }
                        }
                    }

                    MouseArea {
                        anchors.fill: parent; anchors.rightMargin: 42; z: -1
                        cursorShape: Qt.PointingHandCursor
                        onClicked: if (st) kairo.playRadioStation(st)
                    }
                }
            }
        }
    }

    // Add custom stream URL modal
    Rectangle {
        anchors.fill: parent; visible: root.showCustomDialog; color: "#aa000000"; z: 50
        KairoSurface {
            anchors.centerIn: parent; width: 400; implicitHeight: dlgCol.implicitHeight + 32
            baseColor: KairoTheme.surfaceElev
            ColumnLayout {
                id: dlgCol; anchors.fill: parent; anchors.margins: 16; spacing: 10
                Text { text: "Añadir emisora personalizada"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 15; font.bold: true }
                TextField { id: customName; Layout.fillWidth: true; placeholderText: "Nombre de la estación"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                TextField { id: customUrl; Layout.fillWidth: true; placeholderText: "https://.../stream.flac o .m3u8"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                RowLayout {
                    Layout.alignment: Qt.AlignRight; spacing: 8
                    Rectangle {
                        height: 32; radius: 4; color: KairoTheme.surface; border.color: KairoTheme.borderSubtle; implicitWidth: 84
                        Text { anchors.centerIn: parent; text: "Cancelar"; color: KairoTheme.textSecondary; font.pixelSize: 12 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.showCustomDialog = false }
                    }
                    Rectangle {
                        height: 32; radius: 4; color: KairoTheme.accent; implicitWidth: 96
                        Text { anchors.centerIn: parent; text: "Guardar"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                        MouseArea {
                            anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                kairo.addCustomRadioStation(customName.text, customUrl.text)
                                customName.text = ""; customUrl.text = ""; root.showCustomDialog = false
                            }
                        }
                    }
                }
            }
        }
    }
}
