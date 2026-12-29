package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val tagName: String,
    val notes: String,
    val downloadUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val isPrerelease: Boolean
)

/**
 * Controlla gli aggiornamenti dalla "branch corrispondente":
 * - canale "test": pre-release per piattaforma (android-v*, tv-v*)
 * - canale "stable": release stabile senza suffisso
 * Scoped to the GitHub Releases of this project (no Play Store / store reinstall needed).
 */
object AppUpdater {
    private const val REPO = "Ludix45/StreamForge_Multiplatform"
    private const val RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=50"

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching { fetchUpdate() }.getOrNull()
    }

    private fun fetchUpdate(): UpdateInfo? {
        val releases = fetchReleases()
        val channel = BuildConfig.UPDATE_CHANNEL
        val tagPrefix = BuildConfig.UPDATE_TAG_PREFIX
        val kind = BuildConfig.UPDATE_ASSET_KIND

        var best: UpdateInfo? = null
        for (i in 0 until releases.length()) {
            val rel = releases.optJSONObject(i) ?: continue
            val tag = rel.optString("tag_name")
            val prerelease = rel.optBoolean("prerelease", false)
            val isChannelRelease = if (channel == "test") {
                tag.startsWith(tagPrefix)
            } else {
                !prerelease && !tag.startsWith("android-v") && !tag.startsWith("tv-v") &&
                    !tag.startsWith("desktop-v") && !tag.startsWith("webos-v")
            }
            if (!isChannelRelease) continue

            val asset = findAsset(rel.optJSONArray("assets"), kind) ?: continue
            // Nelle release stabili unificate il tag (es. 1.4.6) è la versione dell'app
            // principale, mentre TV può avere una versione propria nel nome asset.
            val version = extractVersion(asset.optString("name")).ifBlank { extractVersion(tag) }
            if (version.isBlank()) continue

            val candidate = UpdateInfo(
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

    private fun findAsset(assets: JSONArray?, kind: String): JSONObject? {
        if (assets == null) return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val isTv = name.contains("TV", ignoreCase = true)
            if (kind == "tv" && isTv) return asset
            if (kind != "tv" && !isTv) return asset
        }
        return null
    }

    private fun fetchReleases(): JSONArray {
        val conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "StreamForge-Updater/${BuildConfig.VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Scarica l'aggiornamento in modo incrementale: se esiste un download parziale
     * riprende dall'ultimo byte tramite header HTTP Range invece di ricominciare da zero.
     */
    suspend fun downloadUpdate(
        context: Context,
        info: UpdateInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val finalFile = File(dir, info.assetName)
        val partFile = File(dir, info.assetName + ".part")
        val existing = if (partFile.exists()) partFile.length() else 0L

        val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "StreamForge-Updater/${BuildConfig.VERSION_NAME}")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val code = conn.responseCode
            val append = code == HttpURLConnection.HTTP_PARTIAL && existing > 0
            if (code !in 200..299) error("HTTP $code")

            val total = when {
                append -> parseTotalFromContentRange(conn.getHeaderField("Content-Range"))
                    ?: (existing + conn.contentLengthLong)
                else -> conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            }
            var downloaded = if (append) existing else 0L
            if (!append) {
                // Il server non supporta Range (o il file parziale non è valido): riparte pulito.
                if (partFile.exists()) partFile.delete()
                onProgress(0L, total)
            } else {
                onProgress(downloaded, total)
            }

            conn.inputStream.use { input ->
                partFile.appendBytes(ByteArray(0))
                java.io.FileOutputStream(partFile, append).use { out ->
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

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        // es. "bytes 1000-2000/5000"
        return header.substringAfterLast('/', "").trim().toLongOrNull()
    }

    /**
     * Avvia l'installazione in-place dell'APK (aggiornamento dell'app esistente,
     * senza disinstallarla, quindi Room DB, preferiti e progressi restano intatti).
     * @return false se manca il permesso "installa app sconosciute" (ha aperto le impostazioni).
     */
    fun installUpdate(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}

internal fun extractVersion(raw: String): String =
    Regex("(\\d+(?:\\.\\d+)+)").find(raw)?.groupValues?.getOrNull(1) ?: ""

internal fun isNewerVersion(remote: String, current: String): Boolean {
    val r = parseVersion(remote)
    val c = parseVersion(current)
    val size = maxOf(r.size, c.size)
    for (i in 0 until size) {
        val rv = r.getOrElse(i) { 0 }
        val cv = c.getOrElse(i) { 0 }
        if (rv > cv) return true
        if (rv < cv) return false
    }
    return false
}

private fun parseVersion(v: String): List<Int> =
    extractVersion(v).split('.').mapNotNull { it.toIntOrNull() }
