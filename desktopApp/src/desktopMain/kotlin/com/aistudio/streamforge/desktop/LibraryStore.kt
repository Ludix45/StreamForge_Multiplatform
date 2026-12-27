package com.aistudio.streamforge.desktop

import com.example.data.model.Episode
import com.example.data.model.MediaItem
import org.json.JSONArray
import org.json.JSONObject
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
)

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
    private const val CUSTOM_TMDB_KEY = "custom_tmdb_key"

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

    fun saveProgress(entry: LibraryEntry) {
        // Save to continue watching (last per item)
        val items = continueWatching()
            .filterNot { it.provider == entry.provider && it.item.id == entry.item.id }
            .toMutableList()
        items.add(0, entry)
        write(CONTINUE, items.take(40))

        // Save to history (running log)
        val historyItems = history().toMutableList()
        historyItems.add(0, entry)
        write(HISTORY, historyItems.take(120))
    }

    fun clearHistory() {
        write(HISTORY, emptyList())
        write(CONTINUE, emptyList())
    }

    fun removeContinue(entry: LibraryEntry) = write(
        CONTINUE,
        continueWatching().filterNot { it.provider == entry.provider && it.item.id == entry.item.id }
    )

    // Settings matching Android MainViewModel
    fun appLanguage(): String = preferences.get(APP_LANGUAGE, "it")
    fun setAppLanguage(lang: String) = preferences.put(APP_LANGUAGE, lang)

    fun providerLanguage(): String = preferences.get(PROVIDER_LANGUAGE, "it")
    fun setProviderLanguage(lang: String) = preferences.put(PROVIDER_LANGUAGE, lang)

    fun subtitleLanguage(): String = preferences.get(SUBTITLE_LANGUAGE, "off")
    fun setSubtitleLanguage(lang: String) = preferences.put(SUBTITLE_LANGUAGE, lang)

    fun isOnboardingCompleted(): Boolean = preferences.getBoolean(ONBOARDING_DONE, false)
    fun setOnboardingCompleted(done: Boolean) = preferences.putBoolean(ONBOARDING_DONE, done)

    fun customTmdbKey(): String = preferences.get(CUSTOM_TMDB_KEY, "")
    fun setCustomTmdbKey(key: String) = preferences.put(CUSTOM_TMDB_KEY, key.trim())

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
        val array = JSONArray(preferences.get(key, "[]"))
        List(array.length()) { index -> decode(array.getJSONObject(index)) }
    }.getOrDefault(emptyList())

    private fun write(key: String, entries: List<LibraryEntry>) {
        val array = JSONArray()
        entries.forEach { array.put(encode(it)) }
        preferences.put(key, array.toString())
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
            durationMs = value.optLong("duration", 0L)
        )
    }
}
