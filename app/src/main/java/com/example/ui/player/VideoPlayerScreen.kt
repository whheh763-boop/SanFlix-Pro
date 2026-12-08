package com.example.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.ads.UnityRewardedAdManager
import com.example.auth.findActivity
import com.example.data.local.LocalAppPreferences
import com.example.data.model.AdminAdsConfig
import com.example.data.model.PlaybackRequest
import com.example.ui.components.LiveDotBadge
import com.example.ui.theme.OutfitFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

private val PlayerCrimson = Color(0xFFE50914)
private val PlayerCrimsonBright = Color(0xFFFF3B47)
private val PlayerSheetBg = Color(0xFF111116)

private enum class PlayerSheetType {
    NONE, QUALITY, SPEED, TRACKS, SCREEN_MODE, ULTRA_BOOST_UNLOCK
}

@OptIn(UnstableApi::class)
private enum class PlayerResizeMode(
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

private enum class VideoQualityOption(val label: String, val maxWidth: Int, val maxHeight: Int) {
    AUTO("Auto (Adaptive)", Int.MAX_VALUE, Int.MAX_VALUE),
    P1080("1080p Full HD", 1920, 1080),
    P720("720p HD", 1280, 720),
    P480("480p Data Saver", 854, 480)
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    request: PlaybackRequest,
    localPrefs: LocalAppPreferences,
    adminAdsConfig: AdminAdsConfig,
    isUltraBoostUnlockedForMovie: Boolean,
    isInPipMode: Boolean,
    onRecordDailyInterstitialShown: () -> Unit,
    onUnlockUltraBoostForMovie: (String) -> Unit,
    onSaveProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val exitPlayer: () -> Unit = {
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } catch (_: Exception) {
        }
        onBack()
    }

    BackHandler {
        exitPlayer()
    }

    // Keep screen awake + true edge-to-edge immersive fullscreen while player is active
    DisposableEffect(activity) {
        val win = activity?.window
        try {
            if (win != null) {
                win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Exception) {
        }
        onDispose {
            try {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                if (win != null) {
                    win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
            } catch (_: Exception) {
            }
        }
    }

    val needsDailyAdInitially = remember(request.id, adminAdsConfig.enableRealAds) {
        adminAdsConfig.enableRealAds &&
            UnityRewardedAdManager.shouldShowDailyInterstitial(localPrefs.lastDailyInterstitialAt)
    }

    var isPlaying by remember { mutableStateOf(!needsDailyAdInitially) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember(request.streamUrl) { mutableStateOf<String?>(null) }
    var retryCounter by remember(request.streamUrl) { mutableStateOf(0) }
    var waitingForDailyAd by remember { mutableStateOf(needsDailyAdInitially) }
    var currentPositionMs by remember { mutableLongStateOf(request.startPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf(PlayerSheetType.NONE) }
    var resizeModeOption by remember { mutableStateOf(PlayerResizeMode.FIT) }

    var selectedQuality by remember {
        mutableStateOf(
            if (localPrefs.dataSaverEnabled) VideoQualityOption.P480 else VideoQualityOption.AUTO
        )
    }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var selectedAudioTrack by remember { mutableStateOf("Original (Auto)") }
    var selectedSubtitleTrack by remember { mutableStateOf("Off") }
    var ultraBoostActive by remember(request.id) { mutableStateOf(isUltraBoostUnlockedForMovie) }

    // Gesture HUD state
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var seekFeedbackText by remember { mutableStateOf<String?>(null) }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.65f
        )
    }
    var adNoticeMessage by remember { mutableStateOf<String?>(null) }

    val toggleOrientation: () -> Unit = {
        if (activity != null) {
            try {
                if (isLandscape) {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    hudLabel = "Orientation: Vertical (Portrait)"
                } else {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    hudLabel = "Orientation: Horizontal (Full Screen)"
                }
            } catch (_: Exception) {
            }
        }
    }

    val cycleResizeMode: () -> Unit = {
        val next = resizeModeOption.next()
        resizeModeOption = next
        hudLabel = "Screen: ${next.title}"
    }

    val exoPlayer = remember(request.streamUrl, retryCounter) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(httpFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 45_000, 1_500, 2_500)
            .build()

        val mediaItemBuilder = MediaItem.Builder().setUri(request.streamUrl.trim())
        val lowerUrl = request.streamUrl.trim().lowercase()
        if (lowerUrl.contains(".m3u8") || (request.liveStream && !lowerUrl.contains(".mp4") && !lowerUrl.contains(".mpd"))) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (lowerUrl.contains(".mpd")) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(mediaItemBuilder.build())
                if (localPrefs.dataSaverEnabled) {
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setMaxVideoSize(854, 480)
                        .build()
                }
                if (request.startPositionMs > 0L && !request.liveStream) {
                    seekTo(request.startPositionMs)
                }
                playWhenReady = !needsDailyAdInitially
                prepare()
            }
    }

    // Rule A (Daily 1-Ad): Play 1 short Unity Interstitial Ad once every 24 hours on first playback
    LaunchedEffect(request.id) {
        if (waitingForDailyAd) {
            if (activity == null) {
                waitingForDailyAd = false
                exoPlayer.playWhenReady = true
                exoPlayer.play()
            } else {
                var completed = false
                UnityRewardedAdManager.showDailyInterstitialAd(
                    activity = activity,
                    config = adminAdsConfig,
                    onFinished = { shown ->
                        if (!completed) {
                            completed = true
                            if (shown) {
                                onRecordDailyInterstitialShown()
                            }
                            waitingForDailyAd = false
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                    }
                )
                // Safety timeout so playback never hangs if ad network is unreachable
                delay(4_500L)
                if (!completed) {
                    completed = true
                    waitingForDailyAd = false
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                }
            }
        }
    }

    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Rule B: Real-time Ultra Boost HDR (Visual HDR Contrast/Sharpening + LoudnessEnhancer Audio Boost)
    LaunchedEffect(ultraBoostActive, exoPlayer, playerViewRef) {
        try {
            val sessionId = exoPlayer.audioSessionId
            if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
                if (loudnessEnhancer == null && ultraBoostActive) {
                    loudnessEnhancer = LoudnessEnhancer(sessionId)
                }
                loudnessEnhancer?.apply {
                    setTargetGain(if (ultraBoostActive) 700 else 0)
                    enabled = ultraBoostActive
                }
            }
        } catch (e: Exception) {
            Log.w("SanFlixPlayer", "LoudnessEnhancer notice: ${e.message}")
        }

        playerViewRef?.let { pv ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (ultraBoostActive) {
                    val saturationMatrix = ColorMatrix().apply { setSaturation(1.30f) }
                    val contrast = 1.15f
                    val translate = (-0.5f * contrast + 0.5f) * 255f
                    val contrastMatrix = ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    contrastMatrix.preConcat(saturationMatrix)
                    pv.setRenderEffect(
                        RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(contrastMatrix))
                    )
                } else {
                    pv.setRenderEffect(null)
                }
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                Log.w("SanFlixPlayer", "Playback error [${error.errorCodeName}]: ${error.message}")
                playbackError = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Stream server unreachable or timed out (${error.errorCodeName})"
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Broadcaster CDN blocked or geo-restricted this feed (${error.errorCodeName})"
                    else -> "Unable to play stream (${error.errorCodeName})"
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (ultraBoostActive && audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
                    try {
                        loudnessEnhancer?.release()
                        loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                            setTargetGain(700)
                            enabled = true
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            if (!request.liveStream && exoPlayer.duration > 0L) {
                onSaveProgress(exoPlayer.currentPosition, exoPlayer.duration)
            }
            exoPlayer.removeListener(listener)
            try {
                loudnessEnhancer?.release()
            } catch (_: Exception) {
            }
            loudnessEnhancer = null
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
            }
            delay(1000L)
        }
    }

    LaunchedEffect(hudLabel) {
        if (hudLabel != null) {
            delay(1100L)
            hudLabel = null
        }
    }
    LaunchedEffect(seekFeedbackText) {
        if (seekFeedbackText != null) {
            delay(900L)
            seekFeedbackText = null
        }
    }

    // Auto-hide player controls after 4.5s during playback for clean full-screen viewing
    LaunchedEffect(controlsVisible, isPlaying, activeSheet, isLocked) {
        if (controlsVisible && isPlaying && activeSheet == PlayerSheetType.NONE && !isLocked) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    // Rule B (Per-Movie Ultra Boost HDR): prompts 1 Unity Rewarded Ad for this specific movie
    val onUltraBoostClicked: () -> Unit = {
        when {
            ultraBoostActive -> {
                ultraBoostActive = false
                Toast.makeText(context, "Ultra Boost HDR Paused", Toast.LENGTH_SHORT).show()
            }
            isUltraBoostUnlockedForMovie -> {
                ultraBoostActive = true
                Toast.makeText(context, "Ultra Boost HDR Enabled", Toast.LENGTH_SHORT).show()
            }
            else -> {
                adNoticeMessage = null
                exoPlayer.pause()
                activeSheet = PlayerSheetType.ULTRA_BOOST_UNLOCK
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_player_screen")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = resizeModeOption.exoResizeMode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    playerViewRef = this
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                if (view.resizeMode != resizeModeOption.exoResizeMode) {
                    view.resizeMode = resizeModeOption.exoResizeMode
                }
                if (playerViewRef !== view) {
                    playerViewRef = view
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (ultraBoostActive && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            listOf(Color.Transparent, PlayerCrimson.copy(alpha = 0.08f))
                        )
                    )
            )
        }

        // Gesture Detection Layer
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (!isLocked && !request.liveStream) {
                                    val isLeft = offset.x < size.width / 2f
                                    val delta = if (isLeft) -10_000L else 10_000L
                                    val target = (exoPlayer.currentPosition + delta).coerceIn(
                                        0L,
                                        exoPlayer.duration.coerceAtLeast(0L)
                                    )
                                    exoPlayer.seekTo(target)
                                    seekFeedbackText = if (isLeft) "⏪ -10s" else "+10s ⏩"
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked) {
                        detectVerticalDragGestures { change, dragAmount ->
                            if (isLocked) return@detectVerticalDragGestures
                            val isLeftHalf = change.position.x < size.width / 2f
                            val deltaFraction = (-dragAmount / size.height.coerceAtLeast(1)) * 1.4f
                            if (isLeftHalf) {
                                brightnessLevel = (brightnessLevel + deltaFraction).coerceIn(0.05f, 1.0f)
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = brightnessLevel
                                    win.attributes = lp
                                }
                                hudLabel = "Brightness ${(brightnessLevel * 100).toInt()}%"
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val currentFrac = curVol.toFloat() / maxVol.toFloat()
                                val nextFrac = (currentFrac + deltaFraction).coerceIn(0f, 1f)
                                val nextVol = (nextFrac * maxVol).toInt().coerceIn(0, maxVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                hudLabel = "Volume ${(nextFrac * 100).toInt()}%"
                            }
                        }
                    }
            )
        }

        if (playbackError != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = PlayerSheetBg.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, PlayerCrimson.copy(alpha = 0.55f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
                    .testTag("player_error_overlay")
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (request.liveStream) "Live Stream Interrupted" else "Playback Error",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = Color.White
                    )
                    Text(
                        text = playbackError.orEmpty(),
                        fontSize = 12.sp,
                        color = Color(0xFFD4D4D8),
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = exitPlayer,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Text("Back", color = Color.White)
                        }
                        Button(
                            onClick = {
                                playbackError = null
                                isBuffering = true
                                retryCounter += 1
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PlayerCrimson,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("player_retry_button")
                        ) {
                            Text("Retry Stream", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (isBuffering || waitingForDailyAd) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = PlayerCrimson,
                    modifier = Modifier.size(46.dp)
                )
                if (waitingForDailyAd) {
                    Text(
                        text = "Loading daily sponsor preview...",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = hudLabel != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, PlayerCrimson.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            hudLabel?.startsWith("Brightness") == true -> Icons.Filled.Brightness6
                            hudLabel?.startsWith("Screen") == true -> Icons.Filled.AspectRatio
                            hudLabel?.startsWith("Orientation") == true -> Icons.Filled.ScreenRotation
                            else -> Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null,
                        tint = PlayerCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = hudLabel ?: "",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = seekFeedbackText != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
            ) {
                Text(
                    text = seekFeedbackText ?: "",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        if (isLocked && controlsVisible && !isInPipMode) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(20.dp)
                    .clickable { isLocked = false }
                    .testTag("player_unlock_button"),
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, PlayerCrimson)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Unlock player controls",
                        tint = PlayerCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tap to Unlock", style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.80f),
                                Color.Black.copy(alpha = 0.18f),
                                Color.Black.copy(alpha = 0.86f)
                            )
                        )
                    )
            ) {
                // TOP BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = exitPlayer,
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Exit player",
                            tint = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = request.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (request.liveStream) {
                                LiveDotBadge()
                            }
                        }
                        if (request.subtitle.isNotBlank()) {
                            Text(
                                text = request.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (ultraBoostActive) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Transparent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(PlayerCrimson, PlayerCrimsonBright)
                                        )
                                    )
                                    .testTag("ultra_boost_active_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "ULTRA BOOST HDR ACTIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = toggleOrientation,
                        modifier = Modifier.testTag("player_rotate_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ScreenRotation,
                            contentDescription = if (isLandscape) "Switch to Vertical Portrait" else "Switch to Horizontal Full Screen",
                            tint = Color.White
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                        IconButton(
                            onClick = {
                                try {
                                    val params = PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational(16, 9))
                                        .build()
                                    activity.enterPictureInPictureMode(params)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "PiP unavailable on this device", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("player_pip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureInPictureAlt,
                                contentDescription = "Picture in Picture mode",
                                tint = Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = { isLocked = true },
                        modifier = Modifier.testTag("player_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LockOpen,
                            contentDescription = "Lock screen controls",
                            tint = Color.White
                        )
                    }
                }

                // CENTER CONTROLS
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    if (!request.liveStream) {
                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.48f))
                                .testTag("player_replay_10s_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(PlayerCrimson)
                            .testTag("player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    if (!request.liveStream) {
                        IconButton(
                            onClick = {
                                val maxDur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                exoPlayer.seekTo(target)
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.48f))
                                .testTag("player_forward_10s_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forward10,
                                contentDescription = "Forward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                // BOTTOM BAR
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!request.liveStream && durationMs > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatMillis(currentPositionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Slider(
                                value = currentPositionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                                onValueChange = { pos ->
                                    currentPositionMs = pos.toLong()
                                    exoPlayer.seekTo(pos.toLong())
                                },
                                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = PlayerCrimson,
                                    activeTrackColor = PlayerCrimson,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                            )
                            Text(
                                text = formatMillis(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Glowing Crimson "✨ Ultra Boost HDR" Button (Rule B)
                        Surface(
                            modifier = Modifier
                                .shadow(
                                    elevation = 14.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    ambientColor = PlayerCrimson.copy(alpha = 0.7f),
                                    spotColor = PlayerCrimson.copy(alpha = 0.75f)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onUltraBoostClicked)
                                .testTag("player_ultra_boost_hdr_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (ultraBoostActive) PlayerCrimson else PlayerCrimson.copy(alpha = 0.22f),
                            border = BorderStroke(
                                1.2.dp,
                                if (ultraBoostActive) Color.White.copy(alpha = 0.85f) else PlayerCrimsonBright
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (ultraBoostActive) "✨ Ultra Boost ON" else "✨ Ultra Boost HDR",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White
                                )
                            }
                        }

                        // Fit / Full Zoom / Stretch Screen Mode Cycle Chip (Live TV + Movies + Series)
                        PlayerControlChip(
                            icon = Icons.Filled.FitScreen,
                            label = resizeModeOption.shortLabel,
                            highlighted = resizeModeOption != PlayerResizeMode.FIT,
                            onClick = cycleResizeMode,
                            tag = "player_resize_mode_button"
                        )

                        // Full Screen (Horizontal Landscape) / Vertical (Portrait) Toggle Chip
                        PlayerControlChip(
                            icon = if (isLandscape) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            label = if (isLandscape) "Vertical" else "Full Screen",
                            highlighted = isLandscape,
                            onClick = toggleOrientation,
                            tag = "player_fullscreen_toggle_button"
                        )

                        // Screen Options Sheet (Fit / Zoom / Stretch + Horizontal / Vertical / Auto)
                        PlayerControlChip(
                            icon = Icons.Filled.AspectRatio,
                            label = "Screen",
                            onClick = { activeSheet = PlayerSheetType.SCREEN_MODE },
                            tag = "player_screen_sheet_button"
                        )

                        PlayerControlChip(
                            icon = Icons.Filled.HighQuality,
                            label = when (selectedQuality) {
                                VideoQualityOption.AUTO -> "Auto"
                                VideoQualityOption.P1080 -> "1080p"
                                VideoQualityOption.P720 -> "720p"
                                VideoQualityOption.P480 -> "480p"
                            },
                            onClick = { activeSheet = PlayerSheetType.QUALITY },
                            tag = "player_quality_button"
                        )
                        PlayerControlChip(
                            icon = Icons.Filled.ClosedCaption,
                            label = "Audio/CC",
                            onClick = { activeSheet = PlayerSheetType.TRACKS },
                            tag = "player_tracks_button"
                        )
                        if (!request.liveStream) {
                            PlayerControlChip(
                                icon = Icons.Filled.Speed,
                                label = "${playbackSpeed}x",
                                onClick = { activeSheet = PlayerSheetType.SPEED },
                                tag = "player_speed_button"
                            )
                        }
                    }

                    Text(
                        text = if (request.liveStream) {
                            "Swipe Left: Brightness • Swipe Right: Volume • Tap Full Screen / Fit to adjust view"
                        } else {
                            "Swipe Left: Brightness • Swipe Right: Volume • Double-Tap: ±10s • Tap Full Screen / Fit"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }

    if (activeSheet != PlayerSheetType.NONE) {
        ModalBottomSheet(
            onDismissRequest = {
                activeSheet = PlayerSheetType.NONE
                if (!exoPlayer.isPlaying) exoPlayer.play()
            },
            containerColor = PlayerSheetBg,
            contentColor = Color.White
        ) {
            when (activeSheet) {
                PlayerSheetType.QUALITY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Video Quality",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        VideoQualityOption.entries.forEach { option ->
                            val isSelected = option == selectedQuality
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedQuality = option
                                        val params: TrackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setMaxVideoSize(option.maxWidth, option.maxHeight)
                                            .build()
                                        exoPlayer.trackSelectionParameters = params
                                        activeSheet = PlayerSheetType.NONE
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) PlayerCrimson.copy(alpha = 0.18f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) PlayerCrimsonBright else Color.White
                                    )
                                    if (isSelected) {
                                        Text("Active", style = MaterialTheme.typography.labelSmall, color = PlayerCrimsonBright)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                PlayerSheetType.SPEED -> {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Playback Speed",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        speeds.forEach { speed ->
                            val isSelected = speed == playbackSpeed
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        playbackSpeed = speed
                                        exoPlayer.setPlaybackSpeed(speed)
                                        activeSheet = PlayerSheetType.NONE
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) PlayerCrimson.copy(alpha = 0.18f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) PlayerCrimsonBright else Color.White
                                    )
                                    if (isSelected) {
                                        Text("Selected", style = MaterialTheme.typography.labelSmall, color = PlayerCrimsonBright)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                PlayerSheetType.TRACKS -> {
                    val audioTracks = remember(exoPlayer.currentTracks) {
                        val discovered = exoPlayer.currentTracks.groups
                            .filter { it.type == C.TRACK_TYPE_AUDIO }
                            .mapNotNull { it.getTrackFormat(0).language?.uppercase(Locale.US) }
                            .distinct()
                        (listOf("Original (Auto)", "Hindi", "English") + discovered).distinct()
                    }
                    val subtitleTracks = listOf("Off", "English CC", "Hindi Subtitles")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Audio & Subtitles",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Text(
                            text = "Audio Track",
                            style = MaterialTheme.typography.labelLarge,
                            color = PlayerCrimsonBright
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            audioTracks.take(4).forEach { track ->
                                val chosen = track == selectedAudioTrack
                                Surface(
                                    modifier = Modifier.clickable {
                                        selectedAudioTrack = track
                                        val lang = when (track) {
                                            "Hindi" -> "hi"
                                            "English" -> "en"
                                            else -> null
                                        }
                                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                                        if (lang != null) builder.setPreferredAudioLanguage(lang)
                                        else builder.setPreferredAudioLanguages()
                                        exoPlayer.trackSelectionParameters = builder.build()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (chosen) PlayerCrimson else Color.White.copy(alpha = 0.08f)
                                ) {
                                    Text(
                                        text = track,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Subtitles",
                            style = MaterialTheme.typography.labelLarge,
                            color = PlayerCrimsonBright
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            subtitleTracks.forEach { sub ->
                                val chosen = sub == selectedSubtitleTrack
                                Surface(
                                    modifier = Modifier.clickable {
                                        selectedSubtitleTrack = sub
                                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                                        if (sub == "Off") {
                                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                        } else {
                                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            builder.setPreferredTextLanguage(if (sub.startsWith("Hindi")) "hi" else "en")
                                        }
                                        exoPlayer.trackSelectionParameters = builder.build()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (chosen) PlayerCrimson else Color.White.copy(alpha = 0.08f)
                                ) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                PlayerSheetType.ULTRA_BOOST_UNLOCK -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .shadow(16.dp, CircleShape, ambientColor = PlayerCrimson, spotColor = PlayerCrimson)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(PlayerCrimsonBright, PlayerCrimson))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "Unlock ✨ Ultra Boost HDR",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = Color.White
                        )
                        Text(
                            text = "Watch 1 short Unity Rewarded Ad to activate real-time HDR contrast, visual sharpness & LoudnessEnhancer audio boost for \"${request.title}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFA3A3A3),
                            textAlign = TextAlign.Center
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = PlayerCrimsonBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Real-Time HDR Contrast • Sharpness • LoudnessEnhancer",
                                style = MaterialTheme.typography.labelSmall,
                                color = PlayerCrimsonBright
                            )
                        }

                        if (adNoticeMessage != null) {
                            Text(
                                text = adNoticeMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayerCrimsonBright,
                                textAlign = TextAlign.Center
                            )
                        }

                        Button(
                            onClick = {
                                if (activity == null) {
                                    adNoticeMessage = "Unable to launch rewarded ad right now."
                                    return@Button
                                }
                                adNoticeMessage = null
                                UnityRewardedAdManager.showRewardedAd(
                                    activity = activity,
                                    config = adminAdsConfig,
                                    onRewardEarned = {
                                        onUnlockUltraBoostForMovie(request.id)
                                        ultraBoostActive = true
                                        activeSheet = PlayerSheetType.NONE
                                        exoPlayer.play()
                                        Toast.makeText(
                                            context,
                                            "✨ Ultra Boost HDR Unlocked for this movie!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onAdDismissed = {
                                        adNoticeMessage = "Complete the short video ad to unlock Ultra Boost HDR."
                                    },
                                    onAdError = { msg ->
                                        adNoticeMessage = msg
                                    }
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("watch_rewarded_ad_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PlayerCrimson,
                                contentColor = Color.White
                            )
                        ) {
                            Text(
                                text = "Watch Ad • Unlock Ultra Boost HDR",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                activeSheet = PlayerSheetType.NONE
                                exoPlayer.play()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Text("Continue Standard Playback", color = Color(0xFFD4D4D8))
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                PlayerSheetType.SCREEN_MODE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Screen Fit & Orientation",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "ASPECT RATIO / FIT FULL SCREEN",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = Color(0xFFA1A1AA)
                        )
                        PlayerResizeMode.entries.forEach { mode ->
                            val isSelected = mode == resizeModeOption
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        resizeModeOption = mode
                                        hudLabel = "Screen: ${mode.title}"
                                        activeSheet = PlayerSheetType.NONE
                                    }
                                    .testTag("player_resize_option_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) PlayerCrimson.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) PlayerCrimson else Color.White.copy(alpha = 0.12f)
                                )
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                                    Text(
                                        text = mode.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFA1A1AA)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "SCREEN ORIENTATION (HORIZONTAL / VERTICAL)",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = Color(0xFFA1A1AA)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("Horizontal", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, isLandscape),
                                Triple("Vertical", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, !isLandscape),
                                Triple("Auto Rotate", ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, false)
                            ).forEach { (label, orientationVal, selected) ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            activity?.requestedOrientation = orientationVal
                                            hudLabel = "Orientation: $label"
                                            activeSheet = PlayerSheetType.NONE
                                        }
                                        .testTag("player_orient_${label.lowercase().replace(" ", "_")}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) PlayerCrimson else Color.White.copy(alpha = 0.08f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) PlayerCrimson else Color.White.copy(alpha = 0.14f)
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                PlayerSheetType.NONE -> Unit
            }
        }
    }
}

@Composable
private fun PlayerControlChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) PlayerCrimson.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.14f),
        border = if (highlighted) BorderStroke(1.dp, PlayerCrimsonBright) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium
                ),
                color = Color.White
            )
        }
    }
}

private fun formatMillis(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
