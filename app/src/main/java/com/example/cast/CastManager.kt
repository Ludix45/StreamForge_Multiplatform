package com.example.cast

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.mediarouter.app.MediaRouteChooserDialog
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** Everything needed to start playback of the current stream on a TV. */
data class CastRequest(
    val streamUrl: String,
    val provider: String,
    val title: String,
    val subtitle: String?,
    val positionMs: Long
)

/** Coordinates Cast sessions and DLNA playback on the TV's built-in player. */
object CastManager {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var castContext: CastContext? = null

    private var listenerRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dlnaExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "StreamForgeDlna").apply { isDaemon = true }
    }
    private val dlnaClient = DlnaClient()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _sessionId = MutableStateFlow<String?>(null)
    val sessionId: StateFlow<String?> = _sessionId.asStateFlow()

    private val _dlnaActive = MutableStateFlow(false)
    val dlnaActive: StateFlow<Boolean> = _dlnaActive.asStateFlow()

    @Volatile
    private var activeDlnaDevice: DlnaDevice? = null

    @Volatile
    private var activeDlnaRequest: CastRequest? = null

    /**
     * When true the original stream URL is sent straight to the TV. The TV then
     * downloads the stream by itself and the phone can be disconnected or turned
     * off. Works only when the provider does not require custom HTTP headers.
     */
    @Volatile
    private var directLink: Boolean = false

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) {
            handleConnected(session)
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            handleConnected(session)
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            handleDisconnected()
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            notifyError("Connessione alla TV non riuscita")
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            notifyError("Riconnessione alla TV non riuscita")
        }

        override fun onSessionEnding(session: CastSession) {}
        override fun onSessionStarting(session: CastSession) {}
        override fun onSessionResuming(session: CastSession, sessionId: String) {}
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
    }

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (castContext == null) {
            val ctx = runCatching { CastContext.getSharedInstance(app) }.getOrNull() ?: return
            castContext = ctx
            if (!listenerRegistered) {
                val registered = runCatching {
                    ctx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                }.isSuccess
                listenerRegistered = registered
            }
        }
        refreshStateFromCurrentSession()
    }

    private fun refreshStateFromCurrentSession() {
        val current = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
        if (current != null) {
            handleConnected(current)
        } else if (castContext != null) {
            handleDisconnected()
        }
    }

    private fun handleConnected(session: CastSession) {
        if (_dlnaActive.value) {
            stopActiveDlna(sendStop = true)
        }
        _connected.value = true
        _sessionId.value = session.sessionId ?: ""
        if (!directLink) {
            appContext?.let { CastProxyService.start(it) }
        }
    }

    private fun handleDisconnected() {
        _connected.value = false
        _sessionId.value = null
        if (!_dlnaActive.value) {
            stopLocalProxy()
        }
    }

    private fun stopLocalProxy() {
        CastProxyHolder.stop()
        appContext?.let { CastProxyService.stop(it) }
    }

    fun isAvailable(): Boolean = castContext != null

    /**
     * Scans DLNA renderers and, when available, offers Google Cast. [request] is
     * sent directly when the user picks a DLNA TV, while Cast starts loading as
     * soon as the Cast session is established.
     */
    fun showDeviceChooser(
        activity: Activity,
        request: CastRequest,
        direct: Boolean = false
    ): Boolean {
        directLink = direct
        init(activity)
        val applicationContext = activity.applicationContext
        notifyInfo(if (direct) "Ricerca TV (link diretto)..." else "Ricerca TV sulla rete...")
        dlnaExecutor.execute {
            val multicastLock = acquireMulticastLock(applicationContext)
            val dlnaDevices = try {
                DlnaDiscovery().discover()
            } catch (e: Exception) {
                emptyList()
            } finally {
                runCatching { multicastLock?.release() }
            }
            mainHandler.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                val castAvailable = castContext != null
                if (dlnaDevices.isEmpty()) {
                    if (castAvailable) {
                        showCastChooser(activity)
                    } else {
                        notifyError("Nessuna TV trovata sulla rete (Cast o DLNA)")
                    }
                } else {
                    val labels = mutableListOf<String>()
                    val actions = mutableListOf<() -> Unit>()
                    if (castAvailable) {
                        labels.add("Google Cast (Chromecast / Android TV)")
                        actions.add { showCastChooser(activity) }
                    }
                    dlnaDevices.forEach { device ->
                        labels.add(device.friendlyName)
                        actions.add { playDlna(device, request) }
                    }
                    AlertDialog.Builder(activity)
                        .setTitle("Scegli TV")
                        .setItems(labels.toTypedArray()) { _, index ->
                            actions.getOrNull(index)?.invoke()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
        }
        return true
    }

    private fun showCastChooser(activity: Activity) {
        val ctx = castContext ?: run {
            notifyError("Trasmissione Cast non disponibile su questo dispositivo")
            return
        }
        try {
            val selector = ctx.mergedSelector ?: run {
                notifyError("Trasmissione Cast non disponibile")
                return
            }
            val dialog = MediaRouteChooserDialog(activity)
            dialog.routeSelector = selector
            dialog.show()
        } catch (e: Exception) {
            notifyError("Trasmissione Cast non disponibile")
        }
    }

    private fun acquireMulticastLock(context: Context): android.net.wifi.WifiManager.MulticastLock? {
        return try {
            val wifi = context.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            wifi?.createMulticastLock("streamforge_dlna")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Loads [streamUrl] on the currently connected Cast session using the local
     * header-injecting proxy. Returns true when the load request was dispatched.
     */
    fun load(
        streamUrl: String,
        provider: String,
        title: String,
        subtitle: String?,
        positionMs: Long
    ): Boolean {
        val ctx = castContext ?: return false
        val session = ctx.sessionManager.currentCastSession ?: return false
        val applicationContext = appContext ?: return false
        val client = session.remoteMediaClient ?: return false
        val targetUrl = if (directLink) {
            streamUrl
        } else {
            val proxyUrl = CastProxyHolder.proxyUrlFor(applicationContext, streamUrl, provider)
            if (proxyUrl == null) {
                notifyError("Impossibile avviare il proxy di streaming: controlla la connessione Wi-Fi")
                return false
            }
            proxyUrl
        }
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
            if (!subtitle.isNullOrBlank()) {
                putString(MediaMetadata.KEY_SUBTITLE, subtitle)
            }
        }
        val mediaInfo = MediaInfo.Builder(targetUrl)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(CastMedia.contentType(streamUrl))
            .setMetadata(metadata)
            .build()
        val request = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .setAutoplay(true)
            .setCurrentTime(positionMs.coerceAtLeast(0L))
            .build()
        return try {
            client.load(request).setResultCallback { result ->
                if (result.status.isSuccess.not()) {
                    notifyError("Invio alla TV non riuscito: ${result.status.statusMessage ?: result.status.statusCode}")
                }
            }
            true
        } catch (e: Exception) {
            notifyError("Invio alla TV non riuscito")
            false
        }
    }

    private fun playDlna(device: DlnaDevice, request: CastRequest) {
        val app = appContext ?: return
        val useDirect = directLink
        var proxyUrl: String? = null
        if (!useDirect) {
            proxyUrl = CastProxyHolder.proxyUrlFor(app, request.streamUrl, request.provider)
            if (proxyUrl == null) {
                notifyError("Impossibile avviare il proxy di streaming: controlla la connessione Wi-Fi")
                return
            }
        }
        stopActiveDlna(sendStop = true)
        if (_connected.value) {
            runCatching { castContext?.sessionManager?.endCurrentSession(true) }
            _connected.value = false
            _sessionId.value = null
        }
        activeDlnaDevice = device
        activeDlnaRequest = request
        _dlnaActive.value = true
        if (!useDirect) {
            CastProxyService.start(app)
        } else {
            stopLocalProxy()
        }
        dlnaExecutor.execute {
            try {
                if (useDirect) {
                    try {
                        dlnaClient.playMedia(
                            device = device,
                            mediaUrl = request.streamUrl,
                            title = request.title,
                            mimeType = CastMedia.contentType(request.streamUrl),
                            positionMs = request.positionMs
                        )
                    } catch (directError: Exception) {
                        // The TV refused the direct URL (often a provider header
                        // check). Fall back to the local proxy so playback starts.
                        val fallbackUrl = CastProxyHolder.proxyUrlFor(app, request.streamUrl, request.provider)
                            ?: throw directError
                        directLink = false
                        CastProxyService.start(app)
                        runCatching { dlnaClient.stop(device) }
                        dlnaClient.playMedia(
                            device = device,
                            mediaUrl = fallbackUrl,
                            title = request.title,
                            mimeType = CastMedia.contentType(request.streamUrl),
                            positionMs = request.positionMs
                        )
                        notifyInfo("Link diretto rifiutato dalla TV: uso il proxy del telefono")
                    }
                } else {
                    dlnaClient.playMedia(
                        device = device,
                        mediaUrl = proxyUrl!!,
                        title = request.title,
                        mimeType = CastMedia.contentType(request.streamUrl),
                        positionMs = request.positionMs
                    )
                }
                mainHandler.post {
                    Toast.makeText(app, "Riproduzione avviata su ${device.friendlyName}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                if (activeDlnaDevice === device) {
                    activeDlnaDevice = null
                    activeDlnaRequest = null
                    _dlnaActive.value = false
                    if (!_connected.value) stopLocalProxy()
                }
                notifyError("Invio alla TV non riuscito: ${e.message ?: "errore DLNA"}")
            }
        }
    }

    /** Updates the media when the current episode/URL changes while DLNA is playing. */
    fun updateDlna(request: CastRequest) {
        val app = appContext ?: return
        val device = activeDlnaDevice ?: return
        if (!_dlnaActive.value) return
        val direct = directLink
        val mediaUrl = if (direct) {
            request.streamUrl
        } else {
            val proxyUrl = CastProxyHolder.proxyUrlFor(app, request.streamUrl, request.provider)
            if (proxyUrl == null) {
                notifyError("Impossibile aggiornare lo streaming sulla TV")
                return
            }
            proxyUrl
        }
        activeDlnaRequest = request
        dlnaExecutor.execute {
            try {
                try {
                    dlnaClient.playMedia(
                        device = device,
                        mediaUrl = mediaUrl,
                        title = request.title,
                        mimeType = CastMedia.contentType(request.streamUrl),
                        positionMs = request.positionMs
                    )
                } catch (firstError: Exception) {
                    runCatching { dlnaClient.stop(device) }
                    if (direct) {
                        try {
                            dlnaClient.playMedia(
                                device = device,
                                mediaUrl = request.streamUrl,
                                title = request.title,
                                mimeType = CastMedia.contentType(request.streamUrl),
                                positionMs = request.positionMs
                            )
                        } catch (directError: Exception) {
                            val fallbackUrl = CastProxyHolder.proxyUrlFor(app, request.streamUrl, request.provider)
                                ?: throw directError
                            directLink = false
                            CastProxyService.start(app)
                            dlnaClient.playMedia(
                                device = device,
                                mediaUrl = fallbackUrl,
                                title = request.title,
                                mimeType = CastMedia.contentType(request.streamUrl),
                                positionMs = request.positionMs
                            )
                            notifyInfo("Link diretto rifiutato dalla TV: uso il proxy del telefono")
                        }
                    } else {
                        throw firstError
                    }
                }
            } catch (e: Exception) {
                notifyError("Aggiornamento della TV non riuscito: ${e.message ?: "errore DLNA"}")
            }
        }
    }

    private fun stopActiveDlna(sendStop: Boolean): Boolean {
        val device = activeDlnaDevice
        val hadDlna = device != null || _dlnaActive.value
        activeDlnaDevice = null
        activeDlnaRequest = null
        _dlnaActive.value = false
        if (sendStop && device != null) {
            dlnaExecutor.execute { runCatching { dlnaClient.stop(device) } }
        }
        return hadDlna
    }

    /** Stops Cast/DLNA playback and the local proxy (used by the notification action). */
    fun stopTvPlayback() {
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
        _connected.value = false
        _sessionId.value = null
        stopActiveDlna(sendStop = true)
        stopLocalProxy()
    }

    private fun notifyError(message: String) {
        mainHandler.post {
            appContext?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
        }
    }

    private fun notifyInfo(message: String) {
        mainHandler.post {
            appContext?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
        }
    }
}
