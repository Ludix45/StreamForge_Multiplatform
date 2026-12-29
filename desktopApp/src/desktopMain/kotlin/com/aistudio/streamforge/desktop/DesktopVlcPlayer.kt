package com.aistudio.streamforge.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.data.model.Season
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.State
import uk.co.caprica.vlcj.player.base.TrackDescription
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Pixmap
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Modern embedded desktop player: LibVLC decodes in-process (bundled per platform)
 * and renders frames through a callback surface directly into Compose. The whole
 * overlay/sheet UI is Compose, matching the Android player's structure and controls.
 */
@Composable
fun DesktopVlcPlayer(
    url: String,
    title: String,
    headers: Map<String, String>,
    resumeAtMillis: Long,
    onProgress: (Long, Long) -> Unit,
    onUnavailable: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    hasNext: Boolean,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onCopyLink: (() -> Unit)? = null,
    providerLanguage: String? = null,
    onSwitchProviderLanguage: ((String, Long) -> Unit)? = null,
    strings: DesktopStrings = DesktopItalianStrings,
    episodes: List<Episode> = emptyList(),
    seasons: List<Season> = emptyList(),
    episodeProgress: Map<Long, EpisodeProgressInfo> = emptyMap(),
    selectedSeasonNumber: Int? = null,
    recommendations: List<MediaItem> = emptyList(),
    isMovie: Boolean = false,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    isRecommendationsLoading: Boolean = false,
    onSelectSeason: (Int) -> Unit = {},
    onPlayEpisode: (Episode) -> Unit = {},
    onOpenRecommendation: (MediaItem) -> Unit = {}
) {
    val latestProgress by rememberUpdatedState(onProgress)
    val latestUnavailable by rememberUpdatedState(onUnavailable)
    val latestBack by rememberUpdatedState(onBack)
    val latestNext by rememberUpdatedState(onNext)
    val latestToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val latestCopyLink by rememberUpdatedState(onCopyLink)
    val latestSwitchLang by rememberUpdatedState(onSwitchProviderLanguage)
    val latestOpenRecommendation by rememberUpdatedState(onOpenRecommendation)
    val controller = remember { DesktopVlcController() }
    var showControls by remember { mutableStateOf(true) }
    var showExtraControls by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableStateOf(0) }

    SideEffect {
        controller.onProgress = { pos, dur -> latestProgress(pos, dur) }
        controller.onError = { message -> latestUnavailable(message) }
        controller.onMouseMoved = {
            if (!showControls) showControls = true
            interactionTick++
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    var videoFrame by remember { mutableStateOf<VideoBitmap?>(null) }
    var frameTick by remember { mutableStateOf(0L) }

    LaunchedEffect(controller, url, headers, resumeAtMillis) {
        videoFrame = null
        frameTick = 0L
        withContext(Dispatchers.IO) {
            controller.openPlayer(url, headers, resumeAtMillis)
        }
    }
    LaunchedEffect(controller) {
        var lastSeq = -1L
        while (isActive) {
            withFrameNanos { }
            val seq = controller.loadLatestFrame(lastSeq) { bytes, w, h, len ->
                var target = videoFrame
                if (target == null || target.width != w || target.height != h) {
                    target = VideoBitmap().also { it.ensure(w, h) }
                    videoFrame = target
                }
                target.write(bytes, len)
            }
            if (seq != null) {
                lastSeq = seq
                frameTick = seq
            }
        }
    }

    data class UiState(
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val isPlaying: Boolean = false,
        val isBuffering: Boolean = true,
        val isEnded: Boolean = false,
        val isMuted: Boolean = false,
        val volume: Int = 100,
        val audioTracks: List<TrackDescription> = emptyList(),
        val subtitleTracks: List<TrackDescription> = emptyList(),
        val error: String? = null
    )
    var ui by remember { mutableStateOf(UiState()) }
    LaunchedEffect(controller) {
        while (isActive) {
            controller.refreshState()
            ui = UiState(
                positionMs = controller.positionMs,
                durationMs = controller.durationMs,
                isPlaying = controller.isPlaying,
                isBuffering = controller.isBuffering,
                isEnded = controller.isEnded,
                isMuted = controller.isMuted,
                volume = controller.volume,
                audioTracks = controller.audioTracks,
                subtitleTracks = controller.subtitleTracks,
                error = controller.errorMessage
            )
            delay(220)
        }
    }

    var isZoomed by remember { mutableStateOf(false) }
    var openMenu by remember { mutableStateOf<String?>(null) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var lastMouseMove by remember { mutableStateOf(0L) }
    val focusRequester = remember { FocusRequester() }
    val currentSheetSeason = selectedSeasonNumber ?: seasons.firstOrNull()?.number ?: 1

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(showControls, interactionTick, ui.isPlaying, showSheet, openMenu) {
        if (showControls && ui.isPlaying && !showSheet && openMenu == null) {
            delay(4500)
            showControls = false
            showExtraControls = false
        }
    }

    fun togglePlayPause() {
        if (ui.isPlaying) controller.pause() else controller.play()
        showControls = true
        interactionTick++
    }

    fun seekBy(deltaMs: Long) {
        val target = (controller.positionMs + deltaMs).coerceAtLeast(0L).let {
            if (controller.durationMs > 0L) it.coerceAtMost(controller.durationMs) else it
        }
        controller.seekTo(target)
        showControls = true
        interactionTick++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                showControls = true
                interactionTick++
                when (event.key) {
                    Key.Spacebar -> { togglePlayPause(); true }
                    Key.DirectionLeft -> { seekBy(-10_000L); true }
                    Key.DirectionRight -> { seekBy(10_000L); true }
                    Key.DirectionUp -> { controller.changeVolume((controller.volume + 5).coerceAtMost(100)); true }
                    Key.DirectionDown -> { controller.changeVolume((controller.volume - 5).coerceAtLeast(0)); true }
                    Key.M -> { controller.toggleMute(); true }
                    Key.Z -> { isZoomed = !isZoomed; true }
                    Key.F -> { latestToggleFullscreen(); true }
                    Key.Escape -> {
                        if (showSheet) showSheet = false
                        else if (isFullscreen) latestToggleFullscreen()
                        else latestBack()
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move) {
                            val now = System.currentTimeMillis()
                            if (now - lastMouseMove > 250L) {
                                lastMouseMove = now
                                controller.onMouseMoved?.invoke()
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    showControls = !showControls
                    if (!showControls) showExtraControls = false
                    interactionTick++
                }
        ) {
            // Reading frameTick inside the draw scope invalidates the canvas whenever a new
            // video frame has been copied into the reused Skia bitmap.
            val tick = frameTick
            val bitmap = videoFrame?.imageBitmap
            if (tick > 0L && bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                val iw = bitmap.width.toFloat()
                val ih = bitmap.height.toFloat()
                val scale = if (isZoomed) maxOf(size.width / iw, size.height / ih) else minOf(size.width / iw, size.height / ih)
                val dw = (iw * scale).roundToInt()
                val dh = (ih * scale).roundToInt()
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                    dstSize = IntSize(dw, dh),
                    filterQuality = FilterQuality.Medium
                )
            }
        }

        if (ui.isBuffering && !ui.isEnded && videoFrame == null && ui.error == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DesktopColors.Accent)
            }
        }

        // Error state
        ui.error?.let { error ->
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.86f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.width(520.dp).padding(24.dp)
                ) {
                    Text(strings.mpvFailed, color = DesktopColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text(error, color = DesktopColors.TextSecondary, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        androidx.compose.material3.Button(
                            onClick = { controller.reload() },
                            shape = RoundedCornerShape(12.dp),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = DesktopColors.Accent,
                                contentColor = DesktopColors.Background
                            )
                        ) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.retry, fontWeight = FontWeight.Bold)
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = latestBack,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DesktopColors.Border)
                        ) { Text(strings.back, color = DesktopColors.TextPrimary) }
                    }
                }
            }
        }

        // Top bar (matches Android: close + title left, playlist + expandable options right)
        AnimatedVisibility(
            visible = showControls && ui.error == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        controller.saveNow()
                        latestBack()
                    },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, strings.close, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val epText = currentEpisodeLabel(episodes, selectedSeasonNumber, ui.positionMs)
                    if (epText != null) {
                        Text(epText, color = DesktopColors.Accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlayerRoundButton(
                        icon = Icons.Default.PlaylistPlay,
                        contentDescription = if (isMovie) strings.recommendedForYou else strings.episodes,
                        active = showSheet
                    ) {
                        showSheet = true
                        interactionTick++
                    }
                    PlayerRoundButton(
                        icon = if (showExtraControls) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowLeft,
                        contentDescription = strings.settings,
                        active = showExtraControls
                    ) {
                        showExtraControls = !showExtraControls
                        interactionTick++
                    }
                    AnimatedVisibility(
                        visible = showExtraControls,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlayerRoundButton(
                                icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (isFavorite) strings.removeFavorite else strings.addFavorite,
                                active = isFavorite,
                                tint = if (isFavorite) Color.Red else Color.White
                            ) { onToggleFavorite(); interactionTick++ }
                            PlayerRoundButton(
                                icon = if (isZoomed) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = if (isZoomed) strings.zoomFill else strings.zoomFit,
                                active = isZoomed
                            ) { isZoomed = !isZoomed; interactionTick++ }
                            Box {
                                PlayerRoundButton(
                                    icon = Icons.Default.VolumeUp,
                                    contentDescription = strings.audioPrefix,
                                    active = openMenu == "audio"
                                ) { openMenu = if (openMenu == "audio") null else "audio" }
                                DropdownMenu(
                                    expanded = openMenu == "audio",
                                    onDismissRequest = { openMenu = null },
                                    modifier = Modifier.background(Color(0xFF2C2C2C))
                                ) {
                                    if (ui.audioTracks.isEmpty()) {
                                        DropdownMenuItem(text = { Text("—", color = Color.White) }, onClick = {})
                                    } else {
                                        ui.audioTracks.forEach { track ->
                                            DropdownMenuItem(
                                                text = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(track.description(), color = Color.White)
                                                        if (controller.currentAudioTrack == track.id()) {
                                                            Spacer(Modifier.width(8.dp))
                                                            Icon(Icons.Default.Check, null, tint = DesktopColors.Accent, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    controller.setAudioTrack(track)
                                                    openMenu = null
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Box {
                                PlayerRoundButton(
                                    icon = Icons.Default.Subtitles,
                                    contentDescription = strings.subPrefix,
                                    active = openMenu == "subs"
                                ) { openMenu = if (openMenu == "subs") null else "subs" }
                                DropdownMenu(
                                    expanded = openMenu == "subs",
                                    onDismissRequest = { openMenu = null },
                                    modifier = Modifier.background(Color(0xFF2C2C2C))
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(strings.subtitlesOff, color = Color.White)
                                                if (controller.currentSubTrack == -1) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Icon(Icons.Default.Check, null, tint = DesktopColors.Accent, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        onClick = {
                                            controller.setSubtitleTrack(null)
                                            openMenu = null
                                        }
                                    )
                                    ui.subtitleTracks.forEach { track ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(track.description(), color = Color.White)
                                                    if (controller.currentSubTrack == track.id()) {
                                                        Spacer(Modifier.width(8.dp))
                                                        Icon(Icons.Default.Check, null, tint = DesktopColors.Accent, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            },
                                            onClick = {
                                                controller.setSubtitleTrack(track)
                                                openMenu = null
                                            }
                                        )
                                    }
                                }
                            }
                            if (providerLanguage != null && onSwitchProviderLanguage != null) {
                                Box {
                                    PlayerRoundButton(
                                        icon = Icons.Default.Language,
                                        contentDescription = strings.audioVersion,
                                        active = openMenu == "lang"
                                    ) { openMenu = if (openMenu == "lang") null else "lang" }
                                    DropdownMenu(
                                        expanded = openMenu == "lang",
                                        onDismissRequest = { openMenu = null },
                                        modifier = Modifier.background(Color(0xFF2C2C2C))
                                    ) {
                                        listOf("it" to "Italiano", "en" to "English").forEach { (code, label) ->
                                            DropdownMenuItem(
                                                text = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(label, color = Color.White)
                                                        if (providerLanguage == code) {
                                                            Spacer(Modifier.width(8.dp))
                                                            Icon(Icons.Default.Check, null, tint = DesktopColors.Accent, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    openMenu = null
                                                    if (providerLanguage != code) {
                                                        latestSwitchLang?.invoke(code, controller.positionMs)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if (onCopyLink != null) {
                                PlayerRoundButton(
                                    icon = Icons.Default.ContentCopy,
                                    contentDescription = strings.copyLink
                                ) { latestCopyLink?.invoke(); interactionTick++ }
                            }
                        }
                    }
                }
            }
        }

        // Bottom transport controls
        AnimatedVisibility(
            visible = showControls && ui.error == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                val fraction = when {
                    scrubFraction != null -> scrubFraction!!
                    ui.durationMs > 0L -> (ui.positionMs.toFloat() / ui.durationMs.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
                Slider(
                    value = fraction,
                    onValueChange = { scrubFraction = it },
                    onValueChangeFinished = {
                        scrubFraction?.let { f -> controller.seekTo((ui.durationMs * f).toLong()) }
                        scrubFraction = null
                        interactionTick++
                    },
                    enabled = ui.durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = DesktopColors.Accent,
                        activeTrackColor = DesktopColors.Accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                    ),
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PlayerRoundButton(
                        icon = if (ui.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (ui.isPlaying) strings.pause else strings.watchNow,
                        active = true
                    ) { togglePlayPause() }
                    PlayerRoundButton(icon = Icons.Default.Replay10, contentDescription = "-10s") { seekBy(-10_000L) }
                    PlayerRoundButton(icon = Icons.Default.Forward10, contentDescription = "+10s") { seekBy(10_000L) }
                    Text(
                        "${formatPlayerTime(ui.positionMs)} / ${formatPlayerTime(ui.durationMs)}",
                        color = DesktopColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.weight(1f))
                    PlayerRoundButton(
                        icon = if (ui.isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = "Mute"
                    ) { controller.toggleMute(); interactionTick++ }
                    Slider(
                        value = ui.volume.toFloat().coerceIn(0f, 100f),
                        onValueChange = { controller.changeVolume(it.roundToInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = DesktopColors.Accent,
                            activeTrackColor = DesktopColors.Accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        ),
                        modifier = Modifier.width(120.dp).height(24.dp)
                    )
                    if (hasNext) {
                        androidx.compose.material3.Button(
                            onClick = { controller.saveNow(); latestNext(); interactionTick++ },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = DesktopColors.Accent,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text(strings.nextEpisode, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.SkipNext, null, tint = Color.Black)
                        }
                    }
                }
            }
        }

        // Pull-up sheet: episodes for series, recommended movies for films
        if (showSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showSheet = false }
            )
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.66f)
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)),
                color = DesktopColors.Surface
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isMovie) strings.recommendedForYou else strings.episodes,
                                color = DesktopColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                            Text(title, color = DesktopColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!isMovie && seasons.size > 1) {
                                seasons.forEach { season ->
                                    val active = season.number == currentSheetSeason
                                    SurfacePill(
                                        label = "S${season.number}",
                                        selected = active,
                                        onClick = { onSelectSeason(season.number) }
                                    )
                                }
                            }
                            PlayerRoundButton(icon = Icons.Default.Close, contentDescription = strings.close) { showSheet = false }
                        }
                    }

                    if (isMovie) {
                        if (recommendations.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                if (isRecommendationsLoading) CircularProgressIndicator(color = DesktopColors.Accent)
                                else Text(strings.searchNoResults, color = DesktopColors.TextSecondary)
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.fillMaxWidth().weight(1f)
                            ) {
                                items(recommendations, key = { it.slug.ifBlank { it.id.toString() } }) { rec ->
                                    Column(
                                        modifier = Modifier
                                            .width(132.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                showSheet = false
                                                latestOpenRecommendation(rec)
                                            },
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(132.dp)
                                                .height(198.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(DesktopColors.SurfaceVariant)
                                        ) {
                                            RemotePoster(rec.posterUrl, Modifier.fillMaxSize())
                                            rec.voteAverage?.let { rating ->
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(7.dp)
                                                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        String.format(Locale.US, "★ %.1f", rating),
                                                        color = DesktopColors.AccentGold,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            rec.name,
                                            color = DesktopColors.TextPrimary,
                                            fontSize = 13.sp,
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
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text(strings.searchNoResults, color = DesktopColors.TextSecondary)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 16.dp)
                            ) {
                                items(episodes, key = { it.id }) { ep ->
                                    val progress = episodeProgress[ep.id]
                                    val active = false
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (active) DesktopColors.AccentTint else DesktopColors.SurfaceVariant)
                                            .border(1.dp, DesktopColors.Border, RoundedCornerShape(12.dp))
                                            .clickable {
                                                showSheet = false
                                                onPlayEpisode(ep)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(34.dp).clip(CircleShape).background(DesktopColors.Surface),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(ep.number.toString(), color = DesktopColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                ep.name,
                                                color = DesktopColors.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (progress != null && progress.durationMs > 0L && progress.positionMs > 0L) {
                                                Spacer(Modifier.height(5.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    androidx.compose.material3.LinearProgressIndicator(
                                                        progress = { progress.fraction },
                                                        modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(99.dp)),
                                                        color = DesktopColors.Accent,
                                                        trackColor = Color.White.copy(alpha = 0.15f)
                                                    )
                                                    Text(
                                                        if (progress.isCompleted) "100%" else "${(progress.fraction * 100).toInt()}%",
                                                        color = DesktopColors.Accent,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    if (progress.isCompleted) {
                                                        Icon(Icons.Default.Check, null, tint = DesktopColors.Accent, modifier = Modifier.size(15.dp))
                                                    }
                                                }
                                            }
                                        }
                                        Icon(Icons.Default.PlayArrow, null, tint = if (progress?.isCompleted == true) DesktopColors.Accent else DesktopColors.TextSecondary)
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

@Composable
private fun PlayerRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    active: Boolean = false,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (active) DesktopColors.Accent else Color.Black.copy(alpha = 0.52f))
    ) {
        Icon(icon, contentDescription, tint = if (active && tint == Color.White) Color.Black else tint)
    }
}

@Composable
private fun SurfacePill(label: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(99.dp),
        color = if (selected) DesktopColors.Accent else DesktopColors.SurfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) DesktopColors.Accent else DesktopColors.Border)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            color = if (selected) Color.Black else DesktopColors.TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

private fun currentEpisodeLabel(episodes: List<Episode>, selectedSeason: Int?, positionMs: Long): String? {
    // The sheet keeps the active episode relation simple: show the selected season title.
    if (episodes.isEmpty()) return null
    return selectedSeason?.let { "Stagione $it" }
}

private fun formatPlayerTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

/**
 * Skia bitmap reused for the whole playback session. LibVLC renders BGRA frames into a
 * single reusable byte buffer on its thread; the UI copies them straight into this
 * bitmap's native memory (no per-frame array/bitmap allocations) and invalidates the canvas.
 */
private class VideoBitmap {
    var width = 0
        private set
    var height = 0
        private set
    var imageBitmap: ImageBitmap? = null
        private set
    private var bitmap: Bitmap? = null
    private var pixmap: Pixmap? = null
    private var data: Data? = null
    private var pixelPtr: Pointer? = null

    fun ensure(w: Int, h: Int) {
        if (width == w && height == h && bitmap != null) return
        release()
        val b = Bitmap()
        val allocated = runCatching { b.allocN32Pixels(w, h, true) }.getOrDefault(false)
        if (!allocated) {
            runCatching { b.close() }
            return
        }
        val pm: Pixmap? = runCatching { b.peekPixels() }.getOrNull()
        val d: Data? = pm?.let { runCatching { it.buffer }.getOrNull() }
        val address = d?.let { runCatching { it.writableData() }.getOrDefault(0L) } ?: 0L
        if (pm == null || d == null || address == 0L) {
            runCatching { d?.close() }
            runCatching { pm?.close() }
            runCatching { b.close() }
            return
        }
        bitmap = b
        pixmap = pm
        data = d
        pixelPtr = Pointer(address)
        width = w
        height = h
        imageBitmap = runCatching { b.asComposeImageBitmap() }.getOrNull()
    }

    fun write(bytes: ByteArray, len: Int) {
        val ptr = pixelPtr ?: return
        ptr.write(0, bytes, 0, minOf(len, bytes.size))
        bitmap?.notifyPixelsChanged()
    }

    private fun release() {
        imageBitmap = null
        pixelPtr = null
        runCatching { data?.close() }
        runCatching { pixmap?.close() }
        runCatching { bitmap?.close() }
        data = null
        pixmap = null
        bitmap = null
        width = 0
        height = 0
    }
}

private class DesktopVlcController {
    @Volatile var onProgress: ((Long, Long) -> Unit)? = null
    @Volatile var onError: ((String) -> Unit)? = null
    @Volatile var onMouseMoved: (() -> Unit)? = null
    @Volatile var positionMs = 0L
    @Volatile var durationMs = 0L
    @Volatile var isPlaying = false
    @Volatile var isBuffering = true
    @Volatile var isEnded = false
    @Volatile var isMuted = false
    @Volatile var volume = 100
    @Volatile var audioTracks: List<TrackDescription> = emptyList()
    @Volatile var subtitleTracks: List<TrackDescription> = emptyList()
    @Volatile var currentAudioTrack = -1
    @Volatile var currentSubTrack = -1
    @Volatile var errorMessage: String? = null
    private val frameLock = Any()
    private var frameBytes = ByteArray(0)
    private var frameWidth = 0
    private var frameHeight = 0
    private var frameSeq = 0L
    private var frameReady = false

    private val released = AtomicBoolean(false)
    private var factory: MediaPlayerFactory? = null
    private var player: EmbeddedMediaPlayer? = null
    private var currentUrl = ""
    private var currentHeaders: Map<String, String> = emptyMap()
    private var resumePendingMs = 0L
    private var lastSavedMs = 0L
    private var endedSaved = false
    private var lastTrackPoll = 0L
    private var prefsApplied = false
    private var lastResumeCheckError = false
    private var autoRetryCount = 0
    private var retryAtMs = 0L

    private companion object {
        const val MAX_AUTO_RETRIES = 1
        const val PLAYBACK_ERROR = "Impossibile riprodurre questo flusso. Verifica la connessione o riprova."
        private val factoryLock = Any()

        @Volatile
        private var sharedFactory: MediaPlayerFactory? = null

        /** LibVLC startup is expensive: keep one factory alive for every player session. */
        fun ensureFactory(): MediaPlayerFactory {
            sharedFactory?.let { return it }
            synchronized(factoryLock) {
                sharedFactory?.let { return it }
                val args = listOf(
                    "--no-video-title-show",
                    "--quiet",
                    "--no-osd",
                    "--network-caching=1200",
                    "--http-reconnect",
                    "--no-snapshot-preview",
                    // The callback/vmem surface needs software frames (RV32); hardware VAAPI/VDPAU
                    // surfaces cannot be converted reliably and cause black video or long stalls.
                    "--avcodec-hw=none"
                )
                val created = MediaPlayerFactory(*args.toTypedArray())
                sharedFactory = created
                return created
            }
        }
    }

    private fun ensurePlayer(): String? {
        if (player != null) return null
        return try {
            val resourcesDir = findVlcResourcesDir()
            if (resourcesDir != null) {
                System.setProperty("jna.library.path", resourcesDir.absolutePath)
            }
            val mpFactory = ensureFactory()
            val mp = mpFactory.mediaPlayers().newEmbeddedMediaPlayer()
            val formatCallback = object : BufferFormatCallbackAdapter() {
                override fun getBufferFormat(width: Int, height: Int): BufferFormat = RV32BufferFormat(width, height)
            }
            val renderCallback = object : RenderCallback {
                override fun lock(mediaPlayer: MediaPlayer) {}
                override fun unlock(mediaPlayer: MediaPlayer) {}
                override fun display(
                    mediaPlayer: MediaPlayer,
                    buffers: Array<out ByteBuffer>,
                    format: BufferFormat,
                    width: Int,
                    height: Int
                ) {
                    if (released.get()) return
                    try {
                        val buffer = buffers.firstOrNull() ?: return
                        if (width <= 0 || height <= 0) return
                        val len = width * height * 4
                        if (buffer.capacity() < len) return
                        synchronized(frameLock) {
                            if (frameBytes.size != len) frameBytes = ByteArray(len)
                            val dup = buffer.duplicate()
                            dup.clear()
                            dup.position(0)
                            dup.get(frameBytes, 0, len)
                            frameWidth = width
                            frameHeight = height
                            frameSeq++
                            frameReady = true
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            mp.videoSurface().set(mpFactory.videoSurfaces().newVideoSurface(formatCallback, renderCallback, true))
            mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                override fun error(mediaPlayer: MediaPlayer) {
                    if (released.get()) return
                    errorMessage = PLAYBACK_ERROR
                    isBuffering = false
                    isPlaying = false
                }
                override fun finished(mediaPlayer: MediaPlayer) {
                    isEnded = true
                    isPlaying = false
                    isBuffering = false
                    val dur = runCatching { mediaPlayer.status().length() }.getOrDefault(0L).coerceAtLeast(durationMs)
                    if (dur > 0L) {
                        positionMs = dur
                        durationMs = dur
                    }
                }
                override fun playing(mediaPlayer: MediaPlayer) {
                    isPlaying = true
                    isBuffering = false
                    isEnded = false
                }
                override fun paused(mediaPlayer: MediaPlayer) {
                    isPlaying = false
                }
                override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
                    isBuffering = newCache < 99f
                }
                override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
                    if (newTime > 0L) positionMs = newTime
                }
                override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) {
                    if (newLength > 0L) durationMs = newLength
                }
            })
            factory = mpFactory
            player = mp
            null
        } catch (t: Throwable) {
            val detail = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            "Libreria di riproduzione non disponibile ($detail)."
        }
    }

    private fun findVlcResourcesDir(): File? {
        val candidates = mutableListOf<File>()
        System.getenv("STREAMFORGE_VLC_DIR")?.let { candidates.add(File(it)) }
        System.getProperty("compose.application.resources.dir")?.let { base ->
            val dir = File(base)
            candidates.add(dir)
            candidates.add(File(dir, "linux"))
            candidates.add(File(dir, "windows"))
            candidates.add(File(dir, "macos"))
        }
        val os = System.getProperty("os.name").lowercase()
        val libNames = if (os.contains("win")) listOf("libvlc.dll", "libvlccore.dll")
        else if (os.contains("mac")) listOf("libvlc.dylib")
        else listOf("libvlc.so.5", "libvlc.so")
        return candidates.firstOrNull { dir ->
            dir.isDirectory && libNames.any { File(dir, it).isFile }
        }
    }

    fun openPlayer(url: String, headers: Map<String, String>, resumeAtMillis: Long) {
        if (url.isBlank()) {
            errorMessage = "Nessun flusso disponibile."
            return
        }
        synchronized(frameLock) {
            frameReady = false
            frameWidth = 0
            frameHeight = 0
        }
        currentUrl = url
        currentHeaders = headers
        resumePendingMs = resumeAtMillis.coerceAtLeast(0L)
        lastSavedMs = 0L
        endedSaved = false
        positionMs = 0L
        durationMs = 0L
        isEnded = false
        isBuffering = true
        errorMessage = null
        audioTracks = emptyList()
        subtitleTracks = emptyList()
        currentAudioTrack = -1
        currentSubTrack = -1
        lastTrackPoll = 0L
        prefsApplied = false
        autoRetryCount = 0
        retryAtMs = 0L
        val initError = ensurePlayer()
        if (initError != null) {
            errorMessage = initError
            isBuffering = false
            onError?.invoke(initError)
            return
        }
        startMedia()
    }

    private fun startMedia() {
        val mp = player ?: return
        val options = buildList {
            currentHeaders["User-Agent"]?.let { add(":http-user-agent=$it") }
            currentHeaders["Referer"]?.let { add(":http-referrer=$it") }
            add(":http-reconnect=true")
        }
        runCatching { mp.media().play(currentUrl, *options.toTypedArray()) }
            .onFailure {
                errorMessage = PLAYBACK_ERROR
                isBuffering = false
                isPlaying = false
            }
    }

    fun reload() {
        if (currentUrl.isBlank()) return
        val url = currentUrl
        val headers = currentHeaders
        val resume = positionMs.takeIf { it > 0L } ?: resumePendingMs
        runCatching { player?.controls()?.stop() }
        openPlayer(url, headers, resume)
    }

    fun refreshState() {
        val mp = player ?: return
        if (released.get()) return
        val status = runCatching { mp.status() }.getOrNull() ?: return
        val len = runCatching { status.length() }.getOrDefault(0L)
        if (len > 0L) durationMs = len
        val time = runCatching { status.time() }.getOrDefault(0L).coerceAtLeast(0L)
        if (time > 0L) positionMs = time
        isPlaying = status.isPlaying
        val state = status.state()
        isBuffering = state == State.OPENING || state == State.BUFFERING
        isMuted = runCatching { mp.audio().isMute }.getOrDefault(false)
        volume = runCatching { mp.audio().volume() }.getOrDefault(volume).coerceIn(0, 100)
        val endedNow = state == State.ENDED || (durationMs > 0L && positionMs >= durationMs - 700L && !isPlaying)
        if (endedNow) isEnded = true
        // Un errore transitorio (es. CDN che rifiuta la prima richiesta) viene ritentato
        // una volta in automatico prima di mostrare la schermata di errore.
        if (errorMessage != null && !isEnded && currentUrl.isNotBlank()) {
            val nowMs = System.currentTimeMillis()
            if (autoRetryCount < MAX_AUTO_RETRIES) {
                if (retryAtMs == 0L) {
                    retryAtMs = nowMs + 900L
                } else if (nowMs >= retryAtMs) {
                    autoRetryCount++
                    retryAtMs = 0L
                    errorMessage = null
                    isBuffering = true
                    positionMs.takeIf { it > 0L }?.let { resumePendingMs = it }
                    runCatching { mp.controls().stop() }
                    startMedia()
                }
            }
        }
        if (resumePendingMs > 0L && durationMs > 0L && status.isSeekable) {
            runCatching { mp.controls().setTime(resumePendingMs) }
            resumePendingMs = 0L
        }
        if (isEnded && !endedSaved && durationMs > 0L) {
            endedSaved = true
            positionMs = durationMs
            lastSavedMs = durationMs
            onProgress?.invoke(durationMs, durationMs)
        } else if (!isEnded && positionMs > 0L && durationMs > 0L && abs(positionMs - lastSavedMs) >= 3000L) {
            lastSavedMs = positionMs
            onProgress?.invoke(positionMs, durationMs)
        }
        val now = System.currentTimeMillis()
        if (now - lastTrackPoll >= 1200L) {
            lastTrackPoll = now
            refreshTracks(mp)
        }
    }

    private fun refreshTracks(mp: EmbeddedMediaPlayer) {
        val audio = runCatching { mp.audio().trackDescriptions() }.getOrDefault(emptyList())
            .filter { it.id() >= 0 }
        val subs = runCatching { mp.subpictures().trackDescriptions() }.getOrDefault(emptyList())
            .filter { it.id() >= 0 }
        if (audio != audioTracks) audioTracks = audio
        if (subs != subtitleTracks) subtitleTracks = subs
        if (!prefsApplied && (audioTracks.isNotEmpty() || subtitleTracks.isNotEmpty())) {
            prefsApplied = true
            val (savedAudioLang, savedSubId) = runCatching { DesktopLibraryStore.getPlayerPrefs() }.getOrDefault("it" to null)
            val preferredAudio = audioTracks.firstOrNull {
                it.description().lowercase().contains(savedAudioLang.lowercase())
            } ?: audioTracks.firstOrNull()
            preferredAudio?.let {
                runCatching { mp.audio().setTrack(it.id()) }
                currentAudioTrack = it.id()
            }
            if (savedSubId != null) {
                val sub = subtitleTracks.firstOrNull { it.id() == savedSubId }
                if (sub != null) {
                    runCatching { mp.subpictures().setTrack(sub.id()) }
                    currentSubTrack = sub.id()
                }
            }
        }
    }

    fun play() {
        runCatching { player?.controls()?.play() }
        isPlaying = true
    }

    fun pause() {
        runCatching { player?.controls()?.setPause(true) }
        isPlaying = false
    }

    fun seekTo(ms: Long) {
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        runCatching { player?.controls()?.setTime(target) }
        positionMs = target
        lastSavedMs = target
        if (isEnded && target < durationMs) {
            isEnded = false
            endedSaved = false
        }
    }

    fun changeVolume(value: Int) {
        val v = value.coerceIn(0, 100)
        volume = v
        runCatching { player?.audio()?.setVolume(v) }
    }

    fun toggleMute() {
        val next = !isMuted
        isMuted = next
        runCatching { player?.audio()?.setMute(next) }
    }

    fun setAudioTrack(track: TrackDescription) {
        if (track.id() < 0) return
        runCatching { player?.audio()?.setTrack(track.id()) }
        currentAudioTrack = track.id()
        runCatching { DesktopLibraryStore.savePlayerPrefs(track.description().take(24), currentSubTrack.takeIf { it >= 0 }) }
    }

    fun setSubtitleTrack(track: TrackDescription?) {
        val id = track?.id() ?: -1
        runCatching { player?.subpictures()?.setTrack(id) }
        currentSubTrack = id
        runCatching { DesktopLibraryStore.savePlayerPrefs("it", id.takeIf { it >= 0 }) }
    }

    fun saveNow() {
        if (positionMs > 0L && durationMs > 0L) {
            val pos = if (isEnded) durationMs else positionMs
            onProgress?.invoke(pos, durationMs)
        }
    }

    /** Copies the newest frame into [sink] while holding the frame lock; returns its sequence. */
    fun loadLatestFrame(lastSeq: Long, sink: (bytes: ByteArray, width: Int, height: Int, len: Int) -> Unit): Long? =
        synchronized(frameLock) {
            if (!frameReady || frameSeq == lastSeq || frameWidth <= 0 || frameHeight <= 0) {
                null
            } else {
                val len = frameWidth * frameHeight * 4
                if (frameBytes.size < len) {
                    null
                } else {
                    sink(frameBytes, frameWidth, frameHeight, len)
                    frameSeq
                }
            }
        }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        saveNow()
        synchronized(frameLock) {
            frameReady = false
            frameWidth = 0
            frameHeight = 0
        }
        val mp = player
        player = null
        factory = null
        if (mp != null) {
            // LibVLC teardown can take a few hundred ms: never block the Compose UI thread.
            Thread({
                runCatching { mp.controls().stop() }
                runCatching { mp.release() }
            }, "streamforge-vlc-release").apply {
                isDaemon = true
                start()
            }
        }
    }
}
