import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

ScrollView {
    id: root
    clip: true
    contentWidth: availableWidth

    SmoothWheel { flickable: root.contentItem }

    property string pairPeerId: ""
    property string pairPeerName: ""

    Connections {
        target: kairo
        function onPairingRequired(deviceId, deviceName) {
            root.pairPeerId = deviceId
            root.pairPeerName = deviceName
        }
    }

    Timer {
        id: remoteSearchDebounce
        interval: 280
        onTriggered: if (kairo.browsedPeerId.length > 0) kairo.browsePeerLibrary(kairo.browsedPeerId, remoteSearchInput.text)
    }

    ColumnLayout {
        width: root.availableWidth - 48
        x: 24; y: 18
        spacing: 14

        Text { text: "Dispositivos (KAIRO Connect)"; color: KairoTheme.textPrimary; font.family: KairoTheme.displayFont; font.pixelSize: Math.round(24 * KairoTheme.displayScale); font.bold: true }
        Text {
            text: "Control bidireccional Android ↔ PC en tu Wi-Fi. Esta PC escucha en " + kairo.localIp + ":47821"
            color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 12
        }

        // Local PC card
        KairoSurface {
            Layout.fillWidth: true
            height: 62
            baseColor: !kairo.controllingRemote ? "#15261c" : KairoTheme.surface
            customBorder: !kairo.controllingRemote ? KairoTheme.accentBitPerfect : KairoTheme.borderSubtle
            RowLayout {
                anchors.fill: parent; anchors.margins: 14; spacing: 12; z: 4
                KairoIcon { name: "devices"; size: 20; color: !kairo.controllingRemote ? KairoTheme.accentBitPerfect : KairoTheme.textMuted }
                ColumnLayout {
                    Layout.fillWidth: true; spacing: 2
                    Text { text: kairo.localDeviceName + " (Esta PC)"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                    Text { text: "Reproducción local WASAPI / ASIO"; color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                }
                Rectangle {
                    height: 22; radius: 3
                    color: !kairo.controllingRemote ? "#162d20" : KairoTheme.surfaceElev
                    border.color: !kairo.controllingRemote ? KairoTheme.accentBitPerfect : KairoTheme.borderStrong
                    implicitWidth: locTxt.implicitWidth + 14
                    Text { id: locTxt; anchors.centerIn: parent; text: !kairo.controllingRemote ? "ACTIVO" : "USAR PC"; color: !kairo.controllingRemote ? KairoTheme.accentBitPerfect : KairoTheme.textPrimary; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                }
            }
            MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.selectLocalDevice() }
        }

        // PIN pairing card with REAL ISO/IEC 18004 QR Code!
        KairoSurface {
            Layout.fillWidth: true
            implicitHeight: pinCol.implicitHeight + 28
            baseColor: KairoTheme.surface
            ColumnLayout {
                id: pinCol; anchors.fill: parent; anchors.margins: 14; spacing: 10; z: 4
                RowLayout {
                    Layout.fillWidth: true; spacing: 12
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text { text: "PIN de emparejamiento LAN"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                        Text { text: "Solo se pide la primera vez; después el dispositivo queda guardado"; color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                    }
                    Rectangle {
                        height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.bg; border.color: KairoTheme.borderStrong
                        implicitWidth: pinVal.implicitWidth + 24
                        Text { id: pinVal; anchors.centerIn: parent; text: kairo.connectPin.length > 0 ? kairo.connectPin : "------"; color: KairoTheme.accent; font.family: KairoTheme.monoFont; font.pixelSize: 16; font.bold: true; font.letterSpacing: 3 }
                    }
                    Rectangle {
                        height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderStrong
                        implicitWidth: npTxt.implicitWidth + 18
                        Text { id: npTxt; anchors.centerIn: parent; text: "Nuevo PIN"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.regeneratePin() }
                    }
                    Rectangle {
                        width: 84; height: 84; radius: 6; color: "#f5f4f0"; border.color: KairoTheme.borderStrong; border.width: 1
                        KairoQrCode {
                            anchors.fill: parent; anchors.margins: 3
                            payload: "kairo://pair?ip=" + kairo.localIp + "&port=47821&pin=" + kairo.connectPin + "&name=" + encodeURIComponent(kairo.localDeviceName)
                        }
                    }
                }

                Repeater {
                    model: kairo.trustedDevices
                    Rectangle {
                        Layout.fillWidth: true; height: 36; radius: 4; color: KairoTheme.surfaceElev
                        RowLayout {
                            anchors.fill: parent; anchors.leftMargin: 10; anchors.rightMargin: 8
                            Text { text: modelData.deviceName; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 12; Layout.fillWidth: true }
                            Rectangle {
                                height: 24; radius: 3; color: "#2a2020"; border.color: "#523232"
                                implicitWidth: rvTxt.implicitWidth + 14
                                Text { id: rvTxt; anchors.centerIn: parent; text: "Olvidar"; color: KairoTheme.accentErrorInk; font.family: KairoTheme.uiFont; font.pixelSize: 11 }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.revokeTrustedDevice(modelData.deviceId) }
                            }
                        }
                    }
                }
            }
        }

        // Inline PIN pair prompt
        Rectangle {
            visible: root.pairPeerId.length > 0
            Layout.fillWidth: true
            implicitHeight: ppCol.implicitHeight + 24
            radius: 5; color: KairoTheme.surfaceElev; border.color: KairoTheme.accent
            ColumnLayout {
                id: ppCol; anchors.fill: parent; anchors.margins: 12; spacing: 8
                Text { text: "Emparejar " + root.pairPeerName; color: "#f1efea"; font.pixelSize: 13; font.bold: true }
                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    TextField {
                        id: pinInput; Layout.fillWidth: true
                        placeholderText: "PIN de 6 dígitos..."
                        color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#363a45" }
                    }
                    Rectangle {
                        height: 32; radius: KairoTheme.controlRadius; color: KairoTheme.accent
                        implicitWidth: 96
                        Text { anchors.centerIn: parent; text: "Emparejar"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { kairo.pairPeerWithPin(root.pairPeerId, pinInput.text); root.pairPeerId = ""; pinInput.text = "" } }
                    }
                    Rectangle {
                        height: 32; radius: 4; color: "#22252f"
                        implicitWidth: 80
                        Text { anchors.centerIn: parent; text: "Cancelar"; color: "#c7cad2"; font.pixelSize: 12 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.pairPeerId = "" }
                    }
                }
            }
        }

        // Handoff & Sync
        Rectangle {
            visible: kairo.peers.length > 0 || kairo.controllingRemote
            Layout.fillWidth: true
            height: 60; radius: 5; color: "#17191f"; border.color: "#262930"
            RowLayout {
                anchors.fill: parent; anchors.margins: 14; spacing: 8
                ColumnLayout {
                    Layout.fillWidth: true; spacing: 2
                    Text { text: "Handoff & Sincronización Wi-Fi"; color: "#f1efea"; font.pixelSize: 13; font.bold: true }
                    Text { text: "Transfiere pista + segundo exacto o sincroniza Favoritos y Playlists"; color: "#8e929e"; font.pixelSize: 11 }
                }
                Rectangle {
                    height: 32; radius: KairoTheme.controlRadius; color: KairoTheme.accent
                    implicitWidth: hfTxt.implicitWidth + 18
                    Text { id: hfTxt; anchors.centerIn: parent; text: kairo.controllingRemote ? "Continuar en PC" : "Pasar al dispositivo"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.controllingRemote ? kairo.handoffPull() : kairo.handoffPush() }
                }
                Rectangle {
                    height: 32; radius: 4; color: "#22252f"; border.color: "#303542"
                    implicitWidth: syTxt.implicitWidth + 18
                    Text { id: syTxt; anchors.centerIn: parent; text: "Sincronizar"; color: "#d7d5d0"; font.pixelSize: 12 }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.syncCollectionsWithPeer() }
                }
            }
        }

        // Discovered Peers
        Text { text: "DISPOSITIVOS EN TU WI-FI (" + kairo.peers.length + ")"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
        Repeater {
            model: kairo.peers
            Rectangle {
                Layout.fillWidth: true; height: 58; radius: 5
                color: modelData.controlling ? "#15261c" : "#17191f"
                border.color: modelData.controlling ? "#38c976" : "#262930"
                RowLayout {
                    anchors.fill: parent; anchors.margins: 12; spacing: 10
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text { text: modelData.deviceName; color: "#f1efea"; font.pixelSize: 13; font.bold: true }
                        Text { text: modelData.ip + " · " + (modelData.dacName || modelData.platform); color: "#8e929e"; font.pixelSize: 11 }
                    }
                    Rectangle {
                        height: 24; radius: 3; color: "#22252f"; border.color: "#343946"
                        implicitWidth: exTxt.implicitWidth + 14
                        Text { id: exTxt; anchors.centerIn: parent; text: "Explorar"; color: "#d7d5d0"; font.pixelSize: 11 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.browsePeerLibrary(modelData.deviceId, "") }
                    }
                    Rectangle {
                        height: 24; radius: 3; color: modelData.saved ? "#2a2020" : "#22252f"
                        implicitWidth: svTxt.implicitWidth + 14
                        Text { id: svTxt; anchors.centerIn: parent; text: modelData.saved ? "Olvidar" : "Guardar"; color: modelData.saved ? "#e06c64" : "#d7d5d0"; font.pixelSize: 11 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: modelData.saved ? kairo.forgetPeer(modelData.deviceId) : kairo.savePeer(modelData.deviceId) }
                    }
                    Rectangle {
                        height: 24; radius: 3
                        color: modelData.controlling ? "#162d20" : "#1e2636"
                        border.color: modelData.controlling ? "#38c976" : "#4a9eff"
                        implicitWidth: cnTxt.implicitWidth + 14
                        Text { id: cnTxt; anchors.centerIn: parent; text: modelData.controlling ? "CONTROLANDO" : "CONECTAR"; color: modelData.controlling ? KairoTheme.accentBitPerfect : KairoTheme.accentPcm; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    }
                }
                MouseArea { anchors.fill: parent; z: -1; cursorShape: Qt.PointingHandCursor; onClicked: kairo.connectPeer(modelData.deviceId) }
            }
        }

        // Saved Peers
        Text {
            visible: kairo.savedPeers.length > 0
            text: "DISPOSITIVOS GUARDADOS (" + kairo.savedPeers.length + ")"
            color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true
        }
        Repeater {
            model: kairo.savedPeers
            Rectangle {
                Layout.fillWidth: true; height: 58; radius: 5
                color: modelData.controlling ? "#15261c" : "#17191f"
                border.color: modelData.controlling ? "#38c976" : "#262930"
                RowLayout {
                    anchors.fill: parent; anchors.margins: 12; spacing: 10
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text { text: modelData.deviceName; color: "#f1efea"; font.pixelSize: 13; font.bold: true }
                        Text {
                            text: modelData.ip + ":" + (modelData.port || 47821) + " · " + (modelData.platform || "ANDROID") + (modelData.online ? " · En línea" : " · Guardado")
                            color: "#8e929e"; font.pixelSize: 11
                        }
                    }
                    Rectangle {
                        height: 24; radius: 3; color: "#22252f"; border.color: "#343946"
                        implicitWidth: spExTxt.implicitWidth + 14
                        Text { id: spExTxt; anchors.centerIn: parent; text: "Explorar"; color: "#d7d5d0"; font.pixelSize: 11 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.browsePeerLibrary(modelData.deviceId, "") }
                    }
                    Rectangle {
                        height: 24; radius: 3; color: "#2a2020"
                        implicitWidth: spFgTxt.implicitWidth + 14
                        Text { id: spFgTxt; anchors.centerIn: parent; text: "Olvidar"; color: "#e06c64"; font.pixelSize: 11 }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.forgetPeer(modelData.deviceId) }
                    }
                    Rectangle {
                        height: 24; radius: 3
                        color: modelData.controlling ? "#162d20" : "#1e2636"
                        border.color: modelData.controlling ? "#38c976" : "#4a9eff"
                        implicitWidth: spCnTxt.implicitWidth + 14
                        Text { id: spCnTxt; anchors.centerIn: parent; text: modelData.controlling ? "CONTROLANDO" : "CONECTAR"; color: modelData.controlling ? KairoTheme.accentBitPerfect : KairoTheme.accentPcm; font.family: KairoTheme.monoFont; font.pixelSize: 10; font.bold: true }
                    }
                }
                MouseArea { anchors.fill: parent; z: -1; cursorShape: Qt.PointingHandCursor; onClicked: kairo.connectPeer(modelData.deviceId) }
            }
        }

        // Remote LAN Library Browser (Lossless Streaming & Downloads)
        Rectangle {
            visible: kairo.browsedPeerId.length > 0
            Layout.fillWidth: true
            implicitHeight: rlCol.implicitHeight + 28
            radius: 5; color: "#17191f"; border.color: "#2b303c"
            ColumnLayout {
                id: rlCol; anchors.fill: parent; anchors.margins: 14; spacing: 10

                RowLayout {
                    Layout.fillWidth: true; spacing: 8
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 2
                        Text {
                            text: "Biblioteca de " + kairo.browsedPeerName + " (" + kairo.remoteLibrary.length + ")"
                            color: "#f1efea"; font.pixelSize: 13; font.bold: true
                        }
                        Text {
                            text: kairo.bulkSyncStatus.length > 0 ? kairo.bulkSyncStatus : (kairo.remoteLibraryLoading ? "Cargando biblioteca remota..." : "Reproduce por streaming lossless o descarga a tu PC")
                            color: "#8e929e"; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true
                        }
                    }
                    Rectangle {
                        visible: kairo.remoteLibrary.length > 0
                        height: 30; radius: 4
                        color: kairo.bulkSyncActive ? "#3b2323" : KairoTheme.accent
                        border.color: kairo.bulkSyncActive ? "#7a3e3e" : KairoTheme.accent
                        implicitWidth: blkTxt.implicitWidth + 20
                        Text { id: blkTxt; anchors.centerIn: parent; text: kairo.bulkSyncActive ? "Cancelar" : "Descargar faltantes a PC"; color: kairo.bulkSyncActive ? "#ffffff" : KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 11; font.bold: true }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.bulkSyncActive ? kairo.cancelBulkDownload() : kairo.bulkDownloadMissingRemoteTracks() }
                    }
                    Rectangle {
                        width: 28; height: 28; radius: 4; color: "#22252f"
                        KairoIcon { anchors.centerIn: parent; name: "close"; size: 12; color: "#c7cad2" }
                        MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.closeRemoteLibrary() }
                    }
                }

                TextField {
                    id: remoteSearchInput
                    Layout.fillWidth: true
                    placeholderText: "Buscar en biblioteca remota..."
                    placeholderTextColor: "#656973"; color: "#f1efea"
                    onTextChanged: remoteSearchDebounce.restart()
                    background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: remoteSearchInput.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle }
                }

                ListView {
                    id: remoteListView
                    Layout.fillWidth: true
                    Layout.preferredHeight: Math.min(420, Math.max(120, kairo.remoteLibrary.length * 54))
                    model: kairo.remoteLibrary
                    clip: true; spacing: 4
                    delegate: Rectangle {
                        width: ListView.view.width
                        height: 50; radius: 4
                        color: rRowMa.containsMouse ? "#1f232c" : "#12141a"
                        border.color: "#232730"
                        readonly property string dlState: (kairo.remoteDownloadStates && kairo.remoteDownloadStates[modelData.id]) ? String(kairo.remoteDownloadStates[modelData.id]) : ""
                        readonly property bool isDone: modelData.alreadyLocal === true || dlState === "done"
                        readonly property bool isDownloading: dlState === "downloading"
                        readonly property bool isStreaming: kairo.remoteStreamingTrackId === modelData.id

                        RowLayout {
                            anchors.fill: parent; anchors.leftMargin: 10; anchors.rightMargin: 8; spacing: 8
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 1
                                Text { text: modelData.title; color: "#f1efea"; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                                Text { text: modelData.artist + (modelData.album ? (" · " + modelData.album) : ""); color: "#8e929e"; font.pixelSize: 10; elide: Text.ElideRight; Layout.fillWidth: true }
                            }
                            Rectangle {
                                visible: modelData.qualityBadge && String(modelData.qualityBadge).length > 0
                                height: 18; radius: 3; color: "#1c202a"; border.color: "#323846"
                                implicitWidth: qbTxt.implicitWidth + 10
                                Text { id: qbTxt; anchors.centerIn: parent; text: String(modelData.qualityBadge); color: KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 9; font.bold: true }
                            }
                            Rectangle {
                                height: 26; radius: 4; color: isStreaming ? "#2a2318" : "#22252f"; border.color: "#343946"
                                implicitWidth: stTxt.implicitWidth + 16
                                Text { id: stTxt; anchors.centerIn: parent; text: isStreaming ? "Cargando..." : "En PC"; color: "#f1efea"; font.pixelSize: 11 }
                                MouseArea {
                                    anchors.fill: parent; enabled: !isStreaming; cursorShape: Qt.PointingHandCursor
                                    onClicked: kairo.streamRemoteTrackLocally(kairo.browsedPeerId, modelData.id, modelData.title, modelData.artist, modelData.album, modelData.extension)
                                }
                            }
                            Rectangle {
                                width: 28; height: 26; radius: 4
                                color: isDone ? "#162d20" : "#22252f"
                                border.color: isDone ? "#38c976" : "#343946"
                                KairoIcon {
                                    visible: !isDownloading
                                    anchors.centerIn: parent
                                    name: isDone ? "check" : "download"
                                    size: 13
                                    color: isDone ? "#38c976" : "#d7d5d0"
                                }
                                Text { visible: isDownloading; anchors.centerIn: parent; text: "…"; color: KairoTheme.accent; font.pixelSize: 12; font.bold: true }
                                MouseArea {
                                    anchors.fill: parent; enabled: !isDownloading; cursorShape: Qt.PointingHandCursor
                                    onClicked: kairo.downloadRemoteTrack(kairo.browsedPeerId, modelData.id, modelData.title, modelData.artist, modelData.extension, modelData.fileName)
                                }
                            }
                        }
                        MouseArea { id: rRowMa; anchors.fill: parent; hoverEnabled: true; acceptedButtons: Qt.NoButton; z: -1 }
                    }
                }
            }
        }

        // Manual IP
        RowLayout {
            Layout.fillWidth: true; spacing: 8
            TextField {
                id: manualIpInput; Layout.fillWidth: true
                placeholderText: "IP del dispositivo (ej. 192.168.0.3)"
                placeholderTextColor: "#656973"; color: "#f1efea"
                background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: manualIpInput.activeFocus ? KairoTheme.accent : KairoTheme.borderSubtle }
            }
            Rectangle {
                height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent
                implicitWidth: 110
                Text { anchors.centerIn: parent; text: "Conectar IP"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.connectManualIp(manualIpInput.text) }
            }
        }

        Rectangle {
            visible: !kairo.backendUsingPort
            Layout.fillWidth: true; height: 40; radius: 4
            color: "#2b2214"; border.color: "#80602a"
            Text {
                anchors.centerIn: parent
                text: "Nota: el puerto 47821 está en uso por la otra instancia de KAIRO Player (modo paralelo)."
                color: "#e5b546"; font.pixelSize: 11
            }
        }

        Item { height: 92; width: 1 }
    }
}
