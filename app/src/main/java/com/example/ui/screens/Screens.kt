@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.ArrowCircleLeft
import androidx.compose.material.icons.rounded.ArrowCircleRight
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.focus.focusModifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem as MediaItem3
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.account.androidAccountTextsFor
import com.example.data.database.ContinueWatchingItem
import com.example.data.database.FavoriteItem
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.ForgeGold
import com.example.ui.theme.ForgeOrange
import com.example.ui.theme.SteelGrey
import com.example.ui.theme.DarkBackgroundTr
import com.example.ui.theme.BodyWhite
import com.example.ui.theme.SoftWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.LocalStreamForgeStrings
import com.example.ui.ItalianStrings
import com.example.ui.EnglishStrings
import com.example.ui.SpanishStrings
import com.example.ui.FrenchStrings
import com.example.ui.s
import com.example.ui.viewmodel.MainViewModel

enum class Screen {
    SEARCH,
    DETAIL,
    PLAYER
}

enum class Tab {
    HOME,
    SEARCH,
    CONTINUE_WATCHING,
    FAVORITES,
    SETTINGS
}

@androidx.media3.common.util.UnstableApi
@Composable
fun AppNavigator(viewModel: MainViewModel) {
    val isOnboardingCompleted by viewModel.isOnboardingCompleted.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()

    val strings = when (appLanguage) {
        "it" -> ItalianStrings
        "es" -> SpanishStrings
        "fr" -> FrenchStrings
        else -> EnglishStrings
    }

    CompositionLocalProvider(LocalStreamForgeStrings provides strings) {

        var currentScreen by remember { mutableStateOf(Screen.SEARCH) }
        var selectedTab by remember { mutableStateOf(Tab.HOME) } // Starts on Home (Prime Video style)

        val activeStreamUrl by viewModel.activeStreamUrl.collectAsStateWithLifecycle()
        val selectedItem by viewModel.selectedMediaItem.collectAsStateWithLifecycle()

        // Handle back button presses cleanly
        BackHandler(enabled = currentScreen != Screen.SEARCH) {
            when (currentScreen) {
                Screen.PLAYER -> {
                    viewModel.clearPlayerState()
                    currentScreen = if (selectedItem != null) Screen.DETAIL else Screen.SEARCH
                }

                Screen.DETAIL -> {
                    viewModel.selectMediaItem(null)
                    currentScreen = Screen.SEARCH
                }

                else -> {}
            }
        }

        // Reactively switch to PLAYER screen if a stream URL is successfully extracted
        LaunchedEffect(activeStreamUrl) {
            if (activeStreamUrl != null) {
                currentScreen = Screen.PLAYER
            }
        }

        var showUpdateGate by remember { mutableStateOf(true) }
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

        if (currentScreen == Screen.PLAYER) {
            PlayerScreen(
                viewModel = viewModel,
                onBack = {
                    viewModel.clearPlayerState()
                    currentScreen = if (selectedItem != null) Screen.DETAIL else Screen.SEARCH
                }
            )
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = DarkBackground,
                bottomBar = {
                    if (currentScreen == Screen.SEARCH) {
                        NavigationBar(
                            containerColor = DarkSurface,
                            contentColor = SoftWhite,
                            tonalElevation = 0.dp,
                            modifier = Modifier.border(
                                width = 1.dp,
                                color = SubtleBorder,
                                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                            )
                        ) {
                            NavigationBarItem(
                                selected = selectedTab == Tab.HOME,
                                onClick = { selectedTab = Tab.HOME },
                                icon = { Icon(Icons.Default.Home, contentDescription = s.home) },
                                label = {
                                    Text(
                                        s.home,
                                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = ForgeOrange,
                                    indicatorColor = ForgeOrange,
                                    unselectedIconColor = SteelGrey,
                                    unselectedTextColor = SteelGrey
                                ),

                                )
                            NavigationBarItem(
                                selected = selectedTab == Tab.SEARCH,
                                onClick = { selectedTab = Tab.SEARCH },
                                icon = {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = s.search
                                    )
                                },
                                label = {
                                    Text(
                                        s.search,
                                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = ForgeOrange,
                                    indicatorColor = ForgeOrange,
                                    unselectedIconColor = SteelGrey,
                                    unselectedTextColor = SteelGrey
                                )
                            )
                            NavigationBarItem(
                                selected = selectedTab == Tab.CONTINUE_WATCHING,
                                onClick = { selectedTab = Tab.CONTINUE_WATCHING },
                                icon = {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = s.continue_watching
                                    )
                                },
                                label = {
                                    Text(
                                        s.continue_watching,
                                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = ForgeOrange,
                                    indicatorColor = ForgeOrange,
                                    unselectedIconColor = SteelGrey,
                                    unselectedTextColor = SteelGrey
                                )
                            )
                            NavigationBarItem(
                                selected = selectedTab == Tab.FAVORITES,
                                onClick = { selectedTab = Tab.FAVORITES },
                                icon = {
                                    Icon(
                                        Icons.Default.Favorite,
                                        contentDescription = s.favorites
                                    )
                                },
                                label = {
                                    Text(
                                        s.favorites,
                                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = ForgeOrange,
                                    indicatorColor = ForgeOrange,
                                    unselectedIconColor = SteelGrey,
                                    unselectedTextColor = SteelGrey
                                )
                            )
                            NavigationBarItem(
                                selected = selectedTab == Tab.SETTINGS,
                                onClick = { selectedTab = Tab.SETTINGS },
                                icon = {
                                    Icon(
                                        Icons.Default.Settings,
                                        contentDescription = s.settings
                                    )
                                },
                                label = {
                                    Text(
                                        s.settings,
                                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = ForgeOrange,
                                    indicatorColor = ForgeOrange,
                                    unselectedIconColor = SteelGrey,
                                    unselectedTextColor = SteelGrey
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(DarkBackground)
                ) {
                    when (currentScreen) {
                        Screen.SEARCH -> {
                            when (selectedTab) {
                                Tab.HOME -> {
                                    HomeScreen(
                                        viewModel = viewModel,
                                        onNavigateToDetails = {
                                            currentScreen = Screen.DETAIL
                                        }
                                    )
                                }

                                Tab.SEARCH -> {
                                    SearchScreen(
                                        viewModel = viewModel,
                                        onNavigateToDetails = {
                                            currentScreen = Screen.DETAIL
                                        }
                                    )
                                }

                                Tab.CONTINUE_WATCHING -> {
                                    ContinueWatchingTab(
                                        viewModel = viewModel,
                                        onNavigateToDetails = {
                                            currentScreen = Screen.DETAIL
                                        },
                                        onInstantPlayEpisode = { provider, item, seasonNum, ep ->
                                            viewModel.setProvider(provider)
                                            viewModel.selectMediaItem(item, seasonNum)
                                            viewModel.playEpisode(item, seasonNum, ep)
                                        },
                                        onInstantPlayMovie = { provider, item ->
                                            viewModel.setProvider(provider)
                                            viewModel.selectMediaItem(item)
                                            viewModel.playMovie(item)
                                        }
                                    )
                                }

                                Tab.FAVORITES -> {
                                    FavoritesTab(
                                        viewModel = viewModel,
                                        onNavigateToDetails = {
                                            currentScreen = Screen.DETAIL
                                        }
                                    )
                                }

                                Tab.SETTINGS -> {
                                    SettingsScreen(viewModel = viewModel)
                                }
                            }
                        }

                        Screen.DETAIL -> {
                            DetailScreen(
                                viewModel = viewModel,
                                onBack = {
                                    viewModel.selectMediaItem(null)
                                    currentScreen = Screen.SEARCH
                                }
                            )
                        }

                        Screen.PLAYER -> {
                            // Handled above outside Scaffold
                        }
                    }
                }
            }
        }
        if (!isOnboardingCompleted) {
            OnboardingScreen(onFinished = { viewModel.completeOnboarding() })
        }
        if (showUpdateGate) {
            AppUpdateOverlay(onDismiss = { showUpdateGate = false })
        }
        if (showSplash) {
            AppSplashScreen()
        }
    }
}


/* ==========================================================================================
   HOMETAB & FAVORITESTAB SCREENS
   ========================================================================================== */

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val providerLanguage by viewModel.providerLanguage.collectAsStateWithLifecycle()
    val strings = s

    val languages = listOf(
        "it" to "Italiano",
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "pt" to "Português",
        "ru" to "Русский",
        "ja" to "日本語",
        "ko" to "한국어",
        "zh" to "中文"
    )
    val providerLanguages = if (appLanguage == "it") {
        listOf("it" to "Italiano", "en" to "Inglese", "ja" to "Giapponese")
    } else {
        listOf("it" to "Italian", "en" to "English", "ja" to "Japanese")
    }

    var showAppLangMenu by remember { mutableStateOf(false) }
    var showProviderLangMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Text(
            text = strings.settings,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        AccountSettingsCard(viewModel = viewModel)

        // Impostazioni Lingua
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = strings.language, fontSize = 18.sp, color = ForgeOrange)

            // Lingua App (TMDB e UI)
            Text(text = strings.app_language_title, color = Color.LightGray, fontSize = 14.sp)
            Box {
                Button(
                    onClick = { showAppLangMenu = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = languages.find { it.first == appLanguage }?.second ?: appLanguage,
                        color = Color.White
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = showAppLangMenu,
                    onDismissRequest = { showAppLangMenu = false },
                    modifier = Modifier.background(Color(0xFF2C2C2C))
                ) {
                    languages.forEach { (code, name) ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(name, color = Color.White) },
                            onClick = {
                                viewModel.setAppLanguage(code)
                                showAppLangMenu = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Lingua Provider (StreamingCommunity)
            Text(text = strings.audio_language_title, color = Color.LightGray, fontSize = 14.sp)
            Box {
                Button(
                    onClick = { showProviderLangMenu = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = providerLanguages.find { it.first == providerLanguage }?.second
                            ?: providerLanguage, color = Color.White
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = showProviderLangMenu,
                    onDismissRequest = { showProviderLangMenu = false },
                    modifier = Modifier.background(Color(0xFF2C2C2C))
                ) {
                    providerLanguages.forEach { (code, name) ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(name, color = Color.White) },
                            onClick = {
                                viewModel.setProviderLanguage(code)
                                showProviderLangMenu = false
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = SteelGrey.copy(alpha = 0.5f))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = strings.updates, fontSize = 18.sp, color = ForgeOrange)
            Text(text = strings.update_desc, color = Color.LightGray, fontSize = 14.sp)
            val context = LocalContext.current
            var isUpdating by remember { mutableStateOf(false) }
            Button(
                onClick = {
                    isUpdating = true
                    viewModel.refreshDomainsAndApi { success ->
                        isUpdating = false
                        if (success) {
                            android.widget.Toast.makeText(
                                context,
                                strings.update_success,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                strings.update_error,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                enabled = !isUpdating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForgeOrange,
                    contentColor = Color.Black
                )
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(24.dp))
                } else {
                    Text(strings.update_now)
                }
            }
        }

        HorizontalDivider(color = SteelGrey.copy(alpha = 0.5f))

        // Reset Tutorial
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.resetOnboarding() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(text = strings.settings_reset_onboarding)
            }
        }

        HorizontalDivider(color = SteelGrey.copy(alpha = 0.5f))

        // Reset History
        var showResetHistoryConfirm by remember { mutableStateOf(false) }
        if (showResetHistoryConfirm) {
            AlertDialog(
                onDismissRequest = { showResetHistoryConfirm = false },
                title = { Text(text = strings.settings_reset_history, color = Color.White) },
                text = { Text(text = strings.settings_reset_history_confirm, color = Color.LightGray) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.clearHistory()
                        showResetHistoryConfirm = false
                    }) {
                        Text(strings.confirm, color = ForgeOrange)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetHistoryConfirm = false }) {
                        Text(strings.cancel, color = Color.White)
                    }
                },
                containerColor = DarkSurface
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { showResetHistoryConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB71C1C), contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(text = strings.settings_reset_history)
            }
        }
    }
}

@Composable
fun AccountSettingsCard(viewModel: MainViewModel) {
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val session by viewModel.accountSession.collectAsStateWithLifecycle()
    val restoring by viewModel.accountRestoring.collectAsStateWithLifecycle()
    val busy by viewModel.accountBusy.collectAsStateWithLifecycle()
    val challenge by viewModel.accountChallenge.collectAsStateWithLifecycle()
    val error by viewModel.accountError.collectAsStateWithLifecycle()
    val texts = remember(appLanguage) { androidAccountTextsFor(appLanguage) }
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DarkSurfaceVariant,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = texts.sectionTitle, color = ForgeOrange, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = texts.sectionDesc, color = BodyWhite, fontSize = 14.sp)

            when {
                restoring -> {
                    Text(text = texts.connecting, color = SteelGrey, fontSize = 13.sp)
                }
                session == null -> {
                    Text(text = texts.offlineNote, color = SteelGrey, fontSize = 13.sp)
                    if (challenge != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DarkSurface,
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(text = texts.waitingTitle, color = SoftWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(text = texts.waitingDesc, color = BodyWhite, fontSize = 13.sp)
                                Text(
                                    text = challenge!!.userCode,
                                    color = ForgeOrange,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(text = challenge!!.verificationUri, color = SteelGrey, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(challenge!!.verificationUriComplete)))
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange, contentColor = Color.Black)
                                    ) { Text(texts.openBrowser) }
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("StreamForge code", challenge!!.userCode))
                                            }
                                        }
                                    ) { Text(texts.copyCode) }
                                }
                                TextButton(onClick = { viewModel.cancelAccountLogin() }) {
                                    Text(texts.cancel, color = SteelGrey)
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startAccountLogin() },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange, contentColor = Color.Black)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (busy) texts.connecting else texts.loginButton)
                        }
                    }
                }
                else -> {
                    val current = session!!
                    Text(
                        text = "${texts.signedInAs} ${current.profile.displayName} (@${current.profile.username})",
                        color = SoftWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (current.profile.email.isNotBlank()) {
                        Text(text = current.profile.email, color = SteelGrey, fontSize = 13.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.syncAccount() },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange, contentColor = Color.Black)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (busy) texts.syncing else texts.syncButton)
                        }
                        OutlinedButton(onClick = { viewModel.logoutAccount() }, enabled = !busy) {
                            Text(texts.logout, color = SoftWhite)
                        }
                    }
                }
            }
            if (error != null) {
                Text(text = error!!, color = Color(0xFFEF4444), fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onNavigateToDetails: () -> Unit
) {
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val trendingMovies by viewModel.homeTrendingMovies.collectAsStateWithLifecycle()
    val trendingSeries by viewModel.homeTrendingSeries.collectAsStateWithLifecycle()
    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val actionMovies by viewModel.homeActionMovies.collectAsStateWithLifecycle()
    val comedyMovies by viewModel.homeComedyMovies.collectAsStateWithLifecycle()
    val recommended by viewModel.homeRecommended.collectAsStateWithLifecycle()
    val homeError by viewModel.homeError.collectAsStateWithLifecycle()
    val resumingItemId by viewModel.resumingItemId.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadHomeData()
    }

    val heroItems = remember(trendingSeries, trendingMovies) {
        (trendingSeries.take(4) + trendingMovies.take(4)).distinctBy { it.id }
    }
    val heroPagerState = rememberPagerState(pageCount = { heroItems.size })
    LaunchedEffect(heroItems.size) {
        if (heroItems.size > 1) {
            while (true) {
                delay(5500)
                heroPagerState.animateScrollToPage((heroPagerState.currentPage + 1) % heroItems.size)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp) // Leave space for bottom nav
    ) {
        // Rotating cinematic billboard (Netflix / Prime Video style)
        item {
            if (homeError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.WifiOff, null, tint = ForgeOrange, modifier = Modifier.size(42.dp))
                        Text(
                            homeError ?: "Errore",
                            color = SoftWhite,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                        Button(
                            onClick = { viewModel.loadHomeData(force = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange, contentColor = Color.Black)
                        ) { Text(s.update_now) }
                    }
                }
            } else if (heroItems.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(500.dp)
                        .background(DarkSurface)
                ) {
                    HorizontalPager(
                        state = heroPagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val heroItem = heroItems[page]
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable {
                                    viewModel.selectMediaItem(heroItem)
                                    onNavigateToDetails()
                                }
                        ) {
                            AsyncImage(
                                model = heroItem.backdropUrl ?: heroItem.posterUrl,
                                contentDescription = heroItem.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                DarkBackground.copy(alpha = 0.25f),
                                                Color.Transparent,
                                                Color(0x99000000),
                                                DarkBackground
                                            )
                                        )
                                    )
                            )
                            // Brand header over the billboard
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 16.dp, top = 18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.streamforge_logo),
                                    contentDescription = "StreamForge",
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, ForgeOrange, CircleShape)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "STREAMFORGE",
                                    color = SoftWhite,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 17.sp,
                                    letterSpacing = 1.4.sp
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, bottom = 44.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ForgeOrange)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (heroItem.isMovie) (if (appLanguage == "it") "FILM" else "MOVIE") else (if (appLanguage == "it") "SERIE TV" else "TV SERIES"),
                                            color = Color.Black,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    heroItem.voteAverage?.let { rating ->
                                        Text(
                                            text = "★ ${String.format("%.1f", rating)}",
                                            color = ForgeGold,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    heroItem.year?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, color = SteelGrey, fontSize = 13.sp)
                                    }
                                }
                                Text(
                                    text = heroItem.name,
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        fontSize = 32.sp,
                                        lineHeight = 36.sp
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                heroItem.overview?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = it,
                                        color = BodyWhite,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            viewModel.selectMediaItem(heroItem)
                                            onNavigateToDetails()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, "Play", tint = Color.Black, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.details_play, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.selectMediaItem(heroItem)
                                            onNavigateToDetails()
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Black.copy(alpha = 0.35f), contentColor = Color.White),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Icon(Icons.Default.Info, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (appLanguage == "it") "Dettagli" else "More info", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                    // Pager dots
                    if (heroItems.size > 1) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeat(heroItems.size) { index ->
                                Box(
                                    modifier = Modifier
                                        .size(width = if (index == heroPagerState.currentPage) 20.dp else 6.dp, height = 6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (index == heroPagerState.currentPage) ForgeOrange else Color.White.copy(alpha = 0.35f))
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ForgeOrange)
                }
            }
        }

        // Horizontal Rows
        if (continueWatchingList.isNotEmpty()) {
            item {
                ContinueWatchingRow(
                    s.continue_watching,
                    continueWatchingList,
                    resumingItemId = resumingItemId,
                    onPlay = { itemCW ->
                        val mediaObj = MediaItem(
                            id = itemCW.mediaId,
                            name = itemCW.name,
                            type = itemCW.type,
                            slug = itemCW.slug,
                            posterUrl = itemCW.posterUrl,
                            year = itemCW.year
                        )
                        if (mediaObj.isMovie) {
                            viewModel.setProvider(itemCW.provider)
                            viewModel.selectMediaItem(mediaObj)
                            viewModel.playMovie(mediaObj)
                        } else {
                            val epObj = Episode(
                                id = itemCW.lastEpisodeId ?: 0,
                                number = itemCW.lastEpisodeNumber ?: 1,
                                name = itemCW.lastEpisodeName
                                    ?: if (appLanguage == "it") "Episodio" else "Episode"
                            )
                            viewModel.setProvider(itemCW.provider)
                            viewModel.selectMediaItem(mediaObj, itemCW.lastSeasonNumber ?: 1)
                            viewModel.playEpisode(mediaObj, itemCW.lastSeasonNumber ?: 1, epObj)
                        }
                    },
                    onNavigateToDetails = { itemCW ->
                        val mediaObj = MediaItem(
                            id = itemCW.mediaId,
                            name = itemCW.name,
                            type = itemCW.type,
                            slug = itemCW.slug,
                            posterUrl = itemCW.posterUrl,
                            year = itemCW.year
                        )
                        viewModel.selectMediaItem(mediaObj)
                        onNavigateToDetails()
                    }
                )
            }
        }
        item { HomeCarousel(s.recommended_for_you, recommended, viewModel, onNavigateToDetails) }
        item { HomeCarousel(s.trending_series, trendingSeries, viewModel, onNavigateToDetails) }
        item { HomeCarousel(s.trending_movies, trendingMovies, viewModel, onNavigateToDetails) }
        item { HomeCarousel(s.action_movies, actionMovies, viewModel, onNavigateToDetails) }
        item { HomeCarousel(s.comedy_movies, comedyMovies, viewModel, onNavigateToDetails) }
    }
}

@Composable
fun ContinueWatchingRow(
    title: String,
    items: List<ContinueWatchingItem>,
    resumingItemId: String? = null,
    onPlay: (ContinueWatchingItem) -> Unit,
    onNavigateToDetails: (ContinueWatchingItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = ForgeOrange,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items) { item ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier
                        .width(216.dp)
                        .height(128.dp)
                        .clickable { onNavigateToDetails(item) }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.8f)
                                        )
                                    )
                                )
                        )

                        IconButton(
                            onClick = { onPlay(item) },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(48.dp)
                                .background(ForgeOrange, CircleShape)
                        ) {
                            if (resumingItemId == item.id) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.Black)
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                item.name,
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                            if (item.lastEpisodeNumber != null) {
                                Text(
                                    "S${item.lastSeasonNumber}:E${item.lastEpisodeNumber}",
                                    color = ForgeOrange,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            if (item.lastPositionMillis != null && item.durationMillis != null && item.durationMillis > 0) {
                                LinearProgressIndicator(
                                    progress = (item.lastPositionMillis.toFloat() / item.durationMillis.toFloat()),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .padding(top = 4.dp),
                                    color = ForgeOrange,
                                    trackColor = Color.Gray
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HomeCarousel(
    title: String,
    items: List<MediaItem>,
    viewModel: MainViewModel,
    onNavigateToDetails: () -> Unit
) {
    if (items.isEmpty()) return

    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(ForgeOrange)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SoftWhite
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { it.id }) { item ->
                val progressEntry = continueWatchingList.find { it.mediaId == item.id }
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SubtleBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                    modifier = Modifier
                        .width(148.dp)
                        .height(224.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            viewModel.selectMediaItem(item)
                            onNavigateToDetails()
                        }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = item.name,
                                color = SoftWhite,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                    )
                                )
                        )

                        item.voteAverage?.let { rating ->
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .background(
                                        Color.Black.copy(alpha = 0.72f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "★ ${String.format("%.1f", rating)}",
                                    color = ForgeGold,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (progressEntry != null && progressEntry.durationMillis != null && progressEntry.durationMillis > 0) {
                            val progress =
                                progressEntry.lastPositionMillis!!.toFloat() / progressEntry.durationMillis.toFloat()
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .align(Alignment.BottomCenter),
                                color = ForgeOrange,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )

                            // Remaining time text (Feature 2)
                            val remaining =
                                progressEntry.durationMillis - (progressEntry.lastPositionMillis
                                    ?: 0L)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .background(
                                        Color.Black.copy(alpha = 0.6f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "-${formatMillis(remaining)}",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Title overlay at the bottom (Netflix-style poster card)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = if (progressEntry != null) 10.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = item.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(item.type.uppercase(), item.year?.takeIf { it.isNotBlank() }).joinToString(" · "),
                                color = SteelGrey,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingTab(
    viewModel: MainViewModel,
    onNavigateToDetails: () -> Unit,
    onInstantPlayEpisode: (String, MediaItem, Int, Episode) -> Unit,
    onInstantPlayMovie: (String, MediaItem) -> Unit
) {
    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val isBootstrapping by viewModel.isBootstrapping.collectAsStateWithLifecycle()
    val resumingItemId by viewModel.resumingItemId.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .padding(top = 42.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.streamforge_logo),
                        contentDescription = "StreamForge Logo",
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, ForgeOrange, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = s.continue_watching,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    ) { innerPadding ->
        if (isBootstrapping) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = ForgeOrange)
            }
        } else if (continueWatchingList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = SteelGrey.copy(alpha = 0.4f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = s.no_continue_watching_title,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = s.no_continue_watching_desc,
                            color = SteelGrey,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(continueWatchingList, key = { it.id }) { item ->
                    ContinueWatchingCard(
                        item = item,
                        resumingItemId = resumingItemId,
                        onPlay = {
                            val mediaObj = MediaItem(
                                id = item.mediaId,
                                name = item.name,
                                type = item.type,
                                slug = item.slug,
                                posterUrl = item.posterUrl,
                                year = item.year
                            )
                            if (mediaObj.isMovie) {
                                onInstantPlayMovie(item.provider, mediaObj)
                            } else {
                                val epObj = Episode(
                                    id = item.lastEpisodeId ?: 0,
                                    number = item.lastEpisodeNumber ?: 1,
                                    name = item.lastEpisodeName ?: "Episodio"
                                )
                                onInstantPlayEpisode(
                                    item.provider,
                                    mediaObj,
                                    item.lastSeasonNumber ?: 1,
                                    epObj
                                )
                            }
                        },
                        onDelete = {
                            viewModel.deleteContinueWatchingItem(item.id)
                        },
                        onNavigateToDetails = { itemDetail ->
                            val mediaObj = MediaItem(
                                id = itemDetail.mediaId,
                                name = itemDetail.name,
                                type = itemDetail.type,
                                slug = itemDetail.slug,
                                posterUrl = itemDetail.posterUrl,
                                year = itemDetail.year
                            )
                            viewModel.setProvider(itemDetail.provider)
                            viewModel.selectMediaItem(mediaObj)
                            onNavigateToDetails()
                        }
                    )

                }
            }
        }
    }
}

@Composable
fun FavoritesTab(
    viewModel: MainViewModel,
    onNavigateToDetails: () -> Unit
) {
    val favoritesList by viewModel.favoritesList.collectAsStateWithLifecycle()
    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val resumingItemId by viewModel.resumingItemId.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .padding(top = 42.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = s.favorites,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {



            if (favoritesList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = SteelGrey.copy(alpha = 0.4f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = s.no_favorites_title,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = s.no_favorites_desc,
                            color = SteelGrey,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(favoritesList, key = { it.id }) { item ->
                        val progressEntry = continueWatchingList.find { it.mediaId == item.mediaId }
                        FavoriteGridCard(
                            item = item,
                            progress = if (progressEntry != null && progressEntry.durationMillis != null && progressEntry.durationMillis > 0) {
                                progressEntry.lastPositionMillis!!.toFloat() / progressEntry.durationMillis.toFloat()
                            } else null,
                            onClick = {
                                val mediaObj = MediaItem(
                                    id = item.mediaId,
                                    name = item.name,
                                    type = item.type,
                                    slug = item.slug,
                                    posterUrl = item.posterUrl,
                                    year = item.year
                                )
                                viewModel.selectMediaItem(mediaObj)
                                onNavigateToDetails()
                            },
                            onRemove = {
                                val mediaObj = MediaItem(
                                    id = item.mediaId,
                                    name = item.name,
                                    type = item.type,
                                    slug = item.slug,
                                    posterUrl = item.posterUrl,
                                    year = item.year
                                )
                                viewModel.selectMediaItem(mediaObj)
                                viewModel.toggleFavorite()
                                viewModel.selectMediaItem(null)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FavoriteGridCard(
    item: FavoriteItem,
    progress: Float? = null,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("favorite_card_${item.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, SubtleBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            ) {
                if (item.posterUrl != null) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Gray.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ForgeOrange)
                    }
                }

                // Heart overlay
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .align(Alignment.TopEnd)
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = "Rimuovi dai preferiti",
                        tint = Color.Red,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Provider Tag
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ForgeOrange)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.provider.take(4).uppercase(),
                        color = Color.Black,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Progress Bar Overlay (Feature 2)
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = ForgeOrange,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )

                    // Percentage overlay for favorites
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 12.dp, end = 8.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = item.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${item.type.uppercase()} • ${item.year ?: "N/D"}",
                    color = SteelGrey,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/* ==========================================================================================
   SEARCH SCREEN
   ========================================================================================== */

@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    onNavigateToDetails: () -> Unit
) {
    val provider by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val isBootstrapping by viewModel.isBootstrapping.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val resumingItemId by viewModel.resumingItemId.collectAsStateWithLifecycle()

    val keyboardController = LocalSoftwareKeyboardController.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .padding(top = 42.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header Branding layout with custom StreamForge image logo (Feature 1)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.streamforge_logo),
                        contentDescription = "StreamForge Logo",
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .border(2.dp, ForgeOrange, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "StreamForge",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Selector for Streaming providers
                var dropdownExpanded by remember { mutableStateOf(false) }
                val allProviders = listOf(
                    "StreamingCommunity",
                    "AnimeUnity",
                    "DiscoveryPlus",
                    "Discovery",
                    "DMax",
                    "Nove",
                    "RealTime",
                    "MediasetInfinity",
                    "RaiPlay",
                    "HomeGardenTV",
                    "FoodNetwork",
                    "AnimeWorld",
                    "Crunchyroll",
                    "PrimeVideo",
                    "TubiTV",
                    "Cinezo",
                    "MostraGuarda",
                    "EuroStreaming"
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { dropdownExpanded = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DarkBackground,
                            contentColor = Color.White
                        ),
                        border = BorderStroke(1.dp, ForgeOrange),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "${s.search_provider}: ${provider.replaceFirstChar { it.uppercase() }}",
                            color = ForgeOrange,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.Default.ArrowDropDown,
                            contentDescription = "Scegli Provider",
                            tint = ForgeOrange
                        )
                    }
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .background(DarkSurface)
                            .heightIn(max = 400.dp)
                    ) {
                        allProviders.forEach { p ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        p,
                                        color = if (p.equals(
                                                provider,
                                                ignoreCase = true
                                            )
                                        ) ForgeOrange else Color.White,
                                        fontWeight = if (p.equals(
                                                provider,
                                                ignoreCase = true
                                            )
                                        ) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    viewModel.setProvider(p)
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (isBootstrapping) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = ForgeOrange)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp)
            ) {
                // Search Bar Input Section
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { viewModel.setQuery(it) },
                        placeholder = { Text(s.search_hint, color = SteelGrey) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                            .testTag("search_input"),
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search Icon",
                                tint = ForgeOrange
                            )
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setQuery("") }) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = "Clear text",
                                        tint = SteelGrey
                                    )
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForgeOrange,
                            unfocusedBorderColor = SteelGrey,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboardController?.hide()
                            viewModel.search()
                        })
                    )
                }

                // Search Button (Action Trigger)
                item {
                    Button(
                        onClick = {
                            keyboardController?.hide()
                            viewModel.search()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(bottom = 16.dp)
                            .testTag("search_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange)
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                "${s.search} su $provider",
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    }
                }

                

                // Search Feedback error display
                if (searchError != null && !isSearching) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0x33F44336)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            Text(
                                text = searchError ?: "",
                                color = Color.White,
                                modifier = Modifier.padding(16.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Search result listing
                if (!isSearching && results.isNotEmpty()) {
                    items(results) { mediaItem ->
                        val progressEntry = continueWatchingList.find { it.mediaId == mediaItem.id }
                        MediaItemSearchRow(
                            item = mediaItem,
                            progress = if (progressEntry != null && progressEntry.durationMillis != null && progressEntry.durationMillis > 0) {
                                progressEntry.lastPositionMillis!!.toFloat() / progressEntry.durationMillis.toFloat()
                            } else null,
                            onClick = {
                                viewModel.selectMediaItem(mediaItem)
                                onNavigateToDetails()
                            }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                } else if (!isSearching && results.isEmpty() && query.isBlank()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Placeholder",
                                    tint = SteelGrey.copy(alpha = 0.5f),
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Inserisci un titolo per iniziare la fucina dello streaming",
                                    color = SteelGrey,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    resumingItemId: String? = null,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    onNavigateToDetails: (ContinueWatchingItem) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, ForgeOrange.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .clickable { onNavigateToDetails(item) },
        colors = CardDefaults.cardColors(containerColor = DarkSurface)
    ) {
        Box(
            modifier = Modifier
                .height(120.dp)
                .fillMaxWidth()
        ) {
            if (item.posterUrl != null) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Gray.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ForgeOrange)
                }
            }

            // Dark gradient overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))
                        )
                    )
            )

            // Absolute overlays
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp)
                    .align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(ForgeOrange)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.provider.take(4).uppercase(),
                        color = Color.Black,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { onDelete() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Dele",
                        tint = Color.Red,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Central Play Floating Action (Feature 2 quick-play)
            IconButton(
                onClick = onPlay,
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(ForgeOrange)
            ) {
                if (resumingItemId == item.id) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.Black)
                }
            }

            // Visual Playback Progress Bar (Feature 2)
            if (item.lastPositionMillis != null && item.durationMillis != null && item.durationMillis > 0) {
                val progress = item.lastPositionMillis.toFloat() / item.durationMillis.toFloat()
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .align(Alignment.BottomStart),
                    color = ForgeOrange,
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Text(
                text = item.name,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            if (item.lastEpisodeNumber != null) {
                Text(
                    text = "S${item.lastSeasonNumber ?: 1}:E${item.lastEpisodeNumber} - ${item.lastEpisodeName}",
                    fontSize = 11.sp,
                    color = ForgeOrange,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = "Film completo",
                    fontSize = 11.sp,
                    color = SteelGrey,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.lastPositionMillis != null && item.durationMillis != null && item.durationMillis > 0) {
                val elapsed = formatMillis(item.lastPositionMillis)
                val remaining = formatMillis(item.durationMillis - item.lastPositionMillis)
                Text(
                    text = "Visto $elapsed - Mancano $remaining",
                    fontSize = 10.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

private fun formatMillis(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
fun MediaItemSearchRow(
    item: MediaItem,
    progress: Float? = null,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("media_row_${item.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(8.dp)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .height(115.dp)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                if (item.posterUrl != null) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Gray.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ForgeOrange)
                    }
                }

                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = ForgeOrange,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterVertically)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (progress != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            color = ForgeOrange,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(ForgeOrange.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.type.uppercase(),
                            color = ForgeOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }

                    if (!item.year.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = item.year,
                            color = SteelGrey,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = item.providerLanguage.uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = ForgeGold,
                        fontSize = 11.sp
                    )
                }
            }

            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Details Arrow",
                tint = ForgeOrange,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(end = 8.dp)
            )
        }
    }
}


/* ==========================================================================================
   DETAIL SCREEN
   ========================================================================================== */

@Composable
fun DetailScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val currentContext = androidx.compose.ui.platform.LocalContext.current
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val providerName by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val selectedItem by viewModel.selectedMediaItem.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val selectedSeason by viewModel.selectedSeasonNumber.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingDetails.collectAsStateWithLifecycle()
    val detailsError by viewModel.detailsError.collectAsStateWithLifecycle()
    val continueWatchingList by viewModel.continueWatchingList.collectAsStateWithLifecycle()
    val episodeProgressList by viewModel.episodeProgressList.collectAsStateWithLifecycle()

    val isExtracting by viewModel.isExtractingStream.collectAsStateWithLifecycle()
    val streamError by viewModel.streamError.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentMediaFavorite.collectAsStateWithLifecycle()
    val lastWatched by viewModel.lastWatchedEpisodeForSelected.collectAsStateWithLifecycle()

    val item = selectedItem ?: return

    Scaffold(
        containerColor = DarkBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = s.details_title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = s.back,
                            tint = ForgeOrange
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleFavorite() }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Preferiti",
                            tint = if (isFavorite) Color.Red else Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkSurface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp)
        ) {
            // Header Image and Info
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                ) {
                    if (item.posterUrl != null) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(130.dp)
                                .height(190.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, ForgeOrange, RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .width(130.dp)
                                .height(190.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Gray.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = ForgeOrange,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        modifier = Modifier.height(190.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = item.name,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ForgeOrange)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = item.type.uppercase(),
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Column {
                            if (!item.year.isNullOrBlank()) {
                                Text(
                                    text = "${s.details_year}: ${item.year}",
                                    color = SteelGrey,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Text(
                                text = "${s.search_provider}: $providerName",
                                color = SteelGrey,
                                fontSize = 13.sp
                            )

                        }
                    }
                }
            }

            // Status message during link processing
            if (isExtracting) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = ForgeOrange,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(s.details_extracting, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }

            // Stream extraction error
            if (streamError != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0x44F44336)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Text(
                            text = streamError ?: "",
                            color = Color.White,
                            modifier = Modifier.padding(16.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Play Film Mode
            if (item.isMovie) {
                item {
                    Button(
                        onClick = { viewModel.playMovie(item) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("play_movie_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange),
                        enabled = !isExtracting
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.Black
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            s.details_play_movie,
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { viewModel.copySingleStream(item, null, null, currentContext) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ForgeOrange),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ForgeOrange),
                        enabled = !isExtracting
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = s.details_copy_link,
                            tint = ForgeOrange
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "⎘ ${s.details_copy_link.uppercase()} M3U8",
                            color = ForgeOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                // If there's an active last watched episode/season, show a stylized Resume button at the top!
                if (lastWatched != null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = ForgeOrange.copy(alpha = 0.15f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .border(
                                    1.dp,
                                    ForgeOrange.copy(alpha = 0.4f),
                                    RoundedCornerShape(12.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = s.continue_watching,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = ForgeOrange
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${s.details_season_label} ${lastWatched?.lastSeasonNumber} • ${if (appLanguage == "it") "Episodio" else "Episode"} ${lastWatched?.lastEpisodeNumber}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    if (!lastWatched?.lastEpisodeName.isNullOrBlank()) {
                                        Text(
                                            text = lastWatched?.lastEpisodeName ?: "",
                                            color = SteelGrey,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        val epObj = Episode(
                                            id = lastWatched?.lastEpisodeId ?: 0,
                                            number = lastWatched?.lastEpisodeNumber ?: 1,
                                            name = lastWatched?.lastEpisodeName
                                                ?: if (appLanguage == "it") "Episodio" else "Episode"
                                        )
                                        viewModel.playEpisode(
                                            item,
                                            lastWatched?.lastSeasonNumber ?: 1,
                                            epObj
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange),
                                    enabled = !isExtracting,
                                    modifier = Modifier.padding(start = 12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.Black
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        s.details_resume,
                                        color = Color.Black,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Series Seasons and Episodes
                item {
                    Divider(
                        color = SteelGrey.copy(alpha = 0.3f),
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }

                if (isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ForgeOrange)
                        }
                    }
                } else if (detailsError != null) {
                    item {
                        Text(
                            text = detailsError ?: "",
                            color = Color.Red,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    // Seasons dropdown
                    if (seasons.isNotEmpty()) {
                        item {
                            Text(
                                text = s.details_seasons_select,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            var expanded by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    Button(
                                        onClick = { expanded = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = DarkSurface)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${s.details_season_label} ${selectedSeason ?: 1}",
                                                color = Color.White
                                            )
                                            Icon(
                                                Icons.Default.ArrowDropDown,
                                                contentDescription = null,
                                                tint = ForgeOrange
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = expanded,
                                        onDismissRequest = { expanded = false },
                                        modifier = Modifier
                                            .fillMaxWidth(0.9f)
                                            .background(DarkSurface)
                                    ) {
                                        seasons.forEach { season ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "${s.details_season_label} ${season.number}",
                                                        color = Color.White
                                                    )
                                                },
                                                onClick = {
                                                    expanded = false
                                                    viewModel.selectSeason(season.number)
                                                }
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    onClick = {
                                        viewModel.copySeasonStreams(
                                            item,
                                            selectedSeason ?: 1,
                                            episodes,
                                            currentContext
                                        )
                                    },
                                    enabled = !isExtracting,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(DarkSurface)
                                ) {
                                    Icon(
                                        Icons.Default.Share,
                                        contentDescription = "Copia Stagione",
                                        tint = ForgeOrange
                                    )
                                }
                            }
                        }
                    }

                    // Episode count / header
                    item {
                        Text(
                            text = "Lista Episodi (${episodes.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = ForgeOrange,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }

                    // Load episode rows onto lazy column
                    if (episodes.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Nessun episodio caricato.", color = SteelGrey)
                            }
                        }
                    } else {
                        items(episodes) { episode ->
                            val savedProgress = episodeProgressList.find {
                                it.provider == providerName && it.mediaId == item.id &&
                                    it.seasonNumber == (selectedSeason ?: 1) &&
                                    (it.episodeId == episode.id || it.episodeNumber == episode.number)
                            }
                            val legacyProgress = continueWatchingList.find {
                                it.mediaId == item.id && it.lastEpisodeId == episode.id &&
                                    (it.lastSeasonNumber == null || it.lastSeasonNumber == (selectedSeason ?: 1))
                            }
                            val progressValue = when {
                                savedProgress != null && savedProgress.durationMillis > 0L -> savedProgress.fraction
                                legacyProgress != null && legacyProgress.durationMillis != null && legacyProgress.durationMillis > 0 ->
                                    legacyProgress.lastPositionMillis!!.toFloat() / legacyProgress.durationMillis.toFloat()
                                else -> null
                            }
                            val progressCompleted = savedProgress?.isCompleted == true ||
                                (legacyProgress != null && legacyProgress.durationMillis != null && legacyProgress.durationMillis > 0 &&
                                    progressValue != null && progressValue >= 0.95f)
                            EpisodeRow(
                                episode = episode,
                                progress = progressValue,
                                completed = progressCompleted,
                                onClick = {
                                    viewModel.playEpisode(item, selectedSeason ?: 1, episode)
                                },
                                onCopyClick = {
                                    viewModel.copySingleStream(
                                        item,
                                        selectedSeason ?: 1,
                                        episode,
                                        currentContext
                                    )
                                },
                                enabled = !isExtracting
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EpisodeRow(
    episode: Episode,
    progress: Float? = null,
    completed: Boolean = false,
    onClick: () -> Unit,
    onCopyClick: () -> Unit = {},
    enabled: Boolean
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .testTag("episode_row_${episode.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .padding(12.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ForgeOrange.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = episode.number.toString(),
                            color = ForgeOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.align(Alignment.CenterVertically)) {
                        Text(
                            text = episode.name,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (completed) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Visto",
                            tint = ForgeOrange,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (progress != null) {
                        Text(
                            text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                            color = ForgeOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                    IconButton(onClick = onCopyClick) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copia",
                            tint = SteelGrey,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = ForgeOrange,
                    trackColor = Color.Transparent
                )
            }
        }
    }
}


/* ==========================================================================================
   FULLSCREEN PLAYER SCREEN
   ========================================================================================== */

@androidx.media3.common.util.UnstableApi
@Composable
fun PlayerScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val provider by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val streamUrl by viewModel.activeStreamUrl.collectAsStateWithLifecycle()
    val hasNextEpisode by viewModel.hasNextEpisode.collectAsStateWithLifecycle()
    val resumePosition by viewModel.playbackResumePosition.collectAsStateWithLifecycle()
    val currentEpisode by viewModel.currentPlayingEpisode.collectAsStateWithLifecycle()
    val currentSeason by viewModel.currentPlayingSeason.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val selectedSeasonNumber by viewModel.selectedSeasonNumber.collectAsStateWithLifecycle()
    val playerRecommendations by viewModel.playerRecommendations.collectAsStateWithLifecycle()
    val episodeProgressList by viewModel.episodeProgressList.collectAsStateWithLifecycle()

    val currentStreamUrl = streamUrl ?: ""
    var isControllerVisible by remember { mutableStateOf(true) }
    var showPlayerSheet by remember { mutableStateOf(false) }
    var showSubtitlesMenu by remember { mutableStateOf(false) }
    var showAudioLanguageMenu by remember { mutableStateOf(false) }
    var showMirrorOptions by remember { mutableStateOf(false) }
    var showExtraControls by remember { mutableStateOf(false) }
    // Stato per la funzione zoom/riempi (limita bordi neri)
    var isZoomed by remember { mutableStateOf(false) }
    var castReloadKey by remember { mutableStateOf(0) }
    val castConnected by com.example.cast.CastManager.connected.collectAsStateWithLifecycle()
    val castSessionId by com.example.cast.CastManager.sessionId.collectAsStateWithLifecycle()
    val dlnaActive by com.example.cast.CastManager.dlnaActive.collectAsStateWithLifecycle()
    val tvPlaybackActive = castConnected || dlnaActive
    var lastDlnaUrl by remember { mutableStateOf<String?>(null) }
    val castNotReadyText = s.player_cast_not_ready
    val shareLinkLabel = s.player_share_link

    val appLang by viewModel.appLanguage.collectAsStateWithLifecycle()
    val subLang by viewModel.subtitleLanguage.collectAsStateWithLifecycle()
    val activeItem by viewModel.selectedMediaItem.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentMediaFavorite.collectAsStateWithLifecycle()
    val audioLang = activeItem?.providerLanguage ?: "it"
    // Il cambio lingua audio (it/en) è disponibile solo dove il provider espone versioni
    // separate del contenuto per lingua (attualmente StreamingCommunity).
    val supportsAudioLanguageSwitch = provider == "StreamingCommunity"

    val subtitleOptions = listOf("off" to "Disattivati") + listOf(
        "it" to "Italiano",
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "pt" to "Português",
        "ru" to "Русский",
        "ja" to "日本語",
        "ko" to "한국어",
        "zh" to "中文"
    )
    val audioLanguageOptions = if (appLang == "it") {
        listOf("it" to "Italiano", "en" to "Inglese")
    } else {
        listOf("it" to "Italian", "en" to "English")
    }

    // Set and release landscape orientation, hide/restore system bars, and keep screen on
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val originalOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        val window = activity?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        var controller: WindowInsetsControllerCompat? = null
        if (window != null) {
            controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation =
                originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Inizializza ExoPlayer e definisce gli header HTTP richiesti dai vari provider di streaming
    // I referrer sono necessari, altrimenti i CDN rifiutano la connessione (es. vixcloud per StreamingCommunity)
    val exoPlayer = remember(provider) {
        // Imposta il referrer corretto in base al provider attualmente in uso
        val customReferer = if (provider.lowercase().contains("community")) {
            "https://vixcloud.co/"
        } else {
            "https://www.animeunity.so/"
        }

        // Fabbrica di sorgenti HTTP che inietta User-Agent standard e Referer nel player
        val httpDataSourceFactory = DefaultHttpDataSource.Factory().apply {
            setDefaultRequestProperties(
                mapOf(
                    "User-Agent" to com.example.data.network.HttpClient.USER_AGENT,
                    "Referer" to customReferer
                )
            )
        }

        // Selettore traccia di default: permette ad ExoPlayer di popolare automaticamente il menu
        // con la scelta di lingua audio, sottotitoli e risoluzione video se presenti nel flusso.
        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context)
        trackSelector.parameters = trackSelector.buildUponParameters()
            .setPreferredAudioLanguage(appLang)
            .setPreferredTextLanguage(subLang)
            .build()

        // Costruisce l'istanza finale di ExoPlayer
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .setTrackSelector(trackSelector)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            .build()
    }

    // Listener per gestire errori di rete e mantenere la posizione
    val playerListener = remember {
        object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Se c'è un errore di rete (es. cambio wifi/dati), salviamo la posizione e proviamo a ripreparare
                val currentPos = exoPlayer.currentPosition
                if (currentPos > 0) {
                    viewModel.updatePlaybackPosition(currentPos, exoPlayer.duration)
                }
                exoPlayer.prepare()
                exoPlayer.seekTo(currentPos)
                exoPlayer.play()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // A fine riproduzione salva la durata piena: barra completa e stato "visto".
                if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                    val duration = runCatching { exoPlayer.duration }.getOrDefault(0L)
                    if (duration > 0L) {
                        viewModel.updatePlaybackPosition(duration, duration)
                    }
                }
            }
        }
    }

    DisposableEffect(exoPlayer) {
        exoPlayer.addListener(playerListener)
        onDispose {
            exoPlayer.removeListener(playerListener)
        }
    }

    // Applica le modifiche ai sottotitoli istantaneamente quando cambia la lingua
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

    // Handle stream URL changes dynamically on the same ExoPlayer instance
    LaunchedEffect(currentStreamUrl) {
        if (currentStreamUrl.isNotEmpty()) {
            val mediaItemUri = Uri.parse(currentStreamUrl)
            val isHls = currentStreamUrl.contains(".m3u8") || currentStreamUrl.contains("vixcloud")
            val mediaItem = if (isHls) {
                MediaItem3.Builder()
                    .setUri(mediaItemUri)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
            } else {
                MediaItem3.fromUri(mediaItemUri)
            }
            exoPlayer.setMediaItem(mediaItem)
            if (resumePosition > 0) {
                exoPlayer.seekTo(resumePosition)
            } else {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.stop()
        }
    }

    // Progress updates periodically (every 5 seconds)
    LaunchedEffect(exoPlayer) {
        while (true) {
            kotlinx.coroutines.delay(5000)
            try {
                if (exoPlayer.isPlaying) {
                    val currentPos = exoPlayer.currentPosition
                    val duration = exoPlayer.duration
                    if (currentPos > 0 && duration > 0) {
                        viewModel.updatePlaybackPosition(currentPos, duration)
                    }
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                val currentPos = exoPlayer.currentPosition
                val duration = exoPlayer.duration
                if (currentPos > 0 && duration > 0) {
                    viewModel.updatePlaybackPosition(currentPos, duration)
                }
            } catch (e: Exception) {
                // Ignore
            }
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                // Ferma (mette in pausa) la riproduzione video se lo schermo si blocca o si cambia app.
                // Al ritorno nell'app, il video rimarrà in pausa e sarà possibile farlo ripartire manualmente premendo play.
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Pausa il player locale quando la riproduzione parte sulla TV.
    LaunchedEffect(tvPlaybackActive) {
        if (tvPlaybackActive) {
            runCatching { exoPlayer.pause() }
        }
    }

    // Invia (o aggiorna) il flusso corrente alla TV quando una sessione Cast è attiva.
    val castTitle = activeItem?.name.orEmpty()
    val castSubtitle = currentEpisode?.let { ep ->
        "S${currentSeason ?: 1}:E${ep.number} - ${ep.name}"
    }
    LaunchedEffect(castConnected, castSessionId, currentStreamUrl, provider, castReloadKey) {
        if (castConnected && castSessionId != null && currentStreamUrl.isNotBlank()) {
            val livePosition = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
            val castPosition = if (livePosition > 0L) livePosition else resumePosition
            com.example.cast.CastManager.load(
                streamUrl = currentStreamUrl,
                provider = provider,
                title = castTitle.ifBlank { "StreamForge" },
                subtitle = castSubtitle,
                positionMs = castPosition
            )
        }
    }

    // Se cambia episodio mentre la TV riproduce via DLNA, invia il nuovo flusso.
    LaunchedEffect(dlnaActive, currentStreamUrl) {
        if (dlnaActive) {
            if (lastDlnaUrl == null) {
                lastDlnaUrl = currentStreamUrl
            } else if (currentStreamUrl.isNotBlank() && lastDlnaUrl != currentStreamUrl) {
                lastDlnaUrl = currentStreamUrl
                val livePosition = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                val castPosition = if (livePosition > 0L) livePosition else resumePosition
                com.example.cast.CastManager.updateDlna(
                    com.example.cast.CastRequest(
                        streamUrl = currentStreamUrl,
                        provider = provider,
                        title = castTitle.ifBlank { "StreamForge" },
                        subtitle = castSubtitle,
                        positionMs = castPosition
                    )
                )
            }
        } else {
            lastDlnaUrl = null
        }
    }

    // Completely blank backdrop for cinema vibes, overlaying ExoPlayer
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player_screen_root")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
                        isControllerVisible = (visibility == android.view.View.VISIBLE)
                    })
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                if (playerView.player != exoPlayer) {
                    playerView.player = exoPlayer
                }
                // Applica lo zoom (taglia i bordi neri) oppure adatta normalmente
                playerView.resizeMode =
                    if (isZoomed) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
            modifier = Modifier.fillMaxSize()
        )

        // Custom hovering Back Arrow button overlaying top left (hides when controls hide)
        AnimatedVisibility(
            visible = isControllerVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        try {
                            val currentPos = exoPlayer.currentPosition
                            val duration = exoPlayer.duration
                            if (currentPos > 0 && duration > 0) {
                                viewModel.updatePlaybackPosition(currentPos, duration)
                            }
                        } catch (e: Exception) {
                        }
                        onBack()
                    },
                    modifier = Modifier
                        .padding(top = 16.dp, start = 16.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = s.player_close,
                        tint = Color.White
                    )
                }

                activeItem?.let { item ->
                    Column(modifier = Modifier.padding(top = 16.dp, start = 12.dp)) {
                        Text(
                            text = item.name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .background(
                                    Color.Black.copy(alpha = 0.3f),
                                    RoundedCornerShape(4.dp)
                                )
                                .padding(horizontal = 4.dp)
                        )
                        currentEpisode?.let { ep ->
                            Text(
                                text = "S${currentSeason ?: 1}:E${ep.number} - ${ep.name}",
                                color = ForgeOrange,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .background(
                                        Color.Black.copy(alpha = 0.3f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Custom Next Episode and Cast buttons overlaying top right (hides when controls hide)
        AnimatedVisibility(
            visible = isControllerVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 16.dp, end = 16.dp)
            ) {
                // Tendina player: episodi per le serie, film consigliati per i film
                IconButton(
                    onClick = { showPlayerSheet = true },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = Icons.Default.PlaylistPlay,
                        contentDescription = if (activeItem?.isMovie == true) s.recommended_for_you else s.details_episodes,
                        tint = Color.White
                    )
                }

                // Pulsante "Menu" principale che attiva gli altri
                IconButton(
                    onClick = { showExtraControls = !showExtraControls },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (showExtraControls) ForgeOrange else Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = if (showExtraControls) Icons.Rounded.ArrowCircleRight else Icons.Rounded.ArrowCircleLeft,
                        contentDescription = s.player_options,
                        tint = if (showExtraControls) Color.Black else Color.White
                    )
                }

                // Gruppo di pulsanti animati
                AnimatedVisibility(
                    visible = showExtraControls,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Unico pulsante mirroring: apre il menu con tutte le funzioni (Cast, TV indipendente, link, mirroring)
                        Box {
                            IconButton(
                                onClick = { showMirrorOptions = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (tvPlaybackActive) ForgeOrange else Color.Black.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cast,
                                    contentDescription = s.player_cast_tv,
                                    tint = if (tvPlaybackActive) Color.Black else Color.White
                                )
                            }
                            androidx.compose.material3.DropdownMenu(
                                expanded = showMirrorOptions,
                                onDismissRequest = { showMirrorOptions = false },
                                modifier = Modifier.background(Color(0xFF2C2C2C))
                            ) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(s.player_cast_tv, color = Color.White) },
                                    onClick = {
                                        showMirrorOptions = false
                                        if (currentStreamUrl.isBlank()) {
                                            android.widget.Toast.makeText(context, castNotReadyText, android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            val activity = context as? Activity
                                            if (activity != null) {
                                                castReloadKey++
                                                val livePosition = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                                                val castPosition = if (livePosition > 0L) livePosition else resumePosition
                                                com.example.cast.CastManager.showDeviceChooser(
                                                    activity,
                                                    com.example.cast.CastRequest(
                                                        streamUrl = currentStreamUrl,
                                                        provider = provider,
                                                        title = castTitle.ifBlank { "StreamForge" },
                                                        subtitle = castSubtitle,
                                                        positionMs = castPosition
                                                    )
                                                )
                                            } else {
                                                android.widget.Toast.makeText(context, castNotReadyText, android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(s.player_cast_direct_tv, color = Color.White) },
                                    onClick = {
                                        showMirrorOptions = false
                                        if (currentStreamUrl.isBlank()) {
                                            android.widget.Toast.makeText(context, castNotReadyText, android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            val activity = context as? Activity
                                            if (activity != null) {
                                                castReloadKey++
                                                val livePosition = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                                                val castPosition = if (livePosition > 0L) livePosition else resumePosition
                                                com.example.cast.CastManager.showDeviceChooser(
                                                    activity,
                                                    com.example.cast.CastRequest(
                                                        streamUrl = currentStreamUrl,
                                                        provider = provider,
                                                        title = castTitle.ifBlank { "StreamForge" },
                                                        subtitle = castSubtitle,
                                                        positionMs = castPosition
                                                    ),
                                                    direct = true
                                                )
                                            } else {
                                                android.widget.Toast.makeText(context, castNotReadyText, android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(s.player_share_link, color = Color.White) },
                                    onClick = {
                                        showMirrorOptions = false
                                        if (currentStreamUrl.isBlank()) {
                                            android.widget.Toast.makeText(context, castNotReadyText, android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(android.content.Intent.EXTRA_SUBJECT, castTitle.ifBlank { "StreamForge" })
                                                putExtra(android.content.Intent.EXTRA_TEXT, currentStreamUrl)
                                            }
                                            context.startActivity(
                                                android.content.Intent.createChooser(shareIntent, shareLinkLabel)
                                            )
                                        }
                                    }
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(s.player_mirror_screen, color = Color.White) },
                                    onClick = {
                                        showMirrorOptions = false
                                        runCatching {
                                            context.startActivity(android.content.Intent("android.settings.CAST_SETTINGS"))
                                        }
                                    }
                                )
                            }
                        }

                        // Pulsante Preferiti
                        IconButton(
                            onClick = { viewModel.toggleFavorite() },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Preferiti",
                                tint = if (isFavorite) Color.Red else Color.White
                            )
                        }

                        // Pulsante Zoom
                        IconButton(
                            onClick = { isZoomed = !isZoomed },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = if (isZoomed) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = "Zoom",
                                tint = Color.White
                            )
                        }

                        // Lingua Audio
                        if (supportsAudioLanguageSwitch) {
                            Box {
                                IconButton(
                                    onClick = { showAudioLanguageMenu = true },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.5f))
                                ) {
                                    Icon(Icons.Default.Language, null, tint = Color.White)
                                }
                                // DropdownMenu audio rimane lo stesso...
                                androidx.compose.material3.DropdownMenu(
                                    expanded = showAudioLanguageMenu,
                                    onDismissRequest = { showAudioLanguageMenu = false },
                                    modifier = Modifier.background(Color(0xFF2C2C2C))
                                ) {
                                    audioLanguageOptions.forEach { (code, name) ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(name, color = Color.White)
                                                    if (audioLang == code) {
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = "Selezionato",
                                                            tint = ForgeOrange,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                showAudioLanguageMenu = false
                                                if (audioLang != code) {
                                                    viewModel.switchPlaybackLanguage(
                                                        code,
                                                        exoPlayer.currentPosition
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Sottotitoli
                        Box {
                            IconButton(
                                onClick = { showSubtitlesMenu = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Default.Subtitles, null, tint = Color.White)
                            }
                            // DropdownMenu sottotitoli rimane lo stesso...
                            androidx.compose.material3.DropdownMenu(
                                expanded = showSubtitlesMenu,
                                onDismissRequest = { showSubtitlesMenu = false },
                                modifier = Modifier.background(Color(0xFF2C2C2C))
                            ) {
                                subtitleOptions.forEach { (code, name) ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(name, color = Color.White) },
                                        onClick = {
                                            viewModel.setSubtitleLanguage(code)
                                            showSubtitlesMenu = false
                                        }
                                    )
                                }
                            }
                        }

                    }
                }

                // Prossimo Episodio
                if (hasNextEpisode) {
                    Button(
                        onClick = { viewModel.playNextEpisode() },
                        colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(44.dp)
                            .width(130.dp)
                    ) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            s.player_next,
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Icon(Icons.Default.ArrowForward, null, tint = Color.Black)
                    }
                }
            }
        }

        // Pull-up sheet: episodes for series, personalized movie recommendations for films
        if (showPlayerSheet) {
            val sheetItem = activeItem
            ModalBottomSheet(
                onDismissRequest = { showPlayerSheet = false },
                containerColor = DarkSurface,
                contentColor = SoftWhite,
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 6.dp)
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(SteelGrey.copy(alpha = 0.5f))
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (sheetItem?.isMovie == true) s.recommended_for_you else s.details_episodes,
                                color = SoftWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp
                            )
                            sheetItem?.let {
                                Text(it.name, color = SteelGrey, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (sheetItem?.isMovie != true && seasons.size > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                seasons.forEach { season ->
                                    val active = season.number == (selectedSeasonNumber ?: currentSeason ?: seasons.first().number)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (active) ForgeOrange else DarkSurfaceVariant)
                                            .clickable { viewModel.selectSeason(season.number) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "S${season.number}",
                                            color = if (active) Color.Black else SoftWhite,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (sheetItem?.isMovie == true) {
                        if (playerRecommendations.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(170.dp),
                                contentAlignment = Alignment.Center
                            ) { CircularProgressIndicator(color = ForgeOrange) }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(playerRecommendations, key = { it.id }) { rec ->
                                    Column(
                                        modifier = Modifier
                                            .width(116.dp)
                                            .clickable {
                                                showPlayerSheet = false
                                                viewModel.playRecommendedMovie(rec)
                                            },
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(116.dp)
                                                .height(174.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(DarkSurfaceVariant)
                                        ) {
                                            AsyncImage(
                                                model = rec.posterUrl,
                                                contentDescription = rec.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            rec.voteAverage?.let { rating ->
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                                ) {
                                                    Text("★ ${String.format("%.1f", rating)}", color = ForgeGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        Text(
                                            rec.name,
                                            color = SoftWhite,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (episodes.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (appLang == "it") "Nessun episodio caricato" else "No episodes loaded",
                                    color = SteelGrey
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(episodes, key = { it.id }) { ep ->
                                    val isCurrent = currentEpisode?.id == ep.id || currentEpisode?.number == ep.number
                                    val sheetSeason = selectedSeasonNumber ?: currentSeason ?: 1
                                    val epProgress = episodeProgressList.find {
                                        it.provider == provider && it.mediaId == sheetItem?.id &&
                                            it.seasonNumber == sheetSeason &&
                                            (it.episodeId == ep.id || it.episodeNumber == ep.number)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isCurrent) ForgeOrange.copy(alpha = 0.14f) else DarkSurfaceVariant)
                                            .border(1.dp, if (isCurrent) ForgeOrange.copy(alpha = 0.5f) else SubtleBorder, RoundedCornerShape(12.dp))
                                            .clickable {
                                                showPlayerSheet = false
                                                sheetItem?.let { viewModel.playEpisode(it, sheetSeason, ep) }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (isCurrent) ForgeOrange else DarkSurface),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                ep.number.toString(),
                                                color = if (isCurrent) Color.Black else SoftWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                ep.name,
                                                color = SoftWhite,
                                                fontSize = 14.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (epProgress != null && epProgress.durationMillis > 0L && epProgress.positionMillis > 0L) {
                                                Spacer(Modifier.height(4.dp))
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    LinearProgressIndicator(
                                                        progress = { epProgress.fraction },
                                                        modifier = Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(99.dp)),
                                                        color = ForgeOrange,
                                                        trackColor = Color.White.copy(alpha = 0.15f)
                                                    )
                                                    Text(
                                                        "${(epProgress.fraction * 100).toInt()}%",
                                                        color = ForgeOrange,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    if (epProgress.isCompleted) {
                                                        Icon(
                                                            Icons.Default.CheckCircle,
                                                            contentDescription = "Visto",
                                                            tint = ForgeOrange,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (epProgress?.isCompleted == true) {
                                            Icon(Icons.Default.CheckCircle, null, tint = ForgeOrange, modifier = Modifier.size(16.dp))
                                        }
                                        Icon(Icons.Default.PlayArrow, null, tint = if (isCurrent) ForgeOrange else SteelGrey)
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
   ONBOARDING / TUTORIAL SCREEN
   ========================================================================================== */

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val pages = listOf(
        OnboardingPage(
            s.onboarding_welcome_title,
            s.onboarding_welcome_desc,
            Icons.Default.PlayCircle,
            ForgeOrange
        ),
        OnboardingPage(
            s.onboarding_search_title,
            s.onboarding_search_desc,
            Icons.Default.Search,
            ForgeGold
        ),
        OnboardingPage(
            s.onboarding_fav_title,
            s.onboarding_fav_desc,
            Icons.Default.Favorite,
            Color.Red
        )
    )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = DarkBackgroundTr
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { pageIndex ->
                val page = pages[pageIndex]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        modifier = Modifier.size(120.dp),
                        tint = page.color
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        text = page.title,
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = page.description,
                        color = ForgeOrange,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Pager Indicators and Button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.padding(bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(pages.size) { iteration ->
                        val color =
                            if (pagerState.currentPage == iteration) ForgeOrange else SteelGrey.copy(
                                alpha = 0.5f
                            )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (pagerState.currentPage == pages.size - 1) {
                            onFinished()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = if (pagerState.currentPage == pages.size - 1) s.onboarding_start else s.onboarding_next,
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            }
        }
    }
}


data class OnboardingPage(
    val title: String,
    val description: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: Color
)
