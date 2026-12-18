package com.mauztube.data.repository

import com.mauztube.data.repository.YouTubeRepository.SearchFilter
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Ordinamento dei risultati (numeri del parametro di ricerca di YouTube). */
enum class SearchSort(val code: Int) { RELEVANCE(0), UPLOAD_DATE(2), VIEW_COUNT(3) }

enum class SearchUploadDate(val code: Int) { ANY(0), HOUR(1), TODAY(2), WEEK(3), MONTH(4), YEAR(5) }

enum class SearchDuration(val code: Int) { ANY(0), SHORT(1), MEDIUM(3), LONG(2) }

/** Caratteristiche dei video (campo del filtro nel parametro di ricerca). */
enum class SearchFeature(val field: Int) { LIVE(8), UHD_4K(14), HD(4), SUBTITLES(5), CREATIVE_COMMONS(6), VR360(15), HDR(25) }

/**
 * Ordinamento e filtri della ricerca, come nel menu "Filtri" di YouTube. Data, durata e
 * caratteristiche valgono solo per i video: con le categorie Canali e Playlist si ignorano.
 */
data class SearchOptions(
    val sort: SearchSort = SearchSort.RELEVANCE,
    val uploadDate: SearchUploadDate = SearchUploadDate.ANY,
    val duration: SearchDuration = SearchDuration.ANY,
    val features: Set<SearchFeature> = emptySet(),
) {
    val isDefault: Boolean get() = this == SearchOptions()

    /** Filtri attivi (per il numero sul pulsante), contando solo quelli validi per [filter]. */
    fun activeCount(filter: SearchFilter): Int {
        val videoFilters = if (appliesVideoFilters(filter)) {
            (if (uploadDate != SearchUploadDate.ANY) 1 else 0) + (if (duration != SearchDuration.ANY) 1 else 0) + features.size
        } else 0
        return (if (sort != SearchSort.RELEVANCE) 1 else 0) + videoFilters
    }

    /**
     * Parametro `params` della richiesta di ricerca: protobuf { 1: ordinamento, 2: { 1: data,
     * 2: tipo, 3: durata, caratteristiche… } } più il campo 30 = 1 che aggiunge anche NewPipe,
     * in base64 per URL con "=" codificato (stesso formato del sito).
     */
    fun params(filter: SearchFilter): String {
        val out = ByteArrayOutputStream()
        if (sort != SearchSort.RELEVANCE) out.field(1, sort.code)
        val inner = ByteArrayOutputStream()
        val video = appliesVideoFilters(filter)
        if (video && uploadDate != SearchUploadDate.ANY) inner.field(1, uploadDate.code)
        typeCode(filter)?.let { inner.field(2, it) }
        if (video && duration != SearchDuration.ANY) inner.field(3, duration.code)
        if (video) features.sortedBy { it.field }.forEach { inner.field(it.field, 1) }
        val filters = inner.toByteArray()
        if (filters.isNotEmpty()) {
            out.varint(2 shl 3 or 2)
            out.varint(filters.size)
            out.write(filters)
        }
        out.field(30, 1)
        return out.toByteArray().toByteString().base64Url().replace("=", "%3D")
    }

    /** Forma compatta per lo stato salvato della schermata. */
    fun encode(): String = listOf(sort.name, uploadDate.name, duration.name, features.joinToString(",") { it.name }).joinToString("|")

    companion object {
        fun appliesVideoFilters(filter: SearchFilter) = filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS

        private fun typeCode(filter: SearchFilter): Int? = when (filter) {
            SearchFilter.ALL -> null
            SearchFilter.VIDEOS -> 1
            SearchFilter.CHANNELS -> 2
            SearchFilter.PLAYLISTS -> 3
        }

        fun decode(s: String?): SearchOptions {
            val p = s?.split('|') ?: return SearchOptions()
            if (p.size != 4) return SearchOptions()
            return SearchOptions(
                sort = SearchSort.entries.firstOrNull { it.name == p[0] } ?: SearchSort.RELEVANCE,
                uploadDate = SearchUploadDate.entries.firstOrNull { it.name == p[1] } ?: SearchUploadDate.ANY,
                duration = SearchDuration.entries.firstOrNull { it.name == p[2] } ?: SearchDuration.ANY,
                features = p[3].split(',').mapNotNull { n -> SearchFeature.entries.firstOrNull { it.name == n } }.toSet(),
            )
        }

        private fun ByteArrayOutputStream.varint(value: Int) {
            var v = value
            while (v >= 0x80) { write((v and 0x7f) or 0x80); v = v ushr 7 }
            write(v)
        }

        private fun ByteArrayOutputStream.field(number: Int, value: Int) {
            varint(number shl 3)
            varint(value)
        }
    }
}

/**
 * NewPipeExtractor manda a YouTube un parametro di ricerca fisso per ogni categoria, senza
 * ordinamento né filtri. Per le ricerche con opzioni si registra qui il parametro completo e
 * [com.mauztube.data.extractor.NewPipeDownloader] lo mette nella richiesta al posto di quello di
 * NewPipe. Le pagine successive non servono: YouTube conserva le opzioni nel token di continuazione.
 */
object SearchParamsOverride {
    private val byQuery = ConcurrentHashMap<String, String>()

    fun set(query: String, params: String?) {
        if (params == null) { byQuery.remove(query); return }
        if (byQuery.size > 50) byQuery.clear()
        byQuery[query] = params
    }

    /** Corpo della richiesta di ricerca con il parametro registrato, o null se non c'è nulla da cambiare. */
    fun rewrite(body: String): String? {
        if (byQuery.isEmpty() || "\"continuation\"" in body) return null
        val json = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject }
            .getOrNull() ?: return null
        val query = (json["query"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return null
        val params = byQuery[query] ?: return null
        return kotlinx.serialization.json.JsonObject(json + ("params" to kotlinx.serialization.json.JsonPrimitive(params))).toString()
    }
}
