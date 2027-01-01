package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.account.AndroidAccountException
import com.example.account.AndroidAccountManager
import com.example.account.AndroidAccountSession
import com.example.account.AndroidDeviceChallenge
import com.example.data.database.AppDatabase
import com.example.data.database.ContinueWatchingItem
import com.example.data.database.EpisodeProgress
import com.example.data.database.FavoriteItem
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.data.model.RecommendationSeed
import com.example.data.model.Season
import com.example.data.network.DomainManager
import com.example.data.network.Scraper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getDatabase(application)
    private val dao = db.continueWatchingDao()
    private val favDao = db.favoriteDao()
    private val historyDao = db.historyDao()
    private val episodeProgressDao = db.episodeProgressDao()
    private val prefs = application.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    // Account web opzionale (mobile e TV): senza account tutto resta locale.
    private val _accountSession = MutableStateFlow<AndroidAccountSession?>(null)
    val accountSession = _accountSession.asStateFlow()
    private val _accountRestoring = MutableStateFlow(true)
    val accountRestoring = _accountRestoring.asStateFlow()
    private val _accountBusy = MutableStateFlow(false)
    val accountBusy = _accountBusy.asStateFlow()
    private val _accountChallenge = MutableStateFlow<AndroidDeviceChallenge?>(null)
    val accountChallenge = _accountChallenge.asStateFlow()
    private val _accountError = MutableStateFlow<String?>(null)
    val accountError = _accountError.asStateFlow()
    private var accountLoginJob: Job? = null
    private val accountSyncMutex = Mutex()

    private val _appLanguage = MutableStateFlow(prefs.getString("app_language", "en") ?: "en")
    val appLanguage = _appLanguage.asStateFlow()
    
    private val _providerLanguage = MutableStateFlow(prefs.getString("provider_language", "en") ?: "en")
    val providerLanguage = _providerLanguage.asStateFlow()

    // Sottotitoli disattivati di default: l'utente deve attivarli esplicitamente dal player.
    private val _subtitleLanguage = MutableStateFlow(prefs.getString("sub_language", "off") ?: "off")
    val subtitleLanguage = _subtitleLanguage.asStateFlow()

    private val _isOnboardingCompleted = MutableStateFlow(prefs.getBoolean("onboarding_completed", false))
    val isOnboardingCompleted = _isOnboardingCompleted.asStateFlow()

    init {
        updateScraperSettings()
        AndroidAccountManager.init(application)
        viewModelScope.launch {
            val restored = runCatching {
                withContext(Dispatchers.IO) { AndroidAccountManager.restoreSession() }
            }.getOrNull()
            _accountSession.value = restored
            _accountRestoring.value = false
            if (restored != null) {
                runCatching { performAccountSync() }
                _accountSession.value = AndroidAccountManager.currentSession() ?: restored
            }
        }
    }

    // Update scraper settings
    fun setAppLanguage(lang: String) {
        prefs.edit().putString("app_language", lang).apply()
        _appLanguage.value = lang
        updateScraperSettings()
        // Refresh home data when language changes
        homeLoadJob?.cancel()
        _homeTrendingMovies.value = emptyList()
        _homeTrendingSeries.value = emptyList()
        _homeActionMovies.value = emptyList()
        _homeComedyMovies.value = emptyList()
        _homeRecommended.value = emptyList()
        _homeLoaded.value = false
        loadHomeData()
    }

    fun setProviderLanguage(lang: String) {
        prefs.edit().putString("provider_language", lang).apply()
        _providerLanguage.value = lang
        updateScraperSettings()

        // Se c'è un elemento selezionato, aggiornalo immediatamente
        val current = _selectedMediaItem.value
        if (current != null && (current.providerLanguage == "it" || current.providerLanguage == "en")) {
            switchMediaLanguage(lang)
        }
    }

    fun setSubtitleLanguage(lang: String) {
        prefs.edit().putString("sub_language", lang).apply()
        _subtitleLanguage.value = lang
    }

    private fun updateScraperSettings() {
        Scraper.defaultProviderLanguage = _providerLanguage.value
    }

    fun completeOnboarding() {
        prefs?.edit()?.putBoolean("onboarding_completed", true)?.apply()
        _isOnboardingCompleted.value = true
    }

    fun resetOnboarding() {
        prefs?.edit()?.putBoolean("onboarding_completed", false)?.apply()
        _isOnboardingCompleted.value = false
    }

    // Current playing episode/season tracker for next episode logic
    private val _currentPlayingEpisode = MutableStateFlow<Episode?>(null)
    val currentPlayingEpisode = _currentPlayingEpisode.asStateFlow()

    private val _currentPlayingSeason = MutableStateFlow<Int?>(null)
    val currentPlayingSeason = _currentPlayingSeason.asStateFlow()

    private val _selectedProvider = MutableStateFlow("StreamingCommunity")
    val selectedProvider = _selectedProvider.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MediaItem>>(emptyList())
    val searchResults = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching = _isSearching.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError = _searchError.asStateFlow()

    // Details state
    private val _selectedMediaItem = MutableStateFlow<MediaItem?>(null)
    val selectedMediaItem = _selectedMediaItem.asStateFlow()

    private val _seasons = MutableStateFlow<List<Season>>(emptyList())
    val seasons = _seasons.asStateFlow()

    private val _episodes = MutableStateFlow<List<Episode>>(emptyList())
    val episodes = _episodes.asStateFlow()

    private val _selectedSeasonNumber = MutableStateFlow<Int?>(null)
    val selectedSeasonNumber = _selectedSeasonNumber.asStateFlow()

    private val _isLoadingDetails = MutableStateFlow(false)
    val isLoadingDetails = _isLoadingDetails.asStateFlow()

    private val _detailsError = MutableStateFlow<String?>(null)
    val detailsError = _detailsError.asStateFlow()

    // Player state
    private val _activeStreamUrl = MutableStateFlow<String?>(null)
    val activeStreamUrl = _activeStreamUrl.asStateFlow()

    private val _isExtractingStream = MutableStateFlow(false)
    val isExtractingStream = _isExtractingStream.asStateFlow()

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError = _streamError.asStateFlow()

    private val _playbackResumePosition = MutableStateFlow<Long>(0L)
    val playbackResumePosition = _playbackResumePosition.asStateFlow()

    private val _resumingItemId = MutableStateFlow<String?>(null)
    val resumingItemId = _resumingItemId.asStateFlow()

    // Bootstrap verification
    private val _isBootstrapping = MutableStateFlow(true)
    val isBootstrapping = _isBootstrapping.asStateFlow()

    // Home view state
    private val _homeTrendingMovies = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeTrendingMovies = _homeTrendingMovies.asStateFlow()

    private val _homeTrendingSeries = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeTrendingSeries = _homeTrendingSeries.asStateFlow()

    private val _homeActionMovies = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeActionMovies = _homeActionMovies.asStateFlow()

    private val _homeComedyMovies = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeComedyMovies = _homeComedyMovies.asStateFlow()

    private val _homeRecommended = MutableStateFlow<List<MediaItem>>(emptyList())
    val homeRecommended = _homeRecommended.asStateFlow()

    private val _homeError = MutableStateFlow<String?>(null)
    val homeError = _homeError.asStateFlow()

    private val _isHomeLoading = MutableStateFlow(true)
    val isHomeLoading = _isHomeLoading.asStateFlow()

    private val _homeLoaded = MutableStateFlow(false)
    val homeLoaded = _homeLoaded.asStateFlow()

    private val _playerRecommendations = MutableStateFlow<List<MediaItem>>(emptyList())
    val playerRecommendations = _playerRecommendations.asStateFlow()

    private var homeLoadJob: Job? = null

    private data class RecsBundle(
        val movies: List<MediaItem>,
        val series: List<MediaItem>,
        val action: List<MediaItem>,
        val comedy: List<MediaItem>,
        val recommended: List<MediaItem>
    )

    private suspend fun loadProfileRecommendations(
        extraSeeds: List<RecommendationSeed> = emptyList(),
        moviesOnly: Boolean = false
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val history = runCatching { historyDao.getRecent(20) }.getOrDefault(emptyList())
        val continueItems = runCatching { dao.getAll().first() }.getOrDefault(emptyList())
        val favorites = runCatching { favDao.getAll().first() }.getOrDefault(emptyList())
        fun isMovieType(type: String) = type.lowercase().contains("film") || type.lowercase().contains("movie")
        val seeds = mutableListOf<RecommendationSeed>()
        seeds += extraSeeds
        history.forEach { seeds += RecommendationSeed(it.name, isMovieType(it.type)) }
        continueItems.forEach { seeds += RecommendationSeed(it.name, isMovieType(it.type)) }
        favorites.forEach { seeds += RecommendationSeed(it.name, isMovieType(it.type)) }
        val filtered = if (moviesOnly) seeds.filter { it.isMovie } else seeds
        val exclude = (history.map { it.name } + continueItems.map { it.name } + favorites.map { it.name } + extraSeeds.map { it.name }).toSet()
        runCatching {
            Scraper.getRecommendationsForProfile(filtered, 24, exclude)
        }.getOrDefault(emptyList())
    }

    fun refreshPlayerRecommendations(item: MediaItem) {
        if (!item.isMovie) {
            _playerRecommendations.value = emptyList()
            return
        }
        viewModelScope.launch {
            val recs = loadProfileRecommendations(listOf(RecommendationSeed(item.name, true)), moviesOnly = true)
            _playerRecommendations.value = recs.filter { it.isMovie }.take(18)
        }
    }

    private fun refreshHomeRecommendations() {
        viewModelScope.launch {
            val recs = loadProfileRecommendations()
            if (recs.isNotEmpty()) _homeRecommended.value = recs.take(24)
        }
    }

    fun loadHomeData(force: Boolean = false) {
        if (!force && (_homeLoaded.value || homeLoadJob?.isActive == true)) return
        _isHomeLoading.value = true
        _homeError.value = null
        homeLoadJob = viewModelScope.launch {
            try {
                // Fetch catalog rows and personalized recommendations concurrently so
                // the splash screen resolves as quickly as possible.
                val (moviesResult, seriesResult, actionResult, comedyResult, recs) = coroutineScope {
                    val moviesDef = async { runCatching { Scraper.getTrending(isMovie = true) }.getOrDefault(emptyList()) }
                    val seriesDef = async { runCatching { Scraper.getTrending(isMovie = false) }.getOrDefault(emptyList()) }
                    val actionDef = async { runCatching { Scraper.getMoviesByGenre(28) }.getOrDefault(emptyList()) }
                    val comedyDef = async { runCatching { Scraper.getMoviesByGenre(35) }.getOrDefault(emptyList()) }
                    val recsDef = async { loadProfileRecommendations() }
                    RecsBundle(
                        moviesDef.await(),
                        seriesDef.await(),
                        actionDef.await(),
                        comedyDef.await(),
                        recsDef.await()
                    )
                }

                var apiMovies = moviesResult
                var apiSeries = seriesResult
                var actMovies = actionResult
                var comMovies = comedyResult

                if (apiMovies.isEmpty() && apiSeries.isEmpty()) {
                    // Fallback se l'API va in crash
                    Log.d("MainViewModel", "API fallita, uso StreamingCommunity fallback")
                    try {
                        coroutineScope {
                            val m = async { Scraper.searchStreamingCommunity("Batman").filter { it.isMovie } }
                            val s = async { Scraper.searchStreamingCommunity("Casa").filter { !it.isMovie } }
                            val a = async { Scraper.searchStreamingCommunity("Avengers").filter { it.isMovie } }
                            val c = async { Scraper.searchStreamingCommunity("Tutti").filter { it.isMovie } }
                            apiMovies = m.await()
                            apiSeries = s.await()
                            actMovies = a.await()
                            comMovies = c.await()
                        }
                    } catch(e: Exception) {
                        Log.e("MainViewModel", "Fallback fallito", e)
                    }
                }

                _homeTrendingMovies.value = apiMovies
                _homeTrendingSeries.value = apiSeries
                _homeActionMovies.value = actMovies
                _homeComedyMovies.value = comMovies
                _homeRecommended.value = recs.take(24)

                if (apiMovies.isEmpty() && apiSeries.isEmpty()) {
                    _homeError.value = "Nessun risultato. Controlla la connessione a Internet."
                }
                _homeLoaded.value = true
            } catch (e: Exception) {
                _homeError.value = "Errore: ${e.message}"
                Log.e("MainViewModel", "Error loading home data", e)
                _homeLoaded.value = true
            } finally {
                _isHomeLoading.value = false
            }
        }
    }

    // Continue Watching Flow (Feature 2)
    val continueWatchingList: StateFlow<List<ContinueWatchingItem>> = dao.getAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Per-episode progress flow (Feature: avanzamento di ogni episodio)
    val episodeProgressList: StateFlow<List<EpisodeProgress>> = episodeProgressDao.getAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Favorites Flow
    val favoritesList: StateFlow<List<FavoriteItem>> = favDao.getAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val isCurrentMediaFavorite: StateFlow<Boolean> = _selectedMediaItem
        .flatMapLatest { item ->
            if (item == null) flowOf(false)
            else favDao.isFavorite("${_selectedProvider.value}_${item.id}")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val hasNextEpisode: StateFlow<Boolean> = combine(
        _currentPlayingEpisode,
        _episodes
    ) { currentEp, eps ->
        if (currentEp == null || eps.isEmpty()) false
        else eps.any { it.number == currentEp.number + 1 }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    init {
        // Bootstrap domain directories as requested
        viewModelScope.launch {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("streamforge_prefs", Context.MODE_PRIVATE)
                DomainManager.load(prefs)
                Log.d("MainViewModel", "Domains initialized.")
            } catch (e: Exception) {
                Log.e("MainViewModel", "Domain initialization error", e)
            } finally {
                _isBootstrapping.value = false
            }
        }
        
        // Auto-update domains every 12 hours
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(12 * 60 * 60 * 1000L) // 12 hours
                refreshDomainsAndApi()
            }
        }
    }

    fun refreshDomainsAndApi(onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            try {
                DomainManager.load(prefs)
                Log.d("MainViewModel", "Domains reloaded successfully.")
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(true)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to reload domains", e)
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(false)
                }
            }
        }
    }

    fun setProvider(provider: String) {
        _selectedProvider.value = provider
        _searchResults.value = emptyList()
        _searchError.value = null
    }

    fun setQuery(query: String) {
        _searchQuery.value = query
    }

    fun search() {
        val q = _searchQuery.value.trim()
        if (q.isEmpty()) return

        _isSearching.value = true
        _searchError.value = null

        viewModelScope.launch {
            try {
                val results = when (_selectedProvider.value) {
                    "StreamingCommunity", "Cinezo" -> Scraper.searchCinemeta(q)
                    "AnimeWorld" -> runCatching { Scraper.searchAnimeWorld(q) }.getOrDefault(emptyList()).ifEmpty { Scraper.searchCinemeta(q) }
                    "EuroStreaming" -> runCatching { Scraper.searchEuroStreaming(q) }.getOrDefault(emptyList()).ifEmpty { Scraper.searchCinemeta(q) }
                    "AnimeUnity" -> runCatching { Scraper.searchAnimeUnity(q) }.getOrDefault(emptyList()).ifEmpty { Scraper.searchCinemeta(q) }
                    else -> Scraper.searchCinemeta(q)
                }
                _searchResults.value = results
                if (results.isEmpty()) {
                    _searchError.value = "Nessun risultato trovato per '$q'"
                }
                // Log Search to Sentry
                com.aistudio.streamforge.SentryManager.logSearch(q, _selectedProvider.value)
            } catch (e: Exception) {
                _searchError.value = "Errore durante la ricerca: ${e.message}"
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun selectMediaItem(item: MediaItem?, initialSeasonNumber: Int? = null) {
        if (item == null) {
            _selectedMediaItem.value = null
            _seasons.value = emptyList()
            _episodes.value = emptyList()
            _selectedSeasonNumber.value = null
            _detailsError.value = null
            return
        }

        viewModelScope.launch {
            val provider = _selectedProvider.value
            val latestWatchedSeason = runCatching {
                val cont = dao.getById("${provider}_${item.id}")
                val latestEp = episodeProgressDao.getAll().first()
                    .filter { it.provider == provider && it.mediaId == item.id }
                    .maxByOrNull { it.timestamp }
                latestEp?.seasonNumber ?: cont?.lastSeasonNumber
            }.getOrNull()
            val desiredSeason = initialSeasonNumber ?: latestWatchedSeason
            // Catalog titles: seasons/episodes always come from Cinemeta, so details
            // render even if a streaming provider domain is temporarily unavailable.
            if (Scraper.isCatalogItem(item) && _selectedProvider.value != "AnimeWorld" && _selectedProvider.value != "AnimeUnity") {
                _isLoadingDetails.value = false
                _selectedMediaItem.value = runCatching { Scraper.enrichWithMetadata(item) }.getOrDefault(item)
                _seasons.value = emptyList()
                _episodes.value = emptyList()
                _selectedSeasonNumber.value = null
                _detailsError.value = null
                if (!item.isMovie) {
                    _isLoadingDetails.value = true
                    try {
                        val czSeasons = Scraper.getCinezoSeasons(item)
                        _seasons.value = czSeasons
                        if (czSeasons.isNotEmpty()) {
                            val targetSeasonNum = desiredSeason ?: czSeasons.first().number
                            val targetSn = czSeasons.find { it.number == targetSeasonNum } ?: czSeasons.first()
                            _selectedSeasonNumber.value = targetSn.number
                            _episodes.value = targetSn.episodes
                        }
                    } catch (e: Exception) {
                        _detailsError.value = "Impossibile caricare i dettagli: ${e.message}"
                    } finally {
                        _isLoadingDetails.value = false
                    }
                }
                return@launch
            }

            var targetItem = item
            if (Scraper.isCatalogItem(item) && _selectedProvider.value != "Cinezo" && _selectedProvider.value != "MostraGuarda") {
                _isLoadingDetails.value = true
                try {
                    val searchRes = when (_selectedProvider.value) {
                        "StreamingCommunity" -> Scraper.searchStreamingCommunity(item.name)
                        "AnimeWorld" -> Scraper.searchAnimeWorld(item.name)
                        "EuroStreaming" -> Scraper.searchEuroStreaming(item.name)
                        "AnimeUnity" -> Scraper.searchAnimeUnity(item.name)
                        else -> emptyList()
                    }
                    targetItem = searchRes.firstOrNull { it.isMovie == item.isMovie } ?: item
                } catch(e: Exception) {
                    Log.e("MainViewModel", "Search fallback failed", e)
                }
                if (Scraper.isCatalogItem(targetItem) && !targetItem.isMovie) {
                    // Provider unavailable: still show the Cinemeta seasons/episodes.
                    try {
                        val czSeasons = Scraper.getCinezoSeasons(targetItem)
                        _seasons.value = czSeasons
                        if (czSeasons.isNotEmpty()) {
                            val targetSeasonNum = desiredSeason ?: czSeasons.first().number
                            val targetSn = czSeasons.find { it.number == targetSeasonNum } ?: czSeasons.first()
                            _selectedSeasonNumber.value = targetSn.number
                            _episodes.value = targetSn.episodes
                        }
                        _selectedMediaItem.value = targetItem
                        _isLoadingDetails.value = false
                        return@launch
                    } catch (e: Exception) {
                        Log.e("MainViewModel", "Catalog details fallback failed", e)
                    }
                }
            }

            _selectedMediaItem.value = targetItem
            _seasons.value = emptyList()
            _episodes.value = emptyList()
            _selectedSeasonNumber.value = null
            _detailsError.value = null

            if (targetItem.isMovie && _selectedProvider.value == "StreamingCommunity" || targetItem.isMovie && _selectedProvider.value == "AnimeUnity") {
                _isLoadingDetails.value = false
                return@launch
            }

            // Fetch seasons or episodes depending on the provider
            _isLoadingDetails.value = true
            try {
                when (_selectedProvider.value) {
                    "StreamingCommunity" -> {
                        val scSeasons = Scraper.getStreamingCommunitySeasons(targetItem)
                        _seasons.value = scSeasons
                        if (scSeasons.isNotEmpty()) {
                            val targetSeason = desiredSeason ?: scSeasons.first().number
                            val targetSn = scSeasons.find { it.number == targetSeason } ?: scSeasons.first()
                            _selectedSeasonNumber.value = targetSn.number
                            loadEpisodesForSc(targetItem, targetSn.number)
                        }
                    }
                    "EuroStreaming" -> {
                        val esSeasons = Scraper.getEuroStreamingSeasons(targetItem)
                        _seasons.value = esSeasons
                        if (esSeasons.isNotEmpty()) {
                            val targetSeasonNum = desiredSeason ?: esSeasons.first().number
                            val targetSn = esSeasons.find { it.number == targetSeasonNum } ?: esSeasons.first()
                            _selectedSeasonNumber.value = targetSn.number
                            _episodes.value = targetSn.episodes
                        }
                    }
                    "Cinezo" -> {
                        if (!targetItem.isMovie) {
                            val czSeasons = Scraper.getCinezoSeasons(targetItem)
                            _seasons.value = czSeasons
                            if (czSeasons.isNotEmpty()) {
                                val targetSeasonNum = desiredSeason ?: czSeasons.first().number
                                val targetSn = czSeasons.find { it.number == targetSeasonNum } ?: czSeasons.first()
                                _selectedSeasonNumber.value = targetSn.number
                                _episodes.value = targetSn.episodes
                            }
                        }
                    }
                    "AnimeWorld" -> {
                        val awEpisodes = Scraper.getAnimeWorldEpisodes(targetItem)
                        _episodes.value = awEpisodes
                        _seasons.value = listOf(Season(1, "Stagione 1", awEpisodes))
                        _selectedSeasonNumber.value = 1
                    }
                    "AnimeUnity" -> {
                        val auEpisodes = Scraper.getAnimeUnityEpisodes(targetItem.id)
                        _episodes.value = auEpisodes
                        _seasons.value = listOf(Season(1, "Stagione 1", auEpisodes))
                        _selectedSeasonNumber.value = 1
                    }
                    else -> { // MostraGuarda and all proxies
                        if (!targetItem.isMovie) {
                            val mgSeasons = Scraper.getMostraGuardaSeasons(targetItem)
                            _seasons.value = mgSeasons
                            if (mgSeasons.isNotEmpty()) {
                                val targetSeasonNum = desiredSeason ?: mgSeasons.first().number
                                val targetSn = mgSeasons.find { it.number == targetSeasonNum } ?: mgSeasons.first()
                                _selectedSeasonNumber.value = targetSn.number
                                _episodes.value = targetSn.episodes
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                _detailsError.value = "Impossibile caricare i dettagli: ${e.message}"
            } finally {
                _isLoadingDetails.value = false
            }
        }
    }

    fun switchMediaLanguage(lang: String) {
        val current = _selectedMediaItem.value ?: return
        if (current.providerLanguage == lang) return
        
        viewModelScope.launch {
            _isLoadingDetails.value = true
            try {
                val newItem = current.copy(providerLanguage = lang)
                _selectedMediaItem.value = newItem
                
                if (!newItem.isMovie) {
                    val scSeasons = Scraper.getStreamingCommunitySeasons(newItem)
                    _seasons.value = scSeasons
                    if (scSeasons.isNotEmpty()) {
                        val firstSeason = scSeasons.first().number
                        _selectedSeasonNumber.value = firstSeason
                        loadEpisodesForSc(newItem, firstSeason)
                    } else {
                        _episodes.value = emptyList()
                    }
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Switch language failed", e)
            } finally {
                _isLoadingDetails.value = false
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        val item = _selectedMediaItem.value ?: return
        if (_selectedSeasonNumber.value == seasonNumber) return

        _selectedSeasonNumber.value = seasonNumber
        _episodes.value = emptyList()
        _isLoadingDetails.value = true

        viewModelScope.launch {
            try {
                // I titoli di catalogo caricano le stagioni da Cinemeta in selectMediaItem:
                // qui vanno letti gli episodi già associati alla stagione, non riscaricati
                // dall'ID del provider (che per StreamingCommunity non corrisponde al catalogo).
                if (Scraper.isCatalogItem(item) && _selectedProvider.value != "AnimeWorld" && _selectedProvider.value != "AnimeUnity") {
                    val targetSeason = _seasons.value.find { it.number == seasonNumber }
                    _episodes.value = targetSeason?.episodes ?: emptyList()
                    return@launch
                }
                when (_selectedProvider.value) {
                    "StreamingCommunity" -> {
                        loadEpisodesForSc(item, seasonNumber)
                    }
                    "EuroStreaming", "Cinezo" -> {
                        val targetSeason = _seasons.value.find { it.number == seasonNumber }
                        if (targetSeason != null) {
                            _episodes.value = targetSeason.episodes
                        }
                    }
                    "AnimeWorld", "AnimeUnity" -> {
                        val firstSeason = _seasons.value.firstOrNull { it.number == 1 }
                        if (firstSeason != null) {
                            _episodes.value = firstSeason.episodes
                        }
                    }
                    else -> { // MostraGuarda and proxies
                        val targetSeason = _seasons.value.find { it.number == seasonNumber }
                        if (targetSeason != null) {
                            _episodes.value = targetSeason.episodes
                        }
                    }
                }
            } catch (e: Exception) {
                _detailsError.value = "Errore durante il caricamento degli episodi: ${e.message}"
            } finally {
                _isLoadingDetails.value = false
            }
        }
    }

    private suspend fun loadEpisodesForSc(item: MediaItem, seasonNumber: Int) {
        val loadedEpisodes = Scraper.getStreamingCommunityEpisodes(item, seasonNumber)
        _episodes.value = loadedEpisodes
    }

    val lastWatchedEpisodeForSelected: StateFlow<ContinueWatchingItem?> = combine(
        _selectedMediaItem,
        continueWatchingList,
        episodeProgressList
    ) { item, list, progressList ->
        if (item == null) {
            null
        } else {
            val provider = _selectedProvider.value
            val cont = list.find { it.mediaId == item.id && it.provider == provider }
            val latestEp = progressList
                .filter { it.provider == provider && it.mediaId == item.id }
                .maxByOrNull { it.timestamp }
            if (latestEp != null && (cont == null || latestEp.timestamp > cont.timestamp)) {
                ContinueWatchingItem(
                    id = "${provider}_${item.id}",
                    provider = provider,
                    mediaId = item.id,
                    name = item.name,
                    type = item.type,
                    slug = item.slug,
                    posterUrl = item.posterUrl,
                    year = item.year,
                    lastEpisodeId = latestEp.episodeId,
                    lastEpisodeNumber = latestEp.episodeNumber,
                    lastEpisodeName = if (cont != null && cont.lastEpisodeId == latestEp.episodeId && cont.lastSeasonNumber == latestEp.seasonNumber) {
                        cont.lastEpisodeName
                    } else {
                        "Episodio ${latestEp.episodeNumber}"
                    },
                    lastSeasonNumber = latestEp.seasonNumber,
                    timestamp = latestEp.timestamp,
                    lastPositionMillis = latestEp.positionMillis,
                    durationMillis = latestEp.durationMillis
                )
            } else {
                cont
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Finds a StreamingCommunity match for a Cinemeta catalog title, refreshing domains once if needed. */
    private suspend fun findStreamingCommunityMatch(item: MediaItem): MediaItem? {
        if (!Scraper.isCatalogItem(item)) return null
        suspend fun lookup(): MediaItem? = runCatching {
            Scraper.searchStreamingCommunity(item.name)
        }.getOrDefault(emptyList()).firstOrNull { it.isMovie == item.isMovie }
        var match = lookup()
        if (match == null) {
            runCatching { DomainManager.load(prefs) }
            match = lookup()
        }
        return match
    }

    private fun matchWithCatalogMetadata(catalog: MediaItem, match: MediaItem): MediaItem = match.copy(
        posterUrl = catalog.posterUrl ?: match.posterUrl,
        backdropUrl = catalog.backdropUrl ?: match.backdropUrl,
        overview = catalog.overview ?: match.overview,
        voteAverage = catalog.voteAverage ?: match.voteAverage,
        year = catalog.year ?: match.year
    )

    fun playRecommendedMovie(item: MediaItem) {
        viewModelScope.launch {
            _selectedMediaItem.value = item
            _seasons.value = emptyList()
            _episodes.value = emptyList()
            _selectedSeasonNumber.value = null
            playMovie(item)
        }
    }

    fun playMovie(item: MediaItem) {
        refreshPlayerRecommendations(item)
        _isExtractingStream.value = true
        _streamError.value = null
        _activeStreamUrl.value = null
        _currentPlayingEpisode.value = null
        _currentPlayingSeason.value = null
        _resumingItemId.value = "${_selectedProvider.value}_${item.id}"

        viewModelScope.launch {
            try {
                val provider = _selectedProvider.value
                val uniqueDbId = "${provider}_${item.id}"
                val savedItem = withContext(Dispatchers.IO) { dao.getById(uniqueDbId) }
                val savedPos = savedItem?.lastPositionMillis ?: 0L
                val savedDur = savedItem?.durationMillis ?: 0L
                // Se il film era già stato finito, al replay si riparte da zero.
                val resumePos = if (isPlaybackCompleted(savedPos, savedDur)) 0L else savedPos
                _playbackResumePosition.value = resumePos

                var extractionItem = item
                if (Scraper.isCatalogItem(item)) {
                    findStreamingCommunityMatch(item)?.let { match ->
                        extractionItem = matchWithCatalogMetadata(item, match)
                    }
                }
                val streamUrl = try {
                    when (provider) {
                        "StreamingCommunity" -> Scraper.extractStreamingCommunityUrl(extractionItem, null)
                        "AnimeWorld" -> Scraper.extractAnimeWorldUrl(extractionItem, null)
                        "EuroStreaming" -> Scraper.extractEuroStreamingUrl(extractionItem, 1, 1)
                        "Cinezo" -> Scraper.extractCinezoUrl(extractionItem, null, null)
                        "AnimeUnity" -> Scraper.extractAnimeUnityUrl(extractionItem.id)
                        else -> Scraper.extractMostraGuardaUrl(extractionItem, null, null)
                    }
                } catch (e: Exception) {
                    if (provider != "StreamingCommunity" && Scraper.isCatalogItem(item)) {
                        val scMatch = findStreamingCommunityMatch(item) ?: throw e
                        Scraper.extractStreamingCommunityUrl(matchWithCatalogMetadata(item, scMatch), null)
                    } else throw e
                }
                _activeStreamUrl.value = streamUrl

                // Log Play to Sentry
                com.aistudio.streamforge.SentryManager.logContentPlay(item.name, provider, item.type)

                // Save to Continue Watching locally (Feature 2)
                saveContinueWatching(
                    item = item,
                    episode = null,
                    seasonNum = null,
                    positionMillis = resumePos
                )
            } catch (e: Exception) {
                Log.e("MainViewModel", "Extraction error", e)
                _streamError.value = "Impossibile estrarre il link di streaming: ${e.message}"
            } finally {
                _isExtractingStream.value = false
                _resumingItemId.value = null
            }
        }
    }

    fun copySingleStream(item: MediaItem, seasonNumber: Int?, episode: Episode?, context: Context) {
        viewModelScope.launch {
            _isExtractingStream.value = true
            _streamError.value = null
            try {
                val provider = _selectedProvider.value
                val streamUrl = withContext(Dispatchers.IO) {
                    when (provider) {
                        "StreamingCommunity" -> Scraper.extractStreamingCommunityUrl(item, episode?.id)
                        "AnimeWorld" -> Scraper.extractAnimeWorldUrl(item, episode?.id)
                        "EuroStreaming" -> Scraper.extractEuroStreamingUrl(item, seasonNumber ?: 1, episode?.number ?: 1)
                        "Cinezo" -> Scraper.extractCinezoUrl(item, seasonNumber, episode?.number)
                        "AnimeUnity" -> if (item.isMovie) Scraper.extractAnimeUnityUrl(item.id) else Scraper.extractAnimeUnityUrl(episode?.id ?: item.id)
                        else -> Scraper.extractMostraGuardaUrl(item, seasonNumber, episode?.number)
                    }
                }
                if (streamUrl != null) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("m3u8 link", streamUrl)
                    clipboard.setPrimaryClip(clip)
                    android.widget.Toast.makeText(context.applicationContext, "Link copiato!", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    _streamError.value = "Link streaming non trovato."
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Copy stream error", e)
                _streamError.value = "Errore: ${e.message}"
            } finally {
                _isExtractingStream.value = false
            }
        }
    }

    fun copySeasonStreams(item: MediaItem, seasonNumber: Int, episodes: List<Episode>, context: Context) {
        viewModelScope.launch {
            _isExtractingStream.value = true
            _streamError.value = null
            try {
                val provider = _selectedProvider.value
                val stringBuilder = java.lang.StringBuilder()
                
                withContext(Dispatchers.IO) {
                    for (episode in episodes) {
                        try {
                            val streamUrl = when (provider) {
                                "StreamingCommunity" -> Scraper.extractStreamingCommunityUrl(item, episode.id)
                                "AnimeWorld" -> Scraper.extractAnimeWorldUrl(item, episode.id)
                                "EuroStreaming" -> Scraper.extractEuroStreamingUrl(item, seasonNumber, episode.number)
                                "Cinezo" -> Scraper.extractCinezoUrl(item, seasonNumber, episode.number)
                                "AnimeUnity" -> Scraper.extractAnimeUnityUrl(episode.id)
                                else -> Scraper.extractMostraGuardaUrl(item, seasonNumber, episode.number)
                            }
                            if (streamUrl != null) {
                                stringBuilder.append("${episode.number} \"${episode.name}\"\n")
                                stringBuilder.append("$streamUrl\n\n")
                            }
                            kotlinx.coroutines.delay(200) // Avoid hammering APIs for seasons with 24+ episodes
                        } catch (e: Exception) {
                            Log.e("MainViewModel", "Error fetching episode ${episode.number}", e)
                        }
                    }
                }
                
                if (stringBuilder.isNotEmpty()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("season m3u8 links", stringBuilder.toString().trimEnd())
                    clipboard.setPrimaryClip(clip)
                    android.widget.Toast.makeText(context.applicationContext, "Link stagione copiati!", android.widget.Toast.LENGTH_LONG).show()
                } else {
                    _streamError.value = "Nessun link trovato per questa stagione."
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Copy season error", e)
                _streamError.value = "Errore: ${e.message}"
            } finally {
                _isExtractingStream.value = false
            }
        }
    }

    fun playEpisode(item: MediaItem, seasonNumber: Int, episode: Episode) {
        _playerRecommendations.value = emptyList()
        _isExtractingStream.value = true
        _streamError.value = null
        _activeStreamUrl.value = null
        _currentPlayingEpisode.value = episode
        _currentPlayingSeason.value = seasonNumber
        _resumingItemId.value = "${_selectedProvider.value}_${item.id}"

        viewModelScope.launch {
            try {
                val provider = _selectedProvider.value
                val uniqueDbId = "${provider}_${item.id}"
                val savedItem = withContext(Dispatchers.IO) { dao.getById(uniqueDbId) }
                val episodeSaved = withContext(Dispatchers.IO) {
                    episodeProgressDao.get(provider, item.id, seasonNumber, episode.id)
                }
                val legacyResume = if (savedItem?.lastEpisodeId == episode.id &&
                    (savedItem.lastSeasonNumber == null || savedItem.lastSeasonNumber == seasonNumber)
                ) {
                    savedItem.lastPositionMillis ?: 0L
                } else 0L
                val legacyDuration = if (savedItem?.lastEpisodeId == episode.id &&
                    (savedItem.lastSeasonNumber == null || savedItem.lastSeasonNumber == seasonNumber)
                ) {
                    savedItem.durationMillis ?: 0L
                } else 0L
                val savedPos = episodeSaved?.positionMillis ?: legacyResume
                val savedDur = episodeSaved?.durationMillis ?: legacyDuration
                // Riparti dall'inizio se l'episodio era già stato completato, altrimenti riprendi dal punto salvato.
                val resumePos = if (isPlaybackCompleted(savedPos, savedDur)) 0L else savedPos
                _playbackResumePosition.value = resumePos

                // Load episodes of the current season if they are not loaded yet or do not contain this episode
                if (_episodes.value.isEmpty() || _episodes.value.none { it.id == episode.id }) {
                    try {
                        if (Scraper.isCatalogItem(item)) {
                            val czSeasons = Scraper.getCinezoSeasons(item)
                            _seasons.value = czSeasons
                            val targetSn = czSeasons.find { it.number == seasonNumber }
                            if (targetSn != null) {
                                _episodes.value = targetSn.episodes
                                _selectedSeasonNumber.value = seasonNumber
                            }
                        } else {
                        when (provider) {
                            "StreamingCommunity" -> {
                                val loadedEpisodes = Scraper.getStreamingCommunityEpisodes(item, seasonNumber)
                                _episodes.value = loadedEpisodes
                                _selectedSeasonNumber.value = seasonNumber
                            }
                            "EuroStreaming" -> {
                                val esSeasons = Scraper.getEuroStreamingSeasons(item)
                                _seasons.value = esSeasons
                                val targetSn = esSeasons.find { it.number == seasonNumber }
                                if (targetSn != null) {
                                    _episodes.value = targetSn.episodes
                                    _selectedSeasonNumber.value = seasonNumber
                                }
                            }
                            "Cinezo" -> {
                                val czSeasons = Scraper.getCinezoSeasons(item)
                                _seasons.value = czSeasons
                                val targetSn = czSeasons.find { it.number == seasonNumber }
                                if (targetSn != null) {
                                    _episodes.value = targetSn.episodes
                                    _selectedSeasonNumber.value = seasonNumber
                                }
                            }
                            "AnimeWorld" -> {
                                val awEpisodes = Scraper.getAnimeWorldEpisodes(item)
                                _episodes.value = awEpisodes
                                _seasons.value = listOf(Season(1, "Stagione 1", awEpisodes))
                                _selectedSeasonNumber.value = 1
                            }
                            "AnimeUnity" -> {
                                val auEpisodes = Scraper.getAnimeUnityEpisodes(item.id)
                                _episodes.value = auEpisodes
                                _seasons.value = listOf(Season(1, "Stagione 1", auEpisodes))
                                _selectedSeasonNumber.value = 1
                            }
                            else -> { // MostraGuarda and proxies
                                val mgSeasons = Scraper.getMostraGuardaSeasons(item)
                                _seasons.value = mgSeasons
                                val targetSn = mgSeasons.find { it.number == seasonNumber }
                                if (targetSn != null) {
                                    _episodes.value = targetSn.episodes
                                    _selectedSeasonNumber.value = seasonNumber
                                }
                            }
                        }
                        }
                    } catch (e: Exception) {
                        Log.e("MainViewModel", "Error reloading episodes list on playEpisode", e)
                    }
                }

                var extractionItem = item
                var extractionEpisode = episode
                if (Scraper.isCatalogItem(item)) {
                    findStreamingCommunityMatch(item)?.let { match ->
                        extractionItem = matchWithCatalogMetadata(item, match)
                        if (!match.isMovie) {
                            val scEpisodes = runCatching { Scraper.getStreamingCommunityEpisodes(match, seasonNumber) }
                                .getOrDefault(emptyList())
                            scEpisodes.firstOrNull { it.number == episode.number }?.let { mapped ->
                                extractionEpisode = mapped
                            }
                        }
                    }
                }
                val streamUrl = try {
                    when (provider) {
                        "StreamingCommunity" -> Scraper.extractStreamingCommunityUrl(extractionItem, extractionEpisode.id)
                        "AnimeWorld" -> Scraper.extractAnimeWorldUrl(extractionItem, extractionEpisode.id)
                        "EuroStreaming" -> Scraper.extractEuroStreamingUrl(extractionItem, seasonNumber, extractionEpisode.number)
                        "Cinezo" -> Scraper.extractCinezoUrl(extractionItem, seasonNumber, extractionEpisode.number)
                        "AnimeUnity" -> Scraper.extractAnimeUnityUrl(extractionEpisode.id)
                        else -> Scraper.extractMostraGuardaUrl(extractionItem, seasonNumber, extractionEpisode.number)
                    }
                } catch (e: Exception) {
                    if (provider != "StreamingCommunity" && Scraper.isCatalogItem(item) && extractionItem !== item) {
                        Scraper.extractStreamingCommunityUrl(extractionItem, extractionEpisode.id)
                    } else throw e
                }
                _activeStreamUrl.value = streamUrl

                // Log Play to Sentry
                com.aistudio.streamforge.SentryManager.logContentPlay("${item.name} S${seasonNumber}E${episode.number}", provider, "episode")

                // Save to Continue Watching locally. (Feature 2)
                // This updates the single entry representing the movie/series because id is based on "${provider}_${item.id}"
                saveContinueWatching(
                    item = item,
                    episode = episode,
                    seasonNum = seasonNumber,
                    positionMillis = resumePos
                )
            } catch (e: Exception) {
                Log.e("MainViewModel", "Extraction error", e)
                _streamError.value = "Impossibile estrarre il link di streaming: ${e.message}"
            } finally {
                _isExtractingStream.value = false
            }
        }
    }

    // Cambia la lingua (it/en) del contenuto attualmente in riproduzione, senza uscire dal player.
    // Al momento la scelta della lingua audio dipende dalla versione del sito sorgente
    // (StreamingCommunity espone un dominio/versione "it" e una "en"), quindi il cambio
    // richiede una nuova estrazione del link dello stream, non un semplice switch di traccia.
    fun switchPlaybackLanguage(lang: String, currentPositionMillis: Long = 0L) {
        val current = _selectedMediaItem.value ?: return
        if (current.providerLanguage == lang) return

        val provider = _selectedProvider.value
        val currentEpisode = _currentPlayingEpisode.value
        val currentSeason = _currentPlayingSeason.value
        val positionBeforeSwitch = currentPositionMillis

        prefs.edit().putString("provider_language", lang).apply()
        _providerLanguage.value = lang
        updateScraperSettings()

        val updatedItem = current.copy(providerLanguage = lang)
        _selectedMediaItem.value = updatedItem

        if (provider != "StreamingCommunity") {
            // Le altre fonti non hanno un concetto di lingua a livello di stream: non c'è altro da fare.
            return
        }

        _isExtractingStream.value = true
        _streamError.value = null

        viewModelScope.launch {
            try {
                if (currentEpisode != null && currentSeason != null) {
                    // Ricarica la lista episodi nella nuova versione linguistica, poi riestrae
                    // lo stream dell'episodio che si stava guardando, mantenendo la posizione.
                    val scSeasons = withContext(Dispatchers.IO) { Scraper.getStreamingCommunitySeasons(updatedItem) }
                    _seasons.value = scSeasons
                    val matchingSeason = scSeasons.find { it.number == currentSeason }
                    val newEpisodes = matchingSeason?.episodes ?: emptyList()
                    _episodes.value = newEpisodes
                    val matchingEpisode = newEpisodes.find { it.number == currentEpisode.number } ?: currentEpisode

                    _playbackResumePosition.value = positionBeforeSwitch
                    val streamUrl = withContext(Dispatchers.IO) {
                        Scraper.extractStreamingCommunityUrl(updatedItem, matchingEpisode.id)
                    }
                    _currentPlayingEpisode.value = matchingEpisode
                    _activeStreamUrl.value = streamUrl
                } else {
                    // Film: riestrae semplicemente il link nella nuova lingua, mantenendo la posizione.
                    _playbackResumePosition.value = positionBeforeSwitch
                    val streamUrl = withContext(Dispatchers.IO) {
                        Scraper.extractStreamingCommunityUrl(updatedItem, null)
                    }
                    _activeStreamUrl.value = streamUrl
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Switch playback language failed", e)
                _streamError.value = "Impossibile cambiare lingua: ${e.message}"
            } finally {
                _isExtractingStream.value = false
                _resumingItemId.value = null
            }
        }
    }

    fun playNextEpisode() {
        val item = _selectedMediaItem.value ?: return
        val currentEp = _currentPlayingEpisode.value ?: return
        val currentSn = _currentPlayingSeason.value ?: return
        val nextEp = _episodes.value.find { it.number == currentEp.number + 1 }
        if (nextEp != null) {
            playEpisode(item, currentSn, nextEp)
        }
    }

    fun toggleFavorite() {
        val item = _selectedMediaItem.value ?: return
        val provider = _selectedProvider.value
        val uniqueId = "${provider}_${item.id}"
        viewModelScope.launch(Dispatchers.IO) {
            val exists = favDao.isFavoriteSync(uniqueId)
            if (exists) {
                favDao.deleteById(uniqueId)
                Log.d("MainViewModel", "Removed favorite: $uniqueId")
            } else {
                val favItem = FavoriteItem(
                    id = uniqueId,
                    provider = provider,
                    mediaId = item.id,
                    name = item.name,
                    type = item.type,
                    slug = item.slug,
                    posterUrl = item.posterUrl,
                    year = item.year,
                    timestamp = System.currentTimeMillis()
                )
                favDao.insert(favItem)
                Log.d("MainViewModel", "Added favorite: $uniqueId")
            }
            AndroidAccountManager.setFavorite(serverItem(item, provider), !exists)
        }
    }

    fun clearPlayerState() {
        _activeStreamUrl.value = null
        _streamError.value = null
        _resumingItemId.value = null
        _playerRecommendations.value = emptyList()
        refreshHomeRecommendations()
    }

    fun deleteContinueWatchingItem(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.getById(id)
            dao.deleteById(id)
            if (existing != null) {
                episodeProgressDao.deleteForMedia(existing.provider, existing.mediaId)
                val isMovie = isMovieType(existing.type)
                val season = if (isMovie) 0 else (existing.lastSeasonNumber ?: 1)
                val episode = if (isMovie) 0 else (existing.lastEpisodeNumber ?: 1)
                AndroidAccountManager.removeProgress(serverItemId(existing.provider, existing.mediaId, existing.slug), season, episode)
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            historyDao.deleteAll()
            AndroidAccountManager.clearHistory()
            _homeRecommended.value = emptyList()
            _playerRecommendations.value = emptyList()
        }
    }

    fun updatePlaybackPosition(positionMillis: Long, durationMillis: Long) {
        val item = _selectedMediaItem.value ?: return
        val currentEp = _currentPlayingEpisode.value
        val currentSn = _currentPlayingSeason.value
        viewModelScope.launch(Dispatchers.IO) {
            saveContinueWatching(
                item = item,
                episode = currentEp,
                seasonNum = currentSn,
                positionMillis = positionMillis,
                durationMillis = durationMillis
            )
        }
    }

    private suspend fun saveContinueWatching(
        item: MediaItem,
        episode: Episode?,
        seasonNum: Int?,
        positionMillis: Long? = 0L,
        durationMillis: Long? = 0L
    ) = withContext(Dispatchers.IO) {
        val provider = _selectedProvider.value
        val uniqueDbId = "${provider}_${item.id}"

        if (episode != null && seasonNum != null) {
            val existing = episodeProgressDao.get(provider, item.id, seasonNum, episode.id)
            // Non azzerare subito la barra piena di un episodio già completato quando lo si riapre da zero.
            if (existing == null || (durationMillis ?: 0L) > 0L || (positionMillis ?: 0L) > 0L) {
                episodeProgressDao.upsert(
                    EpisodeProgress(
                        provider = provider,
                        mediaId = item.id,
                        seasonNumber = seasonNum,
                        episodeId = episode.id,
                        episodeNumber = episode.number,
                        positionMillis = positionMillis ?: 0L,
                        durationMillis = durationMillis ?: 0L,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }

        val dbItem = ContinueWatchingItem(
            id = uniqueDbId,
            provider = provider,
            mediaId = item.id,
            name = item.name,
            type = item.type,
            slug = item.slug,
            posterUrl = item.posterUrl,
            year = item.year,
            lastEpisodeId = episode?.id,
            lastEpisodeNumber = episode?.number,
            lastEpisodeName = episode?.name,
            lastSeasonNumber = seasonNum,
            timestamp = System.currentTimeMillis(),
            lastPositionMillis = positionMillis,
            durationMillis = durationMillis
        )
        dao.insert(dbItem)
        
        // Save to History (Feature Request)
        val historyItem = com.example.data.database.HistoryItem(
            provider = provider,
            mediaId = item.id,
            name = item.name,
            type = item.type,
            slug = item.slug,
            posterUrl = item.posterUrl,
            year = item.year,
            timestamp = System.currentTimeMillis()
        )
        historyDao.insert(historyItem)

        if (AndroidAccountManager.currentSession() != null) {
            val isMovie = isMovieType(item.type)
            val body = JSONObject()
                .put("item", serverItem(item, provider))
                .put("season", if (isMovie) 0 else (seasonNum ?: 1))
                .put("episode", if (isMovie) 0 else (episode?.number ?: 1))
                .put("position", (positionMillis ?: 0L).coerceAtLeast(0L) / 1000.0)
                .put("duration", (durationMillis ?: 0L).coerceAtLeast(0L) / 1000.0)
            AndroidAccountManager.pushProgress(body)
        }

        Log.d("MainViewModel", "Saved to continue watching: $uniqueDbId, lastEp: ${episode?.number}, pos: $positionMillis, dur: $durationMillis")
    }

    /* =====================================================================================
       ACCOUNT STREAMFORGE (OPZIONALE) — MOBILE E TV
       ===================================================================================== */

    fun startAccountLogin() {
        accountLoginJob?.cancel()
        _accountError.value = null
        _accountChallenge.value = null
        _accountBusy.value = true
        accountLoginJob = viewModelScope.launch {
            try {
                val challenge = AndroidAccountManager.startDeviceLogin()
                _accountChallenge.value = challenge
                val session = AndroidAccountManager.pollDeviceLogin(challenge) { !isActive }
                _accountSession.value = session
                _accountChallenge.value = null
                _accountBusy.value = false
                runCatching {
                    performAccountSync()
                    _accountSession.value = AndroidAccountManager.currentSession() ?: session
                }
            } catch (e: CancellationException) {
                _accountChallenge.value = null
                _accountBusy.value = false
            } catch (e: Exception) {
                _accountChallenge.value = null
                _accountBusy.value = false
                _accountError.value = e.message ?: "Accesso non riuscito."
            }
        }
    }

    fun cancelAccountLogin() {
        accountLoginJob?.cancel()
        accountLoginJob = null
        _accountChallenge.value = null
        _accountBusy.value = false
        _accountError.value = null
    }

    fun logoutAccount() {
        accountLoginJob?.cancel()
        accountLoginJob = null
        _accountError.value = null
        _accountBusy.value = true
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { AndroidAccountManager.logout() } }
            _accountSession.value = null
            _accountChallenge.value = null
            _accountBusy.value = false
        }
    }

    fun syncAccount() {
        _accountError.value = null
        _accountBusy.value = true
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { performAccountSync() }
                _accountSession.value = AndroidAccountManager.currentSession() ?: _accountSession.value
            }
            result.onFailure { e ->
                if (e is AndroidAccountException && e.code == "unauthenticated") {
                    _accountSession.value = null
                    _accountError.value = e.message
                } else {
                    _accountError.value = "Sincronizzazione non riuscita. I dati locali sono al sicuro."
                }
            }
            _accountBusy.value = false
        }
    }

    /** Sincronizzazione silenziosa all'apertura/ripresa dell'app (mobile e TV). */
    fun syncAccountOnForeground() {
        if (accountLoginJob?.isActive == true) return
        viewModelScope.launch {
            val session = _accountSession.value ?: runCatching {
                withContext(Dispatchers.IO) { AndroidAccountManager.restoreSession() }
            }.getOrNull() ?: return@launch
            _accountSession.value = session
            runCatching { withContext(Dispatchers.IO) { performAccountSync() } }
            _accountSession.value = AndroidAccountManager.currentSession() ?: session
        }
    }

    private suspend fun performAccountSync() = accountSyncMutex.withLock {
        val favorites = JSONArray()
        val favs = runCatching { favDao.getAll().first() }.getOrDefault(emptyList())
        val favMeta = HashMap<String, MetaInfo>()
        favs.forEach { f ->
            favorites.put(serverItemRaw(f.provider, f.mediaId, f.name, f.type, f.slug, f.posterUrl, f.year))
            favMeta["${f.provider}_${f.mediaId}"] = MetaInfo(f.provider, f.mediaId, f.name, f.type, f.slug, f.posterUrl, f.year)
        }
        val continueItems = runCatching { dao.getAll().first() }.getOrDefault(emptyList())
        val episodes = runCatching { episodeProgressDao.getAll().first() }.getOrDefault(emptyList())
        val history = runCatching { historyDao.getRecent(120) }.getOrDefault(emptyList())
        val meta = HashMap<String, MetaInfo>(favMeta)
        continueItems.forEach { c -> meta["${c.provider}_${c.mediaId}"] = MetaInfo(c.provider, c.mediaId, c.name, c.type, c.slug, c.posterUrl, c.year) }
        history.forEach { h ->
            val key = "${h.provider}_${h.mediaId}"
            if (!meta.containsKey(key)) {
                meta[key] = MetaInfo(h.provider, h.mediaId, h.name, h.type, h.slug, h.posterUrl, h.year)
            }
        }

        val progressByKey = LinkedHashMap<String, Pair<Long, JSONObject>>()
        fun addProgress(
            provider: String,
            mediaId: Long,
            season: Int,
            episode: Int,
            posMs: Long,
            durMs: Long,
            timestampMs: Long
        ) {
            val info = meta["${provider}_${mediaId}"] ?: MetaInfo(provider, mediaId, "Titolo $mediaId", "movie", "", null, null)
            val itemJson = serverItemRaw(info.provider, info.mediaId, info.name, info.type, info.slug, info.posterUrl, info.year)
            val key = "${itemJson.optString("id")}|$season|$episode"
            if (posMs <= 0L && durMs <= 0L) return
            val existing = progressByKey[key]
            if (existing != null && existing.first >= timestampMs) return
            val body = JSONObject()
                .put("item", itemJson)
                .put("season", season)
                .put("episode", episode)
                .put("position", posMs.coerceAtLeast(0L) / 1000.0)
                .put("duration", durMs.coerceAtLeast(0L) / 1000.0)
                .put("updated_at_ms", timestampMs)
            progressByKey[key] = timestampMs to body
        }
        continueItems.forEach { c ->
            val isMovie = isMovieType(c.type)
            if (isMovie) {
                addProgress(c.provider, c.mediaId, 0, 0, c.lastPositionMillis ?: 0L, c.durationMillis ?: 0L, c.timestamp)
            } else {
                addProgress(c.provider, c.mediaId, c.lastSeasonNumber ?: 1, c.lastEpisodeNumber ?: 1, c.lastPositionMillis ?: 0L, c.durationMillis ?: 0L, c.timestamp)
            }
        }
        episodes.forEach { e ->
            addProgress(e.provider, e.mediaId, e.seasonNumber, e.episodeNumber, e.positionMillis, e.durationMillis, e.timestamp)
        }
        val progress = JSONArray()
        progressByKey.values.forEach { progress.put(it.second) }

        val state = AndroidAccountManager.sync(favorites, progress)
        applyServerStateToRoom(state)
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

    private suspend fun applyServerStateToRoom(state: JSONObject) {
        state.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val parsed = entryFromServer(item, 0, 0, 0.0, 0.0) ?: continue
                val uniqueId = "${parsed.provider}_${parsed.mediaId}"
                if (runCatching { favDao.isFavoriteSync(uniqueId) }.getOrDefault(true)) continue
                runCatching {
                    favDao.insert(
                        FavoriteItem(
                            id = uniqueId,
                            provider = parsed.provider,
                            mediaId = parsed.mediaId,
                            name = parsed.name,
                            type = parsed.type,
                            slug = parsed.slug,
                            posterUrl = parsed.posterUrl,
                            year = parsed.year,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        val latestContinue = HashMap<String, Pair<Long, ContinueWatchingItem>>()
        state.optJSONArray("progress")?.let { arr ->
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val item = row.optJSONObject("item") ?: continue
                val season = row.optInt("season", 0)
                val episode = row.optInt("episode", 0)
                val positionMs = (row.optDouble("position", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                val durationMs = (row.optDouble("duration", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                val serverTs = serverTimestampMs(row)
                val parsed = entryFromServer(item, season, episode, row.optDouble("position", 0.0), row.optDouble("duration", 0.0)) ?: continue
                val uniqueId = "${parsed.provider}_${parsed.mediaId}"
                runCatching {
                    if (parsed.type == "movie") {
                        val candidate = ContinueWatchingItem(
                            id = uniqueId,
                            provider = parsed.provider,
                            mediaId = parsed.mediaId,
                            name = parsed.name,
                            type = parsed.type,
                            slug = parsed.slug,
                            posterUrl = parsed.posterUrl,
                            year = parsed.year,
                            lastEpisodeId = null,
                            lastEpisodeNumber = null,
                            lastEpisodeName = null,
                            lastSeasonNumber = null,
                            timestamp = serverTs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                            lastPositionMillis = positionMs,
                            durationMillis = durationMs
                        )
                        val best = latestContinue[uniqueId]
                        if (best == null || serverTs > best.first) {
                            latestContinue[uniqueId] = serverTs to candidate
                        }
                    } else if (season > 0 && episode > 0) {
                        val epId = episode.toLong()
                        val existing = episodeProgressDao.get(parsed.provider, parsed.mediaId, season, epId)
                        val samePosition = existing != null &&
                            kotlin.math.abs(existing.positionMillis - positionMs) <= 1500L &&
                            kotlin.math.abs(existing.durationMillis - durationMs) <= 1500L
                        val shouldUpdate = existing == null ||
                            (samePosition && serverTs > 0L) ||
                            (serverTs > 0L && serverTs > existing.timestamp) ||
                            (existing.positionMillis <= 0L && serverTs > 0L)
                        if (shouldUpdate) {
                            episodeProgressDao.upsert(
                                EpisodeProgress(
                                    provider = parsed.provider,
                                    mediaId = parsed.mediaId,
                                    seasonNumber = season,
                                    episodeId = epId,
                                    episodeNumber = episode,
                                    positionMillis = positionMs,
                                    durationMillis = durationMs,
                                    timestamp = serverTs.takeIf { it > 0L } ?: existing?.timestamp ?: System.currentTimeMillis()
                                )
                            )
                        }
                        val candidate = ContinueWatchingItem(
                            id = uniqueId,
                            provider = parsed.provider,
                            mediaId = parsed.mediaId,
                            name = parsed.name,
                            type = parsed.type,
                            slug = parsed.slug,
                            posterUrl = parsed.posterUrl,
                            year = parsed.year,
                            lastEpisodeId = epId,
                            lastEpisodeNumber = episode,
                            lastEpisodeName = "Episodio $episode",
                            lastSeasonNumber = season,
                            timestamp = serverTs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                            lastPositionMillis = positionMs,
                            durationMillis = durationMs
                        )
                        val best = latestContinue[uniqueId]
                        if (best == null || serverTs > best.first) {
                            latestContinue[uniqueId] = serverTs to candidate
                        }
                    }
                }
            }
        }
        latestContinue.forEach { (uniqueId, pair) ->
            val (serverTs, candidate) = pair
            runCatching {
                val existing = dao.getById(uniqueId)
                val differentEpisode = existing != null &&
                    (existing.lastSeasonNumber != candidate.lastSeasonNumber ||
                        existing.lastEpisodeNumber != candidate.lastEpisodeNumber)
                val shouldUpdate = existing == null ||
                    (serverTs > 0L && serverTs > existing.timestamp) ||
                    (serverTs > 0L && serverTs == existing.timestamp && differentEpisode) ||
                    ((existing.lastPositionMillis ?: 0L) <= 0L && serverTs >= existing.timestamp)
                if (shouldUpdate) {
                    dao.insert(candidate.copy(timestamp = serverTs.takeIf { it > 0L } ?: existing?.timestamp ?: System.currentTimeMillis()))
                }
            }
        }
    }

    private data class MetaInfo(
        val provider: String,
        val mediaId: Long,
        val name: String,
        val type: String,
        val slug: String,
        val posterUrl: String?,
        val year: String?
    )

    private data class ParsedServerItem(
        val provider: String,
        val mediaId: Long,
        val name: String,
        val type: String,
        val slug: String,
        val posterUrl: String?,
        val year: String?
    )

    private fun isMovieType(type: String): Boolean =
        type.lowercase() in listOf("film", "movie", "ova")

    private fun providerShort(provider: String): String = when (provider) {
        "AnimeUnity" -> "AU"
        "AnimeWorld" -> "AW"
        "EuroStreaming" -> "ES"
        "Cinezo" -> "CZ"
        "MostraGuarda" -> "MG"
        else -> "SC"
    }

    private fun providerKey(provider: String): String = when (provider) {
        "AnimeUnity" -> "animeunity"
        "AnimeWorld" -> "animeworld"
        "EuroStreaming" -> "eurostreaming"
        "Cinezo" -> "cinezo"
        "MostraGuarda" -> "mostraguarda"
        else -> "streamingcommunity"
    }

    private fun providerLabelFromShort(short: String): String = when (short) {
        "AU" -> "AnimeUnity"
        "AW" -> "AnimeWorld"
        "ES" -> "EuroStreaming"
        "CZ" -> "Cinezo"
        "MG" -> "MostraGuarda"
        else -> "StreamingCommunity"
    }

    private fun providerLabelFromSource(source: String): String = when (source.lowercase()) {
        "animeunity" -> "AnimeUnity"
        "animeworld" -> "AnimeWorld"
        "eurostreaming" -> "EuroStreaming"
        "cinezo" -> "Cinezo"
        "mostraguarda" -> "MostraGuarda"
        else -> "StreamingCommunity"
    }

    private fun serverItemId(provider: String, mediaId: Long, slug: String): String {
        val imdb = if (slug.startsWith("cinemeta:")) slug.removePrefix("cinemeta:") else ""
        return if (Regex("^tt\\d{4,12}$").matches(imdb)) imdb else "desktop-${providerShort(provider)}-$mediaId"
    }

    private fun serverItem(item: MediaItem, provider: String): JSONObject =
        serverItemRaw(provider, item.id, item.name, item.type, item.slug, item.posterUrl, item.year)

    private fun serverItemRaw(
        provider: String,
        mediaId: Long,
        name: String,
        type: String,
        slug: String,
        posterUrl: String?,
        year: String?
    ): JSONObject {
        val imdb = if (slug.startsWith("cinemeta:")) slug.removePrefix("cinemeta:") else ""
        val validImdb = if (Regex("^tt\\d{4,12}$").matches(imdb)) imdb else ""
        val id = if (validImdb.isNotEmpty()) validImdb else "desktop-${providerShort(provider)}-$mediaId"
        return JSONObject()
            .put("id", id)
            .put("name", name.ifBlank { "Titolo $mediaId" })
            .put("kind", if (isMovieType(type)) "movie" else "series")
            .put("poster", posterUrl.orEmpty())
            .put("backdrop", "")
            .put("summary", "")
            .put("year", year.orEmpty())
            .put("rating", "")
            .put("genres", JSONArray())
            .put("source", if (validImdb.isNotEmpty()) "catalog" else providerKey(provider))
            .put("language", _providerLanguage.value)
            .put("url", "")
            .put("subtitle", "")
    }

    private fun entryFromServer(
        item: JSONObject,
        season: Int,
        episode: Int,
        positionSeconds: Double,
        durationSeconds: Double
    ): ParsedServerItem? {
        val idStr = item.optString("id").trim()
        val name = item.optString("name").trim()
        if (idStr.isEmpty() || name.isEmpty()) return null
        var mediaId: Long
        var slug = ""
        var provider = "StreamingCommunity"
        if (Regex("^tt\\d{4,12}$").matches(idStr)) {
            mediaId = kotlin.math.abs(idStr.removePrefix("tt").toLongOrNull() ?: idStr.hashCode().toLong()).coerceAtLeast(1L)
            slug = "cinemeta:$idStr"
        } else if (idStr.startsWith("desktop-")) {
            val parts = idStr.split('-', limit = 3)
            if (parts.size == 3) {
                provider = providerLabelFromShort(parts[1])
                mediaId = parts[2].toLongOrNull() ?: kotlin.math.abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            } else {
                mediaId = kotlin.math.abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            }
        } else {
            mediaId = kotlin.math.abs(idStr.hashCode().toLong()).coerceAtLeast(1L)
            slug = idStr
            provider = providerLabelFromSource(item.optString("source"))
        }
        val type = if (item.optString("kind", "movie") == "series") "tv" else "movie"
        return ParsedServerItem(
            provider = provider,
            mediaId = mediaId,
            name = name,
            type = type,
            slug = slug,
            posterUrl = item.optString("poster").takeIf { it.isNotBlank() },
            year = item.optString("year").takeIf { it.isNotBlank() }
        )
    }

    private fun isPlaybackCompleted(positionMillis: Long, durationMillis: Long): Boolean =
        durationMillis > 0L && (
            positionMillis >= durationMillis - 5_000L ||
                positionMillis.toFloat() / durationMillis.toFloat() >= 0.95f
        )
}

class MainViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
