package com.example.tv

import android.net.Uri
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem as MediaItem3
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.database.ContinueWatchingItem
import com.example.data.database.FavoriteItem
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.data.network.DomainManager
import com.example.ui.*
import com.example.ui.screens.AccountSettingsCard
import com.example.ui.screens.AppSplashScreen
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.update.AppUpdater
import com.example.update.UpdateInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class TvTab { HOME, SEARCH, CONTINUE, FAVORITES, SETTINGS }
private enum class TvScreen { MAIN, DETAILS, PLAYER }

private val TV_PROVIDERS = listOf(
    "StreamingCommunity",
    "AnimeUnity",
    "AnimeWorld",
    "EuroStreaming",
    "Cinezo"
)

@Composable
fun StreamForgeTvApp(viewModel: MainViewModel) {
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val strings = remember(appLanguage) {
        when (appLanguage) {
            "it" -> ItalianStrings
            "es" -> SpanishStrings
            "fr" -> FrenchStrings
            else -> EnglishStrings
        }
    }

    var currentTab by remember { mutableStateOf(TvTab.HOME) }
    var currentScreen by remember { mutableStateOf(TvScreen.MAIN) }
    var showUpdateGate by remember { mutableStateOf(true) }
    val activeStreamUrl by viewModel.activeStreamUrl.collectAsStateWithLifecycle()
    val isHomeLoading by viewModel.isHomeLoading.collectAsStateWithLifecycle()
    var showSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        viewModel.loadHomeData()
    }
    LaunchedEffect(isHomeLoading) {
        if (!isHomeLoading) {
            delay(250)
            showSplash = false
        }
    }

    LaunchedEffect(activeStreamUrl) {
        if (!activeStreamUrl.isNullOrBlank()) {
            currentScreen = TvScreen.PLAYER
        }
    }

    BackHandler(enabled = currentScreen != TvScreen.MAIN) {
        when (currentScreen) {
            TvScreen.PLAYER -> {
                viewModel.clearPlayerState()
                currentScreen = TvScreen.DETAILS
            }
            TvScreen.DETAILS -> currentScreen = TvScreen.MAIN
            TvScreen.MAIN -> Unit
        }
    }

    CompositionLocalProvider(LocalStreamForgeStrings provides strings) {
        Box(modifier = Modifier.fillMaxSize()) {
        when (currentScreen) {
            TvScreen.PLAYER -> TvPlayerScreen(
                viewModel = viewModel,
                onBack = {
                    viewModel.clearPlayerState()
                    currentScreen = TvScreen.DETAILS
                }
            )
            TvScreen.DETAILS -> TvDetailsScreen(
                viewModel = viewModel,
                onBack = { currentScreen = TvScreen.MAIN }
            )
            TvScreen.MAIN -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DarkBackground)
            ) {
                TvNavRail(
                    active = currentTab,
                    onSelect = { currentTab = it }
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 32.dp, vertical = 24.dp)
                ) {
                    when (currentTab) {
                        TvTab.HOME -> TvHomeScreen(
                            viewModel = viewModel,
                            onOpenDetails = { currentScreen = TvScreen.DETAILS },
                            onGoSearch = { currentTab = TvTab.SEARCH }
                        )
                        TvTab.SEARCH -> TvSearchScreen(
                            viewModel = viewModel,
                            onOpenDetails = { currentScreen = TvScreen.DETAILS }
                        )
                        TvTab.CONTINUE -> TvContinueScreen(
                            viewModel = viewModel,
                            onOpenDetails = { currentScreen = TvScreen.DETAILS },
                            onGoSearch = { currentTab = TvTab.SEARCH }
                        )
                        TvTab.FAVORITES -> TvFavoritesScreen(
                            viewModel = viewModel,
                            onOpenDetails = { currentScreen = TvScreen.DETAILS },
                            onGoSearch = { currentTab = TvTab.SEARCH }
                        )
                        TvTab.SETTINGS -> TvSettingsScreen(viewModel = viewModel)
                    }
                }
            }
        }
        if (showUpdateGate) {
            TvUpdateOverlay(onDismiss = { showUpdateGate = false })
        }
        if (showSplash) {
            AppSplashScreen()
        }
        }
    }
}

/* ==========================================================================================
   FOCUSABLE HELPERS (CRISP D-PAD RING + SMOOTH 1.06x SCALE)
   ========================================================================================== */
@Composable
private fun TvFocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    containerColor: Color = DarkSurfaceVariant,
    focusedContainerColor: Color = DarkSurfaceHighlight,
    borderColor: Color = SubtleBorder,
    focusedBorderColor: Color = ForgeOrange,
    scaleOnFocus: Float = 1.05f,
    content: @Composable BoxScope.(Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) scaleOnFocus else 1f, label = "tvFocusScale")

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(if (focused) focusedContainerColor else containerColor)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) focusedBorderColor else borderColor,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        content(focused)
    }
}

@Composable
private fun TvNavRail(active: TvTab, onSelect: (TvTab) -> Unit) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .fillMaxHeight()
            .background(DarkSurface)
            .border(1.dp, SubtleBorder)
            .padding(horizontal = 16.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(
                painter = painterResource(id = R.drawable.streamforge_logo),
                contentDescription = "StreamForge TV",
                modifier = Modifier.size(46.dp).clip(CircleShape).border(1.5.dp, ForgeOrange, CircleShape)
            )
            Column {
                Text("STREAM", color = SoftWhite, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = 1.sp)
                Text("FORGE TV", color = ForgeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp)
            }
        }
        Spacer(Modifier.height(16.dp))

        TvNavItem(s.home, Icons.Default.Home, active == TvTab.HOME) { onSelect(TvTab.HOME) }
        TvNavItem(s.search, Icons.Default.Search, active == TvTab.SEARCH) { onSelect(TvTab.SEARCH) }
        TvNavItem(s.continue_watching, Icons.Default.PlayArrow, active == TvTab.CONTINUE) { onSelect(TvTab.CONTINUE) }
        TvNavItem(s.favorites, Icons.Default.Favorite, active == TvTab.FAVORITES) { onSelect(TvTab.FAVORITES) }
        Spacer(Modifier.weight(1f))
        TvNavItem(s.settings, Icons.Default.Settings, active == TvTab.SETTINGS) { onSelect(TvTab.SETTINGS) }
    }
}

@Composable
private fun TvNavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        containerColor = if (selected) AccentTint else Color.Transparent,
        focusedContainerColor = if (selected) ForgeOrange else DarkSurfaceHighlight,
        borderColor = if (selected) AccentBorder else Color.Transparent,
        focusedBorderColor = ForgeOrange,
        scaleOnFocus = 1.03f,
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) { focused ->
        val tint = when {
            focused && selected -> DarkBackground
            focused -> SoftWhite
            selected -> ForgeOrange
            else -> SteelGrey
        }
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Text(
                text = label,
                color = tint,
                fontSize = 15.sp,
                fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ==========================================================================================
   TV HOME (HERO + CAROUSELS)
   ========================================================================================== */
@Composable
private fun TvHomeScreen(
    viewModel: MainViewModel,
    onOpenDetails: () -> Unit,
    onGoSearch: () -> Unit
) {
    val movies by viewModel.homeTrendingMovies.collectAsStateWithLifecycle()
    val series by viewModel.homeTrendingSeries.collectAsStateWithLifecycle()
    val actionMovies by viewModel.homeActionMovies.collectAsStateWithLifecycle()
    val comedyMovies by viewModel.homeComedyMovies.collectAsStateWithLifecycle()
    val recommended by viewModel.homeRecommended.collectAsStateWithLifecycle()
    val continueList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val hero = remember(movies, series) { movies.firstOrNull() ?: series.firstOrNull() }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(32.dp),
        contentPadding = PaddingValues(bottom = 48.dp)
    ) {
        if (hero != null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(DarkSurface)
                        .border(1.dp, SubtleBorder, RoundedCornerShape(24.dp))
                ) {
                    AsyncImage(
                        model = hero.backdropUrl ?: hero.posterUrl,
                        contentDescription = hero.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                listOf(
                                    DarkBackground.copy(alpha = 0.96f),
                                    DarkBackground.copy(alpha = 0.7f),
                                    DarkBackground.copy(alpha = 0.2f)
                                )
                            )
                        )
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(32.dp).widthIn(max = 560.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            hero.voteAverage?.let { r ->
                                TvBadge("★ ${String.format("%.1f", r)}", ForgeGold)
                            }
                            hero.year?.takeIf { it.isNotBlank() }?.let { TvBadge(it, SteelGrey) }
                        }
                        Text(hero.name, color = SoftWhite, fontSize = 32.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        hero.overview?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = BodyWhite, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvPillButton(s.details_watch_now, Icons.Default.PlayArrow, primary = true) {
                                viewModel.selectMediaItem(hero)
                                onOpenDetails()
                            }
                            TvPillButton(s.search, Icons.Default.Search, primary = false) {
                                onGoSearch()
                            }
                        }
                    }
                }
            }
        }

        if (continueList.isNotEmpty()) {
            item {
                Text(s.continue_watching, color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(continueList, key = { it.id }) { item ->
                        TvContinueCard(item) {
                            viewModel.setProvider(item.provider)
                            val media = MediaItem(item.mediaId, item.name, item.type, item.slug, item.posterUrl, item.year)
                            viewModel.selectMediaItem(media, item.lastSeasonNumber)
                            onOpenDetails()
                        }
                    }
                }
            }
        }

        if (recommended.isNotEmpty()) {
            item { TvMediaCarousel(s.recommended_for_you, recommended, viewModel, onOpenDetails) }
        }
        if (series.isNotEmpty()) {
            item { TvMediaCarousel(s.trending_series, series, viewModel, onOpenDetails) }
        }
        if (movies.isNotEmpty()) {
            item { TvMediaCarousel(s.trending_movies, movies, viewModel, onOpenDetails) }
        }
        if (actionMovies.isNotEmpty()) {
            item { TvMediaCarousel(s.action_movies, actionMovies, viewModel, onOpenDetails) }
        }
        if (comedyMovies.isNotEmpty()) {
            item { TvMediaCarousel(s.comedy_movies, comedyMovies, viewModel, onOpenDetails) }
        }
    }
}

@Composable
private fun TvMediaCarousel(
    title: String,
    items: List<MediaItem>,
    viewModel: MainViewModel,
    onOpenDetails: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(items, key = { it.id }) { item ->
                TvPosterCard(item) {
                    viewModel.selectMediaItem(item)
                    onOpenDetails()
                }
            }
        }
    }
}

@Composable
private fun TvPosterCard(item: MediaItem, onClick: () -> Unit) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.width(168.dp).height(252.dp)
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            item.voteAverage?.let { r ->
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("★ ${String.format("%.1f", r)}", color = ForgeGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                    .padding(10.dp)
            ) {
                Column {
                    Text(item.name, color = SoftWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.year.orEmpty(), color = SteelGrey, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TvContinueCard(item: ContinueWatchingItem, onClick: () -> Unit) {
    TvFocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.width(260.dp).height(168.dp)
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
                    .background(ForgeOrange, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = DarkBackground, modifier = Modifier.size(28.dp))
            }
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp)
            ) {
                Text(item.name, color = SoftWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.lastEpisodeNumber != null) {
                    Text("S${item.lastSeasonNumber ?: 1}:E${item.lastEpisodeNumber}", color = ForgeOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                val dur = item.durationMillis ?: 0L
                val pos = item.lastPositionMillis ?: 0L
                if (dur > 0L) {
                    LinearProgressIndicator(
                        progress = { (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = ForgeOrange,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }
        }
    }
}

/* ==========================================================================================
   TV SEARCH
   ========================================================================================== */
@Composable
private fun TvSearchScreen(viewModel: MainViewModel, onOpenDetails: () -> Unit) {
    val provider by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val error by viewModel.searchError.collectAsStateWithLifecycle()
    val trending by viewModel.homeTrendingMovies.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxSize()) {
        Text(s.search, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(TV_PROVIDERS) { p ->
                TvPillButton(p, null, primary = p == provider) { viewModel.setProvider(p) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = { Text(s.search_hint, color = SteelGrey) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                modifier = Modifier.weight(1f)
            )
            TvPillButton(s.search, Icons.Default.Search, primary = true) { viewModel.search() }
        }

        when {
            isSearching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ForgeOrange)
            }
            error != null -> Text(error ?: s.search_error, color = CrimsonOffset, fontSize = 16.sp)
            results.isEmpty() && query.isBlank() && trending.isNotEmpty() -> {
                Text(s.trending_movies, color = SteelGrey, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(168.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(trending, key = { it.id }) { item ->
                        TvPosterCard(item) { viewModel.selectMediaItem(item); onOpenDetails() }
                    }
                }
            }
            results.isEmpty() -> Text(s.search_no_results, color = SteelGrey, fontSize = 16.sp)
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(168.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(results, key = { it.id }) { item ->
                    TvPosterCard(item) { viewModel.selectMediaItem(item); onOpenDetails() }
                }
            }
        }
    }
}

/* ==========================================================================================
   TV DETAILS
   ========================================================================================== */
@Composable
private fun TvDetailsScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val item by viewModel.selectedMediaItem.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val selectedSeason by viewModel.selectedSeasonNumber.collectAsStateWithLifecycle()
    val isFav by viewModel.isCurrentMediaFavorite.collectAsStateWithLifecycle()
    val lastWatched by viewModel.lastWatchedEpisodeForSelected.collectAsStateWithLifecycle()
    val episodeProgressList by viewModel.episodeProgressList.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingDetails.collectAsStateWithLifecycle()
    val provider by viewModel.selectedProvider.collectAsStateWithLifecycle()

    val media = item ?: return

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DarkBackground).padding(horizontal = 40.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(bottom = 48.dp)
    ) {
        item {
            TvPillButton(s.back, Icons.AutoMirrored.Filled.ArrowBack, primary = false, onClick = onBack)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(DarkSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(24.dp))
            ) {
                if (!media.backdropUrl.isNullOrBlank()) {
                    AsyncImage(model = media.backdropUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(DarkBackground.copy(alpha = 0.96f), DarkBackground.copy(alpha = 0.8f), DarkBackground.copy(alpha = 0.5f)))))
                }
                Row(modifier = Modifier.padding(32.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    AsyncImage(
                        model = media.posterUrl,
                        contentDescription = media.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(200.dp).height(300.dp).clip(RoundedCornerShape(16.dp))
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvBadge(provider.uppercase(), ForgeOrange)
                            media.year?.takeIf { it.isNotBlank() }?.let { TvBadge(it, SteelGrey) }
                            media.voteAverage?.let { TvBadge("★ ${String.format("%.1f", it)}", ForgeGold) }
                        }
                        Text(media.name, color = SoftWhite, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                        media.overview?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = BodyWhite, fontSize = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (media.isMovie) {
                                TvPillButton(s.details_play, Icons.Default.PlayArrow, primary = true) {
                                    viewModel.playMovie(media)
                                }
                            } else if (lastWatched?.lastEpisodeId != null) {
                                TvPillButton(
                                    "${s.details_resume} S${lastWatched?.lastSeasonNumber ?: 1}E${lastWatched?.lastEpisodeNumber ?: 1}",
                                    Icons.Default.PlayArrow,
                                    primary = true
                                ) {
                                    val ep = episodes.find { it.id == lastWatched?.lastEpisodeId }
                                        ?: Episode(lastWatched!!.lastEpisodeId!!, lastWatched!!.lastEpisodeNumber ?: 1, lastWatched!!.lastEpisodeName ?: "Episodio")
                                    viewModel.playEpisode(media, lastWatched!!.lastSeasonNumber ?: 1, ep)
                                }
                            }
                            TvPillButton(
                                if (isFav) s.details_remove_favorite else s.details_add_favorite,
                                if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                primary = false
                            ) { viewModel.toggleFavorite() }

                            if (provider == "StreamingCommunity") {
                                val nextLang = if (media.providerLanguage == "it") "en" else "it"
                                TvPillButton(media.providerLanguage.uppercase(), Icons.Default.Language, primary = false) {
                                    viewModel.switchMediaLanguage(nextLang)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ForgeOrange) } }
        }

        if (!media.isMovie && seasons.isNotEmpty()) {
            item {
                Text(s.details_seasons, color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(seasons) { sn ->
                        TvPillButton(sn.name, null, primary = sn.number == selectedSeason) {
                            viewModel.selectSeason(sn.number)
                        }
                    }
                }
            }

            items(episodes, key = { it.id }) { ep ->
                val isLast = lastWatched?.lastEpisodeId == ep.id
                val epProgress = episodeProgressList.find {
                    it.provider == provider && it.mediaId == media.id &&
                        it.seasonNumber == (selectedSeason ?: 1) &&
                        (it.episodeId == ep.id || it.episodeNumber == ep.number)
                }
                TvFocusSurface(
                    onClick = { viewModel.playEpisode(media, selectedSeason ?: 1, ep) },
                    containerColor = if (isLast) AccentTint else DarkSurface,
                    borderColor = if (isLast) AccentBorder else SubtleBorder,
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    scaleOnFocus = 1.015f
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text("E${ep.number}", color = ForgeOrange, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(ep.name, color = SoftWhite, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (epProgress != null && epProgress.durationMillis > 0L && epProgress.positionMillis > 0L) {
                                Text(
                                    "${(epProgress.fraction * 100).toInt()}%",
                                    color = ForgeOrange,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (epProgress.isCompleted) {
                                    Icon(Icons.Default.CheckCircle, null, tint = ForgeOrange, modifier = Modifier.size(16.dp))
                                }
                            }
                            Icon(Icons.Default.PlayArrow, null, tint = ForgeOrange)
                        }
                        if (epProgress != null && epProgress.durationMillis > 0L && epProgress.positionMillis > 0L) {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { epProgress.fraction },
                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(99.dp)),
                                color = ForgeOrange,
                                trackColor = Color.White.copy(alpha = 0.15f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ==========================================================================================
   TV CONTINUE / FAVORITES / SETTINGS
   ========================================================================================== */
@Composable
private fun TvContinueScreen(viewModel: MainViewModel, onOpenDetails: () -> Unit, onGoSearch: () -> Unit) {
    val list by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxSize()) {
        Text(s.continue_watching, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (list.isEmpty()) {
            TvEmptyState(Icons.Default.PlayArrow, s.no_continue_watching_title, s.no_continue_watching_desc, s.search, onGoSearch)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(260.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(list, key = { it.id }) { item ->
                    TvContinueCard(item) {
                        viewModel.setProvider(item.provider)
                        val media = MediaItem(item.mediaId, item.name, item.type, item.slug, item.posterUrl, item.year)
                        viewModel.selectMediaItem(media, item.lastSeasonNumber)
                        onOpenDetails()
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFavoritesScreen(viewModel: MainViewModel, onOpenDetails: () -> Unit, onGoSearch: () -> Unit) {
    val favs by viewModel.favoritesList.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxSize()) {
        Text(s.favorites, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (favs.isEmpty()) {
            TvEmptyState(Icons.Default.FavoriteBorder, s.no_favorites_title, s.no_favorites_desc, s.search, onGoSearch)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(168.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(favs, key = { it.id }) { fav: FavoriteItem ->
                    val media = MediaItem(fav.mediaId, fav.name, fav.type, fav.slug, fav.posterUrl, fav.year)
                    TvPosterCard(media) {
                        viewModel.setProvider(fav.provider)
                        viewModel.selectMediaItem(media)
                        onOpenDetails()
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettingsScreen(viewModel: MainViewModel) {
    val appLang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val providerLang by viewModel.providerLanguage.collectAsStateWithLifecycle()
    val strings = s
    var statusMsg by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(s.settings, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        AccountSettingsCard(viewModel = viewModel)

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.app_language_title, color = BodyWhite, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("it" to "Italiano", "en" to "English", "es" to "Español", "fr" to "Français").forEach { (code, name) ->
                    TvPillButton(name, null, primary = appLang == code) { viewModel.setAppLanguage(code) }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.audio_language_title, color = BodyWhite, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("it" to "Italiano", "en" to "English").forEach { (code, name) ->
                    TvPillButton(name, null, primary = providerLang == code) { viewModel.setProviderLanguage(code) }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPillButton(s.update_now, Icons.Default.Refresh, primary = true) {
                viewModel.refreshDomainsAndApi { ok -> statusMsg = if (ok) strings.update_success else strings.update_error }
            }
            TvPillButton(s.settings_reset_history, Icons.Default.Delete, primary = false) {
                viewModel.clearHistory()
                statusMsg = strings.settings_reset_history
            }
        }

        if (statusMsg.isNotBlank()) {
            Text(statusMsg, color = ForgeOrange, fontSize = 15.sp)
        }
        Spacer(Modifier.height(24.dp))
        Text("StreamForge TV v${com.example.BuildConfig.VERSION_NAME}", color = SteelGrey, fontSize = 13.sp)
    }
}

/* ==========================================================================================
   TV PLAYER (MEDIA3 EXOPLAYER WITH D-PAD REMOTE CONTROLS)
   ========================================================================================== */
private fun formatTvTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(java.util.Locale.US, "%02d:%02d", m, sec)
}

@OptIn(UnstableApi::class)
@Composable
private fun TvPlayerScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val streamUrl by viewModel.activeStreamUrl.collectAsStateWithLifecycle()
    val resumePos by viewModel.playbackResumePosition.collectAsStateWithLifecycle()
    val hasNext by viewModel.hasNextEpisode.collectAsStateWithLifecycle()
    val activeItem by viewModel.selectedMediaItem.collectAsStateWithLifecycle()
    val provider by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val subLang by viewModel.subtitleLanguage.collectAsStateWithLifecycle()
    val currentEpisode by viewModel.currentPlayingEpisode.collectAsStateWithLifecycle()
    val currentEpisodeNumber = currentEpisode?.number
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val selectedSeasonNumber by viewModel.selectedSeasonNumber.collectAsStateWithLifecycle()
    val playerRecommendations by viewModel.playerRecommendations.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentMediaFavorite.collectAsStateWithLifecycle()
    val episodeProgressList by viewModel.episodeProgressList.collectAsStateWithLifecycle()

    var showControls by remember { mutableStateOf(true) }
    var isZoomed by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var playerPosition by remember { mutableStateOf(0L) }
    var playerDuration by remember { mutableStateOf(0L) }
    var playerIsPlaying by remember { mutableStateOf(false) }
    val shareLinkLabel = s.player_share_link
    var recsTimedOut by remember(activeItem?.id) { mutableStateOf(false) }
    LaunchedEffect(activeItem?.id) {
        recsTimedOut = false
        delay(6000)
        recsTimedOut = true
    }

    val exoPlayer = remember {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .setDefaultRequestProperties(
                mapOf("Referer" to (runCatching { DomainManager.getUrl(provider.lowercase()) }.getOrNull() ?: ""))
            )
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    LaunchedEffect(streamUrl) {
        val url = streamUrl.orEmpty()
        if (url.isNotBlank()) {
            val item = if (url.contains(".m3u8") || url.contains("vixcloud")) {
                MediaItem3.Builder().setUri(Uri.parse(url)).setMimeType(MimeTypes.APPLICATION_M3U8).build()
            } else {
                MediaItem3.fromUri(Uri.parse(url))
            }
            exoPlayer.setMediaItem(item)
            if (resumePos > 0L) exoPlayer.seekTo(resumePos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(subLang) {
        val params = exoPlayer.trackSelectionParameters.buildUpon()
        if (subLang == "off") {
            params.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
        } else {
            params.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            params.setPreferredTextLanguage(subLang)
        }
        exoPlayer.trackSelectionParameters = params.build()
    }

    LaunchedEffect(exoPlayer) {
        var lastSave = 0L
        while (true) {
            delay(400)
            playerPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
            playerDuration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
            playerIsPlaying = exoPlayer.isPlaying
            val now = System.currentTimeMillis()
            if (playerIsPlaying && playerPosition > 0 && playerDuration > 0 && now - lastSave >= 5000L) {
                lastSave = now
                viewModel.updatePlaybackPosition(playerPosition, playerDuration)
            }
        }
    }

    val tvPlayerListener = remember {
        object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                    val duration = runCatching { exoPlayer.duration }.getOrDefault(0L)
                    if (duration > 0L) viewModel.updatePlaybackPosition(duration, duration)
                }
            }
        }
    }
    DisposableEffect(exoPlayer) {
        exoPlayer.addListener(tvPlayerListener)
        onDispose { exoPlayer.removeListener(tvPlayerListener) }
    }

    LaunchedEffect(showControls) {
        if (showControls) {
            delay(6000)
            showControls = false
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            if (exoPlayer.currentPosition > 0 && exoPlayer.duration > 0) {
                viewModel.updatePlaybackPosition(exoPlayer.currentPosition, exoPlayer.duration)
            }
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    showControls = true
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            playerIsPlaying = exoPlayer.isPlaying
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            val target = exoPlayer.currentPosition + 10_000L
                            exoPlayer.seekTo(if (exoPlayer.duration > 0) target.coerceAtMost(exoPlayer.duration) else target)
                            true
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            update = { pv ->
                pv.resizeMode = if (isZoomed) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
            modifier = Modifier.fillMaxSize()
        )

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(DarkBackground.copy(alpha = 0.92f), Color.Transparent)))
                    .padding(horizontal = 40.dp, vertical = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TvPillButton(s.back, Icons.AutoMirrored.Filled.ArrowBack, primary = false, onClick = onBack)
                Text(
                    activeItem?.name.orEmpty(),
                    color = SoftWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TvPillButton(
                    if (isFavorite) s.details_remove_favorite else s.details_add_favorite,
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    primary = isFavorite
                ) { viewModel.toggleFavorite() }
                TvPillButton(
                    if (activeItem?.isMovie == true) s.recommended_for_you else s.details_episodes,
                    Icons.Default.PlaylistPlay,
                    primary = showSheet
                ) { showSheet = true }
            }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, DarkBackground.copy(alpha = 0.94f))))
                    .padding(horizontal = 40.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(formatTvTime(playerPosition), color = SoftWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    val fraction = if (playerDuration > 0L) (playerPosition.toFloat() / playerDuration.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(99.dp)),
                        color = ForgeOrange,
                        trackColor = Color.White.copy(alpha = 0.22f)
                    )
                    Text(formatTvTime(playerDuration), color = SteelGrey, fontSize = 14.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvPillButton(if (playerIsPlaying) "Pausa" else "Play", if (playerIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, primary = true) {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        playerIsPlaying = exoPlayer.isPlaying
                    }
                    TvPillButton("-10s", Icons.Default.Replay10, primary = false) {
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                    }
                    TvPillButton("+10s", Icons.Default.Forward10, primary = false) {
                        val target = exoPlayer.currentPosition + 10_000L
                        exoPlayer.seekTo(if (exoPlayer.duration > 0) target.coerceAtMost(exoPlayer.duration) else target)
                    }
                    if (hasNext) {
                        TvPillButton(s.player_next, Icons.Default.SkipNext, primary = false) { viewModel.playNextEpisode() }
                    }
                    TvPillButton(
                        if (subLang == "off") s.player_subtitles_off else s.player_subtitles,
                        Icons.Default.Subtitles,
                        primary = subLang != "off"
                    ) { viewModel.setSubtitleLanguage(if (subLang == "off") "it" else "off") }
                    if (provider == "StreamingCommunity") {
                        val nextLang = if ((activeItem?.providerLanguage ?: "it") == "it") "en" else "it"
                        TvPillButton((activeItem?.providerLanguage ?: "it").uppercase(), Icons.Default.Language, primary = false) {
                            viewModel.switchPlaybackLanguage(nextLang, exoPlayer.currentPosition)
                        }
                    }
                    TvPillButton(if (isZoomed) "Fill" else "Fit", Icons.Default.ZoomOutMap, primary = isZoomed) { isZoomed = !isZoomed }
                    TvPillButton(shareLinkLabel, Icons.Default.ContentCopy, primary = false) {
                        streamUrl?.let { url ->
                            runCatching {
                                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("StreamForge", url))
                                android.widget.Toast.makeText(context, shareLinkLabel, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        }

        if (showSheet) {
            BackHandler { showSheet = false }
            val sheetFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { sheetFocus.requestFocus() } }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(DarkSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .padding(horizontal = 40.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            if (activeItem?.isMovie == true) s.recommended_for_you else s.details_episodes,
                            color = SoftWhite,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        activeItem?.let {
                            Text(it.name, color = SteelGrey, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (activeItem?.isMovie != true && seasons.size > 1) {
                            seasons.forEach { season ->
                                val active = season.number == (selectedSeasonNumber ?: seasons.first().number)
                                TvPillButton("S${season.number}", null, primary = active) { viewModel.selectSeason(season.number) }
                            }
                        }
                        TvPillButton(s.back, Icons.Default.Close, primary = false, modifier = Modifier.focusRequester(sheetFocus)) { showSheet = false }
                    }
                }

                if (activeItem?.isMovie == true) {
                    if (playerRecommendations.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            if (!recsTimedOut) CircularProgressIndicator(color = ForgeOrange)
                            else Text(s.search_no_results, color = SteelGrey, fontSize = 16.sp)
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(playerRecommendations, key = { it.id }) { rec ->
                                TvFocusSurface(
                                    onClick = {
                                        showSheet = false
                                        viewModel.playRecommendedMovie(rec)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.width(150.dp).height(260.dp)
                                ) {
                                    Box(Modifier.fillMaxSize()) {
                                        AsyncImage(model = rec.posterUrl, contentDescription = rec.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)))).padding(8.dp)) {
                                            Text(rec.name, color = SoftWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val list = episodes
                    if (list.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("Nessun episodio caricato", color = SteelGrey, fontSize = 16.sp)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                            items(list, key = { it.id }) { ep ->
                                val isCurrent = ep.number == currentEpisodeNumber
                                val sheetSeason = selectedSeasonNumber ?: 1
                                val epProgress = episodeProgressList.find {
                                    it.provider == provider && it.mediaId == activeItem?.id &&
                                        it.seasonNumber == sheetSeason &&
                                        (it.episodeId == ep.id || it.episodeNumber == ep.number)
                                }
                                TvFocusSurface(
                                    onClick = {
                                        showSheet = false
                                        activeItem?.let { viewModel.playEpisode(it, sheetSeason, ep) }
                                    },
                                    containerColor = if (isCurrent) AccentTint else DarkSurfaceVariant,
                                    borderColor = if (isCurrent) AccentBorder else SubtleBorder,
                                    modifier = Modifier.fillMaxWidth().height(66.dp),
                                    scaleOnFocus = 1.015f
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Text("E${ep.number}", color = ForgeOrange, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                            Text(ep.name, color = SoftWhite, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (epProgress != null && epProgress.durationMillis > 0L && epProgress.positionMillis > 0L) {
                                                Text(
                                                    "${(epProgress.fraction * 100).toInt()}%",
                                                    color = ForgeOrange,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (epProgress.isCompleted) {
                                                    Icon(Icons.Default.CheckCircle, null, tint = ForgeOrange, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            Icon(Icons.Default.PlayArrow, null, tint = ForgeOrange)
                                        }
                                        if (epProgress != null && epProgress.durationMillis > 0L && epProgress.positionMillis > 0L) {
                                            Spacer(Modifier.height(4.dp))
                                            LinearProgressIndicator(
                                                progress = { epProgress.fraction },
                                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(99.dp)),
                                                color = ForgeOrange,
                                                trackColor = Color.White.copy(alpha = 0.15f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ==========================================================================================
   STARTUP UPDATE SCREEN (10-FOOT, D-PAD FOCUS, THEME-MATCHED)
   ========================================================================================== */
private enum class TvUpdatePhase { CHECKING, AVAILABLE, DOWNLOADING, READY }

@Composable
private fun TvUpdateOverlay(onDismiss: () -> Unit) {
    val strings = s
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }

    var phase by remember { mutableStateOf(TvUpdatePhase.CHECKING) }
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var downloaded by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }
    var apkFile by remember { mutableStateOf<File?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val update = AppUpdater.checkForUpdate()
        if (update == null) {
            onDismiss()
        } else {
            info = update
            total = update.sizeBytes
            phase = TvUpdatePhase.AVAILABLE
        }
    }

    LaunchedEffect(phase) {
        if (phase == TvUpdatePhase.AVAILABLE || phase == TvUpdatePhase.READY) {
            runCatching { primaryFocus.requestFocus() }
        }
    }

    fun startDownload(update: UpdateInfo) {
        scope.launch {
            phase = TvUpdatePhase.DOWNLOADING
            errorMessage = null
            runCatching {
                AppUpdater.downloadUpdate(context, update) { done, sum ->
                    downloaded = done
                    if (sum > 0) total = sum
                }
            }.onSuccess {
                apkFile = it
                phase = TvUpdatePhase.READY
            }.onFailure {
                errorMessage = it.message
                phase = TvUpdatePhase.AVAILABLE
            }
        }
    }

    // Controllo in background: la schermata TV appare solo quando esiste un aggiornamento.
    if (phase == TvUpdatePhase.CHECKING) return

    Box(
        modifier = Modifier.fillMaxSize().background(DarkBackground).padding(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 980.dp)
                .background(DarkSurface, RoundedCornerShape(28.dp))
                .border(1.dp, SubtleBorder, RoundedCornerShape(28.dp))
                .padding(horizontal = 56.dp, vertical = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .background(AccentTint, CircleShape)
                    .border(1.dp, AccentBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.SystemUpdate, null, tint = ForgeOrange, modifier = Modifier.size(40.dp))
            }

            when (phase) {
                TvUpdatePhase.CHECKING -> {
                    Text(strings.update_screen_checking, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    CircularProgressIndicator(color = ForgeOrange, strokeWidth = 4.dp)
                }

                TvUpdatePhase.AVAILABLE -> {
                    val update = info ?: return@Column
                    Text(strings.update_screen_available, color = SoftWhite, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .background(DarkSurfaceVariant, RoundedCornerShape(14.dp))
                            .border(1.dp, SubtleBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(com.example.BuildConfig.VERSION_NAME, color = SteelGrey, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text("→", color = ForgeOrange, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(update.versionName, color = ForgeGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    if (update.notes.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DarkSurfaceVariant, RoundedCornerShape(14.dp))
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(strings.update_screen_whats_new, color = ForgeOrange, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(update.notes, color = BodyWhite, fontSize = 16.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(strings.update_screen_data_preserved, color = SteelGrey, fontSize = 15.sp, textAlign = TextAlign.Center)
                    if (errorMessage != null) {
                        Text("Errore: $errorMessage", color = CrimsonOffset, fontSize = 15.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvPillButton(
                            strings.update_screen_install_now,
                            Icons.Default.SystemUpdate,
                            primary = true,
                            onClick = { startDownload(update) },
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        TvPillButton(strings.update_screen_later, null, primary = false, onClick = onDismiss)
                    }
                }

                TvUpdatePhase.DOWNLOADING -> {
                    Text(strings.update_screen_downloading, color = SoftWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    val fraction = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = ForgeOrange,
                        trackColor = DarkSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(0.7f).height(10.dp)
                    )
                    Text("${formatTvBytes(downloaded)} / ${formatTvBytes(total)}", color = SteelGrey, fontSize = 16.sp)
                }

                TvUpdatePhase.READY -> {
                    Text(strings.update_screen_available, color = SoftWhite, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(strings.update_screen_data_preserved, color = SteelGrey, fontSize = 15.sp, textAlign = TextAlign.Center)
                    if (needsPermission) {
                        Text(strings.update_screen_allow_install, color = ForgeGold, fontSize = 16.sp, textAlign = TextAlign.Center)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvPillButton(
                            strings.update_screen_install,
                            Icons.Default.SystemUpdate,
                            primary = true,
                            onClick = {
                                val file = apkFile ?: return@TvPillButton
                                val started = runCatching { AppUpdater.installUpdate(context, file) }.getOrDefault(false)
                                needsPermission = !started
                            },
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        TvPillButton(strings.update_screen_later, null, primary = false, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

private fun formatTvBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
    else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
}

/* ==========================================================================================
   SMALL SHARED TV UI PRIMITIVES
   ========================================================================================== */
@Composable
private fun TvPillButton(label: String, icon: ImageVector?, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        containerColor = if (primary) ForgeOrange else DarkSurfaceVariant,
        focusedContainerColor = if (primary) ForgeGold else DarkSurfaceHighlight,
        borderColor = if (primary) ForgeOrange else SubtleBorder,
        focusedBorderColor = PureWhite,
        scaleOnFocus = 1.05f
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = if (primary) DarkBackground else SoftWhite, modifier = Modifier.size(18.dp))
            }
            Text(
                label,
                color = if (primary) DarkBackground else SoftWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun TvBadge(text: String, color: Color) {
    Box(
        Modifier
            .background(DarkSurfaceVariant.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TvEmptyState(icon: ImageVector, title: String, desc: String, cta: String, onCta: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 480.dp)) {
            Box(
                Modifier.size(72.dp).background(AccentTint, CircleShape).border(1.dp, AccentBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = ForgeOrange, modifier = Modifier.size(34.dp))
            }
            Text(title, color = SoftWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(desc, color = SteelGrey, fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            TvPillButton(cta, Icons.Default.Search, primary = true, onClick = onCta)
        }
    }
}
