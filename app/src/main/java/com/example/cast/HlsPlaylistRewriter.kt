package com.example.cast

import java.net.URI

/**
 * Rewrites every URI inside an HLS playlist so that manifests, keys, init segments
 * and media segments are fetched through [LocalStreamProxy]. This is what lets the
 * TV receive the required HTTP headers even though Cast's Default Media Receiver
 * has no way to set custom headers itself.
 */
object HlsPlaylistRewriter {
    private val URI_ATTRIBUTE_REGEX = Regex("""URI="([^"]*)"""", RegexOption.IGNORE_CASE)

    fun isPlaylistUrl(url: String): Boolean {
        val path = try {
            URI(url).path ?: url.substringBefore('?')
        } catch (e: Exception) {
            url.substringBefore('?')
        }
        val lower = path.lowercase()
        return lower.endsWith(".m3u8") || lower.endsWith(".m3u") || lower.endsWith(".m3u8/")
    }

    fun isPlaylistContentType(contentType: String?): Boolean {
        val ct = contentType?.lowercase() ?: return false
        return ct.contains("mpegurl") || ct.contains("m3u")
    }

    fun resolveUri(baseUrl: String, reference: String): String {
        val ref = reference.trim()
        if (ref.isEmpty()) return ref
        return try {
            URI(baseUrl).resolve(ref).toString()
        } catch (e: Exception) {
            ref
        }
    }

    fun rewrite(playlist: String, baseUrl: String, proxyUrlFor: (String) -> String): String {
        val newline = if (playlist.contains("\r\n")) "\r\n" else "\n"
        val lines = playlist.split(Regex("\r?\n"))
        val rewritten = lines.map { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> rawLine
                line.startsWith("#") -> URI_ATTRIBUTE_REGEX.replace(rawLine) { match ->
                    val reference = match.groupValues[1]
                    if (reference.isBlank()) {
                        match.value
                    } else {
                        "URI=\"${proxyUrlFor(resolveUri(baseUrl, reference))}\""
                    }
                }
                else -> proxyUrlFor(resolveUri(baseUrl, line))
            }
        }
        return rewritten.joinToString(newline)
    }
}
