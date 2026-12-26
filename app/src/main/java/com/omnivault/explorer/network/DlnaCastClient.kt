package com.omnivault.explorer.network

import android.util.Xml
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.NetworkDevice
import com.omnivault.explorer.core.NetworkDeviceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Pure-Android DLNA / UPnP AVTransport + RenderingControl + OmniVault Peer + Roku ECP client.
 * Allows directly playing a phone video/audio/photo on a Smart TV WITHOUT touching the TV remote.
 */
object DlnaCastClient {

    private const val AV_TRANSPORT_TYPE = "urn:schemas-upnp-org:service:AVTransport:1"
    private const val RENDERING_CONTROL_TYPE = "urn:schemas-upnp-org:service:RenderingControl:1"

    data class CastActionResult(
        val success: Boolean,
        val message: String
    )

    data class PlaybackPosition(
        val relTimeSec: Int,
        val durationSec: Int,
        val transportState: String
    )

    /** Parses a UPnP device description XML URL (from SSDP LOCATION header) into a NetworkDevice. */
    suspend fun fetchUpnpDeviceDescription(locationUrl: String, fallbackIp: String): NetworkDevice? =
        withContext(Dispatchers.IO) {
            try {
                val conn = (URL(locationUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2500
                    readTimeout = 3000
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    return@withContext null
                }
                val xml = conn.inputStream.bufferedReader().readText()
                conn.disconnect()

                val baseUri = runCatching { URI(locationUrl) }.getOrNull()
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(StringReader(xml))

                var friendlyName = ""
                var manufacturer = ""
                var modelName = ""
                var deviceType = ""
                var currentServiceType = ""
                var currentControlUrl = ""
                var avTransportUrl: String? = null
                var renderingControlUrl: String? = null
                var inService = false
                var currentTag = ""

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            currentTag = parser.name.substringAfter(':').lowercase()
                            if (currentTag == "service") {
                                inService = true
                                currentServiceType = ""
                                currentControlUrl = ""
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val txt = parser.text?.trim().orEmpty()
                            if (txt.isNotEmpty()) {
                                if (inService) {
                                    when (currentTag) {
                                        "servicetype" -> currentServiceType = txt
                                        "controlurl" -> currentControlUrl = txt
                                    }
                                } else {
                                    when (currentTag) {
                                        "friendlyname" -> if (friendlyName.isEmpty()) friendlyName = txt
                                        "manufacturer" -> if (manufacturer.isEmpty()) manufacturer = txt
                                        "modelname" -> if (modelName.isEmpty()) modelName = txt
                                        "devicetype" -> if (deviceType.isEmpty()) deviceType = txt
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val endTag = parser.name.substringAfter(':').lowercase()
                            if (endTag == "service") {
                                inService = false
                                val resolved = resolveUrl(baseUri, currentControlUrl)
                                if (resolved != null) {
                                    when {
                                        currentServiceType.contains("AVTransport", ignoreCase = true) ->
                                            avTransportUrl = resolved
                                        currentServiceType.contains("RenderingControl", ignoreCase = true) ->
                                            renderingControlUrl = resolved
                                    }
                                }
                            }
                            currentTag = ""
                        }
                    }
                    event = parser.next()
                }

                val ip = baseUri?.host ?: fallbackIp
                val port = if ((baseUri?.port ?: -1) > 0) baseUri!!.port else 80
                val isRenderer = avTransportUrl != null ||
                    deviceType.contains("MediaRenderer", ignoreCase = true) ||
                    deviceType.contains("tvdevice", ignoreCase = true)
                val finalType = when {
                    isRenderer && avTransportUrl != null -> NetworkDeviceType.DLNA_TV
                    deviceType.contains("dial", ignoreCase = true) -> NetworkDeviceType.CAST_DEVICE
                    modelName.contains("roku", ignoreCase = true) || manufacturer.contains("roku", ignoreCase = true) ->
                        NetworkDeviceType.ROKU_TV
                    deviceType.contains("MediaServer", ignoreCase = true) -> NetworkDeviceType.PC_SHARE
                    else -> NetworkDeviceType.WEB_TV
                }

                // Skip noisy pure routers/gateways unless they actually expose rendering
                val lowerDev = deviceType.lowercase()
                if ((lowerDev.contains("internetgateway") || lowerDev.contains("wandevice") || lowerDev.contains("wandevice")) && avTransportUrl == null) {
                    return@withContext null
                }

                val display = friendlyName.ifBlank {
                    listOf(manufacturer, modelName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "TV ($ip)" }
                }

                NetworkDevice(
                    id = "dlna:$ip:$port:${display.hashCode()}",
                    name = display,
                    ip = ip,
                    port = port,
                    type = finalType,
                    manufacturer = manufacturer,
                    model = modelName,
                    avTransportUrl = avTransportUrl,
                    renderingControlUrl = renderingControlUrl,
                    supportsDirectPlay = avTransportUrl != null,
                    supportsBrowseFiles = false,
                    discoverySource = if (avTransportUrl != null) "DLNA/UPnP" else "UPnP"
                )
            } catch (_: Throwable) {
                null
            }
        }

    /** Sends SetAVTransportURI + Play to a DLNA/UPnP Smart TV for zero-touch playback. */
    suspend fun playOnDlna(
        device: NetworkDevice,
        mediaUrl: String,
        title: String,
        mimeType: String
    ): CastActionResult = withContext(Dispatchers.IO) {
        val controlUrl = device.avTransportUrl
            ?: return@withContext CastActionResult(false, "${device.name} does not advertise DLNA AVTransport")

        val metadata = buildDidlLiteMetadata(mediaUrl, title, mimeType)
        val setUriBody = """
            <u:SetAVTransportURI xmlns:u="$AV_TRANSPORT_TYPE">
              <InstanceID>0</InstanceID>
              <CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>
              <CurrentURIMetaData>${escapeXml(metadata)}</CurrentURIMetaData>
            </u:SetAVTransportURI>
        """.trimIndent()

        // Try stopping previous playback first (ignore failure on idle TVs)
        runCatching { sendSoap(controlUrl, AV_TRANSPORT_TYPE, "Stop", "<u:Stop xmlns:u=\"$AV_TRANSPORT_TYPE\"><InstanceID>0</InstanceID></u:Stop>") }

        val (setCode, setResp) = sendSoap(controlUrl, AV_TRANSPORT_TYPE, "SetAVTransportURI", setUriBody)
        if (setCode !in 200..299) {
            return@withContext CastActionResult(
                false,
                "TV rejected media (HTTP $setCode). ${extractSoapError(setResp)}"
            )
        }

        val playBody = """
            <u:Play xmlns:u="$AV_TRANSPORT_TYPE">
              <InstanceID>0</InstanceID>
              <Speed>1</Speed>
            </u:Play>
        """.trimIndent()
        val (playCode, playResp) = sendSoap(controlUrl, AV_TRANSPORT_TYPE, "Play", playBody)
        if (playCode !in 200..299) {
            return@withContext CastActionResult(
                false,
                "Media loaded, but Play command failed (HTTP $playCode). ${extractSoapError(playResp)}"
            )
        }
        CastActionResult(true, "Playing \"$title\" on ${device.name}!")
    }

    /** Sends direct play request to another Android device / Android TV running OmniVault. */
    suspend fun playOnOmniVaultPeer(
        device: NetworkDevice,
        mediaUrl: String,
        title: String,
        mimeType: String,
        senderName: String
    ): CastActionResult = withContext(Dispatchers.IO) {
        val baseUrl = device.omniVaultUrl ?: "http://${device.ip}:${device.port.takeIf { it > 0 } ?: 8080}"
        return@withContext try {
            val payload = JSONObject().apply {
                put("url", mediaUrl)
                put("title", title)
                put("mimeType", mimeType)
                put("sender", senderName)
            }.toString()
            val conn = (URL("$baseUrl/api/remote/play").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4000
                readTimeout = 4000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                CastActionResult(true, "Sent directly to ${device.name} — auto-playing!")
            } else if (code == 401) {
                CastActionResult(false, "${device.name} has PIN lock enabled. Disable PIN on the TV app for one-tap casting.")
            } else {
                CastActionResult(false, "Peer returned HTTP $code")
            }
        } catch (t: Throwable) {
            CastActionResult(false, "Could not reach ${device.name}: ${t.message}")
        }
    }

    /** Launches YouTube or supported URL on DIAL devices (Chromecast / Smart TVs). */
    suspend fun launchOnDial(device: NetworkDevice, urlToOpen: String): CastActionResult =
        withContext(Dispatchers.IO) {
            val dialBase = device.dialAppUrl ?: "http://${device.ip}:8008/apps"
            val isYouTube = urlToOpen.contains("youtube.com", true) || urlToOpen.contains("youtu.be", true)
            if (!isYouTube) {
                return@withContext CastActionResult(false, "DIAL direct launch currently supports YouTube URLs. Use System Cast or DLNA for local files.")
            }
            val videoId = extractYouTubeId(urlToOpen) ?: return@withContext CastActionResult(false, "Could not extract YouTube video ID")
            return@withContext try {
                val conn = (URL("$dialBase/YouTube").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 4000
                    readTimeout = 4000
                    doOutput = true
                    setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                }
                conn.outputStream.use { it.write("v=$videoId".toByteArray(StandardCharsets.UTF_8)) }
                val code = conn.responseCode
                conn.disconnect()
                if (code in 200..299) CastActionResult(true, "Launched YouTube on ${device.name}!")
                else CastActionResult(false, "TV rejected YouTube launch (HTTP $code)")
            } catch (t: Throwable) {
                CastActionResult(false, "DIAL error: ${t.message}")
            }
        }

    suspend fun pauseDlna(device: NetworkDevice): Boolean = withContext(Dispatchers.IO) {
        val url = device.avTransportUrl ?: return@withContext false
        val body = """<u:Pause xmlns:u="$AV_TRANSPORT_TYPE"><InstanceID>0</InstanceID></u:Pause>"""
        sendSoap(url, AV_TRANSPORT_TYPE, "Pause", body).first in 200..299
    }

    suspend fun resumeDlna(device: NetworkDevice): Boolean = withContext(Dispatchers.IO) {
        val url = device.avTransportUrl ?: return@withContext false
        val body = """<u:Play xmlns:u="$AV_TRANSPORT_TYPE"><InstanceID>0</InstanceID><Speed>1</Speed></u:Play>"""
        sendSoap(url, AV_TRANSPORT_TYPE, "Play", body).first in 200..299
    }

    suspend fun stopDlna(device: NetworkDevice): Boolean = withContext(Dispatchers.IO) {
        val url = device.avTransportUrl ?: return@withContext false
        val body = """<u:Stop xmlns:u="$AV_TRANSPORT_TYPE"><InstanceID>0</InstanceID></u:Stop>"""
        sendSoap(url, AV_TRANSPORT_TYPE, "Stop", body).first in 200..299
    }

    suspend fun seekDlna(device: NetworkDevice, targetSeconds: Int): Boolean = withContext(Dispatchers.IO) {
        val url = device.avTransportUrl ?: return@withContext false
        val hh = (targetSeconds / 3600).toString().padStart(2, '0')
        val mm = ((targetSeconds % 3600) / 60).toString().padStart(2, '0')
        val ss = (targetSeconds % 60).toString().padStart(2, '0')
        val body = """
            <u:Seek xmlns:u="$AV_TRANSPORT_TYPE">
              <InstanceID>0</InstanceID>
              <Unit>REL_TIME</Unit>
              <Target>$hh:$mm:$ss</Target>
            </u:Seek>
        """.trimIndent()
        sendSoap(url, AV_TRANSPORT_TYPE, "Seek", body).first in 200..299
    }

    suspend fun setVolumeDlna(device: NetworkDevice, volume: Int): Boolean = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl ?: return@withContext false
        val safeVol = volume.coerceIn(0, 100)
        val body = """
            <u:SetVolume xmlns:u="$RENDERING_CONTROL_TYPE">
              <InstanceID>0</InstanceID>
              <Channel>Master</Channel>
              <DesiredVolume>$safeVol</DesiredVolume>
            </u:SetVolume>
        """.trimIndent()
        sendSoap(url, RENDERING_CONTROL_TYPE, "SetVolume", body).first in 200..299
    }

    suspend fun setMuteDlna(device: NetworkDevice, mute: Boolean): Boolean = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl ?: return@withContext false
        val body = """
            <u:SetMute xmlns:u="$RENDERING_CONTROL_TYPE">
              <InstanceID>0</InstanceID>
              <Channel>Master</Channel>
              <DesiredMute>${if (mute) 1 else 0}</DesiredMute>
            </u:SetMute>
        """.trimIndent()
        sendSoap(url, RENDERING_CONTROL_TYPE, "SetMute", body).first in 200..299
    }

    suspend fun getPositionInfo(device: NetworkDevice): PlaybackPosition? = withContext(Dispatchers.IO) {
        val url = device.avTransportUrl ?: return@withContext null
        val posBody = """<u:GetPositionInfo xmlns:u="$AV_TRANSPORT_TYPE"><InstanceID>0</InstanceID></u:GetPositionInfo>"""
        val (code, xml) = sendSoap(url, AV_TRANSPORT_TYPE, "GetPositionInfo", posBody)
        if (code !in 200..299) return@withContext null
        val rel = parseXmlValue(xml, "RelTime")?.let { parseTimeToSeconds(it) } ?: 0
        val dur = parseXmlValue(xml, "TrackDuration")?.let { parseTimeToSeconds(it) } ?: 0

        val infoBody = """<u:GetTransportInfo xmlns:u="$AV_TRANSPORT_TYPE"><InstanceID>0</InstanceID></u:GetTransportInfo>"""
        val (_, infoXml) = sendSoap(url, AV_TRANSPORT_TYPE, "GetTransportInfo", infoBody)
        val state = parseXmlValue(infoXml, "CurrentTransportState") ?: "UNKNOWN"
        PlaybackPosition(rel, dur, state)
    }

    /** Checks if an IP:port hosts an OmniVault Explorer server. */
    suspend fun probeOmniVaultPeer(ip: String, port: Int): NetworkDevice? = withContext(Dispatchers.IO) {
        return@withContext try {
            val conn = (URL("http://$ip:$port/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 1000
                requestMethod = "GET"
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext null
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            conn.disconnect()
            if (json.optString("app") != "OmniVaultExplorer") return@withContext null
            val name = json.optString("deviceName", "OmniVault ($ip)")
            NetworkDevice(
                id = "omnivault:$ip:$port",
                name = "$name (OmniVault)",
                ip = ip,
                port = port,
                type = NetworkDeviceType.OMNIVAULT_PEER,
                model = "OmniVault v${json.optString("version", "?")}",
                omniVaultUrl = "http://$ip:$port",
                supportsDirectPlay = json.optBoolean("supportsRemotePlay", true),
                supportsBrowseFiles = json.optBoolean("supportsBrowse", true),
                discoverySource = "OmniVault"
            )
        } catch (_: Throwable) {
            null
        }
    }

    /** Probes a Roku TV device via External Control Protocol (ECP port 8060). */
    suspend fun probeRokuDevice(ip: String): NetworkDevice? = withContext(Dispatchers.IO) {
        return@withContext try {
            val conn = (URL("http://$ip:8060/query/device-info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 1000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@withContext null
            }
            val xml = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val name = parseXmlValue(xml, "friendly-device-name")
                ?: parseXmlValue(xml, "default-device-name")
                ?: "Roku TV ($ip)"
            val model = parseXmlValue(xml, "model-name").orEmpty()
            NetworkDevice(
                id = "roku:$ip",
                name = name,
                ip = ip,
                port = 8060,
                type = NetworkDeviceType.ROKU_TV,
                manufacturer = "Roku",
                model = model,
                supportsDirectPlay = false,
                discoverySource = "Roku ECP"
            )
        } catch (_: Throwable) {
            null
        }
    }

    /** Probes Chromecast / Google TV / Android TV DIAL info (HTTP port 8008 or HTTPS port 8443). */
    suspend fun probeDialCastDevice(ip: String): NetworkDevice? = withContext(Dispatchers.IO) {
        val urls = listOf(
            "http://$ip:8008/setup/eureka_info?params=name,device_info",
            "https://$ip:8443/setup/eureka_info?params=name,device_info"
        )
        for (url in urls) {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1000
                    readTimeout = 1200
                    if (this is javax.net.ssl.HttpsURLConnection) {
                        val trustAll = arrayOf<javax.net.ssl.TrustManager>(object : javax.net.ssl.X509TrustManager {
                            override fun checkClientTrusted(c: Array<out java.security.cert.X509Certificate>?, t: String?) {}
                            override fun checkServerTrusted(c: Array<out java.security.cert.X509Certificate>?, t: String?) {}
                            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
                        })
                        val ctx = javax.net.ssl.SSLContext.getInstance("TLS").apply { init(null, trustAll, java.security.SecureRandom()) }
                        sslSocketFactory = ctx.socketFactory
                        hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
                    }
                }
                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    continue
                }
                val text = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val obj = JSONObject(text)
                val name = obj.optString("name", "Android TV ($ip)")
                val model = obj.optJSONObject("device_info")?.optString("model_name", "").orEmpty()
                return@withContext NetworkDevice(
                    id = "cast:$ip",
                    name = name,
                    ip = ip,
                    port = 8009,
                    type = NetworkDeviceType.CAST_DEVICE,
                    model = model,
                    dialAppUrl = "http://$ip:8008/apps",
                    supportsDirectPlay = true,
                    discoverySource = "Google Cast / Android TV"
                )
            } catch (_: Throwable) {
            }
        }
        null
    }

    /** Probes Samsung Tizen Smart TV REST endpoint (port 8001). */
    suspend fun probeSamsungTv(ip: String): NetworkDevice? = withContext(Dispatchers.IO) {
        return@withContext try {
            val conn = (URL("http://$ip:8001/api/v2/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 1000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@withContext null
            }
            val obj = JSONObject(conn.inputStream.bufferedReader().readText())
            conn.disconnect()
            val dev = obj.optJSONObject("device")
            val name = dev?.optString("name", "").takeUnless { it.isNullOrBlank() } ?: "Samsung TV ($ip)"
            val model = dev?.optString("modelName", "").orEmpty()
            NetworkDevice(
                id = "samsung:$ip",
                name = name,
                ip = ip,
                port = 8001,
                type = NetworkDeviceType.WEB_TV,
                manufacturer = "Samsung",
                model = model,
                dialAppUrl = "http://$ip:8001/api/v2/",
                discoverySource = "Samsung TV"
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun sendSoap(
        controlUrl: String,
        serviceType: String,
        action: String,
        bodyXml: String
    ): Pair<Int, String> {
        return try {
            val envelope = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    $bodyXml
                  </s:Body>
                </s:Envelope>
            """.trimIndent()
            val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPAction", "\"$serviceType#$action\"")
            }
            conn.outputStream.use { it.write(envelope.toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader()?.readText().orEmpty()
            conn.disconnect()
            code to resp
        } catch (t: Throwable) {
            -1 to (t.message ?: "Connection failed")
        }
    }

    private fun buildDidlLiteMetadata(url: String, title: String, mimeType: String): String {
        val upnpClass = when {
            mimeType.startsWith("video/") -> "object.item.videoItem"
            mimeType.startsWith("audio/") -> "object.item.audioItem.musicTrack"
            mimeType.startsWith("image/") -> "object.item.imageItem.photo"
            else -> "object.item.videoItem"
        }
        val dlnaFlags = if (mimeType.startsWith("image/")) {
            "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=00D00000000000000000000000000000"
        } else {
            "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        }
        val protocolInfo = "http-get:*:$mimeType:$dlnaFlags"
        return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${escapeXml(title)}</dc:title><upnp:class>$upnpClass</upnp:class><res protocolInfo="$protocolInfo">${escapeXml(url)}</res></item></DIDL-Lite>"""
    }

    private fun resolveUrl(base: URI?, raw: String): String? {
        if (raw.isBlank()) return null
        return try {
            if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw
            else base?.resolve(raw)?.toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun parseXmlValue(xml: String, tag: String): String? {
        val regex = Regex("<(?:[a-zA-Z0-9_-]+:)?$tag[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?$tag>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractSoapError(xml: String): String {
        val desc = parseXmlValue(xml, "errorDescription")
        val code = parseXmlValue(xml, "errorCode")
        return listOfNotNull(code?.let { "Code $it" }, desc).joinToString(": ").ifBlank {
            FileUtils.getExtension(xml).ifBlank { "Check TV DLNA/media setting" }
        }
    }

    private fun parseTimeToSeconds(time: String): Int {
        val parts = time.substringBefore('.').split(':').mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            1 -> parts[0]
            else -> 0
        }
    }

    private fun extractYouTubeId(url: String): String? {
        val regexes = listOf(
            Regex("youtu\\.be/([a-zA-Z0-9_-]{6,})"),
            Regex("[?&]v=([a-zA-Z0-9_-]{6,})"),
            Regex("youtube\\.com/shorts/([a-zA-Z0-9_-]{6,})")
        )
        for (r in regexes) {
            r.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }
}
