package com.emile.tvremote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emile.tvremote.DefaultShortcuts
import com.emile.tvremote.RemoteViewModel
import com.emile.tvremote.atv.ConnectionState
import com.emile.tvremote.atv.KeyCodes
import com.emile.tvremote.atv.RemoteConnection
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

private val Panel = Color(0xFF171412)
private val Line = Color(0xFF2B2521)
private val Muted = Color(0xFFB8AFA3)

@Composable
fun RemoteScreen(vm: RemoteViewModel) {
    val connection by vm.connection.collectAsState()
    val conn = connection
    val fallback = remember { MutableStateFlow<ConnectionState>(ConnectionState.Connecting) }
    val state by (conn?.state ?: fallback).collectAsState()
    val haptic = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }

    fun key(code: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        conn?.key(code)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // En-tête : TV, état de la connexion, veille
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).pointerInput(Unit) { detectTapGestures(onLongPress = { showMenu = true }) }) {
                val (label, color) = when (val s = state) {
                    ConnectionState.Connected -> "Connectée" to Color(0xFF7EE2A8)
                    ConnectionState.Connecting -> "Connexion…" to Muted
                    ConnectionState.Idle -> "En pause" to Muted
                    is ConnectionState.Failed -> s.message to Color(0xFFFF8A80)
                }
                Text(label, fontSize = 13.sp, color = color)
                Text(vm.tvName.ifBlank { "TV" }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { showMenu = true }) { Text("TV") }
            RoundKey("Veille", diameter = 48.dp, color = Color(0xFFFF7B7B)) { key(KeyCodes.POWER) }
        }

        val failed = state as? ConnectionState.Failed
        if (failed?.maybeUnpaired == true) {
            OutlinedButton(onClick = { vm.forgetTv(resetIdentity = false) }, modifier = Modifier.fillMaxWidth()) {
                Text("La TV ne reconnaît plus la télécommande : réassocier")
            }
        }

        DPad(onKey = { key(it) })

        KeyRow(
            "Retour" to { key(KeyCodes.BACK) },
            "Accueil" to { key(KeyCodes.HOME) },
            "Menu" to { key(KeyCodes.MENU) },
        )
        KeyRow(
            "Vol −" to { key(KeyCodes.VOLUME_DOWN) },
            "Muet" to { key(KeyCodes.VOLUME_MUTE) },
            "Vol +" to { key(KeyCodes.VOLUME_UP) },
        )
        KeyRow(
            "Préc." to { key(KeyCodes.MEDIA_PREVIOUS) },
            "Lecture / Pause" to { key(KeyCodes.MEDIA_PLAY_PAUSE) },
            "Suiv." to { key(KeyCodes.MEDIA_NEXT) },
        )

        TouchPad(onKey = { key(it) })

        Keyboard(conn, prefill = vm.keyboardPrefill, onPrefillUsed = { vm.keyboardPrefill = "" })

        SectionLabel("Ouvrir une app")
        (listOf(com.emile.tvremote.Shortcut("TV Launcher")) + DefaultShortcuts).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { shortcut ->
                    PadButton(shortcut.label, Modifier.weight(1f), height = 46.dp, fontSize = 13.sp) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        conn?.openLink(
                            if (shortcut.label == "TV Launcher") "tvlauncher://open?name=launcher" else shortcut.link
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            "Les raccourcis passent par TV Launcher : il doit être installé sur la TV.",
            fontSize = 12.sp,
            color = Muted,
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showMenu) {
        AlertDialog(
            onDismissRequest = { showMenu = false },
            title = { Text(vm.tvName.ifBlank { "TV" }) },
            text = { Text("Changer de TV, ou réassocier si la TV ne répond plus aux commandes.") },
            confirmButton = {
                TextButton(onClick = {
                    showMenu = false
                    vm.forgetTv(resetIdentity = false)
                }) { Text("Changer de TV / réassocier") }
            },
            dismissButton = { TextButton(onClick = { showMenu = false }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
}

/** Bouton qui répète l'action tant qu'on le garde appuyé (pratique pour défiler). */
private fun Modifier.repeatOnHold(onRepeat: () -> Unit): Modifier = this.pointerInput(Unit) {
    coroutineScope {
        awaitEachGesture {
            awaitFirstDown()
            onRepeat()
            val repeater = launch {
                delay(420)
                while (isActive) {
                    onRepeat()
                    delay(110)
                }
            }
            waitForUpOrCancellation()
            repeater.cancel()
        }
    }
}

@Composable
private fun DPad(onKey: (Int) -> Unit) {
    val action by rememberUpdatedState(onKey)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(250.dp)
                .clip(CircleShape)
                .background(Panel)
                .border(1.dp, Line, CircleShape)
        ) {
            val arrows = listOf(
                Triple(KeyCodes.DPAD_UP, Alignment.TopCenter, 0f),
                Triple(KeyCodes.DPAD_RIGHT, Alignment.CenterEnd, 90f),
                Triple(KeyCodes.DPAD_DOWN, Alignment.BottomCenter, 180f),
                Triple(KeyCodes.DPAD_LEFT, Alignment.CenterStart, 270f),
            )
            arrows.forEach { (code, align, angle) ->
                Box(
                    Modifier
                        .align(align)
                        .size(76.dp)
                        .clip(CircleShape)
                        .repeatOnHold { action(code) },
                    contentAlignment = Alignment.Center,
                ) { Chevron(angle) }
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(100.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .pointerInput(Unit) { detectTapGestures(onTap = { action(KeyCodes.DPAD_CENTER) }) },
                contentAlignment = Alignment.Center,
            ) {
                Text("OK", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0B0A09))
            }
        }
    }
}

@Composable
private fun Chevron(angle: Float) {
    Canvas(Modifier.size(26.dp)) {
        rotate(angle) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * 0.2f, h * 0.68f)
                lineTo(w * 0.5f, h * 0.32f)
                lineTo(w * 0.8f, h * 0.68f)
            }
            drawPath(path, Color(0xFFC9CCD2), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun KeyRow(vararg keys: Pair<String, () -> Unit>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        keys.forEach { (label, action) ->
            PadButton(label, Modifier.weight(1f), onClick = action)
        }
    }
}

@Composable
private fun PadButton(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = 52.dp,
    fontSize: TextUnit = 15.sp,
    onClick: () -> Unit,
) {
    val action by rememberUpdatedState(onClick)
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .pointerInput(Unit) { detectTapGestures(onTap = { action() }) },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = fontSize, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun RoundKey(label: String, diameter: Dp, color: Color, onClick: () -> Unit) {
    val action by rememberUpdatedState(onClick)
    Box(
        Modifier
            .size(diameter)
            .clip(CircleShape)
            .background(Panel)
            .border(1.dp, Line, CircleShape)
            .semantics { contentDescription = label }
            .pointerInput(Unit) { detectTapGestures(onTap = { action() }) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color, startAngle = -60f, sweepAngle = 300f, useCenter = false, style = stroke)
            drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height * 0.45f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
    }
}

/** Pavé tactile : glisser = flèches (en continu), toucher = OK. */
@Composable
private fun TouchPad(onKey: (Int) -> Unit) {
    val action by rememberUpdatedState(onKey)
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .pointerInput(Unit) { detectTapGestures(onTap = { action(KeyCodes.DPAD_CENTER) }) }
            .pointerInput(Unit) {
                var acc = Offset.Zero
                val step = 70.dp.toPx()
                detectDragGestures(
                    onDragStart = { acc = Offset.Zero },
                    onDrag = { change, delta ->
                        change.consume()
                        acc += delta
                        if (abs(acc.x) > step || abs(acc.y) > step) {
                            if (abs(acc.x) > abs(acc.y)) {
                                action(if (acc.x > 0) KeyCodes.DPAD_RIGHT else KeyCodes.DPAD_LEFT)
                            } else {
                                action(if (acc.y > 0) KeyCodes.DPAD_DOWN else KeyCodes.DPAD_UP)
                            }
                            acc = Offset.Zero
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("Pavé tactile : glisse pour naviguer, touche pour OK", fontSize = 13.sp, color = Muted)
    }
}

/** Clavier : tape dans le champ actif de la TV (recherche dans Netflix, YouTube…). */
@Composable
private fun Keyboard(conn: RemoteConnection?, prefill: String, onPrefillUsed: () -> Unit) {
    var text by remember { mutableStateOf("") }
    // Titre proposé par l'IA : prêt à être envoyé dans la recherche de l'app ouverte
    LaunchedEffect(prefill) {
        if (prefill.isNotBlank()) {
            text = prefill
            onPrefillUsed()
        }
    }
    fun send() {
        if (text.isNotEmpty()) {
            conn?.text(text)
            text = ""
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Clavier (sélectionne d'abord un champ de recherche sur la TV)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Texte à envoyer") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { send() }, modifier = Modifier.height(56.dp)) { Text("Envoyer") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PadButton("Effacer", Modifier.weight(1f), height = 44.dp) { conn?.key(KeyCodes.DEL) }
            PadButton("Entrée", Modifier.weight(1f), height = 44.dp) { conn?.key(KeyCodes.ENTER) }
        }
    }
}
