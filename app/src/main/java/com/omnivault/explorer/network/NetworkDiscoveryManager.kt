package com.omnivault.explorer.network

import android.content.Context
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Multi-protocol same-network device discovery + direct cast session controller:
 * 1) SSDP / UPnP / DLNA multicast (Smart TVs, Android TV, Kodi, VLC, Xbox, receivers)
 * 2) Android NSD / mDNS (_omnivault._tcp., _googlecast._tcp., _airplay._tcp.)
 * 3) Concurrent LAN /24 subnet & ARP scan for OmniVault peers, Roku, DIAL/Cast, Samsung, SMB/FTP/PC
 * 4) Manual IP addition for networks where routers block multicast
 */
class NetworkDiscoveryManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<NetworkDevice>>(emptyList())
    val devices: StateFlow<List<NetworkDevice>> = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanStatus = MutableStateFlow("Tap Scan to find TVs & devices on your Wi-Fi")
    val scanStatus: StateFlow<String> = _scanStatus.asStateFlow()

    private val _castSession = MutableStateFlow(CastSessionState())
    val castSession: StateFlow<CastSessionState> = _castSession.asStateFlow()

    private val deviceMap = linkedMapOf<String, NetworkDevice>()
    private var scanJob: Job? = null
    private var positionJob: Job? = null
    private val nsdListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val selfName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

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
        _scanStatus.value = "Scanning ${net.interfaceLabel} (${net.primaryIp})..."

        scanJob = scope.launch {
            val myIp = net.primaryIp
            val multicastLock = acquireMulticastLock()
            try {
                // Start NSD mDNS listeners in parallel
                startNsdDiscovery("_omnivault._tcp.", myIp)
                startNsdDiscovery("_googlecast._tcp.", myIp)
                startNsdDiscovery("_airplay._tcp.", myIp)

                coroutineScope {
                    val ssdpJob = async { runSsdpDiscovery(myIp) }
                    val subnetJob = async { runSubnetScan(myIp) }
                    ssdpJob.await()
                    subnetJob.await()
                }
                val count = _devices.value.size
                _scanStatus.value = if (count == 0) {
                    "No TVs found on ${myIp.substringBeforeLast('.')}.x — check AP isolation or add IP manually"
                } else {
                    "Found $count device${if (count == 1) "" else "s"} on same network"
                }
            } finally {
                // Keep NSD running briefly then release
                delay(1500)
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

    /** Manually probe an IP address (useful when router multicast/broadcast is blocked). */
    suspend fun addDeviceByIp(rawIp: String): NetworkDevice? = withContext(Dispatchers.IO) {
        val ip = rawIp.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
        val customPort = rawIp.trim().removePrefix("http://").removePrefix("https://").substringAfter(':', "").substringBefore('/').toIntOrNull()
        if (ip.isBlank()) return@withContext null

        val found = mutableListOf<NetworkDevice>()
        val ovPort = customPort ?: 8080
        DlnaCastClient.probeOmniVaultPeer(ip, ovPort)?.let { found.add(it) }
        if (customPort == null || customPort != 8081) {
            DlnaCastClient.probeOmniVaultPeer(ip, 8081)?.let { found.add(it) }
        }
        DlnaCastClient.probeDialCastDevice(ip)?.let { found.add(it) }
        DlnaCastClient.probeRokuDevice(ip)?.let { found.add(it) }
        DlnaCastClient.probeSamsungTv(ip)?.let { found.add(it) }

        val target = found.firstOrNull() ?: if (isPortOpen(ip, ovPort, 1000)) {
            NetworkDevice(
                id = "manual:$ip:$ovPort",
                name = "Device ($ip:$ovPort)",
                ip = ip,
                port = ovPort,
                type = NetworkDeviceType.WEB_TV,
                discoverySource = "Manual"
            )
        } else {
            NetworkDevice(
                id = "manual:$ip",
                name = "Added Device ($ip)",
                ip = ip,
                port = ovPort,
                type = NetworkDeviceType.UNKNOWN,
                discoverySource = "Manual"
            )
        }
        upsertDevice(target)
        found.drop(1).forEach { upsertDevice(it) }
        target
    }

    /** Auto-starts local HTTP server if needed and casts a local file directly to the chosen TV/device. */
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
        val result = when {
            device.type == NetworkDeviceType.OMNIVAULT_PEER && device.supportsDirectPlay ->
                DlnaCastClient.playOnOmniVaultPeer(device, url, file.name, mime, selfName)
            device.avTransportUrl != null ->
                DlnaCastClient.playOnDlna(device, url, file.name, mime)
            else ->
                DlnaCastClient.CastActionResult(
                    false,
                    "${device.name} doesn't advertise DLNA or OmniVault receiver. Use System Cast or open the TV URL in its browser."
                )
        }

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
        val result = when {
            device.type == NetworkDeviceType.OMNIVAULT_PEER && device.supportsDirectPlay ->
                DlnaCastClient.playOnOmniVaultPeer(device, url, title, mime, selfName)
            device.avTransportUrl != null ->
                DlnaCastClient.playOnDlna(device, url, title, mime)
            device.dialAppUrl != null && (url.contains("youtube.com", true) || url.contains("youtu.be", true)) ->
                DlnaCastClient.launchOnDial(device, url)
            else ->
                DlnaCastClient.CastActionResult(false, "Direct URL push not supported by ${device.name}")
        }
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

    fun togglePause() {
        val session = _castSession.value
        val device = session.device ?: return
        scope.launch {
            val ok = if (session.isPlaying) DlnaCastClient.pauseDlna(device) else DlnaCastClient.resumeDlna(device)
            if (ok) {
                _castSession.value = _castSession.value.copy(isPlaying = !session.isPlaying)
            }
        }
    }

    fun stopCast() {
        val device = _castSession.value.device
        positionJob?.cancel()
        positionJob = null
        if (device != null && device.avTransportUrl != null) {
            scope.launch { DlnaCastClient.stopDlna(device) }
        }
        _castSession.value = CastSessionState()
    }

    fun seekTo(seconds: Int) {
        val device = _castSession.value.device ?: return
        if (device.avTransportUrl == null) return
        val clamped = seconds.coerceAtLeast(0)
        _castSession.value = _castSession.value.copy(positionSec = clamped)
        scope.launch { DlnaCastClient.seekDlna(device, clamped) }
    }

    fun setVolume(volume: Int) {
        val device = _castSession.value.device ?: return
        val clamped = volume.coerceIn(0, 100)
        _castSession.value = _castSession.value.copy(volume = clamped)
        if (device.renderingControlUrl != null) {
            scope.launch { DlnaCastClient.setVolumeDlna(device, clamped) }
        }
    }

    fun toggleMute() {
        val session = _castSession.value
        val device = session.device ?: return
        val next = !session.isMuted
        _castSession.value = session.copy(isMuted = next)
        if (device.renderingControlUrl != null) {
            scope.launch { DlnaCastClient.setMuteDlna(device, next) }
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

    private suspend fun runSsdpDiscovery(myIp: String) = withContext(Dispatchers.IO) {
        val targets = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
            "urn:dial-multiscreen-org:service:dial:1",
            "ssdp:all"
        )
        val locations = LinkedHashSet<Pair<String, String>>()
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 700
                val group = InetAddress.getByName("239.255.255.250")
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

                val deadline = System.currentTimeMillis() + 3200L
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
                        // Receive timeout tick
                    }
                }
            }
        } catch (_: Throwable) {
        }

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

    private suspend fun runSubnetScan(myIp: String) = withContext(Dispatchers.IO) {
        val prefix = myIp.substringBeforeLast('.')
        if (prefix.count { it == '.' } != 2) return@withContext

        val candidateIps = LinkedHashSet<String>()
        // Read ARP table hints first (works on many Android builds & always on rooted phones)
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
        // Scan all typical LAN hosts concurrently for media/sharing ports
        for (i in 1..254) {
            val ip = "$prefix.$i"
            if (ip != myIp) candidateIps.add(ip)
        }

        val semaphore = Semaphore(28)
        coroutineScope {
            candidateIps.map { ip ->
                async {
                    semaphore.withPermit {
                        probeHostFast(ip)
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun probeHostFast(ip: String) {
        // Check highest-value TV & peer ports first
        if (isPortOpen(ip, 8080, 260)) {
            DlnaCastClient.probeOmniVaultPeer(ip, 8080)?.let { upsertDevice(it) }
        }
        if (isPortOpen(ip, 8081, 220)) {
            DlnaCastClient.probeOmniVaultPeer(ip, 8081)?.let { upsertDevice(it) }
        }
        if (isPortOpen(ip, 8008, 260)) {
            val cast = DlnaCastClient.probeDialCastDevice(ip)
            upsertDevice(
                cast ?: NetworkDevice(
                    id = "cast:$ip",
                    name = "Cast / Smart TV ($ip)",
                    ip = ip,
                    port = 8008,
                    type = NetworkDeviceType.CAST_DEVICE,
                    dialAppUrl = "http://$ip:8008/apps",
                    discoverySource = "LAN Port 8008"
                )
            )
            return
        }
        if (isPortOpen(ip, 8060, 240)) {
            val roku = DlnaCastClient.probeRokuDevice(ip)
            if (roku != null) {
                upsertDevice(roku)
                return
            }
        }
        if (isPortOpen(ip, 8001, 240)) {
            val samsung = DlnaCastClient.probeSamsungTv(ip)
            if (samsung != null) {
                upsertDevice(samsung)
                return
            }
        }
        if (isPortOpen(ip, 3000, 200) || isPortOpen(ip, 3001, 200)) {
            upsertDevice(
                NetworkDevice(
                    id = "webtv:$ip",
                    name = "Smart TV / WebOS ($ip)",
                    ip = ip,
                    port = 3000,
                    type = NetworkDeviceType.WEB_TV,
                    discoverySource = "LAN Port 3000"
                )
            )
            return
        }
        if (isPortOpen(ip, 445, 220)) {
            val host = resolveFriendlyHostname(ip) ?: "PC / Share ($ip)"
            upsertDevice(
                NetworkDevice(
                    id = "smb:$ip",
                    name = host,
                    ip = ip,
                    port = 445,
                    type = NetworkDeviceType.PC_SHARE,
                    discoverySource = "SMB/LAN"
                )
            )
        }
    }

    private fun startNsdDiscovery(serviceType: String, myIp: String) {
        try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostIp = info.host?.hostAddress ?: return
                                if (hostIp == myIp) return
                                val port = info.port
                                val name = info.serviceName ?: "Device ($hostIp)"
                                when {
                                    serviceType.contains("omnivault") -> {
                                        scope.launch {
                                            val peer = DlnaCastClient.probeOmniVaultPeer(hostIp, port)
                                            upsertDevice(
                                                peer ?: NetworkDevice(
                                                    id = "omnivault:$hostIp:$port",
                                                    name = "$name (OmniVault)",
                                                    ip = hostIp,
                                                    port = port,
                                                    type = NetworkDeviceType.OMNIVAULT_PEER,
                                                    omniVaultUrl = "http://$hostIp:$port",
                                                    supportsDirectPlay = true,
                                                    supportsBrowseFiles = true,
                                                    discoverySource = "mDNS"
                                                )
                                            )
                                        }
                                    }
                                    serviceType.contains("googlecast") -> {
                                        upsertDevice(
                                            NetworkDevice(
                                                id = "cast:$hostIp",
                                                name = name.substringBefore('-').ifBlank { "Cast TV ($hostIp)" },
                                                ip = hostIp,
                                                port = port,
                                                type = NetworkDeviceType.CAST_DEVICE,
                                                dialAppUrl = "http://$hostIp:8008/apps",
                                                discoverySource = "mDNS Cast"
                                            )
                                        )
                                    }
                                    serviceType.contains("airplay") -> {
                                        upsertDevice(
                                            NetworkDevice(
                                                id = "airplay:$hostIp",
                                                name = name,
                                                ip = hostIp,
                                                port = port,
                                                type = NetworkDeviceType.WEB_TV,
                                                discoverySource = "mDNS AirPlay"
                                            )
                                        )
                                    }
                                }
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            nsdListeners.add(listener)
            nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
        }
    }

    private fun stopNsdListeners() {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdListeners.forEach { listener ->
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        nsdListeners.clear()
    }

    private fun upsertDevice(device: NetworkDevice) {
        synchronized(deviceMap) {
            // Merge by IP + capability priority so DLNA/OmniVault upgrades generic port detections
            val existingKey = deviceMap.entries.firstOrNull {
                it.value.ip == device.ip && (
                    it.value.type == device.type ||
                        it.value.type == NetworkDeviceType.UNKNOWN ||
                        (device.type == NetworkDeviceType.DLNA_TV && it.value.avTransportUrl == null) ||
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
                    name = if (device.name.startsWith("Cast / Smart TV") || device.name.startsWith("Added Device")) old.name else device.name
                )
                deviceMap.remove(existingKey)
                deviceMap[device.id] = merged
            } else {
                deviceMap[device.id] = device
            }

            // Sort direct-play capable devices first!
            _devices.value = deviceMap.values.sortedWith(
                compareByDescending<NetworkDevice> { it.supportsDirectPlay }
                    .thenByDescending { it.supportsBrowseFiles }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { s ->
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
