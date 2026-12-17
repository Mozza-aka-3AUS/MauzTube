package com.mauztube.data.innertube

import com.mauztube.data.repository.ChannelAvatars
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Foto dei canali: chiavi della rubrica e lettura delle risposte ridotte di YouTube. */
class ChannelAvatarsTest {
    @Test
    fun keys() {
        val id = "UCSMOQeBJ2RAnuFungnQOxLg"
        assertEquals(id, ChannelAvatars.keyOf("https://www.youtube.com/channel/$id", "v"))
        assertEquals("@nome", ChannelAvatars.keyOf("https://www.youtube.com/@nome", "v"))
        assertEquals("video:v", ChannelAvatars.keyOf(null, "v"))
        assertNull(ChannelAvatars.keyOf("", null))
    }

    @Test
    fun avatarFromResponses() {
        fun read(s: String) = ChannelAvatars.avatarIn(Json.parseToJsonElement(s))
        assertEquals(
            "https://yt3.ggpht.com/a=s176-c-k",
            read("""{"metadata":{"channelMetadataRenderer":{"avatar":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s900-c-k"}]}}}}"""),
        )
        assertEquals(
            "https://yt3.ggpht.com/b=s176-c",
            read("""{"contents":[{},{"owner":{"thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/b=s48-c"},{"url":"https://yt3.ggpht.com/b=s176-c"}]}}}]}"""),
        )
        assertNull(read("{}"))
    }

    /** Cronologia dell'account: nessuna foto, ma il canale si ricava dal link del nome. */
    @Test
    fun channelFromNameLink() {
        val v = InnerTubeParser.parse(Json.parseToJsonElement(
            """
            {"lockupViewModel":{"contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentId":"abcdefghijk",
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"T"},"metadata":{"contentMetadataViewModel":{"metadataRows":[
                {"metadataParts":[{"text":{"content":"Blender","commandRuns":[{"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UCSMOQeBJ2RAnuFungnQOxLg"}}}}]}}]}]}}}}}}
            """
        ), aggressiveShorts = false).videos.single()
        assertEquals("https://www.youtube.com/channel/UCSMOQeBJ2RAnuFungnQOxLg", v.uploaderUrl)
        assertNull(v.uploaderAvatarUrl)
    }
}
