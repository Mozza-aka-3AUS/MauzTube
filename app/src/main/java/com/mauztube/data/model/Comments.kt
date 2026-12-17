package com.mauztube.data.model

/** Un commento (o una risposta) di un video. */
data class CommentItem(
    val id: String,
    val author: String,
    val authorAvatarUrl: String?,
    val authorUrl: String?,
    val textHtml: String,
    val isHtml: Boolean,
    val likes: String,
    val date: String,
    val replyCount: Int,
    val pinned: Boolean,
    val byChannelOwner: Boolean,
    /** Il creatore del video ha messo "mi piace" (cuore) a questo commento. */
    val heartedByUploader: Boolean,
    /** Caricamento delle risposte (null se non ce ne sono). */
    val loadReplies: (suspend () -> Paged<CommentItem>)?,
    /** Scritto dall'account collegato. */
    val mine: Boolean = false,
    /** Comando di YouTube per eliminarlo davvero (solo per i propri commenti). */
    val deleteAction: String? = null,
)

data class CommentsPage(
    val disabled: Boolean,
    val count: Int,
    val first: Paged<CommentItem>,
)
