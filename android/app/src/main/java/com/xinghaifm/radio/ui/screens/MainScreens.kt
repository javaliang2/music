package com.xinghaifm.radio.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinghaifm.radio.data.M3uParser
import com.xinghaifm.radio.data.trackCoverCacheKey
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.LibrarySubTab
import com.xinghaifm.radio.model.LocalGroupBy
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioM3uSubscription
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.model.SavedWebDavProfile
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.model.TrackSortOrder
import com.xinghaifm.radio.model.WebDavEntry
import com.xinghaifm.radio.ui.RadioUiState
import com.xinghaifm.radio.ui.components.FmDialScaleRow
import com.xinghaifm.radio.ui.components.GlassCard
import com.xinghaifm.radio.ui.components.GlassGroupedRowSurface
import com.xinghaifm.radio.ui.components.GlassInsetPanel
import com.xinghaifm.radio.ui.components.LiveSpectrumBars
import com.xinghaifm.radio.ui.components.StationArtworkTile
import com.xinghaifm.radio.ui.components.StationRowItem
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import kotlinx.coroutines.launch

@Composable
fun DiscoverTabScreen(
    state: RadioUiState,
    bottomInsetPadding: PaddingValues,
    onPlayStation: (RadioStation) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenDetail: (RadioStation) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onSelectRegion: (RegionCode) -> Unit,
    onSwitchToExplore: () -> Unit,
    onNextStation: () -> Unit,
    onAddCustomStation: (String, String, String, String, GenreCategory, Boolean) -> Pair<Boolean, String>,
    onImportM3uText: (String, GenreCategory) -> Int,
    onAddSubscription: (String, String, Int, (Boolean, String) -> Unit) -> Unit,
    onRefreshSubscription: (String, (Boolean, String) -> Unit) -> Unit,
    onRefreshAllSubscriptions: ((Boolean, String) -> Unit) -> Unit,
    onUpdateSubscriptionInterval: (String, Int) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onDeleteCustomStation: (String) -> Unit,
    onClearCustomStations: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val activeStation = state.currentStation
    val filtered = remember(
        state.stations,
        state.favorites,
        state.activeTab,
        state.regionFilter,
        state.genreFilter,
        state.searchQuery,
    ) { state.filteredStations }
    var showAll by remember { mutableStateOf(false) }
    var showCustomManager by rememberSaveable { mutableStateOf(false) }
    val visibleStations = remember(filtered, showAll, state.regionFilter) {
        if (showAll || state.regionFilter != RegionCode.ALL) filtered else filtered.take(20)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = bottomInsetPadding.calculateTopPadding() + 12.dp,
            bottom = bottomInsetPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.Top,
    ) {
        // Active Tuner Hero Glass Card
        if (activeStation != null) {
            item(key = "active_tuner") {
                val isPlaying = state.sourceMode == SourceMode.RADIO && state.status == PlaybackStatus.PLAYING
                val isConnecting = state.sourceMode == SourceMode.RADIO && state.status == PlaybackStatus.CONNECTING
                val isFav = activeStation.id in state.favorites

                GlassCard(
                    cornerRadius = 28.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(onClick = onOpenNowPlaying),
                            ) {
                                StationArtworkTile(station = activeStation, modifier = Modifier.matchParentSize())
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${activeStation.frequency} · ${activeStation.city} · ${activeStation.genre.label}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AccentCrimson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = activeStation.name,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = glass.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable(onClick = onOpenNowPlaying),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = activeStation.currentProgram,
                                        fontSize = 12.sp,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    LiveSpectrumBars(
                                        status = if (state.sourceMode == SourceMode.RADIO) state.status else PlaybackStatus.IDLE,
                                        barCount = 8,
                                    )
                                }
                            }
                        }

                        if (state.sourceMode == SourceMode.RADIO && state.errorMessage != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AccentCrimson.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (state.isReconnecting) {
                                            "${state.errorMessage} (${state.reconnectSecondsLeft}s)"
                                        } else {
                                            state.errorMessage
                                        },
                                        fontSize = 12.sp,
                                        color = AccentCrimson,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "换台",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AccentCrimson,
                                        modifier = Modifier
                                            .clickable(onClick = onNextStation)
                                            .padding(start = 10.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { onPlayStation(activeStation) },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                when {
                                    isConnecting -> {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("连接中…", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    isPlaying -> {
                                        Icon(Icons.Rounded.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("暂停收听", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    else -> {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("立即收听", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            GlassActionSquareButton(onClick = onOpenNowPlaying) {
                                Icon(Icons.Rounded.OpenInFull, contentDescription = "展开全屏", tint = glass.textPrimary, modifier = Modifier.size(18.dp))
                            }
                            GlassActionSquareButton(onClick = { onToggleFavorite(activeStation.id) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "收藏",
                                    tint = if (isFav) AccentCrimson else glass.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            GlassActionSquareButton(onClick = { onOpenDetail(activeStation) }) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = "节目单", tint = glass.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        GlassInsetPanel(
                            cornerRadius = 16.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                FmDialScaleRow(
                                    stations = state.stations,
                                    activeStation = activeStation,
                                    onSelectStation = onPlayStation,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured Cities Horizontal Carousel
        item(key = "featured_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("城市频率精选", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = glass.textPrimary)
                Text(
                    text = "全部 ${state.stations.size} 台 ›",
                    fontSize = 12.sp,
                    color = glass.textSecondary,
                    modifier = Modifier.clickable(onClick = onSwitchToExplore),
                )
            }
        }

        item(key = "featured_row") {
            LazyRow(
                modifier = Modifier.padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.featuredStations, key = { it.id }) { station ->
                    val isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id
                    GlassCard(
                        active = isCurrent,
                        cornerRadius = 22.dp,
                        modifier = Modifier
                            .width(178.dp)
                            .clickable { onPlayStation(station) },
                    ) {
                        Column {
                            StationArtworkTile(
                                station = station,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp),
                            )
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${station.frequency} · ${station.city}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AccentCrimson,
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = station.name.substringBefore("·").trim(),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = glass.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Stations Row
        if (state.recentStations.isNotEmpty()) {
            item(key = "recent_row") {
                Column(
                    modifier = Modifier.padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("最近收听", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.recentStations, key = { it.id }) { station ->
                            val isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id
                            GlassCard(
                                active = isCurrent,
                                cornerRadius = 16.dp,
                                modifier = Modifier
                                    .width(168.dp)
                                    .clickable { onPlayStation(station) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StationArtworkTile(
                                        station = station,
                                        compact = true,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = station.name.substringBefore("·").trim(),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isCurrent) AccentCrimson else glass.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${station.frequency} · ${station.city}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = glass.textSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Region Strip + Station Directory
        item(key = "directory_header") {
            Column(
                modifier = Modifier.padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "全球华语电台 · ${state.regionFilter.label}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = glass.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${filtered.size} 套频率",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = glass.textSecondary,
                        )
                        Surface(
                            onClick = {
                                if (showCustomManager) {
                                    showCustomManager = false
                                } else {
                                    if (state.regionFilter != RegionCode.CUSTOM) {
                                        onSelectRegion(RegionCode.CUSTOM)
                                    }
                                    showCustomManager = true
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = glass.controlFill,
                            border = BorderStroke(1.dp, glass.controlBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (showCustomManager) Icons.Rounded.Close else Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = AccentCrimson,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (showCustomManager) "收起" else "添加源",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = glass.textPrimary,
                                )
                            }
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RegionCode.entries, key = { it.id }) { region ->
                        val active = state.regionFilter == region
                        Surface(
                            onClick = {
                                onSelectRegion(region)
                                if (region == RegionCode.CUSTOM) {
                                    if (state.customStations.isEmpty()) showCustomManager = true
                                } else if (state.regionFilter == RegionCode.CUSTOM) {
                                    showCustomManager = false
                                }
                                scope.launch {
                                    var headerIndex = 0
                                    if (activeStation != null) headerIndex += 1
                                    headerIndex += 2 // featured_header + featured_row
                                    if (state.recentStations.isNotEmpty()) headerIndex += 1
                                    listState.animateScrollToItem(headerIndex)
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AccentCrimson else glass.controlFill,
                            border = BorderStroke(1.dp, if (active) AccentCrimson else glass.controlBorder),
                        ) {
                            Text(
                                text = region.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) Color.White else glass.textSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showCustomManager) {
            item(key = "discover_custom_manager") {
                Box(modifier = Modifier.padding(bottom = 18.dp)) {
                    CustomRadioStationManagerCard(
                        customStations = state.customStations,
                        subscriptions = state.radioSubscriptions,
                        refreshingSubIds = state.radioRefreshingSubIds,
                        onAddCustomStation = onAddCustomStation,
                        onImportM3uText = onImportM3uText,
                        onAddSubscription = onAddSubscription,
                        onRefreshSubscription = onRefreshSubscription,
                        onRefreshAllSubscriptions = onRefreshAllSubscriptions,
                        onUpdateSubscriptionInterval = onUpdateSubscriptionInterval,
                        onDeleteSubscription = onDeleteSubscription,
                        onClearCustomStations = onClearCustomStations,
                        onCollapse = { showCustomManager = false },
                    )
                }
            }
        }

        if (visibleStations.isEmpty()) {
            item(key = "directory_card") {
                GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 30.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.Radio, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (state.regionFilter == RegionCode.CUSTOM) "暂未添加自定义电台源" else "没有找到符合条件的电台",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = glass.textPrimary,
                        )
                        if (state.regionFilter == RegionCode.CUSTOM) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (showCustomManager) {
                                    "请在上方填入 M3U 订阅、批量文本或单条流地址"
                                } else {
                                    "点击右上角「添加源」或下方按钮导入电台流"
                                },
                                fontSize = 12.sp,
                                color = glass.textSecondary,
                            )
                            if (!showCustomManager) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { showCustomManager = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text("打开导入面板", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = visibleStations,
                key = { _, station -> "disc_${station.id}" },
                contentType = { _, _ -> "station_row" },
            ) { idx, station ->
                GlassGroupedRowSurface(
                    isFirst = idx == 0,
                    isLast = idx == visibleStations.lastIndex,
                    cornerRadius = 24.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StationRowItem(
                        station = station,
                        isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id,
                        status = state.status,
                        isFavorite = station.id in state.favorites,
                        onPlayClick = { onPlayStation(station) },
                        onFavoriteClick = { onToggleFavorite(station.id) },
                        onDetailClick = { onOpenDetail(station) },
                        onDeleteClick = if (station.isCustom) ({ onDeleteCustomStation(station.id) }) else null,
                    )
                }
            }
        }

        if (!showAll && state.regionFilter == RegionCode.ALL && filtered.size > 20) {
            item(key = "expand_btn") {
                OutlinedButton(
                    onClick = { showAll = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp)
                        .height(44.dp),
                ) {
                    Text("展开全部 ${filtered.size} 个全球电台", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun ExploreTabScreen(
    state: RadioUiState,
    bottomInsetPadding: PaddingValues,
    onSearchChange: (String) -> Unit,
    onSelectRegion: (RegionCode) -> Unit,
    onSelectGenre: (GenreCategory) -> Unit,
    onResetFilters: () -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenDetail: (RadioStation) -> Unit,
    onAddCustomStation: (String, String, String, String, GenreCategory, Boolean) -> Pair<Boolean, String>,
    onImportM3uText: (String, GenreCategory) -> Int,
    onAddSubscription: (String, String, Int, (Boolean, String) -> Unit) -> Unit,
    onRefreshSubscription: (String, (Boolean, String) -> Unit) -> Unit,
    onRefreshAllSubscriptions: ((Boolean, String) -> Unit) -> Unit,
    onUpdateSubscriptionInterval: (String, Int) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onDeleteCustomStation: (String) -> Unit,
    onClearCustomStations: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val filtered = remember(
        state.stations,
        state.favorites,
        state.activeTab,
        state.regionFilter,
        state.genreFilter,
        state.searchQuery,
    ) { state.filteredStations }
    val regionCounts = remember(state.stations) { state.regionCounts }
    val regionRows = remember { RegionCode.mobileCards.chunked(3) }
    val activeStation = state.currentStation
    var showCustomManager by rememberSaveable { mutableStateOf(false) }
    val hasFilter = state.regionFilter != RegionCode.ALL ||
        state.genreFilter != GenreCategory.ALL ||
        state.searchQuery.isNotBlank()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = bottomInsetPadding.calculateTopPadding() + 12.dp,
            bottom = bottomInsetPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.Top,
    ) {
        item(key = "search_bar") {
            GlassInsetPanel(
                cornerRadius = 14.dp,
                standalone = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .height(40.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = glass.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "搜索电台、城市或 FM 频率…",
                                fontSize = 12.5.sp,
                                color = glass.textSecondary.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = glass.textPrimary,
                            ),
                            cursorBrush = SolidColor(AccentCrimson),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onSearchChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "清空",
                                tint = glass.textSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "region_grid") {
            Column(
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("按地区与资讯分类收听", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = glass.textSecondary)
                    if (state.regionFilter != RegionCode.ALL) {
                        Text(
                            text = "查看全部地区",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentCrimson,
                            modifier = Modifier.clickable { onSelectRegion(RegionCode.ALL) },
                        )
                    }
                }

                regionRows.forEach { rowRegions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowRegions.forEach { region ->
                            val selected = state.regionFilter == region
                            GlassCard(
                                active = selected,
                                cornerRadius = 16.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val next = if (selected) RegionCode.ALL else region
                                        onSelectRegion(next)
                                        if (next == RegionCode.CUSTOM) {
                                            if (state.customStations.isEmpty()) showCustomManager = true
                                        } else if (state.regionFilter == RegionCode.CUSTOM) {
                                            showCustomManager = false
                                        }
                                        scope.launch {
                                            listState.animateScrollToItem(3)
                                        }
                                    },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = region.label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = glass.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "${regionCounts[region] ?: 0}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AccentCrimson,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = region.desc,
                                        fontSize = 10.sp,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        repeat((3 - rowRegions.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "genre_chips") {
            LazyRow(
                modifier = Modifier.padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(GenreCategory.entries, key = { it.id }) { genre ->
                    val active = state.genreFilter == genre
                    Surface(
                        onClick = { onSelectGenre(genre) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) glass.textPrimary else glass.controlFill,
                        border = BorderStroke(1.dp, glass.controlBorder),
                    ) {
                        Text(
                            text = genre.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (active) glass.background else glass.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        item(key = "results_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "筛选结果 · ${state.regionFilter.label} · ${filtered.size} 套",
                    fontSize = 12.sp,
                    color = glass.textSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            if (showCustomManager) {
                                showCustomManager = false
                            } else {
                                if (state.regionFilter != RegionCode.CUSTOM) {
                                    onSelectRegion(RegionCode.CUSTOM)
                                }
                                showCustomManager = true
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = glass.controlFill,
                        border = BorderStroke(1.dp, glass.controlBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (showCustomManager) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = AccentCrimson,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (showCustomManager) "收起" else "添加源",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = glass.textPrimary,
                            )
                        }
                    }
                    if (hasFilter) {
                        Text(
                            text = "重置条件",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentCrimson,
                            modifier = Modifier.clickable(onClick = onResetFilters),
                        )
                    }
                }
            }
        }

        if (showCustomManager) {
            item(key = "explore_custom_manager") {
                Box(modifier = Modifier.padding(bottom = 14.dp)) {
                    CustomRadioStationManagerCard(
                        customStations = state.customStations,
                        subscriptions = state.radioSubscriptions,
                        refreshingSubIds = state.radioRefreshingSubIds,
                        onAddCustomStation = onAddCustomStation,
                        onImportM3uText = onImportM3uText,
                        onAddSubscription = onAddSubscription,
                        onRefreshSubscription = onRefreshSubscription,
                        onRefreshAllSubscriptions = onRefreshAllSubscriptions,
                        onUpdateSubscriptionInterval = onUpdateSubscriptionInterval,
                        onDeleteSubscription = onDeleteSubscription,
                        onClearCustomStations = onClearCustomStations,
                        onCollapse = { showCustomManager = false },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "results_card") {
                GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.Radio, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (state.regionFilter == RegionCode.CUSTOM) "暂未添加自定义电台源" else "没有找到符合条件的电台",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (state.regionFilter == RegionCode.CUSTOM) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (showCustomManager) {
                                    "请在上方填入 M3U 订阅、批量文本或单条流地址"
                                } else {
                                    "点击上方「添加源」或下方按钮导入电台流"
                                },
                                fontSize = 12.sp,
                                color = glass.textSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (state.regionFilter == RegionCode.CUSTOM && !showCustomManager) {
                                Button(
                                    onClick = { showCustomManager = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text("打开导入面板", color = Color.White, fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(onClick = {
                                showCustomManager = false
                                onResetFilters()
                            }) {
                                Text("查看全部频道")
                            }
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filtered,
                key = { _, station -> station.id },
                contentType = { _, _ -> "station_row" },
            ) { idx, station ->
                GlassGroupedRowSurface(
                    isFirst = idx == 0,
                    isLast = idx == filtered.lastIndex,
                    cornerRadius = 24.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StationRowItem(
                        station = station,
                        isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id,
                        status = state.status,
                        isFavorite = station.id in state.favorites,
                        onPlayClick = { onPlayStation(station) },
                        onFavoriteClick = { onToggleFavorite(station.id) },
                        onDetailClick = { onOpenDetail(station) },
                        onDeleteClick = if (station.isCustom) ({ onDeleteCustomStation(station.id) }) else null,
                    )
                }
            }
        }
    }
}

@Composable
fun FavoritesTabScreen(
    state: RadioUiState,
    bottomInsetPadding: PaddingValues,
    onPlayStation: (RadioStation) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenDetail: (RadioStation) -> Unit,
    onExploreClick: () -> Unit,
    onDeleteCustomStation: (String) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val favStations = state.stations.filter { it.id in state.favorites }
    val activeStation = state.currentStation

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = bottomInsetPadding.calculateTopPadding() + 12.dp,
            bottom = bottomInsetPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "fav_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("我的收藏电台", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = glass.textPrimary)
                    Text("已收藏 ${favStations.size} 套频率 · 保存在本机", fontSize = 12.sp, color = glass.textSecondary)
                }
                if (favStations.isNotEmpty()) {
                    Button(
                        onClick = { onPlayStation(favStations.random()) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("随机听", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }

        item(key = "fav_list") {
            if (favStations.isEmpty()) {
                GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(34.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("尚未收藏任何电台", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("轻点电台右侧心形按钮，即可一键加入常听列表", fontSize = 12.sp, color = glass.textSecondary)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onExploreClick,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("去发现全球华语电台", color = Color.White)
                        }
                    }
                }
            } else {
                GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        favStations.forEachIndexed { idx, station ->
                            StationRowItem(
                                station = station,
                                isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id,
                                status = state.status,
                                isFavorite = true,
                                onPlayClick = { onPlayStation(station) },
                                onFavoriteClick = { onToggleFavorite(station.id) },
                                onDetailClick = { onOpenDetail(station) },
                                onDeleteClick = if (station.isCustom) ({ onDeleteCustomStation(station.id) }) else null,
                            )
                            if (idx < favStations.lastIndex) {
                                HorizontalDivider(color = glass.divider)
                            }
                        }
                    }
                }
            }
        }

        if (state.recentStations.isNotEmpty()) {
            item(key = "fav_recents") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("最近收听记录", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                    GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            state.recentStations.forEachIndexed { idx, station ->
                                StationRowItem(
                                    station = station,
                                    isCurrent = state.sourceMode == SourceMode.RADIO && activeStation?.id == station.id,
                                    status = state.status,
                                    isFavorite = station.id in state.favorites,
                                    onPlayClick = { onPlayStation(station) },
                                    onFavoriteClick = { onToggleFavorite(station.id) },
                                    onDetailClick = { onOpenDetail(station) },
                                    onDeleteClick = if (station.isCustom) ({ onDeleteCustomStation(station.id) }) else null,
                                )
                                if (idx < state.recentStations.lastIndex) {
                                    HorizontalDivider(color = glass.divider)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val RADIO_SUBSCRIPTION_INTERVAL_OPTIONS = listOf(
    1 to "每1小时",
    2 to "每2小时",
    4 to "每4小时",
    12 to "每12小时",
    0 to "仅手动",
)

private fun formatRadioRelativeUpdateTime(timestampMs: Long): String {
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

private fun nextRadioIntervalOption(currentHours: Int): Int {
    val idx = RADIO_SUBSCRIPTION_INTERVAL_OPTIONS.indexOfFirst { it.first == currentHours }
    return if (idx < 0) 2 else RADIO_SUBSCRIPTION_INTERVAL_OPTIONS[(idx + 1) % RADIO_SUBSCRIPTION_INTERVAL_OPTIONS.size].first
}

private fun radioIntervalLabel(hours: Int): String =
    RADIO_SUBSCRIPTION_INTERVAL_OPTIONS.firstOrNull { it.first == hours }?.second
        ?: if (hours <= 0) "仅手动" else "每${hours}小时"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomRadioStationManagerCard(
    customStations: List<RadioStation>,
    subscriptions: List<RadioM3uSubscription>,
    refreshingSubIds: Set<String>,
    onAddCustomStation: (String, String, String, String, GenreCategory, Boolean) -> Pair<Boolean, String>,
    onImportM3uText: (String, GenreCategory) -> Int,
    onAddSubscription: (String, String, Int, (Boolean, String) -> Unit) -> Unit,
    onRefreshSubscription: (String, (Boolean, String) -> Unit) -> Unit,
    onRefreshAllSubscriptions: ((Boolean, String) -> Unit) -> Unit,
    onUpdateSubscriptionInterval: (String, Int) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onClearCustomStations: () -> Unit,
    onCollapse: () -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalGlassPalette.current
    var importMode by rememberSaveable { mutableIntStateOf(1) } // 1 = M3U 订阅, 0 = 单条地址, 2 = 文本 / 文件
    var name by rememberSaveable { mutableStateOf("") }
    var streamUrl by rememberSaveable { mutableStateOf("") }
    var frequency by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var selectedGenre by rememberSaveable { mutableStateOf(GenreCategory.POP) }
    var subName by rememberSaveable { mutableStateOf("") }
    var subUrl by rememberSaveable { mutableStateOf("") }
    var subIntervalHours by rememberSaveable { mutableIntStateOf(2) }
    var m3uInput by rememberSaveable { mutableStateOf("") }
    var feedbackOk by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val genreOptions = remember { GenreCategory.entries.filter { it != GenreCategory.ALL } }
    val manualCount = remember(customStations) { customStations.count { it.subscriptionId == null } }

    val m3uFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.onSuccess { text ->
            val count = onImportM3uText(text, selectedGenre)
            if (count > 0) {
                feedbackOk = true
                feedbackMessage = "已成功导入 $count 套自定义电台"
            } else {
                feedbackOk = false
                feedbackMessage = "未在文件中识别到新的有效 http(s) 电台地址"
            }
        }.onFailure {
            feedbackOk = false
            feedbackMessage = "无法读取所选 M3U / TXT 文件"
        }
    }

    fun submitSingle(playAfterAdd: Boolean) {
        val (ok, msg) = onAddCustomStation(name, streamUrl, frequency, city, selectedGenre, playAfterAdd)
        feedbackOk = ok
        feedbackMessage = msg
        if (ok) {
            name = ""
            streamUrl = ""
            frequency = ""
            city = ""
        }
    }

    GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自定义电台与 M3U 导入",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = glass.textPrimary,
                    )
                    Text(
                        text = "支持 M3U 远程自动订阅、批量粘贴 / 选文件与单条音频流添加",
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (subscriptions.isNotEmpty()) {
                        Surface(
                            onClick = {
                                onRefreshAllSubscriptions { ok, msg ->
                                    feedbackOk = ok
                                    feedbackMessage = msg
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = glass.nestedControlFill,
                            border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (refreshingSubIds.isNotEmpty()) {
                                    CircularProgressIndicator(
                                        color = AccentCrimson,
                                        strokeWidth = 1.8.dp,
                                        modifier = Modifier.size(12.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = AccentCrimson,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("同步订阅", fontSize = 11.sp, color = glass.textPrimary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (manualCount > 0) {
                        TextButton(
                            onClick = {
                                onClearCustomStations()
                                feedbackOk = true
                                feedbackMessage = "已清空手添自定义电台（保留订阅源）"
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = AccentCrimson,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("清空手添 ($manualCount)", color = AccentCrimson, fontSize = 11.5.sp)
                        }
                    }
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "收起导入框",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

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
                            feedbackMessage = null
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
                1 -> {
                    Text(
                        text = "添加会自动更新的 .m3u / .m3u8 电台列表订阅，每次刷新都会替换该订阅下的旧台站。",
                        fontSize = 12.sp,
                        color = glass.textSecondary,
                    )
                    OutlinedTextField(
                        value = subName,
                        onValueChange = { subName = it },
                        label = { Text("订阅名称（可选，如 华语高清广播）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = subUrl,
                        onValueChange = { subUrl = it },
                        label = { Text("M3U 订阅地址（http:// 或 https://）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "自动更新频率（启动应用时检查）",
                            fontSize = 12.sp,
                            color = glass.textSecondary,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(RADIO_SUBSCRIPTION_INTERVAL_OPTIONS) { (hours, label) ->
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
                                feedbackOk = false
                                feedbackMessage = "请输入有效的 http:// 或 https:// M3U 订阅地址"
                                return@Button
                            }
                            onAddSubscription(subName, subUrl, subIntervalHours) { ok, msg ->
                                feedbackOk = ok
                                feedbackMessage = msg
                                if (ok) {
                                    subName = ""
                                    subUrl = ""
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        Text("保存订阅并立即拉取", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (subscriptions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "已保存订阅 (${subscriptions.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = glass.textPrimary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            subscriptions.forEach { sub ->
                                RadioSubscriptionRow(
                                    subscription = sub,
                                    isRefreshing = sub.id in refreshingSubIds,
                                    onRefresh = {
                                        onRefreshSubscription(sub.id) { ok, msg ->
                                            feedbackOk = ok
                                            feedbackMessage = msg
                                        }
                                    },
                                    onCycleInterval = {
                                        val next = nextRadioIntervalOption(sub.refreshIntervalHours)
                                        onUpdateSubscriptionInterval(sub.id, next)
                                        feedbackOk = true
                                        feedbackMessage = "「${sub.name}」已设为${radioIntervalLabel(next)}"
                                    },
                                    onDelete = {
                                        onDeleteSubscription(sub.id)
                                        feedbackOk = true
                                        feedbackMessage = "已移除订阅「${sub.name}」及其电台"
                                    },
                                )
                            }
                        }
                    }
                }

                0 -> {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("电台名称（可选，如 私人音乐台）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = streamUrl,
                        onValueChange = { streamUrl = it },
                        label = { Text("直播流地址（https://... 或 http://...）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = frequency,
                            onValueChange = { frequency = it },
                            label = { Text("频率（可选）") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        )
                        OutlinedTextField(
                            value = city,
                            onValueChange = { city = it },
                            label = { Text("城市/备注（可选）") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        genreOptions.forEach { genre ->
                            val active = selectedGenre == genre
                            Surface(
                                onClick = { selectedGenre = genre },
                                shape = RoundedCornerShape(999.dp),
                                color = if (active) AccentCrimson else glass.controlFill,
                                border = BorderStroke(1.dp, if (active) AccentCrimson else glass.controlBorder),
                            ) {
                                Text(
                                    text = genre.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (active) Color.White else glass.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { submitSingle(false) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Text("仅添加", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { submitSingle(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(44.dp),
                        ) {
                            Text("添加并收听", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                else -> {
                    OutlinedTextField(
                        value = m3uInput,
                        onValueChange = { m3uInput = it },
                        label = { Text("粘贴 #EXTM3U 文本、名称,URL 或每行一个地址") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        genreOptions.forEach { genre ->
                            val active = selectedGenre == genre
                            Surface(
                                onClick = { selectedGenre = genre },
                                shape = RoundedCornerShape(999.dp),
                                color = if (active) AccentCrimson else glass.controlFill,
                                border = BorderStroke(1.dp, if (active) AccentCrimson else glass.controlBorder),
                            ) {
                                Text(
                                    text = genre.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (active) Color.White else glass.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val count = onImportM3uText(m3uInput, selectedGenre)
                                if (count > 0) {
                                    m3uInput = ""
                                    feedbackOk = true
                                    feedbackMessage = "成功导入 $count 套电台"
                                } else {
                                    feedbackOk = false
                                    feedbackMessage = "未识别到新的有效 http(s) 电台地址"
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Text("解析导入", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                m3uFilePicker.launch(arrayOf("*/*"))
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("选 M3U 文件", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            feedbackMessage?.let { msg ->
                val okColor = if (glass.isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (feedbackOk == true) okColor else AccentCrimson,
                )
            }
        }
    }
}

@Composable
private fun RadioSubscriptionRow(
    subscription: RadioM3uSubscription,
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
                        text = "${subscription.channelCount} 套电台 · ${formatRadioRelativeUpdateTime(subscription.lastUpdatedAt)}",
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
                            text = radioIntervalLabel(subscription.refreshIntervalHours),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryTabScreen(
    state: RadioUiState,
    bottomInsetPadding: PaddingValues,
    requiredAudioPermission: String,
    hasAudioPermission: () -> Boolean,
    onSelectSubTab: (LibrarySubTab) -> Unit,
    onAudioPermissionResult: (Boolean) -> Unit,
    onScanLocal: () -> Unit,
    onAddLocalFolder: (Uri?) -> Unit,
    onRemoveLocalFolder: (String) -> Unit,
    onAddLocalFiles: (List<Uri>) -> Unit,
    onClearManualFiles: () -> Unit,
    onLocalSearchChange: (String) -> Unit,
    onLocalGroupByChange: (LocalGroupBy) -> Unit,
    onSelectLocalGroupKey: (String?) -> Unit,
    onCycleLocalSortOrder: (TrackSortOrder) -> Unit,
    onPlayLocalTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayRandomLocal: () -> Unit,
    onConnect: (url: String, basePath: String, user: String, pass: String, saveCredentials: Boolean, autoConnect: Boolean, allowCleartextHttp: Boolean) -> Unit,
    onConnectSavedProfile: (SavedWebDavProfile) -> Unit,
    onDeleteSavedProfile: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onWebDavSearchChange: (String) -> Unit,
    onTogglePinFolder: () -> Unit,
    onPlayWebDavRecursive: () -> Unit,
    onDisconnect: () -> Unit,
    onPlayWebDavTrack: (WebDavEntry, List<WebDavEntry>) -> Unit,
    onRequestTrackCover: (AudioTrack) -> Unit,
) {
    val glass = LocalGlassPalette.current
    var serverUrl by rememberSaveable { mutableStateOf(state.webdavSavedUrl) }
    var basePath by rememberSaveable { mutableStateOf(state.webdavSavedPath.ifBlank { "/" }) }
    var username by rememberSaveable { mutableStateOf(state.webdavSavedUser) }
    var password by rememberSaveable { mutableStateOf("") }
    var saveCredentials by rememberSaveable { mutableStateOf(true) }
    var autoConnectOnLaunch by rememberSaveable { mutableStateOf(true) }
    var allowCleartextHttp by rememberSaveable { mutableStateOf(false) }
    var pendingCleartextProfile by remember { mutableStateOf<SavedWebDavProfile?>(null) }

    pendingCleartextProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingCleartextProfile = null },
            title = { Text("使用 HTTP 明文连接？") },
            text = {
                Text(
                    "「${target.name}」使用 http:// 协议，账号密码与音频流量将以明文传输，存在被窃听的风险。" +
                        "仅建议在可信局域网内使用。允许后将记住该选择，之后可直接连接并支持启动时自动连接。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCleartextProfile = null
                        onConnectSavedProfile(target.copy(allowCleartextHttp = true))
                    },
                ) { Text("允许并连接") }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleartextProfile = null }) { Text("取消") }
            },
        )
    }

    LaunchedEffect(state.webdavSavedUrl, state.webdavSavedPath, state.webdavSavedUser) {
        if (state.webdavSavedUrl.isNotBlank() && state.webdavSavedUrl != serverUrl) {
            serverUrl = state.webdavSavedUrl
            basePath = state.webdavSavedPath.ifBlank { "/" }
            username = state.webdavSavedUser
            allowCleartextHttp = false
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onAudioPermissionResult,
    )
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = onAddLocalFolder,
    )
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = onAddLocalFiles,
    )

    val filteredLocal = state.filteredLocalTracks
    val groupBuckets = state.localGroupBuckets
    val showGroupOverview = state.localGroupBy != LocalGroupBy.ALL && state.selectedLocalGroupKey == null
    val filteredWebDav = state.filteredWebDavEntries
    val tracksOnly = state.webdavEntries.filter { !it.isDirectory }
    val totalLocalBytes = remember(state.localTracks) { state.localTracks.sumOf { it.sizeBytes } }
    val activePinnedFolders = remember(state.webdavPinnedFolders, state.activeWebDavProfileId) {
        state.webdavPinnedFolders.filter { it.profileId == state.activeWebDavProfileId }
    }
    val isCurrentFolderPinned = activePinnedFolders.any { it.path == state.webdavCurrentPath }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = bottomInsetPadding.calculateTopPadding() + 12.dp,
            bottom = bottomInsetPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.Top,
    ) {
        item(key = "library_header") {
            Column(
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column {
                    Text("我的曲库", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = glass.textPrimary)
                    Text("本地扫描导入与远程 WebDAV 双源播放", fontSize = 12.sp, color = glass.textSecondary)
                }

                // Segmented Switch: 本地 vs 远程
                GlassInsetPanel(
                    cornerRadius = 16.dp,
                    standalone = true,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LibrarySubTab.entries.forEach { subTab ->
                            val selected = state.librarySubTab == subTab
                            val badgeText = when (subTab) {
                                LibrarySubTab.LOCAL -> if (state.localTracks.isNotEmpty()) " · ${state.localTracks.size}" else ""
                                LibrarySubTab.REMOTE -> if (state.webdavConnection != null) " · 已连" else ""
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(
                                        if (selected) {
                                            Modifier
                                                .background(AccentCrimson.copy(alpha = 0.14f))
                                                .border(
                                                    width = 0.9.dp,
                                                    color = AccentCrimson.copy(alpha = 0.48f),
                                                    shape = RoundedCornerShape(12.dp),
                                                )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { onSelectSubTab(subTab) }
                                    .padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (subTab == LibrarySubTab.LOCAL) {
                                        Icons.Rounded.PhoneAndroid
                                    } else {
                                        Icons.Rounded.CloudQueue
                                    },
                                    contentDescription = null,
                                    tint = if (selected) AccentCrimson else glass.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${subTab.label}$badgeText",
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) AccentCrimson else glass.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.librarySubTab == LibrarySubTab.LOCAL) {
            item(key = "local_control_card") {
                GlassCard(
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(19.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("本地音乐扫描与导入", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            }
                            if (state.localTracks.isNotEmpty()) {
                                Text(
                                    text = "${state.localTracks.size} 首 · ${formatSize(totalLocalBytes)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AccentCrimson,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    if (hasAudioPermission()) {
                                        onScanLocal()
                                    } else {
                                        audioPermissionLauncher.launch(requiredAudioPermission)
                                    }
                                },
                                enabled = !state.localScanning,
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(42.dp),
                            ) {
                                if (state.localScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("扫描中…", color = Color.White, fontSize = 13.sp, maxLines = 1)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (state.localTracks.isEmpty()) "扫描本机" else "重新扫描",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(glass.nestedControlFill)
                                    .border(0.85.dp, glass.nestedControlBorder, RoundedCornerShape(14.dp))
                                    .clickable(enabled = !state.localScanning) {
                                        folderPickerLauncher.launch(null)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = glass.textPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("选目录", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(glass.nestedControlFill)
                                    .border(0.85.dp, glass.nestedControlBorder, RoundedCornerShape(14.dp))
                                    .clickable(enabled = !state.localScanning) {
                                        filePickerLauncher.launch(arrayOf("audio/*", "application/ogg", "application/x-flac"))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("选文件", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                }
                            }
                        }

                        if (state.localFolders.isNotEmpty() || state.localManualFileCount > 0) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.localFolders.forEach { folder ->
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(glass.nestedControlFill)
                                            .border(0.85.dp, glass.nestedControlBorder, RoundedCornerShape(999.dp))
                                            .clickable { onRemoveLocalFolder(folder.uri) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = if (glass.isDark) Color(0xFFF59E0B) else Color(0xFFD97706),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(folder.label, fontSize = 11.5.sp, color = glass.textPrimary, maxLines = 1)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Rounded.Close, contentDescription = "移除目录", tint = glass.textSecondary, modifier = Modifier.size(13.dp))
                                    }
                                }
                                if (state.localManualFileCount > 0) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(glass.nestedControlFill)
                                            .border(0.85.dp, glass.nestedControlBorder, RoundedCornerShape(999.dp))
                                            .clickable { onClearManualFiles() }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("手动导入 ${state.localManualFileCount} 首", fontSize = 11.5.sp, color = glass.textPrimary)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Rounded.Close, contentDescription = "清空手动导入", tint = glass.textSecondary, modifier = Modifier.size(13.dp))
                                    }
                                }
                            }
                        }

                        state.localStatusMessage?.let { msg ->
                            Text(
                                text = msg,
                                fontSize = 11.5.sp,
                                color = glass.textSecondary,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }

            if (state.localTracks.isNotEmpty()) {
                item(key = "local_search_and_shuffle") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassInsetPanel(
                            cornerRadius = 14.dp,
                            standalone = true,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (state.localSearchQuery.isEmpty()) {
                                        Text(
                                            text = "搜索歌名、歌手、目录或格式…",
                                            fontSize = 12.5.sp,
                                            color = glass.textSecondary.copy(alpha = 0.86f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = state.localSearchQuery,
                                        onValueChange = onLocalSearchChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = glass.textPrimary,
                                        ),
                                        cursorBrush = SolidColor(AccentCrimson),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (state.localSearchQuery.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable { onLocalSearchChange("") },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "清空",
                                            tint = glass.textSecondary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                val nextOrder = when (state.localSortOrder) {
                                    TrackSortOrder.TITLE -> TrackSortOrder.ARTIST
                                    TrackSortOrder.ARTIST -> TrackSortOrder.QUALITY_SIZE
                                    TrackSortOrder.QUALITY_SIZE -> TrackSortOrder.DURATION
                                    TrackSortOrder.DURATION -> TrackSortOrder.TITLE
                                }
                                onCycleLocalSortOrder(nextOrder)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = glass.controlFill,
                            border = BorderStroke(0.9.dp, glass.controlBorder),
                            modifier = Modifier.height(40.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(state.localSortOrder.label, fontSize = 11.5.sp, color = glass.textPrimary)
                            }
                        }

                        Surface(
                            onClick = onPlayRandomLocal,
                            shape = RoundedCornerShape(14.dp),
                            color = glass.controlFill,
                            border = BorderStroke(0.9.dp, glass.controlBorder),
                            modifier = Modifier.height(40.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("随机听", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                            }
                        }
                    }
                }

                item(key = "local_group_chips") {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(LocalGroupBy.entries, key = { it.id }) { grp ->
                            val selected = state.localGroupBy == grp
                            Surface(
                                onClick = { onLocalGroupByChange(grp) },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) AccentCrimson else glass.controlFill,
                                border = BorderStroke(0.9.dp, if (selected) AccentCrimson else glass.controlBorder),
                            ) {
                                Text(
                                    text = grp.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) Color.White else glass.textSecondary,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }

                if (state.localGroupBy != LocalGroupBy.ALL && state.selectedLocalGroupKey != null) {
                    item(key = "local_group_back") {
                        GlassCard(
                            cornerRadius = 16.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clickable { onSelectLocalGroupKey(null) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    onClick = { onSelectLocalGroupKey(null) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = AccentCrimson.copy(alpha = 0.14f),
                                    border = BorderStroke(0.9.dp, AccentCrimson.copy(alpha = 0.45f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "返回",
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "返回",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AccentCrimson,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "${state.localGroupBy.label}：${state.selectedLocalGroupKey}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = glass.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${filteredLocal.size} 首",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = glass.textSecondary,
                                )
                            }
                        }
                    }
                }

                if (showGroupOverview) {
                    if (groupBuckets.isEmpty()) {
                        item(key = "local_group_empty") {
                            GlassCard(
                                cornerRadius = 22.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                            ) {
                                Text(
                                    text = "当前分组下没有匹配的歌曲",
                                    modifier = Modifier.padding(24.dp),
                                    fontSize = 13.sp,
                                    color = glass.textSecondary,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = groupBuckets,
                            key = { _, bucket -> "grp_${state.localGroupBy.id}_${bucket.first}" },
                        ) { idx, (groupName, count) ->
                            GlassCard(
                                cornerRadius = 18.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = if (idx == groupBuckets.lastIndex) 14.dp else 8.dp)
                                    .clickable { onSelectLocalGroupKey(groupName) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            imageVector = if (state.localGroupBy == LocalGroupBy.FOLDER) Icons.Rounded.Folder else Icons.Rounded.LibraryMusic,
                                            contentDescription = null,
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = groupName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = glass.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "$count 首",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = glass.textSecondary,
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredLocal.isEmpty()) {
                    item(key = "local_search_empty") {
                        GlassCard(
                            cornerRadius = 22.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("未找到匹配的本地歌曲", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(onClick = { onLocalSearchChange("") }) {
                                    Text("清空搜索条件", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredLocal,
                        key = { _, track -> "local_${track.id}" },
                    ) { idx, track ->
                        val isCurrent = state.sourceMode == SourceMode.LOCAL && state.currentTrack?.id == track.id
                        val isPlaying = isCurrent && state.status == PlaybackStatus.PLAYING
                        val isBuffering = isCurrent && state.status == PlaybackStatus.CONNECTING
                        val coverKey = remember(track.id) { trackCoverCacheKey(track) }
                        val coverBitmap = state.trackCovers[coverKey]

                        LaunchedEffect(track.id, state.autoFetchTrackCovers) {
                            if (coverBitmap == null) {
                                onRequestTrackCover(track)
                            }
                        }

                        GlassCard(
                            active = isCurrent,
                            cornerRadius = 18.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (idx == filteredLocal.lastIndex) 14.dp else 8.dp)
                                .clickable { onPlayLocalTrack(track, filteredLocal) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TrackThumbnailBox(
                                    title = track.title,
                                    coverBitmap = coverBitmap,
                                    isCurrent = isCurrent,
                                    isPlaying = isPlaying,
                                    isBuffering = isBuffering,
                                    fallbackIcon = Icons.Rounded.MusicNote,
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isCurrent) AccentCrimson else glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    val metaParts = buildList {
                                        add(track.artist.ifBlank { "本地音乐" })
                                        if (track.extension.isNotBlank()) add(track.extension)
                                        if (track.durationMs > 0L) add(formatTrackDurationMs(track.durationMs))
                                        if (track.sizeBytes > 0L) add(formatSize(track.sizeBytes))
                                        if (track.folderLabel.isNotBlank()) add(track.folderLabel)
                                    }
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        fontSize = 11.sp,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "local_empty_card") {
                    GlassCard(
                        cornerRadius = 24.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("还没有扫描到本地歌曲", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "点击上方「扫描本机」自动索引设备音频，或通过「选目录 / 选文件」直接添加 FLAC、MP3、WAV、M4A 等本地音乐。",
                                fontSize = 12.sp,
                                color = glass.textSecondary,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }
        } else {
            // Remote WebDAV Section
            if (state.webdavConnection == null) {
                if (state.webdavProfiles.isNotEmpty()) {
                    item(key = "webdav_saved_profiles") {
                        GlassCard(
                            cornerRadius = 22.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("已保存服务器 (Keystore 加密)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                                state.webdavProfiles.forEach { profile ->
                                    GlassInsetPanel(
                                        cornerRadius = 14.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !state.webdavLoading) {
                                                if (profile.serverUrl.trim().startsWith("http://", ignoreCase = true) &&
                                                    !profile.allowCleartextHttp
                                                ) {
                                                    pendingCleartextProfile = profile
                                                } else {
                                                    onConnectSavedProfile(profile)
                                                }
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = profile.name,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = glass.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val protoBadge = if (profile.serverUrl.trim().startsWith("http://", ignoreCase = true)) {
                                                        if (profile.allowCleartextHttp) " · HTTP 明文" else " · HTTP 需确认"
                                                    } else {
                                                        ""
                                                    }
                                                    Text(
                                                        text = "${profile.username.ifBlank { "匿名" }} · 上次路径 ${profile.lastPath}$protoBadge",
                                                        fontSize = 11.sp,
                                                        color = if (protoBadge.isNotEmpty() && !profile.allowCleartextHttp) AccentCrimson else glass.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { onDeleteSavedProfile(profile.id) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除配置", tint = glass.textSecondary, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "webdav_form") {
                    GlassCard(
                        cornerRadius = 24.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Storage, contentDescription = null, tint = AccentCrimson)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("连接远程 WebDAV 服务器", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            }
                            val cacheGb = state.mediaCacheMaxBytes / (1024.0 * 1024.0 * 1024.0)
                            val cacheCapText = if (cacheGb < 1.0) {
                                "${(state.mediaCacheMaxBytes / (1024L * 1024L))} MB"
                            } else {
                                String.format(java.util.Locale.US, "%.0f GB", cacheGb)
                            }
                            Text(
                                text = "直连 NAS / Alist / 网盘无损曲库 · 支持 Keystore 加密保存密码及 $cacheCapText 音频边听边存",
                                fontSize = 11.5.sp,
                                color = glass.textSecondary,
                            )

                            val isCleartextHttpUrl = serverUrl.trim().startsWith("http://", ignoreCase = true)

                            OutlinedTextField(
                                value = serverUrl,
                                onValueChange = { nextUrl ->
                                    if (nextUrl.trim().lowercase() != serverUrl.trim().lowercase()) {
                                        allowCleartextHttp = false
                                    }
                                    serverUrl = nextUrl
                                },
                                label = { Text("服务器地址 (推荐 https://nas.example.com:5006)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = basePath,
                                onValueChange = { basePath = it },
                                label = { Text("音乐根目录路径 (默认 /)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("账号") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("密码 / 应用专用密码") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (isCleartextHttpUrl) {
                                GlassInsetPanel(
                                    cornerRadius = 14.dp,
                                    standalone = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Icon(
                                                imageVector = Icons.Rounded.Warning,
                                                contentDescription = null,
                                                tint = Color(0xFFF59E0B),
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .padding(top = 1.dp),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "安全警告：http:// 为明文传输协议，WebDAV 账号密码与音频流量存在窃听风险。公网环境强烈建议改用 https://，仅在可信局域网内手动开启下方授权。",
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                color = glass.textPrimary,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "允许 HTTP 明文传输凭据",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (allowCleartextHttp) Color(0xFFF59E0B) else glass.textPrimary,
                                            )
                                            Switch(
                                                checked = allowCleartextHttp,
                                                onCheckedChange = { allowCleartextHttp = it },
                                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentCrimson),
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Android Keystore 加密保存密码", fontSize = 12.sp, color = glass.textPrimary)
                                Switch(
                                    checked = saveCredentials,
                                    onCheckedChange = { saveCredentials = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentCrimson),
                                )
                            }

                            if (saveCredentials) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("下次启动自动恢复连接", fontSize = 12.sp, color = glass.textSecondary)
                                    Switch(
                                        checked = autoConnectOnLaunch,
                                        onCheckedChange = { autoConnectOnLaunch = it },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentCrimson),
                                    )
                                }
                            }

                            if (state.webdavError != null) {
                                Text(state.webdavError, fontSize = 12.sp, color = AccentCrimson)
                            }

                            Button(
                                onClick = {
                                    onConnect(
                                        serverUrl,
                                        basePath,
                                        username,
                                        password,
                                        saveCredentials,
                                        autoConnectOnLaunch,
                                        allowCleartextHttp,
                                    )
                                },
                                enabled = !state.webdavLoading && serverUrl.isNotBlank() && (!isCleartextHttpUrl || allowCleartextHttp),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                            ) {
                                if (state.webdavLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("正在握手验证…", color = Color.White)
                                } else {
                                    Text(
                                        text = if (isCleartextHttpUrl && !allowCleartextHttp) {
                                            "请先确认 HTTP 明文风险或改用 HTTPS"
                                        } else {
                                            "连接并浏览远程曲库"
                                        },
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "webdav_connected_bar") {
                    GlassCard(
                        cornerRadius = 20.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = if (glass.isDark) Color(0xFF10B981) else Color(0xFF059669),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.webdavConnection.serverUrl,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val isCleartextConn = state.webdavConnection.serverUrl.trim().startsWith("http://", ignoreCase = true)
                                    Text(
                                        text = "当前路径: ${state.webdavCurrentPath}${if (isCleartextConn) " · HTTP 明文" else ""}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = if (isCleartextConn) Color(0xFFF59E0B) else glass.textSecondary,
                                        maxLines = 1,
                                    )
                                }
                                IconButton(onClick = onTogglePinFolder) {
                                    Icon(
                                        imageVector = if (isCurrentFolderPinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = if (isCurrentFolderPinned) "取消收藏目录" else "收藏当前目录",
                                        tint = if (isCurrentFolderPinned) AccentCrimson else glass.textSecondary,
                                    )
                                }
                                IconButton(onClick = { onNavigate(state.webdavCurrentPath) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = glass.textPrimary)
                                }
                                OutlinedButton(onClick = onDisconnect, shape = RoundedCornerShape(12.dp)) {
                                    Text("断开", fontSize = 12.sp)
                                }
                            }

                            val webdavParentPath = if (state.webdavCurrentPath != "/") {
                                val clean = state.webdavCurrentPath.trim('/').substringBeforeLast('/', "")
                                if (clean.isEmpty()) "/" else "/$clean/"
                            } else null

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (webdavParentPath != null) {
                                    OutlinedButton(
                                        onClick = { onNavigate(webdavParentPath) },
                                        enabled = !state.webdavLoading,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp),
                                        modifier = Modifier.height(38.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "返回上级",
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("返回上级", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                    }
                                }
                                Button(
                                    onClick = onPlayWebDavRecursive,
                                    enabled = !state.webdavQueueBuilding && !state.webdavLoading,
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp),
                                ) {
                                    if (state.webdavQueueBuilding) {
                                        CircularProgressIndicator(modifier = Modifier.size(15.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("正在汇总子目录曲目…", color = Color.White, fontSize = 12.sp)
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("播放本目录及子目录全部", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            if (state.webdavError != null) {
                                Text(
                                    text = state.webdavError,
                                    fontSize = 11.5.sp,
                                    color = AccentCrimson,
                                )
                            }

                            if (activePinnedFolders.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(activePinnedFolders, key = { "${it.profileId}_${it.path}" }) { pin ->
                                        val isHere = pin.path == state.webdavCurrentPath
                                        Surface(
                                            onClick = { onNavigate(pin.path) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (isHere) AccentCrimson.copy(alpha = 0.16f) else glass.nestedControlFill,
                                            border = BorderStroke(
                                                0.85.dp,
                                                if (isHere) AccentCrimson.copy(alpha = 0.55f) else glass.nestedControlBorder,
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(12.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(pin.label, fontSize = 11.sp, color = glass.textPrimary, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.webdavCurrentPath != "/") {
                    item(key = "webdav_up") {
                        val clean = state.webdavCurrentPath.trim('/').substringBeforeLast('/', "")
                        val parent = if (clean.isEmpty()) "/" else "/$clean/"
                        GlassCard(
                            cornerRadius = 16.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clickable { onNavigate(parent) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = AccentCrimson)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("返回上级目录", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                            }
                        }
                    }
                }

                if (!state.webdavLoading && (state.webdavEntries.size >= 6 || state.webdavSearchQuery.isNotEmpty())) {
                    item(key = "webdav_search_bar") {
                        GlassInsetPanel(
                            cornerRadius = 14.dp,
                            standalone = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .height(40.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (state.webdavSearchQuery.isEmpty()) {
                                        Text(
                                            text = "搜索当前目录文件夹或曲目…",
                                            fontSize = 12.5.sp,
                                            color = glass.textSecondary.copy(alpha = 0.86f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = state.webdavSearchQuery,
                                        onValueChange = onWebDavSearchChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = glass.textPrimary,
                                        ),
                                        cursorBrush = SolidColor(AccentCrimson),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (state.webdavSearchQuery.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable { onWebDavSearchChange("") },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "清空",
                                            tint = glass.textSecondary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.webdavLoading) {
                    item(key = "webdav_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = AccentCrimson)
                        }
                    }
                } else if (state.webdavEntries.isEmpty()) {
                    item(key = "webdav_empty") {
                        GlassCard(
                            cornerRadius = 22.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                        ) {
                            Text(
                                text = "此目录下没有子文件夹或受支持的音频文件",
                                modifier = Modifier.padding(24.dp),
                                color = glass.textSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                } else if (filteredWebDav.isEmpty()) {
                    item(key = "webdav_search_empty") {
                        GlassCard(
                            cornerRadius = 22.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(26.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("当前目录未找到匹配项目", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(onClick = { onWebDavSearchChange("") }) {
                                    Text("清空搜索条件", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredWebDav,
                        key = { _, entry -> "wd_${entry.id}" },
                    ) { idx, entry ->
                        val isPlayingTrack = !entry.isDirectory &&
                            state.sourceMode == SourceMode.WEBDAV &&
                            state.currentTrack?.id == entry.id
                        val isPlaying = isPlayingTrack && state.status == PlaybackStatus.PLAYING
                        val isBuffering = isPlayingTrack && state.status == PlaybackStatus.CONNECTING

                        val trackObj = remember(entry.id) {
                            if (entry.isDirectory) null else entry.toAudioTrack()
                        }
                        val coverKey = remember(trackObj?.id) {
                            trackObj?.let { trackCoverCacheKey(it) }
                        }
                        val coverBitmap = coverKey?.let { state.trackCovers[it] }

                        if (trackObj != null) {
                            LaunchedEffect(trackObj.id, state.autoFetchTrackCovers) {
                                if (coverBitmap == null) {
                                    onRequestTrackCover(trackObj)
                                }
                            }
                        }

                        GlassCard(
                            active = isPlayingTrack,
                            cornerRadius = 18.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (idx == filteredWebDav.lastIndex) 14.dp else 8.dp)
                                .clickable {
                                    if (entry.isDirectory) onNavigate(entry.path)
                                    else onPlayWebDavTrack(entry, tracksOnly)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (entry.isDirectory) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(glass.nestedControlFill)
                                            .border(0.85.dp, glass.nestedControlBorder, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = if (glass.isDark) Color(0xFFF59E0B) else Color(0xFFD97706),
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                } else {
                                    TrackThumbnailBox(
                                        title = entry.title,
                                        coverBitmap = coverBitmap,
                                        isCurrent = isPlayingTrack,
                                        isPlaying = isPlaying,
                                        isBuffering = isBuffering,
                                        fallbackIcon = Icons.Rounded.AudioFile,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (entry.isDirectory) entry.name else entry.title,
                                        fontSize = 14.sp,
                                        fontWeight = if (entry.isDirectory) FontWeight.Medium else FontWeight.SemiBold,
                                        color = if (isPlayingTrack) AccentCrimson else glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!entry.isDirectory) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${entry.extension} · ${formatSize(entry.sizeBytes)}" +
                                                if (entry.artist.isNotBlank()) " · ${entry.artist}" else "",
                                            fontSize = 11.sp,
                                            color = glass.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackThumbnailBox(
    title: String,
    coverBitmap: ImageBitmap?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isCurrent) AccentCrimson.copy(alpha = 0.16f)
                else glass.nestedControlFill
            )
            .border(
                width = 0.85.dp,
                color = if (isCurrent) AccentCrimson.copy(alpha = 0.6f) else glass.nestedControlBorder,
                shape = RoundedCornerShape(12.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        isBuffering -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                        isPlaying -> Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "暂停",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        } else {
            when {
                isBuffering -> CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    color = AccentCrimson,
                    strokeWidth = 2.dp,
                )
                isPlaying -> Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = "暂停",
                    tint = AccentCrimson,
                    modifier = Modifier.size(20.dp),
                )
                isCurrent -> Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "播放",
                    tint = AccentCrimson,
                    modifier = Modifier.size(21.dp),
                )
                else -> Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = AccentCrimson,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun GlassActionSquareButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(glass.nestedControlFill)
            .border(width = 0.85.dp, color = glass.nestedControlBorder, shape = CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun formatTrackDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).toInt().coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.US, "%02d:%02d", m, s)
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "未知大小"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb) else "${bytes / 1024} KB"
}
