package com.aistudio.streamforge.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class DesktopUpdateInfo(
    val versionName: String,
    val tagName: String,
    val notes: String,
    val downloadUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val isPrerelease: Boolean
)

/**
 * Aggiornamenti Desktop dalla branch corrispondente (GitHub Releases):
 * - canale "test" -> pre-release desktop-v*
 * - canale "stable" -> release stabile
 * Il download riprende da dove si era interrotto (HTTP Range) e l'installer
 * aggiorna in-place conservando impostazioni, preferiti e cronologia.
 */
object DesktopUpdater {
    private const val REPO = "Ludix45/StreamForge_Multiplatform"
    private const val RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=50"
    const val CURRENT_VERSION = "1.4.8"

    val currentVersion: String get() = System.getProperty("APP_VERSION")?.takeIf { it.isNotBlank() } ?: CURRENT_VERSION

    private fun channel(): String =
        System.getProperty("UPDATE_CHANNEL")?.takeIf { it.isNotBlank() } ?: "stable"

    suspend fun checkForUpdate(): DesktopUpdateInfo? = withContext(Dispatchers.IO) {
        runCatching { fetchUpdate() }.getOrNull()
    }

    private fun fetchUpdate(): DesktopUpdateInfo? {
        val releases = fetchReleases()
        val channel = channel()
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val wantedExt = when {
            os.contains("win") -> ".msi"
            os.contains("mac") || os.contains("darwin") -> ".dmg"
            else -> ".deb"
        }

        var best: DesktopUpdateInfo? = null
        for (i in 0 until releases.length()) {
            val rel = releases.optJSONObject(i) ?: continue
            val tag = rel.optString("tag_name")
            val prerelease = rel.optBoolean("prerelease", false)
            val isChannelRelease = if (channel == "test") {
                tag.startsWith("desktop-v")
            } else {
                !prerelease && !tag.startsWith("android-v") && !tag.startsWith("tv-v") &&
                    !tag.startsWith("desktop-v") && !tag.startsWith("webos-v")
            }
            if (!isChannelRelease) continue

            val asset = findAsset(rel.optJSONArray("assets"), wantedExt) ?: continue
            // Nelle release stabili unificate il tag (es. 1.4.6) è la versione dell'app
            // principale, mentre TV/webOS possono avere una versione propria nel nome asset.
            val version = extractVersion(asset.optString("name")).ifBlank { extractVersion(tag) }
            if (version.isBlank()) continue

            val candidate = DesktopUpdateInfo(
                versionName = version,
                tagName = tag,
                notes = rel.optString("body").trim(),
                downloadUrl = asset.optString("browser_download_url"),
                assetName = asset.optString("name"),
                sizeBytes = asset.optLong("size", 0L),
                isPrerelease = prerelease
            )
            if (!isNewerVersion(candidate.versionName, currentVersion)) continue
            if (best == null || isNewerVersion(candidate.versionName, best!!.versionName)) {
                best = candidate
            }
        }
        return best
    }

    private fun findAsset(assets: JSONArray?, ext: String): JSONObject? {
        if (assets == null) return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(ext, ignoreCase = true)) return asset
        }
        return null
    }

    private fun fetchReleases(): JSONArray {
        val conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "StreamForge-Desktop-Updater/$currentVersion")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    /** Download riprendibile (HTTP Range) dell'installer nella cache locale. */
    suspend fun downloadUpdate(
        info: DesktopUpdateInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(System.getProperty("user.home"), ".streamforge/updates").apply { mkdirs() }
        val finalFile = File(dir, info.assetName)
        val partFile = File(dir, info.assetName + ".part")
        val existing = if (partFile.exists()) partFile.length() else 0L

        val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "StreamForge-Desktop-Updater/$currentVersion")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val code = conn.responseCode
            val append = code == HttpURLConnection.HTTP_PARTIAL && existing > 0
            if (code !in 200..299) error("HTTP $code")

            val total = if (append) {
                conn.getHeaderField("Content-Range")?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
                    ?: (existing + conn.contentLengthLong)
            } else {
                conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            }
            var downloaded = if (append) existing else 0L
            if (!append) {
                if (partFile.exists()) partFile.delete()
            }
            onProgress(downloaded, total)

            conn.inputStream.use { input ->
                FileOutputStream(partFile, append).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile
        } finally {
            conn.disconnect()
        }
    }

    /** Avvia l'installer in-place (MSI su Windows, DEB/DMG su Linux/macOS). */
    fun launchInstaller(file: File): Boolean = runCatching {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.contains("win") -> {
                ProcessBuilder("msiexec", "/i", file.absolutePath).start()
            }
            file.name.endsWith(".deb", ignoreCase = true) -> {
                try {
                    ProcessBuilder("pkexec", "dpkg", "-i", file.absolutePath).start()
                } catch (_: Exception) {
                    Desktop.getDesktop().open(file)
                }
            }
            else -> Desktop.getDesktop().open(file)
        }
        true
    }.getOrDefault(false)
}

private fun extractVersion(raw: String): String =
    Regex("(\\d+(?:\\.\\d+)+)").find(raw)?.groupValues?.getOrNull(1) ?: ""

private fun isNewerVersion(remote: String, current: String): Boolean {
    val r = extractVersion(remote).split('.').mapNotNull { it.toIntOrNull() }
    val c = extractVersion(current).split('.').mapNotNull { it.toIntOrNull() }
    val size = maxOf(r.size, c.size)
    for (i in 0 until size) {
        val rv = r.getOrElse(i) { 0 }
        val cv = c.getOrElse(i) { 0 }
        if (rv > cv) return true
        if (rv < cv) return false
    }
    return false
}
