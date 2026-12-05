package pl.krykom.ui.diagnostics

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.proto.Codes
import pl.krykom.ui.BigButton
import pl.krykom.ui.Card
import pl.krykom.ui.K
import pl.krykom.ui.ScreenTitle
import pl.krykom.ui.SectionTitle

@Composable
private fun Line(label: String, value: String, color: androidx.compose.ui.graphics.Color = K.text) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = K.muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun DiagnosticsScreen() {
    val ctx = LocalContext.current
    val d by Graph.engine.diag.collectAsState()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Diagnostyka BLE") }
        item {
            Card {
                Line("Bluetooth", d.bleStatus, if (d.bleStatus == "aktywny") K.green else K.amber)
                Line("Mój skrót kodu", "%08x".format(Codes.shortHash(Graph.myCode ?: 0)))
                Line("Rola", if (Graph.power.isRelay()) "przekaźnik" else "tylko SOS", if (Graph.power.isRelay()) K.green else K.amber)
                Line("Bateria", "${Graph.power.batteryPercent}%")
                Line("Inwentarz (digest)", "%08x".format(d.digest))
                Line("Wiadomości w pamięci", d.stored.toString())
            }
        }
        item {
            Card {
                Line("Wysłane (własne)", d.stats.sent.toString())
                Line("Odebrane ramki MSG", d.stats.received.toString())
                Line("Przyjęte", d.stats.accepted.toString(), K.green)
                Line("Przekazane dalej", d.stats.forwarded.toString(), K.blue)
                val dropped = d.stats.dropped.values.sum()
                Line("Odrzucone", dropped.toString(), if (dropped > 0) K.red else K.text)
                d.stats.dropped.forEach { (reason, n) -> Line("   · ${reason.label}", n.toString(), K.red) }
            }
        }
        item { SectionTitle("Sąsiedzi (${d.neighbors.size})") }
        if (d.neighbors.isEmpty()) item { Text("Nikogo w zasięgu", color = K.muted) }
        items(d.neighbors) { Text(it, color = K.text, fontFamily = FontFamily.Monospace, fontSize = 14.sp) }
        item { SectionTitle("Połączenia GATT (${d.links.size})") }
        items(d.links) { Text(it, color = K.text, fontFamily = FontFamily.Monospace, fontSize = 14.sp) }
        item { SectionTitle("Testy bezpieczeństwa (demo)") }
        item {
            BigButton("Wyślij FAŁSZYWY komunikat służb", K.redDark, icon = Icons.Default.GppBad,
                sub = "Podpisany kluczem mieszkańca – sąsiedzi muszą odrzucić") {
                Toast.makeText(ctx, Graph.messenger.sendFakeAlert() ?: "Wysłano fałszywy ALERT", Toast.LENGTH_SHORT).show()
            }
        }
        item {
            BigButton("Wyślij od kodu spoza bazy", K.redDark, icon = Icons.Default.PersonOff,
                sub = "Losowy kod – sąsiedzi muszą odrzucić") {
                Toast.makeText(ctx, Graph.messenger.sendFromUnknownCode() ?: "Wysłano od nieznanego kodu", Toast.LENGTH_SHORT).show()
            }
        }
        item { SectionTitle("Dziennik") }
        items(d.log) { Text(it, color = K.muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
    }
}
