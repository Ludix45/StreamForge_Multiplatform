package com.example.cast

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address

/** Resolves the IPv4 address the TV has to use to reach the local proxy. */
object AndroidLocalNetwork {
    fun findLocalIpv4(context: Context): String? {
        val fallback = { LocalNetwork.findLocalIpv4Address() }
        return try {
            val connectivityManager =
                context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return fallback()
            val network = connectivityManager.activeNetwork ?: return fallback()
            val linkProperties = connectivityManager.getLinkProperties(network) ?: return fallback()
            val address = linkProperties.linkAddresses
                ?.map { it.address }
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
            address?.hostAddress ?: fallback()
        } catch (e: Exception) {
            fallback()
        }
    }
}
