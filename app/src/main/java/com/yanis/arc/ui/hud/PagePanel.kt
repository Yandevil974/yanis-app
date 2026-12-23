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
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.Pages
import java.time.ZoneId

private val accent = Color(0xFF4DA3FF)
private val link = Color(0xFF7ABEFF)
private val grid = Color(0xFF1E3A5F)
private val cellBg = Color(0xFF0B1424)
private val soft = Color(0xFF94A3B8)
private val ink = Color(0xFFF1F6FC)

private fun style(color: Color, size: TextUnit, bold: Boolean = false, align: TextAlign = TextAlign.Start, under: Boolean = false) = TextStyle(color = color, fontSize = size,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align, textDecoration = if (under) TextDecoration.Underline else null)

/** Page comparative, d'après la maquette validée : bleue, pleine largeur sur le grand écran, lisible sans Internet. */
@Composable
fun PagePanel(p: Pages.Page, others: List<Pages.Page>, onLink: (String) -> Unit, onPick: (Pages.Page) -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    BoxWithConstraints(modifier.background(Brush.verticalGradient(listOf(Color(0xFF10213F), Color(0xFF070D18), Color(0xFF050A12)))).pointerInput(Unit) {}) {
        val wide = maxWidth >= 560.dp
        val base = if (wide) 14.sp else if (p.columns.size > 3) 10.5.sp else 12.sp
        key(p.id) {
            // Le bas reste libre pour la console vocale.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
                .padding(start = if (wide) 28.dp else 14.dp, end = if (wide) 28.dp else 14.dp, top = 22.dp, bottom = 190.dp)) {
                BasicText("Y.A.N.I.S. · ${p.section.uppercase()}", style = style(accent, 11.sp).copy(letterSpacing = 3.sp))
                BasicText(p.title, Modifier.padding(top = 6.dp), style = style(ink, if (wide) 28.sp else 22.sp, bold = true))
                BasicText("Préparée par Claude · recherche du ${Pages.searched(p, zone)}", Modifier.padding(top = 4.dp), style = style(soft, 12.5.sp))
                BasicText("✓ Tableau lisible sans Internet", Modifier.padding(top = 10.dp, bottom = 14.dp).border(1.dp, Color(0xFF2B5C96), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp), style = style(link, 11.5.sp))

                Line("", p.columns.map { Triple(it, "", accent) }, base, bold = true, onLink)
                p.rows.forEach { r -> Line(r.name, r.values.map { Triple(it, "", ink) }, base, r.strong, onLink) }
                if (p.hasPrices) Line("Vérifier les prix", p.links.map { if (it.price.isEmpty()) Triple("—", "", soft) else Triple("Voir les prix ↗", it.price, link) }, base, false, onLink)
                if (p.hasBooking) Line("Réserver", p.links.map { if (it.book.isEmpty()) Triple("—", "", soft) else Triple("Réserver ↗", it.book, link) }, base, false, onLink)
                BasicText((if (p.hasPrices || p.hasBooking) "↗ Les liens ouvrent le site dans le navigateur, avec Internet. " else "") + "Les prix ont pu changer depuis la recherche.",
                    Modifier.padding(top = 8.dp), style = style(soft, 11.sp))

                val rest = others.filter { it.id != p.id }.take(4)
                if (wide) Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (p.advice.isNotEmpty()) Advice(p.advice, Modifier.weight(1.2f))
                    if (rest.isNotEmpty()) Others(rest, zone, onPick, Modifier.weight(1f))
                } else {
                    if (p.advice.isNotEmpty()) Advice(p.advice, Modifier.padding(top = 16.dp).fillMaxWidth())
                    if (rest.isNotEmpty()) Others(rest, zone, onPick, Modifier.padding(top = 18.dp).fillMaxWidth())
                }

                val hint = style(link, 12.sp, align = TextAlign.Center)
                BasicText("« Ouvre les pages de voyage » · « Page suivante » · « Stop » pour fermer", Modifier.padding(top = 22.dp).fillMaxWidth(), style = hint)
                val spoken = listOfNotNull(p.links.indexOfFirst { it.price.isNotEmpty() }.takeIf { it >= 0 }?.let { "« Vérifie les prix de ${p.columns[it]} »" },
                    p.links.indexOfLast { it.book.isNotEmpty() }.takeIf { it >= 0 }?.let { "« Réserve ${p.columns[it]} »" })
                if (spoken.isNotEmpty()) BasicText(spoken.joinToString(" · "), Modifier.padding(top = 6.dp).fillMaxWidth(), style = hint)
            }
        }
    }
}

/** Une ligne du tableau : texte, lien éventuel et couleur de chaque case. */
@Composable
private fun Line(name: String, cells: List<Triple<String, String, Color>>, size: TextUnit, bold: Boolean, onLink: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(cellBg)) {
        Box(Modifier.weight(1f).fillMaxHeight().border(.5.dp, grid).padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
            BasicText(name, style = style(if (bold) ink else soft, size, bold))
        }
        cells.forEach { (text, url, color) ->
            Box(Modifier.weight(1f).fillMaxHeight().border(.5.dp, grid).then(if (url.isEmpty()) Modifier else Modifier.clickable { onLink(url) })
                .padding(horizontal = 5.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                BasicText(text, style = style(color, size, bold, TextAlign.Center, url.isNotEmpty()))
            }
        }
    }
}

@Composable
private fun Advice(text: String, modifier: Modifier) {
    Column(modifier.border(1.dp, Color(0xFF2B5C96), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        BasicText("L'avis de Claude", style = style(accent, 13.sp, bold = true))
        BasicText(text, Modifier.padding(top = 6.dp), style = style(ink, 13.sp).copy(lineHeight = 19.sp))
    }
}

@Composable
private fun Others(list: List<Pages.Page>, zone: ZoneId, onPick: (Pages.Page) -> Unit, modifier: Modifier) {
    Column(modifier) {
        BasicText("MES AUTRES PAGES", style = style(accent, 11.sp).copy(letterSpacing = 3.sp))
        list.forEach { o ->
            Row(Modifier.fillMaxWidth().clickable { onPick(o) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(o.title, Modifier.weight(1f), style = style(ink, 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(Pages.day(o, zone), Modifier.padding(start = 8.dp), style = style(soft, 12.sp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF17263B)))
        }
    }
}
