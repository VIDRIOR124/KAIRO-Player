package com.hifi.dacplayer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.hifi.dacplayer.HiFiSessionRegistry
import com.hifi.dacplayer.MainActivity
import com.hifi.dacplayer.R

/**
 * Widget Liquid Glass para pantalla de inicio de Android.
 * Controla tanto la reproducción local (USB DAC / Bluetooth) como tu PC vía HiFi Connect.
 */
class HiFiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val ctrl = HiFiSessionRegistry.controllerOrNull
        val st = ctrl?.uiState?.value
        val isRemote = st?.isControllingRemote == true
        val title = if (isRemote) st?.remoteSnapshot?.title.orEmpty().ifBlank { "HiFi Connect" }
                    else st?.currentTrack?.title ?: "HiFi DAC Player"
        val sub = if (isRemote) "CONNECT · ${st?.activeRemotePeer?.deviceName ?: "PC"}"
                  else st?.currentTrack?.artist?.ifBlank { "Bit-Perfect Ready" } ?: "Bit-Perfect · DSD Ready"
        val playing = if (isRemote) st?.remoteSnapshot?.isPlaying == true else st?.dsdStatus?.isPlaying == true
        val art = if (isRemote) st?.remoteArtwork else null

        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, title, sub, playing, isRemote, art))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val ctrl = HiFiSessionRegistry.controllerOrNull
        when (intent.action) {
            ACTION_TOGGLE -> {
                if (ctrl != null) ctrl.togglePlayPause() else launchApp(context)
            }
            ACTION_PREV -> {
                if (ctrl != null) ctrl.skipPrevious() else launchApp(context)
            }
            ACTION_NEXT -> {
                if (ctrl != null) ctrl.skipNext() else launchApp(context)
            }
        }
    }

    private fun launchApp(context: Context) {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    companion object {
        const val ACTION_TOGGLE = "com.hifi.dacplayer.widget.TOGGLE"
        const val ACTION_PREV   = "com.hifi.dacplayer.widget.PREV"
        const val ACTION_NEXT   = "com.hifi.dacplayer.widget.NEXT"

        fun updateAllWidgets(
            context: Context,
            title: String,
            subtitle: String,
            isPlaying: Boolean,
            isRemote: Boolean,
            artwork: Bitmap? = null
        ) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, HiFiWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildViews(context, title, subtitle, isPlaying, isRemote, artwork)
                for (id in ids) mgr.updateAppWidget(id, views)
            }
        }

        private fun buildViews(
            context: Context,
            title: String,
            subtitle: String,
            isPlaying: Boolean,
            isRemote: Boolean,
            artwork: Bitmap?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_hifi_player)
            views.setTextViewText(R.id.widget_title, title.ifBlank { "HiFi DAC Player" })
            views.setTextViewText(R.id.widget_subtitle, subtitle.ifBlank { "Bit-Perfect Ready" })
            views.setTextColor(R.id.widget_subtitle, if (isRemote) 0xFF30D158.toInt() else 0xFFB0B0BE.toInt())
            views.setImageViewResource(
                R.id.widget_play,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            if (artwork != null) {
                views.setImageViewBitmap(R.id.widget_art, artwork)
            } else {
                views.setImageViewResource(R.id.widget_art, R.drawable.ic_launcher)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPi = PendingIntent.getActivity(
                context, 100, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)
            views.setOnClickPendingIntent(R.id.widget_prev, actionPi(context, ACTION_PREV, 101))
            views.setOnClickPendingIntent(R.id.widget_play, actionPi(context, ACTION_TOGGLE, 102))
            views.setOnClickPendingIntent(R.id.widget_next, actionPi(context, ACTION_NEXT, 103))
            return views
        }

        private fun actionPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, HiFiWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
