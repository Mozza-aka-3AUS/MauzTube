package com.mauztube.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.mauztube.data.repository.SearchDuration
import com.mauztube.data.repository.SearchFeature
import com.mauztube.data.repository.SearchOptions
import com.mauztube.data.repository.SearchSort
import com.mauztube.data.repository.SearchUploadDate
import com.mauztube.data.repository.YouTubeRepository.SearchFilter
import com.mauztube.util.tr

private val SearchSort.label: String
    get() = when (this) {
        SearchSort.RELEVANCE -> tr("Relevance", "Pertinenza")
        SearchSort.UPLOAD_DATE -> tr("Upload date", "Data di caricamento")
        SearchSort.VIEW_COUNT -> tr("View count", "Visualizzazioni")
    }

private val SearchUploadDate.label: String
    get() = when (this) {
        SearchUploadDate.ANY -> tr("Any time", "Sempre")
        SearchUploadDate.HOUR -> tr("Last hour", "Ultima ora")
        SearchUploadDate.TODAY -> tr("Today", "Oggi")
        SearchUploadDate.WEEK -> tr("This week", "Questa settimana")
        SearchUploadDate.MONTH -> tr("This month", "Questo mese")
        SearchUploadDate.YEAR -> tr("This year", "Quest'anno")
    }

private val SearchDuration.label: String
    get() = when (this) {
        SearchDuration.ANY -> tr("Any", "Qualsiasi")
        SearchDuration.SHORT -> tr("Under 4 minutes", "Meno di 4 minuti")
        SearchDuration.MEDIUM -> tr("4–20 minutes", "4–20 minuti")
        SearchDuration.LONG -> tr("Over 20 minutes", "Più di 20 minuti")
    }

private val SearchFeature.label: String
    get() = when (this) {
        SearchFeature.LIVE -> tr("Live", "Live")
        SearchFeature.UHD_4K -> "4K"
        SearchFeature.HD -> "HD"
        SearchFeature.SUBTITLES -> tr("Subtitles/CC", "Sottotitoli")
        SearchFeature.CREATIVE_COMMONS -> "Creative Commons"
        SearchFeature.VR360 -> "360°"
        SearchFeature.HDR -> "HDR"
    }

/**
 * Ordina e filtra la ricerca, come il pannello "Filtri" di YouTube. Le scelte valgono quando si
 * chiude il pannello (pulsante o gesto). Con le categorie Canali e Playlist resta solo l'ordinamento.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchOptionsSheet(
    initial: SearchOptions,
    filter: SearchFilter,
    onApply: (SearchOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    val videoFilters = SearchOptions.appliesVideoFilters(filter)
    fun close() { onApply(draft); onDismiss() }

    ModalBottomSheet(onDismissRequest = ::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
            Text(tr("Search filters", "Filtri di ricerca"), style = MaterialTheme.typography.titleLarge)

            Section(tr("Sort by", "Ordina per"))
            Choices(SearchSort.entries, { it == draft.sort }, { it.label }) { draft = draft.copy(sort = it) }

            if (videoFilters) {
                Section(tr("Upload date", "Data di caricamento"))
                Choices(SearchUploadDate.entries, { it == draft.uploadDate }, { it.label }) { draft = draft.copy(uploadDate = it) }

                Section(tr("Duration", "Durata"))
                Choices(SearchDuration.entries, { it == draft.duration }, { it.label }) { draft = draft.copy(duration = it) }

                Section(tr("Features", "Caratteristiche"))
                Choices(SearchFeature.entries, { it in draft.features }, { it.label }) { f ->
                    draft = draft.copy(features = if (f in draft.features) draft.features - f else draft.features + f)
                }
            } else {
                Text(
                    tr("Date, duration and features only apply to videos.", "Data, durata e caratteristiche valgono solo per i video."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { draft = SearchOptions() }, enabled = !draft.isDefault) { Text(tr("Reset", "Ripristina")) }
                Spacer(Modifier.weight(1f))
                Button(onClick = ::close) { Text(tr("Show results", "Mostra risultati")) }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@Composable
private fun <T> Choices(items: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = selected(item)
            FilterChip(
                selected = on,
                onClick = { onClick(item) },
                label = { Text(label(item)) },
                leadingIcon = if (on) {
                    { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                } else null,
            )
        }
    }
}
