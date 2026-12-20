package com.yanis.arc.ui.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.data.YanisNotif
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType

/**
 * v18 — BANDE COMMS du dashboard CEINTURE : les 3 dernières notifications
 * réelles en panneau compact style S.H.I.E.L.D.
 */
@Composable
fun CommsStrip(notifs: List<YanisNotif>) {
    val y = LocalYanis.current
    Column(
        Modifier.width(250.dp)
            .background(y.bg2.copy(.92f), RoundedCornerShape(3.dp))
            .border(1.dp, y.holo.copy(.5f), RoundedCornerShape(3.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText("◈ COMMS (${notifs.size})", style = YanisType.label.copy(color = y.holo))
            BasicText(
                "CANAL ACTIF",
                style = TextStyle(color = y.inkFaint, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(y.holo.copy(.15f)))
        if (notifs.isEmpty()) {
            BasicText(
                "Canal sécurisé à l'écoute, Yanis.",
                style = YanisType.labelSm.copy(color = y.inkDim)
            )
        }
        notifs.take(3).forEach { n ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val nApp = EdithApp(n.appLabel, packages = listOf(n.pkg))
                EdithIcon(
                    glyph = glyphFor(nApp),
                    accent = accentFor(nApp),
                    modifier = Modifier.size(20.dp)
                )
                Column(Modifier.weight(1f)) {
                    BasicText(
                        n.appLabel,
                        style = TextStyle(color = y.holo, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                        maxLines = 1
                    )
                    BasicText(
                        if (n.title.isNotBlank()) n.title else n.text,
                        style = YanisType.labelSm.copy(color = y.ink, fontSize = 9.5.sp),
                        maxLines = 1
                    )
                }
                BasicText(
                    agoFr(n.postedAt).removePrefix("IL Y A "),
                    style = TextStyle(color = y.inkFaint, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                )
            }
        }
    }
}

/** "il y a 3 min" / "à l'instant" / "il y a 2 h 05" — français. */
fun agoFr(postedAt: Long): String {
    val s = (System.currentTimeMillis() - postedAt) / 1000L
    return when {
        s < 60 -> "À L'INSTANT"
        s < 3600 -> "IL Y A ${s / 60} MIN"
        s < 86400 -> "IL Y A ${s / 3600} H ${String.format("%02d", (s % 3600) / 60)}"
        else -> "IL Y A ${s / 86400} J"
    }
}

/**
 * v17 — PANNEAU COMMS : les vraies notifications du téléphone (service
 * NotificationListener) affichées en panneau holographique latéral,
 * avec l'icône YANIS de l'appli émettrice.
 * Si l'accès aux notifications n'est pas accordé : bouton pour l'activer.
 */
@Composable
fun CommsPanel(
    notifs: List<YanisNotif>,
    granted: Boolean,
    onGrant: () -> Unit,
    onClose: () -> Unit
) {
    val y = LocalYanis.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(310.dp)
                .background(Brush.verticalGradient(listOf(y.bg2.copy(.97f), y.bg0.copy(.93f))))
                .border(1.dp, y.holo.copy(.6f))
                .padding(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    "◈ COMMS — ${notifs.size} COMM.",
                    style = YanisType.label.copy(color = y.holo)
                )
                BasicText(
                    "✕  FERMER",
                    Modifier.clickable(onClick = onClose)
                        .background(y.alert.copy(alpha = .2f), RoundedCornerShape(2.dp))
                        .border(1.dp, y.alert, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = TextStyle(color = y.alert, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(2.dp).background(y.holo.copy(.15f))) {
                Box(Modifier.fillMaxWidth(.6f).height(2.dp).background(y.holo.copy(.6f)))
            }
            Spacer(Modifier.height(8.dp))

            if (!granted) {
                BasicText(
                    "YANIS n'a pas encore l'accès aux notifications Android.\n" +
                            "Sans cet accès, ce panneau reste vide.",
                    style = YanisType.labelSm.copy(color = y.inkDim)
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "◈ ACTIVER L'ACCÈS AUX NOTIFICATIONS",
                    Modifier.clickable(onClick = onGrant)
                        .background(y.holo.copy(.15f), RoundedCornerShape(2.dp))
                        .border(1.dp, y.holo, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    style = YanisType.label.copy(color = y.holo)
                )
                Spacer(Modifier.height(10.dp))
            }

            if (granted && notifs.isEmpty()) {
                BasicText(
                    "Aucune communication active.\nCanal sécurisé à l'écoute, Yanis.",
                    style = YanisType.labelSm.copy(color = y.inkDim)
                )
            }

            Column(Modifier.verticalScroll(rememberScrollState())) {
                notifs.take(8).forEach { n ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val nApp = EdithApp(n.appLabel, packages = listOf(n.pkg))
                        EdithIcon(
                            glyph = glyphFor(nApp),
                            accent = accentFor(nApp),
                            modifier = Modifier.size(26.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                n.appLabel,
                                style = TextStyle(color = y.holo, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                                maxLines = 1
                            )
                            if (n.title.isNotBlank()) {
                                BasicText(
                                    n.title,
                                    style = YanisType.labelSm.copy(color = y.ink, fontSize = 10.sp),
                                    maxLines = 1
                                )
                            }
                            if (n.text.isNotBlank()) {
                                BasicText(
                                    n.text,
                                    style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.5.sp),
                                    maxLines = 2
                                )
                            }
                            BasicText(
                                agoFr(n.postedAt),
                                style = TextStyle(color = y.inkFaint, fontSize = 8.5.sp, fontFamily = FontFamily.Monospace)
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(y.holo.copy(.10f)))
                }
            }
        }
    }
}
