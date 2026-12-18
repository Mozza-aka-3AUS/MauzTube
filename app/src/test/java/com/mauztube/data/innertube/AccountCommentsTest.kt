package com.mauztube.data.innertube

import com.mauztube.data.local.AccountCommentEntity
import com.mauztube.data.local.MyCommentEntity
import com.mauztube.data.repository.AccountCommentsRepository
import com.mauztube.data.repository.mergeComments
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Commenti dell'account: date della pagina di Google, lettura e unione con quelli di MauzTube. */
class AccountCommentsTest {
    private val today = LocalDate.of(2026, 12, 17)
    private fun date(day: String, time: String = "3:05 PM") =
        AccountCommentsRepository.dateOf(day, time, today, ZoneOffset.UTC)?.let { LocalDateTime.ofEpochSecond(it / 1000, 0, ZoneOffset.UTC).toString() }

    @Test
    fun dates() {
        assertEquals("2026-12-17T15:05", date("Today"))
        assertEquals("2026-12-16T15:05", date("Yesterday", "15:05"))
        assertEquals("2026-12-10T15:05", date("December 10"))
        assertEquals("2025-12-30T15:05", date("December 30"))
        assertEquals("2021-03-03T12:00", date("Mar 3, 2021", ""))
        assertEquals("2024-02-29T15:05", date("February 29"))
        assertEquals("2026-09-01T15:05", date("Tue, Sept 1"))
        assertEquals("2020-05-03T15:05", date("3 May 2020"))
        assertNull(date(""))
    }

    @Test
    fun reading() {
        val raw = JsonPrimitive(
            """[{"v":"aqz-KE-bpKQ","lc":"Ugx1","title":"BBB","text":"ciao","day":"Today","time":"3:05 PM"},{"v":"","lc":"","title":"","text":"post","day":"","time":""}]"""
        ).toString()
        val list = AccountCommentsRepository.parse(raw, null, today, ZoneOffset.UTC)
        assertEquals(listOf("ciao", "post"), list.map { it.text })
        assertEquals("Ugx1", list[0].id)
        assertEquals(list[0].createdAt - 1, list[1].createdAt)
        assertEquals(emptyList<Any>(), AccountCommentsRepository.parse("null"))
    }

    @Test
    fun mergedWithoutDuplicates() {
        fun mine(id: Long, v: String, t: String, at: Long) = MyCommentEntity(id, v, "T", null, t, at)
        val list = mergeComments(
            listOf(mine(1, "v1", "ciao  a tutti", 50), mine(2, "v2", "solo qui", 10)),
            listOf(
                AccountCommentEntity("x", "v1", "T", "ciao a tutti", 49),
                AccountCommentEntity("y", "v1", "T", "altro", 100),
            ),
        )
        assertEquals(listOf("altro", "ciao  a tutti", "solo qui"), list.map { it.text })
        assertNull(list[1].localId)
        assertNotNull(list[2].localId)
    }

    @Test
    fun postsPrivateAndDeletedVideosExcluded() {
        val list = mergeComments(
            emptyList(),
            listOf(
                AccountCommentEntity("a", "v1", "Titolo", "visibile", 50),
                AccountCommentEntity("b", "v2", "", "a un video privato", 40, kind = "private"),
                AccountCommentEntity("c", "v3", "", "a un video eliminato", 30, kind = "unavailable"),
                AccountCommentEntity("d", "", "", "a un post", 20, kind = "post", owner = "Canale", link = "https://www.youtube.com/post/x"),
            ),
        )
        assertEquals(listOf("visibile"), list.map { it.text })
    }
}
