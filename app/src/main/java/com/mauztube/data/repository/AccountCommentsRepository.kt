package com.mauztube.data.repository

import android.content.Context
import android.util.Log
import com.mauztube.data.account.AccountManager
import com.mauztube.data.local.AccountCommentDao
import com.mauztube.data.local.AccountCommentEntity
import com.mauztube.data.local.MyCommentEntity
import com.mauztube.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoField
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class CommentsSync { IDLE, RUNNING, FAILED }

/** Una voce di "I tuoi commenti", da MauzTube e/o dall'account. */
data class MyComment(
    val key: String,
    val videoId: String,
    val videoTitle: String,
    val thumbnailUrl: String?,
    val text: String,
    val createdAt: Long,
    /** Presente solo se il commento esiste unicamente nel registro di MauzTube. */
    val localId: Long?,
    /** "private", "unavailable", "post" o vuoto: vedi [AccountCommentEntity.kind]. */
    val kind: String = "",
    val owner: String = "",
    val link: String = "",
)

/**
 * Unisce i due elenchi: un commento inviato da MauzTube e presente anche nell'account vale uno.
 * Dell'account restano solo i commenti a video visibili (niente post, video privati o eliminati).
 */
fun mergeComments(mine: List<MyCommentEntity>, account: List<AccountCommentEntity>): List<MyComment> {
    fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim().trimEnd('…').removeSuffix("...")
    // Solo commenti a video visibili: esclusi quelli ai post e ai video privati o eliminati.
    val left = account.filter { it.kind.isEmpty() && it.videoId.isNotEmpty() }.toMutableList()
    val local = mine.map { m ->
        val text = norm(m.text)
        val i = left.indexOfFirst { a ->
            val other = norm(a.text)
            a.videoId == m.videoId && (other == text || (other.length >= 40 && text.startsWith(other)))
        }
        val twin = if (i >= 0) left.removeAt(i) else null
        MyComment("m${m.id}", m.videoId, m.videoTitle, m.thumbnailUrl, m.text, m.createdAt, m.id.takeIf { twin == null })
    }
    return (local + left.map { MyComment("a${it.id}", it.videoId, it.videoTitle, null, it.text, it.createdAt, null, it.kind, it.owner, it.link) })
        .sortedByDescending { it.createdAt }
}

/**
 * Commenti dell'account scritti ovunque (app di YouTube, sito, altri dispositivi). Google li elenca
 * solo nella pagina "Le mie attività", senza un'API: la schermata la carica e qui si raccolgono
 * le voci man mano che compaiono. Restano salvati sul telefono e si cancellano uscendo dall'account.
 */
@Singleton
class AccountCommentsRepository @Inject constructor(
    private val dao: AccountCommentDao,
    private val account: AccountManager,
    private val slots: com.mauztube.data.account.AccountSlots,
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    val comments: Flow<List<AccountCommentEntity>> = dao.observeAll()

    private val _sync = MutableStateFlow(CommentsSync.IDLE)
    val sync: StateFlow<CommentsSync> = _sync

    private val prefs by lazy { context.getSharedPreferences("account_comments" + slots.suffix, Context.MODE_PRIVATE) }
    private var updatedAt = 0L

    init {
        scope.launch {
            account.hasSession.collect { session ->
                if (!session) {
                    dao.clear()
                    prefs.edit().clear().apply()
                    updatedAt = 0
                    _sync.value = CommentsSync.IDLE
                }
            }
        }
    }

    fun needsUpdate(): Boolean = System.currentTimeMillis() - updatedAt > UPDATE_EVERY_MS

    /**
     * @param read esegue lo script di lettura sulla pagina (che nel frattempo ne carica altri) e ne
     *  restituisce il risultato; null se la pagina dei commenti non è (ancora) aperta.
     *
     * Una volta al giorno si scorre tutto l'elenco; altrimenti ci si ferma ai commenti già noti.
     */
    suspend fun update(read: suspend () -> String?) {
        _sync.value = CommentsSync.RUNNING
        try {
            val known = dao.ids().toHashSet()
            val now = System.currentTimeMillis()
            val full = known.isEmpty() || now - prefs.getLong(LAST_FULL, 0) > FULL_EVERY_MS
            val found = LinkedHashMap<String, AccountCommentEntity>()
            var quiet = 0
            var rounds = 0
            while (rounds++ < MAX_ROUNDS && quiet < if (found.isEmpty()) EMPTY_ROUNDS else QUIET_ROUNDS) {
                delay(ROUND_MS)
                val before = found.size
                read()?.let { parse(it, found.values.lastOrNull()?.createdAt) }.orEmpty().forEach { found.putIfAbsent(it.id, it) }
                if (found.size == before) quiet++ else {
                    quiet = 0
                    dao.upsert(found.values.drop(before))
                }
                if (!full && found.keys.any { it in known }) break
            }
            if (!account.hasSession.value) { dao.clear(); return }
            if (found.isEmpty()) {
                Log.w(TAG, "Nessun commento letto dalla pagina dell'account")
                _sync.value = CommentsSync.FAILED
                return
            }
            if (full && rounds <= MAX_ROUNDS) {
                dao.replaceAll(found.values.toList())
                prefs.edit().putLong(LAST_FULL, now).apply()
            }
            updatedAt = now
            _sync.value = CommentsSync.IDLE
        } finally {
            // Schermata chiusa a metà: si riprenderà alla prossima apertura.
            if (_sync.value == CommentsSync.RUNNING) _sync.value = CommentsSync.IDLE
        }
    }

    companion object {
        private const val TAG = "AccountComments"
        /** Nome nuovo dalla 1.2.4: forza una rilettura completa (i testi lunghi erano tagliati). */
        private const val LAST_FULL = "lastFullV2"
        private const val ROUND_MS = 1_000L
        private const val EMPTY_ROUNDS = 25
        private const val QUIET_ROUNDS = 3
        private const val MAX_ROUNDS = 240
        private const val UPDATE_EVERY_MS = 5 * 60_000L
        private const val FULL_EVERY_MS = 24 * 60 * 60_000L

        /** Risultato dello script (JSON dentro una stringa JSON, come lo restituisce WebView). */
        internal fun parse(raw: String, after: Long? = null, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<AccountCommentEntity> {
            val array = try {
                val inner = Json.parseToJsonElement(raw).jsonPrimitive.contentOrNull ?: return emptyList()
                Json.parseToJsonElement(inner).jsonArray
            } catch (e: SerializationException) {
                return emptyList()
            } catch (e: IllegalArgumentException) {
                return emptyList()
            }
            var last = after
            return array.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val day = s("day")
                // Senza data si resta nell'ordine della pagina (dal più recente).
                val at = dateOf(day, s("time"), today, zone) ?: last?.let { it - 1 } ?: 0L
                last = at
                val id = s("lc").ifEmpty { listOf(s("v"), s("text").hashCode(), if (day.isEmpty()) "" else at).joinToString("|") }
                AccountCommentEntity(id, s("v"), s("title"), s("text"), at, s("kind"), s("owner"), s("post"))
            }
        }

        private val TIMES = listOf("h:mm a", "H:mm").map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.US) }
        private val DAYS = listOf("MMMM d yyyy", "MMM d yyyy", "d MMMM yyyy", "d MMM yyyy").map {
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.US)
        }

        internal fun dateOf(day: String, time: String, today: LocalDate, zone: ZoneId): Long? {
            val words = day.replace(",", " ").replace(".", " ").replace(Regex("\\bSept\\b", RegexOption.IGNORE_CASE), "Sep")
                .split(' ').filter { it.isNotBlank() }
                .let { w -> if (w.size > 1 && Regex("(?i)(mon|tue|wed|thu|fri|sat|sun).*").matches(w[0])) w.drop(1) else w }
            val date = when {
                words.isEmpty() -> return null
                words[0].equals("today", true) -> today
                words[0].equals("yesterday", true) -> today.minusDays(1)
                else -> {
                    val hasYear = words.last().length == 4 && words.last().all(Char::isDigit)
                    // Senza anno è l'ultima volta che quel giorno è passato (anche un 29 febbraio).
                    (if (hasYear) listOf("") else (0..4).map { " ${today.year - it}" })
                        .mapNotNull { y -> parseDay(words.joinToString(" ") + y) }
                        .firstOrNull { hasYear || !it.isAfter(today) } ?: return null
                }
            }
            val t = TIMES.firstNotNullOfOrNull { f ->
                try { LocalTime.parse(time.replace(Regex("(?i)\\s*([ap]m)$"), " $1").trim(), f) } catch (e: DateTimeParseException) { null }
            } ?: LocalTime.NOON
            return date.atTime(t).atZone(zone).toInstant().toEpochMilli()
        }

        private fun parseDay(s: String): LocalDate? = DAYS.firstNotNullOfOrNull { f ->
            try {
                LocalDate.parse(s, f).takeIf { d -> s.split(' ').any { it.toIntOrNull() == d.get(ChronoField.DAY_OF_MONTH) } }
            } catch (e: DateTimeParseException) { null }
        }
    }
}
