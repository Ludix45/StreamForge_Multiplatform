package com.example.cast

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Small HTTP server running on the phone. It fetches HLS manifests/segments from
 * the upstream provider with the headers required by that provider and serves a
 * rewritten playlist to the TV on the local network.
 *
 * It deliberately depends only on the JVM + OkHttp so it can be exercised by
 * plain JVM unit tests.
 */
class LocalStreamProxy(
    private val upstream: OkHttpClient = OkHttpClient.Builder().build(),
    private val hostProvider: () -> String? = { LocalNetwork.findLocalIpv4Address() }
) : Closeable {

    private data class HttpRequest(val method: String, val target: String, val headers: Map<String, String>)

    private val tokens = ConcurrentHashMap<String, Map<String, String>>()
    private val lock = Any()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    var port: Int = 0
        private set

    /**
     * Registers an upstream URL (and its provider headers) and returns the local
     * URL the TV should load. Returns null when the phone has no usable local IP.
     */
    fun registerStream(url: String, headers: Map<String, String>): String? {
        if (!ensureStarted()) return null
        val host = hostProvider()?.takeIf { it.isNotBlank() } ?: return null
        val token = UUID.randomUUID().toString().replace("-", "")
        tokens[token] = headers.toMap()
        return buildProxyUrl(host, port, token, url)
    }

    fun clearStreams() {
        tokens.clear()
    }

    fun isRunning(): Boolean = serverSocket?.isClosed == false

    private fun ensureStarted(): Boolean = synchronized(lock) {
        if (serverSocket?.isClosed == false) return true
        return try {
            val socket = ServerSocket(0, 32, InetAddress.getByName("0.0.0.0"))
            port = socket.localPort
            serverSocket = socket
            executor = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "StreamForgeProxyWorker").apply { isDaemon = true }
            }
            Thread({ acceptLoop(socket) }, "StreamForgeProxyAccept").apply {
                isDaemon = true
            }.start()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            try {
                val client = server.accept()
                val workers = executor
                if (workers != null && !workers.isShutdown) {
                    workers.execute { handleClient(client) }
                } else {
                    client.close()
                }
            } catch (e: SocketException) {
                break
            } catch (e: Exception) {
                // Keep accepting connections after a transient error.
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 20_000
                val output = BufferedOutputStream(client.getOutputStream())
                val request = readRequest(client.getInputStream()) ?: return
                val (method, target, requestHeaders) = request

                if (method == "OPTIONS") {
                    writeSimple(
                        output,
                        204,
                        "No Content",
                        mapOf(
                            "Access-Control-Allow-Origin" to "*",
                            "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
                            "Access-Control-Allow-Headers" to "Range"
                        ),
                        ByteArray(0),
                        headOnly = true
                    )
                    return
                }
                if (method != "GET" && method != "HEAD") {
                    writeSimple(
                        output,
                        405,
                        "Method Not Allowed",
                        mapOf("Allow" to "GET, HEAD, OPTIONS"),
                        "Method not allowed".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }
                if (target == "/health") {
                    writeSimple(
                        output,
                        200,
                        "OK",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "ok".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }

                val parsed = ("http://localhost$target").toHttpUrlOrNull()
                if (parsed == null || parsed.pathSegments.size < 2 || parsed.pathSegments[0] != "stream") {
                    writeSimple(
                        output,
                        404,
                        "Not Found",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "Not found".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }
                val token = parsed.pathSegments[1]
                val providerHeaders = tokens[token]
                if (providerHeaders == null) {
                    writeSimple(
                        output,
                        404,
                        "Not Found",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "Unknown stream token".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }
                val upstreamUrl = parsed.queryParameter("url")
                if (upstreamUrl.isNullOrBlank()) {
                    writeSimple(
                        output,
                        400,
                        "Bad Request",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "Missing url parameter".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }
                val parsedUpstream = upstreamUrl.toHttpUrlOrNull()
                if (parsedUpstream == null || (parsedUpstream.scheme != "http" && parsedUpstream.scheme != "https")) {
                    writeSimple(
                        output,
                        400,
                        "Bad Request",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "Invalid url parameter".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }

                val requestBuilder = Request.Builder().url(parsedUpstream).get()
                providerHeaders.forEach { (key, value) ->
                    if (!key.equals("Range", ignoreCase = true) && !key.equals("Accept-Encoding", ignoreCase = true)) {
                        requestBuilder.header(key, value)
                    }
                }
                requestBuilder.header("Accept-Encoding", "identity")
                requestHeaders["range"]?.takeIf { it.isNotBlank() }?.let {
                    requestBuilder.header("Range", it)
                }

                val response = try {
                    upstream.newCall(requestBuilder.build()).execute()
                } catch (e: Exception) {
                    writeSimple(
                        output,
                        502,
                        "Bad Gateway",
                        mapOf("Content-Type" to "text/plain; charset=utf-8"),
                        "Upstream error: ${e.message ?: "unknown"}".toByteArray(Charsets.UTF_8),
                        headOnly = method == "HEAD"
                    )
                    return
                }

                response.use { resp ->
                    val finalUrl = resp.request.url.toString()
                    val contentType = resp.header("Content-Type")
                    val looksLikePlaylist = HlsPlaylistRewriter.isPlaylistContentType(contentType) ||
                        HlsPlaylistRewriter.isPlaylistUrl(finalUrl) ||
                        HlsPlaylistRewriter.isPlaylistUrl(upstreamUrl) ||
                        bodyStartsWithExtM3u(resp)

                    if (looksLikePlaylist) {
                        val bodyText = resp.body?.string() ?: ""
                        if (resp.isSuccessful) {
                            val publicHost = requestHeaders["host"]?.takeIf { it.isNotBlank() }
                                ?: "${hostProvider() ?: "127.0.0.1"}:$port"
                            val base = "http://$publicHost"
                            val rewritten = HlsPlaylistRewriter.rewrite(bodyText, finalUrl) { resolved ->
                                "$base/stream/$token?url=${encodeUrl(resolved)}"
                            }
                            val bytes = rewritten.toByteArray(Charsets.UTF_8)
                            writeSimple(
                                output,
                                resp.code,
                                resp.message.ifBlank { "OK" },
                                mapOf(
                                    "Content-Type" to "application/vnd.apple.mpegurl",
                                    "Cache-Control" to "no-store",
                                    "Access-Control-Allow-Origin" to "*"
                                ),
                                bytes,
                                headOnly = method == "HEAD"
                            )
                        } else {
                            writeSimple(
                                output,
                                resp.code,
                                resp.message.ifBlank { "Error" },
                                mapOf(
                                    "Content-Type" to (contentType ?: "text/plain; charset=utf-8"),
                                    "Access-Control-Allow-Origin" to "*"
                                ),
                                bodyText.toByteArray(Charsets.UTF_8),
                                headOnly = method == "HEAD"
                            )
                        }
                    } else {
                        val body = resp.body
                        val headers = mutableMapOf<String, String>()
                        contentType?.let { headers["Content-Type"] = it }
                        resp.header("Accept-Ranges")?.let { headers["Accept-Ranges"] = it }
                        resp.header("Content-Range")?.let { headers["Content-Range"] = it }
                        resp.header("Last-Modified")?.let { headers["Last-Modified"] = it }
                        resp.header("ETag")?.let { headers["ETag"] = it }
                        headers["Access-Control-Allow-Origin"] = "*"

                        val contentLength = body?.contentLength()?.takeIf { it >= 0 }
                        val head = buildString {
                            append("HTTP/1.1 ${resp.code} ${resp.message.ifBlank { "OK" }}\r\n")
                            headers.forEach { (key, value) -> append("$key: $value\r\n") }
                            if (contentLength != null) append("Content-Length: $contentLength\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        output.write(head.toByteArray(Charsets.UTF_8))
                        if (method != "HEAD" && body != null) {
                            body.byteStream().use { source ->
                                source.copyTo(output, 16 * 1024)
                            }
                        }
                        output.flush()
                    }
                }
            } catch (e: Exception) {
                // The TV may close a connection while switching quality/episode.
            }
        }
    }

    private fun bodyStartsWithExtM3u(response: okhttp3.Response): Boolean {
        return try {
            val source = response.body?.source() ?: return false
            val peeked = source.peek()
            val prefix = ByteArray(7)
            val read = peeked.read(prefix, 0, prefix.size)
            read == prefix.size && String(prefix, Charsets.UTF_8) == "#EXTM3U"
        } catch (e: Exception) {
            false
        }
    }

    private fun readRequest(input: InputStream): HttpRequest? {
        val buffer = ByteArrayOutputStream()
        var lastFour = 0
        while (buffer.size() < 64 * 1024) {
            val byte = input.read()
            if (byte == -1) return null
            buffer.write(byte)
            lastFour = (lastFour shl 8) or byte
            if (lastFour == 0x0D0A0D0A) break
        }
        val text = String(buffer.toByteArray(), Charsets.UTF_8)
        val lines = text.split("\r\n")
        val requestLine = lines.firstOrNull()?.trim().orEmpty()
        if (requestLine.isEmpty()) return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val headers = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            if (line.isEmpty()) continue
            val separator = line.indexOf(':')
            if (separator > 0) {
                headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }
        }
        return HttpRequest(parts[0].uppercase(), parts[1], headers)
    }

    private fun writeSimple(
        output: OutputStream,
        status: Int,
        message: String,
        headers: Map<String, String>,
        body: ByteArray,
        headOnly: Boolean
    ) {
        val head = buildString {
            append("HTTP/1.1 $status $message\r\n")
            headers.forEach { (key, value) -> append("$key: $value\r\n") }
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.UTF_8))
        if (!headOnly && body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    private fun buildProxyUrl(host: String, port: Int, token: String, targetUrl: String): String {
        return "http://$host:$port/stream/$token?url=${encodeUrl(targetUrl)}"
    }

    private fun encodeUrl(url: String): String = URLEncoder.encode(url, "UTF-8")

    override fun close() {
        stop()
    }

    fun stop() {
        synchronized(lock) {
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
            try {
                executor?.shutdownNow()
            } catch (_: Exception) {
            }
            executor = null
            tokens.clear()
        }
    }
}

/** Finds the LAN IPv4 address of the current device without Android dependencies. */
object LocalNetwork {
    fun findLocalIpv4Address(): String? {
        return try {
            val interfaces = java.util.Collections.list(NetworkInterface.getNetworkInterfaces())
            val sorted = interfaces
                .filter { it.isUp && !it.isLoopback }
                .sortedByDescending { network ->
                    val name = network.name.lowercase()
                    if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en")) 2 else 1
                }
            val addresses = sorted.flatMap { java.util.Collections.list(it.inetAddresses) }
            addresses
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}
