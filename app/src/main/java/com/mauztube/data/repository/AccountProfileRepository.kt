package com.mauztube.data.repository

import android.util.Log
import com.mauztube.data.account.AccountManager
import com.mauztube.data.account.AccountSlots
import com.mauztube.data.account.SavedAccount
import com.mauztube.data.innertube.InnerTubeClient
import com.mauztube.data.innertube.InnerTubeParser
import com.mauztube.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Profilo dell'account in uso, per mostrarlo nella home. Resta salvato sul telefono (si vede subito
 * all'avvio) e si aggiorna una volta per avvio. In modalità anonimo non si mostra né si chiede.
 */
@Singleton
class AccountProfileRepository @Inject constructor(
    private val account: AccountManager,
    private val innerTube: InnerTubeClient,
    private val slots: AccountSlots,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Null in modalità anonimo o senza account. Presente anche a sessione scaduta: si può cambiare account. */
    val profile: StateFlow<SavedAccount?> = combine(account.hasSession, account.incognito, slots.accounts) { session, incognito, list ->
        if (incognito || (!session && list.isEmpty())) null
        // Nome non ancora noto: si può comunque aprire la scelta dell'account.
        else list.firstOrNull { it.id == slots.active } ?: SavedAccount(slots.active, "", null, null)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private var updated = false

    init {
        scope.launch { account.loggedIn.collect { if (it && !updated) update() } }
    }

    private suspend fun update() {
        try {
            val p = InnerTubeParser.parseAccount(innerTube.accountMenu(account.authHeaders())) ?: return
            if (!account.hasSession.value) return
            slots.save(SavedAccount(slots.active, p.name, p.handle, p.avatarUrl))
            updated = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Profilo dell'account non disponibile", e)
        }
    }

    private companion object { const val TAG = "AccountProfile" }
}
