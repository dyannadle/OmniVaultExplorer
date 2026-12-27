package com.omnivault.explorer.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

data class DiscoveredServiceHost(
    val ip: String,
    val openPorts: List<Int>,
    val services: List<String>
)

/**
 * Advanced LAN Power Tools:
 * - Self-test local HTTP server (/api/info)
 * - Fast /24 LAN service scanner (SMB 445, FTP 21/2121, SFTP 22/8022, LocalSend 53317, OmniVault 8080, ADB 5555, Cast 8009)
 * - Wake-on-LAN (WoL) UDP Magic Packet sender
 */
object LanPowerTools {

    private val SERVICE_PORTS = listOf(
        445 to "SMB",
        21 to "FTP",
        2121 to "FTP-2121",
        22 to "SFTP",
        8022 to "Termux-SFTP",
        53317 to "LocalSend",
        8080 to "OmniVault/HTTP",
        5555 to "ADB",
        8009 to "Cast",
        80 to "HTTP"
    )

    suspend fun selfTestLocalServer(ip: String, port: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL("http://$ip:$port/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) true to "✓ Server LIVE & reachable at http://$ip:$port/d"
            else false to "HTTP $code from $ip:$port"
        } catch (t: Throwable) {
            false to "Server self-test failed: ${t.message ?: "Not reachable"}"
        }
    }

    suspend fun scanLanForServices(localIp: String): List<DiscoveredServiceHost> = withContext(Dispatchers.IO) {
        val parts = localIp.split('.')
        if (parts.size != 4) return@withContext emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val myLast = parts[3].toIntOrNull()

        coroutineScope {
            (1..254).filter { it != myLast }.chunked(32).flatMap { batch ->
                batch.map { host ->
                    async {
                        val ip = "$prefix.$host"
                        val open = mutableListOf<Int>()
                        val labels = mutableListOf<String>()
                        for ((p, lbl) in SERVICE_PORTS) {
                            val ok = runCatching {
                                Socket().use { s -> s.connect(InetSocketAddress(ip, p), 180); true }
                            }.getOrDefault(false)
                            if (ok) {
                                open.add(p)
                                labels.add(lbl)
                            }
                        }
                        if (open.isNotEmpty()) DiscoveredServiceHost(ip, open, labels) else null
                    }
                }.awaitAll().filterNotNull()
            }
        }
    }

    suspend fun sendWakeOnLan(macAddress: String, broadcastIp: String = "255.255.255.255", port: Int = 9): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = macAddress.trim().replace(":", "").replace("-", "").replace(".", "")
                require(clean.length == 12 && clean.all { it.digitToIntOrNull(16) != null }) {
                    "Enter a valid MAC address (e.g. AA:BB:CC:DD:EE:FF)"
                }
                val macBytes = ByteArray(6) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                val packet = ByteArray(6 + 16 * 6)
                for (i in 0 until 6) packet[i] = 0xFF.toByte()
                for (i in 0 until 16) System.arraycopy(macBytes, 0, packet, 6 + i * 6, 6)
                val target = InetAddress.getByName(broadcastIp.ifBlank { "255.255.255.255" })
                DatagramSocket().use { ds ->
                    ds.broadcast = true
                    ds.send(DatagramPacket(packet, packet.size, target, port))
                }
            }
        }
}
