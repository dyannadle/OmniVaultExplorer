package com.omnivault.explorer.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import com.omnivault.explorer.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class RepeatMode(val label: String) {
    OFF("Off"),
    ALL("All"),
    ONE("One")
}

data class AudioTrackItem(
    val path: String,
    val title: String,
    val sizeBytes: Long = 0L
)

data class EqBandState(
    val band: Short,
    val freqLabel: String,
    val levelMb: Short,
    val minMb: Short,
    val maxMb: Short
)

data class AudioStudioState(
    val queue: List<AudioTrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val sleepMinutesRemaining: Int = 0,
    val eqEnabled: Boolean = false,
    val eqBands: List<EqBandState> = emptyList(),
    val error: String? = null
) {
    val currentTrack: AudioTrackItem? get() = queue.getOrNull(currentIndex)
}

/**
 * Real background Android foreground Audio Studio service with:
 * - Platform MediaSession for lock-screen / headset controls
 * - Persistent transport notification (Prev / Play-Pause / Next / Stop)
 * - Playlist queue, Shuffle, Repeat (Off/All/One)
 * - Sleep timer (5/15/30/60 min)
 * - Hardware 5-band Equalizer (android.media.audiofx.Equalizer)
 */
class AudioPlaybackService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var equalizer: Equalizer? = null
    private var mediaSession: MediaSession? = null
    private var progressJob: Job? = null
    private var sleepJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureChannel()
        mediaSession = MediaSession(this, "OmniVaultAudioStudio").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = resumePlayback()
                override fun onPause() = pausePlayback()
                override fun onSkipToNext() = skipNext()
                override fun onSkipToPrevious() = skipPrevious()
                override fun onSeekTo(pos: Long) = seekTo(pos.toInt())
                override fun onStop() = stopAndShutdown()
            })
            isActive = true
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_QUEUE -> {
                val paths = intent.getStringArrayListExtra(EXTRA_PATHS).orEmpty()
                val startIdx = intent.getIntExtra(EXTRA_START_INDEX, 0)
                if (paths.isNotEmpty()) {
                    val items = paths.map { p ->
                        val f = File(p)
                        AudioTrackItem(path = p, title = f.nameWithoutExtension.ifBlank { f.name }, sizeBytes = f.length())
                    }
                    _state.value = _state.value.copy(queue = items, currentIndex = startIdx.coerceIn(0, items.lastIndex), error = null)
                    playCurrentTrack()
                }
            }
            ACTION_TOGGLE -> if (_state.value.isPlaying) pausePlayback() else resumePlayback()
            ACTION_NEXT -> skipNext()
            ACTION_PREV -> skipPrevious()
            ACTION_STOP -> stopAndShutdown()
        }
        return START_NOT_STICKY
    }

    fun playIndex(index: Int) {
        val q = _state.value.queue
        if (index !in q.indices) return
        _state.value = _state.value.copy(currentIndex = index, error = null)
        playCurrentTrack()
    }

    fun addToQueue(file: File) {
        val item = AudioTrackItem(file.absolutePath, file.nameWithoutExtension.ifBlank { file.name }, file.length())
        val cur = _state.value.queue.toMutableList()
        if (cur.none { it.path == item.path }) cur.add(item)
        val wasEmpty = _state.value.currentIndex < 0
        _state.value = _state.value.copy(queue = cur, currentIndex = if (wasEmpty) 0 else _state.value.currentIndex)
        if (wasEmpty) playCurrentTrack()
    }

    fun removeFromQueue(index: Int) {
        val q = _state.value.queue.toMutableList()
        if (index !in q.indices) return
        q.removeAt(index)
        val curIdx = _state.value.currentIndex
        val nextIdx = when {
            q.isEmpty() -> -1
            index < curIdx -> curIdx - 1
            index == curIdx -> curIdx.coerceAtMost(q.lastIndex)
            else -> curIdx
        }
        _state.value = _state.value.copy(queue = q, currentIndex = nextIdx)
        if (q.isEmpty()) stopAndShutdown()
        else if (index == curIdx) playCurrentTrack()
    }

    fun toggleShuffle() {
        _state.value = _state.value.copy(shuffleEnabled = !_state.value.shuffleEnabled)
    }

    fun cycleRepeat() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.value = _state.value.copy(repeatMode = next)
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _state.value = _state.value.copy(sleepMinutesRemaining = 0)
            return
        }
        _state.value = _state.value.copy(sleepMinutesRemaining = minutes)
        sleepJob = scope.launch {
            var left = minutes
            while (isActive && left > 0) {
                delay(60_000L)
                left--
                _state.value = _state.value.copy(sleepMinutesRemaining = left)
            }
            if (left <= 0) pausePlayback()
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        runCatching { equalizer?.enabled = enabled }
        _state.value = _state.value.copy(eqEnabled = enabled)
    }

    fun setEqBandLevel(band: Short, levelMb: Short) {
        runCatching { equalizer?.setBandLevel(band, levelMb) }
        val updated = _state.value.eqBands.map { if (it.band == band) it.copy(levelMb = levelMb) else it }
        _state.value = _state.value.copy(eqBands = updated)
    }

    fun seekTo(posMs: Int) {
        runCatching { player?.seekTo(posMs.coerceAtLeast(0)) }
        _state.value = _state.value.copy(positionMs = posMs.coerceAtLeast(0))
        updateSessionPlaybackState()
    }

    fun resumePlayback() {
        val mp = player
        if (mp == null) {
            if (_state.value.currentTrack != null) playCurrentTrack()
            return
        }
        runCatching {
            mp.start()
            _state.value = _state.value.copy(isPlaying = true, error = null)
            startProgressLoop()
            updateSessionPlaybackState()
            postForegroundNotification()
        }
    }

    fun pausePlayback() {
        runCatching { player?.pause() }
        _state.value = _state.value.copy(isPlaying = false)
        progressJob?.cancel()
        updateSessionPlaybackState()
        postForegroundNotification()
    }

    fun skipNext() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val next = when {
            st.shuffleEnabled && st.queue.size > 1 -> (st.queue.indices - st.currentIndex).random()
            st.currentIndex + 1 < st.queue.size -> st.currentIndex + 1
            st.repeatMode == RepeatMode.ALL -> 0
            else -> {
                pausePlayback()
                return
            }
        }
        _state.value = st.copy(currentIndex = next, error = null)
        playCurrentTrack()
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.positionMs > 4000) {
            seekTo(0)
            return
        }
        val prev = if (st.currentIndex > 0) st.currentIndex - 1 else st.queue.lastIndex
        _state.value = st.copy(currentIndex = prev, error = null)
        playCurrentTrack()
    }

    private fun playCurrentTrack() {
        val track = _state.value.currentTrack ?: return
        releasePlayer()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(this@AudioPlaybackService, Uri.fromFile(File(track.path)))
                setOnPreparedListener { ready ->
                    attachEqualizer(ready.audioSessionId)
                    ready.start()
                    _state.value = _state.value.copy(
                        isPlaying = true,
                        positionMs = 0,
                        durationMs = ready.duration.coerceAtLeast(0),
                        error = null
                    )
                    updateSessionMetadata(track, ready.duration.toLong())
                    updateSessionPlaybackState()
                    startProgressLoop()
                    postForegroundNotification()
                }
                setOnCompletionListener {
                    if (_state.value.repeatMode == RepeatMode.ONE) {
                        seekTo(0)
                        resumePlayback()
                    } else {
                        skipNext()
                    }
                }
                setOnErrorListener { _, what, extra ->
                    _state.value = _state.value.copy(isPlaying = false, error = "Playback error ($what/$extra)")
                    true
                }
                prepareAsync()
            }
            player = mp
            postForegroundNotification()
        } catch (t: Throwable) {
            _state.value = _state.value.copy(isPlaying = false, error = t.message ?: "Unable to play track")
        }
    }

    private fun attachEqualizer(sessionId: Int) {
        runCatching {
            equalizer?.release()
            val eq = Equalizer(0, sessionId)
            val range = eq.bandLevelRange
            val bands = (0 until eq.numberOfBands).map { b ->
                val bandShort = b.toShort()
                val hz = eq.getCenterFreq(bandShort) / 1000
                val label = if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
                EqBandState(bandShort, label, eq.getBandLevel(bandShort), range[0], range[1])
            }
            eq.enabled = _state.value.eqEnabled
            equalizer = eq
            _state.value = _state.value.copy(eqBands = bands)
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = player
                if (mp != null && _state.value.isPlaying) {
                    val pos = runCatching { mp.currentPosition }.getOrDefault(0)
                    _state.value = _state.value.copy(positionMs = pos)
                }
                delay(500L)
            }
        }
    }

    private fun updateSessionMetadata(track: AudioTrackItem, durationMs: Long) {
        mediaSession?.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "OmniVault Audio Studio")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
                .build()
        )
    }

    private fun updateSessionPlaybackState() {
        val st = _state.value
        val pbState = if (st.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
        mediaSession?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, st.positionMs.toLong(), if (st.isPlaying) 1f else 0f)
                .build()
        )
    }

    private fun postForegroundNotification() {
        val st = _state.value
        val track = st.currentTrack ?: return
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun svcIntent(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, AudioPlaybackService::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(track.title)
            .setContentText(if (st.isPlaying) "Playing • OmniVault Audio Studio" else "Paused • OmniVault Audio Studio")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(st.isPlaying)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous, "Prev", svcIntent(ACTION_PREV, 1)).build())
            .addAction(
                Notification.Action.Builder(
                    if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (st.isPlaying) "Pause" else "Play",
                    svcIntent(ACTION_TOGGLE, 2)
                ).build()
            )
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", svcIntent(ACTION_NEXT, 3)).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", svcIntent(ACTION_STOP, 4)).build())

        mediaSession?.sessionToken?.let { token ->
            builder.setStyle(Notification.MediaStyle().setMediaSession(token).setShowActionsInCompactView(0, 1, 2))
        }
        runCatching { startForeground(NOTIF_ID, builder.build()) }
    }

    private fun stopAndShutdown() {
        progressJob?.cancel()
        sleepJob?.cancel()
        releasePlayer()
        _state.value = AudioStudioState()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun releasePlayer() {
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Audio Studio Playback", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        progressJob?.cancel()
        sleepJob?.cancel()
        releasePlayer()
        runCatching { mediaSession?.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "omnivault_audio_studio"
        private const val NOTIF_ID = 6001
        const val ACTION_PLAY_QUEUE = "com.omnivault.explorer.audio.PLAY_QUEUE"
        const val ACTION_TOGGLE = "com.omnivault.explorer.audio.TOGGLE"
        const val ACTION_NEXT = "com.omnivault.explorer.audio.NEXT"
        const val ACTION_PREV = "com.omnivault.explorer.audio.PREV"
        const val ACTION_STOP = "com.omnivault.explorer.audio.STOP"
        const val EXTRA_PATHS = "extra_paths"
        const val EXTRA_START_INDEX = "extra_start_index"

        private val _state = MutableStateFlow(AudioStudioState())
        val state: StateFlow<AudioStudioState> = _state.asStateFlow()

        @Volatile
        var activeInstance: AudioPlaybackService? = null
            private set

        fun startQueue(context: Context, files: List<File>, startIndex: Int = 0) {
            if (files.isEmpty()) return
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_PLAY_QUEUE
                putStringArrayListExtra(EXTRA_PATHS, ArrayList(files.map { it.absolutePath }))
                putExtra(EXTRA_START_INDEX, startIndex)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun sendAction(context: Context, action: String) {
            context.startService(Intent(context, AudioPlaybackService::class.java).apply { this.action = action })
        }
    }
}
