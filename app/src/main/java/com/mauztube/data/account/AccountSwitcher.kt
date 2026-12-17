package com.mauztube.data.account

import android.content.Context
import android.content.Intent
import android.util.Log
import com.mauztube.data.innertube.InnerTubeClient
import com.mauztube.data.innertube.InnerTubeParser
import com.mauztube.data.prefs.SettingsRepository
import com.mauztube.player.PlaybackManager
import com.mauztube.util.Feedback
import com.mauztube.util.tr
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cambio, aggiunta e uscita dagli account. Ogni passaggio riavvia l'app: liste, posizioni, video
 * precaricati e sessioni in memoria appartengono all'account che si lascia e non devono seguire.
 */
@Singleton
class AccountSwitcher @Inject constructor(
    private val slots: AccountSlots,
    private val account: AccountManager,
    private val innerTube: InnerTubeClient,
    private val settings: SettingsRepository,
    private val playback: PlaybackManager,
    @ApplicationContext private val context: Context,
) {
    suspend fun switchTo(id: String) {
        if (id == slots.active) return
        restart(id)
    }

    /** Accesso completato nel posto nuovo [id]: si salva l'account e ci si passa. */
    suspend fun finishAdding(id: String) {
        val cookies = slots.cookies(id) ?: return
        val profile = try {
            innerTube.accountMenu(AccountManager.headersFor(cookies.getCookie(AccountManager.YT_URL)))
                .let(InnerTubeParser::parseAccount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Nome dell'account non disponibile", e)
            null
        }
        val same = profile?.handle?.let { h -> slots.accounts.value.firstOrNull { it.handle == h } }
        if (same != null) {
            cookies.removeAllCookies(null)
            slots.discard(id)
            Feedback.show(tr("${same.name} is already connected", "${same.name} è già collegato"))
            switchTo(same.id)
            return
        }
        cookies.flush()
        slots.save(SavedAccount(id, profile?.name ?: tr("New account", "Nuovo account"), profile?.handle, profile?.avatarUrl))
        restart(id)
    }

    /** Accesso interrotto: la sessione a metà non deve restare sul telefono. */
    fun cancelAdding(id: String) {
        slots.cookies(id)?.removeAllCookies(null)
        slots.discard(id)
    }

    /**
     * Esce dall'account in uso e ne cancella i dati dal telefono (restano su YouTube). Si passa a
     * un altro account collegato o, se non ce ne sono, all'uso senza account.
     */
    suspend fun signOut() {
        val leaving = slots.active
        playback.close()
        account.logout()
        settings.clearAccountState()
        AccountSlots.PER_ACCOUNT_PREFS.forEach { context.getSharedPreferences(it + slots.suffix, Context.MODE_PRIVATE).edit().clear().commit() }
        slots.remove(leaving)
        restart(slots.accounts.value.firstOrNull()?.id.orEmpty())
    }

    private suspend fun restart(id: String) {
        playback.close()
        // Le ultime scritture (posizione, avanzamento inviato a YouTube) hanno il tempo di finire.
        delay(500)
        withContext(Dispatchers.Main) {
            slots.activateOnRestart(id)
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
            context.startActivity(Intent.makeRestartActivityTask(launch!!.component).setPackage(context.packageName))
            Runtime.getRuntime().exit(0)
        }
    }

    private companion object { const val TAG = "AccountSwitcher" }
}
