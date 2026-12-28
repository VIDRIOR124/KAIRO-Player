import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

ScrollView {
    id: root
    clip: true
    contentWidth: availableWidth

    SmoothWheel { flickable: root.contentItem }

    property string tab: "archive" // "archive" | "subsonic" | "webdav" | "custom"
    property var results: []
    property bool loading: false

    Connections {
        target: kairo
        function onRepoResultsReady(list) {
            root.loading = false
            root.results = list
        }
    }

    ColumnLayout {
        width: root.availableWidth - 48
        x: 24; y: 18
        spacing: 14

        Text { text: "Repositorios Lossless"; color: KairoTheme.textPrimary; font.family: KairoTheme.displayFont; font.pixelSize: Math.round(24 * KairoTheme.displayScale); font.bold: true }

        // Mode tabs
        RowLayout {
            spacing: 8
            Repeater {
                model: [
                    { k: "archive",  label: "Archive.org" },
                    { k: "subsonic", label: "Navidrome / Subsonic" },
                    { k: "webdav",   label: "WebDAV" },
                    { k: "custom",   label: "JSON Custom" }
                ]
                Rectangle {
                    height: 32; radius: 4
                    color: root.tab === modelData.k ? KairoTheme.accent : KairoTheme.surface
                    border.color: root.tab === modelData.k ? KairoTheme.accent : KairoTheme.borderSubtle
                    implicitWidth: tLbl.implicitWidth + 22
                    Text { id: tLbl; anchors.centerIn: parent; text: modelData.label; color: root.tab === modelData.k ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.pixelSize: 12; font.bold: root.tab === modelData.k }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.tab = modelData.k }
                }
            }
        }

        // Archive.org search
        RowLayout {
            visible: root.tab === "archive"
            Layout.fillWidth: true; spacing: 8
            TextField {
                id: archQ; Layout.fillWidth: true
                placeholderText: "Buscar FLAC / grabaciones en Archive.org..."
                placeholderTextColor: "#656973"; color: "#f1efea"
                background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" }
            }
            Rectangle {
                height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 96
                Text { anchors.centerIn: parent; text: "Buscar"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { root.loading = true; kairo.searchArchiveLosslessAsync(archQ.text) } }
            }
        }

        // Subsonic / WebDAV / Custom inputs
        ColumnLayout {
            visible: root.tab !== "archive"
            Layout.fillWidth: true; spacing: 8
            TextField {
                id: repoUrl; Layout.fillWidth: true
                placeholderText: root.tab === "custom" ? "https://.../catalog.json" : "https://servidor:4533"
                placeholderTextColor: "#656973"; color: "#f1efea"
                background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" }
            }
            RowLayout {
                visible: root.tab === "subsonic" || root.tab === "webdav"
                Layout.fillWidth: true; spacing: 8
                TextField { id: repoUser; Layout.fillWidth: true; placeholderText: "Usuario"; placeholderTextColor: "#656973"; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
                TextField { id: repoPass; Layout.fillWidth: true; echoMode: TextInput.Password; placeholderText: "Contraseña"; placeholderTextColor: "#656973"; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
                TextField { visible: root.tab === "subsonic"; id: repoQuery; Layout.fillWidth: true; placeholderText: "Filtro"; placeholderTextColor: "#656973"; color: "#f1efea"; background: Rectangle { radius: 4; color: "#101114"; border.color: "#2b2f38" } }
            }
            Rectangle {
                height: 34; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 120
                Text { anchors.centerIn: parent; text: "Explorar"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                MouseArea {
                    anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        root.loading = true
                        if (root.tab === "custom") kairo.fetchCustomRepoAsync(repoUrl.text)
                        else if (root.tab === "subsonic") kairo.fetchSubsonicAsync(repoUrl.text, repoUser.text, repoPass.text, repoQuery.text)
                        else kairo.fetchWebdavAsync(repoUrl.text, repoUser.text, repoPass.text)
                    }
                }
            }
        }

        Text { visible: root.loading; text: "Consultando repositorio..."; color: KairoTheme.accentDsd; font.family: KairoTheme.monoFont; font.pixelSize: 11 }

        // Results
        Repeater {
            model: root.results
            Rectangle {
                Layout.fillWidth: true; height: 54; radius: 4
                color: "#17191f"; border.color: "#262930"
                RowLayout {
                    anchors.fill: parent; anchors.leftMargin: 12; anchors.rightMargin: 10; spacing: 10
                    ColumnLayout {
                        Layout.fillWidth: true; spacing: 1
                        Text { text: modelData.title || modelData.fileName || "Track"; color: "#f1efea"; font.pixelSize: 12; font.bold: true; elide: Text.ElideRight; Layout.fillWidth: true }
                        Text { text: (modelData.artist || "") + " " + (modelData.format || ""); color: "#8e929e"; font.pixelSize: 11; elide: Text.ElideRight; Layout.fillWidth: true }
                    }
                    Rectangle {
                        height: 28; radius: 4; color: "#22252f"; border.color: "#363b48"
                        implicitWidth: dlTxt.implicitWidth + 18
                        Text { id: dlTxt; anchors.centerIn: parent; text: "Descargar"; color: "#38c976"; font.pixelSize: 11; font.bold: true }
                        MouseArea {
                            anchors.fill: parent; cursorShape: Qt.PointingHandCursor
                            onClicked: kairo.downloadRepoTrackAsync(modelData.downloadUrl || modelData.url || "", modelData.fileName || (modelData.title + ".flac"), modelData.authHeader || "")
                        }
                    }
                }
            }
        }

        Item { height: 92; width: 1 }
    }
}
