package com.example.cast

/** Pure helpers used to build the Cast load request (kept testable on the JVM). */
object CastMedia {
    const val HLS_CONTENT_TYPE = "application/x-mpegURL"
    const val MP4_CONTENT_TYPE = "video/mp4"

    /**
     * Most providers expose HLS playlists whose URL does not end in .m3u8
     * (e.g. vixcloud), while the direct fallback files are MP4 URLs.
     */
    fun isHls(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains(".mp4")) return false
        if (lower.contains(".m3u8") || lower.contains(".m3u") || lower.contains("vixcloud")) return true
        return true
    }

    fun contentType(url: String): String = if (isHls(url)) HLS_CONTENT_TYPE else MP4_CONTENT_TYPE
}
