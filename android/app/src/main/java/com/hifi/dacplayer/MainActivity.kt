package com.hifi.dacplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.hifi.dacplayer.ui.HiFiPlayerScreen
import com.hifi.dacplayer.ui.PlayerController
import com.hifi.dacplayer.ui.theme.HiFiDacTheme
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.usb.UsbDacManager
import com.hifi.dacplayer.util.DiagnosticLog

class MainActivity : ComponentActivity() {

    private lateinit var usbDacManager: UsbDacManager
    private lateinit var playerController: PlayerController

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val openSingleFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            playerController.openAndPlayUri(uri)
        }
    }

    private val openFolderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                try {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                }
            }
            playerController.addMusicFolder(treeUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Instalar crash handler persistente para capturar cualquier crash en disco
        DiagnosticLog.installCrashHandler(applicationContext)

        // Pantalla completa real Edge-to-Edge detrás de status bar, notch y barra de gestos
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Android 8–9: fondo oscuro translúcido en barra de 3 botones para evitar barras blancas/opacas en ROMs antiguas
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(0xCC0D0E11.toInt())
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
            )
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        // Android 13+: necesario para mostrar controles de reproducción en notificación y lockscreen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val (usb, ctrl) = HiFiSessionRegistry.getOrCreate(applicationContext)
        usbDacManager = usb
        playerController = ctrl
        usbDacManager.handleIntent(intent)

        KairoDesignStore.init(applicationContext)

        setContent {
            HiFiDacTheme {
                HiFiPlayerScreen(
                    controller = playerController,
                    onPickSingleFile = {
                        openSingleFileLauncher.launch(arrayOf("*/*"))
                    },
                    onPickMusicFolder = {
                        openFolderTreeLauncher.launch(null)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::playerController.isInitialized &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val delta = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) 2 else -2
                playerController.stepVolume(delta, fromHardwareKey = true)
            }
            // Consumir tanto ACTION_DOWN como ACTION_UP para que Android/HyperOS no muestre su barra de volumen
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        if (::playerController.isInitialized) {
            playerController.onAppForegrounded()
        }
    }

    override fun onStop() {
        super.onStop()
        if (::playerController.isInitialized) {
            playerController.onAppBackgrounded()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::playerController.isInitialized) {
            playerController.onTrimMemory(level)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        usbDacManager.handleIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // La sesión vive en HiFiSessionRegistry para no cortar audio ni recargar la biblioteca
    }
}
