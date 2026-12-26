package com.hifi.dacplayer.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.hifi.dacplayer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppUpdateState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latestVersion: String = "",
    val hasUpdate: Boolean = false,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val assetName: String = "",
    val assetUrl: String = "",
    val expectedSha256: String = "",
    val assetSizeBytes: Long = 0L,
    val releaseNotes: String = "",
    val releasePageUrl: String = "",
    val downloadedFilePath: String = "",
    val statusMessage: String = "Sin comprobar",
    val error: String = ""
)

/**
 * Gestor de actualizaciones automáticas vía GitHub Releases con verificación SHA-256.
 */
class AppUpdateManager(private val context: Context) {

    companion object {
        private const val REPO = "VIDRIOR124/KAIRO-Player"
        private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
        private const val RELEASES_LIST_URL = "https://api.github.com/repos/$REPO/releases?per_page=3"

        private data class ParsedVersion(
            val major: Int,
            val minor: Int,
            val patch: Int,
            val hotfix: Int,
            val preRelease: String
        )

        private fun parseVersion(raw: String): ParsedVersion {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val dash = cleaned.indexOf('-')
            val core = if (dash >= 0) cleaned.substring(0, dash) else cleaned
            val pre = if (dash >= 0) cleaned.substring(dash + 1) else ""
            val parts = core.split('.')
            return ParsedVersion(
                major = parts.getOrNull(0)?.toIntOrNull() ?: 0,
                minor = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                patch = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                hotfix = parts.getOrNull(3)?.toIntOrNull() ?: 0,
                preRelease = pre
            )
        }

        fun isNewerVersion(latestRaw: String, currentRaw: String): Boolean {
            if (latestRaw.isBlank()) return false
            val l = parseVersion(latestRaw)
            val c = parseVersion(currentRaw)
            if (l.major != c.major) return l.major > c.major
            if (l.minor != c.minor) return l.minor > c.minor
            if (l.patch != c.patch) return l.patch > c.patch
            if (l.hotfix != c.hotfix) return l.hotfix > c.hotfix
            // Versión estable > pre-release con el mismo número base
            if (l.preRelease.isEmpty() && c.preRelease.isNotEmpty()) return true
            if (l.preRelease.isNotEmpty() && c.preRelease.isEmpty()) return false
            return l.preRelease.compareTo(c.preRelease, ignoreCase = true) > 0
        }
    }

    suspend fun checkForUpdate(currentVersion: String = BuildConfig.VERSION_NAME): AppUpdateState =
        withContext(Dispatchers.IO) {
            try {
                var releaseObj = fetchJsonObject(LATEST_URL)
                if (releaseObj == null) {
                    val list = fetchJsonArray(RELEASES_LIST_URL)
                    if (list != null && list.length() > 0) {
                        releaseObj = list.optJSONObject(0)
                    }
                }
                if (releaseObj == null) {
                    return@withContext AppUpdateState(
                        currentVersion = currentVersion,
                        statusMessage = "No se encontró ninguna versión publicada",
                        error = "No se pudo consultar GitHub Releases"
                    )
                }

                val tagName = releaseObj.optString("tag_name", "").trim()
                val latestClean = tagName.removePrefix("v").removePrefix("V")
                val htmlUrl = releaseObj.optString("html_url", "https://github.com/$REPO/releases")
                val body = releaseObj.optString("body", "").take(600)
                val assets = releaseObj.optJSONArray("assets")

                var apkName = ""
                var apkUrl = ""
                var apkSize = 0L
                var sha256 = ""

                if (assets != null) {
                    val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().lowercase()
                    var bestScore = -1
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        if (!name.endsWith(".apk", ignoreCase = true)) continue
                        val low = name.lowercase()
                        val score = when {
                            primaryAbi.isNotBlank() && low.contains("-$primaryAbi-release") -> 4
                            low.contains("-universal-release") -> 3
                            low.contains("-release") -> 2
                            else -> 1
                        }
                        if (score > bestScore) {
                            bestScore = score
                            apkName = name
                            apkUrl = a.optString("browser_download_url", "")
                            apkSize = a.optLong("size", 0L)
                            val digest = a.optString("digest", "")
                            sha256 = if (digest.startsWith("sha256:", ignoreCase = true)) {
                                digest.substringAfter(":").lowercase()
                            } else ""
                        }
                    }
                }

                val hasUpdate = isNewerVersion(latestClean, currentVersion) && apkUrl.isNotBlank()
                AppUpdateState(
                    currentVersion = currentVersion,
                    latestVersion = latestClean,
                    hasUpdate = hasUpdate,
                    assetName = apkName,
                    assetUrl = apkUrl,
                    expectedSha256 = sha256,
                    assetSizeBytes = apkSize,
                    releaseNotes = body,
                    releasePageUrl = htmlUrl,
                    statusMessage = when {
                        hasUpdate -> "Nueva versión disponible: v$latestClean"
                        latestClean.isNotBlank() -> "Estás al día (v$currentVersion)"
                        else -> "No se encontraron APKs en la release"
                    }
                )
            } catch (e: Exception) {
                AppUpdateState(
                    currentVersion = currentVersion,
                    statusMessage = "Error comprobando actualizaciones",
                    error = e.message ?: "Error de red"
                )
            }
        }

    suspend fun downloadAndVerifyApk(
        state: AppUpdateState,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (state.assetUrl.isBlank() || state.assetName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("URL de APK vacía"))
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Limpiar APKs antiguos
        dir.listFiles()?.forEach { f -> if (f.isFile) runCatching { f.delete() } }

        val safeName = state.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(dir, safeName)

        try {
            var currentUrl = state.assetUrl
            var conn: HttpURLConnection? = null
            var redirects = 0
            while (redirects < 6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "KAIROPlayer/${BuildConfig.VERSION_NAME}")
                }
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val next = c.getHeaderField("Location")
                    c.disconnect()
                    if (next.isNullOrBlank()) {
                        return@withContext Result.failure(IllegalStateException("Redirección vacía ($code)"))
                    }
                    currentUrl = next
                    redirects++
                    continue
                }
                conn = c
                break
            }
            val activeConn = conn ?: return@withContext Result.failure(IllegalStateException("Demasiadas redirecciones"))
            try {
                val code = activeConn.responseCode
                if (code != 200) {
                    return@withContext Result.failure(IllegalStateException("HTTP $code al descargar APK"))
                }
                val total = activeConn.contentLengthLong.takeIf { it > 0 } ?: state.assetSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                val buf = ByteArray(16384)
                activeConn.inputStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            downloaded += n
                            if (total > 0) {
                                val pct = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                onProgress(pct, "Descargando… ${(pct * 100f).toInt()}%")
                            } else {
                                onProgress(0.5f, "Descargando… ${downloaded / 1024} KB")
                            }
                        }
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (state.expectedSha256.isNotBlank() && !actualSha.equals(state.expectedSha256, ignoreCase = true)) {
                    runCatching { destFile.delete() }
                    return@withContext Result.failure(
                        SecurityException("SHA-256 inválido (esperado ${state.expectedSha256.take(12)}…, obtenido ${actualSha.take(12)}…)")
                    )
                }
                onProgress(1f, "Descarga verificada (SHA-256 OK)")
                Result.success(destFile)
            } finally {
                activeConn.disconnect()
            }
        } catch (e: Exception) {
            runCatching { destFile.delete() }
            Result.failure(e)
        }
    }

    /**
     * Abre el instalador del sistema para el APK descargado.
     * Devuelve true si se abrió el instalador, o false si redirigió a Ajustes para dar permiso.
     */
    fun launchInstaller(apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun fetchJsonObject(url: String): JSONObject? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "KAIROPlayer/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (conn.responseCode != 200) return null
            JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchJsonArray(url: String): JSONArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "KAIROPlayer/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (conn.responseCode != 200) return null
            JSONArray(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
        } finally {
            conn.disconnect()
        }
    }
}
