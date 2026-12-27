package com.omnivault.explorer.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.omnivault.explorer.MainActivity
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.RemotePlayRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.URLEncoder

data class TvServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val ipAddresses: List<String> = emptyList(),
    val port: Int = 8080,
    val pinEnabled: Boolean = false,
    val pinCode: String = "",
    val allowUpload: Boolean = true,
    val rootPath: String = "",
    val networkWarning: String? = null,
    val mDnsRegistered: Boolean = false,
    val bytesServed: Long = 0L,
    val requestCount: Int = 0,
    val startedAt: Long = 0L,
    val recentLogs: List<String> = emptyList(),
    val lastActivity: String = "Server stopped",
    val error: String? = null
)

class TvServerService : Service() {

    private var server: LocalTvHttpServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }

        val port = intent?.getIntExtra(EXTRA_PORT, 8080) ?: 8080
        val pinEnabled = intent?.getBooleanExtra(EXTRA_PIN_ENABLED, false) ?: false
        val pinCode = intent?.getStringExtra(EXTRA_PIN_CODE) ?: "1234"
        val allowUpload = intent?.getBooleanExtra(EXTRA_ALLOW_UPLOAD, true) ?: true
        val rootPath = intent?.getStringExtra(EXTRA_ROOT_PATH)
            ?: Environment.getExternalStorageDirectory().absolutePath

        startServer(port, pinEnabled, pinCode, allowUpload, rootPath)
        return START_STICKY
    }

    private fun startServer(
        port: Int,
        pinEnabled: Boolean,
        pinCode: String,
        allowUpload: Boolean,
        rootPath: String
    ) {
        stopServer()
        createNotificationChannel()
        val netStatus = FileUtils.getNetworkStatus(this)
        val ips = netStatus.allIps
        val displayIp = netStatus.primaryIp ?: "127.0.0.1"
        val url = "http://$displayIp:$port"

        try {
            val notif = buildNotification(url, netStatus.warning)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Throwable) {
            // Do not crash if Android 14+ rejects foreground promotion temporarily
        }

        acquireLocks()

        try {
            val httpServer = LocalTvHttpServer(
                port = port,
                rootDir = File(rootPath),
                linkStore = OmniVaultApp.instance.linkBridgeStore,
                pinCode = if (pinEnabled) pinCode else null,
                allowUpload = allowUpload,
                onClientActivity = { msg ->
                    val cur = _state.value
                    val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
                    _state.value = cur.copy(
                        lastActivity = msg,
                        requestCount = cur.requestCount + 1,
                        recentLogs = (listOf("[$stamp] $msg") + cur.recentLogs).take(12)
                    )
                },
                onRemotePlayRequest = { req ->
                    handleIncomingRemotePlay(req)
                },
                onBytesServed = { delta ->
                    val cur = _state.value
                    _state.value = cur.copy(bytesServed = cur.bytesServed + delta)
                }
            )
            httpServer.start()
            server = httpServer
            val registered = registerNsdService(port)
            _state.value = TvServerState(
                isRunning = true,
                url = url,
                ipAddresses = ips,
                port = port,
                pinEnabled = pinEnabled,
                pinCode = pinCode,
                allowUpload = allowUpload,
                rootPath = rootPath,
                networkWarning = netStatus.warning,
                mDnsRegistered = registered,
                bytesServed = 0L,
                requestCount = 0,
                startedAt = System.currentTimeMillis(),
                recentLogs = listOf("Server started on $url"),
                lastActivity = if (netStatus.warning == null) "Listening on $url" else "Listening locally (connect Wi-Fi/Hotspot for TV)",
                error = null
            )
        } catch (t: Throwable) {
            releaseLocks()
            _state.value = _state.value.copy(
                isRunning = false,
                error = "Could not start server on port $port: ${t.message}"
            )
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
        }
    }

    private fun handleIncomingRemotePlay(req: RemotePlayRequest) {
        try {
            OmniVaultApp.instance.publishRemotePlay(req)
            // Bring MainActivity forward so Android TV / second phone immediately plays it hands-free
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_REMOTE_PLAY_ID, req.id)
            }
            runCatching { startActivity(launch) }
        } catch (_: Throwable) {
        }
    }

    private fun registerNsdService(port: Int): Boolean {
        return try {
            val mgr = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return false
            nsdManager = mgr
            val deviceName = "OmniVault-${Build.MODEL}".replace(Regex("[^a-zA-Z0-9-]"), "-").take(30)
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = deviceName
                serviceType = "_omnivault._tcp."
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {
                    _state.value = _state.value.copy(mDnsRegistered = true)
                }
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                    _state.value = _state.value.copy(mDnsRegistered = false)
                }
                override fun onServiceUnregistered(info: NsdServiceInfo) {
                    _state.value = _state.value.copy(mDnsRegistered = false)
                }
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun unregisterNsdService() {
        val mgr = nsdManager
        val listener = registrationListener
        if (mgr != null && listener != null) {
            runCatching { mgr.unregisterService(listener) }
        }
        registrationListener = null
    }

    private fun acquireLocks() {
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm?.createWifiLock(lockMode, "OmniVault:TvServerWifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) {
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OmniVault:TvServerWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L) // max 6h safety cap
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun stopServer() {
        unregisterNsdService()
        server?.stop()
        server = null
        releaseLocks()
        _state.value = _state.value.copy(
            isRunning = false,
            mDnsRegistered = false,
            lastActivity = "Server stopped"
        )
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TV Local Host Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps your phone files and link sync available to your TV browser"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(url: String, warning: String?): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, TvServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (warning != null) "Waiting for Wi-Fi / Hotspot" else "Open $url on your TV or cast directly"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle("OmniVault TV Server Active")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "omnivault_tv_server"
        const val NOTIF_ID = 7001
        const val ACTION_START = "com.omnivault.explorer.TV_START"
        const val ACTION_STOP = "com.omnivault.explorer.TV_STOP"
        const val EXTRA_PORT = "port"
        const val EXTRA_PIN_ENABLED = "pin_enabled"
        const val EXTRA_PIN_CODE = "pin_code"
        const val EXTRA_ALLOW_UPLOAD = "allow_upload"
        const val EXTRA_ROOT_PATH = "root_path"
        const val EXTRA_REMOTE_PLAY_ID = "remote_play_id"

        private val _state = MutableStateFlow(
            TvServerState(rootPath = Environment.getExternalStorageDirectory().absolutePath)
        )
        val state: StateFlow<TvServerState> = _state.asStateFlow()

        fun start(
            context: Context,
            port: Int,
            pinEnabled: Boolean,
            pinCode: String,
            allowUpload: Boolean,
            rootPath: String = Environment.getExternalStorageDirectory().absolutePath
        ) {
            val intent = Intent(context, TvServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_PIN_ENABLED, pinEnabled)
                putExtra(EXTRA_PIN_CODE, pinCode)
                putExtra(EXTRA_ALLOW_UPLOAD, allowUpload)
                putExtra(EXTRA_ROOT_PATH, rootPath)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, TvServerService::class.java).apply { action = ACTION_STOP }
                )
            }
        }

        private val stagedFiles = java.util.concurrent.ConcurrentHashMap<String, File>()

        @Volatile
        private var browserNowPlaying: RemotePlayRequest? = null

        fun getBrowserPush(): RemotePlayRequest? = browserNowPlaying

        fun clearBrowserPush() {
            browserNowPlaying = null
        }

        suspend fun pushLocalFileToTvBrowser(context: Context, file: File): String? {
            val url = ensureStartedAndBuildFileUrl(context, file) ?: return null
            // Use relative path when possible so TV browser works regardless of origin
            val relPart = if (url.contains("/api/")) url.substring(url.indexOf("/api/")) else url
            val req = RemotePlayRequest(
                id = java.util.UUID.randomUUID().toString(),
                url = relPart,
                title = file.name,
                mimeType = FileUtils.getMimeType(file.name),
                sender = "Phone",
                timestamp = System.currentTimeMillis()
            )
            browserNowPlaying = req
            return url
        }

        fun resolveStagedFile(token: String): File? = if (token.isBlank()) null else stagedFiles[token]

        /** Ensures tvState.url stays fresh if the phone switched between Wi-Fi and Hotspot. */
        fun refreshActiveUrl(context: Context): String {
            val cur = _state.value
            val net = FileUtils.getNetworkStatus(context)
            val liveIp = net.primaryIp ?: cur.ipAddresses.firstOrNull() ?: "127.0.0.1"
            val liveUrl = "http://$liveIp:${cur.port}"
            if (cur.isRunning && cur.url != liveUrl) {
                _state.value = cur.copy(url = liveUrl, ipAddresses = net.allIps, networkWarning = net.warning)
            }
            return liveUrl
        }

        /** Starts the HTTP server if needed and waits up to 2.5s until it is listening. */
        suspend fun startAndWait(context: Context, port: Int = 8080): Boolean {
            val cur = _state.value
            if (!cur.isRunning) {
                start(
                    context = context,
                    port = port,
                    pinEnabled = false,
                    pinCode = cur.pinCode.ifBlank { "1234" },
                    allowUpload = true,
                    rootPath = cur.rootPath.ifBlank { Environment.getExternalStorageDirectory().absolutePath }
                )
                repeat(25) {
                    if (_state.value.isRunning) return true
                    delay(100)
                }
            }
            refreshActiveUrl(context)
            return _state.value.isRunning
        }

        /** Ensures TV server is started and builds a direct HTTP stream URL for ANY local or staged file (including Android/data). */
        suspend fun ensureStartedAndBuildFileUrl(context: Context, file: File): String? {
            val current = _state.value
            val rootPath = current.rootPath.ifBlank { Environment.getExternalStorageDirectory().absolutePath }
            if (!current.isRunning) {
                start(
                    context = context,
                    port = current.port,
                    pinEnabled = false,
                    pinCode = current.pinCode.ifBlank { "1234" },
                    allowUpload = current.allowUpload,
                    rootPath = rootPath
                )
                repeat(25) {
                    if (_state.value.isRunning) return@repeat
                    delay(100)
                }
            }
            val active = _state.value
            if (!active.isRunning) return null
            val net = FileUtils.getNetworkStatus(context)
            val ip = net.primaryIp ?: active.ipAddresses.firstOrNull() ?: return null
            val canonicalRoot = runCatching { File(active.rootPath).canonicalPath }.getOrDefault(active.rootPath)
            val canonicalFile = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            return if (canonicalFile.startsWith("$canonicalRoot/")) {
                val rel = canonicalFile.removePrefix(canonicalRoot).trimStart('/')
                val encoded = URLEncoder.encode(rel, "UTF-8").replace("+", "%20")
                val pinPart = if (active.pinEnabled && active.pinCode.isNotBlank()) "&pin=${URLEncoder.encode(active.pinCode, "UTF-8")}" else ""
                "http://$ip:${active.port}/api/file?path=$encoded$pinPart"
            } else {
                // File is in Shizuku cache (from Android/data or Android/obb) or SD/USB — expose via unguessable cast token
                val token = java.util.UUID.randomUUID().toString().replace("-", "")
                stagedFiles[token] = file
                "http://$ip:${active.port}/api/cast-stage?token=$token"
            }
        }
    }
}
