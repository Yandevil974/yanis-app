package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

/** rotation infinie — équivalent de `animation: spin Ns linear infinite`. */
@Composable
fun rememberSpin(durationMs: Int, reverse: Boolean = false): State<Float> {
    val t = rememberInfiniteTransition(label = "spin")
    return t.animateFloat(
        initialValue = if (reverse) 360f else 0f,
        targetValue = if (reverse) 0f else 360f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing)),
        label = "spinV"
    )
}

/** pulsation douce — équivalent de `@keyframes breathe`. */
@Composable
fun rememberBreathe(durationMs: Int = 4400, from: Float = 0.55f, to: Float = 1f): State<Float> {
    val t = rememberInfiniteTransition(label = "breathe")
    return t.animateFloat(
        initialValue = from, targetValue = to,
        animationSpec = infiniteRepeatable(
            tween(durationMs, easing = FastOutSlowInEasing), RepeatMode.Reverse
        ),
        label = "breatheV"
    )
}

/** balayage vertical du scanbeam — 0f..1f. */
@Composable
fun rememberScan(durationMs: Int = 6500): State<Float> {
    val t = rememberInfiniteTransition(label = "scan")
    return t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing)),
        label = "scanV"
    )
}
