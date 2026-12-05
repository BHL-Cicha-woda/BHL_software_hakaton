package pl.krykom.ui

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.proto.Codes
import pl.krykom.service.MeshService

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, color = K.text, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, fontSize = 14.sp, color = K.muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = K.green, checkedBorderColor = K.green,
            uncheckedThumbColor = K.muted, uncheckedTrackColor = K.surface2, uncheckedBorderColor = K.muted,
        ))
    }
}

/** Full-screen alarm (Android 14+) and Do-Not-Disturb access, so ALARM rings on a silenced phone. */
@Composable
private fun AlarmPermissionsCard() {
    val ctx = LocalContext.current
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val fullScreenOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
    val dndOk = nm.isNotificationPolicyAccessGranted
    if (fullScreenOk && dndOk) return
    Card(border = K.amber) {
        Text("Alarm", fontSize = 18.sp, color = K.text)
        Text("Żeby alarm służb dzwonił na pełnym ekranie i przy włączonym „Nie przeszkadzać”:", fontSize = 14.sp, color = K.muted)
        if (!fullScreenOk) BigButton("Zezwól na alarm pełnoekranowy", K.surface2) {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")))
            }
        }
        if (!dndOk) BigButton("Dostęp do „Nie przeszkadzać”", K.surface2) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        }
    }
}

@Composable
fun SettingsScreen(onDiagnostics: () -> Unit) {
    val ctx = LocalContext.current
    Graph.prefs.changes.collectAsState().value
    val p = Graph.prefs
    var showQr by remember { mutableStateOf(false) }
    var keyBytes by remember { mutableStateOf<ByteArray?>(null) }
    var keySource by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keyBytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            keySource = "plik: ${uri.lastPathSegment ?: "wybrany"}"
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Ustawienia")

        Card {
            Text("Mój kod", color = K.muted, fontSize = 14.sp)
            val me = Graph.personal
            if (me != null) {
                Text(Codes.format(me.code), fontSize = 28.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = K.text)
                Text(p.name, color = K.text, fontSize = 17.sp)
                BigButton(if (showQr) "Ukryj QR" else "Pokaż QR do rejestracji", K.surface2) { showQr = !showQr }
                if (showQr) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage(QrPayload.encode(me.publicKey, p.name, p.phone))
                }
            }
        }

        Card {
            SwitchRow("Tryb kryzysowy", "Bluetooth mesh działa w tle", p.crisisMode) {
                p.crisisMode = it
                if (it) MeshService.start(ctx) else MeshService.stop(ctx)
            }
            if (!p.staffMode) SwitchRow("Tryb krytyczny", "Ciemny ekran: tylko SOS i komunikaty służb", p.criticalMode) { p.criticalMode = it }
        }

        AlarmPermissionsCard()

        Card {
            Text("Bateria:${Graph.power.batteryPercent}%${if (Graph.power.charging) " (ładowanie)" else ""}", fontSize = 18.sp, color = K.text)
            Text("Poniżej progu telefon nie przekazuje cudzych wiadomości i wysyła tylko SOS.", fontSize = 14.sp, color = K.muted)
            Text("Próg: ${p.batteryThreshold}%", fontSize = 17.sp, color = K.text)
            Slider(p.batteryThreshold.toFloat(), { p.batteryThreshold = it.toInt() }, valueRange = 10f..90f, steps = 15)
            SwitchRow("Symuluj niską baterię", "Do demo – wymusza tryb „tylko SOS”", p.simulateLowBattery) { p.simulateLowBattery = it }
            Text(Graph.power.roleLabel(), fontSize = 16.sp, color = if (Graph.power.isRelay()) K.green else K.amber, fontWeight = FontWeight.Bold)
        }

        Card {
            SwitchRow("SOS od nieznanych kodów", "Przekazuj SOS od niezarejestrowanych (widzi je tylko Sztab)", p.allowUnknownSos) { p.allowUnknownSos = it }
            SwitchRow("Limity transmisji", "Np. 3 SOS / 10 min na osobę, 30 przekazań / min. Wyłącz tylko do testów", p.rateLimits) { p.rateLimits = it }
            if (!p.rateLimits) Text("Limity wyłączone – telefon przekazuje wszystko bez ograniczeń", color = K.amber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Język szablonów", fontSize = 17.sp, color = K.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("pl" to "PL", "en" to "EN", "uk" to "UK").forEach { (code, label) ->
                    BigButton(label, if (p.lang == code) K.blue else K.surface2, Modifier.weight(1f)) { p.lang = code }
                }
            }
        }

        Card(border = K.amber) {
            if (p.staffMode) {
                Text("Tryb SZTAB aktywny", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = K.amber)
                BigButton("Wyjdź z trybu Sztab", K.surface2, icon = Icons.Default.Logout) { Graph.leaveStaffMode() }
            } else {
                Text("Tryb Sztab (dla służb)", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = K.text)
                Text("Wymaga pliku klucza sztabu i PIN-u.", fontSize = 14.sp, color = K.muted)
                BigButton("Wybierz plik klucza", K.surface2, icon = Icons.Default.FileOpen) { picker.launch(arrayOf("*/*")) }
                BigButton("Użyj klucza demo (PIN 1234)", K.surface2, icon = Icons.Default.Key) {
                    keyBytes = ctx.assets.open("demo_staff_key.krykom").use { it.readBytes() }
                    keySource = "klucz demo"
                }
                if (keyBytes != null) {
                    Text("Wybrano: $keySource", color = K.muted)
                    OutlinedTextField(pin, { pin = it }, label = { Text("PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    BigButton("Przełącz w tryb Sztab", K.amber, textColor = Color.Black, icon = Icons.Default.AdminPanelSettings, enabled = pin.isNotEmpty()) {
                        val err = Graph.staffKeys.import(keyBytes!!, pin)
                        if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                        else if (Graph.enterStaffMode()) {
                            Toast.makeText(ctx, "Tryb Sztab aktywny", Toast.LENGTH_SHORT).show()
                            keyBytes = null; pin = ""
                        }
                    }
                }
            }
        }

        BigButton("Diagnostyka BLE", K.surface2, icon = Icons.Default.BugReport) { onDiagnostics() }
    }
}
