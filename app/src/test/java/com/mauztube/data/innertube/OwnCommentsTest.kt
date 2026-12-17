package com.mauztube.data.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Riconoscimento dei commenti dell'account e del loro comando "Elimina". */
class OwnCommentsTest {
    private fun comment(id: String, mine: Boolean) =
        """{"payload":{"commentEntityPayload":{"key":"k$id","properties":{"commentId":"$id","content":{"content":"testo $id"},"publishedTime":"1 day ago","replyLevel":0},
           "author":{"channelId":"UC1","displayName":"@io","avatarThumbnailUrl":"https://a","isCurrentUser":$mine},"toolbar":{"likeCountNotliked":"2","replyCount":"3"}}}}"""
    private fun item(icon: String, endpoint: String) = """{"menuNavigationItemRenderer":{"icon":{"iconType":"$icon"},"navigationEndpoint":$endpoint}}"""
    private fun toolbar(id: String, vararg items: String) =
        """{"payload":{"engagementToolbarSurfaceEntityPayload":{"key":"t$id","likeCommand":{"performCommentActionEndpoint":{"action":"LIKE"}},
           "menuCommand":{"innertubeCommand":{"menuEndpoint":{"menu":{"menuRenderer":{"items":[${items.joinToString()}]}}}}}}}}"""
    private fun thread(id: String) =
        """{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentId":"$id","commentKey":"k$id","toolbarSurfaceKey":"t$id"}},
           "replies":{"x":{"continuationCommand":{"token":"R$id"}}}}}"""
    private val confirm = """{"confirmDialogEndpoint":{"confirmButton":{"serviceEndpoint":{"performCommentActionEndpoint":{"action":"DEL"}}}}}"""

    private fun parse(vararg parts: String) =
        OwnComments.parse(Json.parseToJsonElement("""{"c":[${parts.filter { "Thread" in it }.joinToString()}],"mutations":[${parts.filter { "Thread" !in it }.joinToString()}]}"""))

    @Test
    fun onlyMineWithDelete() {
        val own = parse(
            thread("A"), thread("B"), comment("A", false), comment("B", true),
            toolbar("A", item("FLAG", "{}")), toolbar("B", item("EDIT", """{"performCommentActionEndpoint":{"action":"EDIT"}}"""), item("DELETE", confirm)),
        )
        assertEquals(listOf("B"), own.map { it.id })
        assertEquals("DEL", own[0].deleteAction)
        assertEquals("RB", own[0].repliesToken)
        assertEquals(3, own[0].replyCount)
    }

    /** Senza la voce "Elimina" non si usa nessun'altra azione. */
    @Test
    fun neverAnotherAction() {
        val own = parse(thread("B"), comment("B", true), toolbar("B", item("EDIT", """{"performCommentActionEndpoint":{"action":"EDIT"}}""")))
        assertNull(own.single().deleteAction)
    }

    @Test
    fun highlight() = assertEquals("ehpVZ3l5Mkc1eGRSSVNFaENRbU5aNEFhQUJBZ6ICA8ABAA==", OwnComments.highlightParams("Ugyy2G5xdRISEhCQmNZ4AaABAg"))
}
