package com.example.ui.player

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.model.PlaybackRequest
import com.example.player.SanFlixAudioBridge
import com.example.player.SanFlixAudioService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(UnstableApi::class)
enum class PlayerResizeMode(
    val shortLabel: String,
    val title: String,
    val subtitle: String,
    val exoResizeMode: Int
) {
    FIT(
        shortLabel = "Fit",
        title = "Fit Screen (Original)",
        subtitle = "Full frame visible with original aspect ratio",
        exoResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
    ),
    ZOOM(
        shortLabel = "Full Zoom",
        title = "Fit Full Screen (Zoom)",
        subtitle = "Edge-to-edge full screen without black bars",
        exoResizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    ),
    FILL(
        shortLabel = "Stretch",
        title = "Stretch Full Screen",
        subtitle = "Fill 100% screen width and height",
        exoResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
    );

    fun next(): PlayerResizeMode = when (this) {
        FIT -> ZOOM
        ZOOM -> FILL
        FILL -> FIT
    }
}

enum class VideoQualityOption(val label: String, val maxWidth: Int, val maxHeight: Int) {
    AUTO("Auto (Adaptive)", Int.MAX_VALUE, Int.MAX_VALUE),
    P1080("1080p Full HD", 1920, 1080),
    P720("720p HD", 1280, 720),
    P480("480p Data Saver", 854, 480)
}

/**
 * Shared app-level playback controller owning a single ExoPlayer across:
 * - Full-Screen Video Player
 * - In-App Floating PiP (Mini-Player inside SanFlix while browsing)
 * - System Home-Screen PiP
 * - Audio-Only Mode (with screen-off & background foreground service)
 * - Night Sleep Timer (countdown + smooth fade-out)
 */
@OptIn(UnstableApi::class)
@Stable
class SanFlixPlaybackController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val onSaveProgress: (request: PlaybackRequest, positionMs: Long, durationMs: Long) -> Unit
) : SanFlixAudioBridge.Listener {

    companion object {
        private const val TAG = "SanFlixPlaybackCtrl"
    }

    var activeRequest by mutableStateOf<PlaybackRequest?>(null)
        private set

    var isMiniPlayer by mutableStateOf(false)
        private set

    var isAudioOnlyMode by mutableStateOf(false)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    var isBuffering by mutableStateOf(false)
        private set

    var playbackError by mutableStateOf<String?>(null)
        private set

    var currentPositionMs by mutableLongStateOf(0L)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set

    var resizeMode by mutableStateOf(PlayerResizeMode.FIT)
    var selectedQuality by mutableStateOf(VideoQualityOption.AUTO)
        private set

    var playbackSpeed by mutableFloatStateOf(1.0f)
        private set

    var selectedAudioTrack by mutableStateOf("Original (Auto)")
    var selectedSubtitleTrack by mutableStateOf("Off")

    var ultraBoostActive by mutableStateOf(false)
        private set

    // Night Sleep Timer state
    var sleepTimerRemainingMs by mutableLongStateOf(0L)
        private set

    var sleepTimerMinutesSelected by mutableIntStateOf(0)
        private set

    var sleepTimerFadeOut by mutableStateOf(true)

    val isSleepTimerActive: Boolean
        get() = sleepTimerRemainingMs > 0L

    var exoPlayer by mutableStateOf<ExoPlayer?>(null)
        private set

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var currentDataSaver: Boolean = false
    private var currentListener: Player.Listener? = null

    init {
        SanFlixAudioBridge.listener = this
    }

    fun startPlayback(
        request: PlaybackRequest,
        dataSaverEnabled: Boolean,
        autoPlay: Boolean = true,
        startUltraBoost: Boolean = false
    ) {
        saveProgressIfNeeded()
        currentDataSaver = dataSaverEnabled
        val sameStream = activeRequest?.streamUrl == request.streamUrl &&
            activeRequest?.id == request.id &&
            exoPlayer != null &&
            playbackError == null

        if (sameStream) {
            isMiniPlayer = false
            if (autoPlay) {
                exoPlayer?.playWhenReady = true
                exoPlayer?.play()
            }
            return
        }

        releasePlayerOnly()
        activeRequest = request
        isMiniPlayer = false
        playbackError = null
        isBuffering = true
        currentPositionMs = request.startPositionMs
        durationMs = 0L
        selectedQuality = if (dataSaverEnabled) VideoQualityOption.P480 else VideoQualityOption.AUTO
        playbackSpeed = 1.0f
        ultraBoostActive = startUltraBoost

        val player = buildExoPlayer(request, dataSaverEnabled, autoPlay)
        exoPlayer = player
        attachPlayerListener(player)
        applyAudioOnlyTrackSelection(player, isAudioOnlyMode)
        applyUltraBoostAudio(player, ultraBoostActive)
        startPositionTicker()
        if (isAudioOnlyMode) {
            syncAudioServiceNotification()
        }
    }

    fun retryCurrentStream() {
        val req = activeRequest ?: return
        val resumePos = currentPositionMs
        releasePlayerOnly()
        playbackError = null
        isBuffering = true
        val retryReq = if (req.liveStream) req else req.copy(startPositionMs = resumePos)
        val player = buildExoPlayer(retryReq, currentDataSaver, autoPlay = true)
        exoPlayer = player
        attachPlayerListener(player)
        applyAudioOnlyTrackSelection(player, isAudioOnlyMode)
        applyUltraBoostAudio(player, ultraBoostActive)
        startPositionTicker()
        if (isAudioOnlyMode) {
            syncAudioServiceNotification()
        }
    }

    private fun buildExoPlayer(
        request: PlaybackRequest,
        dataSaverEnabled: Boolean,
        autoPlay: Boolean
    ): ExoPlayer {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setUserAgent(
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
            .setDataSourceFactory(httpFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 45_000, 1_200, 2_200)
            .build()

        val trimmedUrl = request.streamUrl.trim()
        val mediaItemBuilder = MediaItem.Builder().setUri(trimmedUrl)
        val lowerUrl = trimmedUrl.lowercase()
        if (lowerUrl.contains(".m3u8") ||
            (request.liveStream && !lowerUrl.contains(".mp4") && !lowerUrl.contains(".mpd"))
        ) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (lowerUrl.contains(".mpd")) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                setMediaItem(mediaItemBuilder.build())
                if (dataSaverEnabled) {
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setMaxVideoSize(854, 480)
                        .build()
                }
                if (request.startPositionMs > 0L && !request.liveStream) {
                    seekTo(request.startPositionMs)
                }
                playWhenReady = autoPlay
                prepare()
            }
    }

    private fun attachPlayerListener(player: ExoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (isAudioOnlyMode) {
                    syncAudioServiceNotification()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                    durationMs = player.duration.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                Log.w(TAG, "Playback error [${error.errorCodeName}]: ${error.message}")
                playbackError = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Stream server unreachable or timed out (${error.errorCodeName})"
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Broadcaster CDN temporarily blocked or geo-restricted (${error.errorCodeName})"
                    else -> "Unable to play stream (${error.errorCodeName})"
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (ultraBoostActive) {
                    applyUltraBoostAudio(player, true)
                }
            }
        }
        currentListener = listener
        player.addListener(listener)
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (true) {
                val p = exoPlayer
                if (p != null) {
                    currentPositionMs = p.currentPosition.coerceAtLeast(0L)
                    if (p.duration > 0L) {
                        durationMs = p.duration
                    }
                }
                delay(1_000L)
            }
        }
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            p.volume = 1.0f
            p.playWhenReady = true
            p.play()
        }
    }

    fun play() {
        val p = exoPlayer ?: return
        p.volume = 1.0f
        p.playWhenReady = true
        p.play()
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun seekTo(positionMs: Long) {
        val p = exoPlayer ?: return
        val maxDur = p.duration.coerceAtLeast(0L)
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        currentPositionMs = clamped
        p.seekTo(clamped)
    }

    fun seekBy(deltaMs: Long) {
        val req = activeRequest ?: return
        if (req.liveStream) return
        val p = exoPlayer ?: return
        val maxDur = p.duration.coerceAtLeast(0L)
        val target = (p.currentPosition + deltaMs).coerceIn(0L, maxDur)
        currentPositionMs = target
        p.seekTo(target)
    }

    fun setQuality(option: VideoQualityOption) {
        selectedQuality = option
        val p = exoPlayer ?: return
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(option.maxWidth, option.maxHeight)
            .build()
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        exoPlayer?.setPlaybackSpeed(speed)
    }

    fun setAudioLanguage(label: String, langCode: String?) {
        selectedAudioTrack = label
        val p = exoPlayer ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (langCode != null) builder.setPreferredAudioLanguage(langCode)
        else builder.setPreferredAudioLanguages()
        p.trackSelectionParameters = builder.build()
    }

    fun setSubtitleTrack(label: String, langCode: String?) {
        selectedSubtitleTrack = label
        val p = exoPlayer ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (langCode == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setPreferredTextLanguage(langCode)
        }
        p.trackSelectionParameters = builder.build()
    }

    fun setUltraBoost(enabled: Boolean) {
        ultraBoostActive = enabled
        exoPlayer?.let { applyUltraBoostAudio(it, enabled) }
    }

    private fun applyUltraBoostAudio(player: ExoPlayer, enabled: Boolean) {
        try {
            val sessionId = player.audioSessionId
            if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
                if (loudnessEnhancer == null && enabled) {
                    loudnessEnhancer = LoudnessEnhancer(sessionId)
                }
                loudnessEnhancer?.apply {
                    setTargetGain(if (enabled) 700 else 0)
                    this.enabled = enabled
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "LoudnessEnhancer notice: ${e.message}")
        }
    }

    /**
     * Enables or disables In-App Floating PiP (mini player inside SanFlix).
     */
    fun enterInAppMiniPlayer() {
        if (activeRequest != null) {
            isMiniPlayer = true
        }
    }

    fun expandFromMiniPlayer() {
        if (activeRequest != null) {
            isMiniPlayer = false
        }
    }

    /**
     * Enables or disables Audio-Only / Screen-Off Background Playback Mode.
     * Disables video track decoding to save battery/data and launches the
     * Play-policy compliant mediaPlayback foreground service so audio keeps
     * playing when the screen is turned off or the user switches apps.
     */
    @JvmName("updateAudioOnlyMode")
    fun setAudioOnlyMode(enabled: Boolean) {
        if (isAudioOnlyMode == enabled) {
            if (enabled) syncAudioServiceNotification()
            return
        }
        isAudioOnlyMode = enabled
        exoPlayer?.let { player ->
            applyAudioOnlyTrackSelection(player, enabled)
        }
        if (enabled) {
            syncAudioServiceNotification()
            Toast.makeText(
                appContext,
                "Audio Mode ON • Plays in background & with screen off",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            SanFlixAudioService.stop(appContext)
            Toast.makeText(appContext, "Switched back to Video Mode", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyAudioOnlyTrackSelection(player: ExoPlayer, audioOnly: Boolean) {
        try {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
                .build()
        } catch (err: Exception) {
            Log.w(TAG, "Audio-only track selection notice: ${err.message}")
        }
    }

    /**
     * Starts or updates the Night Sleep Timer.
     * Smoothly fades out audio in the last 5 seconds before pausing playback.
     */
    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            cancelSleepTimer(showToast = true)
            return
        }
        sleepTimerMinutesSelected = minutes
        sleepTimerRemainingMs = minutes * 60_000L
        exoPlayer?.volume = 1.0f
        if (isAudioOnlyMode) syncAudioServiceNotification()

        Toast.makeText(
            appContext,
            "Sleep Timer set for $minutes min",
            Toast.LENGTH_SHORT
        ).show()

        sleepTimerJob = scope.launch {
            while (sleepTimerRemainingMs > 0L) {
                delay(1_000L)
                val next = (sleepTimerRemainingMs - 1_000L).coerceAtLeast(0L)
                sleepTimerRemainingMs = next

                if (sleepTimerFadeOut && next in 1L..5_000L) {
                    exoPlayer?.volume = (next / 5_000f).coerceIn(0.05f, 1.0f)
                }

                if (isAudioOnlyMode && (next % 15_000L == 0L || next <= 5_000L)) {
                    syncAudioServiceNotification()
                }
            }

            // Timer finished: pause playback cleanly & restore volume for next session
            exoPlayer?.pause()
            exoPlayer?.volume = 1.0f
            sleepTimerMinutesSelected = 0
            if (isAudioOnlyMode) {
                SanFlixAudioService.stop(appContext)
            }
            Toast.makeText(
                appContext,
                "Sleep Timer ended • Playback paused. Good night!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun extendSleepTimer(extraMinutes: Int = 5) {
        val currentMins = ((sleepTimerRemainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        startSleepTimer(currentMins + extraMinutes)
    }

    fun cancelSleepTimer(showToast: Boolean = false) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerRemainingMs = 0L
        sleepTimerMinutesSelected = 0
        exoPlayer?.volume = 1.0f
        if (isAudioOnlyMode) syncAudioServiceNotification()
        if (showToast) {
            Toast.makeText(appContext, "Sleep Timer turned off", Toast.LENGTH_SHORT).show()
        }
    }

    fun formattedSleepTimer(): String {
        val totalSec = (sleepTimerRemainingMs / 1_000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    /**
     * Called from MainActivity.onStop():
     * - If System PiP or Audio-Only Mode is active, KEEP PLAYING smoothly (even with screen off!).
     * - Otherwise pause video politely when app leaves foreground.
     */
    fun onAppBackgrounded(isSystemPip: Boolean) {
        if (activeRequest == null) return
        if (isSystemPip) return
        if (isAudioOnlyMode) {
            if (isPlaying) {
                syncAudioServiceNotification()
            }
            return
        }
        // Normal video mode: pause when user turns off screen or leaves app without PiP/Audio Mode
        exoPlayer?.pause()
    }

    fun stopAndClose() {
        saveProgressIfNeeded()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerRemainingMs = 0L
        sleepTimerMinutesSelected = 0
        isAudioOnlyMode = false
        isMiniPlayer = false
        SanFlixAudioService.stop(appContext)
        releasePlayerOnly()
        activeRequest = null
    }

    fun dispose() {
        if (SanFlixAudioBridge.listener === this) {
            SanFlixAudioBridge.listener = null
        }
        stopAndClose()
    }

    private fun saveProgressIfNeeded() {
        val req = activeRequest ?: return
        val p = exoPlayer ?: return
        if (!req.liveStream && p.duration > 0L) {
            onSaveProgress(req, p.currentPosition.coerceAtLeast(0L), p.duration)
        }
    }

    private fun releasePlayerOnly() {
        positionTickerJob?.cancel()
        positionTickerJob = null
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        }
        loudnessEnhancer = null
        exoPlayer?.let { p ->
            currentListener?.let { p.removeListener(it) }
            p.release()
        }
        currentListener = null
        exoPlayer = null
        isPlaying = false
        isBuffering = false
    }

    private fun syncAudioServiceNotification() {
        val req = activeRequest ?: return
        SanFlixAudioService.startOrUpdate(
            context = appContext,
            title = req.title,
            subtitle = req.subtitle,
            isPlaying = isPlaying,
            isLive = req.liveStream,
            sleepTimerLabel = if (isSleepTimerActive) formattedSleepTimer() else ""
        )
    }

    override fun onNotificationTogglePlayPause() {
        scope.launch {
            togglePlayPause()
            syncAudioServiceNotification()
        }
    }

    override fun onNotificationRewind10s() {
        scope.launch {
            seekBy(-10_000L)
        }
    }

    override fun onNotificationStop() {
        scope.launch {
            stopAndClose()
        }
    }
}
