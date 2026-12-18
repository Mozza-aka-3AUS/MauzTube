package com.mauztube.ui.channel

import com.mauztube.util.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import com.mauztube.data.model.ChannelDetails
import com.mauztube.data.model.ContentItem
import com.mauztube.data.model.Paged
import com.mauztube.data.model.PlaylistItem
import com.mauztube.data.repository.ChannelCollectionsRepository
import com.mauztube.ui.components.PINNED_ROW_KEY
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.mauztube.data.model.VideoItem
import com.mauztube.data.repository.SubscriptionRepository
import com.mauztube.data.repository.YouTubeRepository
import com.mauztube.ui.components.ContentList
import com.mauztube.ui.components.PagedListController
import com.mauztube.ui.navigation.ChannelRoute
import com.mauztube.util.Format
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChannelViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repo: YouTubeRepository,
    private val subscriptions: SubscriptionRepository,
    private val channelCollections: ChannelCollectionsRepository,
) : ViewModel() {

    private val url = savedState.toRoute<ChannelRoute>().url

    private val _header = MutableStateFlow<ChannelDetails?>(null)
    val header: StateFlow<ChannelDetails?> = _header

    val subscribed: StateFlow<Boolean> = subscriptions.isSubscribed(url)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // Il primo caricamento recupera intestazione + prima pagina della tab "Video".
    val videos = PagedListController<VideoItem>(viewModelScope) {
        val details = repo.channel(url)
        _header.value = details
        withChannelInfo(details.videos, details)
    }

    /**
     * Nella tab "Video" di un canale YouTube non ripete avatar (e a volte nome) del canale per
     * ogni video: si usano quelli dell'intestazione, anche per le pagine successive.
     */
    private fun withChannelInfo(page: Paged<VideoItem>, ch: ChannelDetails): Paged<VideoItem> = Paged(
        page.items.map { v ->
            v.copy(
                uploaderAvatarUrl = v.uploaderAvatarUrl ?: ch.avatarUrl,
                uploaderName = v.uploaderName.ifBlank { ch.name },
                uploaderUrl = v.uploaderUrl ?: ch.url,
            )
        },
        page.loadNext?.let { next -> { withChannelInfo(next(), ch) } },
    )

    // Le altre schede si caricano solo alla prima apertura.
    private val live = PagedListController<VideoItem>(viewModelScope) {
        val h = loadedHeader()
        h.live?.let { withChannelInfo(it(), h) } ?: Paged(emptyList(), null)
    }
    private val playlists = PagedListController<PlaylistItem>(viewModelScope) {
        loadedHeader().playlists?.invoke() ?: Paged(emptyList(), null)
    }
    private val collections = PagedListController<PlaylistItem>(viewModelScope) {
        channelCollections.collections(loadedHeader().id)
    }
    private val opened = mutableSetOf(ChannelTab.VIDEOS)

    val tab: StateFlow<ChannelTab> = savedState.getStateFlow("tab", ChannelTab.VIDEOS)

    private suspend fun loadedHeader(): ChannelDetails = _header.filterNotNull().first()

    fun controller(tab: ChannelTab): PagedListController<out ContentItem> = when (tab) {
        ChannelTab.VIDEOS -> videos
        ChannelTab.LIVE -> live
        ChannelTab.PLAYLISTS -> playlists
        ChannelTab.COLLECTIONS -> collections
    }

    fun select(tab: ChannelTab) {
        savedState["tab"] = tab
        if (opened.add(tab)) controller(tab).refresh()
    }

    init {
        videos.refresh()
        select(tab.value)
    }

    fun toggleSubscription() {
        val h = _header.value ?: return
        viewModelScope.launch(com.mauztube.util.SafeHandler) {
            if (subscribed.value) subscriptions.unsubscribe(url)
            else subscriptions.subscribe(url, h.name, h.avatarUrl)
        }
    }
}

/** Schede della pagina di un canale, come su YouTube (gli Shorts restano esclusi). */
enum class ChannelTab { VIDEOS, LIVE, PLAYLISTS, COLLECTIONS }

private val ChannelTab.label: String
    get() = when (this) {
        ChannelTab.VIDEOS -> tr("Videos", "Video")
        ChannelTab.LIVE -> tr("Live", "Live")
        ChannelTab.PLAYLISTS -> tr("Playlists", "Playlist")
        ChannelTab.COLLECTIONS -> tr("Collections", "Raccolte")
    }

private val ChannelTab.emptyMessage: String
    get() = when (this) {
        ChannelTab.VIDEOS -> tr("No videos", "Nessun video")
        ChannelTab.LIVE -> tr("No live streams", "Nessuna live")
        ChannelTab.PLAYLISTS -> tr("No public playlists", "Nessuna playlist pubblica")
        ChannelTab.COLLECTIONS -> tr("This channel has no collections", "Questo canale non ha raccolte")
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    onBack: () -> Unit,
    onVideo: (String) -> Unit,
    onPlaylist: (PlaylistItem) -> Unit,
    vm: ChannelViewModel = hiltViewModel(),
) {
    val header by vm.header.collectAsStateWithLifecycle()
    val subscribed by vm.subscribed.collectAsStateWithLifecycle()
    val selected by vm.tab.collectAsStateWithLifecycle()
    // Senza intestazione (caricamento, errore) c'è solo la prima scheda, con il suo "Riprova".
    val tab = if (header == null) ChannelTab.VIDEOS else selected
    val controller = vm.controller(tab)
    val state by controller.state.collectAsStateWithLifecycle()
    // Ogni scheda ricorda a che punto era.
    val lists = ChannelTab.entries.associateWith { androidx.compose.foundation.lazy.rememberLazyListState() }
    val listState = lists.getValue(tab)

    // Telecomando: cambiando contenuto la lista si ricrea e la selezione deve restare sulla scheda.
    val isTv = com.mauztube.ui.components.LocalIsTv.current
    val keepFocus = androidx.compose.runtime.remember { booleanArrayOf(false) }

    fun open(target: ChannelTab) {
        if (target == tab) return
        keepFocus[0] = isTv
        // Cambiando scheda l'intestazione non deve ricomparire né sparire di colpo.
        val to = lists.getValue(target)
        val headerGone = listState.firstVisibleItemIndex > 0
        if (!headerGone) to.requestScrollToItem(0, listState.firstVisibleItemScrollOffset)
        else if (to.firstVisibleItemIndex == 0) to.requestScrollToItem(1)
        vm.select(target)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(header?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Indietro")) }
                },
            )
        },
    ) { padding ->
        ContentList(
            state = state,
            onVideo = { onVideo(it.id) },
            onChannel = {},
            onPlaylist = onPlaylist,
            onLoadMore = controller::loadMore,
            onRetry = controller::refresh,
            listState = listState,
            modifier = Modifier.padding(padding),
            emptyMessage = tab.emptyMessage,
            header = header?.let { h ->
                {
                    item(key = "header") {
                        ChannelHeader(h, subscribed, vm::toggleSubscription)
                    }
                    stickyHeader(key = PINNED_ROW_KEY) {
                        val tabs = ChannelTab.entries.filter {
                            (it != ChannelTab.LIVE || h.live != null) && (it != ChannelTab.PLAYLISTS || h.playlists != null)
                        }
                        val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            if (!keepFocus[0]) return@LaunchedEffect
                            kotlinx.coroutines.yield()
                            runCatching { focus.requestFocus() }
                            // Si ripete quando, finito il caricamento, arriva la lista vera.
                            if (!controller.state.value.loading) keepFocus[0] = false
                        }
                        ChannelTabs(tabs, tab, focus, ::open)
                    }
                    // Tra le schede e la prima copertina lo stesso spazio dei lati dello schermo.
                    item(key = "tabs-gap") {
                        androidx.compose.foundation.layout.Spacer(Modifier.height(com.mauztube.ui.components.thumbGapExtra()))
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelTabs(tabs: List<ChannelTab>, selected: ChannelTab, focus: androidx.compose.ui.focus.FocusRequester, onSelect: (ChannelTab) -> Unit) {
    androidx.compose.material3.SecondaryScrollableTabRow(
        selectedTabIndex = tabs.indexOf(selected).coerceAtLeast(0),
        edgePadding = 4.dp,
        minTabWidth = 72.dp,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        tabs.forEach { t ->
            androidx.compose.material3.Tab(
                selected = t == selected,
                onClick = { onSelect(t) },
                modifier = if (t == selected) Modifier.focusRequester(focus) else Modifier,
                text = { Text(t.label, maxLines = 1) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChannelHeader(h: ChannelDetails, subscribed: Boolean, onToggle: () -> Unit) {
    Column {
        if (h.bannerUrl != null) {
            AsyncImage(
                model = h.bannerUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(6f),
            )
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = h.avatarUrl,
                contentDescription = null,
                modifier = Modifier.size(64.dp).clip(CircleShape).background(Color.Gray),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                if (h.subscriberCount >= 0) {
                    Text(tr("${Format.count(h.subscriberCount)} subscribers", "${Format.count(h.subscriberCount)} iscritti"), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (subscribed) OutlinedButton(onClick = onToggle) { Text(tr("Subscribed", "Iscritto")) }
            else Button(onClick = onToggle) { Text(tr("Subscribe", "Iscriviti")) }
        }
    }
}
