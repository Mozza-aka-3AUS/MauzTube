package com.mauztube.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mauztube.data.account.AccountSlots
import com.mauztube.data.account.AccountSwitcher
import com.mauztube.data.account.SavedAccount
import com.mauztube.ui.components.Avatar
import com.mauztube.util.tr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

private val SavedAccount.label: String get() = name.ifBlank { tr("Account", "Account") }

/** Account in uso, nella home: nome, foto e freccia. Toccandolo si sceglie un altro account. */
@Composable
fun AccountButton(account: SavedAccount, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .clickable(onClickLabel = tr("Switch account", "Cambia account"), role = Role.Button, onClick = onClick)
            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            account.label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        Avatar(account.avatarUrl, account.label, 32)
    }
}

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val slots: AccountSlots,
    private val switcher: AccountSwitcher,
) : ViewModel() {
    val accounts = slots.accounts
    val active = slots.active
    val canAdd = slots.canAddAccounts
    var busy by mutableStateOf(false)
        private set

    fun switchTo(id: String) = run { switcher.switchTo(id) }
    fun signOut() = run { switcher.signOut() }

    /** Entrambe le azioni finiscono con il riavvio dell'app. */
    private fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch(com.mauztube.util.SafeHandler) { action(); busy = false }
    }
}

/** Scelta dell'account: cambia, aggiungi, esci. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsSheet(onAdd: () -> Unit, onDismiss: () -> Unit, vm: AccountsViewModel = hiltViewModel()) {
    val saved by vm.accounts.collectAsStateWithLifecycle()
    // L'account in uso c'è sempre, anche se il suo nome non è ancora stato letto.
    val accounts = if (saved.any { it.id == vm.active }) saved else listOf(SavedAccount(vm.active, "", null, null)) + saved
    var leaving by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = { if (!vm.busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text(tr("Accounts", "Account"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            accounts.forEach { a ->
                val current = a.id == vm.active
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !vm.busy) { if (current) onDismiss() else vm.switchTo(a.id) }
                        .heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Avatar(a.avatarUrl, a.label, 40)
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        a.handle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                    if (current) Icon(Icons.Default.Check, tr("In use", "In uso"), tint = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            if (vm.canAdd) ActionRow(Icons.Default.Add, tr("Add account", "Aggiungi account"), !vm.busy, onAdd)
            else Text(
                tr("To use more accounts, update Android System WebView.", "Per usare più account aggiorna Android System WebView."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            ActionRow(Icons.AutoMirrored.Filled.ExitToApp, tr("Sign out of this account", "Esci da questo account"), !vm.busy) { leaving = true }
            Text(
                tr(
                    "Each account keeps its own history, playlists, subscriptions and comments. Downloads and settings are shared.",
                    "Ogni account ha cronologia, playlist, iscrizioni e commenti separati. Download e impostazioni sono in comune.",
                ),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }

    if (leaving) {
        val name = accounts.first { it.id == vm.active }.label
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(tr("Sign out of $name?", "Uscire da $name?")) },
            text = {
                Text(
                    tr(
                        "This account's history, lists and comments are removed from this phone. On YouTube nothing is deleted. Downloads stay.",
                        "Cronologia, liste e commenti di questo account vengono rimossi dal telefono. Su YouTube non viene eliminato nulla. I download restano.",
                    )
                )
            },
            confirmButton = { TextButton(onClick = { leaving = false; vm.signOut() }) { Text(tr("Sign out", "Esci"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(tr("Cancel", "Annulla")) } },
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(icon, null) }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
