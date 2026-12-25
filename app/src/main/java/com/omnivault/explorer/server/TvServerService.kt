package com.omnivault.explorer.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.omnivault.explorer.MainActivity
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.FileUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class TvServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val ipAddresses: List<String> = emptyList(),
    val port: Int = 8080,
    val pinEnabled: Boolean = false,
    val pinCode: String = "",
    val allowUpload: Boolean = true,
    val rootPath: String = "",
    val lastActivity: String = "Server stopped",
    val error: String? = null
)

class TvServerService : Service() {

    private var server: LocalTvHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            stopForeground(STOP_FOREGROUND_REMOVE)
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
        val ips = FileUtils.getLocalIpAddresses()
        val displayIp = ips.firstOrNull() ?: "127.0.0.1"
        val url = "http://$displayIp:$port"

        val notif = buildNotification(url)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        try {
            val httpServer = LocalTvHttpServer(
                port = port,
                rootDir = File(rootPath),
                linkStore = OmniVaultApp.instance.linkBridgeStore,
                pinCode = if (pinEnabled) pinCode else null,
                allowUpload = allowUpload,
                onClientActivity = { msg ->
                    _state.value = _state.value.copy(lastActivity = msg)
                }
            )
            httpServer.start()
            server = httpServer
            _state.value = TvServerState(
                isRunning = true,
                url = url,
                ipAddresses = ips,
                port = port,
                pinEnabled = pinEnabled,
                pinCode = pinCode,
                allowUpload = allowUpload,
                rootPath = rootPath,
                lastActivity = "Listening on $url",
                error = null
            )
        } catch (t: Throwable) {
            _state.value = _state.value.copy(
                isRunning = false,
                error = "Could not start server on port $port: ${t.message}"
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopServer() {
        server?.stop()
        server = null
        _state.value = _state.value.copy(
            isRunning = false,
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

    private fun buildNotification(url: String): Notification {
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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle("OmniVault TV Server Active")
            .setContentText("Open $url on your TV browser")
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, TvServerService::class.java).apply { action = ACTION_STOP }
            )
        }
    }
}
