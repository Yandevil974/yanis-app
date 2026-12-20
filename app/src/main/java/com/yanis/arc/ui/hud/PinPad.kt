package com.yanis.arc.ui.hud

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.PinLockStore
import com.yanis.arc.ui.theme.LocalYanis
import kotlinx.coroutines.delay

private val pinTitleStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 13.sp,
    letterSpacing = 2.5.sp,
    textAlign = TextAlign.Center
)

private val pinSubStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = 11.sp,
    lineHeight = 15.sp,
    textAlign = TextAlign.Center
)

private val pinKeyStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 20.sp,
    textAlign = TextAlign.Center
)

private val pinActionKeyStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 10.sp,
    letterSpacing = 1.4.sp,
    textAlign = TextAlign.Center
)

/**
 * ÉCRAN DE DÉVERROUILLAGE À 4 CHIFFRES (Lot C / v61).
 * Utilise strictement la palette active de YANIS (`LocalYanis.current`).
 */
@Composable
fun PinPadScreen(
    title: String,
    subtitle: String,
    onUnlocked: () -> Unit,
    onCancel: () -> Unit
) {
    val y = LocalYanis.current
    val ctx = LocalContext.current

    var digits by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cooldownSec by remember {
        mutableStateOf(((PinLockStore.cooldownRemainingMs(ctx) + 999L) / 1000L).toInt())
    }

    BackHandler { onCancel() }

    LaunchedEffect(Unit) {
        while (true) {
            val rem = PinLockStore.cooldownRemainingMs(ctx)
            cooldownSec = if (rem > 0L) ((rem + 999L) / 1000L).toInt() else 0
            delay(500L)
        }
    }

    fun onDigit(d: Char) {
        if (cooldownSec > 0 || digits.length >= 4) return
        errorMsg = null
        val next = digits + d
        digits = next
        if (next.length == 4) {
            if (PinLockStore.verify(ctx, next)) {
                onUnlocked()
            } else {
                digits = ""
                val rem = PinLockStore.cooldownRemainingMs(ctx)
                if (rem > 0L) {
                    cooldownSec = ((rem + 999L) / 1000L).toInt()
                    errorMsg = "5 essais incorrects · pause de sécurité."
                } else {
                    val fails = PinLockStore.failedAttempts(ctx)
                    errorMsg = "Code incorrect ($fails/${PinLockStore.MAX_ATTEMPTS})."
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(y.bg0.copy(alpha = 0.96f))
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxHeight < 520.dp || maxWidth < 340.dp
        val keySize = if (compact) 54.dp else 66.dp

        Column(
            Modifier
                .widthIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .background(y.bg1, RoundedCornerShape(10.dp))
                .border(1.dp, y.holo.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 20.dp, vertical = if (compact) 14.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("◈ SÉCURITÉ YANIS", style = pinActionKeyStyle, color = y.holo)
            Spacer(Modifier.height(6.dp))
            Text(title, style = pinTitleStyle, color = y.ink)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = pinSubStyle, color = y.inkDim)

            Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
            PinDotsRow(filled = digits.length, hasError = errorMsg != null || cooldownSec > 0)
            Spacer(Modifier.height(10.dp))

            val liveNote = when {
                cooldownSec > 0 -> "Trop d'essais · réessaie dans ${cooldownSec} s."
                errorMsg != null -> errorMsg
                else -> null
            }
            if (liveNote != null) {
                Text(liveNote, style = pinSubStyle, color = y.alert)
            } else {
                Spacer(Modifier.height(15.dp))
            }

            Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
            PinKeypadGrid(
                keySize = keySize,
                enabled = cooldownSec == 0,
                onDigit = ::onDigit,
                onBackspace = { if (digits.isNotEmpty()) digits = digits.dropLast(1) },
                onCancel = onCancel
            )
        }
    }
}

/**
 * ASSISTANT DE CRÉATION / MODIFICATION DU CODE À 4 CHIFFRES (2 étapes).
 */
@Composable
fun PinSetupOverlay(
    title: String,
    onSaved: () -> Unit,
    onCancel: () -> Unit
) {
    val y = LocalYanis.current
    val ctx = LocalContext.current

    var firstPin by remember { mutableStateOf<String?>(null) }
    var digits by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    BackHandler { onCancel() }

    fun onDigit(d: Char) {
        if (digits.length >= 4) return
        errorMsg = null
        val next = digits + d
        digits = next
        if (next.length == 4) {
            if (firstPin == null) {
                firstPin = next
                digits = ""
            } else {
                if (firstPin == next) {
                    if (PinLockStore.setPin(ctx, next)) {
                        onSaved()
                    } else {
                        firstPin = null
                        digits = ""
                        errorMsg = "Le coffre du téléphone a refusé l'écriture."
                    }
                } else {
                    firstPin = null
                    digits = ""
                    errorMsg = "Les deux codes ne correspondent pas. Recommence."
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(y.bg0.copy(alpha = 0.96f))
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxHeight < 520.dp || maxWidth < 340.dp
        val keySize = if (compact) 54.dp else 66.dp

        Column(
            Modifier
                .widthIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .background(y.bg1, RoundedCornerShape(10.dp))
                .border(1.dp, y.holo.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 20.dp, vertical = if (compact) 14.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = pinTitleStyle, color = y.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                if (firstPin == null) "Étape 1/2 · Choisis 4 chiffres."
                else "Étape 2/2 · Tape une seconde fois les mêmes 4 chiffres.",
                style = pinSubStyle,
                color = if (firstPin == null) y.inkDim else y.holo
            )

            Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
            PinDotsRow(filled = digits.length, hasError = errorMsg != null)
            Spacer(Modifier.height(10.dp))

            if (errorMsg != null) {
                Text(errorMsg ?: "", style = pinSubStyle, color = y.alert)
            } else {
                Spacer(Modifier.height(15.dp))
            }

            Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
            PinKeypadGrid(
                keySize = keySize,
                enabled = true,
                onDigit = ::onDigit,
                onBackspace = { if (digits.isNotEmpty()) digits = digits.dropLast(1) },
                onCancel = onCancel
            )
        }
    }
}

@Composable
private fun PinDotsRow(filled: Int, hasError: Boolean) {
    val y = LocalYanis.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 4) {
            val active = i < filled
            val borderCol = when {
                hasError -> y.alert
                active -> y.holo
                else -> y.inkDim.copy(alpha = 0.5f)
            }
            Box(
                Modifier
                    .size(16.dp)
                    .background(
                        if (active) y.holo.copy(alpha = 0.85f) else y.bg2,
                        CircleShape
                    )
                    .border(1.5.dp, borderCol, CircleShape)
            )
        }
    }
}

@Composable
private fun PinKeypadGrid(
    keySize: Dp,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onCancel: () -> Unit
) {
    val y = LocalYanis.current
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9')
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { ch ->
                    Box(
                        Modifier
                            .size(keySize)
                            .background(y.bg2, CircleShape)
                            .border(
                                1.dp,
                                if (enabled) y.holo.copy(alpha = 0.5f) else y.line,
                                CircleShape
                            )
                            .clickable(enabled = enabled) { onDigit(ch) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            ch.toString(),
                            style = pinKeyStyle,
                            color = if (enabled) y.ink else y.inkFaint
                        )
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(keySize)
                    .background(y.bg2, CircleShape)
                    .border(1.dp, y.alert.copy(alpha = 0.55f), CircleShape)
                    .clickable { onCancel() },
                contentAlignment = Alignment.Center
            ) {
                Text("FERMER", style = pinActionKeyStyle, color = y.alert)
            }
            Box(
                Modifier
                    .size(keySize)
                    .background(y.bg2, CircleShape)
                    .border(
                        1.dp,
                        if (enabled) y.holo.copy(alpha = 0.5f) else y.line,
                        CircleShape
                    )
                    .clickable(enabled = enabled) { onDigit('0') },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "0",
                    style = pinKeyStyle,
                    color = if (enabled) y.ink else y.inkFaint
                )
            }
            Box(
                Modifier
                    .size(keySize)
                    .background(y.bg2, CircleShape)
                    .border(1.dp, y.line, CircleShape)
                    .clickable(enabled = enabled) { onBackspace() },
                contentAlignment = Alignment.Center
            ) {
                Text("⌫", style = pinKeyStyle, color = y.inkDim)
            }
        }
    }
}
