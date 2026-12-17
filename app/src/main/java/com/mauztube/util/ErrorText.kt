package com.mauztube.util

import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Messaggio da mostrare per un errore, nella lingua dell'app. Quelli di sistema, della rete e
 * dell'estrattore arrivano sempre in inglese; quelli creati dall'app sono già tradotti.
 */
fun Throwable.userMessage(): String = when (this) {
    is UnknownHostException, is ConnectException ->
        tr("No Internet connection", "Nessuna connessione a Internet")
    is SocketTimeoutException -> tr("The connection is too slow, try again", "La connessione è troppo lenta, riprova")
    is ReCaptchaException, is SignInConfirmNotBotException ->
        tr("YouTube is limiting requests from this network. Try again later.", "YouTube sta limitando le richieste da questa rete. Riprova più tardi.")
    is AgeRestrictedContentException -> tr("Age-restricted video", "Video con limiti di età")
    is GeographicRestrictionException -> tr("Not available in your country", "Non disponibile nel tuo Paese")
    is PrivateContentException -> tr("This content is private", "Questo contenuto è privato")
    is PaidContentException, is YoutubeMusicPremiumContentException ->
        tr("Only available with a paid subscription", "Disponibile solo con un abbonamento a pagamento")
    is ContentNotSupportedException -> tr("This content isn't supported", "Questo contenuto non è supportato")
    is ContentNotAvailableException -> tr("This content isn't available", "Questo contenuto non è disponibile")
    is ExtractionException -> tr("YouTube sent an unexpected response, try again", "YouTube ha dato una risposta inattesa, riprova")
    is javax.net.ssl.SSLException, is java.net.SocketException -> tr("Connection interrupted, try again", "Connessione interrotta, riprova")
    else -> {
        val own = this is IOException || this is IllegalStateException || javaClass.name.startsWith("com.mauztube")
        message?.takeIf { own && it.isNotBlank() }
            ?: tr("Something went wrong (${javaClass.simpleName})", "Qualcosa è andato storto (${javaClass.simpleName})")
    }
}
