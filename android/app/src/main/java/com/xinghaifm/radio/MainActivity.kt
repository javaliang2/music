package com.xinghaifm.radio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xinghaifm.radio.model.LibrarySubTab
import com.xinghaifm.radio.model.LocalGroupBy
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.ui.AppTab
import com.xinghaifm.radio.ui.MainViewModel
import com.xinghaifm.radio.ui.components.GlassDockSurface
import com.xinghaifm.radio.ui.components.LiquidBackdropState
import com.xinghaifm.radio.ui.components.LiquidGlassBackdropLayer
import com.xinghaifm.radio.ui.components.LocalCachedCovers
import com.xinghaifm.radio.ui.components.LocalLiquidBackdrop
import com.xinghaifm.radio.ui.components.MiniPlayerBar
import com.xinghaifm.radio.ui.components.NowPlayingModalSheet
import com.xinghaifm.radio.ui.components.PlaybackSettingsModalSheet
import com.xinghaifm.radio.ui.components.StationDetailModalSheet
import com.xinghaifm.radio.ui.screens.DiscoverTabScreen
import com.xinghaifm.radio.ui.screens.ExploreTabScreen
import com.xinghaifm.radio.ui.screens.FavoritesTabScreen
import com.xinghaifm.radio.ui.screens.LibraryTabScreen
import com.xinghaifm.radio.ui.screens.TvTabScreen
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import com.xinghaifm.radio.ui.theme.XinghaiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            RequestNotificationPermissionIfNeeded()

            XinghaiTheme(
                preference = state.themePreference,
                glassOpacity = state.glassOpacity,
                ecoGlass = state.ecoGlassEnabled,
            ) {
                XinghaiMainScaffold(
                    viewModel = viewModel,
                    onSyncSystemBars = { isDark ->
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = !isDark
                            isAppearanceLightNavigationBars = !isDark
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun RequestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {},
    )
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun XinghaiMainScaffold(
    viewModel: MainViewModel,
    onSyncSystemBars: (Boolean) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val glass = LocalGlassPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    if (!view.isInEditMode) {
        SideEffect {
            onSyncSystemBars(glass.isDark)
        }
    }

    val noModalOpen = !state.nowPlayingOpen && !state.settingsOpen && state.detailStation == null
    val canGoBackWebDav = noModalOpen &&
        state.activeTab == AppTab.LIBRARY &&
        state.librarySubTab == LibrarySubTab.REMOTE &&
        state.webdavConnection != null &&
        state.webdavCurrentPath != "/"
    val canGoBackLocalGroup = noModalOpen &&
        state.activeTab == AppTab.LIBRARY &&
        state.librarySubTab == LibrarySubTab.LOCAL &&
        state.localGroupBy != LocalGroupBy.ALL &&
        state.selectedLocalGroupKey != null

    val navigateBackAction: (() -> Unit)? = when {
        canGoBackWebDav -> {
            {
                val clean = state.webdavCurrentPath.trim('/').substringBeforeLast('/', "")
                val parent = if (clean.isEmpty()) "/" else "/$clean/"
                viewModel.navigateWebDav(parent)
            }
        }
        canGoBackLocalGroup -> {
            { viewModel.selectLocalGroupKey(null) }
        }
        else -> null
    }
    val topBackLabel: String? = when {
        canGoBackWebDav -> "返回上级"
        canGoBackLocalGroup -> "返回${state.localGroupBy.label}"
        else -> null
    }

    BackHandler(enabled = navigateBackAction != null) {
        navigateBackAction?.invoke()
    }

    val backdropLayer = rememberGraphicsLayer()
    val liquidBackdrop = remember(backdropLayer, glass.supportsLiveBlur) {
        if (glass.supportsLiveBlur) LiquidBackdropState(backdropLayer) else null
    }
    val backdropNestedScroll = remember(liquidBackdrop) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed != Offset.Zero) {
                    liquidBackdrop?.notifyBackdropDirty()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                liquidBackdrop?.notifyBackdropDirty()
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(
        liquidBackdrop,
        state.activeTab,
        state.librarySubTab,
        state.currentStation?.id,
        state.currentTrack?.id,
        state.status,
        state.regionFilter,
        state.genreFilter,
        state.searchQuery,
        state.webdavCurrentPath,
        state.webdavEntries.size,
        state.cachedCovers.size,
        glass.isDark,
        glass.glassOpacity,
        glass.ecoGlass,
    ) {
        liquidBackdrop?.notifyBackdropDirty()
    }

    var topHeaderHeightPx by remember { mutableIntStateOf(0) }
    var bottomDockHeightPx by remember { mutableIntStateOf(0) }
    val topInsetDp = if (topHeaderHeightPx > 0) with(density) { topHeaderHeightPx.toDp() } else 76.dp
    val bottomInsetDp = if (bottomDockHeightPx > 0) {
        maxOf(166.dp, with(density) { bottomDockHeightPx.toDp() } + 8.dp)
    } else {
        166.dp
    }
    val listInsetPadding = PaddingValues(top = topInsetDp, bottom = bottomInsetDp)

    CompositionLocalProvider(
        LocalCachedCovers provides state.cachedCovers,
        LocalLiquidBackdrop provides liquidBackdrop,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Child 0: Live backdrop surface (gradient, chromatic ambient orbs, and scrolling screens)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(glass.background, glass.backgroundBottom)
                        )
                    )
                    .then(
                        if (liquidBackdrop != null) {
                            Modifier
                                .nestedScroll(backdropNestedScroll)
                                .onGloballyPositioned { coords ->
                                    liquidBackdrop.rootOriginInWindow = coords.positionInWindow()
                                }
                                .drawWithContent {
                                    @Suppress("UNUSED_VARIABLE")
                                    val rev = liquidBackdrop.scrollRevision
                                    liquidBackdrop.layer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(liquidBackdrop.layer)
                                }
                        } else {
                            Modifier
                        }
                    ),
            ) {
                // Multi-point chromatic atmospheric refraction orbs behind stacked Liquid Glass surfaces
                Box(
                    modifier = Modifier
                        .size(380.dp)
                        .align(Alignment.TopEnd)
                        .offset(x = 110.dp, y = (-70).dp)
                        .background(
                            Brush.radialGradient(listOf(glass.ambientGlowTop, Color.Transparent))
                        )
                )
                Box(
                    modifier = Modifier
                        .size(360.dp)
                        .align(Alignment.CenterStart)
                        .offset(x = (-125).dp, y = (-25).dp)
                        .background(
                            Brush.radialGradient(listOf(glass.ambientGlowSide, Color.Transparent))
                        )
                )
                Box(
                    modifier = Modifier
                        .size(340.dp)
                        .align(Alignment.BottomEnd)
                        .offset(x = 95.dp, y = 45.dp)
                        .background(
                            Brush.radialGradient(listOf(glass.ambientGlowBottom, Color.Transparent))
                        )
                )

                when (state.activeTab) {
                    AppTab.DISCOVER -> DiscoverTabScreen(
                        state = state,
                        bottomInsetPadding = listInsetPadding,
                        onPlayStation = viewModel::playStation,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenDetail = viewModel::setDetailStation,
                        onOpenNowPlaying = { viewModel.setNowPlayingOpen(true) },
                        onSelectRegion = viewModel::setRegionFilter,
                        onSwitchToExplore = { viewModel.selectTab(AppTab.EXPLORE) },
                        onNextStation = viewModel::playNext,
                        onAddCustomStation = viewModel::addCustomRadioStation,
                        onImportM3uText = viewModel::importM3uRadioStations,
                        onAddSubscription = viewModel::addRadioSubscription,
                        onRefreshSubscription = viewModel::refreshRadioSubscription,
                        onRefreshAllSubscriptions = viewModel::refreshAllRadioSubscriptions,
                        onUpdateSubscriptionInterval = viewModel::updateRadioSubscriptionInterval,
                        onDeleteSubscription = viewModel::deleteRadioSubscription,
                        onDeleteCustomStation = viewModel::deleteCustomRadioStation,
                        onClearCustomStations = viewModel::clearCustomRadioStations,
                    )
                    AppTab.EXPLORE -> ExploreTabScreen(
                        state = state,
                        bottomInsetPadding = listInsetPadding,
                        onSearchChange = viewModel::setSearchQuery,
                        onSelectRegion = viewModel::setRegionFilter,
                        onSelectGenre = viewModel::setGenreFilter,
                        onResetFilters = viewModel::resetFilters,
                        onPlayStation = viewModel::playStation,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenDetail = viewModel::setDetailStation,
                        onAddCustomStation = viewModel::addCustomRadioStation,
                        onImportM3uText = viewModel::importM3uRadioStations,
                        onAddSubscription = viewModel::addRadioSubscription,
                        onRefreshSubscription = viewModel::refreshRadioSubscription,
                        onRefreshAllSubscriptions = viewModel::refreshAllRadioSubscriptions,
                        onUpdateSubscriptionInterval = viewModel::updateRadioSubscriptionInterval,
                        onDeleteSubscription = viewModel::deleteRadioSubscription,
                        onDeleteCustomStation = viewModel::deleteCustomRadioStation,
                        onClearCustomStations = viewModel::clearCustomRadioStations,
                    )
                    AppTab.FAVORITES -> FavoritesTabScreen(
                        state = state,
                        bottomInsetPadding = listInsetPadding,
                        onPlayStation = viewModel::playStation,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenDetail = viewModel::setDetailStation,
                        onExploreClick = { viewModel.selectTab(AppTab.EXPLORE) },
                        onDeleteCustomStation = viewModel::deleteCustomRadioStation,
                    )
                    AppTab.LIBRARY -> LibraryTabScreen(
                        state = state,
                        bottomInsetPadding = listInsetPadding,
                        requiredAudioPermission = viewModel.requiredAudioPermission(),
                        hasAudioPermission = viewModel::hasAudioPermission,
                        onSelectSubTab = viewModel::selectLibrarySubTab,
                        onAudioPermissionResult = viewModel::onAudioPermissionResult,
                        onScanLocal = { viewModel.scanLocalMusic(silent = false) },
                        onAddLocalFolder = viewModel::addLocalFolder,
                        onRemoveLocalFolder = viewModel::removeLocalFolder,
                        onAddLocalFiles = viewModel::addLocalFiles,
                        onClearManualFiles = viewModel::clearManualLocalFiles,
                        onLocalSearchChange = viewModel::setLocalSearchQuery,
                        onLocalGroupByChange = viewModel::setLocalGroupBy,
                        onSelectLocalGroupKey = viewModel::selectLocalGroupKey,
                        onCycleLocalSortOrder = viewModel::setLocalSortOrder,
                        onPlayLocalTrack = { track, queue -> viewModel.playTrack(track, queue) },
                        onPlayRandomLocal = viewModel::playRandomLocalTrack,
                        onConnect = { url, basePath, user, pass, saveCreds, autoConn, allowCleartext ->
                            viewModel.connectWebDav(
                                serverUrl = url,
                                basePath = basePath,
                                username = user,
                                password = pass,
                                saveCredentials = saveCreds,
                                autoConnect = autoConn,
                                allowCleartextHttp = allowCleartext,
                            )
                        },
                        onConnectSavedProfile = viewModel::connectSavedWebDavProfile,
                        onDeleteSavedProfile = viewModel::deleteSavedWebDavProfile,
                        onNavigate = viewModel::navigateWebDav,
                        onWebDavSearchChange = viewModel::setWebDavSearchQuery,
                        onTogglePinFolder = viewModel::togglePinCurrentWebDavFolder,
                        onPlayWebDavRecursive = viewModel::playWebDavFolderRecursive,
                        onDisconnect = viewModel::disconnectWebDav,
                        onPlayWebDavTrack = viewModel::playWebDavTrack,
                        onRequestTrackCover = viewModel::requestTrackCover,
                    )
                    AppTab.TV -> TvTabScreen(
                        state = state,
                        bottomInsetPadding = listInsetPadding,
                        onBeforePlayTv = viewModel::pauseForTvPlayback,
                        onSelectChannel = viewModel::selectTvChannel,
                        onAddCustomChannel = viewModel::addCustomTvChannel,
                        onImportM3uText = viewModel::importM3uTvChannels,
                        onDeleteCustomChannel = viewModel::deleteCustomTvChannel,
                        onClearCustomChannels = viewModel::clearCustomTvChannels,
                        onAddSubscription = viewModel::addTvSubscription,
                        onRefreshSubscription = viewModel::refreshTvSubscription,
                        onRefreshAllSubscriptions = viewModel::refreshAllTvSubscriptions,
                        onRefreshDueSubscriptions = viewModel::refreshDueTvSubscriptions,
                        onUpdateSubscriptionInterval = viewModel::updateTvSubscriptionInterval,
                        onDeleteSubscription = viewModel::deleteTvSubscription,
                    )
                }
            }

            // Child 1: Floating Top Liquid Glass Header (outside backdrop recording box to prevent recursion)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topHeaderHeightPx = it.height },
            ) {
                TopGlassHeader(
                    isDark = glass.isDark,
                    backLabel = topBackLabel,
                    onBack = navigateBackAction,
                    onRandomTune = {
                        if (state.activeTab == AppTab.LIBRARY || state.activeTab == AppTab.TV) {
                            viewModel.selectTab(AppTab.DISCOVER)
                        }
                        viewModel.playRandom()
                    },
                    onToggleTheme = {
                        val next = if (glass.isDark) ThemePreference.LIGHT else ThemePreference.DARK
                        viewModel.setThemePreference(next)
                    },
                    onOpenSettings = { viewModel.setSettingsOpen(true) },
                )
            }

            // Child 2: Floating Liquid Glass Bottom Dock (MiniPlayer + 5-Tab Bar)
            val showMiniPlayer = state.activeTab != AppTab.TV ||
                state.status == PlaybackStatus.PLAYING ||
                state.status == PlaybackStatus.CONNECTING
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { bottomDockHeightPx = it.height }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showMiniPlayer) {
                    MiniPlayerBar(
                        state = state,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::playNext,
                        onOpenNowPlaying = { viewModel.setNowPlayingOpen(true) },
                    )
                }
                FloatingBottomNavBar(
                    activeTab = state.activeTab,
                    onSelectTab = viewModel::selectTab,
                )
            }

            if (state.nowPlayingOpen) {
                NowPlayingModalSheet(
                    state = state,
                    onDismiss = { viewModel.setNowPlayingOpen(false) },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrev = viewModel::playPrev,
                    onNext = viewModel::playNext,
                    onRandom = viewModel::playRandom,
                    onCyclePlayMode = viewModel::cycleTrackPlayMode,
                    onSelectStation = viewModel::playStation,
                    onSelectTrack = { track -> viewModel.playTrack(track, state.trackQueue, forceRestart = true) },
                    onSeekTrack = viewModel::seekTrack,
                    onRetryOnlineLyrics = viewModel::retryOnlineLyrics,
                    onVolumeChange = viewModel::setVolume,
                    onToggleMute = viewModel::toggleMute,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onEqPresetChange = viewModel::setEqPreset,
                    onBoostDbChange = viewModel::setBoostDb,
                    onReplayGainChange = viewModel::setReplayGainEnabled,
                    onOpenDetail = { state.currentStation?.let(viewModel::setDetailStation) },
                )
            }

            if (state.settingsOpen) {
                PlaybackSettingsModalSheet(
                    state = state,
                    onDismiss = { viewModel.setSettingsOpen(false) },
                    onVolumeChange = viewModel::setVolume,
                    onToggleMute = viewModel::toggleMute,
                    onEqPresetChange = viewModel::setEqPreset,
                    onBoostDbChange = viewModel::setBoostDb,
                    onReplayGainChange = viewModel::setReplayGainEnabled,
                    onFilterShortLocalAudioChange = viewModel::setFilterShortLocalAudio,
                    onPauseAutoExitMinutesChange = viewModel::setPauseAutoExitMinutes,
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onThemePreferenceChange = viewModel::setThemePreference,
                    onGlassOpacityChange = viewModel::setGlassOpacity,
                    onEcoGlassChange = viewModel::setEcoGlassEnabled,
                    onRefreshCovers = { viewModel.refreshCoverCache(force = true) },
                    onClearCoverCache = viewModel::clearCoverCache,
                    onAutoTrackCoversChange = viewModel::setAutoFetchTrackCovers,
                    onClearTrackCoverCache = viewModel::clearTrackCoverCache,
                    onAutoFetchLyricsChange = viewModel::setAutoFetchLyrics,
                    onClearLyricsCache = viewModel::clearLyricsCache,
                    onMediaCacheMaxBytesChange = viewModel::setMediaCacheMaxBytes,
                    onClearMediaAudioCache = viewModel::clearMediaAudioCache,
                )
            }

            state.detailStation?.let { station ->
                StationDetailModalSheet(
                    station = station,
                    isCurrent = state.currentStation?.id == station.id,
                    isFavorite = station.id in state.favorites,
                    onDismiss = { viewModel.setDetailStation(null) },
                    onPlay = { viewModel.playStation(station) },
                    onToggleFavorite = { viewModel.toggleFavorite(station.id) },
                    onDeleteCustom = if (station.isCustom) {
                        { viewModel.deleteCustomRadioStation(station.id) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun TopGlassHeader(
    isDark: Boolean,
    backLabel: String?,
    onBack: (() -> Unit)?,
    onRandomTune: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RectangleShape),
    ) {
        LiquidGlassBackdropLayer(
            shape = RectangleShape,
            cornerRadius = 0.dp,
            blurRadius = 28.dp,
            refraction = 3.5.dp,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(glass.dockFill)
                .background(Brush.verticalGradient(listOf(glass.dockSheenTop, Color.Transparent))),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null && backLabel != null) {
                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(999.dp),
                        color = AccentCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(0.9.dp, AccentCrimson.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = backLabel,
                                tint = AccentCrimson,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = backLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentCrimson,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(AccentCrimson),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Radio, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "星海FM",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = glass.textPrimary,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onRandomTune,
                        shape = RoundedCornerShape(999.dp),
                        color = glass.nestedControlFill,
                        border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("漫游", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                        }
                    }
                    Surface(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        color = glass.nestedControlFill,
                        border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "播放与音效设置",
                                tint = glass.textPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onToggleTheme,
                        shape = CircleShape,
                        color = glass.nestedControlFill,
                        border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "切换主题",
                                tint = AccentCrimson,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.85.dp)
                    .background(glass.divider),
            )
        }
    }
}

@Composable
private fun FloatingBottomNavBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val dockOutlineBrush = Brush.linearGradient(
        listOf(
            if (glass.isDark) Color(0xFFF45C4C).copy(alpha = 0.80f) else AccentCrimson.copy(alpha = 0.72f),
            if (glass.isDark) AccentCrimson.copy(alpha = 0.68f) else Color(0xFFD62E1E).copy(alpha = 0.68f),
        )
    )
    GlassDockSurface(
        shape = RoundedCornerShape(26.dp),
        cornerRadius = 26.dp,
        shadowElevation = 10.dp,
        borderWidth = 1.5.dp,
        borderBrush = dockOutlineBrush,
        refraction = 7.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val icon = when (tab) {
                    AppTab.DISCOVER -> Icons.Rounded.Radio
                    AppTab.EXPLORE -> Icons.Rounded.Explore
                    AppTab.TV -> Icons.Rounded.LiveTv
                    AppTab.FAVORITES -> Icons.Rounded.Favorite
                    AppTab.LIBRARY -> Icons.Rounded.LibraryMusic
                }
                val lensShape = RoundedCornerShape(20.dp)
                val lensBrush = if (selected) {
                    Brush.verticalGradient(
                        colors = if (glass.isDark) {
                            listOf(
                                AccentCrimson.copy(alpha = 0.32f),
                                AccentCrimson.copy(alpha = 0.16f),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.84f),
                                AccentCrimson.copy(alpha = 0.18f),
                            )
                        }
                    )
                } else {
                    null
                }
                val lensBorder = if (selected) {
                    Brush.linearGradient(
                        colors = listOf(
                            if (glass.isDark) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.94f),
                            AccentCrimson.copy(alpha = if (glass.isDark) 0.52f else 0.42f),
                        )
                    )
                } else {
                    null
                }
                val inactiveTint = glass.textPrimary.copy(alpha = 0.86f)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(lensShape)
                        .then(
                            if (lensBrush != null && lensBorder != null) {
                                Modifier
                                    .background(lensBrush)
                                    .border(0.95.dp, lensBorder, lensShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) AccentCrimson else inactiveTint,
                        modifier = Modifier.size(21.dp),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontSize = 12.sp,
                        maxLines = 1,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) AccentCrimson else inactiveTint,
                    )
                }
            }
        }
    }
}
