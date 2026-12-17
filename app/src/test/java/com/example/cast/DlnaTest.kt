package com.example.cast

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.Collections
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DlnaTest {
    private val descriptionXml = """
        <?xml version="1.0" encoding="utf-8"?>
        <root xmlns="urn:schemas-upnp-org:device-1-0">
          <device>
            <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
            <friendlyName>[LG] webOS TV C1</friendlyName>
            <manufacturer>LG Electronics</manufacturer>
            <modelName>LG TV</modelName>
            <serviceList>
              <service>
                <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                <controlURL>/upnp/control/RenderingControl1</controlURL>
              </service>
              <service>
                <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                <controlURL>/upnp/control/AVTransport1</controlURL>
              </service>
            </serviceList>
          </device>
        </root>
    """.trimIndent()

    @Test
    fun parsesLgWebOsMediaRendererDescription() {
        val device = DlnaDescriptionParser.parse(
            "http://192.168.1.50:9197/dmr",
            descriptionXml
        )
        assertNotNull(device)
        assertEquals("[LG] webOS TV C1", device!!.friendlyName)
        assertEquals("http://192.168.1.50:9197/upnp/control/AVTransport1", device.controlUrl)
        assertEquals("urn:schemas-upnp-org:service:AVTransport:1", device.serviceType)
        assertEquals("LG Electronics", device.manufacturer)
        assertEquals("LG TV", device.modelName)
    }

    @Test
    fun ignoresDevicesWithoutAvTransport() {
        val xml = """
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Router</friendlyName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:Layer3Forwarding:1</serviceType>
                    <controlURL>/ctl</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        assertNull(DlnaDescriptionParser.parse("http://192.168.1.1/desc.xml", xml))
    }

    @Test
    fun buildsEscapedDidlAndFormatsTime() {
        val didl = DlnaXml.buildDidlLite(
            "Titolo & <Test>",
            "http://192.168.1.10:8080/stream/t?url=a%26b",
            "application/x-mpegURL"
        )
        assertTrue(didl.contains("Titolo &amp; &lt;Test&gt;"))
        assertTrue(didl.contains("http://192.168.1.10:8080/stream/t?url=a%26b"))
        assertTrue(didl.contains("protocolInfo=\"http-get:*:application/x-mpegURL:*\""))
        assertEquals("01:02:03", DlnaXml.formatTime(3_723_000L))
        assertEquals("00:00:00", DlnaXml.formatTime(-5L))
    }

    @Test
    fun buildsMSearchAndParsesLocationHeader() {
        val request = DlnaDiscovery.buildMSearchRequest()
        assertTrue(request.contains("M-SEARCH * HTTP/1.1"))
        assertTrue(request.contains("HOST: 239.255.255.250:1900"))
        assertTrue(request.contains("ST: urn:schemas-upnp-org:device:MediaRenderer:1"))

        val discovery = DlnaDiscovery()
        val response = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nlocation: http://192.168.1.50:9197/dmr\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
        assertEquals("http://192.168.1.50:9197/dmr", discovery.parseLocationResponse(response))
        assertNull(discovery.parseLocationResponse("HTTP/1.1 200 OK\r\nST: urn:test\r\n\r\n"))
        assertNull(discovery.parseLocationResponse("LOCATION: file:///etc/passwd\r\n"))
    }

    @Test
    fun sendsAvTransportSoapActionsWithEscapedUrl() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val calls = Collections.synchronizedList(mutableListOf<Pair<String?, String>>())
        server.createContext("/control") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            calls.add(exchange.requestHeaders.getFirst("SOAPACTION") to body)
            val response = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body/></s:Envelope>".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/xml; charset=utf-8")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val port = server.address.port
            val device = DlnaDevice(
                friendlyName = "LG TV",
                location = "http://127.0.0.1:$port/desc.xml",
                controlUrl = "http://127.0.0.1:$port/control",
                serviceType = "urn:schemas-upnp-org:service:AVTransport:1"
            )
            val client = DlnaClient(OkHttpClient())
            val url = "http://192.168.1.10:8080/stream/tok?url=http%3A%2F%2Fcdn%2Fmaster.m3u8%3Fa%3D1%26b%3D2"

            client.playMedia(device, url, "Titolo & Test", "application/x-mpegURL", 3_723_000L)

            assertEquals(3, calls.size)
            assertEquals("\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"", calls[0].first)
            assertTrue(calls[0].second.contains("<CurrentURI>"))
            assertTrue(calls[0].second.contains("&amp;"))
            assertTrue(calls[0].second.contains("Titolo &amp;amp; Test"))
            assertEquals("\"urn:schemas-upnp-org:service:AVTransport:1#Play\"", calls[1].first)
            assertTrue(calls[1].second.contains("<Speed>1</Speed>"))
            assertEquals("\"urn:schemas-upnp-org:service:AVTransport:1#Seek\"", calls[2].first)
            assertTrue(calls[2].second.contains("<Target>01:02:03</Target>"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun retriesSetAvTransportUriWithoutMetadataOnHttp500() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val bodies = Collections.synchronizedList(mutableListOf<String>())
        server.createContext("/control") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            bodies.add(body)
            if (bodies.size == 1) {
                val response = "UPnPError".toByteArray()
                exchange.sendResponseHeaders(500, response.size.toLong())
                exchange.responseBody.use { it.write(response) }
            } else {
                val response = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body/></s:Envelope>".toByteArray()
                exchange.responseHeaders.add("Content-Type", "text/xml; charset=utf-8")
                exchange.sendResponseHeaders(200, response.size.toLong())
                exchange.responseBody.use { it.write(response) }
            }
        }
        server.start()
        try {
            val port = server.address.port
            val device = DlnaDevice(
                friendlyName = "LG TV",
                location = "http://127.0.0.1:$port/desc.xml",
                controlUrl = "http://127.0.0.1:$port/control",
                serviceType = "urn:schemas-upnp-org:service:AVTransport:1"
            )
            val client = DlnaClient(OkHttpClient())
            client.setAvTransportUri(device, "http://192.168.1.20:9000/master.m3u8", "Test", "application/x-mpegURL")

            assertEquals(2, bodies.size)
            assertTrue(bodies[0].contains("DIDL-Lite"))
            assertTrue(bodies[1].contains("<CurrentURIMetaData></CurrentURIMetaData>"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun throwsWhenTvRejectsSoapAction() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/control") { exchange ->
            val response = "UPnPError".toByteArray()
            exchange.sendResponseHeaders(500, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val port = server.address.port
            val device = DlnaDevice(
                friendlyName = "TV",
                location = "http://127.0.0.1:$port/desc.xml",
                controlUrl = "http://127.0.0.1:$port/control",
                serviceType = "urn:schemas-upnp-org:service:AVTransport:1"
            )
            val client = DlnaClient(OkHttpClient())
            assertThrows(IOException::class.java) {
                client.play(device)
            }
        } finally {
            server.stop(0)
        }
    }
}
