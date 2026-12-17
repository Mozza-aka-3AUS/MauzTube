package com.mauztube.data.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.mauztube.data.extractor.NewPipeDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Rubrica "canale → foto profilo", unica per tutta l'app e conservata sul telefono.
 *
 * Non tutte le liste contengono la foto del canale: YouTube non la mette nella scheda "Video"
 * di un canale (da cui arrivano la home senza account e le iscrizioni) né in alcune liste
 * dell'account, e cronologia, "Guarda più tardi" e playlist del telefono non la salvano. Qui
 * si impara dalle liste che ce l'hanno e si chiedono a YouTube solo quelle mancanti dei video
 * sullo schermo: la risposta, limitata al solo campo utile, pesa poche centinaia di byte.
 */
object ChannelAvatars {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.mauztube.util.SafeHandler)
    private val states = ConcurrentHashMap<String, MutableState<String?>>()
    /** Voci da salvare, dalla meno alla più recente. */
    private val known = LinkedHashMap<String, String>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val refreshed = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(4)

    private var http: OkHttpClient? = null
    private var file: File? = null
    private var loading: Job? = null
    private var saving: Job? = null

    fun init(context: Context, client: OkHttpClient) {
        http = client
        loading = scope.launch {
            val f = File(context.filesDir, "channel-avatars.tsv").also { file = it }
            if (!f.exists()) return@launch
            f.readLines().forEach { line ->
                val key = line.substringBefore('\t')
                val url = line.substringAfter('\t', "")
                if (url.startsWith("https://")) synchronized(known) {
                    if (known.putIfAbsent(key, url) == null) stateOf(key).value = url
                }
            }
        }
    }

    /** Chiave della rubrica: il canale, o il video quando la lista non dice di che canale è. */
    fun keyOf(channelUrl: String?, videoId: String?): String? =
        channelUrl?.takeIf { it.isNotBlank() }
            ?.let { it.substringAfter("youtube.com/").substringBefore('?').trim('/').removePrefix("channel/") }
            ?.takeIf { it.isNotEmpty() }
            ?: videoId?.takeIf { it.isNotBlank() }?.let { VIDEO + it }

    /** Foto del canale, osservabile: cambia appena viene trovata. */
    fun observe(key: String): State<String?> = stateOf(key)

    /** Foto letta da una lista che la contiene: servirà alle liste che non ce l'hanno. */
    fun learn(key: String, url: String) {
        synchronized(known) {
            if (known[key] == url) return
            known.remove(key)
            known[key] = url
            while (known.size > MAX) known.remove(known.keys.first())
        }
        stateOf(key).value = url
        save()
    }

    /** Chiede la foto a YouTube, se manca e non è già stata chiesta. */
    fun request(key: String) {
        if (stateOf(key).value != null) return
        val last = failedAt[key]
        if (last != null && System.currentTimeMillis() - last < RETRY_MS) return
        if (!inFlight.add(key)) return
        scope.launch {
            try {
                loading?.join()
                if (stateOf(key).value != null) return@launch
                val url = gate.withPermit { fetch(key) }
                if (url != null) learn(key, url) else failedAt[key] = System.currentTimeMillis()
            } catch (e: IOException) {
                Log.w(TAG, "Foto del canale non disponibile", e)
                failedAt[key] = System.currentTimeMillis()
            } finally {
                inFlight.remove(key)
            }
        }
    }

    /** La foto salvata non esiste più (il creator l'ha cambiata): si richiede quella nuova. */
    fun refresh(key: String, broken: String) {
        // Una volta per avvio: se anche la nuova non si carica si resta con l'iniziale.
        if (!refreshed.add(key)) return
        synchronized(known) { if (known[key] == broken) known.remove(key) }
        val s = stateOf(key)
        if (s.value == broken) s.value = null
        request(key)
    }

    private fun stateOf(key: String) = states.getOrPut(key) { mutableStateOf(null) }

    private fun fetch(key: String): String? {
        if (key.startsWith(VIDEO)) {
            return avatarIn(post("next", VIDEO_FIELDS, "videoId", key.removePrefix(VIDEO)))
        }
        // Indirizzi con il nome (@nome, c/…, user/…): prima si ricava l'ID del canale.
        val id = if (CHANNEL_ID.matches(key)) key else browseIdIn(
            post("navigation/resolve_url", "endpoint.browseEndpoint.browseId", "url", "https://www.youtube.com/$key")
        ) ?: return null
        return avatarIn(post("browse", "metadata.channelMetadataRenderer.avatar", "browseId", id))
    }

    /** Richiesta anonima all'API del sito, limitata ai campi [fields]. */
    private fun post(endpoint: String, fields: String, name: String, value: String): JsonElement {
        val client = http ?: throw IOException("Rubrica non inizializzata")
        val version = try {
            YoutubeParsingHelper.getClientVersion()
        } catch (e: org.schabi.newpipe.extractor.exceptions.ExtractionException) {
            throw IOException(e)
        }
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") { put("clientName", "WEB"); put("clientVersion", version) }
            }
            put(name, value)
        }
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false&fields=$fields")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", NewPipeDownloader.USER_AGENT)
            .build()
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val text = r.body.string()
            return try {
                Json.parseToJsonElement(text)
            } catch (e: kotlinx.serialization.SerializationException) {
                throw IOException(e)
            }
        }
    }

    /** Indirizzo dell'immagine più grande trovata, ridotta a 176 px (bastano per ogni schermo). */
    internal fun avatarIn(e: JsonElement): String? = when (e) {
        is JsonObject -> (e["thumbnails"] ?: e["sources"])?.let { list ->
            (list as? JsonArray)?.mapNotNull { (it as? JsonObject)?.get("url") as? JsonPrimitive }
                ?.lastOrNull()?.contentOrNull
        }?.let { url -> (if (url.startsWith("//")) "https:$url" else url).replace(SIZE, "=s176-") }
            ?: e.values.firstNotNullOfOrNull(::avatarIn)
        is JsonArray -> e.firstNotNullOfOrNull(::avatarIn)
        else -> null
    }

    private fun browseIdIn(e: JsonElement): String? = when (e) {
        is JsonObject -> (e["browseId"] as? JsonPrimitive)?.contentOrNull?.takeIf { CHANNEL_ID.matches(it) }
            ?: e.values.firstNotNullOfOrNull(::browseIdIn)
        else -> null
    }

    /** Scrittura raggruppata: scorrendo una lista si salva una volta sola. */
    @Synchronized
    private fun save() {
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(SAVE_DELAY_MS)
            loading?.join()
            val f = file ?: return@launch
            val text = synchronized(known) { known.entries.joinToString("\n") { "${it.key}\t${it.value}" } }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(f)
        }
    }

    private const val TAG = "ChannelAvatars"
    private const val VIDEO = "video:"
    private const val MAX = 2000
    private const val RETRY_MS = 30_000L
    private const val SAVE_DELAY_MS = 2_000L
    private const val VIDEO_FIELDS =
        "contents.twoColumnWatchNextResults.results.results.contents.videoSecondaryInfoRenderer" +
            ".owner.videoOwnerRenderer(thumbnail,avatarStack)"
    private val CHANNEL_ID = Regex("UC[\\w-]{22}")
    private val SIZE = Regex("=s\\d+-")
}
