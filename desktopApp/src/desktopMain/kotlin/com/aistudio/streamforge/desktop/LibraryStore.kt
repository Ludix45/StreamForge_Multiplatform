package com.aistudio.streamforge.desktop

import com.example.data.model.Episode
import com.example.data.model.MediaItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.prefs.Preferences

/** A serialisable library entry, stored locally and independently from Android Room. */
data class LibraryEntry(
    val provider: String,
    val item: MediaItem,
    val seasonNumber: Int? = null,
    val episode: Episode? = null,
    /** Last confirmed playback time in milliseconds. */
    val resumePositionMs: Long = 0L,
    /** Total duration in milliseconds. */
    val durationMs: Long = 0L,
    /** Ultimo aggiornamento (epoch ms), usato per unire i progressi tra dispositivi. */
    val timestamp: Long = 0L,
)

/** Progress saved for a single episode. */
data class EpisodeProgressInfo(
    val positionMs: Long,
    val durationMs: Long,
    val timestampMs: Long = 0L
) {
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val isCompleted: Boolean
        get() = durationMs > 0L && (positionMs >= durationMs - 5_000L || fraction >= 0.95f)
}

/**
 * Small desktop persistence layer for library metadata and user settings.
 * Never stores stream URLs, tokens, credentials, or cookies.
 */
object DesktopLibraryStore {
    private val preferences = Preferences.userRoot().node("com/aistudio/streamforge/desktop")
    private const val FAVORITES = "favorites"
    private const val CONTINUE = "continue"
    private const val HISTORY = "history"
    private const val RECENT_SEARCHES = "recent_searches"
    private const val APP_LANGUAGE = "app_language"
    private const val PROVIDER_LANGUAGE = "provider_language"
    private const val SUBTITLE_LANGUAGE = "subtitle_language"
    private const val ONBOARDING_DONE = "onboarding_completed"
    private const val EPISODE_PROGRESS = "episode_progress"

    /**
     * Java Preferences rifiuta valori oltre 8192 caratteri lanciando
     * IllegalArgumentException con l'intero valore nel messaggio: la cronologia
     * superava il limite e bloccava il salvataggio/avvio della riproduzione.
     * Le liste grandi vivono quindi su file JSON in ~/.streamforge/desktop, con
     * migrazione automatica dai vecchi valori salvati nelle Preferences.
     */
    private val dataDir: File by lazy {
        File(System.getProperty("user.home"), ".streamforge/desktop").apply { mkdirs() }
    }

    private fun fileFor(key: String) = File(dataDir, "$key.json")

    private fun readRaw(key: String): String? {
        val file = fileFor(key)
        if (file.isFile) {
            return runCatching { file.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
        }
        val legacy = runCatching { preferences.get(key, null) }.getOrNull()
        if (!legacy.isNullOrBlank()) {
            if (writeRaw(key, legacy)) runCatching { preferences.remove(key) }
            return legacy
        }
        return null
    }

    private fun writeRaw(key: String, value: String): Boolean = runCatching {
        dataDir.mkdirs()
        val file = fileFor(key)
        val tmp = File(dataDir, "$key.tmp")
        tmp.writeText(value)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun favorites(): List<LibraryEntry> = read(FAVORITES)
    fun continueWatching(): List<LibraryEntry> = read(CONTINUE)
    fun history(): List<LibraryEntry> = read(HISTORY)
    fun isFavorite(provider: String, item: MediaItem): Boolean =
        favorites().any { it.provider == provider && it.item.id == item.id }

    fun toggleFavorite(entry: LibraryEntry) {
        val items = favorites().toMutableList()
        val index = items.indexOfFirst { it.provider == entry.provider && it.item.id == entry.item.id }
        if (index >= 0) items.removeAt(index) else items.add(0, entry.copy(seasonNumber = null, episode = null))
        write(FAVORITES, items)
    }

    fun saveProgress(entry: LibraryEntry): LibraryEntry {
        val stamped = entry.copy(timestamp = System.currentTimeMillis())
        runCatching {
            // Save per-episode progress when playing a series episode.
            val episode = stamped.episode
            val season = stamped.seasonNumber
            if (episode != null && season != null) {
                val existing = episodeProgress(stamped.provider, stamped.item.id, season, episode.id)
                // Non azzerare subito un episodio già completato quando lo si riapre da zero.
                if (existing == null || stamped.durationMs > 0L || stamped.resumePositionMs > 0L) {
                    putEpisodeProgress(stamped.provider, stamped.item.id, season, episode.id, stamped.resumePositionMs, stamped.durationMs, stamped.timestamp)
                }
            }

            // Save to continue watching (last per item)
            val items = continueWatching()
                .filterNot { it.provider == stamped.provider && it.item.id == stamped.item.id }
                .toMutableList()
            items.add(0, stamped)
            write(CONTINUE, items.take(40))

            // Save to history: aggiorna l'entry esistente per titolo/episodio invece
            // di aggiungere un duplicato a ogni tick di avanzamento.
            val historyItems = history()
                .filterNot { entryIdentity(it) == entryIdentity(stamped) }
                .toMutableList()
            historyItems.add(0, stamped)
            write(HISTORY, historyItems.take(120))
        }
        return stamped
    }

    private fun entryIdentity(entry: LibraryEntry): String = listOf(
        entry.provider,
        entry.item.id.toString(),
        entry.seasonNumber?.toString() ?: "-",
        entry.episode?.id?.toString() ?: "-"
    ).joinToString("|")

    private fun episodeProgressRoot(): JSONObject = runCatching {
        JSONObject(readRaw(EPISODE_PROGRESS) ?: "{}")
    }.getOrDefault(JSONObject())

    fun episodeProgress(provider: String, mediaId: Long, seasonNumber: Int?, episodeId: Long?): EpisodeProgressInfo? {
        if (seasonNumber == null || episodeId == null) return null
        return runCatching {
            val root = episodeProgressRoot()
            val key = episodeKey(provider, mediaId, seasonNumber, episodeId)
            if (!root.has(key)) return null
            val obj = root.getJSONObject(key)
            EpisodeProgressInfo(obj.optLong("position", 0L), obj.optLong("duration", 0L), obj.optLong("timestamp", 0L))
        }.getOrNull()
    }

    fun episodeProgressForSeason(provider: String, mediaId: Long, seasonNumber: Int?): Map<Long, EpisodeProgressInfo> {
        if (seasonNumber == null) return emptyMap()
        return runCatching {
            val root = episodeProgressRoot()
            val prefix = "$provider|$mediaId|$seasonNumber|"
            val result = mutableMapOf<Long, EpisodeProgressInfo>()
            root.keys().forEach { key ->
                if (key.startsWith(prefix)) {
                    val episodeId = key.removePrefix(prefix).toLongOrNull()
                    if (episodeId != null) {
                        val obj = root.getJSONObject(key)
                        result[episodeId] = EpisodeProgressInfo(obj.optLong("position", 0L), obj.optLong("duration", 0L), obj.optLong("timestamp", 0L))
                    }
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    /** Position to resume from for this entry: completed content restarts at zero. */
    fun normalizedResumePosition(entry: LibraryEntry): Long {
        val episode = entry.episode
        val season = entry.seasonNumber
        if (episode != null && season != null) {
            val saved = episodeProgress(entry.provider, entry.item.id, season, episode.id)
            return when {
                saved != null && saved.isCompleted -> 0L
                entry.resumePositionMs > 0L -> entry.resumePositionMs
                saved != null -> saved.positionMs
                else -> 0L
            }
        }
        val saved = continueWatching().firstOrNull { it.provider == entry.provider && it.item.id == entry.item.id }
        return when {
            saved != null && saved.durationMs > 0L && isCompleted(saved.resumePositionMs, saved.durationMs) -> 0L
            entry.resumePositionMs > 0L -> entry.resumePositionMs
            saved != null && saved.episode == null -> saved.resumePositionMs
            else -> 0L
        }
    }

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0L && (positionMs >= durationMs - 5_000L || positionMs.toFloat() / durationMs.toFloat() >= 0.95f)

    private fun episodeKey(provider: String, mediaId: Long, seasonNumber: Int, episodeId: Long): String =
        "$provider|$mediaId|$seasonNumber|$episodeId"

    private fun putEpisodeProgress(
        provider: String,
        mediaId: Long,
        seasonNumber: Int,
        episodeId: Long,
        positionMs: Long,
        durationMs: Long,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        runCatching {
            val root = episodeProgressRoot()
            root.put(episodeKey(provider, mediaId, seasonNumber, episodeId), JSONObject().apply {
                put("position", positionMs)
                put("duration", durationMs)
                put("timestamp", timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis())
            })
            writeRaw(EPISODE_PROGRESS, root.toString())
        }
    }

    fun clearHistory() {
        write(HISTORY, emptyList())
        write(CONTINUE, emptyList())
    }

    fun removeContinue(entry: LibraryEntry) = write(
        CONTINUE,
        continueWatching().filterNot { it.provider == entry.provider && it.item.id == entry.item.id }
    )

    /** Aggiunge i preferiti sincronizzati dall'account solo se non già presenti in locale. */
    fun addFavoritesIfMissing(entries: List<LibraryEntry>) {
        runCatching {
            val current = favorites().toMutableList()
            var changed = false
            entries.forEach { entry ->
                if (current.none { it.provider == entry.provider && it.item.id == entry.item.id }) {
                    current.add(entry.copy(seasonNumber = null, episode = null))
                    changed = true
                }
            }
            if (changed) write(FAVORITES, current)
        }
    }

    /**
     * Unisce i progressi remoti confrontando i timestamp: aggiorna un episodio o
     * l'ultimo episodio da riprendere solo se il server è più recente del locale.
     */
    fun mergeServerProgress(entries: List<LibraryEntry>) {
        runCatching {
            val cont = continueWatching().toMutableList()
            val hist = history().toMutableList()
            var contChanged = false
            var histChanged = false
            entries.forEach { entry ->
                val ts = entry.timestamp
                val episode = entry.episode
                val season = entry.seasonNumber
                if (episode != null && season != null) {
                    val existing = episodeProgress(entry.provider, entry.item.id, season, episode.id)
                    if (existing == null || existing.positionMs <= 0L || ts > existing.timestampMs) {
                        if (ts > 0L || existing == null) {
                            putEpisodeProgress(entry.provider, entry.item.id, season, episode.id, entry.resumePositionMs, entry.durationMs, ts)
                        }
                    }
                    val existingCont = cont.firstOrNull { it.provider == entry.provider && it.item.id == entry.item.id }
                    if (existingCont == null || ts > existingCont.timestamp ||
                        (existingCont.episode == null && existingCont.resumePositionMs <= 0L)
                    ) {
                        if (ts > 0L || existingCont == null) {
                            cont.removeAll { it.provider == entry.provider && it.item.id == entry.item.id }
                            cont.add(0, entry)
                            contChanged = true
                        }
                    }
                    val idx = hist.indexOfFirst { entryIdentity(it) == entryIdentity(entry) }
                    if (idx < 0) {
                        if (ts > 0L || existingCont == null) {
                            hist.add(0, entry)
                            histChanged = true
                        }
                    } else if (ts > hist[idx].timestamp) {
                        hist[idx] = entry
                        histChanged = true
                    }
                } else {
                    val existingCont = cont.firstOrNull { it.provider == entry.provider && it.item.id == entry.item.id }
                    if (existingCont == null || ts > existingCont.timestamp ||
                        (existingCont.episode == null && existingCont.resumePositionMs <= 0L)
                    ) {
                        if (ts > 0L || existingCont == null) {
                            cont.removeAll { it.provider == entry.provider && it.item.id == entry.item.id }
                            cont.add(0, entry)
                            contChanged = true
                        }
                    }
                    val idx = hist.indexOfFirst { entryIdentity(it) == entryIdentity(entry) }
                    if (idx < 0) {
                        if (ts > 0L || existingCont == null) {
                            hist.add(0, entry)
                            histChanged = true
                        }
                    } else if (ts > hist[idx].timestamp) {
                        hist[idx] = entry
                        histChanged = true
                    }
                }
            }
            if (contChanged) write(CONTINUE, cont.sortedByDescending { it.timestamp }.take(40))
            if (histChanged) write(HISTORY, hist.sortedByDescending { it.timestamp }.take(120))
        }
    }

    // Settings matching Android MainViewModel
    fun appLanguage(): String = preferences.get(APP_LANGUAGE, "it")
    fun setAppLanguage(lang: String) = preferences.put(APP_LANGUAGE, lang)

    fun providerLanguage(): String = preferences.get(PROVIDER_LANGUAGE, "it")
    fun setProviderLanguage(lang: String) = preferences.put(PROVIDER_LANGUAGE, lang)

    fun subtitleLanguage(): String = preferences.get(SUBTITLE_LANGUAGE, "off")
    fun setSubtitleLanguage(lang: String) = preferences.put(SUBTITLE_LANGUAGE, lang)

    fun isOnboardingCompleted(): Boolean = preferences.getBoolean(ONBOARDING_DONE, false)
    fun setOnboardingCompleted(done: Boolean) = preferences.putBoolean(ONBOARDING_DONE, done)

    // Recent searches (Smarter Search)
    fun recentSearches(): List<String> = runCatching {
        val arr = JSONArray(preferences.get(RECENT_SEARCHES, "[]"))
        List(arr.length()) { arr.getString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun addRecentSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return
        val updated = listOf(cleaned) + recentSearches().filterNot { it.equals(cleaned, ignoreCase = true) }
        val arr = JSONArray()
        updated.take(10).forEach { arr.put(it) }
        preferences.put(RECENT_SEARCHES, arr.toString())
    }

    fun clearRecentSearches() = preferences.put(RECENT_SEARCHES, "[]")

    fun savePlayerPrefs(audioLang: String, subId: Int?) {
        preferences.put("pref_audio_lang", audioLang)
        preferences.put("pref_sub_id", subId?.toString() ?: "no")
    }

    fun getPlayerPrefs(): Pair<String, Int?> {
        val audio = preferences.get("pref_audio_lang", providerLanguage())
        val subStr = preferences.get("pref_sub_id", "no")
        val subId = if (subStr == "no") null else subStr.toIntOrNull()
        return audio to subId
    }

    private fun read(key: String): List<LibraryEntry> = runCatching {
        val array = JSONArray(readRaw(key) ?: "[]")
        List(array.length()) { index -> decode(array.getJSONObject(index)) }
    }.getOrDefault(emptyList())

    private fun write(key: String, entries: List<LibraryEntry>) {
        runCatching {
            val array = JSONArray()
            entries.forEach { array.put(encode(it)) }
            writeRaw(key, array.toString())
        }
    }

    private fun encode(entry: LibraryEntry) = JSONObject().apply {
        put("provider", entry.provider)
        put("id", entry.item.id)
        put("name", entry.item.name)
        put("type", entry.item.type)
        put("slug", entry.item.slug)
        put("poster", entry.item.posterUrl)
        put("year", entry.item.year)
        put("language", entry.item.providerLanguage)
        put("overview", entry.item.overview)
        put("backdrop", entry.item.backdropUrl)
        entry.item.voteAverage?.let { put("rating", it) }
        put("season", entry.seasonNumber)
        put("position", entry.resumePositionMs)
        put("duration", entry.durationMs)
        put("timestamp", entry.timestamp)
        entry.episode?.let {
            put("episodeId", it.id)
            put("episodeNumber", it.number)
            put("episodeName", it.name)
        }
    }

    private fun decode(value: JSONObject): LibraryEntry {
        val rating = if (value.has("rating") && !value.isNull("rating")) value.optDouble("rating", 0.0).takeIf { it > 0.0 } else null
        val item = MediaItem(
            id = value.getLong("id"),
            name = value.getString("name"),
            type = value.getString("type"),
            slug = value.getString("slug"),
            posterUrl = value.optString("poster").ifBlank { null },
            year = value.optString("year").ifBlank { null },
            providerLanguage = value.optString("language", "it"),
            overview = value.optString("overview").ifBlank { null },
            backdropUrl = value.optString("backdrop").ifBlank { null },
            voteAverage = rating
        )
        val episode = value.optLong("episodeId", -1).takeIf { it >= 0 }?.let { id ->
            Episode(id, value.optInt("episodeNumber"), value.optString("episodeName", "Episodio"))
        }
        return LibraryEntry(
            provider = value.getString("provider"),
            item = item,
            seasonNumber = value.optInt("season", -1).takeIf { it >= 0 },
            episode = episode,
            resumePositionMs = value.optLong("position", 0L),
            durationMs = value.optLong("duration", 0L),
            timestamp = value.optLong("timestamp", 0L)
        )
    }
}
