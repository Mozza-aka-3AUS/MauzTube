package com.mauztube.data.repository

import com.mauztube.data.repository.YouTubeRepository.SearchFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parametro di ricerca di YouTube costruito da ordinamento e filtri. */
class SearchOptionsTest {
    @Test
    fun defaultsMatchNewPipe() {
        // Stessi valori che NewPipeExtractor usa per le categorie senza opzioni.
        assertEquals("8AEB", SearchOptions().params(SearchFilter.ALL))
        assertEquals("EgIQAfABAQ%3D%3D", SearchOptions().params(SearchFilter.VIDEOS))
        assertEquals("EgIQAvABAQ%3D%3D", SearchOptions().params(SearchFilter.CHANNELS))
        assertEquals("EgIQA_ABAQ%3D%3D", SearchOptions().params(SearchFilter.PLAYLISTS))
    }

    @Test
    fun sortAndFilters() {
        // Ordine per data, video di oggi, più di 20 minuti, in 4K (campo 14) e HDR (campo 25, due byte).
        val o = SearchOptions(SearchSort.UPLOAD_DATE, SearchUploadDate.TODAY, SearchDuration.LONG, setOf(SearchFeature.HDR, SearchFeature.UHD_4K))
        val bytes = okio.ByteString.Companion.run { o.params(SearchFilter.VIDEOS).replace("%3D", "=").decodeBase64()!!.toByteArray() }
        val expected = byteArrayOf(0x08, 0x02, 0x12, 0x0b, 0x08, 0x02, 0x10, 0x01, 0x18, 0x02, 0x70, 0x01, 0xc8.toByte(), 0x01, 0x01, 0xf0.toByte(), 0x01, 0x01)
        assertTrue(expected.contentEquals(bytes))
    }

    @Test
    fun videoFiltersIgnoredForChannels() {
        val o = SearchOptions(uploadDate = SearchUploadDate.WEEK, features = setOf(SearchFeature.LIVE))
        assertEquals(SearchOptions().params(SearchFilter.CHANNELS), o.params(SearchFilter.CHANNELS))
        assertEquals(0, o.activeCount(SearchFilter.CHANNELS))
        assertEquals(2, o.activeCount(SearchFilter.ALL))
    }

    @Test
    fun encodeDecode() {
        val o = SearchOptions(SearchSort.VIEW_COUNT, SearchUploadDate.YEAR, SearchDuration.MEDIUM, setOf(SearchFeature.SUBTITLES, SearchFeature.HD))
        assertEquals(o, SearchOptions.decode(o.encode()))
        assertEquals(SearchOptions(), SearchOptions.decode(null))
    }

    @Test
    fun overrideReplacesParamsOnlyForRegisteredQuery() {
        SearchParamsOverride.set("gatti", "CAI%3D")
        val body = """{"context":{"client":{}},"query":"gatti","params":"8AEB"}"""
        assertTrue(SearchParamsOverride.rewrite(body)!!.contains("\"params\":\"CAI%3D\""))
        assertNull(SearchParamsOverride.rewrite(body.replace("gatti", "cani")))
        assertNull(SearchParamsOverride.rewrite("""{"continuation":"x","query":"gatti"}"""))
        SearchParamsOverride.set("gatti", null)
        assertNull(SearchParamsOverride.rewrite(body))
    }
}
