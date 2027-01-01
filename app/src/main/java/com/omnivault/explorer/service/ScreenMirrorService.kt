package com.omnivault.explorer.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import com.omnivault.explorer.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

data class ScreenMirrorState(
    val isMirroring: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val quality: Int = 60,
    val framesSent: Long = 0L,
    val status: String = "Stopped"
)

/**
 * Live Screen Mirroring service powered by standard Android MediaProjection.
 * - ZERO Developer Mode required
 * - ZERO USB or Wi-Fi Debugging required
 * - ZERO Root or Shizuku app required
 * - Banking / UPI apps remain 100% unaffected (OS FLAG_SECURE windows appear blank by design)
 */
class ScreenMirrorService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var lastEncodeMs = 0L
    private var targetQuality = 60
    private var minFrameGapMs = 160L // ~6 FPS default

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMirror()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val quality = intent.getIntExtra(EXTRA_QUALITY, 60).coerceIn(30, 90)
                val targetFps = intent.getIntExtra(EXTRA_FPS, 6).coerceIn(2, 12)
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    _state.value = ScreenMirrorState(status = "Permission denied")
                    stopSelf()
                    return START_NOT_STICKY
                }
                targetQuality = quality
                minFrameGapMs = (1000L / targetFps).coerceAtLeast(80L)
                startForegroundMirrorNotification()
                startProjection(resultCode, resultData)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundMirrorNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "OmniVault Screen Mirror", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopPi = PendingIntent.getService(
            this, 7101,
            Intent(this, ScreenMirrorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 7102,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notif = builder
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("OmniVault Live Screen Mirror")
            .setContentText("Streaming to your TV browser (No Dev Mode)")
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stopPi).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @Suppress("DEPRECATION")
    private fun startProjection(resultCode: Int, data: Intent) {
        stopMirrorResources()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpm.getMediaProjection(resultCode, data) ?: run {
            _state.value = ScreenMirrorState(status = "MediaProjection unavailable")
            stopSelf()
            return
        }
        projection = proj

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        val scale = (720f / maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)).coerceAtMost(1f)
        val capW = ((metrics.widthPixels * scale).toInt() / 2 * 2).coerceAtLeast(320)
        val capH = ((metrics.heightPixels * scale).toInt() / 2 * 2).coerceAtLeast(240)
        val density = metrics.densityDpi

        val thread = HandlerThread("OmniVaultMirror").apply { start() }
        handlerThread = thread
        val handler = Handler(thread.looper)
        bgHandler = handler

        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopMirror()
                stopSelf()
            }
        }, handler)

        val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        var frameCount = 0L

        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastEncodeMs < minFrameGapMs) return@setOnImageAvailableListener
                lastEncodeMs = now

                val plane = img.planes.firstOrNull() ?: return@setOnImageAvailableListener
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * capW
                val paddedW = capW + rowPadding / pixelStride
                val rawBmp = Bitmap.createBitmap(paddedW, capH, Bitmap.Config.ARGB_8888)
                rawBmp.copyPixelsFromBuffer(buffer)
                val finalBmp = if (paddedW != capW) {
                    Bitmap.createBitmap(rawBmp, 0, 0, capW, capH).also { rawBmp.recycle() }
                } else rawBmp

                val baos = ByteArrayOutputStream(48 * 1024)
                finalBmp.compress(Bitmap.CompressFormat.JPEG, targetQuality, baos)
                finalBmp.recycle()
                val jpeg = baos.toByteArray()
                latestJpegFrame = jpeg
                frameSeq++
                frameCount++
                if (frameCount % 5L == 0L || frameCount == 1L) {
                    _state.value = ScreenMirrorState(
                        isMirroring = true,
                        width = capW,
                        height = capH,
                        fps = (1000L / minFrameGapMs).toInt(),
                        quality = targetQuality,
                        framesSent = frameCount,
                        status = "Live ${capW}×${capH} (~${(1000L / minFrameGapMs).toInt()} FPS)"
                    )
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { img.close() }
            }
        }, handler)

        virtualDisplay = proj.createVirtualDisplay(
            "OmniVaultScreenMirror",
            capW, capH, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        _state.value = ScreenMirrorState(
            isMirroring = true,
            width = capW,
            height = capH,
            fps = (1000L / minFrameGapMs).toInt(),
            quality = targetQuality,
            status = "Waiting for frame..."
        )
    }

    private fun stopMirrorResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
        bgHandler = null
    }

    private fun stopMirror() {
        stopMirrorResources()
        latestJpegFrame = null
        _state.value = ScreenMirrorState(isMirroring = false, status = "Stopped")
    }

    override fun onDestroy() {
        stopMirror()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "omnivault_screen_mirror"
        private const val NOTIF_ID = 7001
        const val ACTION_START = "com.omnivault.explorer.mirror.START"
        const val ACTION_STOP = "com.omnivault.explorer.mirror.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_FPS = "fps"

        private val _state = MutableStateFlow(ScreenMirrorState())
        val state: StateFlow<ScreenMirrorState> = _state.asStateFlow()

        @Volatile
        var latestJpegFrame: ByteArray? = null
            private set

        @Volatile
        var frameSeq: Long = 0L
            private set

        fun start(context: Context, resultCode: Int, data: Intent, quality: Int = 60, fps: Int = 6) {
            val intent = Intent(context, ScreenMirrorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_QUALITY, quality)
                putExtra(EXTRA_FPS, fps)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ScreenMirrorService::class.java).apply { action = ACTION_STOP })
        }

        /** Pure-Kotlin MJPEG boundary chunk formatter (JVM-testable). */
        fun buildMjpegChunk(boundary: String, jpegBytes: ByteArray): ByteArray {
            val header = "--$boundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpegBytes.size}\r\n\r\n"
                .toByteArray(Charsets.US_ASCII)
            val tail = "\r\n".toByteArray(Charsets.US_ASCII)
            val out = ByteArray(header.size + jpegBytes.size + tail.size)
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(jpegBytes, 0, out, header.size, jpegBytes.size)
            System.arraycopy(tail, 0, out, header.size + jpegBytes.size, tail.size)
            return out
        }
    }
}
