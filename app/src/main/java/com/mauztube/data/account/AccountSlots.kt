package com.mauztube.data.account

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Un account collegato. [id] vuoto = posto principale (quello usato prima di avere più account). */
data class SavedAccount(val id: String, val name: String, val handle: String?, val avatarUrl: String?)

/**
 * Account collegati e "posto" di ciascuno. Ogni posto è isolato dagli altri:
 *  - un profilo WebView proprio, quindi una sessione Google (cookie) separata;
 *  - un database proprio (cronologia, posizioni, iscrizioni, playlist, commenti…) e preferenze
 *    proprie, riconoscibili dal [suffix] nel nome.
 * L'account attivo si legge una sola volta all'avvio e non cambia finché l'app è in esecuzione:
 * per passare a un altro la si riavvia ([AccountSwitcher]), così in memoria non resta nulla.
 */
@Singleton
class AccountSlots @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    /** Posto in uso per tutta la vita del processo. */
    val active: String = prefs.getString(ACTIVE, null).orEmpty()
    val suffix: String = suffixOf(active)

    private val _accounts = MutableStateFlow(read())
    val accounts: StateFlow<List<SavedAccount>> = _accounts

    /** Il posto principale va svuotato alla prossima apertura del database (uscita dall'account). */
    val wipeMain: Boolean get() = prefs.getBoolean(WIPE_MAIN, false)
    fun mainWiped() = prefs.edit().remove(WIPE_MAIN).apply()

    /** Con un solo account non serve nulla di speciale; per altri serve un WebView recente. */
    val canAddAccounts: Boolean by lazy {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    }

    init { deleteRemoved() }

    fun cookies(id: String = active): CookieManager? = runCatching {
        if (id.isEmpty()) CookieManager.getInstance()
        else ProfileStore.getInstance().getOrCreateProfile(profileOf(id)).cookieManager
    }.onFailure { Log.w(TAG, "WebView non disponibile", it) }.getOrNull()

    /** Da chiamare subito dopo aver creato un WebView: lo lega alla sessione dell'account [id]. */
    fun bind(web: WebView, id: String = active) {
        if (id.isNotEmpty()) WebViewCompat.setProfile(web, profileOf(id))
    }

    fun newId(): String = "a" + java.lang.Long.toString(System.currentTimeMillis(), 36)

    /** Aggiunge l'account o ne aggiorna nome e foto. */
    @Synchronized
    fun save(account: SavedAccount) {
        val list = _accounts.value
        write(if (list.any { it.id == account.id }) list.map { if (it.id == account.id) account else it } else list + account)
    }

    /** Scrittura immediata: subito dopo l'app si riavvia. */
    fun activateOnRestart(id: String) { prefs.edit().putString(ACTIVE, id).commit() }

    /** Toglie l'account; i suoi dati si cancellano al prossimo avvio, quando nessuno li usa. */
    @Synchronized
    fun remove(id: String) {
        write(_accounts.value.filter { it.id != id })
        if (id.isEmpty()) prefs.edit().putBoolean(WIPE_MAIN, true).commit() else discard(id)
    }

    /** Segna un posto da cancellare (account tolto, o accesso non completato). */
    @Synchronized
    fun discard(id: String) {
        if (id.isEmpty()) return
        prefs.edit().putStringSet(REMOVED, prefs.getStringSet(REMOVED, emptySet()).orEmpty() + id).commit()
    }

    private fun deleteRemoved() {
        val removed = prefs.getStringSet(REMOVED, emptySet()).orEmpty().filter { it != active }
        if (removed.isEmpty()) return
        val left = removed.filterNot { id ->
            context.deleteDatabase("mauztube${suffixOf(id)}.db")
            PER_ACCOUNT_PREFS.forEach { context.getSharedPreferences(it + suffixOf(id), Context.MODE_PRIVATE).edit().clear().commit() }
            runCatching { ProfileStore.getInstance().deleteProfile(profileOf(id)); true }
                .onFailure { Log.w(TAG, "Sessione non ancora eliminabile", it) }.getOrDefault(false)
        }
        prefs.edit().putStringSet(REMOVED, left.toSet()).apply()
    }

    private fun read(): List<SavedAccount> = try {
        val a = JSONArray(prefs.getString(LIST, null) ?: "[]")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            SavedAccount(o.getString("id"), o.getString("name"), o.optString("handle").ifEmpty { null }, o.optString("avatar").ifEmpty { null })
        }
    } catch (e: JSONException) {
        Log.w(TAG, "Elenco account illeggibile", e)
        emptyList()
    }

    private fun write(list: List<SavedAccount>) {
        _accounts.value = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("handle", it.handle.orEmpty()).put("avatar", it.avatarUrl.orEmpty())) }
        prefs.edit().putString(LIST, a.toString()).commit()
    }

    companion object {
        private const val TAG = "AccountSlots"
        private const val ACTIVE = "active"
        private const val LIST = "list"
        private const val REMOVED = "removed"
        private const val WIPE_MAIN = "wipeMain"
        /** File di preferenze separati per account (nome + suffisso). */
        val PER_ACCOUNT_PREFS = listOf("playlist_links", "account_comments")
        fun suffixOf(id: String) = if (id.isEmpty()) "" else "-$id"
        private fun profileOf(id: String) = "account-$id"
    }
}
