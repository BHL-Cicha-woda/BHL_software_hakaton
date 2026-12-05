package pl.krykom.ui.resident

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.krykom.Graph
import pl.krykom.data.MessageEntity
import pl.krykom.proto.Templates
import pl.krykom.ui.BigButton
import pl.krykom.ui.Card
import pl.krykom.ui.Centered
import pl.krykom.ui.Chip
import pl.krykom.ui.K
import pl.krykom.ui.SectionTitle
import pl.krykom.ui.timeAgo

/** Top status strip: crisis mode, neighbours, battery role. */
@Composable
fun StatusStrip() {
    val diag by Graph.engine.diag.collectAsState()
    Graph.prefs.changes.collectAsState().value
    val relay = Graph.power.isRelay()
    Column(Modifier.fillMaxWidth().background(K.surface).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Graph.prefs.crisisMode) Chip("Tryb kryzysowy", K.red, Icons.Default.Shield) else Chip("Tryb kryzysowy wył.", K.muted)
            Chip("Urządzenia obok: ${diag.neighborCount}", if (diag.neighborCount > 0) K.green else K.amber, Icons.Default.Devices)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (relay) Icons.Default.SwapHoriz else Icons.Default.BatteryAlert, null, tint = if (relay) K.green else K.amber)
            Text("  ${Graph.power.roleLabel()} (${Graph.power.batteryPercent}%)", color = K.text, fontSize = 15.sp)
        }
        if (diag.bleStatus != "aktywny" && Graph.prefs.crisisMode) Text("Bluetooth: ${diag.bleStatus}", color = K.amber, fontSize = 15.sp)
    }
}

/** Honest confirmation: say when there was no GPS fix to attach. */
fun sosSentText() = if (Graph.location.e6().let { it.first != 0 || it.second != 0 }) "SOS wysłane z lokalizacją"
    else "SOS wysłane – bez lokalizacji (brak GPS)"

/** Hold for 2 s to send SOS with location – no further questions. */
@Composable
fun SosButton(modifier: Modifier = Modifier, size: Int = 220) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size((size - 20).dp).background(K.red, CircleShape).pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(2000, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val err = Graph.messenger.sendTemplate(Templates.SOS)
                        Toast.makeText(ctx, err ?: sosSentText(), Toast.LENGTH_LONG).show()
                    }
                    tryAwaitRelease()
                    if (progress.value < 1f) job.cancel()
                    scope.launch { progress.snapTo(0f) }
                })
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SOS", fontSize = 64.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text("przytrzymaj 2 s", fontSize = 17.sp, color = Color.White)
            }
        }
        Canvas(Modifier.size(size.dp)) {
            drawArc(Color.White, -90f, 360f * progress.value, false, style = Stroke(width = 14.dp.toPx()))
        }
    }
}

@Composable
fun ResidentHome(onOpenAlert: (String) -> Unit) {
    val ctx = LocalContext.current
    val alerts by remember { Graph.db.dao().alerts() }.collectAsState(initial = emptyList())
    Graph.prefs.changes.collectAsState().value
    val critical = Graph.prefs.criticalMode
    val lang = Graph.prefs.lang

    Column(Modifier.fillMaxSize().background(if (critical) Color.Black else K.bg)) {
        StatusStrip()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SosButton()
            if (!critical) {
                fun send(t: Int) {
                    val err = Graph.messenger.sendTemplate(t)
                    Toast.makeText(ctx, err ?: "Wysłano: ${Templates.label(t, lang)}", Toast.LENGTH_SHORT).show()
                }
                BigButton(Templates.label(Templates.SAFE, lang), K.green, icon = Icons.Default.CheckCircle) { send(Templates.SAFE) }
                BigButton(Templates.label(Templates.NEED_HELP, lang), K.amber, textColor = Color.Black, icon = Icons.Default.PanTool) { send(Templates.NEED_HELP) }
                BigButton(Templates.label(Templates.NEED_MEDS, lang), K.blue, textColor = Color.Black, icon = Icons.Default.LocalPharmacy) { send(Templates.NEED_MEDS) }
            }
            SectionTitle("Komunikaty służb")
            if (alerts.isEmpty()) Centered("Brak komunikatów")
            alerts.forEach { AlertRow(it) { onOpenAlert(it.id) } }
        }
    }
}

@Composable
fun AlertRow(a: MessageEntity, onClick: () -> Unit) {
    val lang = Graph.prefs.lang
    Card(Modifier.clickable(onClick = onClick), border = if (a.cancelled) null else K.levelColor(a.level)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(K.levelName(a.level), K.levelColor(a.level))
            Chip("Zweryfikowany", K.green, Icons.Default.Verified)
            if (a.cancelled) Chip("ODWOŁANY / NIEAKTUALNY", K.muted)
        }
        Text(Templates.label(a.template, lang), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = K.text)
        Text(a.text, fontSize = 18.sp, color = K.text)
        Text(timeAgo(a.createdAt) + if (a.response >= 0) " · odpowiedziano: ${Templates.label(a.response, lang)}" else "",
            color = K.muted, fontSize = 14.sp, textAlign = TextAlign.Start)
    }
}
