package com.mauztube.data.repository

import android.util.Log
import com.mauztube.data.innertube.InnerTubeClient
import com.mauztube.data.innertube.InnerTubeParser
import com.mauztube.data.model.Paged
import com.mauztube.data.model.PlaylistItem
import com.mauztube.util.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Raccolte di video composte da un creator: corsi, podcast, programmi e uscite (su YouTube una
 * scheda ciascuno, solo nei canali che le hanno) e le sezioni in evidenza sulla pagina del canale.
 */
@Singleton
class ChannelCollectionsRepository @Inject constructor(private val innerTube: InnerTubeClient) {

    private class Section(val items: List<PlaylistItem>, val kind: String, val continuation: String?)

    suspend fun collections(channelId: String): Paged<PlaylistItem> = coroutineScope {
        val home = innerTube.browsePublic(channelId)
        val tabs = InnerTubeParser.channelTabs(home)
        val sections = KINDS.filterKeys { it in tabs }.map { (tab, kind) ->
            async {
                try {
                    section(innerTube.browsePublic(channelId, params = tabs[tab]), kind())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Scheda $tab non disponibile", e)
                    null
                }
            }
        }.awaitAll().filterNotNull()
        val featured = InnerTubeParser.parseFeaturedCollections(home).map { it.toItem(tr("Featured", "In evidenza")) }
        Paged((sections.flatMap { it.items } + featured).distinctBy { it.id }, next(sections.filter { it.continuation != null }))
    }

    /** Pagine successive: una scheda alla volta. */
    private fun next(pending: List<Section>): (suspend () -> Paged<PlaylistItem>)? {
        val s = pending.firstOrNull() ?: return null
        return {
            val more = section(innerTube.browsePublic(continuation = s.continuation), s.kind)
            Paged(more.items, next(listOfNotNull(more.takeIf { it.continuation != null }) + pending.drop(1)))
        }
    }

    private fun section(root: kotlinx.serialization.json.JsonObject, kind: String): Section {
        val (refs, continuation) = InnerTubeParser.parseCollections(root)
        return Section(refs.map { it.toItem(kind) }, kind, continuation)
    }

    private fun InnerTubeParser.PlaylistRef.toItem(kind: String) =
        PlaylistItem(playlistId, title, uploaderName = "", thumbnailUrl = thumbnailUrl, countText = countText, kind = kind)

    private companion object {
        const val TAG = "ChannelCollections"
        val KINDS = linkedMapOf<String, () -> String>(
            "courses" to { tr("Course", "Corso") },
            "podcasts" to { tr("Podcast", "Podcast") },
            "shows" to { tr("Show", "Programma") },
            "releases" to { tr("Release", "Uscita") },
        )
    }
}
