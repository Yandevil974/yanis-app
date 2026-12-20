package com.yanis.arc.ui.hud

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.listInstalledApps
import com.yanis.arc.listInstalledAppsRaw
import com.yanis.arc.ui.theme.LocalYanis

/**
 * TIROIR D'APPLICATIONS COMPLET (App Drawer) comme un launcher classique :
 * grille scrollable de TOUTES les applis installées avec LEURS VRAIES ICÔNES et noms.
 * S'ouvre en overlay sur le dashboard SHIELD ou sur l'hologramme.
 */
@Composable
fun AppDrawer(onClose: () -> Unit, onPickApp: (EdithApp) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val y = LocalYanis.current
    val allApps = remember { listInstalledApps(ctx) }

    Box(Modifier.fillMaxSize()
        .background(Color.Black.copy(alpha = 0.92f))
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            // En-tête
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    BasicText("◈ TOUTES LES APPLICATIONS",
                        style = TextStyle(color = y.holo, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
                    BasicText("${allApps.size} applications installées",
                        style = TextStyle(color = y.inkDim, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace))
                }
                BasicText("✕  FERMER",
                    Modifier.clickable(onClick = onClose)
                        .background(y.alert.copy(alpha=.2f), RoundedCornerShape(2.dp))
                        .border(1.dp, y.alert, RoundedCornerShape(2.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    style = TextStyle(color = y.alert, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
            }
            Spacer(Modifier.height(12.dp))

            // Grille d'applications scrollable
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 82.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(allApps, key = { it.packages.first() }) { app ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable {
                                onPickApp(app)
                                onClose()
                            }
                            .padding(4.dp)
                    ) {
                        EdithIcon(glyph = glyphFor(app), modifier = Modifier.size(46.dp), accent = accentFor(app))
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            // v85 : libellé net et plus lisible
                            if (app.label.length > 12) app.label.take(11) + "…" else app.label,
                            style = TextStyle(color = Color(0xFFECF8FF), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
