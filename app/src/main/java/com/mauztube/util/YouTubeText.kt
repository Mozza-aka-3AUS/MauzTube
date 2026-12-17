package com.mauztube.util

/**
 * Testi pronti di YouTube ("Streamed 5 yr ago", "81 thousand views") in italiano. L'estrattore li
 * chiede sempre in inglese, e quelli salvati restano nella lingua di quando sono stati scaricati:
 * si traducono mentre si mostrano. Con l'app in inglese, o se non riconosciuti, restano come sono.
 */
object YouTubeText {
    private val AGO = Regex("""(?i)^(streamed|premiered)?\s*(\d+)\s*([a-z]+) ago\s*(\(edited\))?$""")
    private val VIEWS = Regex("""(?i)^([\d.,]+|no)\s*(thousand|million|billion|k|m|b)?\s*(views?|watching)$""")

    fun date(text: String): String = if (I18n.language == AppLanguage.IT) dateToItalian(text) else text
    fun views(text: String): String = if (I18n.language == AppLanguage.IT) viewsToItalian(text) else text

    internal fun dateToItalian(text: String): String {
        val (prefix, number, unit, edited) = AGO.matchEntire(text.trim())?.destructured ?: return text
        val (one, many) = when (unit.lowercase()) {
            "s", "sec", "secs", "second", "seconds" -> "secondo" to "secondi"
            "m", "min", "mins", "minute", "minutes" -> "minuto" to "minuti"
            "h", "hr", "hrs", "hour", "hours" -> "ora" to "ore"
            "d", "day", "days" -> "giorno" to "giorni"
            "w", "wk", "wks", "week", "weeks" -> "settimana" to "settimane"
            "mo", "mos", "month", "months" -> "mese" to "mesi"
            "y", "yr", "yrs", "year", "years" -> "anno" to "anni"
            else -> return text
        }
        val start = when (prefix.lowercase()) {
            "streamed" -> "Trasmesso "
            "premiered" -> "In première "
            else -> ""
        }
        return "$start$number ${if (number == "1") one else many} fa" + if (edited.isEmpty()) "" else " (modificato)"
    }

    internal fun viewsToItalian(text: String): String {
        val (number, scale, noun) = VIEWS.matchEntire(text.trim())?.destructured ?: return text
        val n = when {
            number.equals("no", true) -> "0"
            // Con "thousand" il punto è la virgola decimale; senza, la virgola separa le migliaia.
            scale.isNotEmpty() -> number.replace('.', ',')
            else -> number.replace(',', '.')
        }
        val s = when (scale.lowercase()) {
            "thousand", "k" -> " mila"
            "million", "m" -> " Mln"
            "billion", "b" -> " Mrd"
            else -> ""
        }
        return n + s + when {
            noun.equals("watching", true) -> " spettatori"
            n == "1" && s.isEmpty() -> " visualizzazione"
            else -> " visualizzazioni"
        }
    }
}
