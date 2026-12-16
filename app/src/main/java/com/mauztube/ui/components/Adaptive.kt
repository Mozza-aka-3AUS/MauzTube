package com.mauztube.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * Dimensioni REALI della finestra in dp (rotazione, multi-finestra, pieghevoli).
 * Non si usa `LocalConfiguration`: con il contesto della lingua dell'app resta quella
 * dell'avvio e non segue la rotazione.
 */
@Immutable
data class WindowSize(val widthDp: Float, val heightDp: Float, val fontScale: Float) {
    /** Orizzontale su telefono, pieghevoli aperti, tablet. */
    val wide: Boolean get() = widthDp >= 600f
    val landscape: Boolean get() = widthDp > heightDp
}

@Composable
fun windowSize(): WindowSize {
    val px = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    return WindowSize(px.width / density.density, px.height / density.density, density.fontScale)
}

/**
 * Spazio da lasciare in fondo alle liste perché l'ultimo elemento non resti sotto la dock di
 * navigazione flottante (che sta sopra il contenuto). 0 dove la dock non c'è.
 */
val LocalDockPadding = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** Margine inferiore di una lista: [base] più lo spazio della dock, se presente. */
@Composable
fun dockAwareBottom(base: androidx.compose.ui.unit.Dp = 0.dp): androidx.compose.ui.unit.Dp = base + LocalDockPadding.current
