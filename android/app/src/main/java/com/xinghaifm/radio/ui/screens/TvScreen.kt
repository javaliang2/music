@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.data.M3uParser
import com.xinghaifm.radio.model.TvChannel
import com.xinghaifm.radio.model.TvM3uSubscription
import com.xinghaifm.radio.ui.RadioUiState
import com.xinghaifm.radio.ui.components.GlassCard
import com.xinghaifm.radio.ui.components.GlassInsetPanel
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class TvPlayStatus {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    ERROR,
}

private val TV_CATEGORIES = listOf("全部频道", "央媒海外", "内地公开", "台湾公共", "新马国际", "自定义源")
private val SUBSCRIPTION_INTERVAL_OPTIONS = listOf(
    1 to "每1小时",
    2 to "每2小时",
    4 to "每4小时",
    12 to "每12小时",
    0 to "仅手动",
)

private fun formatRelativeUpdateTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "尚未拉取"
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1L -> "刚刚更新"
        mins < 60L -> "${mins}分钟前更新"
        mins < 24L * 60L -> "${mins / 60L}小时前更新"
        else -> "${mins / (24L * 60L)}天前更新"
    }
}

private fun nextIntervalOption(currentHours: Int): Int {
    val idx = SUBSCRIPTION_INTERVAL_OPTIONS.indexOfFirst { it.first == currentHours }
    return if (idx < 0) 2 else SUBSCRIPTION_INTERVAL_OPTIONS[(idx + 1) % SUBSCRIPTION_INTERVAL_OPTIONS.size].first
}

private fun intervalLabel(hours: Int): String =
    SUBSCRIPTION_INTERVAL_OPTIONS.firstOrNull { it.first == hours }?.second
        ?: if (hours <= 0) "仅手动" else "每${hours}小时"

@Composable
fun TvTabScreen(
    state: RadioUiState,
    bottomInsetPadding: PaddingValues,
    onBeforePlayTv: () -> Unit,
    onSelectChannel: (TvChannel) -> Unit,
    onAddCustomChannel: (String, String) -> TvChannel?,
    onImportM3uText: (String) -> Int,
    onDeleteCustomChannel: (String) -> Unit,
    onClearCustomChannels: () -> Unit,
    onAddSubscription: (String, String, Int, (Boolean, String) -> Unit) -> Unit,
    onRefreshSubscription: (String, (Boolean, String) -> Unit) -> Unit,
    onRefreshAllSubscriptions: ((Boolean, String) -> Unit) -> Unit,
    onRefreshDueSubscriptions: () -> Unit,
    onUpdateSubscriptionInterval: (String, Int) -> Unit,
    onDeleteSubscription: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val glass = LocalGlassPalette.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val channels = state.allTvChannels
    val activeChannel = state.currentTvChannel ?: channels.firstOrNull()

    var selectedCategory by rememberSaveable { mutableStateOf("全部频道") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var importExpanded by rememberSaveable { mutableStateOf(false) }
    // 0 = single URL, 1 = remote M3U subscription, 2 = paste text / pick file
    var importMode by rememberSaveable { mutableIntStateOf(1) }
    var singleName by rememberSaveable { mutableStateOf("") }
    var singleUrl by rememberSaveable { mutableStateOf("") }
    var subName by rememberSaveable { mutableStateOf("") }
    var subUrl by rememberSaveable { mutableStateOf("") }
    var subIntervalHours by rememberSaveable { mutableIntStateOf(2) }
    var m3uInput by rememberSaveable { mutableStateOf("") }
    var importNotice by rememberSaveable { mutableStateOf<String?>(null) }

    var playStatus by remember { mutableStateOf(TvPlayStatus.IDLE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isMuted by rememberSaveable { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    var wantsTvPlayback by remember { mutableStateOf(false) }
    var tvReconnectAttempt by remember { mutableIntStateOf(0) }
    var tvWaitingForNetwork by remember { mutableStateOf(false) }
    var tvRetryJob by remember { mutableStateOf<Job?>(null) }
    var tvNetworkProbeJob by remember { mutableStateOf<Job?>(null) }
    val currentChannelState by rememberUpdatedState(activeChannel)

    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    fun hasTvInternet(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isTvTransientNetworkError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
    }

    fun cancelTvRecovery() {
        tvRetryJob?.cancel()
        tvRetryJob = null
        tvNetworkProbeJob?.cancel()
        tvNetworkProbeJob = null
        tvWaitingForNetwork = false
        tvReconnectAttempt = 0
    }

    val exoPlayer = remember(context) {
        val userAgent = "XinghaiFM/${BuildConfig.VERSION_NAME} (Android; Media3 TV)"
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttrs, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    fun prepareAndPlayTv(channel: TvChannel) {
        errorMessage = null
        playStatus = TvPlayStatus.BUFFERING
        val builder = MediaItem.Builder()
            .setMediaId(channel.id)
            .setUri(Uri.parse(channel.streamUrl))
        if (channel.streamUrl.contains(".m3u8", ignoreCase = true) || channel.resolution == "HLS") {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun scheduleTvReconnect(failureLabel: String) {
        if (!wantsTvPlayback) return
        val ch = currentChannelState ?: return
        if (tvRetryJob?.isActive == true) return

        if (!hasTvInternet()) {
            tvWaitingForNetwork = true
            playStatus = TvPlayStatus.BUFFERING
            errorMessage = "网络已断开，等待恢复后自动续播"
            return
        }

        val backoffSeconds = listOf(2, 4, 6, 10)
        if (tvReconnectAttempt < backoffSeconds.size) {
            val attempt = tvReconnectAttempt + 1
            tvReconnectAttempt = attempt
            val waitSeconds = backoffSeconds[attempt - 1]
            tvRetryJob = coroutineScope.launch {
                for (sec in waitSeconds downTo 1) {
                    if (!isActive || !wantsTvPlayback) return@launch
                    playStatus = TvPlayStatus.BUFFERING
                    errorMessage = "网络波动，正在第 $attempt/${backoffSeconds.size} 次重连 (${sec}s)"
                    delay(1000L)
                }
                if (!isActive || !wantsTvPlayback) return@launch
                if (!hasTvInternet()) {
                    tvWaitingForNetwork = true
                    playStatus = TvPlayStatus.BUFFERING
                    errorMessage = "网络已断开，等待恢复后自动续播"
                    return@launch
                }
                tvWaitingForNetwork = false
                prepareAndPlayTv(currentChannelState ?: ch)
            }
            return
        }

        wantsTvPlayback = false
        tvWaitingForNetwork = false
        playStatus = TvPlayStatus.ERROR
        errorMessage = failureLabel
    }

    val inlineView = LocalView.current
    val keepScreenAwake = playStatus == TvPlayStatus.PLAYING || playStatus == TvPlayStatus.BUFFERING
    DisposableEffect(inlineView, keepScreenAwake, isFullscreen) {
        val holdInlineWake = keepScreenAwake && !isFullscreen
        inlineView.keepScreenOn = holdInlineWake
        onDispose {
            inlineView.keepScreenOn = false
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> playStatus = TvPlayStatus.BUFFERING
                    Player.STATE_READY -> {
                        if (exoPlayer.playWhenReady) {
                            cancelTvRecovery()
                            errorMessage = null
                            playStatus = TvPlayStatus.PLAYING
                        } else {
                            playStatus = TvPlayStatus.PAUSED
                        }
                    }
                    Player.STATE_ENDED -> {
                        if (wantsTvPlayback) {
                            scheduleTvReconnect("直播信号意外断开，请点击重试")
                        } else {
                            playStatus = TvPlayStatus.PAUSED
                        }
                    }
                    Player.STATE_IDLE -> {
                        if (playStatus != TvPlayStatus.ERROR && !wantsTvPlayback) {
                            playStatus = TvPlayStatus.IDLE
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    cancelTvRecovery()
                    errorMessage = null
                    playStatus = TvPlayStatus.PLAYING
                } else if (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.playWhenReady) {
                    playStatus = TvPlayStatus.PAUSED
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                    if (ratio in 0.5f..3.0f) {
                        videoAspectRatio = ratio
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = error.localizedMessage?.takeIf { it.isNotBlank() } ?: "直播流连接失败或暂不支持当前格式"
                if (wantsTvPlayback && isTvTransientNetworkError(error)) {
                    scheduleTvReconnect(msg)
                    return
                }
                wantsTvPlayback = false
                cancelTvRecovery()
                playStatus = TvPlayStatus.ERROR
                errorMessage = msg
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            wantsTvPlayback = false
            cancelTvRecovery()
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    DisposableEffect(connectivityManager, exoPlayer) {
        val cm = connectivityManager
        if (cm == null) {
            onDispose { }
        } else {
            var activeHandle: Long? = cm.activeNetwork?.networkHandle
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    coroutineScope.launch {
                        val newHandle = network.networkHandle
                        val switched = activeHandle != null && activeHandle != newHandle
                        activeHandle = newHandle

                        delay(500L)
                        if (!wantsTvPlayback) return@launch
                        val ch = currentChannelState ?: return@launch

                        val immediateRecover = tvWaitingForNetwork ||
                            tvRetryJob?.isActive == true ||
                            !exoPlayer.isPlaying ||
                            exoPlayer.playbackState != Player.STATE_READY ||
                            exoPlayer.playerError != null
                        if (immediateRecover) {
                            cancelTvRecovery()
                            prepareAndPlayTv(ch)
                        } else if (switched) {
                            tvNetworkProbeJob?.cancel()
                            tvNetworkProbeJob = coroutineScope.launch {
                                for (waitMs in listOf(2_200L, 4_500L)) {
                                    delay(waitMs)
                                    if (!isActive || !wantsTvPlayback) return@launch
                                    if (activeHandle != newHandle) return@launch
                                    if (tvWaitingForNetwork || tvRetryJob?.isActive == true) return@launch
                                    val stalled = !exoPlayer.isPlaying ||
                                        exoPlayer.playbackState != Player.STATE_READY ||
                                        exoPlayer.playerError != null
                                    if (stalled) {
                                        cancelTvRecovery()
                                        prepareAndPlayTv(currentChannelState ?: ch)
                                        return@launch
                                    }
                                }
                            }
                        }
                    }
                }

                override fun onLost(network: Network) {
                    val lostHandle = network.networkHandle
                    coroutineScope.launch {
                        delay(300L)
                        if (!hasTvInternet()) {
                            if (activeHandle == lostHandle) {
                                activeHandle = null
                            }
                            if (wantsTvPlayback) {
                                tvWaitingForNetwork = true
                            }
                        }
                    }
                }
            }
            runCatching { cm.registerDefaultNetworkCallback(callback) }
            onDispose {
                tvNetworkProbeJob?.cancel()
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && (wantsTvPlayback || exoPlayer.isPlaying || exoPlayer.playWhenReady)) {
                wantsTvPlayback = false
                cancelTvRecovery()
                exoPlayer.pause()
                playStatus = TvPlayStatus.PAUSED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isMuted, exoPlayer) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    LaunchedEffect(Unit) {
        onRefreshDueSubscriptions()
    }

    LaunchedEffect(state.tvPauseSignal) {
        if (state.tvPauseSignal > 0L && (wantsTvPlayback || exoPlayer.isPlaying || exoPlayer.playWhenReady)) {
            wantsTvPlayback = false
            cancelTvRecovery()
            exoPlayer.pause()
            playStatus = TvPlayStatus.PAUSED
        }
    }

    fun startTvStream(channel: TvChannel) {
        wantsTvPlayback = true
        cancelTvRecovery()
        onBeforePlayTv()
        onSelectChannel(channel)
        prepareAndPlayTv(channel)
    }

    fun toggleTvPlayPause() {
        val current = activeChannel ?: return
        if (playStatus == TvPlayStatus.PLAYING || playStatus == TvPlayStatus.BUFFERING) {
            wantsTvPlayback = false
            cancelTvRecovery()
            exoPlayer.pause()
            playStatus = TvPlayStatus.PAUSED
        } else if (playStatus == TvPlayStatus.PAUSED && exoPlayer.playbackState == Player.STATE_READY) {
            wantsTvPlayback = true
            cancelTvRecovery()
            onBeforePlayTv()
            exoPlayer.play()
            playStatus = TvPlayStatus.PLAYING
        } else {
            startTvStream(current)
        }
    }

    val m3uFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.onSuccess { text ->
            val count = onImportM3uText(text)
            if (count > 0) {
                selectedCategory = "自定义源"
                importNotice = "成功导入 $count 个自定义电视频道"
            } else {
                importNotice = "未发现新的有效 http(s) 直播地址"
            }
        }.onFailure {
            importNotice = "无法读取所选 M3U 文件"
        }
    }

    val filteredChannels = remember(channels, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        channels.filter { ch ->
            if (selectedCategory != "全部频道" && ch.category != selectedCategory) return@filter false
            if (q.isEmpty()) return@filter true
            "${ch.name} ${ch.subtitle} ${ch.category} ${ch.region} ${ch.language}".lowercase().contains(q)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = bottomInsetPadding.calculateTopPadding() + 12.dp,
            bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + Subscription Refresh & Custom Import Trigger
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "华语电视 · ${channels.size} 个频道",
                        fontSize = 12.sp,
                        color = glass.textSecondary,
                    )
                    Text(
                        text = "公共电视与自定义 M3U",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = glass.textPrimary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.tvSubscriptions.isNotEmpty()) {
                        val anyRefreshing = state.tvRefreshingSubIds.isNotEmpty()
                        Surface(
                            onClick = {
                                if (!anyRefreshing) {
                                    onRefreshAllSubscriptions { ok, msg ->
                                        importNotice = msg
                                        if (ok) selectedCategory = "自定义源"
                                    }
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = glass.nestedControlFill,
                            border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (anyRefreshing) {
                                    CircularProgressIndicator(
                                        color = AccentCrimson,
                                        strokeWidth = 1.8.dp,
                                        modifier = Modifier.size(14.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新订阅源",
                                        tint = AccentCrimson,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (anyRefreshing) "更新中" else "更新订阅",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = glass.textPrimary,
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            importExpanded = !importExpanded
                            importNotice = null
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = glass.nestedControlFill,
                        border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (importExpanded) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = AccentCrimson,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (importExpanded) "收起" else "导入源",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = glass.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        if (!importExpanded && importNotice != null) {
            item {
                GlassCard(cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = importNotice.orEmpty(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AccentCrimson,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { importNotice = null },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭提示",
                                tint = glass.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Expandable Custom M3U Subscription / Single URL / File Importer
        if (importExpanded) {
            item {
                GlassCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                listOf(
                                    1 to "M3U 订阅",
                                    0 to "单条地址",
                                    2 to "文本 / 文件",
                                )
                            ) { (mode, label) ->
                                val active = importMode == mode
                                Surface(
                                    onClick = {
                                        importMode = mode
                                        importNotice = null
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) AccentCrimson else glass.nestedControlFill,
                                    border = BorderStroke(
                                        0.85.dp,
                                        if (active) AccentCrimson else glass.nestedControlBorder,
                                    ),
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (active) Color.White else glass.textPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }

                        when (importMode) {
                            0 -> {
                                OutlinedTextField(
                                    value = singleName,
                                    onValueChange = { singleName = it },
                                    label = { Text("频道名称（可选）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = singleUrl,
                                    onValueChange = { singleUrl = it },
                                    label = { Text("直播流地址（http/https）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = {
                                        if (M3uParser.normalizeHttpUrl(singleUrl) == null) {
                                            importNotice = "请输入有效的 http:// 或 https:// 地址"
                                            return@Button
                                        }
                                        val added = onAddCustomChannel(singleName, singleUrl)
                                        if (added != null) {
                                            singleName = ""
                                            singleUrl = ""
                                            selectedCategory = "自定义源"
                                            importNotice = "已添加「${added.name}」"
                                            startTvStream(added)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("添加并立即播放", color = Color.White)
                                }
                            }

                            1 -> {
                                Text(
                                    text = "添加会自动更新的 .m3u 订阅链接，每次刷新都会覆盖替换该订阅下的旧频道地址。",
                                    fontSize = 12.sp,
                                    color = glass.textSecondary,
                                )
                                OutlinedTextField(
                                    value = subName,
                                    onValueChange = { subName = it },
                                    label = { Text("订阅名称（可选，如 常用电视源）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = subUrl,
                                    onValueChange = { subUrl = it },
                                    label = { Text("M3U 订阅地址（http:// 或 https://）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "自动更新频率（打开电视页时检查）",
                                        fontSize = 12.sp,
                                        color = glass.textSecondary,
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(SUBSCRIPTION_INTERVAL_OPTIONS) { (hours, label) ->
                                            val selected = subIntervalHours == hours
                                            Surface(
                                                onClick = { subIntervalHours = hours },
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (selected) AccentCrimson else glass.nestedControlFill,
                                                border = BorderStroke(
                                                    0.85.dp,
                                                    if (selected) AccentCrimson else glass.nestedControlBorder,
                                                ),
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (selected) Color.White else glass.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                Button(
                                    onClick = {
                                        if (M3uParser.normalizeHttpUrl(subUrl) == null) {
                                            importNotice = "请输入有效的 http:// 或 https:// M3U 订阅地址"
                                            return@Button
                                        }
                                        onAddSubscription(subName, subUrl, subIntervalHours) { ok, msg ->
                                            importNotice = msg
                                            if (ok) {
                                                subName = ""
                                                subUrl = ""
                                                selectedCategory = "自定义源"
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("保存订阅并立即拉取", color = Color.White)
                                }

                                if (state.tvSubscriptions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "已保存订阅 (${state.tvSubscriptions.size})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = glass.textPrimary,
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        state.tvSubscriptions.forEach { sub ->
                                            TvSubscriptionRow(
                                                subscription = sub,
                                                isRefreshing = sub.id in state.tvRefreshingSubIds,
                                                onRefresh = {
                                                    onRefreshSubscription(sub.id) { ok, msg ->
                                                        importNotice = msg
                                                        if (ok) selectedCategory = "自定义源"
                                                    }
                                                },
                                                onCycleInterval = {
                                                    val next = nextIntervalOption(sub.refreshIntervalHours)
                                                    onUpdateSubscriptionInterval(sub.id, next)
                                                    importNotice = "「${sub.name}」已设为${intervalLabel(next)}"
                                                },
                                                onDelete = {
                                                    onDeleteSubscription(sub.id)
                                                    importNotice = "已移除订阅「${sub.name}」及其频道"
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            else -> {
                                OutlinedTextField(
                                    value = m3uInput,
                                    onValueChange = { m3uInput = it },
                                    label = { Text("粘贴 #EXTM3U 文本或每行一个直播地址") },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            val count = onImportM3uText(m3uInput)
                                            if (count > 0) {
                                                m3uInput = ""
                                                selectedCategory = "自定义源"
                                                importNotice = "成功导入 $count 个频道"
                                            } else {
                                                importNotice = "未识别到新的有效 http(s) 直播地址"
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("解析导入", color = Color.White)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            m3uFilePicker.launch(arrayOf("*/*"))
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("选 M3U 文件")
                                    }
                                }
                                val manualCustomCount = state.customTvChannels.count { it.subscriptionId == null }
                                if (manualCustomCount > 0) {
                                    OutlinedButton(
                                        onClick = {
                                            onClearCustomChannels()
                                            importNotice = "已清空手添自定义频道（保留订阅源）"
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("清空手添频道 ($manualCustomCount)")
                                    }
                                }
                            }
                        }

                        importNotice?.let { msg ->
                            Text(
                                text = msg,
                                fontSize = 12.sp,
                                color = AccentCrimson,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // Video Player Theater Card (only bind inline TextureView when not fullscreen)
        item {
            GlassCard(cornerRadius = 24.dp) {
                Column {
                    if (!isFullscreen) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color.Black)
                                .clickable { toggleTvPlayPause() },
                        ) {
                            ExoVideoTextureSurface(
                                exoPlayer = exoPlayer,
                                modifier = Modifier.fillMaxSize(),
                            )
                            TvStageOverlay(
                                channel = activeChannel,
                                playStatus = playStatus,
                                errorMessage = errorMessage,
                                onPlayClick = { activeChannel?.let(::startTvStream) },
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("全屏播放中", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        }
                    }

                    // Bottom Control Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF12151C))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { toggleTvPlayPause() }) {
                                Icon(
                                    imageVector = if (playStatus == TvPlayStatus.PLAYING || playStatus == TvPlayStatus.BUFFERING) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = "播放或暂停",
                                    tint = Color.White,
                                )
                            }
                            IconButton(onClick = { activeChannel?.let(::startTvStream) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新直播",
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                            }
                            Text(
                                text = when (playStatus) {
                                    TvPlayStatus.PLAYING -> "直播中"
                                    TvPlayStatus.BUFFERING -> "缓冲中"
                                    TvPlayStatus.PAUSED -> "已暂停"
                                    TvPlayStatus.ERROR -> "加载失败"
                                    TvPlayStatus.IDLE -> "待播放"
                                },
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { isMuted = !isMuted }) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = if (isMuted) "取消静音" else "静音",
                                    tint = if (isMuted) AccentCrimson else Color.White,
                                )
                            }
                            IconButton(onClick = { isFullscreen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = "全屏观看",
                                    tint = Color.White,
                                )
                            }
                        }
                    }

                    activeChannel?.let { ch ->
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "${ch.category} · ${ch.region} · ${ch.language} · ${ch.resolution}",
                                fontSize = 11.sp,
                                color = glass.textSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = ch.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = glass.textPrimary,
                            )
                            if (ch.description.isNotBlank() || ch.subtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = ch.description.ifBlank { ch.subtitle },
                                    fontSize = 12.sp,
                                    color = glass.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Search + Category Filter Row
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassInsetPanel(cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = glass.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = glass.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(AccentCrimson),
                            decorationBox = { innerTextField ->
                                if (searchQuery.isEmpty()) {
                                    Text("搜索电视频道、地区...", fontSize = 14.sp, color = glass.textSecondary)
                                }
                                innerTextField()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "清除",
                                tint = glass.textSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { searchQuery = "" },
                            )
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TV_CATEGORIES) { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) AccentCrimson else glass.nestedControlFill,
                            border = BorderStroke(
                                0.85.dp,
                                if (selected) AccentCrimson else glass.nestedControlBorder,
                            ),
                        ) {
                            Text(
                                text = cat,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) Color.White else glass.textPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        // Channel Rows
        if (filteredChannels.isEmpty()) {
            item {
                GlassCard {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (selectedCategory == "自定义源") {
                                "暂无自定义直播源，点击右上角「导入源」即可添加"
                            } else {
                                "没有找到匹配的电视频道"
                            },
                            fontSize = 13.sp,
                            color = glass.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(filteredChannels, key = { it.id }) { ch ->
                val isSelected = ch.id == activeChannel?.id
                GlassCard(
                    modifier = Modifier.clickable {
                        startTvStream(ch)
                        val playerIndex = 1 +
                            (if (!importExpanded && importNotice != null) 1 else 0) +
                            (if (importExpanded) 1 else 0)
                        coroutineScope.launch {
                            listState.animateScrollToItem(playerIndex)
                        }
                    },
                    cornerRadius = 20.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSelected) AccentCrimson.copy(alpha = 0.10f) else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) AccentCrimson else glass.nestedControlFill),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LiveTv,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else glass.textSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) AccentCrimson else glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${ch.category} · ${ch.region} · ${ch.resolution}",
                                fontSize = 12.sp,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (ch.isCustom) {
                            IconButton(
                                onClick = {
                                    if (isSelected) {
                                        wantsTvPlayback = false
                                        cancelTvRecovery()
                                        exoPlayer.stop()
                                        playStatus = TvPlayStatus.IDLE
                                        errorMessage = null
                                    }
                                    onDeleteCustomChannel(ch.id)
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除频道",
                                    tint = glass.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isFullscreen) {
        Dialog(
            onDismissRequest = { isFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val dialogView = LocalView.current
            DisposableEffect(dialogView, keepScreenAwake) {
                dialogView.keepScreenOn = keepScreenAwake
                val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
                if (keepScreenAwake) {
                    dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    dialogView.keepScreenOn = false
                    dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoAspectRatio),
                ) {
                    ExoVideoTextureSurface(
                        exoPlayer = exoPlayer,
                        modifier = Modifier.fillMaxSize(),
                    )
                    TvStageOverlay(
                        channel = activeChannel,
                        playStatus = playStatus,
                        errorMessage = errorMessage,
                        onPlayClick = { activeChannel?.let(::startTvStream) },
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = activeChannel?.name.orEmpty(),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row {
                        IconButton(onClick = { toggleTvPlayPause() }) {
                            Icon(
                                imageVector = if (playStatus == TvPlayStatus.PLAYING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "播放/暂停",
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = { isMuted = !isMuted }) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "静音",
                                tint = if (isMuted) AccentCrimson else Color.White,
                            )
                        }
                        IconButton(onClick = { isFullscreen = false }) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "退出全屏",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExoVideoTextureSurface(
    exoPlayer: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                exoPlayer.setVideoTextureView(tv)
            }
        },
        update = { tv ->
            exoPlayer.setVideoTextureView(tv)
        },
        onRelease = { tv ->
            exoPlayer.clearVideoTextureView(tv)
        },
        modifier = modifier,
    )
}

@Composable
private fun TvStageOverlay(
    channel: TvChannel?,
    playStatus: TvPlayStatus,
    errorMessage: String?,
    onPlayClick: () -> Unit,
) {
    if (playStatus == TvPlayStatus.PLAYING) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (playStatus) {
            TvPlayStatus.BUFFERING -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentCrimson, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage?.takeIf { it.isNotBlank() }
                            ?: "正在连接「${channel?.name.orEmpty()}」...",
                        color = Color.White,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            TvPlayStatus.ERROR -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "无法播放此频道",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onPlayClick,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("重试", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            else -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(AccentCrimson)
                            .clickable(onClick = onPlayClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放电视",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    if (channel != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = channel.name,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSubscriptionRow(
    subscription: TvM3uSubscription,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onCycleInterval: () -> Unit,
    onDelete: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    GlassInsetPanel(cornerRadius = 16.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subscription.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${subscription.channelCount} 个频道 · ${formatRelativeUpdateTime(subscription.lastUpdatedAt)}",
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onCycleInterval,
                        shape = RoundedCornerShape(999.dp),
                        color = glass.nestedControlFill,
                        border = BorderStroke(0.8.dp, glass.nestedControlBorder),
                    ) {
                        Text(
                            text = intervalLabel(subscription.refreshIntervalHours),
                            fontSize = 11.sp,
                            color = glass.textPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                    IconButton(
                        onClick = { if (!isRefreshing) onRefresh() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                color = AccentCrimson,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "立即刷新订阅",
                                tint = AccentCrimson,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除订阅",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (!subscription.lastError.isNullOrBlank()) {
                Text(
                    text = "上次刷新失败：${subscription.lastError}",
                    fontSize = 11.sp,
                    color = AccentCrimson,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
