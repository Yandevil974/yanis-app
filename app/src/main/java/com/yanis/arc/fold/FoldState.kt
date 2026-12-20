package com.yanis.arc.fold

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart

enum class Posture { FOLDED, FLAT, HALF_OPENED }

/**
 * Détection réelle du pli du Z Fold 5 via WindowInfoTracker.
 * FOLDED  -> écran externe 6.2"   (layout compact)
 * FLAT    -> écran interne 7.6"   (dashboard S.H.I.E.L.D. complet)
 * HALF    -> mode table-top       (transition spectaculaire)
 */
@Composable
fun rememberPosture(activity: Activity): State<Posture> {
    val posture = remember { mutableStateOf(Posture.FOLDED) }
    val owner = LocalLifecycleOwner.current

    fun computePosture(activity: Activity, fold: FoldingFeature?): Posture {
        val w = activity.resources.configuration.screenWidthDp
        return when {
            fold == null -> if (w >= 600) Posture.FLAT else Posture.FOLDED
            fold.state == FoldingFeature.State.HALF_OPENED -> Posture.HALF_OPENED
            fold.orientation == FoldingFeature.Orientation.VERTICAL && fold.isSeparating -> Posture.FOLDED
            else -> Posture.FLAT
        }
    }

    LaunchedEffect(activity) {
        // initialiser avec la config statique, en attendant le tracker
        posture.value = computePosture(activity, null)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            runCatching {
                WindowInfoTracker.getOrCreate(activity)
                    .windowLayoutInfo(activity)
                    .catch { /* tracker indisponible, on garde la posture statique */ }
                    .collect { info ->
                        val fold = info.displayFeatures
                            .filterIsInstance<FoldingFeature>()
                            .firstOrNull()
                        posture.value = computePosture(activity, fold)
                    }
            }
        }
    }
    return posture
}
