import QtQuick
import QtQuick.Layouts
import QtQuick.Shapes

Item {
    id: root
    property string iconName: "music"
    property string title: ""
    property string subtitle: ""
    property string actionLabel: ""
    property string actionIcon: "folderPlus"
    signal actionClicked()

    implicitHeight: col.implicitHeight + 48
    implicitWidth: 420

    // Expressive 12-lobe Cookie/Sunny polygon drawn directly via hardware CurveRenderer (0 FBO!)
    function buildScallopPath(size, lobes) {
        var r = size * 0.5
        var cx = r
        var cy = r
        var pts = 96
        var d = ""
        for (var i = 0; i <= pts; i++) {
            var a = (i / pts) * Math.PI * 2.0
            var wave = KairoTheme.is_studio ? 0.0 : 0.075 * Math.cos(a * lobes)
            var rad = r * (0.86 + wave)
            var x = (cx + rad * Math.cos(a)).toFixed(2)
            var y = (cy + rad * Math.sin(a)).toFixed(2)
            d += (i === 0 ? "M " : " L ") + x + " " + y
        }
        return d + " Z"
    }

    ColumnLayout {
        id: col
        anchors.centerIn: parent
        width: Math.min(root.width - 32, 460)
        spacing: 14

        Item {
            Layout.alignment: Qt.AlignHCenter
            width: 88
            height: 88

            Shape {
                anchors.fill: parent
                preferredRendererType: Shape.CurveRenderer
                ShapePath {
                    fillColor: KairoTheme.secondary_container
                    strokeColor: KairoTheme.is_studio ? KairoTheme.borderStrong : "transparent"
                    strokeWidth: KairoTheme.is_studio ? 1 : 0
                    PathSvg { path: root.buildScallopPath(88, 12) }
                }
            }

            KairoIcon {
                anchors.centerIn: parent
                name: root.iconName
                size: 34
                filled: true
                color: KairoTheme.accent
            }
        }

        Text {
            Layout.fillWidth: true
            horizontalAlignment: Text.AlignHCenter
            text: root.title
            color: KairoTheme.textPrimary
            font.family: KairoTheme.displayFont
            font.pixelSize: Math.round(20 * KairoTheme.displayScale)
            font.bold: true
            wrapMode: Text.WordWrap
        }

        Text {
            visible: root.subtitle.length > 0
            Layout.fillWidth: true
            horizontalAlignment: Text.AlignHCenter
            text: root.subtitle
            color: KairoTheme.textSecondary
            font.family: KairoTheme.uiFont
            font.pixelSize: 13
            wrapMode: Text.WordWrap
        }

        KairoButton {
            visible: root.actionLabel.length > 0
            Layout.alignment: Qt.AlignHCenter
            Layout.topMargin: 4
            variant: "primary"
            iconName: root.actionIcon
            label: root.actionLabel
            buttonHeight: 38
            horizontalPad: 20
            onClicked: root.actionClicked()
        }
    }
}
