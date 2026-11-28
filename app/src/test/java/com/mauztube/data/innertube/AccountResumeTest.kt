package com.mauztube.data.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lettura del punto di ripresa dell'account dalle liste di YouTube. */
class AccountResumeTest {
    private fun parse(json: String) = InnerTubeParser.parse(Json.parseToJsonElement(json), aggressiveShorts = false)

    @Test
    fun lockupWithStartSecondsAndProgressBar() {
        val videos = parse(
            """
            {"contents":[{"lockupViewModel":{
              "contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentId":"lockupVid01",
              "contentImage":{"thumbnailViewModel":{
                "image":{"sources":[{"url":"https://i.ytimg.com/vi/lockupVid01/hq.jpg","width":480,"height":270}]},
                "overlays":[{"thumbnailBottomOverlayViewModel":{"progressBar":{"thumbnailOverlayProgressBarViewModel":{"startPercent":40}}}},
                            {"thumbnailOverlayBadgeViewModel":{"thumbnailBadges":[{"thumbnailBadgeViewModel":{"text":"10:00"}}]}}]}},
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Video"}}},
              "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"lockupVid01","startTimeSeconds":245}}}}}
            }}]}
            """
        ).videos
        assertEquals(listOf("lockupVid01"), videos.map { it.id })
        // I secondi esatti hanno la precedenza sulla percentuale.
        assertEquals(245_000L, AccountResume.positionMs("lockupVid01", 600_000))
    }

    @Test
    fun videoRendererWithPercentOnly() {
        parse(
            """
            {"contents":[{"videoRenderer":{
              "videoId":"rendererV02","title":{"runs":[{"text":"Video"}]},
              "lengthText":{"simpleText":"20:00"},
              "navigationEndpoint":{"watchEndpoint":{"videoId":"rendererV02"}},
              "thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":25}}]
            }}]}
            """
        )
        assertEquals(300_000L, AccountResume.positionMs("rendererV02", 1_200_000))
    }

    @Test
    fun finishedVideoStartsOver() {
        AccountResume.record("finishedV03", seconds = null, percent = 100)
        assertEquals(0L, AccountResume.positionMs("finishedV03", 600_000))
    }

    @Test
    fun unknownVideoHasNoAccountPosition() {
        parse("""{"contents":[{"videoRenderer":{"videoId":"noProgres04","title":{"runs":[{"text":"V"}]}}}]}""")
        assertNull(AccountResume.positionMs("noProgres04", 600_000))
    }
}
