package com.mauztube.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okio.ByteString.Companion.toByteString

/** Commento scritto dall'account, così come appare sotto al video. */
data class OwnComment(
    val id: String,
    val author: String,
    val avatarUrl: String?,
    val channelId: String?,
    val text: String,
    val date: String,
    val likes: String,
    val replyCount: Int,
    val isReply: Boolean,
    /** Comando "Elimina" fornito da YouTube per questo commento; null se non è previsto. */
    val deleteAction: String?,
    val repliesToken: String?,
)

/**
 * Commenti dell'account nella risposta della sezione commenti (richiesta con l'account). Sono
 * quelli che YouTube stesso segna come dell'utente (`isCurrentUser`): nessun confronto di nomi.
 */
object OwnComments {
    fun parse(root: JsonElement): List<OwnComment> {
        val payloads = root.all("mutations").filterIsInstance<JsonArray>().flatten()
            .mapNotNull { (it as? JsonObject)?.get("payload") as? JsonObject }
        fun byKey(name: String) = payloads.mapNotNull { it[name] as? JsonObject }.associateBy { it.str("key") }
        val comments = byKey("commentEntityPayload")
        val toolbars = byKey("engagementToolbarSurfaceEntityPayload")
        val replies = root.all("commentThreadRenderer").filterIsInstance<JsonObject>().associate { t ->
            val id = (t["commentViewModel"]?.all("commentId")?.firstOrNull() as? JsonPrimitive)?.contentOrNull
            id to t["replies"]?.all("continuationCommand")?.firstNotNullOfOrNull { (it as? JsonObject)?.str("token") }
        }
        return root.all("commentViewModel").mapNotNull { e ->
            val view = e as? JsonObject ?: return@mapNotNull null
            val c = comments[view.str("commentKey")] ?: return@mapNotNull null
            val author = c["author"] as? JsonObject ?: return@mapNotNull null
            if (author.str("isCurrentUser") != "true") return@mapNotNull null
            val props = c["properties"] as? JsonObject ?: return@mapNotNull null
            val toolbar = c["toolbar"] as? JsonObject
            val id = props.str("commentId") ?: return@mapNotNull null
            OwnComment(
                id = id,
                author = author.str("displayName").orEmpty(),
                avatarUrl = author.str("avatarThumbnailUrl"),
                channelId = author.str("channelId"),
                text = (props["content"] as? JsonObject)?.str("content").orEmpty(),
                date = props.str("publishedTime").orEmpty(),
                likes = toolbar?.str("likeCountNotliked")?.trim().orEmpty().takeIf { it != "0" }.orEmpty(),
                replyCount = toolbar?.str("replyCount")?.filter(Char::isDigit)?.toIntOrNull() ?: 0,
                isReply = (props.str("replyLevel")?.toIntOrNull() ?: 0) > 0,
                deleteAction = toolbars[view.str("toolbarSurfaceKey")]?.let(::deleteAction),
                repliesToken = replies[id],
            )
        }.distinctBy { it.id }
    }

    /** Voce "Elimina" del menu del commento → azione da inviare a comment/perform_comment_action. */
    private fun deleteAction(toolbar: JsonObject): String? {
        val items = toolbar["menuCommand"]?.all("items")?.filterIsInstance<JsonArray>()?.flatten().orEmpty()
        val delete = items.firstOrNull { item ->
            // Solo l'icona della voce stessa, non quelle annidate nelle finestre di altre voci.
            (item as? JsonObject)?.values?.any { r ->
                ((r as? JsonObject)?.get("icon") as? JsonObject)?.str("iconType") == "DELETE"
            } == true
        } ?: return null
        return delete.all("performCommentActionEndpoint").firstNotNullOfOrNull { (it as? JsonObject)?.str("action") }
    }

    /** Parametro della pagina del video che mette in cima il commento [commentId] (link `&lc=`). */
    fun highlightParams(commentId: String): String {
        val id = commentId.toByteArray()
        return (byteArrayOf(0x7a, id.size.toByte()) + id + byteArrayOf(0xa2.toByte(), 2, 3, 0xc0.toByte(), 1, 0))
            .toByteString().base64()
    }

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonElement.all(key: String): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) -> if (k == key) out += v; walk(v) }
                is JsonArray -> e.forEach(::walk)
                else -> Unit
            }
        }
        walk(this)
        return out
    }
}
