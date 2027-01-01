package com.aistudio.streamforge.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.awt.SwingPanel
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.data.model.RecommendationSeed
import com.example.data.model.Season
import com.example.data.network.DomainManager
import com.example.data.network.HttpClient
import com.example.data.network.Scraper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import java.io.File
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import javax.imageio.ImageIO
import javax.swing.JEditorPane
import javax.swing.event.HyperlinkEvent

/** Pages mirroring the Android navigation architecture. */
private enum class DesktopPage { HOME, SEARCH, CONTINUE, FAVORITES, SETTINGS, DETAILS, PLAYER }

/** Supported providers persisted with library items. */
private enum class Provider(val label: String, val shortCode: String) {
    STREAMING_COMMUNITY("StreamingCommunity", "SC"),
    ANIME_UNITY("AnimeUnity", "AU"),
    ANIME_WORLD("AnimeWorld", "AW"),
    EURO_STREAMING("EuroStreaming", "ES"),
    CINEZO("Cinezo", "CZ");

    companion object {
        fun from(value: String) = entries.firstOrNull { it.label == value } ?: STREAMING_COMMUNITY
    }
}

private enum class DesktopUpdatePhase { AVAILABLE, DOWNLOADING, READY }

/**
 * Schermata di aggiornamento mostrata solo quando esiste davvero un aggiornamento
 * (il controllo avviene in background). Tema 60/30/10 Desktop.
 */
@Composable
private fun DesktopUpdateOverlay(strings: DesktopStrings, update: DesktopUpdateInfo, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(DesktopUpdatePhase.AVAILABLE) }
    var downloaded by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(update.sizeBytes) }
    var installerFile by remember { mutableStateOf<java.io.File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun startDownload(target: DesktopUpdateInfo) {
        scope.launch {
            phase = DesktopUpdatePhase.DOWNLOADING
            errorMessage = null
            runCatching {
                DesktopUpdater.downloadUpdate(target) { done, sum ->
                    downloaded = done
                    if (sum > 0) total = sum
                }
            }.onSuccess {
                installerFile = it
                phase = DesktopUpdatePhase.READY
            }.onFailure {
                errorMessage = it.message
                phase = DesktopUpdatePhase.AVAILABLE
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(DesktopColors.Background).padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .background(DesktopColors.Surface, RoundedCornerShape(24.dp))
                .border(1.dp, DesktopColors.Border, RoundedCornerShape(24.dp))
                .padding(horizontal = 40.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(DesktopColors.AccentTint, CircleShape)
                    .border(1.dp, DesktopColors.AccentBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.SystemUpdate, null, tint = DesktopColors.Accent, modifier = Modifier.size(34.dp))
            }

            when (phase) {
                DesktopUpdatePhase.AVAILABLE -> {
                    Text(strings.updateAvailableTitle, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Row(
                        modifier = Modifier
                            .background(DesktopColors.SurfaceVariant, RoundedCornerShape(12.dp))
                            .border(1.dp, DesktopColors.Border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(DesktopUpdater.currentVersion, color = DesktopColors.TextSecondary, style = MaterialTheme.typography.titleMedium)
                        Text("→", color = DesktopColors.Accent, fontWeight = FontWeight.Bold)
                        Text(update.versionName, color = DesktopColors.AccentGold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                    if (update.notes.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DesktopColors.SurfaceVariant, RoundedCornerShape(12.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(strings.updateWhatsNew, color = DesktopColors.Accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(update.notes, color = DesktopColors.TextBody, style = MaterialTheme.typography.bodyMedium, maxLines = 7, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(strings.updatePreservedNote, color = DesktopColors.TextSecondary, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    if (errorMessage != null) {
                        Text("Error: $errorMessage", color = DesktopColors.Danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = { startDownload(update) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                    ) { Text(strings.updateInstallNow, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = onDismiss) { Text(strings.updateLater, color = DesktopColors.TextSecondary) }
                }

                DesktopUpdatePhase.DOWNLOADING -> {
                    Text(strings.updateDownloading, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    val fraction = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = DesktopColors.Accent,
                        trackColor = DesktopColors.SurfaceVariant,
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                    )
                    Text("${desktopFormatBytes(downloaded)} / ${desktopFormatBytes(total)}", color = DesktopColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }

                DesktopUpdatePhase.READY -> {
                    Text(strings.updateAvailableTitle, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Text(strings.updatePreservedNote, color = DesktopColors.TextSecondary, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Button(
                        onClick = {
                            val file = installerFile ?: return@Button
                            DesktopUpdater.launchInstaller(file)
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                    ) { Text(strings.updateInstall, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = onDismiss) { Text(strings.updateLater, color = DesktopColors.TextSecondary) }
                }
            }
        }
    }
}

private fun desktopFormatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
    else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
}

@Composable
private fun DesktopSplashScreen(strings: DesktopStrings) {
    val logo = remember {
        runCatching {
            useResource("streamforge-logo.png") { input ->
                ImageIO.read(input)?.toComposeImageBitmap()
            }
        }.getOrNull()
    }
    val transition = rememberInfiniteTransition(label = "desktopSplash")
    val progress by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "desktopSplashProgress"
    )
    Box(
        modifier = Modifier.fillMaxSize().background(DesktopColors.Background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .background(DesktopColors.AccentTint, CircleShape)
                    .border(2.dp, DesktopColors.AccentBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (logo != null) {
                    Image(
                        bitmap = logo,
                        contentDescription = "StreamForge",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(88.dp).clip(CircleShape)
                    )
                } else {
                    Text("SF", color = DesktopColors.Accent, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp)
                }
            }
            Text(
                text = "STREAMFORGE",
                color = DesktopColors.TextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                letterSpacing = 2.sp
            )
            Text(strings.loading, color = DesktopColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(
                progress = { progress },
                color = DesktopColors.Accent,
                trackColor = DesktopColors.SurfaceVariant,
                modifier = Modifier.width(280.dp).height(5.dp)
            )
        }
    }
}

/**
 * Full-featured Compose Desktop companion matching Android's features and
 * redesigned with the mobile-app-ui-design principles (60/30/10, 8pt grid,
 * clear visual hierarchy, smarter search, rich empty states, onboarding).
 */
@Composable
fun StreamForgeDesktopApp(windowState: WindowState) {
    val scope = rememberCoroutineScope()

    // Persisted settings mirroring Android MainViewModel
    var availableUpdate by remember { mutableStateOf<DesktopUpdateInfo?>(null) }
    var showSplash by remember { mutableStateOf(true) }
    var playerRecommendations by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var appLanguage by remember { mutableStateOf(DesktopLibraryStore.appLanguage()) }
    var providerLanguage by remember { mutableStateOf(DesktopLibraryStore.providerLanguage()) }
    var subtitleLanguage by remember { mutableStateOf(DesktopLibraryStore.subtitleLanguage()) }
    var onboardingDone by remember { mutableStateOf(DesktopLibraryStore.isOnboardingCompleted()) }
    val strings = remember(appLanguage) { desktopStringsFor(appLanguage) }

    var page by remember { mutableStateOf(DesktopPage.HOME) }
    var previousPage by remember { mutableStateOf(DesktopPage.HOME) }
    var selectedProvider by remember { mutableStateOf(Provider.STREAMING_COMMUNITY) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var recentSearches by remember { mutableStateOf(DesktopLibraryStore.recentSearches()) }

    var homeMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var homeSeries by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var homeAction by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var homeComedy by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var recommended by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isHomeLoading by remember { mutableStateOf(true) }
    var homeError by remember { mutableStateOf<String?>(null) }

    var selectedItem by remember { mutableStateOf<MediaItem?>(null) }
    var selectedItemProvider by remember { mutableStateOf(Provider.STREAMING_COMMUNITY) }
    var seasons by remember { mutableStateOf<List<Season>>(emptyList()) }
    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var selectedSeason by remember { mutableStateOf<Season?>(null) }
    var isLoadingDetails by remember { mutableStateOf(false) }
    var detailsError by remember { mutableStateOf<String?>(null) }

    var currentEntry by remember { mutableStateOf<LibraryEntry?>(null) }
    var playbackUrl by remember { mutableStateOf<String?>(null) }
    var favorites by remember { mutableStateOf(DesktopLibraryStore.favorites()) }
    var continued by remember { mutableStateOf(DesktopLibraryStore.continueWatching()) }
    var status by remember { mutableStateOf(strings.ready) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    // Account web opzionale: l'app resta completamente utilizzabile senza login.
    var accountSession by remember { mutableStateOf<AccountSession?>(null) }
    var accountRestoring by remember { mutableStateOf(true) }
    var accountBusy by remember { mutableStateOf(false) }
    var accountChallenge by remember { mutableStateOf<DeviceLoginChallenge?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var accountLoginJob by remember { mutableStateOf<Job?>(null) }

    fun applyScraperSettings() {
        Scraper.defaultProviderLanguage = providerLanguage
    }

    fun showToast(msg: String) {
        // Evita che messaggi eccezionali enormi (es. valori troppo lunghi) travolgano l'interfaccia.
        val safe = if (msg.length > 240) msg.take(240) + "…" else msg
        toastMessage = safe
        status = safe
    }

    fun toggleFavoriteEntry(entry: LibraryEntry) {
        DesktopLibraryStore.toggleFavorite(entry)
        val updated = DesktopLibraryStore.favorites()
        favorites = updated
        val nowFavorite = updated.any { it.provider == entry.provider && it.item.id == entry.item.id }
        DesktopAccountManager.onFavoriteChanged(entry, nowFavorite)
    }

    // Auto-dismiss transient toast
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            kotlinx.coroutines.delay(3200)
            toastMessage = null
        }
    }

    suspend fun personalizedRecommendations(
        extraSeed: MediaItem? = null,
        moviesOnly: Boolean = false
    ): List<MediaItem> {
        val history = DesktopLibraryStore.history()
        val cont = DesktopLibraryStore.continueWatching()
        val favs = DesktopLibraryStore.favorites()
        val seeds = mutableListOf<RecommendationSeed>()
        extraSeed?.let { seeds += RecommendationSeed(it.name, it.isMovie) }
        history.take(12).forEach { seeds += RecommendationSeed(it.item.name, it.item.isMovie) }
        cont.take(12).forEach { seeds += RecommendationSeed(it.item.name, it.item.isMovie) }
        favs.take(12).forEach { seeds += RecommendationSeed(it.item.name, it.item.isMovie) }
        val filtered = if (moviesOnly) seeds.filter { it.isMovie } else seeds
        val exclude = (history.take(20).map { it.item.name } + cont.map { it.item.name } + favs.map { it.item.name } +
            listOfNotNull(extraSeed?.name)).toSet()
        if (filtered.isEmpty()) return emptyList()
        return runCatching {
            Scraper.getRecommendationsForProfile(filtered, 24, exclude)
        }.getOrDefault(emptyList())
    }

    var homeRecommendationsDirty by remember { mutableStateOf(false) }
    fun refreshHomeRecommendations() {
        if (!homeRecommendationsDirty) return
        homeRecommendationsDirty = false
        scope.launch {
            val recs = runCatching { personalizedRecommendations() }.getOrDefault(emptyList())
            recommended = recs.take(24)
        }
    }

    fun loadHomeData() = scope.launch {
        isHomeLoading = true
        homeError = null
        applyScraperSettings()
        // Le recommendations sono costose (ricerca + metadati per ogni seed): non devono
        // ritardare la visualizzazione della Home, quindi vengono caricate in parallelo.
        scope.launch {
            val recs = runCatching { personalizedRecommendations() }.getOrDefault(emptyList())
            recommended = recs.take(24)
        }
        runCatching {
            val moviesDef = async { runCatching { Scraper.getTrending(true) }.getOrDefault(emptyList()) }
            val seriesDef = async { runCatching { Scraper.getTrending(false) }.getOrDefault(emptyList()) }
            val actionDef = async { runCatching { Scraper.getMoviesByGenre(28) }.getOrDefault(emptyList()) }
            val comedyDef = async { runCatching { Scraper.getMoviesByGenre(35) }.getOrDefault(emptyList()) }
            homeMovies = moviesDef.await()
            homeSeries = seriesDef.await()
            homeAction = actionDef.await()
            homeComedy = comedyDef.await()

            if (homeMovies.isEmpty() && homeSeries.isEmpty() && homeAction.isEmpty() && homeComedy.isEmpty()) {
                homeError = strings.homeLoadError
            }
        }.onFailure {
            homeError = strings.homeLoadError
        }
        isHomeLoading = false
    }

    // Initialize Sentry and scraper settings once; update/domain refresh run in background
    // without blocking the first visible frame or Home loading.
    LaunchedEffect(Unit) {
        val dsn = System.getProperty("SENTRY_DSN") ?: ""
        com.aistudio.streamforge.SentryManager.init(null, dsn)
        applyScraperSettings()
        loadHomeData()
        scope.launch(Dispatchers.IO) {
            runCatching { DomainManager.refreshDomains() }
        }
        val update = runCatching { DesktopUpdater.checkForUpdate() }.getOrNull()
        if (update != null) availableUpdate = update
    }

    LaunchedEffect(Unit) {
        val restored = runCatching {
            withContext(Dispatchers.IO) { DesktopAccountManager.restoreSession() }
        }.getOrNull()
        accountSession = restored
        accountRestoring = false
        if (restored != null) {
            val synced = runCatching {
                withContext(Dispatchers.IO) { DesktopAccountManager.syncAll() }
            }.isSuccess
            if (synced) {
                favorites = DesktopLibraryStore.favorites()
                continued = DesktopLibraryStore.continueWatching()
            }
        }
    }

    LaunchedEffect(isHomeLoading) {
        if (!isHomeLoading) {
            delay(250)
            showSplash = false
        }
    }

    fun navigateTo(newPage: DesktopPage) {
        if (page != newPage) {
            previousPage = page
            page = newPage
            if (newPage == DesktopPage.HOME) refreshHomeRecommendations()
        }
    }

    fun copyToClipboard(text: String) {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
    }

    fun performSearch(rawQuery: String = query, provider: Provider = selectedProvider) = scope.launch {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return@launch
        query = trimmed
        selectedProvider = provider
        isSearching = true
        hasSearched = true
        searchError = null
        status = strings.searching
        DesktopLibraryStore.addRecentSearch(trimmed)
        recentSearches = DesktopLibraryStore.recentSearches()
        applyScraperSettings()
        results = runCatching { Scraper.searchCinezo(trimmed) }.onFailure {
            searchError = "${strings.searchError}: ${it.message}"
            showToast("${strings.searchError}: ${it.message}")
        }.getOrDefault(emptyList())
        if (results.isEmpty()) {
            results = runCatching { search(provider, trimmed) }.getOrDefault(emptyList())
        }
        status = strings.resultsCount(results.size)
        isSearching = false
        com.aistudio.streamforge.SentryManager.logSearch(trimmed, provider.label)
    }

    /** Resolves a title/episode and records it before the embedded player starts. */
    fun play(entry: LibraryEntry) = scope.launch {
        status = strings.resolvingStream
        applyScraperSettings()
        // Applica il punto di ripresa salvato (per episodio o film); i contenuti già finiti ripartono da zero.
        val playEntry = entry.copy(resumePositionMs = DesktopLibraryStore.normalizedResumePosition(entry))
        val resolved = runCatching { resolveStreamForEntry(playEntry) }.onFailure {
            showToast("${strings.playbackUnavailable}: ${it.message}")
        }.getOrNull()
        if (resolved != null) {
            val recordedEntry = if (Scraper.isCatalogItem(playEntry.item)) {
                playEntry.copy(provider = Provider.STREAMING_COMMUNITY.label)
            } else playEntry
            playbackUrl = resolved
            val stampedEntry = runCatching { DesktopLibraryStore.saveProgress(recordedEntry) }.getOrDefault(recordedEntry)
            currentEntry = stampedEntry
            DesktopAccountManager.onProgressSaved(stampedEntry)
            continued = DesktopLibraryStore.continueWatching()
            com.aistudio.streamforge.SentryManager.logContentPlay(recordedEntry.item.name, recordedEntry.provider, recordedEntry.item.type)
            playerRecommendations = emptyList()
            // Il player parte subito: i consigli vengono caricati in background.
            navigateTo(DesktopPage.PLAYER)
            homeRecommendationsDirty = true
            if (recordedEntry.item.isMovie) {
                scope.launch {
                    val recs = runCatching {
                        personalizedRecommendations(recordedEntry.item, moviesOnly = true)
                    }.getOrDefault(emptyList()).filter { it.isMovie }.take(18)
                    if (currentEntry?.item?.id == recordedEntry.item.id) playerRecommendations = recs
                }
            }
        }
    }

    /** Opens details and enriches metadata from the public catalog (overview, backdrop, rating). */
    fun openDetails(provider: Provider, item: MediaItem, preferredSeason: Int? = null) = scope.launch {
        isLoadingDetails = true
        detailsError = null
        status = strings.loadingDetails
        selectedItem = item
        selectedItemProvider = provider
        seasons = emptyList()
        episodes = emptyList()
        selectedSeason = null
        navigateTo(DesktopPage.DETAILS)

        applyScraperSettings()
        val enrichedItem = runCatching { Scraper.enrichWithMetadata(item) }.getOrDefault(item)
        selectedItem = enrichedItem
        if (!enrichedItem.isMovie) {
            // Catalog titles always get seasons/episodes from Cinemeta, so details never
            // depend on a third-party provider domain being reachable.
            val loadedSeasons: List<Season> = if (Scraper.isCatalogItem(enrichedItem)) {
                runCatching { Scraper.getCinezoSeasons(enrichedItem) }
                    .onFailure { detailsError = it.message }
                    .getOrDefault(emptyList())
            } else {
                runCatching { loadSeasons(provider, enrichedItem) }
                    .onFailure { detailsError = it.message }
                    .getOrDefault(emptyList())
            }
            seasons = loadedSeasons
            val lastContinued = DesktopLibraryStore.continueWatching().firstOrNull {
                it.provider == provider.label && it.item.id == enrichedItem.id
            }
            val desiredSeason = preferredSeason ?: lastContinued?.seasonNumber
            val targetSeason = desiredSeason?.let { num -> loadedSeasons.firstOrNull { it.number == num } }
                ?: loadedSeasons.firstOrNull()
            selectedSeason = targetSeason
            episodes = targetSeason?.let { s ->
                if (Scraper.isCatalogItem(enrichedItem)) s.episodes
                else runCatching { loadEpisodes(provider, enrichedItem, s) }.getOrDefault(emptyList())
            }.orEmpty()
        }
        isLoadingDetails = false
        status = strings.ready
    }

    /** Switch catalog language (IT / EN) on StreamingCommunity without leaving Details. */
    fun switchDetailsLanguage(newLang: String) {
        val current = selectedItem ?: return
        if (current.providerLanguage == newLang) return
        val updated = current.copy(providerLanguage = newLang)
        providerLanguage = newLang
        DesktopLibraryStore.setProviderLanguage(newLang)
        Scraper.defaultProviderLanguage = newLang
        openDetails(selectedItemProvider, updated, selectedSeason?.number)
    }

    // Show onboarding on first launch (matching Android)
    if (!onboardingDone) {
        DesktopOnboardingScreen(
            strings = strings,
            onFinish = {
                DesktopLibraryStore.setOnboardingCompleted(true)
                onboardingDone = true
            }
        )
        return
    }

    // Update screen appears only when the background check found a newer version.
    availableUpdate?.let { pending ->
        DesktopUpdateOverlay(strings = strings, update = pending, onDismiss = { availableUpdate = null })
        return
    }

    // Splash with logo and loading bar until the Home has fully loaded.
    if (showSplash) {
        DesktopSplashScreen(strings)
        return
    }

    // Embedded MPV Player
    var mpvFailure by remember(playbackUrl) { mutableStateOf<String?>(null) }
    var playerSession by remember(playbackUrl) { mutableStateOf(0) }
    var episodeProgressTick by remember { mutableStateOf(0) }
    val savePlaybackProgress: (Long, Long) -> Unit = { position, duration ->
        currentEntry?.let { entry ->
            val updated = entry.copy(resumePositionMs = position, durationMs = duration)
            val stamped = DesktopLibraryStore.saveProgress(updated)
            currentEntry = stamped
            DesktopAccountManager.onProgressSaved(stamped)
        }
        continued = DesktopLibraryStore.continueWatching()
        episodeProgressTick++
    }
    val openNextEpisode: () -> Unit = {
        val entry = currentEntry
        val now = entry?.episode
        val next = now?.let { current -> episodes.firstOrNull { it.number > current.number } }
        if (entry != null && next != null) {
            play(entry.copy(episode = next, resumePositionMs = 0L, durationMs = 0L))
        }
    }

    if (page == DesktopPage.PLAYER && playbackUrl != null) {
        val playerTitle = currentEntry?.let(::displayTitle).orEmpty()
        val hasNext = currentEntry?.episode?.let { now -> episodes.any { it.number > now.number } } == true
        val playbackHeaders = currentEntry?.let { playbackHeadersFor(Provider.from(it.provider)) }.orEmpty()
        val isScProvider = currentEntry?.provider == Provider.STREAMING_COMMUNITY.label
        // Ricalcola i progressi per stagione quando il player salva una nuova posizione.
        val sheetEpisodeProgress = currentEntry?.let { entry ->
            episodeProgressTick
            DesktopLibraryStore.episodeProgressForSeason(
                entry.provider,
                entry.item.id,
                selectedSeason?.number ?: entry.seasonNumber
            )
        }.orEmpty()

        if (mpvFailure != null) {
            Column(
                modifier = Modifier.fillMaxSize().background(DesktopColors.Background).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(strings.mpvFailed, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.Accent)
                SwingPanel(
                    factory = {
                        JEditorPane("text/html", mpvFailure!!).apply {
                            isEditable = false
                            isOpaque = false
                            background = java.awt.Color(0, 0, 0, 0)
                            addHyperlinkListener { e ->
                                if (e.eventType == HyperlinkEvent.EventType.ACTIVATED) {
                                    runCatching { Desktop.getDesktop().browse(e.url.toURI()) }
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { mpvFailure = null; playerSession++ },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(strings.retryMpv) }
                    OutlinedButton(
                        onClick = { page = previousPage },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DesktopColors.Border)
                    ) { Text(strings.back, color = DesktopColors.TextPrimary) }
                }
            }
        } else {
            key(playerSession) {
                DesktopVlcPlayer(
                    url = playbackUrl!!,
                    title = playerTitle,
                    headers = playbackHeaders,
                    resumeAtMillis = currentEntry?.resumePositionMs ?: 0L,
                    onProgress = savePlaybackProgress,
                    onUnavailable = { _ -> },
                    onBack = { page = previousPage },
                    onNext = openNextEpisode,
                    hasNext = hasNext,
                    isFullscreen = windowState.placement == WindowPlacement.Fullscreen,
                    onToggleFullscreen = {
                        windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen)
                            WindowPlacement.Maximized else WindowPlacement.Fullscreen
                    },
                    onCopyLink = {
                        playbackUrl?.let {
                            copyToClipboard(it)
                            showToast(strings.linkCopied)
                        }
                    },
                    providerLanguage = if (isScProvider) currentEntry?.item?.providerLanguage else null,
                    onSwitchProviderLanguage = if (isScProvider) { newLang, pos ->
                        currentEntry?.let { entry ->
                            val switched = entry.copy(
                                item = entry.item.copy(providerLanguage = newLang),
                                resumePositionMs = pos
                            )
                            play(switched)
                        }
                    } else null,
                    strings = strings,
                    episodes = episodes,
                    seasons = seasons,
                    episodeProgress = sheetEpisodeProgress,
                    selectedSeasonNumber = selectedSeason?.number,
                    recommendations = playerRecommendations,
                    isMovie = currentEntry?.item?.isMovie == true,
                    isFavorite = currentEntry?.let { entry ->
                        favorites.any { it.provider == entry.provider && it.item.id == entry.item.id }
                    } == true,
                    onToggleFavorite = {
                        currentEntry?.let { entry -> toggleFavoriteEntry(entry) }
                    },
                    onSelectSeason = { number ->
                        selectedSeason = seasons.firstOrNull { it.number == number }
                        selectedSeason?.let { season ->
                            scope.launch {
                                val item = selectedItem ?: currentEntry?.item ?: return@launch
                                episodes = if (Scraper.isCatalogItem(item)) season.episodes else runCatching {
                                    loadEpisodes(Provider.from(currentEntry?.provider ?: Provider.STREAMING_COMMUNITY.label), item, season)
                                }.getOrDefault(emptyList())
                            }
                        }
                    },
                    onPlayEpisode = { episode ->
                        currentEntry?.let { entry ->
                            play(entry.copy(episode = episode, resumePositionMs = 0L, durationMs = 0L))
                        }
                    },
                    onOpenRecommendation = { rec ->
                        val provider = Provider.from(currentEntry?.provider ?: Provider.STREAMING_COMMUNITY.label)
                        play(LibraryEntry(provider.label, rec))
                    }
                )
            }
        }
        return
    }

    // Main Application Shell (60/30/10 Obsidian + Elevated Slate Rail + Forge Orange)
    Surface(modifier = Modifier.fillMaxSize(), color = DesktopColors.Background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRailPanel(active = page, strings = strings) { navigateTo(it) }

                AnimatedContent(
                    targetState = page,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) { currentPage ->
                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp)) {
                        when (currentPage) {
                            DesktopPage.HOME -> HomePage(
                                strings = strings,
                                movies = homeMovies,
                                series = homeSeries,
                                actionMovies = homeAction,
                                comedyMovies = homeComedy,
                                continued = continued,
                                recommended = recommended,
                                isLoading = isHomeLoading,
                                error = homeError,
                                onRetry = { loadHomeData() },
                                onOpen = { openDetails(Provider.STREAMING_COMMUNITY, it) },
                                onPlayEntry = { play(it) },
                                onSearch = { navigateTo(DesktopPage.SEARCH) }
                            )

                            DesktopPage.SEARCH -> SearchPage(
                                strings = strings,
                                provider = selectedProvider,
                                query = query,
                                results = results,
                                recentSearches = recentSearches,
                                suggestions = (homeMovies + homeSeries).take(12),
                                hasSearched = hasSearched,
                                isSearching = isSearching,
                                error = searchError,
                                continued = continued,
                                onProvider = { selectedProvider = it },
                                onQuery = { query = it },
                                onSearch = { q -> performSearch(q, selectedProvider) },
                                onClearRecent = {
                                    DesktopLibraryStore.clearRecentSearches()
                                    recentSearches = emptyList()
                                },
                                onOpen = { openDetails(selectedProvider, it) },
                                onFavorite = { item ->
                                    toggleFavoriteEntry(LibraryEntry(selectedProvider.label, item))
                                },
                                isFavorite = { item ->
                                    favorites.any { it.provider == selectedProvider.label && it.item.id == item.id }
                                }
                            )

                            DesktopPage.DETAILS -> selectedItem?.let { item ->
                                val lastWatched = continued.firstOrNull {
                                    it.provider == selectedItemProvider.label && it.item.id == item.id
                                }
                                DetailsPage(
                                    strings = strings,
                                    item = item,
                                    provider = selectedItemProvider,
                                    seasons = seasons,
                                    episodes = episodes,
                                    selectedSeason = selectedSeason,
                                    lastWatched = lastWatched,
                                    isLoading = isLoadingDetails,
                                    error = detailsError,
                                    favorite = favorites.any { it.provider == selectedItemProvider.label && it.item.id == item.id },
                                    onBack = { page = previousPage },
                                    onFavorite = {
                                        toggleFavoriteEntry(LibraryEntry(selectedItemProvider.label, item))
                                    },
                                    onSwitchLanguage = { switchDetailsLanguage(it) },
                                    onSeason = { season ->
                                        scope.launch {
                                            selectedSeason = season
                                            episodes = if (Scraper.isCatalogItem(item)) season.episodes else runCatching {
                                                loadEpisodes(selectedItemProvider, item, season)
                                            }.getOrDefault(emptyList())
                                            status = "${episodes.size} ${strings.episodes.lowercase()}"
                                        }
                                    },
                                    onPlayMovie = {
                                        val resume = if (lastWatched != null && lastWatched.episode == null) lastWatched.resumePositionMs else 0L
                                        play(LibraryEntry(selectedItemProvider.label, item, resumePositionMs = resume))
                                    },
                                    onResumeLast = {
                                        lastWatched?.let { play(it) }
                                    },
                                    onPlayEpisode = { episode ->
                                        play(LibraryEntry(selectedItemProvider.label, item, selectedSeason?.number, episode))
                                    },
                                    onCopy = { entry ->
                                        scope.launch {
                                            status = strings.resolvingStream
                                            runCatching { resolveStreamForEntry(entry) }.onSuccess {
                                                copyToClipboard(it)
                                                showToast(strings.linkCopied)
                                            }.onFailure {
                                                showToast("${strings.playbackUnavailable}: ${it.message}")
                                            }
                                        }
                                    },
                                    onCopySeason = { season ->
                                        scope.launch {
                                            status = strings.resolvingStream
                                            val builder = StringBuilder()
                                            episodes.forEach { ep ->
                                                val entry = LibraryEntry(selectedItemProvider.label, item, season.number, ep)
                                                val url = runCatching { resolveStreamForEntry(entry) }.getOrNull()
                                                builder.append("[S${season.number}E${ep.number}] [${ep.name}]\n")
                                                builder.append("${url ?: "N/A"}\n\n")
                                            }
                                            copyToClipboard(builder.toString().trim())
                                            showToast(strings.seasonLinksCopied)
                                        }
                                    }
                                )
                            }

                            DesktopPage.CONTINUE -> LibraryPage(
                                strings = strings,
                                title = strings.continueWatching,
                                emptyIcon = Icons.Default.PlayArrow,
                                emptyTitle = strings.noContinueTitle,
                                emptyDesc = strings.noContinueDesc,
                                entries = continued,
                                isContinue = true,
                                onExplore = { navigateTo(DesktopPage.SEARCH) },
                                onOpen = { entry -> openDetails(Provider.from(entry.provider), entry.item, entry.seasonNumber) },
                                onResume = { entry -> play(entry) },
                                onRemove = { entry ->
                                    DesktopLibraryStore.removeContinue(entry)
                                    DesktopAccountManager.onContinueRemoved(entry)
                                    continued = DesktopLibraryStore.continueWatching()
                                }
                            )

                            DesktopPage.FAVORITES -> LibraryPage(
                                strings = strings,
                                title = strings.favorites,
                                emptyIcon = Icons.Default.FavoriteBorder,
                                emptyTitle = strings.noFavoritesTitle,
                                emptyDesc = strings.noFavoritesDesc,
                                entries = favorites,
                                isContinue = false,
                                onExplore = { navigateTo(DesktopPage.SEARCH) },
                                onOpen = { entry -> openDetails(Provider.from(entry.provider), entry.item) },
                                onResume = null,
                                onRemove = { entry -> toggleFavoriteEntry(entry) }
                            )

                            DesktopPage.SETTINGS -> SettingsPage(
                                strings = strings,
                                appLanguage = appLanguage,
                                providerLanguage = providerLanguage,
                                subtitleLanguage = subtitleLanguage,
                                status = status,
                                accountSession = accountSession,
                                accountRestoring = accountRestoring,
                                accountBusy = accountBusy,
                                accountChallenge = accountChallenge,
                                accountError = accountError,
                                accountTexts = remember(appLanguage) { accountTextsFor(appLanguage) },
                                onAccountLogin = {
                                    accountLoginJob?.cancel()
                                    accountError = null
                                    accountChallenge = null
                                    accountBusy = true
                                    accountLoginJob = scope.launch {
                                        try {
                                            val challenge = DesktopAccountManager.startDeviceLogin()
                                            accountChallenge = challenge
                                            val session = DesktopAccountManager.pollDeviceLogin(challenge)
                                            accountSession = session
                                            accountChallenge = null
                                            accountBusy = false
                                            val synced = runCatching { DesktopAccountManager.syncAll() }.isSuccess
                                            if (synced) {
                                                favorites = DesktopLibraryStore.favorites()
                                                continued = DesktopLibraryStore.continueWatching()
                                            }
                                            showToast(accountTextsFor(appLanguage).loginSuccess)
                                        } catch (e: CancellationException) {
                                            accountChallenge = null
                                            accountBusy = false
                                        } catch (e: Exception) {
                                            accountChallenge = null
                                            accountBusy = false
                                            accountError = e.message ?: "Accesso non riuscito."
                                        }
                                    }
                                },
                                onAccountCancelLogin = {
                                    accountLoginJob?.cancel()
                                    accountLoginJob = null
                                    accountChallenge = null
                                    accountBusy = false
                                    accountError = null
                                },
                                onAccountLogout = {
                                    accountLoginJob?.cancel()
                                    accountLoginJob = null
                                    accountError = null
                                    accountBusy = true
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) { DesktopAccountManager.logout() }
                                        }
                                        accountSession = null
                                        accountChallenge = null
                                        accountBusy = false
                                    }
                                },
                                onAccountSync = {
                                    accountError = null
                                    accountBusy = true
                                    scope.launch {
                                        val result = runCatching {
                                            withContext(Dispatchers.IO) { DesktopAccountManager.syncAll() }
                                        }
                                        result.onSuccess {
                                            accountSession = DesktopAccountManager.currentSession() ?: accountSession
                                            favorites = DesktopLibraryStore.favorites()
                                            continued = DesktopLibraryStore.continueWatching()
                                            showToast(accountTextsFor(appLanguage).syncSuccess)
                                        }.onFailure { e ->
                                            accountError = if (e is AccountException && e.code == "unauthenticated") {
                                                accountSession = null
                                                e.message
                                            } else accountTextsFor(appLanguage).syncError
                                        }
                                        accountBusy = false
                                    }
                                },
                                onAccountOpenBrowser = { url ->
                                    runCatching { Desktop.getDesktop().browse(java.net.URI(url)) }
                                },
                                onAccountCopyCode = { code ->
                                    copyToClipboard(code)
                                    showToast(accountTextsFor(appLanguage).codeCopied)
                                },
                                onAppLanguage = { lang ->
                                    appLanguage = lang
                                    DesktopLibraryStore.setAppLanguage(lang)
                                    applyScraperSettings()
                                    loadHomeData()
                                },
                                onProviderLanguage = { lang ->
                                    providerLanguage = lang
                                    DesktopLibraryStore.setProviderLanguage(lang)
                                    applyScraperSettings()
                                },
                                onSubtitleLanguage = { lang ->
                                    subtitleLanguage = lang
                                    DesktopLibraryStore.setSubtitleLanguage(lang)
                                },
                                onRestartOnboarding = {
                                    DesktopLibraryStore.setOnboardingCompleted(false)
                                    onboardingDone = false
                                },
                                onResetHistory = {
                                    DesktopLibraryStore.clearHistory()
                                    DesktopAccountManager.onHistoryCleared()
                                    continued = emptyList()
                                    recommended = emptyList()
                                    showToast(strings.historyCleared)
                                },
                                onRefreshDomains = {
                                    scope.launch {
                                        val ok = runCatching { DomainManager.refreshDomains() }.getOrDefault(false)
                                        showToast(if (ok) strings.updateSuccess else strings.updateError)
                                    }
                                }
                            )

                            else -> Unit
                        }
                    }
                }
            }

            // Transient toast banner (Peak-End feedback!)
            toastMessage?.let { msg ->
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = DesktopColors.SurfaceHighlight,
                    border = BorderStroke(1.dp, DesktopColors.AccentBorder),
                    shadowElevation = 12.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(8.dp).background(DesktopColors.Accent, CircleShape))
                        Text(msg, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/* ==========================================================================================
   ONBOARDING (3-STEP GUIDED WELCOME)
   ========================================================================================== */
@Composable
private fun DesktopOnboardingScreen(strings: DesktopStrings, onFinish: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    val steps = listOf(
        Triple(Icons.Default.Movie, strings.onboarding1Title, strings.onboarding1Desc),
        Triple(Icons.Default.Explore, strings.onboarding2Title, strings.onboarding2Desc),
        Triple(Icons.Default.PlayCircle, strings.onboarding3Title, strings.onboarding3Desc)
    )
    val (icon, title, desc) = steps[step]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(DesktopColors.Accent.copy(alpha = 0.14f), DesktopColors.Background),
                    radius = 900f
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.width(540.dp),
            shape = RoundedCornerShape(24.dp),
            color = DesktopColors.Surface,
            border = BorderStroke(1.dp, DesktopColors.Border),
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier.padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .background(DesktopColors.AccentTint, CircleShape)
                        .border(1.dp, DesktopColors.AccentBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = DesktopColors.Accent, modifier = Modifier.size(44.dp))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.TextPrimary, textAlign = TextAlign.Center)
                    Text(desc, style = MaterialTheme.typography.bodyLarge, color = DesktopColors.TextSecondary, textAlign = TextAlign.Center)
                }

                // Step indicator dots
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    steps.indices.forEach { idx ->
                        val active = idx == step
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 28.dp else 8.dp)
                                .background(
                                    if (active) DesktopColors.Accent else DesktopColors.SurfaceHighlight,
                                    CircleShape
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onFinish) {
                        Text(strings.onboardingSkip, color = DesktopColors.TextSecondary)
                    }
                    Button(
                        onClick = { if (step < steps.lastIndex) step++ else onFinish() },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)
                    ) {
                        Text(
                            if (step < steps.lastIndex) strings.onboardingNext else strings.onboardingStart,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/* ==========================================================================================
   NAVIGATION RAIL
   ========================================================================================== */
@Composable
private fun NavigationRailPanel(
    active: DesktopPage,
    strings: DesktopStrings,
    onSelect: (DesktopPage) -> Unit
) = Column(
    modifier = Modifier
        .width(224.dp)
        .fillMaxHeight()
        .background(DesktopColors.Surface)
        .border(BorderStroke(1.dp, DesktopColors.Border))
        .padding(horizontal = 16.dp, vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(bottom = 24.dp, start = 4.dp)
    ) {
        Logo(44)
        Column {
            Text(
                "STREAMFORGE",
                color = DesktopColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = 1.sp
            )
            Text(
                "DESKTOP",
                color = DesktopColors.Accent,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
        }
    }

    NavItem(strings.home, Icons.Default.Home, active == DesktopPage.HOME) { onSelect(DesktopPage.HOME) }
    NavItem(strings.search, Icons.Default.Search, active == DesktopPage.SEARCH) { onSelect(DesktopPage.SEARCH) }
    NavItem(strings.continueWatching, Icons.Default.PlayArrow, active == DesktopPage.CONTINUE) { onSelect(DesktopPage.CONTINUE) }
    NavItem(strings.favorites, Icons.Default.Favorite, active == DesktopPage.FAVORITES) { onSelect(DesktopPage.FAVORITES) }

    Spacer(Modifier.weight(1f))
    HorizontalDivider(color = DesktopColors.Border, modifier = Modifier.padding(vertical = 8.dp))
    NavItem(strings.settings, Icons.Default.Settings, active == DesktopPage.SETTINGS) { onSelect(DesktopPage.SETTINGS) }
}

@Composable
private fun NavItem(text: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        active -> DesktopColors.AccentTint
        hovered -> DesktopColors.SurfaceVariant
        else -> Color.Transparent
    }
    val fg = if (active) DesktopColors.Accent else if (hovered) DesktopColors.TextPrimary else DesktopColors.TextSecondary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .then(if (active) Modifier.border(1.dp, DesktopColors.AccentBorder, RoundedCornerShape(12.dp)) else Modifier)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text(text, color = fg, style = MaterialTheme.typography.labelMedium, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun Logo(sizeDp: Int = 64) {
    val bitmap = remember {
        runCatching { useResource("streamforge-logo.png") { ImageIO.read(it).toComposeImageBitmap() } }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "StreamForge",
            modifier = Modifier.size(sizeDp.dp).clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = Modifier.size(sizeDp.dp).background(DesktopColors.Accent, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.PlayArrow, null, tint = DesktopColors.Background)
        }
    }
}

/* ==========================================================================================
   HOME PAGE (HERO BANNER + ALL ANDROID CAROUSELS)
   ========================================================================================== */
@Composable
private fun HomePage(
    strings: DesktopStrings,
    movies: List<MediaItem>,
    series: List<MediaItem>,
    actionMovies: List<MediaItem>,
    comedyMovies: List<MediaItem>,
    continued: List<LibraryEntry>,
    recommended: List<MediaItem>,
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    onPlayEntry: (LibraryEntry) -> Unit,
    onSearch: () -> Unit
) {
    val heroes = remember(movies, series) {
        (movies.take(4) + series.take(4)).distinctBy { it.id }
    }
    var heroIndex by remember(heroes) { mutableStateOf(0) }
    LaunchedEffect(heroes.size) {
        if (heroes.size > 1) {
            while (true) {
                delay(6500)
                heroIndex = (heroIndex + 1) % heroes.size
            }
        }
    }
    val hero = heroes.getOrNull(heroIndex) ?: heroes.firstOrNull()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(28.dp),
        contentPadding = PaddingValues(bottom = 48.dp)
    ) {
        if (hero != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeroBanner(
                        strings = strings,
                        item = hero,
                        onWatch = { onOpen(hero) },
                        onSearch = onSearch
                    )
                    if (heroes.size > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            heroes.forEachIndexed { idx, _ ->
                                val active = idx == heroIndex
                                Box(
                                    modifier = Modifier
                                        .width(if (active) 24.dp else 8.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (active) DesktopColors.Accent else DesktopColors.Border)
                                        .clickable { heroIndex = idx }
                                )
                            }
                        }
                    }
                }
            }
        } else if (isLoading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().height(300.dp).background(DesktopColors.Surface, RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = DesktopColors.Accent)
                }
            }
        } else if (error != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DesktopColors.Surface,
                    border = BorderStroke(1.dp, DesktopColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.WifiOff, null, tint = DesktopColors.Accent, modifier = Modifier.size(40.dp))
                        Text(error, color = DesktopColors.TextBody, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = onRetry, shape = RoundedCornerShape(12.dp)) { Text(strings.retry) }
                            OutlinedButton(onClick = onSearch, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, DesktopColors.Border)) {
                                Text(strings.searchCta, color = DesktopColors.TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        if (continued.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SectionHeader(strings.continueWatching)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(continued, key = { "${it.provider}-${it.item.id}" }) { entry ->
                        ContinueWatchingCardDesktop(strings, entry, { onOpen(entry.item) }, { onPlayEntry(entry) })
                    }
                }
            }
        }

        if (recommended.isNotEmpty()) item {
            MediaRow(strings.recommendedForYou, recommended, continued, onOpen)
        }
        if (series.isNotEmpty()) item {
            MediaRow(strings.trendingSeries, series, continued, onOpen)
        }
        if (movies.isNotEmpty()) item {
            MediaRow(strings.trendingMovies, movies, continued, onOpen)
        }
        if (actionMovies.isNotEmpty()) item {
            MediaRow(strings.actionMovies, actionMovies, continued, onOpen)
        }
        if (comedyMovies.isNotEmpty()) item {
            MediaRow(strings.comedyMovies, comedyMovies, continued, onOpen)
        }
    }
}

@Composable
private fun HeroBanner(
    strings: DesktopStrings,
    item: MediaItem,
    onWatch: () -> Unit,
    onSearch: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(DesktopColors.Surface)
            .border(1.dp, DesktopColors.Border, RoundedCornerShape(24.dp))
    ) {
        RemotePoster(item.backdropUrl ?: item.posterUrl, Modifier.fillMaxSize())
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colors = listOf(
                        DesktopColors.Background.copy(alpha = 0.96f),
                        DesktopColors.Background.copy(alpha = 0.72f),
                        DesktopColors.Background.copy(alpha = 0.25f)
                    )
                )
            )
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(32.dp).widthIn(max = 580.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AccentBadge(strings.heroSubtitle.uppercase())
                item.voteAverage?.let { r ->
                    MetaBadge("★ ${String.format("%.1f", r)}", DesktopColors.AccentGold)
                }
                item.year?.takeIf { it.isNotBlank() }?.let { y ->
                    MetaBadge(y, DesktopColors.TextSecondary)
                }
            }
            Text(item.name, style = MaterialTheme.typography.displaySmall, color = DesktopColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.overview?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextBody, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onWatch,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.watchNow, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onSearch,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DesktopColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = DesktopColors.SurfaceVariant.copy(alpha = 0.7f)),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Default.Search, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.searchCta, color = DesktopColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) = Text(
    text = title,
    style = MaterialTheme.typography.titleLarge,
    color = DesktopColors.TextPrimary
)

@Composable
private fun AccentBadge(text: String) = Box(
    modifier = Modifier
        .background(DesktopColors.AccentTint, RoundedCornerShape(8.dp))
        .border(1.dp, DesktopColors.AccentBorder, RoundedCornerShape(8.dp))
        .padding(horizontal = 10.dp, vertical = 4.dp)
) {
    Text(text, color = DesktopColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
}

@Composable
private fun MetaBadge(text: String, color: Color) = Box(
    modifier = Modifier
        .background(DesktopColors.SurfaceVariant.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp)
) {
    Text(text, color = color, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun MediaRow(
    title: String,
    media: List<MediaItem>,
    continued: List<LibraryEntry>,
    onOpen: (MediaItem) -> Unit
) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    SectionHeader(title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(media, key = { it.id }) { item ->
            val entry = continued.find { it.item.id == item.id }
            MediaCard(item = item, open = { onOpen(item) }, entry = entry)
        }
    }
}

@Composable
private fun ContinueWatchingCardDesktop(
    strings: DesktopStrings,
    entry: LibraryEntry,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Surface(
        modifier = Modifier
            .width(248.dp)
            .scale(if (hovered) 1.02f else 1f)
            .hoverable(interaction)
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = DesktopColors.SurfaceVariant,
        border = BorderStroke(1.dp, if (hovered) DesktopColors.AccentBorder else DesktopColors.Border)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(144.dp)) {
                RemotePoster(entry.item.backdropUrl ?: entry.item.posterUrl, Modifier.fillMaxSize())
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(DesktopColors.Accent)
                        .clickable { onPlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = DesktopColors.Background, modifier = Modifier.size(28.dp))
                }
                if (entry.durationMs > 0) {
                    val progress = (entry.resumePositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
                        color = DesktopColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.item.name, style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.episode != null) {
                    Text(
                        "S${entry.seasonNumber ?: 1}:E${entry.episode.number} · ${entry.episode.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopColors.Accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val subText = if (entry.durationMs > entry.resumePositionMs && entry.durationMs > 0) {
                    "${strings.remainingPrefix} ${formatDuration(entry.durationMs - entry.resumePositionMs)}"
                } else strings.resumeLabel
                Text(subText, style = MaterialTheme.typography.labelSmall, color = DesktopColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun MediaCard(
    item: MediaItem,
    open: () -> Unit,
    entry: LibraryEntry? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    showLangBadge: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Surface(
        modifier = Modifier
            .width(178.dp)
            .height(302.dp)
            .scale(if (hovered) 1.06f else 1f)
            .hoverable(interaction)
            .clickable(onClick = open),
        shape = RoundedCornerShape(16.dp),
        color = DesktopColors.SurfaceVariant,
        border = BorderStroke(1.dp, if (hovered) DesktopColors.AccentBorder else DesktopColors.Border)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(232.dp)) {
                RemotePoster(item.posterUrl, Modifier.fillMaxSize())
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Transparent, DesktopColors.Background.copy(alpha = if (hovered) 0.92f else 0.62f))
                        )
                    )
                )
                if (hovered && !item.overview.isNullOrBlank()) {
                    Text(
                        item.overview,
                        color = DesktopColors.TextBody,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                    )
                }

                // Subtle rating badge
                item.voteAverage?.let { r ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text("★ ${String.format("%.1f", r)}", color = DesktopColors.AccentGold, style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Language badge
                if (showLangBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .background(DesktopColors.Accent, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(item.providerLanguage.uppercase(), color = DesktopColors.Background, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Optional Favorite Toggle (for search results)
                if (onToggleFavorite != null) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                    ) {
                        Icon(
                            if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            null,
                            tint = if (isFavorite) DesktopColors.Danger else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Progress bar
                if (entry != null && entry.durationMs > 0) {
                    val progress = (entry.resumePositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
                        color = DesktopColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = DesktopColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(item.type.uppercase(), item.year?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopColors.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/* ==========================================================================================
   SEARCH PAGE (SMARTER SEARCH — NEVER BLANK!)
   ========================================================================================== */
@Composable
private fun SearchPage(
    strings: DesktopStrings,
    provider: Provider,
    query: String,
    results: List<MediaItem>,
    recentSearches: List<String>,
    suggestions: List<MediaItem>,
    hasSearched: Boolean,
    isSearching: Boolean,
    error: String?,
    continued: List<LibraryEntry>,
    onProvider: (Provider) -> Unit,
    onQuery: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    onFavorite: (MediaItem) -> Unit,
    isFavorite: (MediaItem) -> Boolean
) = Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxSize()) {
    Text(strings.searchTitle, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.TextPrimary)

    // Tappable Provider Pills (replaces buried dropdown!)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        Provider.entries.forEach { candidate ->
            val selected = candidate == provider
            Surface(
                modifier = Modifier.clickable { onProvider(candidate) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) DesktopColors.Accent else DesktopColors.SurfaceVariant,
                border = BorderStroke(1.dp, if (selected) DesktopColors.Accent else DesktopColors.Border)
            ) {
                Text(
                    candidate.label,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = if (selected) DesktopColors.Background else DesktopColors.TextPrimary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }

    // Search Bar with Enter key support + Clear button
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text(strings.searchHint, color = DesktopColors.TextSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = DesktopColors.TextSecondary) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Default.Close, null, tint = DesktopColors.TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            modifier = Modifier
                .weight(1f)
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                        onSearch(query); true
                    } else false
                }
        )
        Button(
            onClick = { onSearch(query) },
            enabled = query.isNotBlank() && !isSearching,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
            modifier = Modifier.height(54.dp),
            contentPadding = PaddingValues(horizontal = 24.dp)
        ) {
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DesktopColors.Background, strokeWidth = 2.dp)
            } else {
                Text(strings.searchButton, fontWeight = FontWeight.Bold)
            }
        }
    }

    // Recent Searches chips (never blank!)
    if (!hasSearched || results.isEmpty()) {
        if (recentSearches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.recentSearches, style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextBody)
                    TextButton(onClick = onClearRecent) {
                        Text(strings.clearRecent, color = DesktopColors.TextSecondary)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    recentSearches.forEach { term ->
                        Surface(
                            modifier = Modifier.clickable { onQuery(term); onSearch(term) },
                            shape = RoundedCornerShape(12.dp),
                            color = DesktopColors.SurfaceVariant,
                            border = BorderStroke(1.dp, DesktopColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.History, null, tint = DesktopColors.Accent, modifier = Modifier.size(16.dp))
                                Text(term, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    // Error / Empty / Results Grid
    when {
        isSearching -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DesktopColors.Accent)
            }
        }
        error != null -> {
            EmptyStateCard(Icons.Default.ErrorOutline, error, "", strings.retry) { onSearch(query) }
        }
        hasSearched && results.isEmpty() -> {
            EmptyStateCard(Icons.Default.SearchOff, strings.searchNoResults, "${provider.label} · \"$query\"", null, null)
        }
        !hasSearched && suggestions.isNotEmpty() -> {
            Text(strings.popularSuggestions, style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextBody)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 172.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(suggestions, key = { it.id }) { item ->
                    MediaCard(item = item, open = { onOpen(item) })
                }
            }
        }
        else -> {
            Text(strings.resultsCount(results.size), style = MaterialTheme.typography.bodySmall, color = DesktopColors.TextSecondary)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 172.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results, key = { "${provider.label}-${it.id}" }) { item ->
                    val entry = continued.find { it.item.id == item.id }
                    MediaCard(
                        item = item,
                        open = { onOpen(item) },
                        entry = entry,
                        isFavorite = isFavorite(item),
                        onToggleFavorite = { onFavorite(item) },
                        showLangBadge = provider == Provider.STREAMING_COMMUNITY
                    )
                }
            }
        }
    }
}

/* ==========================================================================================
   DETAILS PAGE (BACKDROP, OVERVIEW, RATING, LANG SWITCH, RESUME, EPISODES)
   ========================================================================================== */
@Composable
private fun DetailsPage(
    strings: DesktopStrings,
    item: MediaItem,
    provider: Provider,
    seasons: List<Season>,
    episodes: List<Episode>,
    selectedSeason: Season?,
    lastWatched: LibraryEntry?,
    isLoading: Boolean,
    error: String?,
    favorite: Boolean,
    onBack: () -> Unit,
    onFavorite: () -> Unit,
    onSwitchLanguage: (String) -> Unit,
    onSeason: (Season) -> Unit,
    onPlayMovie: () -> Unit,
    onResumeLast: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onCopy: (LibraryEntry) -> Unit,
    onCopySeason: (Season) -> Unit
) = LazyColumn(
    verticalArrangement = Arrangement.spacedBy(24.dp),
    contentPadding = PaddingValues(bottom = 48.dp),
    modifier = Modifier.fillMaxSize()
) {
    item {
        // Back Button
        TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.back, color = DesktopColors.TextPrimary)
        }

        Spacer(Modifier.height(8.dp))

        // Backdrop Hero Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(DesktopColors.Surface)
                .border(1.dp, DesktopColors.Border, RoundedCornerShape(24.dp))
        ) {
            if (!item.backdropUrl.isNullOrBlank()) {
                RemotePoster(item.backdropUrl, Modifier.matchParentSize())
                Box(
                    Modifier.matchParentSize().background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                DesktopColors.Background.copy(alpha = 0.95f),
                                DesktopColors.Background.copy(alpha = 0.85f),
                                DesktopColors.Background.copy(alpha = 0.65f)
                            )
                        )
                    )
                )
            }
            Row(
                modifier = Modifier.padding(32.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Top
            ) {
                RemotePoster(
                    item.posterUrl,
                    Modifier.width(210.dp).height(310.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, DesktopColors.Border, RoundedCornerShape(16.dp))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AccentBadge(provider.label.uppercase())
                        MetaBadge(item.type.uppercase(), DesktopColors.TextBody)
                        item.year?.takeIf { it.isNotBlank() }?.let { MetaBadge(it, DesktopColors.TextSecondary) }
                        item.voteAverage?.let { MetaBadge("★ ${String.format("%.1f", it)}", DesktopColors.AccentGold) }
                    }

                    Text(item.name, style = MaterialTheme.typography.displaySmall, color = DesktopColors.TextPrimary)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(strings.synopsis, style = MaterialTheme.typography.labelMedium, color = DesktopColors.TextSecondary)
                        Text(
                            item.overview?.takeIf { it.isNotBlank() } ?: strings.noSynopsis,
                            style = MaterialTheme.typography.bodyLarge,
                            color = DesktopColors.TextBody,
                            modifier = Modifier.widthIn(max = 600.dp)
                        )
                    }

                    // Language switch for StreamingCommunity
                    if (provider == Provider.STREAMING_COMMUNITY) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(strings.audioVersion, style = MaterialTheme.typography.labelMedium, color = DesktopColors.TextSecondary)
                            listOf("it" to "IT", "en" to "EN").forEach { (code, label) ->
                                val active = item.providerLanguage == code
                                Surface(
                                    modifier = Modifier.clickable { onSwitchLanguage(code) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) DesktopColors.Accent else DesktopColors.SurfaceHighlight
                                ) {
                                    Text(
                                        label,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        color = if (active) DesktopColors.Background else DesktopColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    // Primary Actions
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (item.isMovie) {
                            Button(
                                onClick = onPlayMovie,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (lastWatched != null && lastWatched.resumePositionMs > 0) strings.resumeLabel else strings.playMovie, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onCopy(LibraryEntry(provider.label, item)) },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DesktopColors.Border)
                            ) {
                                Icon(Icons.Default.ContentCopy, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.copyLink, color = DesktopColors.TextPrimary)
                            }
                        } else if (lastWatched?.episode != null) {
                            Button(
                                onClick = onResumeLast,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.resumeEpisode(lastWatched.seasonNumber ?: 1, lastWatched.episode.number), fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = onFavorite,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (favorite) DesktopColors.Danger.copy(alpha = 0.5f) else DesktopColors.Border),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                null,
                                tint = if (favorite) DesktopColors.Danger else DesktopColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (favorite) strings.removeFavorite else strings.addFavorite, color = DesktopColors.TextPrimary)
                        }
                    }
                }
            }
        }
    }

    if (isLoading) {
        item {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DesktopColors.Accent)
            }
        }
    } else if (error != null) {
        item {
            Text(error, color = DesktopColors.Danger, style = MaterialTheme.typography.bodyMedium)
        }
    }

    if (!item.isMovie && seasons.isNotEmpty()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(strings.episodes)
                selectedSeason?.let { season ->
                    OutlinedButton(
                        onClick = { onCopySeason(season) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DesktopColors.Border)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.copySeasonLinks, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (seasons.size > 1) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { season ->
                        val active = season == selectedSeason
                        Surface(
                            modifier = Modifier.clickable { onSeason(season) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) DesktopColors.Accent else DesktopColors.SurfaceVariant,
                            border = BorderStroke(1.dp, if (active) DesktopColors.Accent else DesktopColors.Border)
                        ) {
                            Text(
                                season.name,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                color = if (active) DesktopColors.Background else DesktopColors.TextPrimary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        if (selectedSeason != null) {
            items(episodes, key = { it.id }) { episode ->
                val isLastWatchedEp = lastWatched?.episode?.id == episode.id
                val savedProgress = DesktopLibraryStore.episodeProgress(provider.label, item.id, selectedSeason.number, episode.id)
                val legacyProgress = if (isLastWatchedEp && lastWatched != null && lastWatched.durationMs > 0) {
                    EpisodeProgressInfo(lastWatched.resumePositionMs, lastWatched.durationMs)
                } else null
                val episodeProgress = savedProgress ?: legacyProgress
                val progress = episodeProgress?.fraction ?: 0f

                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onPlayEpisode(episode) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isLastWatchedEp) DesktopColors.AccentTint else DesktopColors.Surface,
                    border = BorderStroke(1.dp, if (isLastWatchedEp) DesktopColors.AccentBorder else DesktopColors.Border)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp).background(DesktopColors.SurfaceVariant, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${episode.number}", color = if (isLastWatchedEp) DesktopColors.Accent else DesktopColors.TextPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(episode.name, color = DesktopColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                if (episodeProgress != null && episodeProgress.durationMs > 0L && episodeProgress.positionMs > 0L) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            if (episodeProgress.isCompleted) "${strings.episodes} · 100%"
                                            else "${(episodeProgress.fraction * 100).toInt()}% · ${strings.remainingPrefix} ${formatDuration((episodeProgress.durationMs - episodeProgress.positionMs).coerceAtLeast(0L))}",
                                            color = DesktopColors.Accent,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        if (episodeProgress.isCompleted) {
                                            Icon(Icons.Default.CheckCircle, null, tint = DesktopColors.Accent, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                            IconButton(onClick = { onCopy(LibraryEntry(provider.label, item, selectedSeason.number, episode)) }) {
                                Icon(Icons.Default.ContentCopy, null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            Box(
                                modifier = Modifier.size(36.dp).background(DesktopColors.Accent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = DesktopColors.Background, modifier = Modifier.size(20.dp))
                            }
                        }
                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = DesktopColors.Accent,
                                trackColor = Color.Transparent
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ==========================================================================================
   LIBRARY PAGES (CONTINUE WATCHING & FAVORITES)
   ========================================================================================== */
@Composable
private fun LibraryPage(
    strings: DesktopStrings,
    title: String,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyDesc: String,
    entries: List<LibraryEntry>,
    isContinue: Boolean,
    onExplore: () -> Unit,
    onOpen: (LibraryEntry) -> Unit,
    onResume: ((LibraryEntry) -> Unit)?,
    onRemove: (LibraryEntry) -> Unit
) = Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxSize()) {
    Text(title, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.TextPrimary)

    if (entries.isEmpty()) {
        EmptyStateCard(emptyIcon, emptyTitle, emptyDesc, strings.searchCta, onExplore)
    } else if (isContinue) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 248.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(entries, key = { "${it.provider}-${it.item.id}" }) { entry ->
                Box {
                    ContinueWatchingCardDesktop(
                        strings = strings,
                        entry = entry,
                        onOpen = { onOpen(entry) },
                        onPlay = { onResume?.invoke(entry) ?: onOpen(entry) }
                    )
                    IconButton(
                        onClick = { onRemove(entry) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(30.dp)
                            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                    ) {
                        Icon(Icons.Default.Close, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 172.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(entries, key = { "${it.provider}-${it.item.id}" }) { entry ->
                MediaCard(
                    item = entry.item,
                    open = { onOpen(entry) },
                    entry = entry,
                    isFavorite = true,
                    onToggleFavorite = { onRemove(entry) }
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    ctaLabel: String?,
    onCta: (() -> Unit)?
) = Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = DesktopColors.Surface,
        border = BorderStroke(1.dp, DesktopColors.Border),
        modifier = Modifier.widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(DesktopColors.AccentTint, CircleShape)
                    .border(1.dp, DesktopColors.AccentBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = DesktopColors.Accent, modifier = Modifier.size(32.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = DesktopColors.TextPrimary, textAlign = TextAlign.Center)
            if (description.isNotBlank()) {
                Text(description, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextSecondary, textAlign = TextAlign.Center)
            }
            if (ctaLabel != null && onCta != null) {
                Button(
                    onClick = onCta,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(ctaLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/* ==========================================================================================
   SETTINGS PAGE (FULL ANDROID PARITY)
   ========================================================================================== */
@Composable
private fun SettingsPage(
    strings: DesktopStrings,
    appLanguage: String,
    providerLanguage: String,
    subtitleLanguage: String,
    status: String,
    accountSession: AccountSession?,
    accountRestoring: Boolean,
    accountBusy: Boolean,
    accountChallenge: DeviceLoginChallenge?,
    accountError: String?,
    accountTexts: AccountTexts,
    onAccountLogin: () -> Unit,
    onAccountCancelLogin: () -> Unit,
    onAccountLogout: () -> Unit,
    onAccountSync: () -> Unit,
    onAccountOpenBrowser: (String) -> Unit,
    onAccountCopyCode: (String) -> Unit,
    onAppLanguage: (String) -> Unit,
    onProviderLanguage: (String) -> Unit,
    onSubtitleLanguage: (String) -> Unit,
    onRestartOnboarding: () -> Unit,
    onResetHistory: () -> Unit,
    onRefreshDomains: () -> Unit
) {
    var showConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(bottom = 48.dp),
        modifier = Modifier.widthIn(max = 760.dp)
    ) {
        item {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.TextPrimary)
        }

        item {
            AccountSettingsCard(
                texts = accountTexts,
                session = accountSession,
                restoring = accountRestoring,
                busy = accountBusy,
                challenge = accountChallenge,
                error = accountError,
                onLogin = onAccountLogin,
                onCancelLogin = onAccountCancelLogin,
                onLogout = onAccountLogout,
                onSync = onAccountSync,
                onOpenBrowser = onAccountOpenBrowser,
                onCopyCode = onAccountCopyCode
            )
        }

        // Language Section
        item {
            SettingsCard(strings.languageSection) {
                Text(strings.appLanguageTitle, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextBody)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ALL_DESKTOP_LANGUAGES.forEach { lang ->
                        SettingPill(lang.displayName, appLanguage == lang.code) { onAppLanguage(lang.code) }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(strings.audioLanguageTitle, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextBody)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingPill("Italiano", providerLanguage == "it") { onProviderLanguage("it") }
                    SettingPill("English", providerLanguage == "en") { onProviderLanguage("en") }
                }

                Spacer(Modifier.height(8.dp))
                Text(strings.subtitleLanguageTitle, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextBody)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    SettingPill("Off", subtitleLanguage == "off") { onSubtitleLanguage("off") }
                    ALL_DESKTOP_LANGUAGES.forEach { lang ->
                        SettingPill(lang.displayName, subtitleLanguage == lang.code) { onSubtitleLanguage(lang.code) }
                    }
                }
            }
        }

        // Providers & domains Section
        item {
            SettingsCard(strings.updatesSection) {
                Text(strings.updateDesc, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextSecondary)
                Button(
                    onClick = onRefreshDomains,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.updateNow, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Data & Tutorial Section
        item {
            SettingsCard(strings.dataSection) {
                Text(strings.shortcutsHint, style = MaterialTheme.typography.labelSmall, color = DesktopColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = onRestartOnboarding,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DesktopColors.Border)
                    ) {
                        Icon(Icons.Default.Replay, null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.restartOnboarding, color = DesktopColors.TextPrimary)
                    }
                    Button(
                        onClick = { showConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Danger, contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.clearHistory, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(strings.versionLabel, style = MaterialTheme.typography.labelSmall, color = DesktopColors.TextSecondary)
                Text(status, style = MaterialTheme.typography.labelSmall, color = DesktopColors.Accent)
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            containerColor = DesktopColors.Surface,
            title = { Text(strings.confirm, color = DesktopColors.TextPrimary) },
            text = { Text(strings.clearHistoryConfirm, color = DesktopColors.TextBody) },
            confirmButton = {
                Button(
                    onClick = { onResetHistory(); showConfirm = false },
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Danger, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp)
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text(strings.cancel, color = DesktopColors.TextSecondary) }
            }
        )
    }
}

@Composable
private fun AccountSettingsCard(
    texts: AccountTexts,
    session: AccountSession?,
    restoring: Boolean,
    busy: Boolean,
    challenge: DeviceLoginChallenge?,
    error: String?,
    onLogin: () -> Unit,
    onCancelLogin: () -> Unit,
    onLogout: () -> Unit,
    onSync: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onCopyCode: (String) -> Unit
) = SettingsCard(texts.sectionTitle) {
    Text(texts.sectionDesc, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextBody)
    when {
        restoring -> {
            Text(texts.connecting, style = MaterialTheme.typography.bodySmall, color = DesktopColors.TextSecondary)
        }
        session == null -> {
            Text(texts.offlineNote, style = MaterialTheme.typography.bodySmall, color = DesktopColors.TextSecondary)
            if (challenge != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = DesktopColors.SurfaceVariant,
                    border = BorderStroke(1.dp, DesktopColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(texts.waitingTitle, style = MaterialTheme.typography.titleMedium, color = DesktopColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(texts.waitingDesc, style = MaterialTheme.typography.bodyMedium, color = DesktopColors.TextSecondary)
                        Text(challenge.userCode, style = MaterialTheme.typography.headlineMedium, color = DesktopColors.Accent, fontWeight = FontWeight.Bold)
                        Text(challenge.verificationUri, style = MaterialTheme.typography.bodySmall, color = DesktopColors.TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onOpenBrowser(challenge.verificationUriComplete) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                            ) { Text(texts.openBrowser, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { onCopyCode(challenge.userCode) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DesktopColors.Border)
                            ) { Text(texts.copyCode, color = DesktopColors.TextPrimary) }
                        }
                        TextButton(onClick = onCancelLogin) { Text(texts.cancel, color = DesktopColors.TextSecondary) }
                    }
                }
            } else {
                Button(
                    onClick = onLogin,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = DesktopColors.Background, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (busy) texts.connecting else texts.loginButton, fontWeight = FontWeight.Bold)
                }
            }
        }
        else -> {
            Text(
                "${texts.signedInAs} ${session.profile.displayName} (@${session.profile.username})",
                style = MaterialTheme.typography.bodyLarge,
                color = DesktopColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (session.profile.email.isNotBlank()) {
                Text(session.profile.email, style = MaterialTheme.typography.bodySmall, color = DesktopColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onSync,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DesktopColors.Accent, contentColor = DesktopColors.Background)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = DesktopColors.Background, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (busy) texts.syncing else texts.syncButton, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onLogout,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DesktopColors.Border)
                ) { Text(texts.logout, color = DesktopColors.TextPrimary) }
            }
        }
    }
    if (error != null) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = DesktopColors.Danger)
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) = Surface(
    shape = RoundedCornerShape(20.dp),
    color = DesktopColors.Surface,
    border = BorderStroke(1.dp, DesktopColors.Border),
    modifier = Modifier.fillMaxWidth()
) {
    Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = DesktopColors.Accent, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun SettingPill(label: String, selected: Boolean, onClick: () -> Unit) = Surface(
    modifier = Modifier.clickable(onClick = onClick),
    shape = RoundedCornerShape(10.dp),
    color = if (selected) DesktopColors.Accent else DesktopColors.SurfaceVariant,
    border = BorderStroke(1.dp, if (selected) DesktopColors.Accent else DesktopColors.Border)
) {
    Text(
        label,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        color = if (selected) DesktopColors.Background else DesktopColors.TextPrimary,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        style = MaterialTheme.typography.labelMedium
    )
}

/* ==========================================================================================
   HELPERS & SCRAPER BRIDGE
   ========================================================================================== */
private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

/**
 * Poster cache: bounded memory LRU + on-disk raw cache and deduplicated loads with a small
 * concurrency limit. Navigating between pages no longer re-downloads and re-decodes every
 * poster, which was the main cause of RAM spikes and sluggish page changes.
 */
private object DesktopPosterCache {
    private const val MAX_MEMORY_BYTES = 80L * 1024L * 1024L
    private const val MAX_DISK_FILES = 400
    private const val FETCH_CONCURRENCY = 6

    private val lock = Any()
    private val cache = LinkedHashMap<String, ImageBitmap>(32, 0.75f, true)
    private var memoryBytes = 0L
    private val inFlight = HashMap<String, Deferred<ImageBitmap?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(FETCH_CONCURRENCY)
    private val diskDir by lazy {
        File(System.getProperty("user.home"), ".streamforge/desktop/posters").apply { mkdirs() }
    }

    private fun weight(image: ImageBitmap): Long = image.width.toLong() * image.height.toLong() * 4L

    fun cached(url: String): ImageBitmap? = synchronized(lock) { cache[url] }

    private fun put(url: String, image: ImageBitmap) {
        synchronized(lock) {
            cache.remove(url)?.let { memoryBytes -= weight(it) }
            cache[url] = image
            memoryBytes += weight(image)
            val iterator = cache.entries.iterator()
            while (memoryBytes > MAX_MEMORY_BYTES && iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == url) continue
                memoryBytes -= weight(entry.value)
                iterator.remove()
            }
        }
    }

    private fun diskFile(url: String): File {
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(diskDir, "$name.img")
    }

    private fun decode(bytes: ByteArray): ImageBitmap? =
        runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
            ?: runCatching { ImageIO.read(bytes.inputStream())?.toComposeImageBitmap() }.getOrNull()

    private fun pruneDiskIfNeeded() {
        runCatching {
            val files = diskDir.listFiles() ?: return@runCatching
            if (files.size <= MAX_DISK_FILES) return@runCatching
            files.sortedBy { it.lastModified() }.take(files.size - MAX_DISK_FILES + 100).forEach { it.delete() }
        }
    }

    private fun fetch(sourceUrl: String): ImageBitmap? {
        val candidates = buildList {
            add(sourceUrl)
            if (sourceUrl.contains("/poster/medium/")) add(sourceUrl.replace("/poster/medium/", "/poster/small/"))
            if (sourceUrl.contains("/background/large/")) add(sourceUrl.replace("/background/large/", "/background/medium/"))
        }
        for (candidate in candidates) {
            val file = runCatching { diskFile(candidate) }.getOrNull()
            if (file != null && file.isFile) {
                val cached = runCatching { file.readBytes() }.getOrNull()?.let(::decode)
                if (cached != null) return cached
            }
            val bytes = runCatching {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", HttpClient.USER_AGENT)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .build()
                HttpClient.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    response.body?.bytes()
                }
            }.getOrNull() ?: continue
            val decoded = decode(bytes) ?: continue
            if (file != null) {
                runCatching {
                    file.writeBytes(bytes)
                    pruneDiskIfNeeded()
                }
            }
            return decoded
        }
        return null
    }

    suspend fun load(url: String): ImageBitmap? {
        cached(url)?.let { return it }
        val deferred = synchronized(lock) {
            inFlight[url] ?: scope.async {
                try {
                    permits.withPermit { fetch(url) }?.also { put(url, it) }
                } catch (_: Throwable) {
                    null
                } finally {
                    synchronized(lock) { inFlight.remove(url) }
                }
            }.also { inFlight[url] = it }
        }
        return runCatching { deferred.await() }.getOrNull()
    }
}

@Composable
internal fun RemotePoster(url: String?, modifier: Modifier) {
    val validUrl = url?.takeIf { it.isNotBlank() && !it.endsWith("null") }
    var image by remember(validUrl) {
        mutableStateOf(validUrl?.let { DesktopPosterCache.cached(it) })
    }
    LaunchedEffect(validUrl) {
        if (validUrl == null) {
            image = null
            return@LaunchedEffect
        }
        if (image != null) return@LaunchedEffect
        image = DesktopPosterCache.load(validUrl)
    }
    Box(modifier.background(DesktopColors.SurfaceHighlight), contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text("SF", color = DesktopColors.Accent.copy(alpha = 0.5f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
    }
}

private fun displayTitle(entry: LibraryEntry) =
    entry.episode?.let { "${entry.item.name} · S${entry.seasonNumber ?: 1}E${it.number}" } ?: entry.item.name

private suspend fun search(provider: Provider, query: String): List<MediaItem> = when (provider) {
    Provider.STREAMING_COMMUNITY -> Scraper.searchStreamingCommunity(query)
    Provider.ANIME_UNITY -> Scraper.searchAnimeUnity(query)
    Provider.ANIME_WORLD -> Scraper.searchAnimeWorld(query)
    Provider.EURO_STREAMING -> Scraper.searchEuroStreaming(query)
    Provider.CINEZO -> Scraper.searchCinezo(query)
}

private suspend fun loadSeasons(provider: Provider, item: MediaItem): List<Season> = when (provider) {
    Provider.STREAMING_COMMUNITY -> Scraper.getStreamingCommunitySeasons(item)
    Provider.EURO_STREAMING -> Scraper.getEuroStreamingSeasons(item)
    Provider.CINEZO -> Scraper.getCinezoSeasons(item)
    else -> emptyList()
}

private suspend fun loadEpisodes(provider: Provider, item: MediaItem, season: Season): List<Episode> = when (provider) {
    Provider.STREAMING_COMMUNITY -> Scraper.getStreamingCommunityEpisodes(item, season.number)
    else -> season.episodes
}

private suspend fun resolve(entry: LibraryEntry): String = when (Provider.from(entry.provider)) {
    Provider.STREAMING_COMMUNITY -> Scraper.extractStreamingCommunityUrl(entry.item, entry.episode?.id)
    Provider.ANIME_UNITY -> Scraper.extractAnimeUnityUrl(entry.episode?.id ?: entry.item.id)
    Provider.ANIME_WORLD -> Scraper.extractAnimeWorldUrl(entry.item, entry.episode?.id)
    Provider.EURO_STREAMING -> Scraper.extractEuroStreamingUrl(entry.item, entry.seasonNumber ?: 1, entry.episode?.number ?: 1)
    Provider.CINEZO -> Scraper.extractCinezoUrl(entry.item, entry.seasonNumber, entry.episode?.number)
}

/**
 * Public catalog items use IMDb slugs. StreamingCommunity is resolved by title so
 * movies and episodes have a real provider id/stream URL even when the user opens
 * them straight from Home or Search.
 */
private val resolvedStreamingCommunityCache = java.util.concurrent.ConcurrentHashMap<String, LibraryEntry>()

private suspend fun resolveStreamingCommunityEntry(entry: LibraryEntry): LibraryEntry? {
    if (!Scraper.isCatalogItem(entry.item)) return null
    val cacheKey = listOf(
        entry.item.id,
        entry.item.name,
        entry.item.isMovie,
        entry.item.providerLanguage,
        entry.seasonNumber ?: 1,
        entry.episode?.number ?: -1
    ).joinToString("|")
    resolvedStreamingCommunityCache[cacheKey]?.let { cached ->
        return cached.copy(
            resumePositionMs = entry.resumePositionMs,
            durationMs = entry.durationMs
        )
    }
    suspend fun findMatch(): MediaItem? = runCatching {
        Scraper.searchStreamingCommunity(entry.item.name, enrich = false)
    }.getOrDefault(emptyList()).firstOrNull { it.isMovie == entry.item.isMovie }
    var match = findMatch()
    if (match == null) {
        runCatching { withContext(Dispatchers.IO) { DomainManager.refreshDomains() } }
        match = findMatch()
    }
    val resolvedMatch = match ?: return null
    val resolvedItem = resolvedMatch.copy(
        posterUrl = entry.item.posterUrl ?: resolvedMatch.posterUrl,
        backdropUrl = entry.item.backdropUrl ?: resolvedMatch.backdropUrl,
        overview = entry.item.overview ?: resolvedMatch.overview,
        voteAverage = entry.item.voteAverage ?: resolvedMatch.voteAverage,
        year = entry.item.year ?: resolvedMatch.year
    )
    var resolvedEpisode = entry.episode
    if (!resolvedItem.isMovie && resolvedEpisode != null) {
        val seasonNumber = entry.seasonNumber ?: 1
        val scEpisodes = runCatching { Scraper.getStreamingCommunityEpisodes(resolvedItem, seasonNumber) }
            .getOrDefault(emptyList())
        val mapped = scEpisodes.firstOrNull { it.number == resolvedEpisode.number } ?: return null
        resolvedEpisode = mapped
    }
    val resolved = entry.copy(
        provider = Provider.STREAMING_COMMUNITY.label,
        item = resolvedItem,
        seasonNumber = if (resolvedItem.isMovie) null else (entry.seasonNumber ?: 1),
        episode = resolvedEpisode
    )
    if (resolvedStreamingCommunityCache.size > 200) resolvedStreamingCommunityCache.clear()
    resolvedStreamingCommunityCache[cacheKey] = resolved
    return resolved
}

private suspend fun resolveStreamForEntry(entry: LibraryEntry): String {
    if (!Scraper.isCatalogItem(entry.item)) return resolve(entry)
    val resolvedEntry = resolveStreamingCommunityEntry(entry)
        ?: throw Exception("Nessuna fonte disponibile per ${entry.item.name}. Riprova o aggiorna i domini nelle Impostazioni.")
    return resolve(resolvedEntry)
}

private fun playbackHeadersFor(provider: Provider): Map<String, String> {
    val domainKey = when (provider) {
        Provider.STREAMING_COMMUNITY -> "streamingcommunity"
        Provider.ANIME_UNITY -> "animeunity"
        Provider.ANIME_WORLD -> "animeworld"
        Provider.EURO_STREAMING -> "eurostreaming"
        Provider.CINEZO -> "cinezo"
    }
    // I flussi StreamingCommunity girano su vixcloud: il CDN richiede Referer
    // https://vixcloud.co/ (come l'app Android), non il dominio del catalogo.
    val referer = when (provider) {
        Provider.STREAMING_COMMUNITY -> "https://vixcloud.co/"
        else -> runCatching { DomainManager.getUrl(domainKey) }.getOrNull()
    }
    return buildMap {
        put("User-Agent", HttpClient.USER_AGENT)
        referer?.let { put("Referer", it) }
    }
}
