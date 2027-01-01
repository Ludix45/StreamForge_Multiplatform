package com.example.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AndroidAccountProfile(
    val id: Int,
    val username: String,
    val displayName: String,
    val email: String,
    val role: String
)

data class AndroidAccountSession(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val profile: AndroidAccountProfile
)

data class AndroidDeviceChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String,
    val expiresAt: Long,
    val intervalSeconds: Int
)

class AndroidAccountException(message: String, val code: String = "", val status: Int = 0) : Exception(message)

/**
 * Cassetta dei token Android: AES-256-GCM con chiave non esportabile generata
 * nell'Android Keystore; il ciphertext è salvato nelle SharedPreferences private.
 */
private object AndroidTokenVault {
    private const val PREFS = "sf_account_vault"
    private const val KEY_ALIAS = "streamforge_account_vault_v1"
    private const val IV = "iv"
    private const val CT = "ct"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    fun save(context: Context, plain: String): Boolean = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        prefs(context).edit()
            .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(CT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .apply()
        true
    }.getOrDefault(false)

    fun load(context: Context): String? = runCatching {
        val p = prefs(context)
        val iv = p.getString(IV, null) ?: return null
        val ct = p.getString(CT, null) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKey(),
            GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
        )
        String(cipher.doFinal(Base64.decode(ct, Base64.NO_WRAP)), Charsets.UTF_8)
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { prefs(context).edit().clear().apply() }
    }
}

/**
 * Client account opzionale per Android mobile/TV. Condivide lo stesso backend
 * OAuth 2.0 Device Authorization Grant del desktop; non viene mai usato per la
 * riproduzione, quindi l'app resta pienamente funzionante offline/senza account.
 */
object AndroidAccountManager {
    private const val BASE_URL = "https://loudix45.altervista.org"
    private const val GRANT_DEVICE = "urn:ietf:params:oauth:grant-type:device_code"
    private const val CLIENT_NAME = "StreamForge Mobile"

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val refreshMutex = Mutex()
    @Volatile private var appContext: Context? = null
    @Volatile private var current: AndroidAccountSession? = null
    @Volatile private var cachedServerFavorites: MutableSet<String>? = null
    private val recentProgress = HashMap<String, Long>()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun currentSession(): AndroidAccountSession? = current

    fun restoreSession(): AndroidAccountSession? {
        val ctx = appContext ?: return null
        if (current != null) return current
        val raw = AndroidTokenVault.load(ctx) ?: return null
        val session = runCatching { parseStoredSession(JSONObject(raw)) }.getOrNull()
        if (session == null) {
            AndroidTokenVault.clear(ctx)
            return null
        }
        current = session
        return session
    }

    suspend fun startDeviceLogin(): AndroidDeviceChallenge = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("client_name", CLIENT_NAME)
            .put("platform", "android")
        val (status, response) = httpJson("POST", "device-start", payload, null)
        if (status !in 200..299) {
            throw AndroidAccountException(response.optString("error", "Impossibile avviare l'accesso."), response.optString("code"), status)
        }
        val expiresIn = response.optInt("expires_in", 600).coerceAtLeast(60)
        AndroidDeviceChallenge(
            deviceCode = response.getString("device_code"),
            userCode = response.getString("user_code"),
            verificationUri = response.getString("verification_uri"),
            verificationUriComplete = response.optString("verification_uri_complete", response.getString("verification_uri")),
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L,
            intervalSeconds = response.optInt("interval", 5).coerceAtLeast(3)
        )
    }

    suspend fun pollDeviceLogin(
        challenge: AndroidDeviceChallenge,
        isCancelled: () -> Boolean = { false }
    ): AndroidAccountSession = withContext(Dispatchers.IO) {
        var interval = challenge.intervalSeconds
        var networkErrors = 0
        while (!isCancelled()) {
            if (System.currentTimeMillis() >= challenge.expiresAt) {
                throw AndroidAccountException("Codice scaduto. Avvia di nuovo l'accesso dal dispositivo.", "expired_token")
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
                throw AndroidAccountException(response.optString("error", "Accesso non riuscito."), code, status)
            } catch (e: AndroidAccountException) {
                throw e
            } catch (e: Exception) {
                networkErrors++
                if (networkErrors >= 4) {
                    throw AndroidAccountException("Connessione non disponibile. Controlla la rete e riprova.", "network")
                }
                delay(interval * 1000L)
            }
        }
        throw AndroidAccountException("Accesso annullato.", "cancelled")
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val session = current ?: restoreSession()
        if (session != null) {
            runCatching {
                val payload = JSONObject().put("refresh_token", session.refreshToken)
                httpJson("POST", "device-revoke", payload, session.accessToken)
            }
        }
        appContext?.let { AndroidTokenVault.clear(it) }
        current = null
        cachedServerFavorites = null
        Unit
    }

    suspend fun sync(favorites: JSONArray, progress: JSONArray): JSONObject = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("favorites", favorites)
            .put("progress", progress)
        val state = authorizedJson("POST", "sync", payload)
        val set = mutableSetOf<String>()
        state.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let { set.add(it) }
            }
        }
        cachedServerFavorites = set
        state
    }

    suspend fun setFavorite(item: JSONObject, desired: Boolean) = withContext(Dispatchers.IO) {
        if (current == null) return@withContext
        val id = item.optString("id")
        val known = cachedServerFavorites
        if (known != null && known.contains(id) == desired) return@withContext
        runCatching {
            val response = authorizedJson("POST", "favorite", JSONObject().put("item", item))
            cachedServerFavorites = response.optJSONArray("favorites")?.let { arr ->
                val set = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.optString("id")?.let { set.add(it) }
                }
                set
            }
        }
    }

    suspend fun pushProgress(body: JSONObject) = withContext(Dispatchers.IO) {
        if (current == null) return@withContext
        val item = body.optJSONObject("item")
        val key = listOf(
            item?.optString("id").orEmpty(),
            body.optInt("season", 0).toString(),
            body.optInt("episode", 0).toString()
        ).joinToString("|")
        var skip = false
        synchronized(recentProgress) {
            val now = System.currentTimeMillis()
            if (now - (recentProgress[key] ?: 0L) < 15_000L) {
                skip = true
            } else {
                recentProgress[key] = now
            }
        }
        if (skip) return@withContext
        runCatching { authorizedJson("POST", "progress", body) }
    }

    suspend fun removeProgress(itemId: String, season: Int, episode: Int) = withContext(Dispatchers.IO) {
        if (current == null) return@withContext
        runCatching {
            authorizedJson(
                "POST",
                "progress-remove",
                JSONObject().put("item_id", itemId).put("season", season).put("episode", episode)
            )
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        if (current == null) return@withContext
        runCatching { authorizedJson("POST", "history-clear", JSONObject()) }
    }

    private suspend fun authorizedJson(method: String, action: String, body: JSONObject? = null): JSONObject {
        var session = current ?: restoreSession()
            ?: throw AndroidAccountException("Accedi per usare l'account StreamForge.", "unauthenticated", 401)
        if (System.currentTimeMillis() >= session.accessExpiresAt - 30_000L) {
            session = refreshSession(session)
        }
        var (status, response) = withContext(Dispatchers.IO) { httpJson(method, action, body, session.accessToken) }
        if (status == 401) {
            val code = response.optString("code")
            if (code == "token_expired" || code == "token_invalid") {
                val refreshed = refreshSession(session)
                val retry = withContext(Dispatchers.IO) { httpJson(method, action, body, refreshed.accessToken) }
                status = retry.first
                response = retry.second
            }
        }
        if (status !in 200..299) {
            if (status == 401) {
                appContext?.let { AndroidTokenVault.clear(it) }
                current = null
                throw AndroidAccountException("Sessione account scaduta. Accedi di nuovo.", "unauthenticated", 401)
            }
            throw AndroidAccountException(response.optString("error", "Operazione non riuscita."), response.optString("code"), status)
        }
        return response
    }

    private suspend fun refreshSession(expect: AndroidAccountSession? = null): AndroidAccountSession = refreshMutex.withLock {
        val stored = current ?: restoreSession() ?: expect
        if (expect != null && stored != null && stored.accessToken != expect.accessToken &&
            stored.accessExpiresAt > System.currentTimeMillis() + 30_000L
        ) {
            return@withLock stored
        }
        val session = stored ?: throw AndroidAccountException("Accedi per usare l'account StreamForge.", "unauthenticated", 401)
        val payload = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", session.refreshToken)
        val (status, response) = withContext(Dispatchers.IO) { httpJson("POST", "device-token", payload, null) }
        if (status !in 200..299) {
            appContext?.let { AndroidTokenVault.clear(it) }
            current = null
            throw AndroidAccountException("Sessione account scaduta. Accedi di nuovo.", "unauthenticated", 401)
        }
        val refreshed = parseSessionResponse(response)
        saveSession(refreshed)
        refreshed
    }

    private fun parseSessionResponse(obj: JSONObject): AndroidAccountSession {
        val access = obj.optString("access_token")
        val refresh = obj.optString("refresh_token")
        if (!Regex("^[a-f0-9]{64}$").matches(access) || !Regex("^[a-f0-9]{64}$").matches(refresh)) {
            throw AndroidAccountException("Risposta di autenticazione non valida.")
        }
        val user = obj.optJSONObject("user")
        val profile = AndroidAccountProfile(
            id = user?.optInt("id", 0) ?: 0,
            username = user?.optString("username", "account").orEmpty().ifBlank { "account" },
            displayName = user?.optString("display_name", "").orEmpty().ifBlank { user?.optString("username", "Account").orEmpty() },
            email = user?.optString("email", "").orEmpty(),
            role = user?.optString("role", "user").orEmpty().ifBlank { "user" }
        )
        val ttl = obj.optInt("expires_in", 900).coerceAtLeast(60)
        return AndroidAccountSession(
            accessToken = access,
            refreshToken = refresh,
            accessExpiresAt = System.currentTimeMillis() + ttl * 1000L,
            profile = profile
        )
    }

    private fun saveSession(session: AndroidAccountSession) {
        current = session
        val ctx = appContext ?: return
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
        AndroidTokenVault.save(ctx, json.toString())
    }

    private fun parseStoredSession(json: JSONObject): AndroidAccountSession? {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (!Regex("^[a-f0-9]{64}$").matches(access) || !Regex("^[a-f0-9]{64}$").matches(refresh)) return null
        val user = json.optJSONObject("user")
        return AndroidAccountSession(
            accessToken = access,
            refreshToken = refresh,
            accessExpiresAt = json.optLong("expires_at", 0L),
            profile = AndroidAccountProfile(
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
        body: JSONObject?,
        bearer: String?
    ): Pair<Int, JSONObject> {
        val url = "$BASE_URL/api.php?action=" + URLEncoder.encode(action, "UTF-8")
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "StreamForge-Android/1.4.8")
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
