package com.yanis.arc.ui.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.TaskQueue

/**
 * Tâches de fond sous le cœur du réacteur : une pastille par tâche (nom + « en cours », « prêt », « fait »).
 * Rien à toucher : tout se pilote à la voix (« où en es-tu ? », « annule », « efface tout »).
 */
@Composable
fun TaskPills(modifier: Modifier = Modifier) {
    val list by TaskQueue.tasks.collectAsState()
    if (list.isEmpty()) return
    Column(modifier.padding(top = 230.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.takeLast(5).forEach { t ->
            val (color, text) = when (t.state) {
                TaskQueue.State.RUNNING -> Color(0xFF38BDF8) to "en cours"
                TaskQueue.State.READY -> Color(0xFFFBBF24) to "prêt"
                TaskQueue.State.HEARD -> Color(0xFF4ADE80) to "fait"
                TaskQueue.State.FAILED -> Color(0xFFF87171) to "échec"
            }
            BasicText("${t.title}  ·  $text",
                Modifier.background(Color.Black.copy(alpha = .55f), RoundedCornerShape(50))
                    .border(1.dp, color, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace),
                maxLines = 1)
        }
    }
}
