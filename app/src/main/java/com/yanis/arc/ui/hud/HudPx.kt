package com.yanis.arc.ui.hud

import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * v16 : convertit une épaisseur de trait "style dp" en pixels RÉELS selon la
 * densité de l'écran.
 *
 * Pourquoi : partout dans l'interface les traits HUD étaient écrits en pixels
 * bruts (Stroke(u(1.6f)), radius = u(1.2f), drawLine(..., 1f)…). Sur l'écran haute
 * densité du Z Fold 5 (densité ≈ 2,3 à 2,6), 1,2 px ≈ 0,05 mm : anneaux du
 * radar, particules de l'hologramme et coins HUD sortaient quasi invisibles.
 * Multiplier par DrawScope.density rend chaque trait identique physiquement
 * quelle que soit la densité (écran interne, cover screen, émulateur).
 */
fun DrawScope.u(v: Float): Float = v * density

/** Même conversion hors DrawScope (dans un Composable), ex. Brush.radialGradient. */
@androidx.compose.runtime.Composable
fun ud(v: Float): Float = v * androidx.compose.ui.platform.LocalDensity.current.density
