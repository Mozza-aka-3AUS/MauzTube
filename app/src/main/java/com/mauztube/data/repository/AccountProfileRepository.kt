package com.mauztube.data.repository

import android.content.Context
import android.util.Log
import com.mauztube.data.account.AccountManager
import com.mauztube.data.innertube.InnerTubeClient
import com.mauztube.data.innertube.InnerTubeParser
import com.mauztube.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Nome e foto del profilo YouTube collegato. */
data class AccountProfile(val name: String, val avatarUrl: String?)

/**
 * Profilo dell'account collegato, per mostrarlo nella home. Resta salvato sul telefono (si vede
 * subito all'avvio) e si aggiorna una volta per avvio; all'uscita dall'account viene cancellato.
 * In modalità anonimo non si mostra e non si chiede nulla.
 */
@Singleton
class AccountProfileRepository @Inject constructor(
    private val account: AccountManager,
    private val innerTube: InnerTubeClient,
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val _profile = MutableStateFlow<AccountProfile?>(null)
    val profile: StateFlow<AccountProfile?> = _profile

    private val prefs by lazy { context.getSharedPreferences("account_profile", Context.MODE_PRIVATE) }
    private var updated = false

    init {
        scope.launch(Dispatchers.IO) {
            combine(account.hasSession, account.loggedIn) { session, usable -> session to usable }
                .collectLatest { (session, usable) ->
                    if (!session) {
                        _profile.value = null
                        updated = false
                        prefs.edit().clear().apply()
                    } else if (!usable) {
                        _profile.value = null // modalità anonimo
                    } else {
                        _profile.value = prefs.getString(NAME, null)?.let { AccountProfile(it, prefs.getString(AVATAR, null)) }
                        if (!updated) update()
                    }
                }
        }
    }

    private suspend fun update() {
        try {
            val (name, avatar) = InnerTubeParser.parseAccount(innerTube.postWeb("account/account_menu") {}) ?: return
            _profile.value = AccountProfile(name, avatar)
            prefs.edit().putString(NAME, name).putString(AVATAR, avatar).apply()
            updated = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Profilo dell'account non disponibile", e)
        }
    }

    private companion object {
        const val TAG = "AccountProfile"
        const val NAME = "name"
        const val AVATAR = "avatar"
    }
}
