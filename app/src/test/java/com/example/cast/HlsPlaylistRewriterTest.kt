package com.example.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistRewriterTest {
    private val base = "https://cdn.example.com/hls/stream/master.m3u8?token=abc"

    @Test
    fun rewritesVariantAndSegmentUrisAgainstRedirectBase() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-STREAM-INF:BANDWIDTH=1280000,RESOLUTION=1280x720
            720p/index.m3u8?x=1
            #EXTINF:6.0,
            segments/seg-001.ts
            https://other.cdn/abs.ts
        """.trimIndent()

        val result = HlsPlaylistRewriter.rewrite(playlist, base) { "PROXY($it)" }

        assertTrue(result.contains("PROXY(https://cdn.example.com/hls/stream/720p/index.m3u8?x=1)"))
        assertTrue(result.contains("PROXY(https://cdn.example.com/hls/stream/segments/seg-001.ts)"))
        assertTrue(result.contains("PROXY(https://other.cdn/abs.ts)"))
    }

    @Test
    fun rewritesUriAttributesInTags() {
        val playlist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="keys/key.bin",IV=0x1234
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-MEDIA:TYPE=AUDIO,URI="audio/it.m3u8",GROUP-ID="audio"
            #EXTINF:5,
            seg.ts
        """.trimIndent()

        val result = HlsPlaylistRewriter.rewrite(playlist, base) { "PROXY($it)" }

        assertTrue(result.contains("URI=\"PROXY(https://cdn.example.com/hls/stream/keys/key.bin)\""))
        assertTrue(result.contains("URI=\"PROXY(https://cdn.example.com/hls/stream/init.mp4)\""))
        assertTrue(result.contains("URI=\"PROXY(https://cdn.example.com/hls/stream/audio/it.m3u8)\""))
        assertTrue(result.contains("IV=0x1234"))
    }

    @Test
    fun detectsPlaylistsByUrlAndContentType() {
        assertTrue(HlsPlaylistRewriter.isPlaylistUrl("https://cdn.example.com/a/master.m3u8?x=1"))
        assertFalse(HlsPlaylistRewriter.isPlaylistUrl("https://cdn.example.com/a/segment.ts"))
        assertTrue(HlsPlaylistRewriter.isPlaylistContentType("application/vnd.apple.mpegurl"))
        assertTrue(HlsPlaylistRewriter.isPlaylistContentType("application/x-mpegURL"))
        assertFalse(HlsPlaylistRewriter.isPlaylistContentType("video/mp2t"))
    }

    @Test
    fun resolvesRelativeUris() {
        assertEquals(
            "https://cdn.example.com/hls/stream/segments/a.ts",
            HlsPlaylistRewriter.resolveUri(base, "segments/a.ts")
        )
        assertEquals(
            "https://cdn.example.com/hls/other/a.ts",
            HlsPlaylistRewriter.resolveUri(base, "../other/a.ts")
        )
    }
}
