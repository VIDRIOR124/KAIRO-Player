package com.hifi.dacplayer

import android.content.Context
import com.hifi.dacplayer.ui.PlayerController
import com.hifi.dacplayer.usb.UsbDacManager

/**
 * Mantiene vivos `UsbDacManager` y `PlayerController` a nivel de proceso para
 * sobrevivir rotaciones de Activity y permitir que `HiFiPlaybackService` /
 * `MediaSession` controlen la reproducción desde pantalla de bloqueo y notificaciones.
 */
object HiFiSessionRegistry {
    @Volatile
    private var usbDacManager: UsbDacManager? = null

    @Volatile
    private var playerController: PlayerController? = null

    val controllerOrNull: PlayerController?
        get() = playerController

    fun getOrCreate(appContext: Context): Pair<UsbDacManager, PlayerController> {
        val existingUsb = usbDacManager
        val existingCtrl = playerController
        if (existingUsb != null && existingCtrl != null) {
            return existingUsb to existingCtrl
        }
        return synchronized(this) {
            val ctx = appContext.applicationContext
            val usb = usbDacManager ?: UsbDacManager(ctx).also {
                it.register()
                usbDacManager = it
            }
            val ctrl = playerController ?: PlayerController(
                context = ctx,
                dacManager = usb
            ).also {
                playerController = it
            }
            usb to ctrl
        }
    }
}
