package com.mauztube.ui.components

import com.mauztube.util.tr

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mauztube.data.model.ChannelItem
import com.mauztube.data.model.ContentItem
import com.mauztube.data.model.PlaylistItem
import com.mauztube.data.model.VideoItem
import com.mauztube.data.model.VideoPreviews
import com.mauztube.ui.theme.AppIcons
import com.mauztube.ui.theme.BrandRed
import com.mauztube.util.Format
import com.mauztube.util.Share
import com.mauztube.util.YouTubeText

private val ThumbRadius = 12.dp
private val ThumbShape = RoundedCornerShape(ThumbRadius)
/** Margine sopra e sotto ogni scheda video. */
private val CardVerticalPadding = 8.dp

/**
 * Lista in cui le copertine, scorrendo sotto la barra in alto, restano con gli angoli superiori
 * arrotondati invece di essere tagliate dritte. Null = taglio normale.
 */
private val LocalRoundUnderBar = androidx.compose.runtime.staticCompositionLocalOf<LazyListState?> { null }

/** Chiave della riga che resta fissata in cima a una lista (stickyHeader). */
const val PINNED_ROW_KEY = "pinned-row"

/**
 * Spazio tra la barra in alto (o la riga fissata) e il bordo arrotondato delle copertine: uguale
 * al margine laterale delle schede, sia da fermi sia durante lo scorrimento.
 */
@Composable
fun thumbGapUnderBar(): androidx.compose.ui.unit.Dp = if (windowSize().widthDp >= 600f) 16.dp else 12.dp

/**
 * Spazio da aggiungere sotto la barra (o sotto la riga fissata) perché la prima copertina parta
 * già alla distanza [thumbGapUnderBar]: le schede hanno solo [CardVerticalPadding] sopra.
 */
@Composable
fun thumbGapExtra(): androidx.compose.ui.unit.Dp = thumbGapUnderBar() - CardVerticalPadding

/**
 * Le copertine delle schede in [content], scorrendo sotto la barra in alto, restano arrotondate e
 * staccate dalla barra. Le voci della lista devono avere come chiave l'indirizzo del video.
 */
@Composable
fun RoundThumbsUnderBar(listState: LazyListState, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalRoundUnderBar provides listState, content = content)
}

/** Rettangolo arrotondato a cui la barra ha già coperto i primi [covered] pixel. */
private data class CoveredThumbShape(val covered: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val top = covered.coerceIn(0f, size.height)
        val r = minOf(with(density) { ThumbRadius.toPx() }, (size.height - top) / 2)
        return androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(
                0f, top, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r),
            )
        )
    }
}

/** Ritaglio della copertina. La posizione si legge in fase di disegno: scorrere non ricompone. */
@Composable
private fun Modifier.clipThumb(key: Any): Modifier {
    val list = LocalRoundUnderBar.current ?: return clip(ThumbShape)
    val gap = thumbGapUnderBar()
    val hidden = remember(list, key) {
        androidx.compose.runtime.derivedStateOf {
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key }
            // Una riga fissata in cima (le schede del canale) copre la lista come la barra.
            val pinned = info.visibleItemsInfo.firstOrNull { it.key == PINNED_ROW_KEY }
            val edge = maxOf(info.viewportStartOffset, pinned?.let { it.offset + it.size } ?: Int.MIN_VALUE)
            // Anche negativo: la copertina va ritagliata già quando entra nello spazio sotto la barra.
            if (item == null) Int.MIN_VALUE else edge - item.offset
        }
    }
    return graphicsLayer {
        val h = hidden.value
        // Il bordo arrotondato resta a [gap] dalla barra: la copertina inizia dopo il margine
        // superiore della scheda, quindi si taglia a (barra + gap) − (inizio scheda + margine).
        shape = CoveredThumbShape(if (h == Int.MIN_VALUE) 0f else (h - CardVerticalPadding.toPx() + gap.toPx()).coerceAtLeast(0f))
        clip = true
    }
}

@Composable
fun VideoCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    extraLine: String? = null,
    /** Mostra l'icona "Aggiungi in coda" direttamente sulla card (es. "Prossimi video"). */
    showQueueButton: Boolean = false,
) {
    // Schermi larghi (orizzontale, pieghevoli, tablet): riga con miniatura a sinistra,
    // così una card non occupa più dell'intero schermo in altezza.
    val screenW = windowSize().widthDp
    // Ripple + affondamento creati solo al primo tocco (vedi PressScaleIndication).
    val press = Modifier.clickable(interactionSource = null, indication = PressScaleIndication, onClick = onClick)
    if (screenW >= 600f) {
        Row(
            modifier.fillMaxWidth().then(press).padding(horizontal = 16.dp, vertical = CardVerticalPadding),
            verticalAlignment = Alignment.Top,
        ) {
            VideoThumb(video, progress, Modifier.width((screenW * 0.32f).coerceIn(220f, 360f).dp))
            Spacer(Modifier.width(14.dp))
            VideoInfo(video, extraLine, showQueueButton, showAvatar = false, Modifier.weight(1f))
        }
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .then(press)
            .padding(horizontal = 12.dp, vertical = CardVerticalPadding)
    ) {
        VideoThumb(video, progress, Modifier.fillMaxWidth())
        VideoInfo(video, extraLine, showQueueButton, showAvatar = true, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun VideoThumb(video: VideoItem, progress: Float?, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clipThumb(video.url)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        VideoCover(video.thumbnailUrl, video.id, Modifier.fillMaxSize())
        val badge = if (video.isLive) "LIVE" else Format.duration(video.durationSeconds)
        if (badge.isNotEmpty()) {
            Text(
                badge,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(
                        if (video.isLive) BrandRed else Color.Black.copy(alpha = 0.78f),
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (progress != null && progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Gray.copy(alpha = 0.6f)))
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(4.dp).background(BrandRed)
            )
        }
    }
}

@Composable
private fun VideoInfo(video: VideoItem, extraLine: String?, showQueueButton: Boolean, showAvatar: Boolean, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        if (showAvatar) {
            ChannelAvatar(video.uploaderAvatarUrl, video.uploaderUrl, video.id, video.uploaderName, 36)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                video.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = remember(video) {
                val views = video.viewText?.let(YouTubeText::views) ?: Format.views(video.viewCount)
                listOf(video.uploaderName, views, YouTubeText.date(video.textualUploadDate.orEmpty()))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            Row(Modifier.padding(top = if (showAvatar) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Schermi larghi: foto piccola accanto al nome (sui telefoni è a sinistra del titolo).
                if (!showAvatar) {
                    ChannelAvatar(video.uploaderAvatarUrl, video.uploaderUrl, video.id, video.uploaderName, 24)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (extraLine != null) {
                Text(
                    extraLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (showQueueButton) {
            val actions = LocalVideoActions.current
            IconButton(onClick = { actions?.enqueue(video) }, modifier = Modifier.size(36.dp)) {
                Icon(AppIcons.AddToQueue, tr("Add to queue", "Aggiungi in coda"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        VideoMenu(video)
    }
}

/**
 * Copertina di un video, sempre presente. Alcuni video arrivano senza indirizzo della
 * miniatura (o con un indirizzo firmato ormai scaduto): in quei casi si usa la miniatura
 * standard di YouTube, che esiste per ogni video (`i.ytimg.com/vi/<id>/hqdefault.jpg`),
 * subito se l'indirizzo manca oppure al primo errore di caricamento.
 *
 * Decodifica di default a 640×360: le miniature sorgente sono ≤ 480 px di altezza, quindi
 * ingrandirle non aggiunge dettaglio ma costa memoria e lavoro durante lo scorrimento.
 */
@Composable
fun VideoCover(url: String?, videoId: String?, modifier: Modifier = Modifier, width: Int = 640, height: Int = 360) {
    val fallback = videoId?.takeIf { it.isNotBlank() }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
    var useFallback by remember(url, videoId) { mutableStateOf(url.isNullOrBlank()) }
    val data = (if (useFallback) fallback else url) ?: return
    val context = LocalContext.current
    val request = remember(data, width, height) {
        coil3.request.ImageRequest.Builder(context).data(data).size(width, height).build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        onError = { if (!useFallback && fallback != null) useFallback = true },
    )
}

/** Menu ⋮ della card: Guarda più tardi e Condividi. */
@Composable
fun VideoMenu(video: VideoItem) {
    val actions = LocalVideoActions.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.MoreVert, tr("More", "Altro"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (actions != null) {
                val saved = video.id in actions.watchLaterIds.collectAsState().value
                DropdownMenuItem(
                    text = { Text(if (saved) tr("Remove from Watch later", "Rimuovi da Guarda più tardi") else tr("Save to Watch later", "Salva in Guarda più tardi")) },
                    leadingIcon = { Icon(AppIcons.WatchLater, null) },
                    onClick = { open = false; actions.toggleWatchLater(video) },
                )
            }
            if (actions != null) {
                DropdownMenuItem(
                    text = { Text(tr("Play next", "Riproduci dopo")) },
                    leadingIcon = { Icon(AppIcons.PlayNext, null) },
                    onClick = { open = false; actions.playNext(video) },
                )
                DropdownMenuItem(
                    text = { Text(tr("Add to queue", "Aggiungi alla coda")) },
                    leadingIcon = { Icon(AppIcons.AddToQueue, null) },
                    onClick = { open = false; actions.enqueue(video) },
                )
                DropdownMenuItem(
                    text = { Text(tr("Save to playlist", "Salva in playlist")) },
                    leadingIcon = { Icon(AppIcons.PlaylistAdd, null) },
                    onClick = { open = false; actions.saveToPlaylist(video) },
                )
            }
            DropdownMenuItem(
                text = { Text(tr("Share", "Condividi")) },
                leadingIcon = { Icon(Icons.Default.Share, null) },
                onClick = { open = false; Share.video(context, video.title, video.id) },
            )
        }
    }
}

/**
 * Foto del canale di un video. Se la lista da cui arriva il video non la contiene (o non esiste
 * più) la si prende dalla rubrica [com.mauztube.data.repository.ChannelAvatars], che la cerca
 * solo per i video che restano sullo schermo: scorrendo veloce non parte nessuna richiesta.
 */
@Composable
fun ChannelAvatar(url: String?, channelUrl: String?, videoId: String?, name: String, sizeDp: Int) {
    val avatars = com.mauztube.data.repository.ChannelAvatars
    val key = remember(channelUrl, videoId) { avatars.keyOf(channelUrl, videoId) }
    if (key == null) { Avatar(url, name, sizeDp); return }
    var broken by remember(url) { mutableStateOf(false) }
    val given = url?.takeIf { it.isNotBlank() && !broken }
    val found by remember(key) { avatars.observe(key) }
    androidx.compose.runtime.LaunchedEffect(key, given, found == null) {
        if (given != null) avatars.learn(key, given)
        else if (found == null) {
            kotlinx.coroutines.delay(150)
            avatars.request(key)
        }
    }
    val shown = given ?: found
    Avatar(shown, name, sizeDp, onMissing = {
        if (given != null) broken = true
        if (shown != null) avatars.refresh(key, shown)
    })
}

/** @param onMissing l'immagine non esiste più sul server (non chiamato per errori di rete). */
@Composable
fun Avatar(url: String?, name: String, sizeDp: Int, onMissing: (() -> Unit)? = null) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().trimStart('@').take(1).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (url != null) {
            // Gli avatar sono piccoli: decodifica alla loro dimensione reale.
            val context = LocalContext.current
            val px = with(androidx.compose.ui.platform.LocalDensity.current) { sizeDp.dp.roundToPx() }
            val request = remember(url, px) { coil3.request.ImageRequest.Builder(context).data(url).size(px, px).build() }
            AsyncImage(
                model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onError = { e ->
                    val code = (e.result.throwable as? coil3.network.HttpException)?.response?.code
                    if (code == 404 || code == 410) onMissing?.invoke()
                },
            )
        }
    }
}

@Composable
fun ChannelRow(channel: ChannelItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(channel.avatarUrl, channel.name, 64)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (channel.subscriberCount >= 0) {
                Text(
                    tr("${Format.count(channel.subscriberCount)} subscribers", "${Format.count(channel.subscriberCount)} iscritti"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Playlist pubblica: copertina a sinistra con il numero di video, titolo e autore. */
@Composable
fun PlaylistCard(playlist: PlaylistItem, onClick: () -> Unit) {
    val screenW = windowSize().widthDp
    val wide = screenW >= 600f
    Row(
        Modifier.fillMaxWidth()
            .clickable(interactionSource = null, indication = PressScaleIndication, onClick = onClick)
            .padding(horizontal = if (wide) 16.dp else 12.dp, vertical = CardVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(if (wide) (screenW * 0.32f).coerceIn(220f, 360f).dp else 160.dp).aspectRatio(16f / 9f)
                .clipThumb(playlist.url).background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            VideoCover(playlist.thumbnailUrl, null, Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(AppIcons.Queue, null, tint = Color.White, modifier = Modifier.size(14.dp))
                playlist.countText?.let { Text(it, color = Color.White, style = MaterialTheme.typography.labelMedium) }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(playlist.kind ?: tr("Playlist", "Playlist"), playlist.uploaderName).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

// ---------------- Stati di caricamento ----------------

/** Scheletro animato: dà subito la forma della pagina mentre i dati arrivano. */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, count: Int = 4) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "alpha",
    )
    val color = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier.fillMaxSize().alpha(alpha)) {
        repeat(count) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(ThumbShape).background(color))
                Row(Modifier.padding(top = 10.dp)) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(color))
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(color))
                    }
                }
            }
        }
    }
}

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageView(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionLabel: String = tr("Retry", "Riprova"),
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
        }
        Text(
            message,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onAction != null) {
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** Lista di contenuti con paginazione infinita e stati di caricamento/errore. */
@Composable
fun ContentList(
    state: ListUiState<out ContentItem>,
    onVideo: (VideoItem) -> Unit,
    onChannel: (ChannelItem) -> Unit,
    onPlaylist: (PlaylistItem) -> Unit = {},
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String = tr("Nothing here", "Nessun contenuto"),
    header: (LazyListScope.() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    if (state.items.isEmpty()) {
        when {
            state.loading -> if (header != null) {
                LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = com.mauztube.ui.components.dockAwareBottom())) {
                    header()
                    item { SkeletonList(Modifier.height(900.dp), count = 3) }
                }
            } else SkeletonList(modifier)
            state.error != null && header != null -> LazyColumn(modifier.fillMaxSize(), state = listState) {
                header()
                item { MessageView(tr("Error: ${state.error}", "Errore: ${state.error}"), Modifier.height(240.dp), onAction = onRetry) }
            }
            state.error != null -> MessageView(tr("Error: ${state.error}", "Errore: ${state.error}"), modifier, onAction = onRetry)
            header != null -> LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = com.mauztube.ui.components.dockAwareBottom())) {
                header()
                item { MessageView(emptyMessage, Modifier.height(240.dp)) }
            }
            else -> MessageView(emptyMessage, modifier)
        }
        return
    }

    // Prefetch "a riposo": se lo scroll si ferma e dei video restano visibili per 1,2 s,
    // vengono estratti in anticipo (max 2, solo su Wi-Fi): toccarli li apre subito.
    val actions = LocalVideoActions.current
    LaunchedEffect(listState.isScrollInProgress, state.items.size) {
        if (listState.isScrollInProgress || actions == null) return@LaunchedEffect
        delay(1_200)
        val visible = listState.layoutInfo.visibleItemsInfo
            .filter { it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset }
            .mapNotNull { info -> state.items.firstOrNull { it.url == info.key } as? VideoItem }
        if (visible.isNotEmpty()) actions.prefetchVisible(visible.map { it.id })
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, state.canLoadMore, state.items.size) {
        if (nearEnd && state.canLoadMore && !state.loading && state.error == null) onLoadMore()
    }

    // I risultati compaiono in dissolvenza al posto dello scheletro di caricamento.
    // Passando sotto la barra in alto le copertine restano con gli angoli arrotondati.
    androidx.compose.runtime.CompositionLocalProvider(LocalRoundUnderBar provides listState) {
    // Senza intestazione la prima copertina sta subito sotto la barra: parte già alla distanza giusta.
    val top = if (header == null) thumbGapExtra() else 0.dp
    LazyColumn(modifier.fillMaxSize().appearIn(), state = listState, contentPadding = PaddingValues(top = top, bottom = dockAwareBottom(16.dp))) {
        header?.invoke(this)
        items(state.items, key = { it.url }, contentType = { when (it) { is VideoItem -> 0; is ChannelItem -> 1; is PlaylistItem -> 2 } }) { item ->
            when (item) {
                is VideoItem -> VideoCard(item, onClick = { VideoPreviews.put(item); onVideo(item) })
                is ChannelItem -> ChannelRow(item, onClick = { onChannel(item) })
                is PlaylistItem -> PlaylistCard(item, onClick = { onPlaylist(item) })
            }
        }
        if (state.loading) {
            item { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator() } }
        }
        if (state.error != null) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("Error: ${state.error}", "Errore: ${state.error}"), color = MaterialTheme.colorScheme.error)
                    FilledTonalButton(onClick = onLoadMore) { Text(tr("Retry", "Riprova")) }
                }
            }
        }
    }
    }
}
