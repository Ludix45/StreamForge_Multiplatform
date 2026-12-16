package com.example.cast

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalStreamProxyTest {
    private lateinit var upstream: HttpServer
    private lateinit var proxy: LocalStreamProxy
    private val recordedHeaders = mutableMapOf<String, String?>()

    @Volatile
    private var receivedRange: String? = null

    @Before
    fun setUp() {
        upstream = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        upstream.createContext("/master.m3u8") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
            val playlist = """
                #EXTM3U
                #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
                #EXTINF:4.0,
                seg1.ts
            """.trimIndent()
            val bytes = playlist.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        upstream.createContext("/seg1.ts") { exchange ->
            recordHeaders(exchange)
            val payload = ByteArray(4096) { it.toByte() }
            receivedRange = exchange.requestHeaders.getFirst("Range")
            val range = receivedRange
            if (range == "bytes=0-1023") {
                exchange.responseHeaders.add("Content-Type", "video/mp2t")
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("Content-Range", "bytes 0-1023/4096")
                exchange.sendResponseHeaders(206, 1024)
                exchange.responseBody.use { it.write(payload.copyOfRange(0, 1024)) }
            } else {
                exchange.responseHeaders.add("Content-Type", "video/mp2t")
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
        }
        upstream.createContext("/key.bin") { exchange ->
            recordHeaders(exchange)
            val key = ByteArray(16) { 7 }
            exchange.sendResponseHeaders(200, key.size.toLong())
            exchange.responseBody.use { it.write(key) }
        }
        upstream.start()

        proxy = LocalStreamProxy(
            upstream = OkHttpClient(),
            hostProvider = { "127.0.0.1" }
        )
    }

    private fun recordHeaders(exchange: HttpExchange) {
        synchronized(recordedHeaders) {
            recordedHeaders["User-Agent"] = exchange.requestHeaders.getFirst("User-Agent")
            recordedHeaders["Referer"] = exchange.requestHeaders.getFirst("Referer")
        }
    }

    @After
    fun tearDown() {
        proxy.stop()
        upstream.stop(0)
    }

    @Test
    fun registersOnlyWhenLocalHostIsAvailable() {
        val noHostProxy = LocalStreamProxy(OkHttpClient(), hostProvider = { null })
        assertNull(noHostProxy.registerStream("http://example.com/a.m3u8", emptyMap()))
        noHostProxy.stop()

        val url = proxy.registerStream("http://127.0.0.1:${upstream.address.port}/master.m3u8", mapOf("Referer" to "https://vixcloud.co/", "User-Agent" to "TestUA"))
        assertNotNull(url)
        assertTrue(url!!.startsWith("http://127.0.0.1:${proxy.port}/stream/"))
    }

    @Test
    fun proxiesManifestWithHeadersAndRewritesSegmentsAndKeys() {
        val master = "http://127.0.0.1:${upstream.address.port}/master.m3u8"
        val proxyUrl = proxy.registerStream(
            master,
            mapOf("Referer" to "https://vixcloud.co/", "User-Agent" to "TestUA")
        )!!

        val response = OkHttpClient().newCall(Request.Builder().url(proxyUrl).build()).execute()
        val body = response.use { it.body!!.string() }

        assertEquals(200, response.code)
        assertTrue(body.contains("/stream/"))
        assertTrue(body.contains("url=http%3A%2F%2F127.0.0.1"))

        // Fetch the rewritten segment and verify the headers were injected.
        val segLine = body.lines().first { it.startsWith("http://") && it.contains("seg1.ts") }
        val segResponse = OkHttpClient().newCall(Request.Builder().url(segLine).build()).execute()
        val segBytes = segResponse.use { it.body!!.bytes() }

        assertEquals(200, segResponse.code)
        assertEquals(4096, segBytes.size)
        assertEquals("https://vixcloud.co/", recordedHeaders["Referer"])
        assertEquals("TestUA", recordedHeaders["User-Agent"])

        // Fetch the rewritten key URI and verify header injection there too.
        val keyUrl = Regex("URI=\"(http://[^\"]+)\"").find(body)!!.groupValues[1]
        val keyResponse = OkHttpClient().newCall(Request.Builder().url(keyUrl).build()).execute()
        keyResponse.use { assertArrayEquals(ByteArray(16) { 7 }, it.body!!.bytes()) }
        assertEquals("https://vixcloud.co/", recordedHeaders["Referer"])
    }

    @Test
    fun forwardsRangeRequestsForSegments() {
        val master = "http://127.0.0.1:${upstream.address.port}/master.m3u8"
        val proxyUrl = proxy.registerStream(master, mapOf("Referer" to "https://vixcloud.co/"))!!
        val manifest = OkHttpClient().newCall(Request.Builder().url(proxyUrl).build()).execute().use {
            it.body!!.string()
        }
        val segUrl = manifest.lines().first { it.startsWith("http://") && it.contains("seg1.ts") }

        val response = OkHttpClient().newCall(
            Request.Builder().url(segUrl).header("Range", "bytes=0-1023").build()
        ).execute()
        val bytes = response.use { it.body!!.bytes() }

        assertEquals(206, response.code)
        assertEquals("bytes 0-1023/4096", response.header("Content-Range"))
        assertEquals(1024, bytes.size)
        assertEquals("bytes=0-1023", receivedRange)
    }

    @Test
    fun rejectsUnknownTokensAndInvalidUrls() {
        val client = OkHttpClient()
        val invalid = proxy.registerStream("not a url", emptyMap())
        assertNotNull(invalid)

        val unknown = client.newCall(Request.Builder().url("http://127.0.0.1:${proxy.port}/stream/nope?url=https%3A%2F%2Fexample.com%2Fa.m3u8").build()).execute()
        assertEquals(404, unknown.code)
        unknown.close()

        val bad = client.newCall(Request.Builder().url(invalid!!).build()).execute()
        assertEquals(400, bad.code)
        bad.close()
    }

    @Test
    fun healthEndpointWorks() {
        val url = proxy.registerStream("http://127.0.0.1:${upstream.address.port}/master.m3u8", emptyMap())!!
        val base = url.substringBefore("/stream/")
        val response = OkHttpClient().newCall(Request.Builder().url("$base/health").build()).execute()
        val body = response.use { it.body!!.string() }
        assertEquals(200, response.code)
        assertEquals("ok", body)
    }
}
