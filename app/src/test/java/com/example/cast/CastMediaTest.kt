package com.example.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastMediaTest {
    @Test
    fun recognizesHlsStreamsIncludingVixcloudUrlsWithoutExtension() {
        assertTrue(CastMedia.isHls("https://vixcloud.co/playlist/12345?token=abc&expires=999"))
        assertTrue(CastMedia.isHls("https://cdn.example.com/video/master.m3u8?x=1"))
        assertFalse(CastMedia.isHls("https://cdn.example.com/video/movie.mp4?x=1"))
    }

    @Test
    fun selectsCastContentType() {
        assertEquals(CastMedia.HLS_CONTENT_TYPE, CastMedia.contentType("https://cdn.example.com/master.m3u8"))
        assertEquals(CastMedia.MP4_CONTENT_TYPE, CastMedia.contentType("https://cdn.example.com/movie.mp4"))
    }
}
