package com.mauztube.util

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeTextTest {
    @Test fun `date relative in italiano`() = mapOf(
        "9 yr ago" to "9 anni fa", "1 hour ago" to "1 ora fa", "3 mo ago" to "3 mesi fa", "5 min ago" to "5 minuti fa",
        "Streamed 5 years ago" to "Trasmesso 5 anni fa", "2 weeks ago (edited)" to "2 settimane fa (modificato)",
        "17y ago" to "17 anni fa", "3 anni fa" to "3 anni fa", "" to "",
    ).forEach { (en, it) -> assertEquals(it, YouTubeText.dateToItalian(en)) }

    @Test fun `visualizzazioni in italiano`() = mapOf(
        "81 thousand views" to "81 mila visualizzazioni", "1.1 thousand views" to "1,1 mila visualizzazioni",
        "2.3M views" to "2,3 Mln visualizzazioni", "1,234 views" to "1.234 visualizzazioni", "1 view" to "1 visualizzazione",
        "No views" to "0 visualizzazioni", "120 watching" to "120 spettatori", "11 mila visualizzazioni" to "11 mila visualizzazioni",
    ).forEach { (en, it) -> assertEquals(it, YouTubeText.viewsToItalian(en)) }
}
