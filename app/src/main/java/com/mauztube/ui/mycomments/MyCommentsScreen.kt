package com.mauztube.ui.mycomments

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.mauztube.data.account.AccountManager
import com.mauztube.data.account.AccountSlots
import com.mauztube.data.repository.AccountCommentsRepository
import com.mauztube.data.repository.CommentsRepository
import com.mauztube.data.repository.CommentsSync
import com.mauztube.data.repository.MyComment
import com.mauztube.data.repository.mergeComments
import com.mauztube.ui.components.MessageView
import com.mauztube.ui.theme.AppIcons
import com.mauztube.util.Format
import com.mauztube.util.tr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Pagina ufficiale Google con tutti i commenti YouTube dell'account. */
const val ACCOUNT_COMMENTS_URL = "https://myactivity.google.com/page?page=youtube_comments"

@HiltViewModel
class MyCommentsViewModel @Inject constructor(
    private val repo: CommentsRepository,
    private val accountComments: AccountCommentsRepository,
    val account: AccountManager,
    val slots: AccountSlots,
) : ViewModel() {
    /** Commenti di MauzTube e dell'account in un solo elenco, dal più recente (null = in lettura). */
    val comments: StateFlow<List<MyComment>?> =
        combine(repo.posted, accountComments.comments, account.hasSession) { mine, all, session ->
            mergeComments(mine, if (session) all else emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sync = accountComments.sync

    fun delete(id: Long) = viewModelScope.launch(com.mauztube.util.SafeHandler) { repo.deletePostedRecord(id) }

    fun needsUpdate() = accountComments.needsUpdate()
    suspend fun update(read: suspend () -> String?) = accountComments.update(read)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyCommentsScreen(
    onBack: () -> Unit,
    onVideo: (String) -> Unit,
    onAccountComments: () -> Unit,
    vm: MyCommentsViewModel = hiltViewModel(),
) {
    val comments by vm.comments.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val loggedIn by vm.account.loggedIn.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Your comments", "I tuoi commenti")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Indietro")) } },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            // Dietro l'elenco, coperta: la pagina di Google da cui si leggono i commenti.
            if (loggedIn) {
                val load = remember { vm.needsUpdate() }
                if (load) AccountCommentsReader(vm.slots, vm::update)
            }
            LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                item(key = "status") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        val status = when {
                            !loggedIn -> tr("Sign in with Google to also see the comments you wrote outside MauzTube.", "Accedi con Google per vedere anche i commenti scritti fuori da MauzTube.")
                            sync == CommentsSync.RUNNING -> tr("Updating your account's comments…", "Aggiornamento dei commenti dell'account…")
                            sync == CommentsSync.FAILED -> tr("Couldn't update your account's comments.", "Impossibile aggiornare i commenti dell'account.")
                            else -> tr("Comments from your Google account and from MauzTube.", "Commenti del tuo account Google e di MauzTube.")
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (loggedIn && sync == CommentsSync.RUNNING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        // Google può chiedere una conferma d'identità: in quel caso si apre la sua pagina.
                        if (loggedIn && sync == CommentsSync.FAILED) {
                            FilledTonalButton(onClick = onAccountComments, modifier = Modifier.padding(top = 8.dp)) {
                                Icon(AppIcons.Comment, null)
                                Text("  " + tr("Open on Google", "Apri su Google"))
                            }
                        }
                    }
                }
                val list = comments.orEmpty()
                if (comments != null && list.isEmpty() && !(loggedIn && sync == CommentsSync.RUNNING)) {
                    item(key = "empty") { MessageView(tr("No comments yet.", "Ancora nessun commento."), Modifier.padding(top = 48.dp)) }
                }
                items(list, key = { it.key }) { c -> CommentRow(c, onVideo, onDelete = vm::delete) }
            }
        }
    }
}

@Composable
private fun CommentRow(c: MyComment, onVideo: (String) -> Unit, onDelete: (Long) -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val playable = c.videoId.isNotEmpty() && c.kind.isEmpty()
    // Google non dà il titolo dei video privati o rimossi, e i commenti ai post non hanno un video.
    val about = when (c.kind) {
        "private" -> tr("Private video", "Video privato")
        "unavailable" -> tr("Video no longer available", "Video non più disponibile")
        "post" -> if (c.owner.isNotEmpty()) tr("Post by ${c.owner}", "Post di ${c.owner}") else tr("Post", "Post")
        else -> null
    }
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = playable || c.link.isNotEmpty()) { if (playable) onVideo(c.videoId) else runCatching { uri.openUri(c.link) } }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (playable) {
            Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                com.mauztube.ui.components.VideoCover(c.thumbnailUrl, c.videoId, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (c.videoTitle.isNotBlank() && about == null) {
                Text(c.videoTitle, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else if (about != null) {
                Text(about, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // Commenti lunghi: un tocco sul testo li mostra per intero.
            var expanded by remember(c.key) { mutableStateOf(false) }
            var cut by remember(c.key) { mutableStateOf(false) }
            Text(
                c.text, style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
                modifier = Modifier.padding(top = 4.dp).then(if (cut || expanded) Modifier.clickable { expanded = !expanded } else Modifier),
            )
            if (c.createdAt > 0) {
                Text(Format.date(c.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        // Solo per le voci presenti unicamente nel registro di MauzTube.
        c.localId?.let { id ->
            IconButton(onClick = { onDelete(id) }) { Icon(Icons.Default.Delete, tr("Remove from list", "Rimuovi dall'elenco")) }
        }
    }
}

/**
 * Legge i commenti dell'account: carica la pagina di Google con la sessione già usata dal login
 * e la fa scorrere. È una pagina vera ma non visibile né selezionabile; si chiude a lettura finita.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AccountCommentsReader(slots: AccountSlots, update: suspend (read: suspend () -> String?) -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var done by remember { mutableStateOf(false) }
    if (done) return
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                slots.bind(this)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.blockNetworkImage = true
                settings.userAgentString = com.mauztube.ui.account.CHROME_UA
                isFocusable = false
                isFocusableInTouchMode = false
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                webViewClient = WebViewClient()
                loadUrl("$ACCOUNT_COMMENTS_URL&hl=en")
                web = this
            }
        },
        onRelease = { it.destroy() },
    )
    val view = web ?: return
    androidx.compose.runtime.LaunchedEffect(view) {
        val script = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            view.context.assets.open("account_comments.js").bufferedReader().use { it.readText() }
        }
        update {
            // Lo script gira solo sulla pagina dei commenti, mai su quelle di accesso.
            if (android.net.Uri.parse(view.url.orEmpty()).host != "myactivity.google.com") null
            else kotlinx.coroutines.suspendCancellableCoroutine { c ->
                view.evaluateJavascript(script) { r -> if (c.isActive) c.resumeWith(Result.success(r)) }
            }
        }
        done = true
    }
}

/** Pagina web Google dentro l'app, con la sessione già usata dal login di MauzTube. */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountWebScreen(title: String, url: String, onBack: () -> Unit, vm: MyCommentsViewModel = hiltViewModel()) {
    var loading by remember { mutableStateOf(true) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Indietro")) } },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        vm.slots.bind(this)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        vm.slots.cookies()?.setAcceptCookie(true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String) { loading = false }
                        }
                        loadUrl(url)
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}
