package com.mauztube.data.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Nome e foto dell'account dalla risposta del menu profilo. */
class AccountProfileTest {
    private fun parse(s: String) = InnerTubeParser.parseAccount(Json.parseToJsonElement(s))

    @Test
    fun nameAndPhoto() {
        val p = parse(
            """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
               "accountName":{"simpleText":"Nome Prova"},
               "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/x=s108-c-k","width":108,"height":108}]}}}}}}}]}"""
        )
        assertEquals("Nome Prova" to "https://yt3.ggpht.com/x=s108-c-k", p)
    }

    @Test
    fun signedOut() = assertNull(parse("""{"actions":[]}"""))
}
