package com.hifi.dacplayer.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Logger de diagnóstico en memoria + Crash Handler persistente en disco.
 * Si la app crashea, guarda el stacktrace completo + logs Kotlin/C++ en
 * `filesDir/last_crash.log` para poder copiarlo al reabrir la app.
 */
object DiagnosticLog {

    private const val MAX_LINES = 200
    private const val CRASH_FILE_NAME = "last_crash.log"
    private val lock = Any()
    private val kotlinLines = ArrayDeque<String>(MAX_LINES)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var crashFile: File? = null

    @Volatile
    private var crashHandlerInstalled = false

    fun installCrashHandler(context: Context) {
        crashFile = File(context.applicationContext.filesDir, CRASH_FILE_NAME)
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val crashText = buildString {
                    appendLine("=== UNCAUGHT CRASH CAPTURED ===")
                    appendLine("Time: ${Date()}")
                    appendLine("Thread: ${thread.name} (id=${thread.id})")
                    appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                    appendLine()
                    appendLine(sw.toString())
                    appendLine()
                    appendLine(buildFullReport(includePreviousCrash = false))
                }
                crashFile?.writeText(crashText)
            } catch (_: Throwable) {
                // No lanzar excepciones dentro del crash handler
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun hasSavedCrashLog(): Boolean {
        val f = crashFile ?: return false
        return f.exists() && f.length() > 0
    }

    fun readSavedCrashLog(): String? {
        val f = crashFile ?: return null
        return try {
            if (f.exists() && f.length() > 0) f.readText() else null
        } catch (_: Exception) {
            null
        }
    }

    fun clearSavedCrashLog() {
        try {
            crashFile?.delete()
        } catch (_: Exception) {
        }
    }

    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        record("I", tag, msg)
    }

    fun w(tag: String, msg: String) {
        Log.w(tag, msg)
        record("W", tag, msg)
    }

    fun e(tag: String, msg: String, tr: Throwable? = null) {
        if (tr != null) Log.e(tag, msg, tr) else Log.e(tag, msg)
        val extra = tr?.let { " | ${it.javaClass.simpleName}: ${it.message}" } ?: ""
        record("E", tag, msg + extra)
    }

    private fun record(level: String, tag: String, msg: String) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val line = "[$ts][KT/$level][$tag] $msg"
        synchronized(lock) {
            if (kotlinLines.size >= MAX_LINES) {
                kotlinLines.removeFirst()
            }
            kotlinLines.addLast(line)
        }
    }

    fun buildFullReport(includePreviousCrash: Boolean = true): String {
        val sb = StringBuilder()
        if (includePreviousCrash) {
            val prevCrash = readSavedCrashLog()
            if (!prevCrash.isNullOrBlank()) {
                sb.appendLine(prevCrash)
                sb.appendLine()
            }
        }
        sb.appendLine("=== HiFi DAC Player Diagnostic Report ===")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("NativeLibLoaded: ${NativeUsbBridge.isAvailable}")
        sb.appendLine()
        sb.appendLine("--- KOTLIN USB / APP LOG ---")
        synchronized(lock) {
            for (line in kotlinLines) {
                sb.appendLine(line)
            }
        }
        sb.appendLine()
        sb.appendLine("--- NATIVE C++20 (USBDEVFS / UAC2 / ISO) LOG ---")
        val nativeLog = NativeUsbBridge.getDiagnosticLog()
        if (nativeLog.isBlank()) {
            sb.appendLine("(no native log entries)")
        } else {
            sb.append(nativeLog)
        }
        sb.appendLine("=== END REPORT ===")
        return sb.toString()
    }
}
