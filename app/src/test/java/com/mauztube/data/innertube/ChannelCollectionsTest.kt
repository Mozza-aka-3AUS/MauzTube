package com.mauztube.data.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelCollectionsTest {
    private fun json(s: String) = Json.parseToJsonElement(s)

    @Test fun `schede del canale con i loro parametri`() {
        val tabs = InnerTubeParser.channelTabs(json("""{"tabs":[{"tabRenderer":{"title":"Corsi","endpoint":{
            "commandMetadata":{"webCommandMetadata":{"url":"/@prova/courses"}},
            "browseEndpoint":{"browseId":"UC1","params":"abc%3D"}}}},{"expandableTabRenderer":{"title":"Cerca"}}]}"""))
        assertEquals(mapOf("courses" to "abc%3D"), tabs)
    }

    @Test fun `podcast corsi e programmi diventano playlist`() {
        val (items, next) = InnerTubeParser.parseCollections(json("""{"contents":[
            {"lockupViewModel":{"contentType":"LOCKUP_CONTENT_TYPE_PODCAST","contentId":"PLpod",
              "contentImage":{"x":{"image":{"sources":[{"url":"https://a/p.jpg","height":240}]},
                "b":{"thumbnailBadgeViewModel":{"text":"12 puntate"}}}},
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Il podcast"}}}}},
            {"lockupViewModel":{"contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentId":"video1",
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Un video"}}}}},
            {"playlistRenderer":{"playlistId":"PLcorso","title":{"simpleText":"Il corso"},"videoCount":"17",
              "thumbnails":[{"thumbnails":[{"url":"https://a/c.jpg","height":270}]}]}},
            {"gridShowRenderer":{"title":{"simpleText":"Programma"},
              "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLshow"}}}},
            {"continuationItemRenderer":{"e":{"continuationCommand":{"token":"TOK"}}}}]}"""))
        assertEquals(listOf("PLpod", "PLcorso", "PLshow"), items.map { it.playlistId })
        assertEquals(listOf("12 puntate", "17 videos", null), items.map { it.countText })
        assertEquals("https://a/p.jpg", items[0].thumbnailUrl)
        assertEquals("TOK", next)
    }

    @Test fun `sezioni in evidenza senza elenchi automatici`() {
        fun shelf(title: String, id: String) = """{"shelfRenderer":{"title":{"runs":[{"text":"$title"}]},
            "endpoint":{"browseEndpoint":{"browseId":"$id"}},"content":{"image":{"sources":[{"url":"https://a/$id.jpg"}]}}}}"""
        val items = InnerTubeParser.parseFeaturedCollections(
            json("[${shelf("Video", "UCcanale")},${shelf("Serie", "VLPLserie")},${shelf("Abbonati", "VLUUMOx")}]"),
        )
        assertEquals(listOf("Serie"), items.map { it.title })
        assertEquals("PLserie", items[0].playlistId)
    }
}
