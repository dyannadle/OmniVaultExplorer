package com.omnivault.explorer.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.omnivault.explorer.core.CastSessionState
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.NetworkDevice
import com.omnivault.explorer.core.NetworkDeviceType
import com.omnivault.explorer.server.TvServerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * Multi-protocol same-network device discovery + direct cast session controller:
 * 1) Explicit Wi-Fi Network binding (prevents LTE/dual-network phones from sending LAN probes over mobile data!)
 * 2) SSDP / UPnP / DLNA multicast (Smart TVs, Kodi, VLC, receivers)
 * 3) Serialized Android NSD / mDNS (API 34+ ServiceInfoCallback & legacy queue) for:
 *    _omnivault._tcp., _googlecast._tcp., _androidtvremote2._tcp., _androidtvremote._tcp.,
 *    _airplay._tcp., _mediarenderer._tcp., _smb._tcp., _http._tcp.
 * 4) Raw UDP mDNS PTR queries (224.0.0.251:5353) as backup when NsdManager misses TVs
 * 5) Generous-timeout concurrent LAN /24 scan detecting Android TVs (8009, 8008, 8443, 6466, 6467, 5555),
 *    Roku (8060), Samsung (8001), LG WebOS (3000), AirPlay (7000), OmniVault peers (8080/8081),
 *    SMB/PC (445), FTP (21), SSH (22), and active LAN hosts (80/443/ICMP reachability/ARP)
 * 6) Direct zero-touch casting via Google Cast V2 (port 8009!), DLNA/UPnP AVTransport, and OmniVault Peer
 */
class NetworkDiscoveryManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<NetworkDevice>>(emptyList())
    val devices: StateFlow<List<NetworkDevice>> = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanStatus = MutableStateFlow("Tap Scan to find TVs & devices on your Wi-Fi")
    val scanStatus: StateFlow<String> = _scanStatus.asStateFlow()

    private val _scanDebugLog = MutableStateFlow("")
    val scanDebugLog: StateFlow<String> = _scanDebugLog.asStateFlow()

    private val _possibleApIsolation = MutableStateFlow(false)
    val possibleApIsolation: StateFlow<Boolean> = _possibleApIsolation.asStateFlow()

    private val _castSession = MutableStateFlow(CastSessionState())
    val castSession: StateFlow<CastSessionState> = _castSession.asStateFlow()

    private val deviceMap = linkedMapOf<String, NetworkDevice>()
    private var scanJob: Job? = null
    private var positionJob: Job? = null
    private val nsdListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val nsdCallbacks = mutableListOf<Any>()
    private val resolveMutex = Mutex()
    private val selfName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    private val mdnsServiceTypes = listOf(
        "_omnivault._tcp.",
        "_googlecast._tcp.",
        "_androidtvremote2._tcp.",
        "_androidtvremote._tcp.",
        "_airplay._tcp.",
        "_mediarenderer._tcp.",
        "_smb._tcp.",
        "_adb-tls-connect._tcp."
    )

    fun startScan() {
        val net = FileUtils.getNetworkStatus(context)
        if (net.primaryIp == null) {
            _scanStatus.value = "No Wi-Fi / Hotspot connected"
            return
        }
        if (net.isCellularOnly) {
            _scanStatus.value = "Mobile data only — connect phone & TV to same Wi-Fi"
            return
        }

        scanJob?.cancel()
        stopNsdListeners()
        _isScanning.value = true
        val prefix = net.primaryIp.substringBeforeLast('.')
        _scanStatus.value = "Scanning $prefix.1–254 via Cast, Android TV, DLNA, mDNS & LAN..."
        _scanDebugLog.value = "Interface: ${net.interfaceLabel} • IP: ${net.primaryIp}"

        scanJob = scope.launch {
            val myIp = net.primaryIp
            val wifiNetwork = findWifiNetwork()
            val wifiIntf = findNetworkInterfaceForIp(myIp)
            val multicastLock = acquireMulticastLock()
            val logLines = mutableListOf<String>()
            fun log(msg: String) {
                synchronized(logLines) {
                    logLines.add(msg)
                    _scanDebugLog.value = logLines.takeLast(8).joinToString(" • ")
                }
            }
            log("Wi-Fi net bound: ${wifiNetwork != null}, intf: ${wifiIntf?.name ?: "default"}")

            try {
                // Start NSD listeners for all Android TV / Cast / DLNA / OmniVault services
                mdnsServiceTypes.forEach { st -> startNsdDiscovery(st, myIp) { msg -> log(msg) } }

                coroutineScope {
                    val ssdpJob = async { runSsdpDiscovery(myIp, wifiNetwork, wifiIntf) { msg -> log(msg) } }
                    val rawMdnsJob = async { runRawMdnsQuery(myIp, wifiNetwork, wifiIntf) { msg -> log(msg) } }
                    val subnetJob = async { runSubnetScan(myIp, wifiNetwork) { msg -> log(msg) } }
                    ssdpJob.await()
                    rawMdnsJob.await()
                    subnetJob.await()
                }
                // Give late NSD callbacks a moment to finish resolving
                delay(2500)
                val count = _devices.value.size
                val nonRouterCount = _devices.value.count { it.type != NetworkDeviceType.ROUTER }
                val hasRouter = _devices.value.any { it.type == NetworkDeviceType.ROUTER }
                _possibleApIsolation.value = nonRouterCount == 0 && (hasRouter || _devices.value.isEmpty())

                _scanStatus.value = if (count == 0) {
                    "No devices answered on $prefix.x — router may block client-to-client traffic (AP isolation) or TV is asleep."
                } else if (nonRouterCount == 0 && hasRouter) {
                    "Only your Wi-Fi Router answered on $prefix.x — D-Link/router Client/AP Isolation is likely ON!"
                } else {
                    val tvCount = _devices.value.count {
                        it.type in setOf(
                            NetworkDeviceType.DLNA_TV,
                            NetworkDeviceType.CAST_DEVICE,
                            NetworkDeviceType.OMNIVAULT_PEER,
                            NetworkDeviceType.ROKU_TV,
                            NetworkDeviceType.WEB_TV
                        )
                    }
                    "Found $count device${if (count == 1) "" else "s"} ($tvCount TV/cast-ready) on $prefix.x"
                }
            } finally {
                stopNsdListeners()
                runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
                _isScanning.value = false
            }
        }
    }

    fun clearDevices() {
        synchronized(deviceMap) {
            deviceMap.clear()
            _devices.value = emptyList()
        }
        _scanStatus.value = "List cleared — tap Scan to discover again"
    }

    /** Manually probe an IP address thoroughly without falsely labeling unreachable/public IPs as Cast TVs. */
    suspend fun addDeviceByIp(rawIp: String): Pair<NetworkDevice?, String> = withContext(Dispatchers.IO) {
        val cleaned = rawIp.trim().removePrefix("http://").removePrefix("https://")
        val ip = cleaned.substringBefore('/').substringBefore(':')
        val customPort = cleaned.substringAfter(':', "").substringBefore('/').toIntOrNull()
        if (ip.isBlank()) return@withContext null to "Enter a valid IP address (e.g. 192.168.0.5)."

        if (!FileUtils.isPrivateLanIp(ip)) {
            return@withContext null to "$ip is a public/ISP IP, not a local Wi-Fi IP! On your TV go to Settings → Network & Internet → select your Wi-Fi to get its 192.168.x.x IP."
        }

        val wifiNet = findWifiNetwork()
        val found = mutableListOf<NetworkDevice>()
        val ovPort = customPort ?: 8080

        DlnaCastClient.probeOmniVaultPeer(ip, ovPort)?.let { found.add(it) }
        if (customPort == null || customPort != 8081) {
            DlnaCastClient.probeOmniVaultPeer(ip, 8081)?.let { found.add(it) }
        }
        DlnaCastClient.probeDialCastDevice(ip)?.let { found.add(it) }
        if (isPortOpen(ip, 8009, 1200, wifiNet)) {
            found.add(
                NetworkDevice(
                    id = "cast:$ip",
                    name = "Android TV / Cast ($ip)",
                    ip = ip,
                    port = 8009,
                    type = NetworkDeviceType.CAST_DEVICE,
                    supportsDirectPlay = true,
                    discoverySource = "Cast V2 (8009)"
                )
            )
        }
        if (isPortOpen(ip, 6466, 1000, wifiNet) || isPortOpen(ip, 6467, 1000, wifiNet)) {
            found.add(
                NetworkDevice(
                    id = "atv:$ip",
                    name = "Android TV ($ip)",
                    ip = ip,
                    port = 8009,
                    type = NetworkDeviceType.CAST_DEVICE,
                    supportsDirectPlay = isPortOpen(ip, 8009, 800, wifiNet),
                    discoverySource = "Android TV Remote (6466)"
                )
            )
        }
        DlnaCastClient.probeRokuDevice(ip)?.let { found.add(it) }
        DlnaCastClient.probeSamsungTv(ip)?.let { found.add(it) }

        val target = found.firstOrNull() ?: NetworkDevice(
            id = "manual:$ip:$ovPort",
            name = "Unreachable ($ip)",
            ip = ip,
            port = ovPort,
            type = NetworkDeviceType.UNKNOWN,
            supportsDirectPlay = false,
            discoverySource = "No Cast/TV port responded"
        )
        upsertDevice(target)
        found.drop(1).forEach { upsertDevice(it) }
        val stored = _devices.value.firstOrNull { it.ip == ip } ?: target
        val msg = if (found.isNotEmpty()) {
            "Found ${stored.name} (${stored.discoverySource})!"
        } else {
            "Added $ip, but no TV ports answered. Router AP/Client Isolation may be blocking phone → TV traffic. Tap Diagnose on it for details."
        }
        stored to msg
    }

    /** Full live diagnostic (ping + TV/sharing port check) for any IP address. */
    suspend fun diagnoseDevice(rawIp: String): com.omnivault.explorer.core.DeviceDiagnosticReport = withContext(Dispatchers.IO) {
        val ip = rawIp.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
        val isPrivate = FileUtils.isPrivateLanIp(ip)
        val wifiNet = findWifiNetwork()

        var latency = -1L
        val t0 = System.currentTimeMillis()
        val pingOk = try {
            val proc = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "2", ip).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val ok = proc.waitFor() == 0
            if (ok) {
                val m = Regex("time=([0-9.]+)").find(out)
                latency = m?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toLong() ?: (System.currentTimeMillis() - t0)
            }
            ok
        } catch (_: Throwable) {
            val ok = runCatching { InetAddress.getByName(ip).isReachable(1500) }.getOrDefault(false)
            if (ok) latency = System.currentTimeMillis() - t0
            ok
        }

        val portSpecs = listOf(
            8009 to "Google Cast V2 (Direct TV Play)",
            8008 to "Google Cast / DIAL HTTP",
            8443 to "Google Cast HTTPS",
            6466 to "Android TV Remote v2",
            5555 to "ADB over Wi-Fi",
            8080 to "OmniVault Peer Server",
            8060 to "Roku TV ECP",
            8001 to "Samsung Tizen TV",
            445 to "Windows / SMB File Share",
            80 to "HTTP / Web Interface"
        )
        val results = portSpecs.map { (port, label) ->
            com.omnivault.explorer.core.PortCheckResult(port, label, isPortOpen(ip, port, 700, wifiNet))
        }
        val openPorts = results.filter { it.open }
        val summary = when {
            !isPrivate -> "Public/ISP IP detected (not a local Wi-Fi IP)"
            openPorts.isNotEmpty() -> "Reachable! ${openPorts.size} service port(s) open."
            pingOk -> "Ping replied (${latency} ms), but no TV/cast ports answered."
            else -> "Unreachable — neither ping nor any TV port replied."
        }
        val advice = when {
            !isPrivate -> "Use the TV's local Wi-Fi IP (Settings → Network & Internet → IP address, starts with 192.168.x.x)."
            openPorts.any { it.port == 8009 } -> "Port 8009 (Google Cast) is OPEN! You can play videos directly without touching the TV."
            openPorts.any { it.port == 8080 } -> "Port 8080 (OmniVault) is OPEN! You can browse files and auto-play directly."
            openPorts.isNotEmpty() -> "Device is reachable on your Wi-Fi. If Cast/DLNA isn't listed, open the TV browser or install OmniVault/Kodi on the TV."
            pingOk -> "TV answered ping, so router isolation is OFF — turn on TV screen or install OmniVault/VLC/Kodi on TV to receive videos."
            else -> "Your router (e.g. D-Link AP/Client Isolation or 2.4 GHz vs 5 GHz separation) is blocking phone → TV traffic! Fix: 1) Log into router (192.168.0.1) and turn OFF 'AP Isolation' / 'Client Isolation' / 'Multi-User Isolation'. 2) Put both phone & TV on the exact same band (both 2.4 GHz or both 5 GHz). 3) Or connect the TV to your phone's Mobile Hotspot."
        }
        com.omnivault.explorer.core.DeviceDiagnosticReport(
            ip = ip,
            isPrivateLanIp = isPrivate,
            reachablePing = pingOk,
            latencyMs = latency,
            ports = results,
            summary = summary,
            advice = advice
        )
    }

    /** Auto-starts local HTTP server (including staged Android/data files!) and casts directly to the TV/device. */
    suspend fun castFileToDevice(device: NetworkDevice, file: File): DlnaCastClient.CastActionResult {
        _castSession.value = CastSessionState(
            device = device,
            title = file.name,
            statusMessage = "Preparing stream for ${device.name}..."
        )
        val url = TvServerService.ensureStartedAndBuildFileUrl(context, file)
            ?: return DlnaCastClient.CastActionResult(
                false,
                "Could not build Wi-Fi stream URL. Make sure you are on the same Wi-Fi network as ${device.name}."
            ).also {
                _castSession.value = _castSession.value.copy(error = it.message, statusMessage = it.message)
            }

        val mime = FileUtils.getMimeType(file.name)
        val result = castUrlInternal(device, url, file.name, mime)
        _castSession.value = if (result.success) {
            CastSessionState(
                device = device,
                title = file.name,
                mediaUrl = url,
                mimeType = mime,
                isPlaying = true,
                statusMessage = result.message,
                error = null
            )
        } else {
            _castSession.value.copy(
                device = device,
                title = file.name,
                mediaUrl = url,
                mimeType = mime,
                isPlaying = false,
                statusMessage = result.message,
                error = result.message
            )
        }

        if (result.success && device.avTransportUrl != null) {
            startPositionPolling(device)
        }
        return result
    }

    suspend fun castUrlToDevice(device: NetworkDevice, url: String, title: String): DlnaCastClient.CastActionResult {
        val mime = FileUtils.getMimeType(title.ifBlank { url })
        val result = castUrlInternal(device, url, title, mime)
        if (result.success) {
            _castSession.value = CastSessionState(
                device = device,
                title = title,
                mediaUrl = url,
                mimeType = mime,
                isPlaying = true,
                statusMessage = result.message
            )
            if (device.avTransportUrl != null) startPositionPolling(device)
        }
        return result
    }

    private suspend fun castUrlInternal(
        device: NetworkDevice,
        url: String,
        title: String,
        mime: String
    ): DlnaCastClient.CastActionResult {
        return when {
            device.type == NetworkDeviceType.OMNIVAULT_PEER && device.supportsDirectPlay ->
                DlnaCastClient.playOnOmniVaultPeer(device, url, title, mime, selfName)
            device.avTransportUrl != null ->
                DlnaCastClient.playOnDlna(device, url, title, mime)
            device.type == NetworkDeviceType.CAST_DEVICE -> {
                if ((url.contains("youtube.com", true) || url.contains("youtu.be", true)) && device.dialAppUrl != null) {
                    DlnaCastClient.launchOnDial(device, url)
                } else {
                    GoogleCastClient.castMedia(device.ip, 8009, url, title, mime)
                }
            }
            else ->
                DlnaCastClient.CastActionResult(
                    false,
                    "${device.name} doesn't expose Cast V2 (8009), DLNA, or OmniVault receiver. Try System Screen Cast or open the TV URL in its browser."
                )
        }
    }

    fun togglePause() {
        val session = _castSession.value
        val device = session.device ?: return
        scope.launch {
            val ok = when {
                GoogleCastClient.isActiveFor(device.ip) -> if (session.isPlaying) GoogleCastClient.pause() else GoogleCastClient.play()
                device.avTransportUrl != null -> if (session.isPlaying) DlnaCastClient.pauseDlna(device) else DlnaCastClient.resumeDlna(device)
                else -> false
            }
            if (ok) _castSession.value = _castSession.value.copy(isPlaying = !session.isPlaying)
        }
    }

    fun stopCast() {
        val device = _castSession.value.device
        positionJob?.cancel()
        positionJob = null
        if (device != null) {
            scope.launch {
                if (GoogleCastClient.isActiveFor(device.ip)) GoogleCastClient.stop()
                if (device.avTransportUrl != null) DlnaCastClient.stopDlna(device)
            }
        }
        _castSession.value = CastSessionState()
    }

    fun seekTo(seconds: Int) {
        val device = _castSession.value.device ?: return
        val clamped = seconds.coerceAtLeast(0)
        _castSession.value = _castSession.value.copy(positionSec = clamped)
        scope.launch {
            when {
                GoogleCastClient.isActiveFor(device.ip) -> GoogleCastClient.seek(clamped)
                device.avTransportUrl != null -> DlnaCastClient.seekDlna(device, clamped)
            }
        }
    }

    fun setVolume(volume: Int) {
        val device = _castSession.value.device ?: return
        val clamped = volume.coerceIn(0, 100)
        _castSession.value = _castSession.value.copy(volume = clamped)
        scope.launch {
            when {
                GoogleCastClient.isActiveFor(device.ip) -> GoogleCastClient.setVolume(clamped)
                device.renderingControlUrl != null -> DlnaCastClient.setVolumeDlna(device, clamped)
            }
        }
    }

    fun toggleMute() {
        val session = _castSession.value
        val device = session.device ?: return
        val next = !session.isMuted
        _castSession.value = session.copy(isMuted = next)
        scope.launch {
            when {
                GoogleCastClient.isActiveFor(device.ip) -> GoogleCastClient.setMuted(next)
                device.renderingControlUrl != null -> DlnaCastClient.setMuteDlna(device, next)
            }
        }
    }

    private fun startPositionPolling(device: NetworkDevice) {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (_castSession.value.device?.id == device.id) {
                val pos = DlnaCastClient.getPositionInfo(device)
                if (pos != null) {
                    val playing = pos.transportState.equals("PLAYING", ignoreCase = true)
                    _castSession.value = _castSession.value.copy(
                        positionSec = pos.relTimeSec,
                        durationSec = pos.durationSec,
                        isPlaying = playing
                    )
                }
                delay(2000)
            }
        }
    }

    private suspend fun runSsdpDiscovery(
        myIp: String,
        wifiNetwork: Network?,
        wifiIntf: NetworkInterface?,
        log: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val targets = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
            "urn:dial-multiscreen-org:service:dial:1",
            "ssdp:all"
        )
        val locations = LinkedHashSet<Pair<String, String>>()
        try {
            DatagramSocket().use { socket ->
                runCatching { wifiNetwork?.bindSocket(socket) }
                socket.broadcast = true
                socket.soTimeout = 700
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) {
                    for (st in targets) {
                        val msg = buildString {
                            append("M-SEARCH * HTTP/1.1\r\n")
                            append("HOST: 239.255.255.250:1900\r\n")
                            append("MAN: \"ssdp:discover\"\r\n")
                            append("MX: 2\r\n")
                            append("ST: $st\r\n\r\n")
                        }.toByteArray(StandardCharsets.UTF_8)
                        runCatching { socket.send(DatagramPacket(msg, msg.size, group, 1900)) }
                    }
                    delay(180)
                }

                val deadline = System.currentTimeMillis() + 3600L
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        if (senderIp == myIp) continue
                        val resp = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                        val loc = resp.lines()
                            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()
                        if (!loc.isNullOrBlank()) {
                            synchronized(locations) { locations.add(loc to senderIp) }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (t: Throwable) {
            log("SSDP err: ${t.message}")
        }
        log("SSDP responses: ${locations.size}")

        coroutineScope {
            val semaphore = Semaphore(8)
            locations.map { (loc, ip) ->
                async {
                    semaphore.withPermit {
                        val dev = DlnaCastClient.fetchUpnpDeviceDescription(loc, ip)
                        if (dev != null) upsertDevice(dev)
                    }
                }
            }.awaitAll()
        }
    }

    /** Raw multicast DNS PTR query on 224.0.0.251:5353 (catches Android TV / Cast even if NsdManager flakes). */
    private suspend fun runRawMdnsQuery(
        myIp: String,
        wifiNetwork: Network?,
        wifiIntf: NetworkInterface?,
        log: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val queries = listOf(
            "_googlecast._tcp.local",
            "_androidtvremote2._tcp.local",
            "_omnivault._tcp.local",
            "_airplay._tcp.local"
        )
        var hits = 0
        try {
            MulticastSocket().use { socket ->
                runCatching { wifiNetwork?.bindSocket(socket) }
                runCatching { if (wifiIntf != null) socket.networkInterface = wifiIntf }
                socket.soTimeout = 700
                socket.timeToLive = 255
                val mdnsAddr = InetAddress.getByName("224.0.0.251")
                for (q in queries) {
                    val pktBytes = buildMdnsPtrQuery(q)
                    runCatching { socket.send(DatagramPacket(pktBytes, pktBytes.size, mdnsAddr, 5353)) }
                }
                val deadline = System.currentTimeMillis() + 3000L
                val buf = ByteArray(4096)
                val seenIps = mutableSetOf<String>()
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        socket.receive(pkt)
                        val senderIp = pkt.address?.hostAddress ?: continue
                        if (senderIp == myIp || !senderIp.startsWith(myIp.substringBeforeLast('.') + ".")) continue
                        if (seenIps.add(senderIp)) {
                            hits++
                            val text = String(pkt.data, 0, pkt.length, StandardCharsets.ISO_8859_1)
                            when {
                                text.contains("googlecast", true) || text.contains("androidtvremote", true) -> {
                                    upsertDevice(
                                        NetworkDevice(
                                            id = "cast:$senderIp",
                                            name = "Android TV / Cast ($senderIp)",
                                            ip = senderIp,
                                            port = 8009,
                                            type = NetworkDeviceType.CAST_DEVICE,
                                            supportsDirectPlay = true,
                                            discoverySource = "mDNS"
                                        )
                                    )
                                    scope.launch { DlnaCastClient.probeDialCastDevice(senderIp)?.let { upsertDevice(it) } }
                                }
                                text.contains("omnivault", true) -> {
                                    scope.launch { DlnaCastClient.probeOmniVaultPeer(senderIp, 8080)?.let { upsertDevice(it) } }
                                }
                                text.contains("airplay", true) -> {
                                    upsertDevice(
                                        NetworkDevice(
                                            id = "airplay:$senderIp",
                                            name = "AirPlay / Smart TV ($senderIp)",
                                            ip = senderIp,
                                            port = 7000,
                                            type = NetworkDeviceType.WEB_TV,
                                            discoverySource = "mDNS AirPlay"
                                        )
                                    )
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (t: Throwable) {
            log("mDNS err: ${t.message}")
        }
        log("mDNS raw hits: $hits")
    }

    private fun buildMdnsPtrQuery(serviceName: String): ByteArray {
        val out = ByteArrayOutputStream()
        // DNS header: ID=0, Flags=0, QDCOUNT=1, AN/NS/AR=0
        out.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        serviceName.split('.').forEach { label ->
            val b = label.toByteArray(StandardCharsets.US_ASCII)
            out.write(b.size)
            out.write(b)
        }
        out.write(0) // root terminator
        out.write(byteArrayOf(0, 12)) // QTYPE = PTR (12)
        out.write(byteArrayOf(0, 1))  // QCLASS = IN (1)
        return out.toByteArray()
    }

    private suspend fun runSubnetScan(
        myIp: String,
        wifiNetwork: Network?,
        log: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val prefix = myIp.substringBeforeLast('.')
        if (prefix.count { it == '.' } != 2) return@withContext

        val candidateIps = LinkedHashSet<String>()
        runCatching {
            val arp = File("/proc/net/arp")
            if (arp.canRead()) {
                arp.readLines().drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    val ip = cols.firstOrNull()
                    if (ip != null && ip.startsWith("$prefix.") && ip != myIp && cols.getOrNull(3) != "00:00:00:00:00:00") {
                        candidateIps.add(ip)
                    }
                }
            }
        }
        for (i in 1..254) {
            val ip = "$prefix.$i"
            if (ip != myIp) candidateIps.add(ip)
        }

        val semaphore = Semaphore(32)
        var openCount = 0
        coroutineScope {
            candidateIps.map { ip ->
                async {
                    semaphore.withPermit {
                        if (probeHostComprehensive(ip, wifiNetwork)) openCount++
                    }
                }
            }.awaitAll()
        }
        log("LAN hosts responding: $openCount")
    }

    private suspend fun probeHostComprehensive(ip: String, wifiNetwork: Network?): Boolean {
        var foundAnything = false

        // 1. Check OmniVault peers
        if (isPortOpen(ip, 8080, 550, wifiNetwork)) {
            foundAnything = true
            val peer = DlnaCastClient.probeOmniVaultPeer(ip, 8080)
            if (peer != null) {
                upsertDevice(peer)
            } else {
                upsertDevice(
                    NetworkDevice(
                        id = "http8080:$ip",
                        name = resolveFriendlyHostname(ip) ?: "Web Server / Device ($ip)",
                        ip = ip,
                        port = 8080,
                        type = NetworkDeviceType.WEB_TV,
                        discoverySource = "LAN Port 8080"
                    )
                )
            }
        }
        if (isPortOpen(ip, 8081, 450, wifiNetwork)) {
            foundAnything = true
            DlnaCastClient.probeOmniVaultPeer(ip, 8081)?.let { upsertDevice(it) }
        }

        // 2. Check Google Cast V2 (8009) & DIAL (8008) & Android TV Remote v2 (6466/6467)
        val hasCast8009 = isPortOpen(ip, 8009, 600, wifiNetwork)
        val hasDial8008 = isPortOpen(ip, 8008, 500, wifiNetwork)
        val hasAtvRemote = if (!hasCast8009 && !hasDial8008) isPortOpen(ip, 6466, 480, wifiNetwork) else false
        if (hasCast8009 || hasDial8008 || hasAtvRemote) {
            foundAnything = true
            val castInfo = DlnaCastClient.probeDialCastDevice(ip)
            upsertDevice(
                castInfo?.copy(supportsDirectPlay = hasCast8009 || hasDial8008)
                    ?: NetworkDevice(
                        id = "cast:$ip",
                        name = if (hasAtvRemote && !hasCast8009) "Android TV ($ip)" else "Android TV / Cast ($ip)",
                        ip = ip,
                        port = if (hasCast8009) 8009 else 8008,
                        type = NetworkDeviceType.CAST_DEVICE,
                        dialAppUrl = if (hasDial8008) "http://$ip:8008/apps" else null,
                        supportsDirectPlay = hasCast8009,
                        discoverySource = when {
                            hasCast8009 -> "Cast V2 (8009)"
                            hasAtvRemote -> "Android TV (6466)"
                            else -> "DIAL (8008)"
                        }
                    )
            )
            return true
        }

        // 3. Roku / Samsung / LG WebOS / AirPlay / ADB
        if (isPortOpen(ip, 8060, 480, wifiNetwork)) {
            DlnaCastClient.probeRokuDevice(ip)?.let { upsertDevice(it); return true }
        }
        if (isPortOpen(ip, 8001, 480, wifiNetwork)) {
            DlnaCastClient.probeSamsungTv(ip)?.let { upsertDevice(it); return true }
        }
        if (isPortOpen(ip, 3000, 400, wifiNetwork) || isPortOpen(ip, 3001, 400, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "webtv:$ip",
                    name = "Smart TV / WebOS ($ip)",
                    ip = ip,
                    port = 3000,
                    type = NetworkDeviceType.WEB_TV,
                    discoverySource = "WebOS (3000)"
                )
            )
            return true
        }
        if (isPortOpen(ip, 7000, 400, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "airplay:$ip",
                    name = "AirPlay / Smart TV ($ip)",
                    ip = ip,
                    port = 7000,
                    type = NetworkDeviceType.WEB_TV,
                    discoverySource = "AirPlay (7000)"
                )
            )
            return true
        }
        if (isPortOpen(ip, 5555, 420, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "adb:$ip",
                    name = "Android Device / TV (ADB) ($ip)",
                    ip = ip,
                    port = 5555,
                    type = NetworkDeviceType.WEB_TV,
                    discoverySource = "ADB Wi-Fi (5555)"
                )
            )
            return true
        }

        // 4. PC / NAS / Router / General LAN devices so user sees ALL devices on same network
        if (isPortOpen(ip, 445, 420, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "smb:$ip",
                    name = resolveFriendlyHostname(ip) ?: "PC / File Share ($ip)",
                    ip = ip,
                    port = 445,
                    type = NetworkDeviceType.PC_SHARE,
                    discoverySource = "SMB (445)"
                )
            )
            return true
        }
        if (isPortOpen(ip, 21, 380, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "ftp:$ip",
                    name = resolveFriendlyHostname(ip) ?: "FTP Server ($ip)",
                    ip = ip,
                    port = 21,
                    type = NetworkDeviceType.PC_SHARE,
                    discoverySource = "FTP (21)"
                )
            )
            return true
        }
        if (!foundAnything && isPortOpen(ip, 80, 350, wifiNetwork)) {
            val isRouter = ip.endsWith(".1")
            upsertDevice(
                NetworkDevice(
                    id = "lan:$ip:80",
                    name = resolveFriendlyHostname(ip) ?: if (isRouter) "Wi-Fi Router ($ip)" else "LAN Device ($ip)",
                    ip = ip,
                    port = 80,
                    type = if (isRouter) NetworkDeviceType.ROUTER else NetworkDeviceType.UNKNOWN,
                    discoverySource = if (isRouter) "Router Admin (HTTP 80)" else "HTTP (80)"
                )
            )
            return true
        }
        if (!foundAnything && isPortOpen(ip, 22, 350, wifiNetwork)) {
            upsertDevice(
                NetworkDevice(
                    id = "lan:$ip:22",
                    name = resolveFriendlyHostname(ip) ?: "Linux / SSH Device ($ip)",
                    ip = ip,
                    port = 22,
                    type = NetworkDeviceType.PC_SHARE,
                    discoverySource = "SSH (22)"
                )
            )
            return true
        }

        return foundAnything
    }

    private fun startNsdDiscovery(serviceType: String, myIp: String, log: (String) -> Unit) {
        try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val cb = object : NsdManager.ServiceInfoCallback {
                            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {}
                            override fun onServiceUpdated(info: NsdServiceInfo) {
                                handleResolvedNsdService(serviceType, info, myIp)
                            }
                            override fun onServiceLost() {}
                            override fun onServiceInfoCallbackUnregistered() {}
                        }
                        synchronized(nsdCallbacks) { nsdCallbacks.add(cb) }
                        runCatching { nsd.registerServiceInfoCallback(service, Executors.newSingleThreadExecutor(), cb) }
                    } else {
                        scope.launch {
                            resolveMutex.withLock {
                                runCatching {
                                    @Suppress("DEPRECATION")
                                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                                        override fun onServiceResolved(info: NsdServiceInfo) {
                                            handleResolvedNsdService(serviceType, info, myIp)
                                        }
                                    })
                                }
                                delay(450)
                            }
                        }
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    log("NSD $serviceType err $errorCode")
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            synchronized(nsdListeners) { nsdListeners.add(listener) }
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
        }
    }

    private fun handleResolvedNsdService(serviceType: String, info: NsdServiceInfo, myIp: String) {
        val hostIp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        } ?: return
        if (hostIp == myIp) return
        val port = info.port
        val rawName = info.serviceName ?: "Device ($hostIp)"

        when {
            serviceType.contains("omnivault") -> {
                scope.launch {
                    val peer = DlnaCastClient.probeOmniVaultPeer(hostIp, port)
                    upsertDevice(
                        peer ?: NetworkDevice(
                            id = "omnivault:$hostIp:$port",
                            name = "$rawName (OmniVault)",
                            ip = hostIp,
                            port = port,
                            type = NetworkDeviceType.OMNIVAULT_PEER,
                            omniVaultUrl = "http://$hostIp:$port",
                            supportsDirectPlay = true,
                            supportsBrowseFiles = true,
                            discoverySource = "mDNS OmniVault"
                        )
                    )
                }
            }
            serviceType.contains("googlecast") -> {
                val friendly = rawName.substringBeforeLast('-').ifBlank { "Android TV ($hostIp)" }
                upsertDevice(
                    NetworkDevice(
                        id = "cast:$hostIp",
                        name = friendly,
                        ip = hostIp,
                        port = 8009,
                        type = NetworkDeviceType.CAST_DEVICE,
                        dialAppUrl = "http://$hostIp:8008/apps",
                        supportsDirectPlay = true,
                        discoverySource = "mDNS Google Cast"
                    )
                )
            }
            serviceType.contains("androidtvremote") -> {
                upsertDevice(
                    NetworkDevice(
                        id = "cast:$hostIp",
                        name = rawName.ifBlank { "Android TV ($hostIp)" },
                        ip = hostIp,
                        port = 8009,
                        type = NetworkDeviceType.CAST_DEVICE,
                        supportsDirectPlay = true,
                        discoverySource = "mDNS Android TV"
                    )
                )
            }
            serviceType.contains("mediarenderer") -> {
                upsertDevice(
                    NetworkDevice(
                        id = "dlna:$hostIp:$port",
                        name = rawName.ifBlank { "Media Renderer ($hostIp)" },
                        ip = hostIp,
                        port = port,
                        type = NetworkDeviceType.DLNA_TV,
                        discoverySource = "mDNS DLNA"
                    )
                )
            }
            serviceType.contains("airplay") -> {
                upsertDevice(
                    NetworkDevice(
                        id = "airplay:$hostIp",
                        name = rawName,
                        ip = hostIp,
                        port = port,
                        type = NetworkDeviceType.WEB_TV,
                        discoverySource = "mDNS AirPlay"
                    )
                )
            }
            serviceType.contains("smb") -> {
                upsertDevice(
                    NetworkDevice(
                        id = "smb:$hostIp",
                        name = rawName,
                        ip = hostIp,
                        port = port,
                        type = NetworkDeviceType.PC_SHARE,
                        discoverySource = "mDNS SMB"
                    )
                )
            }
        }
    }

    private fun stopNsdListeners() {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        synchronized(nsdListeners) {
            nsdListeners.forEach { listener -> runCatching { nsd.stopServiceDiscovery(listener) } }
            nsdListeners.clear()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            synchronized(nsdCallbacks) {
                nsdCallbacks.forEach { cb ->
                    runCatching { nsd.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback) }
                }
                nsdCallbacks.clear()
            }
        }
    }

    private fun upsertDevice(device: NetworkDevice) {
        synchronized(deviceMap) {
            val existingKey = deviceMap.entries.firstOrNull {
                it.value.ip == device.ip && (
                    it.value.type == device.type ||
                        it.value.type == NetworkDeviceType.UNKNOWN ||
                        (device.type == NetworkDeviceType.DLNA_TV && it.value.avTransportUrl == null) ||
                        (device.type == NetworkDeviceType.CAST_DEVICE && it.value.type != NetworkDeviceType.OMNIVAULT_PEER) ||
                        (device.type == NetworkDeviceType.OMNIVAULT_PEER && it.value.omniVaultUrl == null)
                    )
            }?.key
            if (existingKey != null && existingKey != device.id) {
                val old = deviceMap[existingKey]!!
                val merged = device.copy(
                    avTransportUrl = device.avTransportUrl ?: old.avTransportUrl,
                    renderingControlUrl = device.renderingControlUrl ?: old.renderingControlUrl,
                    dialAppUrl = device.dialAppUrl ?: old.dialAppUrl,
                    omniVaultUrl = device.omniVaultUrl ?: old.omniVaultUrl,
                    supportsDirectPlay = device.supportsDirectPlay || old.supportsDirectPlay,
                    supportsBrowseFiles = device.supportsBrowseFiles || old.supportsBrowseFiles,
                    name = if (device.name.startsWith("Android TV / Cast") || device.name.startsWith("LAN Device") || device.name.startsWith("Device (")) {
                        if (!old.name.startsWith("LAN Device")) old.name else device.name
                    } else device.name
                )
                deviceMap.remove(existingKey)
                deviceMap[device.id] = merged
            } else {
                deviceMap[device.id] = device
            }

            _devices.value = deviceMap.values.sortedWith(
                compareByDescending<NetworkDevice> { it.supportsDirectPlay }
                    .thenByDescending { it.supportsBrowseFiles }
                    .thenByDescending { it.type != NetworkDeviceType.UNKNOWN }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    private fun findWifiNetwork(): Network? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            @Suppress("DEPRECATION")
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun findNetworkInterfaceForIp(ip: String): NetworkInterface? {
        return try {
            val intfs = NetworkInterface.getNetworkInterfaces() ?: return null
            for (intf in intfs) {
                for (addr in intf.inetAddresses) {
                    if (addr.hostAddress == ip) return intf
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int, wifiNetwork: Network?): Boolean {
        return try {
            val socket = Socket()
            runCatching { wifiNetwork?.bindSocket(socket) }
            socket.use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveFriendlyHostname(ip: String): String? {
        return try {
            val host = InetAddress.getByName(ip).canonicalHostName
            if (host.isNotBlank() && host != ip) host else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.createMulticastLock("OmniVault:SsdpMulticastLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) {
            null
        }
    }
}
