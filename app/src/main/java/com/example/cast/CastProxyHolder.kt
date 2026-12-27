package com.example.cast

import android.content.Context
import com.example.data.network.HttpClient

/**
 * Holds the single local proxy instance used while a Cast session is active and
 * provides the HTTP headers required by each provider.
 */
object CastProxyHolder {
    @Volatile
    private var proxy: LocalStreamProxy? = null

    fun headersForProvider(provider: String): Map<String, String> {
        val referer = if (provider.lowercase().contains("community")) {
            "https://vixcloud.co/"
        } else {
            "https://animeunity.so/"
        }
        return mapOf(
            "User-Agent" to HttpClient.USER_AGENT,
            "Referer" to referer
        )
    }

    fun proxyUrlFor(context: Context, streamUrl: String, provider: String): String? {
        val appContext = context.applicationContext
        val current = proxy ?: LocalStreamProxy(
            upstream = HttpClient.client,
            hostProvider = { AndroidLocalNetwork.findLocalIpv4(appContext) }
        ).also { proxy = it }
        return current.registerStream(streamUrl, headersForProvider(provider))
    }

    fun stop() {
        val current = proxy
        proxy = null
        try {
            current?.stop()
        } catch (_: Exception) {
        }
    }
}
