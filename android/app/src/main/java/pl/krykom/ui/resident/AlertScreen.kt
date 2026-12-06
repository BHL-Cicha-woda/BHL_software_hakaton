package pl.krykom.ui.resident

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.Brush
import pl.krykom.ui.darker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.proto.AlertLevel
import pl.krykom.proto.Templates
import pl.krykom.ui.BigButton
import pl.krykom.ui.K
import pl.krykom.ui.timeAgo

/** Full-screen staff alert: verified badge, text, three one-tap replies (sent with location). */
@Composable
fun AlertScreen(alertId: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val alert by remember(alertId) { Graph.db.dao().messageFlow(alertId) }.collectAsState(initial = null)
    var address by remember { mutableStateOf("") }
    val a = alert ?: return
    val lang = Graph.prefs.lang
    val color = K.levelColor(a.level)
    val onColor = if (a.level == AlertLevel.ALARM) Color.White else Color.Black

    LaunchedEffect(a.id) { if (!Graph.prefs.staffMode) Graph.messenger.markAlertRead(a) }

    // While the siren sounds: screen on, shown over the lock screen, full brightness, and flashing.
    val ringing by Graph.alarm.ringing.collectAsState()
    val activity = ctx as? android.app.Activity
    DisposableEffect(ringing) {
        val w = activity?.window
        if (ringing && w != null) {
            activity.setShowWhenLocked(true); activity.setTurnScreenOn(true)
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            w.attributes = w.attributes.apply { screenBrightness = 1f }
        }
        onDispose {
            if (w != null) {
                activity.setShowWhenLocked(false); activity.setTurnScreenOn(false)
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                w.attributes = w.attributes.apply { screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
        }
    }
    val flash by rememberInfiniteTransition(label = "flash").animateFloat(
        0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "flash",
    )
    val flashOn = ringing && flash < 0.5f

    fun reply(code: Int) {
        Graph.alarm.dismiss()
        Graph.messenger.respondToAlert(a, code, address.trim())
        Toast.makeText(ctx, "Wysłano do służb: ${Templates.label(code, lang)}", Toast.LENGTH_LONG).show()
        onClose()
    }

    Column(
        Modifier.fillMaxSize()
            .background(if (ringing && !flashOn) Brush.verticalGradient(listOf(if (onColor == Color.White) Color.Black else Color.White, color.darker(0.5f)))
                else Brush.verticalGradient(listOf(color, color.darker(0.7f))))
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(onColor.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (a.level == AlertLevel.INFO) Icons.Default.Info else Icons.Default.Warning, null, Modifier.size(34.dp), tint = onColor)
            }
            Text("  " + K.levelName(a.level), fontSize = 38.sp, fontWeight = FontWeight.Black, color = onColor, letterSpacing = 1.sp)
        }
        Row(Modifier.background(Color.White, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Verified, null, tint = K.green)
            Text("  Zweryfikowany komunikat służb", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Column(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(20.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (a.cancelled) Text("Ten komunikat został odwołany lub zastąpiony nowszym.", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(Templates.label(a.template, lang), fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(a.text, fontSize = 23.sp, color = Color.White, lineHeight = 30.sp)
            Text("${timeAgo(a.createdAt)}${if (a.radiusM > 0) " · obszar ${a.radiusM} m" else ""}", color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp)
        }

        if (!Graph.prefs.staffMode) {
            Text("Odpowiedz jednym dotknięciem", color = onColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            BigButton(Templates.label(Templates.SAFE, lang), K.green, icon = Icons.Default.CheckCircle, sub = "wyślę z lokalizacją") { reply(Templates.SAFE) }
            BigButton(Templates.label(Templates.NEED_HELP, lang), Color(0xFF1A1A1A), icon = Icons.Default.PanTool, sub = "służby zobaczą, gdzie jesteś") { reply(Templates.NEED_HELP) }
            BigButton(Templates.label(Templates.CANNOT_EVACUATE, lang), K.purple, icon = Icons.Default.Accessible, sub = "np. osoba leżąca, brak transportu") { reply(Templates.CANNOT_EVACUATE) }
            OutlinedTextField(
                address, { address = it }, label = { Text("Adres / piętro (opcjonalnie)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    focusedTextColor = Color.Black, unfocusedTextColor = Color.Black, focusedLabelColor = Color.Black, unfocusedLabelColor = Color.DarkGray,
                    focusedBorderColor = Color.Black, unfocusedBorderColor = Color.Transparent),
            )
        }
        BigButton("Rozumiem", Color.White, textColor = Color.Black, icon = Icons.Default.ThumbUp) {
            Graph.alarm.dismiss()
            onClose()
        }
    }
}
