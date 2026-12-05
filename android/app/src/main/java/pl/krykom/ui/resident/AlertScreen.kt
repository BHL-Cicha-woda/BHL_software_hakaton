package pl.krykom.ui.resident

import android.widget.Toast
import androidx.compose.foundation.background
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

    fun reply(code: Int) {
        Graph.alarm.dismiss()
        Graph.messenger.respondToAlert(a, code, address.trim())
        Toast.makeText(ctx, "Wysłano do służb: ${Templates.label(code, lang)}", Toast.LENGTH_LONG).show()
        onClose()
    }

    Column(
        Modifier.fillMaxSize().background(color).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(K.levelName(a.level), fontSize = 40.sp, fontWeight = FontWeight.Black, color = onColor)
        Row(Modifier.background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Verified, null, tint = K.green)
            Text("  ✓ Zweryfikowany komunikat służb", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        if (a.cancelled) Text("Ten komunikat został odwołany lub zastąpiony nowszym.", color = onColor, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(Templates.label(a.template, lang), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = onColor)
        Text(a.text, fontSize = 24.sp, color = onColor)
        Text("${timeAgo(a.createdAt)}${if (a.radiusM > 0) " · obszar ${a.radiusM} m" else ""}", color = onColor, fontSize = 15.sp)

        if (!Graph.prefs.staffMode) {
            Text("Odpowiedz jednym dotknięciem (z lokalizacją):", color = onColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            BigButton(Templates.label(Templates.SAFE, lang), K.green, icon = Icons.Default.CheckCircle) { reply(Templates.SAFE) }
            BigButton(Templates.label(Templates.NEED_HELP, lang), Color.Black, icon = Icons.Default.PanTool) { reply(Templates.NEED_HELP) }
            BigButton(Templates.label(Templates.CANNOT_EVACUATE, lang), Color(0xFF4A148C), icon = Icons.Default.Accessible) { reply(Templates.CANNOT_EVACUATE) }
            OutlinedTextField(
                address, { address = it }, label = { Text("Adres / piętro (opcjonalnie)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    focusedTextColor = Color.Black, unfocusedTextColor = Color.Black, focusedLabelColor = Color.Black, unfocusedLabelColor = Color.DarkGray),
            )
        }
        BigButton("Rozumiem", Color.White, textColor = Color.Black, icon = Icons.Default.ThumbUp) {
            Graph.alarm.dismiss()
            onClose()
        }
    }
}
