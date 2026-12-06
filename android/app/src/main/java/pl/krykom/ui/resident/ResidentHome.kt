package pl.krykom.ui.resident

import androidx.compose.material.icons.filled.LocalShipping
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusStrip() {
    val diag by Graph.engine.diag.collectAsState()
    Graph.prefs.changes.collectAsState().value
    val relay = Graph.power.isRelay()
    Column(
        Modifier.fillMaxWidth().background(K.surface, RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (Graph.prefs.crisisMode) Chip("Tryb kryzysowy", K.red, Icons.Default.Shield) else Chip("Tryb kryzysowy wył.", K.muted)
            Chip("Obok: ${diag.neighborCount}", if (diag.neighborCount > 0) K.green else K.amber, Icons.Default.Devices)
            Chip("${Graph.power.batteryPercent}%", if (relay) K.green else K.amber, if (relay) Icons.Default.BatteryFull else Icons.Default.BatteryAlert)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (relay) Icons.Default.SwapHoriz else Icons.Default.BatteryAlert, null, Modifier.size(20.dp), tint = if (relay) K.green else K.amber)
            Text("  ${Graph.power.roleLabel()}", color = K.muted, fontSize = 14.sp)
        }
        if (diag.bleStatus != "aktywny" && Graph.prefs.crisisMode) Text("Bluetooth: ${diag.bleStatus}", color = K.amber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Honest confirmation: say when there was no GPS fix to attach. */
fun sosSentText() = if (Graph.location.e6().let { it.first != 0 || it.second != 0 }) "SOS wysłane z lokalizacją"
    else "SOS wysłane – bez lokalizacji (brak GPS)"

/** Hold for 2 s to send SOS with location – no further questions. A soft pulsing halo invites the press. */
@Composable
fun SosButton(modifier: Modifier = Modifier, size: Int = 230) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val pulse by rememberInfiniteTransition(label = "sos").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "halo",
    )
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size.dp)) {
            val r = this.size.minDimension / 2
            drawCircle(K.red.copy(alpha = 0.28f * (1 - pulse)), radius = r * (0.82f + 0.18f * pulse))
            drawCircle(K.red.copy(alpha = 0.12f), radius = r * 0.9f)
        }
        Box(
            Modifier.size((size - 46).dp)
                .background(Brush.radialGradient(listOf(Color(0xFFFF6B6B), K.red, K.redDark)), CircleShape)
                .border(4.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .pointerInput(Unit) {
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
                Text("SOS", fontSize = 66.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 2.sp)
                Text("przytrzymaj 2 s", fontSize = 16.sp, color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Medium)
            }
        }
        Canvas(Modifier.size((size - 30).dp)) {
            drawArc(Color.White, -90f, 360f * progress.value, false, style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
fun ResidentHome(onOpenAlert: (String) -> Unit) {
    val ctx = LocalContext.current
    val alerts by remember { Graph.db.dao().alerts() }.collectAsState(initial = emptyList())
    Graph.prefs.changes.collectAsState().value
    val lang = Graph.prefs.lang

    Column(Modifier.fillMaxSize().background(K.bg)) {
        StatusStrip()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HelpComingCard()
            SosButton()
            run {
                fun send(t: Int) {
                    val err = Graph.messenger.sendTemplate(t)
                    Toast.makeText(ctx, err ?: "Wysłano: ${Templates.label(t, lang)}", Toast.LENGTH_SHORT).show()
                }
                Column(Modifier.fillMaxWidth()) {
                    SectionTitle("Jednym dotknięciem")
                    Text("Wysyła od razu, razem z Twoją lokalizacją", color = K.muted, fontSize = 14.sp)
                }
                BigButton(Templates.label(Templates.SAFE, lang), K.green, icon = Icons.Default.CheckCircle) { send(Templates.SAFE) }
                BigButton(Templates.label(Templates.NEED_HELP, lang), K.amber, textColor = Color.Black, icon = Icons.Default.PanTool) { send(Templates.NEED_HELP) }
                BigButton(Templates.label(Templates.NEED_MEDS, lang), K.blue, textColor = Color.Black, icon = Icons.Default.LocalPharmacy) { send(Templates.NEED_MEDS) }
            }
            Box(Modifier.fillMaxWidth()) { SectionTitle("Komunikaty służb") }
            if (alerts.isEmpty()) Centered("Brak komunikatów")
            alerts.forEach { AlertRow(it) { onOpenAlert(it.id) } }
        }
    }
}

/** Staff confirmed the SOS: "help is on the way", until the resident taps OK (or 6 h pass). */
@Composable
private fun HelpComingCard() {
    val me = Graph.myCode ?: return
    val since = remember { System.currentTimeMillis() / 1000 - 6 * 3600 }
    val help by remember { Graph.db.dao().helpComing(me, since) }.collectAsState(initial = null)
    val h = help ?: return
    Column(
        Modifier.fillMaxWidth().background(K.blue, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.LocalShipping, null, Modifier.size(36.dp), tint = Color.Black)
            Text("  Pomoc jest w drodze", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.Black)
        }
        if (h.text.isNotBlank()) Text(h.text, fontSize = 20.sp, color = Color.Black, fontWeight = FontWeight.Bold)
        Text("Służby przyjęły Twoje zgłoszenie · ${timeAgo(h.createdAt)}. Zostań w miejscu, jeśli to bezpieczne.", fontSize = 16.sp, color = Color.Black)
        BigButton("OK, rozumiem", Color.Black, icon = Icons.Default.CheckCircle) { Graph.db.dao().markRead(h.id) }
    }
}

@Composable
fun AlertRow(a: MessageEntity, onClick: () -> Unit) {
    val lang = Graph.prefs.lang
    Card(Modifier.clickable(onClick = onClick), border = if (a.cancelled) null else K.levelColor(a.level)) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
