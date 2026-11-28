package com.mauztube.data.innertube

import java.util.concurrent.ConcurrentHashMap

/**
 * Punto di ripresa dei video salvato nell'account Google (lo stesso che usa l'app di YouTube).
 *
 * YouTube lo mostra nelle liste dell'account (cronologia, home, correlati): come secondi di
 * partenza nel link al video (`watchEndpoint.startTimeSeconds`) e/o come barra rossa sulla
 * copertina (percentuale vista). [InnerTubeParser] li annota qui mentre legge le liste, senza
 * richieste in più; MauzTube aggiorna i propri valori quando invia l'avanzamento all'account.
 */
object AccountResume {
    private class Entry(val seconds: Long?, val percent: Int?)

    private val byVideo = ConcurrentHashMap<String, Entry>()

    /** Annota il punto di ripresa letto dall'account (ignorato se non c'è nessuna informazione). */
    fun record(videoId: String, seconds: Long?, percent: Int?) {
        if (seconds == null && percent == null) return
        if (byVideo.size > MAX) byVideo.clear()
        byVideo[videoId] = Entry(seconds?.takeIf { it >= 0 }, percent?.coerceIn(0, 100))
    }

    fun known(videoId: String): Boolean = byVideo.containsKey(videoId)

    /**
     * Posizione (ms) da cui riprendere secondo l'account, 0 se il video risulta finito,
     * null se l'account non dice nulla su questo video.
     */
    fun positionMs(videoId: String, durationMs: Long): Long? {
        val e = byVideo[videoId] ?: return null
        val ms = e.seconds?.times(1000)
            ?: e.percent?.let { p -> if (durationMs > 0) durationMs * p / 100 else null }
            ?: return null
        val finished = (e.percent ?: 0) >= 97 || (durationMs > 0 && ms >= durationMs - END_MS)
        return if (finished) 0 else ms
    }

    private const val MAX = 5000
    private const val END_MS = 5_000L
}
