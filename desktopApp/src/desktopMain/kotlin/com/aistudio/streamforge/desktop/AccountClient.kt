package com.aistudio.streamforge.desktop

import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.abs

data class AccountProfile(
    val id: Int,
    val username: String,
    val displayName: String,
    val email: String,
    val role: String
)

data class AccountSession(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val profile: AccountProfile
)

data class DeviceLoginChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String,
    val expiresAt: Long,
    val intervalSeconds: Int
)

class AccountException(message: String, val code: String = "", val status: Int = 0) : Exception(message)

/**
 * Cassetta sicura dei token del dispositivo.
 *
 * Windows: DPAPI (legata all'utente Windows corrente).
 * macOS: Portachiavi tramite `security`.
 * Linux: libsecret (`secret-tool`) se disponibile, altrimenti file cifrato AES-256-GCM
 * con chiave casuale locale a permessi 0600 (fallback documentato).
 */
private object AccountTokenVault {
    private const val SERVICE = "StreamForge Desktop Account"
    private val osName = System.getProperty("os.name", "").lowercase()
    private val userName = System.getProperty("user.name", "user").ifBlank { "user" }
    private val dataDir = File(System.getProperty("user.home"), ".streamforge/desktop")
    private val vaultFile = File(dataDir, "account.vault")
    private val keyFile = File(dataDir, "account.vault.key")
    private val random = SecureRandom()

    fun save(plain: String): Boolean {
        val data = plain.toByteArray(Charsets.UTF_8)
        val nativeSaved = runCatching {
            when {
                osName.contains("win") -> dpapiProtect(data)?.let { encrypted ->
                    writePrivate(vaultFile, "dpapi:" + Base64.getEncoder().encodeToString(encrypted))
                    true
                } ?: false
                osName.contains("mac") -> keychainSave(plain)
                osName.contains("linux") -> secretToolSave(plain)
                else -> false
            }
        }.getOrDefault(false)
        if (nativeSaved) {
            runCatching { vaultFile.delete() }
            return true
        }
        return runCatching { writePrivate(vaultFile, "aes:" + aesEncrypt(plain)); true }.getOrDefault(false)
    }

    fun load(): String? {
        val platformValue = runCatching {
            when {
                osName.contains("win") -> readFallback()
                osName.contains("mac") -> keychainLoad()
                osName.contains("linux") -> secretToolLoad()
                else -> null
            }
        }.getOrNull()
        if (!platformValue.isNullOrBlank()) return platformValue
        return runCatching { readFallback() }.getOrNull()
    }

    fun clear() {
        runCatching { vaultFile.delete() }
        runCatching {
            when {
                osName.contains("mac") -> runCommand(
                    "security", "delete-generic-password", "-a", userName, "-s", SERVICE
                )
                osName.contains("linux") -> runCommand(
                    "secret-tool", "clear", "service", "streamforge-desktop", "account", userName
                )
            }
        }
    }

    private fun readFallback(): String? {
        if (!vaultFile.isFile) return null
        val raw = vaultFile.readText().trim()
        if (raw.startsWith("dpapi:")) {
            val encrypted = runCatching { Base64.getDecoder().decode(raw.removePrefix("dpapi:")) }.getOrNull() ?: return null
            return dpapiUnprotect(encrypted)?.toString(Charsets.UTF_8)
        }
        if (raw.startsWith("aes:")) {
            return aesDecrypt(raw.removePrefix("aes:"))
        }
        return null
    }

    private fun writePrivate(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text)
        runCatching {
            val perms = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
            java.nio.file.Files.setPosixFilePermissions(file.toPath(), perms)
        }.onFailure {
            runCatching {
                file.setReadable(false, false)
                file.setWritable(false, false)
                file.setReadable(true, true)
                file.setWritable(true, true)
            }
        }
    }

    private fun key(): SecretKeySpec {
        dataDir.mkdirs()
        if (!keyFile.isFile || keyFile.length() < 32) {
            val bytes = ByteArray(32).also { random.nextBytes(it) }
            keyFile.writeBytes(bytes)
            writePrivate(keyFile, Base64.getEncoder().encodeToString(bytes))
            return SecretKeySpec(bytes, "AES")
        }
        val raw = runCatching { Base64.getDecoder().decode(keyFile.readText().trim()) }.getOrNull()
        val bytes = if (raw != null && raw.size >= 32) raw.copyOf(32) else keyFile.readBytes().copyOf(32)
        return SecretKeySpec(bytes, "AES")
    }

    private fun aesEncrypt(plain: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + encrypted)
    }

    private fun aesDecrypt(encoded: String): String? {
        return runCatching {
            val all = Base64.getDecoder().decode(encoded)
            if (all.size < 13) return null
            val iv = all.copyOfRange(0, 12)
            val data = all.copyOfRange(12, all.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    // --- macOS Keychain / Linux libsecret ---

    private fun keychainSave(value: String): Boolean =
        runCommand("security", "add-generic-password", "-U", "-a", userName, "-s", SERVICE, "-w", value) != null

    private fun keychainLoad(): String? =
        runCommand("security", "find-generic-password", "-a", userName, "-s", SERVICE, "-w")

    private fun secretToolSave(value: String): Boolean =
        runCommand(
            "secret-tool", "store", "--label=$SERVICE", "service", "streamforge-desktop", "account", userName,
            stdin = value
        ) != null

    private fun secretToolLoad(): String? =
        runCommand("secret-tool", "lookup", "service", "streamforge-desktop", "account", userName)

    private fun runCommand(vararg command: String, stdin: String? = null): String? {
        return runCatching {
            val process = ProcessBuilder(*command).start()
            if (stdin != null) {
                process.outputStream.use { it.write(stdin.toByteArray(Charsets.UTF_8)) }
            } else {
                process.outputStream.close()
            }
            val out = process.inputStream.bufferedReader().readText()
            process.errorStream.close()
            if (!process.waitFor(6, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() == 0) out.trim() else null
        }.getOrNull()
    }

    // --- Windows DPAPI ---

    private interface Crypt32Library : Library {
        fun CryptProtectData(
            pDataIn: DataBlob,
            szDataDescr: Pointer?,
            pOptionalEntropy: DataBlob?,
            pvReserved: Pointer?,
            pPromptStruct: Pointer?,
            dwFlags: Int,
            pDataOut: DataBlob
        ): Int

        fun CryptUnprotectData(
            pDataIn: DataBlob,
            ppszDataDescr: Pointer?,
            pOptionalEntropy: DataBlob?,
            pvReserved: Pointer?,
            pPromptStruct: Pointer?,
            dwFlags: Int,
            pDataOut: DataBlob
        ): Int

        fun LocalFree(hMem: Pointer?): Pointer?
    }

    @Structure.FieldOrder("cbData", "pbData")
    open class DataBlob : Structure() {
        @JvmField var cbData: Int = 0
        @JvmField var pbData: Pointer? = null
    }

    private val crypt32: Crypt32Library by lazy { Native.load("crypt32", Crypt32Library::class.java) }

    private fun blobFor(data: ByteArray): DataBlob {
        val memory = Memory(maxOf(1, data.size).toLong())
        if (data.isNotEmpty()) memory.write(0, data, 0, data.size)
        return DataBlob().apply {
            cbData = data.size
            pbData = memory
            write()
        }
    }

    private fun dpapiProtect(data: ByteArray): ByteArray? {
        return runCatching {
            val input = blobFor(data)
            val output = DataBlob()
            output.write()
            val ok = crypt32.CryptProtectData(input, null, null, null, null, 0x1, output)
            output.read()
            if (ok == 0) return null
            val outPtr = output.pbData ?: return null
            val result = outPtr.getByteArray(0, output.cbData)
            crypt32.LocalFree(outPtr)
            result
        }.getOrNull()
    }

    private fun dpapiUnprotect(data: ByteArray): ByteArray? {
        return runCatching {
            val input = blobFor(data)
            val output = DataBlob()
            output.write()
            val ok = crypt32.CryptUnprotectData(input, null, null, null, null, 0x1, output)
            output.read()
            if (ok == 0) return null
            val outPtr = output.pbData ?: return null
            val result = outPtr.getByteArray(0, output.cbData)
            crypt32.LocalFree(outPtr)
            result
        }.getOrNull()
    }
}

/**
 * Client account opzionale per il desktop. Non viene mai usato per la riproduzione:
 * senza account l'app continua a funzionare usando solo i dati locali.
 */
object DesktopAccountManager {
    private const val DEFAULT_BASE_URL = "https://loudix45.altervista.org"
    private const val GRANT_DEVICE = "urn:ietf:params:oauth:grant-type:device_code"
    private const val CLIENT_NAME = "StreamForge Desktop"
    private const val PREFS_KEY = "account_v1"

    private val baseUrl: String
        get() {
            val configured = (System.getProperty("STREAMFORGE_WEB_URL") ?: DEFAULT_BASE_URL).trim().trimEnd('/')
            require(configured.startsWith("https://")) { "STREAMFORGE_WEB_URL deve usare HTTPS." }
            return configured
        }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val refreshMutex = Mutex()
    private val syncMutex = Mutex()
    @Volatile private var current: AccountSession? = null
    @Volatile private var cachedServerFavorites: MutableSet<String>? = null
    private val recentProgressPushes = HashMap<String, Long>()

    fun currentSession(): AccountSession? = current

    fun restoreSession(): AccountSession? = synchronized(this) {
        if (current != null) return current
        val raw = AccountTokenVault.load() ?: return null
        val session = runCatching { parseStoredSession(JSONObject(raw)) }.getOrNull()
        current = session
        session
    }

    suspend fun startDeviceLogin(): DeviceLoginChallenge = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("client_name", CLIENT_NAME)
            .put("platform", platformName())
        val (status, response) = httpJson("POST", "device-start", payload, null)
        if (status !in 200..299) {
            throw AccountException(response.optString("error", "Impossibile avviare l'accesso."), response.optString("code"), status)
        }
        val expiresIn = response.optInt("expires_in", 600).coerceAtLeast(60)
        DeviceLoginChallenge(
            deviceCode = response.getString("device_code"),
            userCode = response.getString("user_code"),
            verificationUri = response.getString("verification_uri"),
            verificationUriComplete = response.optString("verification_uri_complete", response.getString("verification_uri")),
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L,
            intervalSeconds = response.optInt("interval", 5).coerceAtLeast(3)
        )
    }

    suspend fun pollDeviceLogin(
        challenge: DeviceLoginChallenge,
        isCancelled: () -> Boolean = { false }
    ): AccountSession = withContext(Dispatchers.IO) {
        var interval = challenge.intervalSeconds
        var networkErrors = 0
        while (!isCancelled()) {
            if (System.currentTimeMillis() >= challenge.expiresAt) {
                throw AccountException("Codice scaduto. Avvia di nuovo l'accesso dal dispositivo.", "expired_token")
            }
            val payload = JSONObject()
                .put("grant_type", GRANT_DEVICE)
                .put("device_code", challenge.deviceCode)
            try {
                val (status, response) = httpJson("POST", "device-token", payload, null)
                networkErrors = 0
                if (status in 200..299) {
                    val session = parseSessionResponse(response)
                    saveSession(session)
                    return@withContext session
                }
                val code = response.optString("code")
                if (code == "authorization_pending") {
                    delay(interval * 1000L)
                    continue
                }
                if (code == "slow_down") {
                    interval = (interval + 5).coerceAtMost(30)
                    delay(interval * 1000L)
                    continue
                }
                throw AccountException(
                    response.optString("error", "Accesso non riuscito."),
                    code,
                    status
                )
            } catch (e: AccountException) {
                throw e
            } catch (e: Exception) {
                networkErrors++
                if (networkErrors >= 4) {
                    throw AccountException("Connessione non disponibile. Controlla la rete e riprova.", "network")
                }
                delay(interval * 1000L)
            }
        }
        throw AccountException("Accesso annullato.", "cancelled")
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val session = current ?: restoreSession()
        if (session != null) {
            runCatching {
                val payload = JSONObject().put("refresh_token", session.refreshToken)
                httpJson("POST", "device-revoke", payload, session.accessToken)
            }
        }
        AccountTokenVault.clear()
        current = null
        cachedServerFavorites = null
        Unit
    }

    /**
     * Spinge la libreria locale sul server e unisce quella remota in locale.
     * Le voci locali non vengono mai cancellate da questa operazione.
     */
    suspend fun syncAll(): AccountSession = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val favorites = JSONArray()
            DesktopLibraryStore.favorites().forEach { entry ->
                favorites.put(serverItem(entry))
            }
            val progress = JSONArray()
            progressPayload().forEach { progress.put(it) }
            val payload = JSONObject()
                .put("favorites", favorites)
                .put("progress", progress)
            val state = authorizedJson("POST", "sync", payload)
            applyServerState(state)
            current ?: throw AccountException("Accedi di nuovo per sincronizzare.", "unauthenticated", 401)
        }
    }

    fun onFavoriteChanged(entry: LibraryEntry, isFavorite: Boolean) {
        if (current == null) return
        Thread {
            runCatching {
                val item = serverItem(entry)
                val id = item.getString("id")
                val known = cachedServerFavorites
                if (known != null && known.contains(id) == isFavorite) return@runCatching
                val response = authorizedJsonBlocking("POST", "favorite", JSONObject().put("item", item))
                cachedServerFavorites = response.optJSONArray("favorites")?.let { arr ->
                    val set = mutableSetOf<String>()
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.optString("id")?.let { set.add(it) }
                    }
                    set
                }
            }
        }.apply { isDaemon = true; name = "sf-account-favorite"; start() }
    }

    fun onProgressSaved(entry: LibraryEntry) {
        if (current == null) return
        val key = progressKey(entry)
        val now = System.currentTimeMillis()
        synchronized(recentProgressPushes) {
            val last = recentProgressPushes[key] ?: 0L
            if (now - last < 15_000L) return
            recentProgressPushes[key] = now
        }
        Thread {
            runCatching {
                authorizedJsonBlocking("POST", "progress", progressBody(entry))
            }
        }.apply { isDaemon = true; name = "sf-account-progress"; start() }
    }

    fun onContinueRemoved(entry: LibraryEntry) {
        if (current == null) return
        Thread {
            runCatching {
                val item = serverItem(entry)
                val body = JSONObject()
                    .put("item_id", item.getString("id"))
                    .put("season", if (entry.item.isMovie) 0 else (entry.seasonNumber ?: 1))
                    .put("episode", if (entry.item.isMovie) 0 else (entry.episode?.number ?: 1))
                authorizedJsonBlocking("POST", "progress-remove", body)
            }
        }.apply { isDaemon = true; name = "sf-account-remove"; start() }
    }

    fun onHistoryCleared() {
        if (current == null) return
        Thread {
            runCatching { authorizedJsonBlocking("POST", "history-clear", JSONObject()) }
        }.apply { isDaemon = true; name = "sf-account-clear"; start() }
    }

    private fun progressPayload(): List<JSONObject> {
        val newest = LinkedHashMap<String, LibraryEntry>()
        (DesktopLibraryStore.history() + DesktopLibraryStore.continueWatching()).forEach { entry ->
            val key = progressKey(entry)
            val existing = newest[key]
            if (existing == null || entry.timestamp > existing.timestamp) {
                newest[key] = entry
            }
        }
        return newest.values.map { progressBody(it) }
    }

    private fun progressKey(entry: LibraryEntry): String = listOf(
        entry.provider,
        entry.item.id.toString(),
        if (entry.item.isMovie) "0" else (entry.seasonNumber ?: 1).toString(),
        if (entry.item.isMovie) "0" else (entry.episode?.number ?: 1).toString()
    ).joinToString("|")

    private fun progressBody(entry: LibraryEntry): JSONObject {
        val isMovie = entry.item.isMovie
        return JSONObject()
            .put("item", serverItem(entry))
            .put("season", if (isMovie) 0 else (entry.seasonNumber ?: 1))
            .put("episode", if (isMovie) 0 else (entry.episode?.number ?: 1))
            .put("position", entry.resumePositionMs.coerceAtLeast(0L) / 1000.0)
            .put("duration", entry.durationMs.coerceAtLeast(0L) / 1000.0)
            .put("updated_at_ms", entry.timestamp)
    }

    private fun serverItem(entry: LibraryEntry): JSONObject {
        val item = entry.item
        val imdb = if (item.slug.startsWith("cinemeta:")) item.slug.removePrefix("cinemeta:") else ""
        val validImdb = if (Regex("^tt\\d{4,12}$").matches(imdb)) imdb else ""
        val id = if (validImdb.isNotEmpty()) validImdb else "desktop-${providerShort(entry.provider)}-${item.id}"
        return JSONObject()
            .put("id", id)
            .put("name", item.name)
            .put("kind", if (item.isMovie) "movie" else "series")
            .put("poster", item.posterUrl.orEmpty())
            .put("backdrop", item.backdropUrl.orEmpty())
            .put("summary", item.overview.orEmpty())
            .put("year", item.year.orEmpty())
            .put("rating", item.voteAverage?.takeIf { it > 0.0 }?.toString().orEmpty())
            .put("genres", JSONArray())
            .put("source", if (validImdb.isNotEmpty()) "catalog" else providerKey(entry.provider))
            .put("language", item.providerLanguage)
            .put("url", "")
            .put("subtitle", "")
    }

    private fun applyServerState(state: JSONObject) {
        val favoriteIds = mutableSetOf<String>()
        val favoriteEntries = ArrayList<LibraryEntry>()
        state.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                item.optString("id").takeIf { it.isNotBlank() }?.let { favoriteIds.add(it) }
                entryFromServerItem(item, 0, 0, 0.0, 0.0)?.let { favoriteEntries.add(it) }
            }
        }
        cachedServerFavorites = favoriteIds
        if (favoriteEntries.isNotEmpty()) {
            DesktopLibraryStore.addFavoritesIfMissing(favoriteEntries)
        }
        val progressEntries = ArrayList<LibraryEntry>()
        state.optJSONArray("progress")?.let { arr ->
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val item = row.optJSONObject("item") ?: continue
                val season = row.optInt("season", 0)
                val episode = row.optInt("episode", 0)
                val position = row.optDouble("position", 0.0)
                val duration = row.optDouble("duration", 0.0)
                val timestampMs = serverTimestampMs(row)
                entryFromServerItem(item, season, episode, position, duration, timestampMs)?.let { progressEntries.add(it) }
            }
        }
        if (progressEntries.isNotEmpty()) {
            DesktopLibraryStore.mergeServerProgress(progressEntries)
        }
    }

    private fun serverTimestampMs(row: JSONObject): Long {
        val direct = row.optLong("updated_at_ms", 0L)
        if (direct > 0L) return direct
        val raw = row.optString("updated_at", "").trim()
        if (raw.isEmpty()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(raw.replace('T', ' ').trimEnd('Z').substringBefore('.'))?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun entryFromServerItem(
        item: JSONObject,
        season: Int,
        episode: Int,
        positionSeconds: Double,
        durationSeconds: Double,
        timestampMs: Long = 0L
    ): LibraryEntry? {
        val idStr = item.optString("id").trim()
        val name = item.optString("name").trim()
        if (idStr.isEmpty() || name.isEmpty()) return null
        var mediaId: Long
        var slug = ""
        var provider = ProviderLabel.STREAMING_COMMUNITY.label
        if (Regex("^tt\\d{4,12}$").matches(idStr)) {
            mediaId = abs(idStr.removePrefix("tt").toLongOrNull() ?: idStr.hashCode().toLong()).coerceAtLeast(1L)
            slug = "cinemeta:$idStr"
        } else if (idStr.startsWith("desktop-")) {
            val parts = idStr.split('-', limit = 3)
            if (parts.size == 3) {
                provider = providerLabelFromShort(parts[1])
                mediaId = parts[2].toLongOrNull() ?: abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            } else {
                mediaId = abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            }
        } else {
            mediaId = abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            slug = idStr
            provider = providerLabelFromSource(item.optString("source"))
        }
        val kind = item.optString("kind", "movie")
        val type = if (kind == "series" || kind == "tv") "tv" else "movie"
        val rating = item.optString("rating").toDoubleOrNull()?.takeIf { it > 0.0 }
        val media = MediaItem(
            id = mediaId,
            name = name,
            type = type,
            slug = slug,
            posterUrl = item.optString("poster").takeIf { it.isNotBlank() },
            year = item.optString("year").takeIf { it.isNotBlank() },
            providerLanguage = item.optString("language", "it").let { if (it == "en") "en" else "it" },
            overview = item.optString("summary").takeIf { it.isNotBlank() },
            backdropUrl = item.optString("backdrop").takeIf { it.isNotBlank() },
            voteAverage = rating
        )
        val isSeries = type == "tv"
        val ep = if (isSeries && season > 0 && episode > 0) {
            Episode(episode.toLong(), episode, "Episodio $episode")
        } else null
        return LibraryEntry(
            provider = provider,
            item = media,
            seasonNumber = if (isSeries && season > 0) season else null,
            episode = ep,
            resumePositionMs = (positionSeconds * 1000.0).toLong().coerceAtLeast(0L),
            durationMs = (durationSeconds * 1000.0).toLong().coerceAtLeast(0L),
            timestamp = timestampMs
        )
    }

    private enum class ProviderLabel(val label: String, val short: String, val key: String) {
        STREAMING_COMMUNITY("StreamingCommunity", "SC", "streamingcommunity"),
        ANIME_UNITY("AnimeUnity", "AU", "animeunity"),
        ANIME_WORLD("AnimeWorld", "AW", "animeworld"),
        EURO_STREAMING("EuroStreaming", "ES", "eurostreaming"),
        CINEZO("Cinezo", "CZ", "cinezo")
    }

    private fun providerShort(provider: String): String =
        ProviderLabel.entries.firstOrNull { it.label == provider }?.short ?: "SC"

    private fun providerKey(provider: String): String =
        ProviderLabel.entries.firstOrNull { it.label == provider }?.key ?: "streamingcommunity"

    private fun providerLabelFromShort(short: String): String =
        ProviderLabel.entries.firstOrNull { it.short == short }?.label ?: ProviderLabel.STREAMING_COMMUNITY.label

    private fun providerLabelFromSource(source: String): String =
        ProviderLabel.entries.firstOrNull { it.key == source.lowercase() }?.label ?: ProviderLabel.STREAMING_COMMUNITY.label

    private fun platformName(): String {
        val os = System.getProperty("os.name", "").lowercase()
        return when {
            os.contains("win") -> "windows"
            os.contains("mac") -> "macos"
            os.contains("linux") -> "linux"
            else -> "desktop"
        }
    }

    private fun authorizedJsonBlocking(method: String, action: String, body: JSONObject? = null): JSONObject =
        runBlocking(Dispatchers.IO) { authorizedJson(method, action, body) }

    private suspend fun authorizedJson(method: String, action: String, body: JSONObject? = null): JSONObject {
        var session = current ?: restoreSession()
            ?: throw AccountException("Accedi per usare l'account StreamForge.", "unauthenticated", 401)
        if (System.currentTimeMillis() >= session.accessExpiresAt - 30_000L) {
            session = refreshSession(session)
        }
        var (status, response) = httpJson(method, action, body, session.accessToken)
        if (status == 401) {
            val code = response.optString("code")
            if (code == "token_expired" || code == "token_invalid") {
                val refreshed = refreshSession(session)
                val retry = httpJson(method, action, body, refreshed.accessToken)
                status = retry.first
                response = retry.second
            }
        }
        if (status !in 200..299) {
            if (status == 401) {
                AccountTokenVault.clear()
                current = null
                throw AccountException("Sessione account scaduta. Accedi di nuovo.", "unauthenticated", 401)
            }
            throw AccountException(response.optString("error", "Operazione non riuscita."), response.optString("code"), status)
        }
        return response
    }

    private suspend fun refreshSession(expect: AccountSession? = null): AccountSession = refreshMutex.withLock {
        val stored = current ?: restoreSession() ?: expect
        if (expect != null && stored != null && stored.accessToken != expect.accessToken &&
            stored.accessExpiresAt > System.currentTimeMillis() + 30_000L
        ) {
            return@withLock stored
        }
        val session = stored ?: throw AccountException("Accedi per usare l'account StreamForge.", "unauthenticated", 401)
        val payload = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", session.refreshToken)
        val (status, response) = withContext(Dispatchers.IO) { httpJson("POST", "device-token", payload, null) }
        if (status !in 200..299) {
            AccountTokenVault.clear()
            current = null
            throw AccountException("Sessione account scaduta. Accedi di nuovo.", "unauthenticated", 401)
        }
        val refreshed = parseSessionResponse(response)
        saveSession(refreshed)
        refreshed
    }

    private fun parseSessionResponse(obj: JSONObject): AccountSession {
        val access = obj.optString("access_token")
        val refresh = obj.optString("refresh_token")
        if (!Regex("^[a-f0-9]{64}$").matches(access) || !Regex("^[a-f0-9]{64}$").matches(refresh)) {
            throw AccountException("Risposta di autenticazione non valida.")
        }
        val user = obj.optJSONObject("user")
        val profile = AccountProfile(
            id = user?.optInt("id", 0) ?: 0,
            username = user?.optString("username", "account").orEmpty().ifBlank { "account" },
            displayName = user?.optString("display_name", "").orEmpty().ifBlank { user?.optString("username", "Account").orEmpty() },
            email = user?.optString("email", "").orEmpty(),
            role = user?.optString("role", "user").orEmpty().ifBlank { "user" }
        )
        val ttlSeconds = obj.optInt("expires_in", 900).coerceAtLeast(60)
        return AccountSession(
            accessToken = access,
            refreshToken = refresh,
            accessExpiresAt = System.currentTimeMillis() + ttlSeconds * 1000L,
            profile = profile
        )
    }

    private fun saveSession(session: AccountSession) {
        current = session
        val json = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.accessExpiresAt)
            .put("user", JSONObject()
                .put("id", session.profile.id)
                .put("username", session.profile.username)
                .put("display_name", session.profile.displayName)
                .put("email", session.profile.email)
                .put("role", session.profile.role))
        AccountTokenVault.save(json.toString())
    }

    private fun parseStoredSession(json: JSONObject): AccountSession? {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (!Regex("^[a-f0-9]{64}$").matches(access) || !Regex("^[a-f0-9]{64}$").matches(refresh)) return null
        val user = json.optJSONObject("user")
        return AccountSession(
            accessToken = access,
            refreshToken = refresh,
            accessExpiresAt = json.optLong("expires_at", 0L),
            profile = AccountProfile(
                id = user?.optInt("id", 0) ?: 0,
                username = user?.optString("username", "account").orEmpty().ifBlank { "account" },
                displayName = user?.optString("display_name", "").orEmpty().ifBlank { user?.optString("username", "Account").orEmpty() },
                email = user?.optString("email", "").orEmpty(),
                role = user?.optString("role", "user").orEmpty().ifBlank { "user" }
            )
        )
    }

    private fun httpJson(
        method: String,
        action: String,
        body: JSONObject? = null,
        bearer: String?
    ): Pair<Int, JSONObject> {
        val encodedAction = URLEncoder.encode(action, "UTF-8")
        val builder = Request.Builder()
            .url("$baseUrl/api.php?action=$encodedAction")
            .header("Accept", "application/json")
            .header("User-Agent", "StreamForge-Desktop/1.4.9")
        if (bearer != null) {
            builder.header("Authorization", "Bearer $bearer")
        }
        if (method == "POST") {
            builder.post((body ?: JSONObject()).toString().toRequestBody(jsonMedia))
        } else {
            builder.get()
        }
        http.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse {
                JSONObject().put("error", "Risposta non valida dal server.")
            }
            return response.code to json
        }
    }
}
