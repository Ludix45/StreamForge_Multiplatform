package com.aistudio.streamforge.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import com.example.data.model.Episode
import com.example.data.model.MediaItem
import com.example.data.model.Season
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.FlowLayout
import java.awt.Font
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JScrollPane
import javax.swing.JSlider
import javax.swing.ListCellRenderer
import javax.swing.Timer
import javax.swing.border.EmptyBorder
import javax.swing.plaf.basic.BasicSliderUI

/**
 * Real embedded MPV implementation. Unlike `mpv.exe --wid`, libmpv runs inside
 * this JVM and accepts commands directly, so it cannot take over the app window.
 */
@Composable
fun EmbeddedLibMpvPlayer(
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
    onSelectSeason: (Int) -> Unit = {},
    onPlayEpisode: (Episode) -> Unit = {},
    onOpenRecommendation: (MediaItem) -> Unit = {}
) {
    val latestBack by rememberUpdatedState(onBack)
    val latestNext by rememberUpdatedState(onNext)
    val latestProgress by rememberUpdatedState(onProgress)
    val latestUnavailable by rememberUpdatedState(onUnavailable)
    val latestToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val latestCopyLink by rememberUpdatedState(onCopyLink)
    val latestSwitchLang by rememberUpdatedState(onSwitchProviderLanguage)
    val latestSelectSeason by rememberUpdatedState(onSelectSeason)
    val latestPlayEpisode by rememberUpdatedState(onPlayEpisode)
    val latestOpenRecommendation by rememberUpdatedState(onOpenRecommendation)
    val player = remember {
        LibMpvHost(
            { latestBack() },
            { latestNext() },
            { pos, dur -> latestProgress(pos, dur) },
            { latestUnavailable(it) },
            { latestToggleFullscreen() },
            { latestCopyLink?.invoke() },
            { lang, pos -> latestSwitchLang?.invoke(lang, pos) },
            strings,
            { latestSelectSeason(it) },
            { latestPlayEpisode(it) },
            { latestOpenRecommendation(it) }
        )
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(url, title, headers, resumeAtMillis, hasNext, providerLanguage) {
        player.open(url, title, headers, resumeAtMillis, hasNext, providerLanguage)
    }
    LaunchedEffect(episodes, seasons, episodeProgress, selectedSeasonNumber, recommendations, isMovie) {
        player.updateSheet(episodes, seasons, episodeProgress, selectedSeasonNumber, recommendations, isMovie)
    }
    LaunchedEffect(isFullscreen) {
        player.setFullscreen(isFullscreen)
    }
    SwingPanel(factory = { player.root }, modifier = Modifier.fillMaxSize())
}

/** Small JNA mapping of the public libmpv C API used by this player. */
private interface LibMpvApi : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(context: Pointer): Int
    fun mpv_set_option_string(context: Pointer, name: String, value: String): Int
    fun mpv_command_string(context: Pointer, command: String): Int
    fun mpv_get_property_string(context: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_terminate_destroy(context: Pointer)
}

/** Player host with a heavyweight controller canvas that stays clickable on Windows/Linux. */
private class LibMpvHost(
    private val onBack: () -> Unit,
    private val onNext: () -> Unit,
    private val onProgress: (Long, Long) -> Unit,
    private val onUnavailable: (String) -> Unit,
    private val onToggleFullscreen: () -> Unit,
    private val onCopyLink: () -> Unit,
    private val onSwitchProviderLanguage: (String, Long) -> Unit,
    private val strings: DesktopStrings,
    private val onSelectSeason: (Int) -> Unit,
    private val onPlayEpisode: (Episode) -> Unit,
    private val onOpenRecommendation: (MediaItem) -> Unit,
) {
    private val video = MpvCanvas()
    private var api: LibMpvApi? = null
    private var handle: Pointer? = null
    private var durationMs = 0L
    private var positionMs = 0L
    private var lastSavedMs = 0L
    private var resumeAtMs = 0L
    private var paused = false
    private var muted = false
    private var zoomed = false
    private var currentProviderLang: String? = null
    private var audioTracks = mutableListOf<TrackInfo>()
    private var subtitleTracks = mutableListOf<TrackInfo>()
    
    private var isFullscreen = false
    private var controlsVisible = true
    private var lastMouseMoveTime = System.currentTimeMillis()
    private val autoHideTimer = Timer(1000) { checkAutoHide() }

    @Volatile private var status = strings.loading
    private val released = AtomicBoolean(false)

    private lateinit var controls: JPanel
    private lateinit var playPauseBtn: JButton
    private lateinit var nextBtn: JButton
    private lateinit var muteBtn: JButton
    private lateinit var zoomBtn: JButton
    private lateinit var langBtn: JButton
    private lateinit var volumeSlider: JSlider
    private lateinit var timeLabel: JLabel
    private lateinit var infoLabel: JLabel
    private lateinit var audioCombo: JComboBox<String>
    private lateinit var subsCombo: JComboBox<String>
    private lateinit var seekSlider: JSlider
    private lateinit var fsBtn: JButton
    private lateinit var sheetBtn: JButton
    private lateinit var sheetPanel: JPanel
    private lateinit var sheetContent: JPanel
    private var sheetVisible = false
    private var sheetEpisodes: List<Episode> = emptyList()
    private var sheetSeasons: List<Season> = emptyList()
    private var sheetEpisodeProgress: Map<Long, EpisodeProgressInfo> = emptyMap()
    private var sheetSelectedSeason: Int? = null
    private var sheetRecommendations: List<MediaItem> = emptyList()
    private var sheetIsMovie = false

    val root: JPanel = JPanel(BorderLayout()).apply {
        background = Color.BLACK
        add(video, BorderLayout.CENTER)
    }

    private fun checkAutoHide() {
        if (isFullscreen && controlsVisible && System.currentTimeMillis() - lastMouseMoveTime > 3000) {
            setControlsVisibility(false)
        }
    }

    private fun setControlsVisibility(visible: Boolean) {
        controlsVisible = visible
        EventQueue.invokeLater {
            controls.isVisible = visible
            if (!visible) {
                // Hide cursor - not trivial in AWT without custom transparent cursor, 
                // but we can at least hide the controls panel.
                // For actual mouse hide, one would use:
                // video.cursor = Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0,0), "blank")
            } else {
                // video.cursor = Cursor.getDefaultCursor()
            }
        }
    }

    fun setFullscreen(fs: Boolean) {
        isFullscreen = fs
        EventQueue.invokeLater {
            fsBtn.text = if (fs) "⤬" else "⛶"
            if (!fs) setControlsVisibility(true)
        }
    }

    private fun createControls(): JPanel {
        val bg = Color(0x0A, 0x0C, 0x10)
        val accent = Color(0xFF, 0x6D, 0x00)
        val panel = JPanel(BorderLayout()).apply {
            background = bg
            border = EmptyBorder(8, 16, 12, 16)
        }

        // Seek Bar (Top)
        seekSlider = JSlider(0, 1000, 0).apply {
            background = bg
            foreground = accent
            setUI(BasicSliderUI(this))
            addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) {
                    val value = (e.x.toDouble() / width * maximum).toInt()
                    this@apply.value = value
                    seekToFraction(value / 1000f)
                }
            })
        }
        panel.add(seekSlider, BorderLayout.NORTH)

        val bottomRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply {
            background = bg
        }

        // Play/Pause
        playPauseBtn = playerButton("▶", accent, Color(0x0A, 0x0C, 0x10)) {
            paused = !paused
            command("cycle pause")
            updateUI()
        }
        bottomRow.add(playPauseBtn)

        // Back
        bottomRow.add(playerButton("←") { onBack() })

        // Next Episode
        nextBtn = playerButton("⏭ ${strings.nextEpisode}") { onNext() }
        bottomRow.add(nextBtn)

        // Time Label (tabular monospace style)
        timeLabel = JLabel("00:00 / 00:00").apply {
            foreground = Color(0xF1, 0xF5, 0xF9)
            font = Font(Font.MONOSPACED, Font.BOLD, 12)
        }
        bottomRow.add(timeLabel)

        // Info Label
        infoLabel = JLabel("").apply {
            foreground = accent
            font = font.deriveFont(Font.BOLD, 13f)
        }
        bottomRow.add(infoLabel)

        bottomRow.add(Box.createHorizontalStrut(12))

        // Mute
        muteBtn = playerButton("🔊") {
            muted = !muted
            command("cycle mute")
            updateUI()
        }
        bottomRow.add(muteBtn)

        // Volume Slider
        volumeSlider = JSlider(0, 100, 100).apply {
            preferredSize = Dimension(96, 20)
            background = bg
            foreground = accent
            addChangeListener {
                command("set volume $value")
            }
        }
        bottomRow.add(volumeSlider)

        bottomRow.add(Box.createHorizontalStrut(12))

        val darkRenderer = object : ListCellRenderer<String> {
            private val label = JLabel().apply {
                isOpaque = true
                border = EmptyBorder(6, 10, 6, 10)
            }
            override fun getListCellRendererComponent(list: JList<out String>?, value: String?, index: Int, isSelected: Boolean, cellHasFocus: Boolean): Component {
                label.text = value
                if (isSelected) {
                    label.background = accent
                    label.foreground = Color(0x0A, 0x0C, 0x10)
                } else {
                    label.background = Color(0x1A, 0x20, 0x2C)
                    label.foreground = Color(0xF1, 0xF5, 0xF9)
                }
                return label
            }
        }

        // Audio Dropdown
        audioCombo = JComboBox<String>(arrayOf("${strings.audioPrefix}: ...")).apply {
            background = Color(0x1A, 0x20, 0x2C)
            foreground = Color(0xF1, 0xF5, 0xF9)
            renderer = darkRenderer
            addActionListener {
                if (hasFocus()) {
                    val idx = selectedIndex
                    if (idx >= 0 && idx < audioTracks.size) {
                        val track = audioTracks[idx]
                        command("set audio ${track.id}")
                        DesktopLibraryStore.savePlayerPrefs(track.lang ?: "it", property("sid")?.toIntOrNull())
                    }
                }
            }
        }
        bottomRow.add(audioCombo)

        // Subtitles Dropdown
        subsCombo = JComboBox<String>(arrayOf(strings.subtitlesOff)).apply {
            background = Color(0x1A, 0x20, 0x2C)
            foreground = Color(0xF1, 0xF5, 0xF9)
            renderer = darkRenderer
            addActionListener {
                if (hasFocus()) {
                    val idx = selectedIndex
                    if (idx == 0) {
                        command("set sub-visibility no")
                        command("set sid no")
                        DesktopLibraryStore.savePlayerPrefs(property("alang") ?: "it", null)
                    } else if (idx > 0 && idx <= subtitleTracks.size) {
                        val track = subtitleTracks[idx - 1]
                        command("set sub-visibility yes")
                        command("set sid ${track.id}")
                        DesktopLibraryStore.savePlayerPrefs(property("alang") ?: "it", track.id)
                    }
                }
            }
        }
        bottomRow.add(subsCombo)

        // Provider Language Switch (StreamingCommunity IT/EN)
        langBtn = playerButton("IT") {
            val current = currentProviderLang ?: return@playerButton
            val target = if (current == "it") "en" else "it"
            onSwitchProviderLanguage(target, positionMs)
        }.apply { isVisible = false }
        bottomRow.add(langBtn)

        // Pull-up content sheet (episodes for series, recommended movies for films)
        sheetBtn = playerButton("☰ ${strings.episodes}") { toggleSheet() }
        bottomRow.add(sheetBtn)

        // Zoom / Fit Toggle
        zoomBtn = playerButton(strings.zoomFit) {
            toggleZoom()
        }
        bottomRow.add(zoomBtn)

        // Copy stream URL
        bottomRow.add(playerButton("⧉") { onCopyLink() })

        // Fullscreen
        fsBtn = playerButton("⛶") { onToggleFullscreen() }
        bottomRow.add(fsBtn)

        panel.add(bottomRow, BorderLayout.CENTER)
        return panel
    }

    fun updateSheet(
        episodes: List<Episode>,
        seasons: List<Season>,
        episodeProgress: Map<Long, EpisodeProgressInfo>,
        selectedSeasonNumber: Int?,
        recommendations: List<MediaItem>,
        isMovie: Boolean
    ) {
        sheetEpisodes = episodes
        sheetSeasons = seasons
        sheetEpisodeProgress = episodeProgress
        sheetSelectedSeason = selectedSeasonNumber
        sheetRecommendations = recommendations
        sheetIsMovie = isMovie
        EventQueue.invokeLater {
            if (::sheetBtn.isInitialized) {
                sheetBtn.text = if (isMovie) "☰ ${strings.recommendedForYou}" else "☰ ${strings.episodes}"
            }
            if (sheetVisible) rebuildSheet()
        }
    }

    private fun toggleSheet() {
        sheetVisible = !sheetVisible
        EventQueue.invokeLater {
            sheetPanel.isVisible = sheetVisible
            sheetBtn.background = if (sheetVisible) Color(0xFF, 0x6D, 0x00) else Color(0x1A, 0x20, 0x2C)
            sheetBtn.foreground = if (sheetVisible) Color(0x0A, 0x0C, 0x10) else Color(0xF1, 0xF5, 0xF9)
            if (sheetVisible) rebuildSheet()
            root.revalidate()
            root.repaint()
        }
    }

    private fun rebuildSheet() {
        if (!::sheetContent.isInitialized) return
        sheetContent.removeAll()
        val title = JLabel(if (sheetIsMovie) strings.recommendedForYou else strings.episodes).apply {
            foreground = Color(0xF1, 0xF5, 0xF9)
            font = font.deriveFont(Font.BOLD, 16f)
            alignmentX = Component.LEFT_ALIGNMENT
            border = EmptyBorder(4, 4, 10, 4)
        }
        sheetContent.add(title)
        if (sheetIsMovie) {
            if (sheetRecommendations.isEmpty()) {
                sheetContent.add(JLabel(strings.loading).apply { foreground = Color(0x94, 0xA3, 0xB8) })
            } else {
                sheetRecommendations.forEach { rec ->
                    val label = buildString {
                        append(rec.name)
                        rec.year?.takeIf { it.isNotBlank() }?.let { append("  ($it)") }
                        rec.voteAverage?.let { append("   ★ " + String.format(Locale.US, "%.1f", it)) }
                    }
                    sheetContent.add(sheetActionButton(label) {
                        toggleSheet()
                        onOpenRecommendation(rec)
                    })
                    sheetContent.add(Box.createVerticalStrut(6))
                }
            }
        } else {
            if (sheetSeasons.size > 1) {
                val chips = JPanel(FlowLayout(FlowLayout.LEFT, 6, 4)).apply {
                    background = Color(0x12, 0x16, 0x1F)
                    alignmentX = Component.LEFT_ALIGNMENT
                }
                sheetSeasons.forEach { season ->
                    val active = season.number == (sheetSelectedSeason ?: sheetSeasons.firstOrNull()?.number)
                    chips.add(playerButton("S${season.number}",
                        bgColor = if (active) Color(0xFF, 0x6D, 0x00) else Color(0x1A, 0x20, 0x2C),
                        fgColor = if (active) Color(0x0A, 0x0C, 0x10) else Color(0xF1, 0xF5, 0xF9)
                    ) { onSelectSeason(season.number) })
                }
                sheetContent.add(chips)
                sheetContent.add(Box.createVerticalStrut(8))
            }
            if (sheetEpisodes.isEmpty()) {
                sheetContent.add(JLabel(strings.loading).apply { foreground = Color(0x94, 0xA3, 0xB8) })
            } else {
                sheetEpisodes.forEach { ep ->
                    sheetContent.add(sheetEpisodeButton(ep, sheetEpisodeProgress[ep.id]))
                    sheetContent.add(Box.createVerticalStrut(6))
                }
            }
        }
        sheetContent.revalidate()
        sheetContent.repaint()
    }

    private fun sheetEpisodeButton(ep: Episode, progress: EpisodeProgressInfo?): JComponent {
        val showProgress = progress != null && progress.durationMs > 0L && progress.positionMs > 0L
        val label = buildString {
            append("E${ep.number}   ${ep.name}")
            if (showProgress) {
                append("   ${(progress!!.fraction * 100).toInt()}%")
                if (progress.isCompleted) append("  ✓")
            }
        }
        val button = sheetActionButton(label) {
            toggleSheet()
            onPlayEpisode(ep)
        }
        if (!showProgress) return button
        val wrapper = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = Color(0x12, 0x16, 0x1F)
            alignmentX = Component.LEFT_ALIGNMENT
            maximumSize = Dimension(Int.MAX_VALUE, 50)
        }
        wrapper.add(button)
        wrapper.add(JProgressBar(0, 100).apply {
            value = (progress!!.fraction * 100).toInt()
            isBorderPainted = false
            isStringPainted = false
            preferredSize = Dimension(0, 4)
            maximumSize = Dimension(Int.MAX_VALUE, 4)
            foreground = Color(0xFF, 0x6D, 0x00)
            background = Color(0x2A, 0x30, 0x3C)
        })
        return wrapper
    }

    private fun sheetActionButton(label: String, onClick: () -> Unit) = JButton(label).apply {
        background = Color(0x1A, 0x20, 0x2C)
        foreground = Color(0xF1, 0xF5, 0xF9)
        isBorderPainted = false
        isFocusPainted = false
        horizontalAlignment = javax.swing.SwingConstants.LEFT
        border = EmptyBorder(10, 12, 10, 12)
        font = font.deriveFont(Font.BOLD, 13f)
        alignmentX = Component.LEFT_ALIGNMENT
        maximumSize = Dimension(Int.MAX_VALUE, 44)
        addActionListener { onClick() }
    }

    private fun toggleZoom() {
        zoomed = !zoomed
        command("set panscan ${if (zoomed) "1.0" else "0.0"}")
        EventQueue.invokeLater {
            zoomBtn.text = if (zoomed) strings.zoomFill else strings.zoomFit
        }
    }

    private fun playerButton(
        icon: String,
        bgColor: Color = Color(0x1A, 0x20, 0x2C),
        fgColor: Color = Color(0xF1, 0xF5, 0xF9),
        onClick: () -> Unit
    ) = JButton(icon).apply {
        background = bgColor
        foreground = fgColor
        isBorderPainted = false
        isFocusPainted = false
        border = EmptyBorder(6, 12, 6, 12)
        font = font.deriveFont(Font.BOLD, 13f)
        addActionListener { onClick() }
    }

    private fun seekToFraction(fraction: Float) {
        if (durationMs > 0) command("seek ${(durationMs.toFloat() * fraction / 1000f)} absolute")
    }

    private fun updateUI() {
        EventQueue.invokeLater {
            playPauseBtn.text = if (paused) "▶" else "Ⅱ"
            muteBtn.text = if (muted) "🔇" else "🔊"
            timeLabel.text = "${formatMpv(positionMs)} / ${formatMpv(durationMs)}"
            if (durationMs > 0) {
                seekSlider.value = ((positionMs.toFloat() / durationMs.toFloat()) * 1000).toInt()
            }
        }
    }

    private var lastTracksUpdate = 0L
    private var prefsApplied = false
    private fun syncTracks() {
        val now = System.currentTimeMillis()
        if (now - lastTracksUpdate < 2000) return
        lastTracksUpdate = now
        
        Thread {
            val trackCount = property("track-list/count")?.toIntOrNull() ?: 0
            val newAudio = mutableListOf<TrackInfo>()
            val newSubs = mutableListOf<TrackInfo>()
            
            for (i in 0 until trackCount) {
                val type = property("track-list/$i/type")
                val id = property("track-list/$i/id")?.toIntOrNull() ?: continue
                val lang = property("track-list/$i/lang")
                val title = property("track-list/$i/title") ?: lang ?: "Track $id"
                
                when (type) {
                    "audio" -> newAudio.add(TrackInfo(id, title, lang))
                    "sub" -> newSubs.add(TrackInfo(id, title, lang))
                }
            }
            
            if (newAudio != audioTracks || newSubs != subtitleTracks) {
                audioTracks = newAudio
                subtitleTracks = newSubs
                EventQueue.invokeLater {
                    val audioLabels = audioTracks.map { "Audio: ${it.title}" }.toTypedArray()
                    audioCombo.model = DefaultComboBoxModel(if (audioLabels.isEmpty()) arrayOf("Audio: N/A") else audioLabels)
                    
                    val subLabels = mutableListOf("Sottotitoli: Off")
                    subLabels.addAll(subtitleTracks.map { "Sub: ${it.title}" })
                    subsCombo.model = DefaultComboBoxModel(subLabels.toTypedArray())

                    if (!prefsApplied) {
                        prefsApplied = true
                        val (savedAudio, savedSubId) = DesktopLibraryStore.getPlayerPrefs()
                        
                        // Apply audio pref
                        val targetAudio = audioTracks.find { it.lang == savedAudio } ?: audioTracks.firstOrNull()
                        targetAudio?.let { 
                            command("set audio ${it.id}")
                            audioCombo.selectedIndex = audioTracks.indexOf(it)
                        }

                        // Apply sub pref
                        if (savedSubId != null) {
                            val targetSub = subtitleTracks.find { it.id == savedSubId }
                            targetSub?.let {
                                command("set sub-visibility yes")
                                command("set sid ${it.id}")
                                subsCombo.selectedIndex = subtitleTracks.indexOf(it) + 1
                            }
                        } else {
                            command("set sub-visibility no")
                            command("set sid no")
                            subsCombo.selectedIndex = 0
                        }
                    }
                }
            }
        }.start()
    }

    private val progressTimer = Timer(500) {
        positionMs = property("time-pos")?.toDoubleOrNull()?.times(1000)?.toLong() ?: positionMs
        durationMs = property("duration")?.toDoubleOrNull()?.times(1000)?.toLong() ?: durationMs
        property("pause")?.let { paused = it == "yes" }
        property("mute")?.let { muted = it == "yes" }
        
        if (resumeAtMs > 0 && durationMs > 0) {
            command("seek ${resumeAtMs / 1000.0} absolute")
            resumeAtMs = 0L
        }
        val eofReached = runCatching { property("eof-reached") == "yes" }.getOrDefault(false)
        if (eofReached && durationMs > 0 && lastSavedMs < durationMs) {
            // A fine video salva la durata piena: barra completa e stato "visto".
            positionMs = durationMs
            lastSavedMs = durationMs
            onProgress(durationMs, durationMs)
        } else if (positionMs > 0 && kotlin.math.abs(positionMs - lastSavedMs) >= 3_000L) {
            lastSavedMs = positionMs
            onProgress(positionMs, durationMs)
        }
        updateUI()
        syncTracks()
    }

    init {
        controls = createControls()
        root.add(controls, BorderLayout.SOUTH)

        sheetPanel = JPanel(BorderLayout()).apply {
            background = Color(0x12, 0x16, 0x1F)
            border = EmptyBorder(14, 14, 14, 14)
            preferredSize = Dimension(380, 0)
            isVisible = false
        }
        sheetContent = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = Color(0x12, 0x16, 0x1F)
        }
        val sheetScroll = JScrollPane(sheetContent).apply {
            border = null
            background = Color(0x12, 0x16, 0x1F)
            verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
            horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        }
        sheetPanel.add(sheetScroll, BorderLayout.CENTER)
        root.add(sheetPanel, BorderLayout.EAST)
        
        val mouseListener = object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) {
                lastMouseMoveTime = System.currentTimeMillis()
                if (!controlsVisible) setControlsVisibility(true)
            }
        }
        video.addMouseMotionListener(mouseListener)
        controls.addMouseMotionListener(mouseListener)
        
        video.addKeyListener(object : java.awt.event.KeyAdapter() {
            override fun keyPressed(e: java.awt.event.KeyEvent) {
                lastMouseMoveTime = System.currentTimeMillis()
                if (!controlsVisible) setControlsVisibility(true)
                when (e.keyCode) {
                    java.awt.event.KeyEvent.VK_ESCAPE -> {
                        if (isFullscreen) onToggleFullscreen() else onBack()
                    }
                    java.awt.event.KeyEvent.VK_BACK_SPACE -> onBack()
                    java.awt.event.KeyEvent.VK_SPACE -> {
                        paused = !paused
                        command("cycle pause")
                        updateUI()
                    }
                    java.awt.event.KeyEvent.VK_LEFT -> command("seek -10")
                    java.awt.event.KeyEvent.VK_RIGHT -> command("seek 10")
                    java.awt.event.KeyEvent.VK_UP -> {
                        val nextVol = (volumeSlider.value + 5).coerceAtMost(100)
                        EventQueue.invokeLater { volumeSlider.value = nextVol }
                    }
                    java.awt.event.KeyEvent.VK_DOWN -> {
                        val nextVol = (volumeSlider.value - 5).coerceAtLeast(0)
                        EventQueue.invokeLater { volumeSlider.value = nextVol }
                    }
                    java.awt.event.KeyEvent.VK_M -> {
                        muted = !muted
                        command("cycle mute")
                        updateUI()
                    }
                    java.awt.event.KeyEvent.VK_F -> onToggleFullscreen()
                    java.awt.event.KeyEvent.VK_Z -> toggleZoom()
                }
            }
        })
        video.isFocusable = true
        
        autoHideTimer.start()
        video.onPeerReady = { /* Handled in open() */ }
    }

    /** Opens one stream using an in-process libmpv context, never an external mpv.exe process. */
    fun open(
        url: String,
        title: String,
        headers: Map<String, String>,
        resumeAtMillis: Long,
        hasNext: Boolean,
        providerLanguage: String? = null
    ) {
        currentProviderLang = providerLanguage
        EventQueue.invokeLater {
            infoLabel.text = title
            nextBtn.isVisible = hasNext
            langBtn.isVisible = providerLanguage != null
            if (providerLanguage != null) langBtn.text = providerLanguage.uppercase()
        }
        if (released.get()) return
        resumeAtMs = resumeAtMillis.coerceAtLeast(0)
        status = "Caricamento MPV integrato…"
        Thread({
            val library = loadLibMpv()
            if (library == null) {
                val os = System.getProperty("os.name").lowercase()
                val isWin = os.contains("win")
                val isMac = os.contains("mac")
                
                val missingFile = when {
                    isWin -> "libmpv-2.dll"
                    isMac -> "libmpv.2.dylib"
                    else -> "libmpv.so.2"
                }

                val installCmd = when {
                    isMac -> "brew install mpv"
                    os.contains("linux") -> {
                        // Proviamo a suggerire apt come default per le distro comuni
                        "sudo apt update && sudo apt install libmpv2"
                    }
                    else -> null
                }

                val sb = StringBuilder()
                sb.append("<html><div style='text-align: center; color: #F3F5F8; font-family: sans-serif;'>")
                sb.append("<h2 style='color: #FF7900;'>Componente di riproduzione mancante</h2>")
                sb.append("<p>Per riprodurre i contenuti, StreamForge ha bisogno della libreria <b>$missingFile</b>.</p>")
                
                if (installCmd != null) {
                    sb.append("<p>Puoi installarla rapidamente aprendo il terminale e scrivendo:</p>")
                    sb.append("<code style='background: #29313E; padding: 4px 8px; border-radius: 4px; color: #3DDC84;'>$installCmd</code>")
                }
                
                sb.append("<p style='margin-top: 20px;'>Per maggiori informazioni, visita il sito ufficiale:</p>")
                sb.append("<a href='https://mpv.io/installation/' style='color: #3DDC84;'>mpv.io/installation</a>")
                sb.append("</div></html>")

                EventQueue.invokeLater { onUnavailable(sb.toString()) }
                return@Thread
            }
            val context = library.mpv_create()
            if (context == null) {
                EventQueue.invokeLater { onUnavailable("libmpv non ha creato il player.") }
                return@Thread
            }
            val hwnd = runCatching { Pointer.nativeValue(Native.getComponentPointer(video)) }.getOrNull()
            if (hwnd == null || released.get()) {
                library.mpv_terminate_destroy(context)
                return@Thread
            }
            // All options must be set before mpv_initialize.
            library.mpv_set_option_string(context, "wid", hwnd.toString())
            library.mpv_set_option_string(context, "config", "no")
            library.mpv_set_option_string(context, "force-window", "yes")
            library.mpv_set_option_string(context, "osc", "no")
            library.mpv_set_option_string(context, "cache", "yes")
            library.mpv_set_option_string(context, "cache-secs", "20")
            library.mpv_set_option_string(context, "network-timeout", "30")
            library.mpv_set_option_string(context, "sub-visibility", "no")
            library.mpv_set_option_string(context, "alang", "ita,it,eng,en")
            headers["User-Agent"]?.let { library.mpv_set_option_string(context, "user-agent", it) }
            headers["Referer"]?.let { library.mpv_set_option_string(context, "referrer", it) }
            if (library.mpv_initialize(context) < 0) {
                library.mpv_terminate_destroy(context)
                EventQueue.invokeLater { onUnavailable("libmpv non ha inizializzato il video.") }
                return@Thread
            }
            synchronized(this) { api = library; handle = context }
            command("loadfile \"${url.replace("\\", "\\\\").replace("\"", "\\\"")}\" replace")
            EventQueue.invokeLater { 
                if (!progressTimer.isRunning) progressTimer.start()
                updateUI()
                video.requestFocusInWindow()
            }
        }, "streamforge-libmpv-start").apply { isDaemon = true; start() }
    }

    /** Executes an MPV command against the current in-process context. */
    private fun command(value: String) {
        synchronized(this) { api?.let { currentApi -> handle?.let { currentApi.mpv_command_string(it, value) } } }
    }

    /** Reads a simple string property and releases MPV-owned memory immediately. */
    private fun property(name: String): String? = synchronized(this) {
        val currentApi = api ?: return@synchronized null
        val value = handle?.let { currentApi.mpv_get_property_string(it, name) } ?: return@synchronized null
        try { value.getString(0) } finally { currentApi.mpv_free(value) }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        progressTimer.stop()
        if (positionMs > 0) {
            onProgress(positionMs, durationMs)
        }
        synchronized(this) {
            handle?.let { current -> api?.mpv_terminate_destroy(current) }
            handle = null; api = null
        }
    }

    private data class TrackInfo(val id: Int, val title: String, val lang: String?)
}

/** Locates the bundled libmpv runtime without copying Nuvio source code or its bridge. */
private fun loadLibMpv(): LibMpvApi? {
    val os = System.getProperty("os.name").lowercase()
    val isWin = os.contains("win")
    val isMac = os.contains("mac")
    val libName = when {
        isWin -> "libmpv-2.dll"
        isMac -> "libmpv.2.dylib"
        else -> "libmpv.so.2"
    }
    
    val override = System.getenv("STREAMFORGE_LIBMPV_PATH")?.let(::File)
    
    // 1. Official Compose Desktop resources directory
    val composeResourcesDir = System.getProperty("compose.application.resources.dir")?.let { File(it) }
    val bundledLib = composeResourcesDir?.resolve(libName)
    
    // 2. Check in the same directory as the JAR (Standard for jpackage)
    val appDir = File(System.getProperty("user.dir"), "app")
    val jpackageLib = File(appDir, libName)
    
    // 3. Check in the resources directory (Alternative)
    val resourcesLib = File(appDir, "resources/$libName")
    
    // 4. Fallback for development (Relative to reference project)
    val localRuntime = if (isWin) {
        generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .map { it.resolve("NuvioDesktop-reference/composeApp/src/desktopMain/native/windows/runtime/libmpv-2.dll") }
            .firstOrNull(File::isFile)
    } else null
        
    // 5. Fallback for development in current project resources
    val currentResources = File("desktopApp/src/desktopMain/resources/$libName")
        
    val libFile = listOfNotNull(override, bundledLib, jpackageLib, resourcesLib, localRuntime, currentResources).firstOrNull(File::isFile)
    
    return try {
        if (libFile != null) {
            Native.load(libFile.absolutePath, LibMpvApi::class.java)
        } else {
            // Last resort: try to load from system path
            val sysName = when {
                isWin -> "mpv-2"
                isMac -> "mpv.2"
                else -> "mpv"
            }
            Native.load(sysName, LibMpvApi::class.java)
        }
    } catch (e: Exception) {
        null
    }
}
