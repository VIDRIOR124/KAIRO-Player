import QtQuick
import QtQuick.Layouts

Rectangle {
    id: root
    signal signalPathClicked()

    height: 40
    color: KairoTheme.surface

    Rectangle {
        anchors.left: parent.left; anchors.right: parent.right; anchors.bottom: parent.bottom
        height: 1; color: KairoTheme.borderSubtle
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 18
        anchors.rightMargin: 18
        spacing: 8

        component PathChip: Rectangle {
            property string tag: ""
            property string val: ""
            property color dotColor: KairoTheme.textMuted
            property color valColor: KairoTheme.textPrimary
            height: 24; radius: Math.max(2, KairoTheme.controlRadius * 0.6)
            color: KairoTheme.bg; border.color: KairoTheme.borderSubtle; border.width: 1
            implicitWidth: pr.implicitWidth + 16
            Row {
                id: pr; anchors.centerIn: parent; spacing: 6
                Rectangle { width: 6; height: 6; radius: 3; anchors.verticalCenter: parent.verticalCenter; color: parent.parent.dotColor }
                Text { text: parent.parent.tag; color: KairoTheme.textMuted; font.pixelSize: 10; font.family: KairoTheme.monoFont; font.bold: true }
                Text { text: parent.parent.val; color: parent.parent.valColor; font.pixelSize: 10; font.family: KairoTheme.monoFont; font.bold: true }
            }
        }

        PathChip {
            tag: "SRC"
            val: kairo.isLiveRadio ? "RADIO LIVE" : kairo.srcNodeText
            dotColor: kairo.isLiveRadio ? KairoTheme.accentErrorInk : (kairo.isPlaying ? (kairo.isDsd ? KairoTheme.accentDsd : KairoTheme.accentBitPerfect) : KairoTheme.textMuted)
        }
        Text { text: "›"; color: KairoTheme.textMuted; font.pixelSize: 13 }
        PathChip {
            tag: "DSP"
            val: kairo.dspNodeText
            dotColor: kairo.eqEnabled ? KairoTheme.accentPcm : KairoTheme.textMuted
            valColor: kairo.eqEnabled ? KairoTheme.accentPcm : KairoTheme.textPrimary
        }
        Text { text: "›"; color: KairoTheme.textMuted; font.pixelSize: 13 }
        PathChip {
            tag: "OUT"
            val: kairo.outNodeText
            dotColor: (kairo.isBitPerfect || kairo.isExclusive) ? KairoTheme.accentBitPerfect : KairoTheme.textMuted
        }
        Text { text: "›"; color: KairoTheme.textMuted; font.pixelSize: 13 }
        PathChip {
            tag: "DAC"
            val: kairo.dacName.length > 28 ? kairo.dacName.slice(0, 27) + "…" : kairo.dacName
            dotColor: kairo.isPlaying ? KairoTheme.accentBitPerfect : KairoTheme.textMuted
        }

        Item { Layout.fillWidth: true }

        Rectangle {
            height: 22; radius: 3
            color: kairo.isLiveRadio ? "#2a1212" : (kairo.isPlaying && (kairo.isBitPerfect || kairo.isDsd) ? "#13261b" : KairoTheme.bg)
            border.color: kairo.isLiveRadio ? KairoTheme.accentError : (kairo.isPlaying && (kairo.isBitPerfect || kairo.isDsd) ? KairoTheme.accentBitPerfect : KairoTheme.borderSubtle)
            border.width: 1
            implicitWidth: modeTxt.implicitWidth + 16
            Text {
                id: modeTxt; anchors.centerIn: parent
                text: kairo.isLiveRadio ? "● LIVE" : kairo.modeTagText
                color: kairo.isLiveRadio ? KairoTheme.accentErrorInk : (kairo.isPlaying && (kairo.isBitPerfect || kairo.isDsd) ? KairoTheme.accentBitPerfect : KairoTheme.textSecondary)
                font.pixelSize: 10; font.family: KairoTheme.monoFont; font.bold: true; font.letterSpacing: 0.6
            }
        }
    }

    MouseArea {
        anchors.fill: parent
        cursorShape: Qt.PointingHandCursor
        onClicked: root.signalPathClicked()
    }
}
