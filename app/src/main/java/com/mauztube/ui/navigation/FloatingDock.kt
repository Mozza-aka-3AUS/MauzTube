package com.mauztube.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Una voce della dock: icona e nome (letto da TalkBack, le etichette non sono visibili). */
data class DockItem(val icon: ImageVector, val label: String)

/** Misure della dock, condivise con chi deve lasciarle spazio (liste, mini player). */
object DockMetrics {
    val Height = 64.dp

    /**
     * Distanza dai lati, in proporzione allo schermo come nella barra flottante di Instagram:
     * circa il 5% della larghezza per lato (18 dp su uno schermo da 360 dp, 21 dp su 412 dp).
     */
    @androidx.compose.runtime.Composable
    fun sideMargin(): Dp = (com.mauztube.ui.components.windowSize().widthDp * SIDE_FRACTION).dp

    /**
     * Distanza dalla barra dei gesti: metà di quella laterale (come su Instagram la pillola sta
     * appena sopra la barra di sistema), mai meno di 8 dp.
     */
    @androidx.compose.runtime.Composable
    fun bottomMargin(): Dp = maxOf(sideMargin() / 2, 8.dp)

    private const val SIDE_FRACTION = 0.05f
    /** Oltre questa larghezza la dock non si allarga: resta un'isola compatta al centro. */
    val MaxWidth = 440.dp
    val IconSize = 28.dp
    val IndicatorHeight = 44.dp
    val IndicatorMaxWidth = 60.dp

    /** Spazio occupato dalla dock sopra la barra dei gesti (margine incluso). */
    @androidx.compose.runtime.Composable
    fun space(): Dp = Height + bottomMargin()
}

/**
 * Barra di navigazione "a isola", come la nuova barra di Instagram: una pillola staccata dai
 * bordi e dal fondo dello schermo, sopra il contenuto (che le scorre dietro), con icone grandi
 * senza etichette. L'evidenziazione della scheda attiva è un'unica pillola che scivola da
 * un'icona all'altra; l'icona selezionata cambia colore e fa un piccolo rimbalzo.
 *
 * Il margine per la barra dei gesti / dei tasti di sistema è gestito qui (WindowInsets).
 */
@Composable
fun FloatingDock(
    items: List<DockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = DockMetrics.sideMargin(), end = DockMetrics.sideMargin(), bottom = DockMetrics.bottomMargin())
            .widthIn(max = DockMetrics.MaxWidth)
            .fillMaxWidth()
            .height(DockMetrics.Height),
        // Pillola piena: raggio pari a metà dell'altezza.
        shape = CircleShape,
        // Colori del tema (Material You / colori dinamici inclusi). Sfondo pieno: un vetro
        // trasparente senza sfocatura reale renderebbe le icone illeggibili sopra le copertine.
        color = colors.surfaceContainer,
        tonalElevation = 3.dp,
        shadowElevation = 12.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            val count = items.size.coerceAtLeast(1)
            val slot = maxWidth / count
            val indicatorWidth = minOf(slot - 6.dp, DockMetrics.IndicatorMaxWidth)

            // Pillola di selezione: scorre fino alla nuova scheda (molla, ~300 ms, senza
            // oscillazioni evidenti). Si interrompe e riparte fluida se si cambia scheda a metà.
            val indicatorX by animateDpAsState(
                targetValue = slot * selectedIndex.coerceIn(0, count - 1) + (slot - indicatorWidth) / 2,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                label = "dockIndicator",
            )
            if (selectedIndex in items.indices) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = indicatorX)
                        .size(indicatorWidth, DockMetrics.IndicatorHeight)
                        .clip(CircleShape)
                        .background(colors.primaryContainer)
                )
            }

            Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { index, item ->
                    DockIcon(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        modifier = Modifier.width(slot).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockIcon(item: DockItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        label = "dockTint",
    )
    // Piccolo rimbalzo quando la scheda diventa attiva.
    val scale = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            scale.snapTo(0.82f)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .clip(CircleShape)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interaction,
                indication = ripple(bounded = false, radius = 28.dp),
            )
            .semantics { contentDescription = item.label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(DockMetrics.IconSize)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        )
    }
}
