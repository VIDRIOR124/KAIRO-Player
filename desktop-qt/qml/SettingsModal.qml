import QtQuick
import QtQuick.Controls.Basic
import QtQuick.Layouts

Rectangle {
    id: root
    property bool open: false
    signal closeRequested()
    signal openTutorialRequested()

    visible: open
    color: "#b0000000"
    z: 260

    MouseArea { anchors.fill: parent; onClicked: root.closeRequested() }

    KairoSurface {
        anchors.centerIn: parent
        width: Math.min(720, parent.width - 80)
        height: Math.min(640, parent.height - 60)
        baseColor: KairoTheme.surfaceElev
        customRadius: Math.max(8, KairoTheme.cardRadius)

        MouseArea { anchors.fill: parent } // block click-through

        ColumnLayout {
            anchors.fill: parent
            anchors.margins: 20
            spacing: 14

            RowLayout {
                Layout.fillWidth: true
                KairoIcon { name: "settings"; size: 18; color: KairoTheme.accent }
                Text { text: KairoTheme.tr("settings"); color: KairoTheme.textPrimary; font.family: KairoTheme.displayFont; font.pixelSize: Math.round(20 * KairoTheme.displayScale); font.bold: true }
                Item { Layout.fillWidth: true }
                Rectangle {
                    width: 30; height: 30; radius: 4; color: KairoTheme.surface; border.color: KairoTheme.borderSubtle
                    KairoIcon { anchors.centerIn: parent; name: "close"; size: 14; color: KairoTheme.textPrimary }
                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: root.closeRequested() }
                }
            }

            ScrollView {
                Layout.fillWidth: true; Layout.fillHeight: true; clip: true; contentWidth: availableWidth
                ColumnLayout {
                    width: parent.width; spacing: 14

                    // 1. UPDATES FIRST (as requested by user)
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: updCol.implicitHeight + 24
                        baseColor: KairoTheme.surface
                        customBorder: (kairo.updateState && kairo.updateState.hasUpdate) ? KairoTheme.accent : KairoTheme.borderSubtle
                        ColumnLayout {
                            id: updCol; anchors.fill: parent; anchors.margins: 12; spacing: 8
                            RowLayout {
                                Layout.fillWidth: true
                                spacing: 10
                                ColumnLayout {
                                    Layout.fillWidth: true; spacing: 2
                                    Text { Layout.fillWidth: true; text: "Actualizaciones · KAIRO Player v" + kairo.appVersion; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                                    Text { Layout.fillWidth: true; text: (kairo.updateState && kairo.updateState.statusMessage) ? String(kairo.updateState.statusMessage) : "Comprobar nuevas versiones en GitHub Releases"; color: KairoTheme.textSecondary; font.pixelSize: 11 }
                                }
                                Item { Layout.fillWidth: true }
                                Rectangle {
                                    height: 30; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 112
                                    Text { anchors.centerIn: parent; text: "Comprobar"; color: KairoTheme.accentOnFill; font.family: KairoTheme.uiFont; font.pixelSize: 12; font.bold: true }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.checkForUpdates() }
                                }
                                Rectangle {
                                    visible: Boolean(kairo.updateState && kairo.updateState.hasUpdate)
                                    height: 30; radius: KairoTheme.controlRadius; color: KairoTheme.accentBitPerfect; implicitWidth: 112
                                    Text { anchors.centerIn: parent; text: "Instalar"; color: "#0d0e11"; font.pixelSize: 12; font.bold: true }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.downloadAndInstallUpdate() }
                                }
                            }
                        }
                    }

                    // 2. Language
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: lngRow.implicitHeight + 24
                        baseColor: KairoTheme.surface
                        RowLayout {
                            id: lngRow; anchors.fill: parent; anchors.margins: 12; spacing: 8
                            Text { text: "Idioma de la aplicación"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true; Layout.fillWidth: true }
                            Repeater {
                                model: [{ k: "es", l: "ES" }, { k: "en", l: "EN" }, { k: "pt", l: "PT" }, { k: "fr", l: "FR" }]
                                Rectangle {
                                    readonly property bool sel: kairo.language === modelData.k
                                    height: 28; width: 44; radius: KairoTheme.controlRadius
                                    color: sel ? KairoTheme.accent : KairoTheme.surfaceElev
                                    Text { anchors.centerIn: parent; text: modelData.l; color: sel ? KairoTheme.accentOnFill : KairoTheme.textSecondary; font.family: KairoTheme.monoFont; font.pixelSize: 11; font.bold: true }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.language = modelData.k }
                                }
                            }
                        }
                    }

                    // 3. Discord & Last.fm
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: intC.implicitHeight + 24
                        baseColor: KairoTheme.surface
                        ColumnLayout {
                            id: intC; anchors.fill: parent; anchors.margins: 12; spacing: 10
                            Text { text: "Integraciones"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                            RowLayout {
                                Layout.fillWidth: true; spacing: 8
                                TextField { id: dId; Layout.fillWidth: true; text: kairo.discordClientId; placeholderText: "Discord Client ID"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                                Rectangle {
                                    height: 32; radius: KairoTheme.controlRadius; color: kairo.discordEnabled ? KairoTheme.accentBitPerfect : KairoTheme.surfaceElev; implicitWidth: 110
                                    Text { anchors.centerIn: parent; text: kairo.discordEnabled ? "Discord: ON" : "Discord: OFF"; color: kairo.discordEnabled ? "#0d0e11" : KairoTheme.textSecondary; font.pixelSize: 11; font.bold: true }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.setDiscordConfig(!kairo.discordEnabled, dId.text) }
                                }
                            }
                            GridLayout {
                                Layout.fillWidth: true; columns: 2; columnSpacing: 8; rowSpacing: 6
                                TextField { id: lfK; Layout.fillWidth: true; text: kairo.lastfmApiKey; placeholderText: "Last.fm API Key"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                                TextField { id: lfS; Layout.fillWidth: true; echoMode: TextInput.Password; placeholderText: "API Secret"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                                TextField { id: lfU; Layout.fillWidth: true; text: kairo.lastfmUsername; placeholderText: "Usuario Last.fm"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                                TextField { id: lfP; Layout.fillWidth: true; echoMode: TextInput.Password; placeholderText: "Contraseña"; color: KairoTheme.textPrimary; background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle } }
                            }
                            RowLayout {
                                spacing: 8
                                Rectangle {
                                    height: 30; radius: KairoTheme.controlRadius; color: KairoTheme.accent; implicitWidth: 130
                                    Text { anchors.centerIn: parent; text: "Conectar Last.fm"; color: KairoTheme.accentOnFill; font.pixelSize: 12; font.bold: true }
                                    MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: kairo.loginLastfmAsync(lfK.text, lfS.text, lfU.text, lfP.text) }
                                }
                                Text { text: kairo.lastfmAuthenticated ? ("✓ " + kairo.lastfmUsername + " (" + kairo.lastfmScrobbleCount + " scrobbles)") : ""; color: KairoTheme.accentBitPerfect; font.family: KairoTheme.monoFont; font.pixelSize: 10 }
                            }
                        }
                    }

                    // 4. Restored Windows Global Hotkeys Editor
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: hkCol.implicitHeight + 24
                        baseColor: KairoTheme.surface
                        ColumnLayout {
                            id: hkCol; anchors.fill: parent; anchors.margins: 12; spacing: 8; z: 4
                            Text { text: "Atajos globales de Windows"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                            GridLayout {
                                Layout.fillWidth: true; columns: 2; columnSpacing: 10; rowSpacing: 6
                                Repeater {
                                    model: [
                                        { k: "toggle",   l: "Play / Pause" },
                                        { k: "next",     l: "Siguiente" },
                                        { k: "prev",     l: "Anterior" },
                                        { k: "stop",     l: "Detener" },
                                        { k: "vol_up",   l: "Subir vol." },
                                        { k: "vol_down", l: "Bajar vol." },
                                        { k: "compact",  l: "Mini-Player" }
                                    ]
                                    RowLayout {
                                        Layout.fillWidth: true; spacing: 6
                                        Text { text: modelData.l; color: KairoTheme.textSecondary; font.family: KairoTheme.uiFont; font.pixelSize: 11; Layout.preferredWidth: 82 }
                                        TextField {
                                            Layout.fillWidth: true
                                            text: (kairo.hotkeys && kairo.hotkeys[modelData.k]) ? String(kairo.hotkeys[modelData.k]) : ""
                                            placeholderText: "Ej: Ctrl+Alt+P"
                                            color: KairoTheme.textPrimary
                                            font.family: KairoTheme.monoFont; font.pixelSize: 10
                                            background: Rectangle { radius: 4; color: KairoTheme.bg; border.color: KairoTheme.borderSubtle }
                                            onEditingFinished: kairo.setHotkey(modelData.k, text)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. Tutorial / Guide & Shortcuts
                    KairoSurface {
                        Layout.fillWidth: true; implicitHeight: tutRow.implicitHeight + 24
                        baseColor: KairoTheme.surface
                        RowLayout {
                            id: tutRow; anchors.fill: parent; anchors.margins: 12
                            ColumnLayout {
                                Layout.fillWidth: true; spacing: 2
                                Text { text: "Guía rápida y atajos"; color: KairoTheme.textPrimary; font.family: KairoTheme.uiFont; font.pixelSize: 13; font.bold: true }
                                Text { text: "Espacio: Play/Pause · F11: Pantalla completa · Ctrl+M: Mini-Player"; color: KairoTheme.textMuted; font.family: KairoTheme.monoFont; font.pixelSize: 10 }
                            }
                            Rectangle {
                                height: 30; radius: KairoTheme.controlRadius; color: KairoTheme.surfaceElev; border.color: KairoTheme.borderSubtle; implicitWidth: 110
                                Text { anchors.centerIn: parent; text: "Abrir guía"; color: KairoTheme.textPrimary; font.pixelSize: 12; font.bold: true }
                                MouseArea { anchors.fill: parent; cursorShape: Qt.PointingHandCursor; onClicked: { root.closeRequested(); root.openTutorialRequested() } }
                            }
                        }
                    }
                }
            }
        }
    }
}
