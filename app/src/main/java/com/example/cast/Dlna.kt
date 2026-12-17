package com.example.cast

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** A DLNA/UPnP MediaRenderer discovered on the local network. */
data class DlnaDevice(
    val friendlyName: String,
    val location: String,
    val controlUrl: String,
    val serviceType: String,
    val manufacturer: String? = null,
    val modelName: String? = null
)

object DlnaXml {
    fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    fun buildDidlLite(title: String, url: String, mimeType: String): String {
        val safeTitle = escape(title.ifBlank { "StreamForge" })
        val safeUrl = escape(url)
        val safeType = escape(mimeType.ifBlank { "video/mp4" })
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"1\" parentID=\"0\" restricted=\"1\">" +
            "<dc:title>$safeTitle</dc:title>" +
            "<upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$safeType:*\">$safeUrl</res>" +
            "</item></DIDL-Lite>"
    }

    fun formatTime(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}

object DlnaDescriptionParser {
    fun parse(locationUrl: String, xml: String): DlnaDevice? {
        return try {
            val document = parseXml(xml)
            val friendlyName = firstText(document, "friendlyName")?.trim()?.takeIf { it.isNotEmpty() }
            val manufacturer = firstText(document, "manufacturer")?.trim()?.takeIf { it.isNotEmpty() }
            val modelName = firstText(document, "modelName")?.trim()?.takeIf { it.isNotEmpty() }

            val avTransport = elementsByLocalName(document, "service").firstOrNull { service ->
                firstText(service, "serviceType")?.contains("AVTransport", ignoreCase = true) == true
            } ?: return null

            val serviceType = firstText(avTransport, "serviceType")?.trim().orEmpty()
            val rawControlUrl = firstText(avTransport, "controlURL")?.trim().orEmpty()
            if (serviceType.isEmpty() || rawControlUrl.isEmpty()) return null

            val controlUrl = try {
                URI(locationUrl).resolve(rawControlUrl).toString()
            } catch (e: Exception) {
                rawControlUrl
            }

            DlnaDevice(
                friendlyName = friendlyName ?: modelName ?: "TV DLNA",
                location = locationUrl,
                controlUrl = controlUrl,
                serviceType = serviceType,
                manufacturer = manufacturer,
                modelName = modelName
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun parseXml(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        runCatching { factory.isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        return builder.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun elementsByLocalName(root: Node, name: String): List<Element> {
        val result = mutableListOf<Element>()
        fun visit(node: Node) {
            if (node is Element) {
                val local = node.localName ?: node.nodeName
                if (local.equals(name, ignoreCase = true) || node.nodeName.equals(name, ignoreCase = true)) {
                    result.add(node)
                }
            }
            val children = node.childNodes ?: return
            for (index in 0 until children.length) {
                visit(children.item(index))
            }
        }
        visit(root)
        return result
    }

    private fun firstText(root: Node, name: String): String? {
        return elementsByLocalName(root, name).firstOrNull()?.textContent
    }
}

/** Discovers UPnP AVTransport renderers (LG webOS, Samsung, Android TV boxes, etc.). */
class DlnaDiscovery(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build(),
    private val searchTimeoutMs: Int = 3000
) {
    fun discover(): List<DlnaDevice> {
        val locations = discoverLocations()
        if (locations.isEmpty()) return emptyList()
        return locations.mapNotNull { location ->
            try {
                val request = Request.Builder().url(location).get().build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@mapNotNull null
                    val xml = response.body?.string() ?: return@mapNotNull null
                    DlnaDescriptionParser.parse(location, xml)
                }
            } catch (e: Exception) {
                null
            }
        }.distinctBy { it.controlUrl }
    }

    fun discoverLocations(): List<String> {
        val locations = LinkedHashSet<String>()
        val socket = try {
            DatagramSocket()
        } catch (e: Exception) {
            return emptyList()
        }
        try {
            socket.soTimeout = 500
            val address = InetAddress.getByName(SSDP_ADDRESS)
            val payload = buildMSearchRequest().toByteArray(Charsets.UTF_8)
            val firstPacket = DatagramPacket(payload, payload.size, address, SSDP_PORT)
            socket.send(firstPacket)
            val startedAt = System.currentTimeMillis()
            var sends = 1
            while (System.currentTimeMillis() - startedAt < searchTimeoutMs) {
                if (sends < 2 && System.currentTimeMillis() - startedAt > 700) {
                    socket.send(DatagramPacket(payload, payload.size, address, SSDP_PORT))
                    sends++
                }
                val buffer = ByteArray(4096)
                val response = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(response)
                    val text = String(response.data, response.offset, response.length, Charsets.UTF_8)
                    parseLocationResponse(text)?.let { locations.add(it) }
                } catch (e: SocketTimeoutException) {
                    // Keep collecting until the deadline.
                }
            }
        } catch (e: Exception) {
            // Network unavailable or multicast blocked.
        } finally {
            runCatching { socket.close() }
        }
        return locations.toList()
    }

    fun parseLocationResponse(response: String): String? {
        val location = response.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?: return null
        val lower = location.lowercase()
        return location.takeIf { lower.startsWith("http://") || lower.startsWith("https://") }
    }

    companion object {
        const val SSDP_ADDRESS = "239.255.255.250"
        const val SSDP_PORT = 1900

        fun buildMSearchRequest(mxSeconds: Int = 2): String = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: $mxSeconds\r\n")
            append("ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n")
            append("\r\n")
        }
    }
}

/** Sends AVTransport SOAP commands so the TV's built-in media player opens the HLS URL. */
class DlnaClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()
) {
    fun playMedia(
        device: DlnaDevice,
        mediaUrl: String,
        title: String,
        mimeType: String,
        positionMs: Long = 0L
    ) {
        setAvTransportUri(device, mediaUrl, title, mimeType)
        play(device)
        if (positionMs > 5000L) {
            runCatching { seek(device, positionMs) }
        }
    }

    fun setAvTransportUri(device: DlnaDevice, mediaUrl: String, title: String, mimeType: String) {
        val didl = DlnaXml.buildDidlLite(title, mediaUrl, mimeType)
        val body = "<InstanceID>0</InstanceID>" +
            "<CurrentURI>${DlnaXml.escape(mediaUrl)}</CurrentURI>" +
            "<CurrentURIMetaData>${DlnaXml.escape(didl)}</CurrentURIMetaData>"
        try {
            soap(device, "SetAVTransportURI", body)
        } catch (e: IOException) {
            val message = e.message.orEmpty()
            // Some TVs (e.g. LG webOS) reject the DIDL metadata with HTTP 500/400.
            // Retry without metadata so the native player can still open the URL.
            if (!message.contains("HTTP 500") && !message.contains("HTTP 400")) throw e
            val fallbackBody = "<InstanceID>0</InstanceID>" +
                "<CurrentURI>${DlnaXml.escape(mediaUrl)}</CurrentURI>" +
                "<CurrentURIMetaData></CurrentURIMetaData>"
            soap(device, "SetAVTransportURI", fallbackBody)
        }
    }

    fun play(device: DlnaDevice) {
        soap(device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }

    fun seek(device: DlnaDevice, positionMs: Long) {
        soap(
            device,
            "Seek",
            "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${DlnaXml.formatTime(positionMs)}</Target>"
        )
    }

    fun stop(device: DlnaDevice) {
        soap(device, "Stop", "<InstanceID>0</InstanceID>")
    }

    private fun soap(device: DlnaDevice, action: String, bodyXml: String) {
        val envelope = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"${DlnaXml.escape(device.serviceType)}\">" +
            bodyXml +
            "</u:$action></s:Body></s:Envelope>"
        val request = Request.Builder()
            .url(device.controlUrl)
            .post(envelope.toRequestBody(XML_MEDIA_TYPE))
            .header("SOAPACTION", "\"${device.serviceType}#$action\"")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorBody = runCatching { response.body?.string() }.getOrNull()?.take(300).orEmpty()
                throw IOException("DLNA $action failed (HTTP ${response.code}) $errorBody")
            }
        }
    }

    companion object {
        private val XML_MEDIA_TYPE = "text/xml; charset=utf-8".toMediaType()
    }
}
