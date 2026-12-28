import QtQuick

WheelHandler {
    id: wh
    required property Flickable flickable
    property real stepPixels: 165
    property bool horizontal: false
    property int durationMs: 145
    signal userScrolled()

    property NumberAnimation animY: NumberAnimation {
        target: wh.flickable
        property: "contentY"
        duration: wh.durationMs
        easing.type: Easing.OutCubic
    }
    property NumberAnimation animX: NumberAnimation {
        target: wh.flickable
        property: "contentX"
        duration: wh.durationMs
        easing.type: Easing.OutCubic
    }

    acceptedDevices: PointerDevice.Mouse | PointerDevice.TouchPad
    onWheel: (ev) => {
        if (!flickable) return
        var delta = ev.pixelDelta.y !== 0 ? ev.pixelDelta.y : (ev.angleDelta.y / 120.0) * stepPixels
        if (horizontal) {
            var maxX = Math.max(0, flickable.contentWidth - flickable.width)
            if (maxX <= 0) return
            var curX = animX.running ? animX.to : flickable.contentX
            var nextX = Math.max(0, Math.min(maxX, curX - delta))
            animX.stop(); animX.from = flickable.contentX; animX.to = nextX; animX.start()
        } else {
            var maxY = Math.max(0, flickable.contentHeight - flickable.height)
            if (maxY <= 0) return
            var curY = animY.running ? animY.to : flickable.contentY
            var nextY = Math.max(0, Math.min(maxY, curY - delta))
            animY.stop(); animY.from = flickable.contentY; animY.to = nextY; animY.start()
        }
        userScrolled()
        ev.accepted = true
    }
}
