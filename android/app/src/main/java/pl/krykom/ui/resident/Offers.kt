package pl.krykom.ui.resident

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pl.krykom.Graph
import pl.krykom.data.MessageEntity
import pl.krykom.proto.Resources
import pl.krykom.service.LocationHelper
import pl.krykom.ui.BigButton
import pl.krykom.ui.Card
import pl.krykom.ui.Centered
import pl.krykom.ui.Chip
import pl.krykom.ui.K
import pl.krykom.ui.ScreenTitle
import pl.krykom.ui.SectionTitle
import pl.krykom.ui.timeAgo

fun resourceIcon(r: Int): ImageVector = when (r) {
    Resources.WATER -> Icons.Default.WaterDrop
    Resources.FOOD -> Icons.Default.Restaurant
    Resources.POWER -> Icons.Default.BatteryChargingFull
    Resources.MEDS -> Icons.Default.LocalPharmacy
    Resources.SHELTER -> Icons.Default.Home
    else -> Icons.Default.DirectionsCar
}

fun resourceColor(r: Int): Color = when (r) {
    Resources.WATER -> K.blue
    Resources.FOOD -> K.amber
    Resources.POWER -> K.green
    Resources.MEDS -> K.red
    Resources.SHELTER -> K.purple
    else -> K.muted
}

/** Always in kilometres, as residents asked: "0,4 km", "2,7 km". */
fun km(m: Float) = "%.1f km".format(m / 1000f)

/** "Who nearby can share water, food, power…" – posting and browsing resident offers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OffersScreen(onChat: (Long) -> Unit) {
    Graph.prefs.changes.collectAsState().value
    // Refresh once a minute so expired offers disappear and "x min temu" stays honest.
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() / 1000 } }
    val offers by remember(now / 600) { Graph.db.dao().offers(now) }.collectAsState(initial = emptyList())
    val saving = !Graph.power.isRelay()
    var adding by remember { mutableStateOf(false) }
    val me = Graph.myCode
    val (myLat, myLon) = Graph.location.e6()
    val hasMe = myLat != 0 || myLon != 0
    fun dist(o: MessageEntity) = if (hasMe && (o.lat != 0 || o.lon != 0)) LocationHelper.distanceM(myLat, myLon, o.lat, o.lon) else null
    val sorted = offers.filter { it.expiresAt > now }.sortedWith(compareBy({ dist(it) ?: Float.MAX_VALUE }, { -it.createdAt }))

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ScreenTitle("Ogłoszenia")
            Text("Kto w pobliżu może podzielić się wodą, jedzeniem lub prądem", color = K.muted, fontSize = 15.sp)
        }
        if (saving) {
            item {
                Card(border = K.amber) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BatteryAlert, null, tint = K.amber)
                        Text("  Oszczędzanie baterii", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = K.text)
                    }
                    Text("Ogłoszenia są ukryte, a telefon wysyła tylko SOS. Podłącz ładowanie, żeby je zobaczyć.", color = K.muted, fontSize = 15.sp)
                }
            }
            return@LazyColumn
        }
        item {
            if (adding) OfferForm { adding = false }
            else BigButton("Dodaj ogłoszenie", K.green, icon = Icons.Default.Add, sub = "z Twoją lokalizacją") { adding = true }
        }
        item {
            SectionTitle(if (hasMe) "W pobliżu – najbliżej na górze" else "Najnowsze")
            if (!hasMe) Text("Brak Twojej lokalizacji – odległości pojawią się po złapaniu GPS.", color = K.amber, fontSize = 14.sp)
        }
        if (sorted.isEmpty()) item { Centered("Brak ogłoszeń w okolicy") }
        items(sorted, key = { it.id }) { o -> OfferCard(o, mine = o.sender == me, distanceM = dist(o), onChat = onChat) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfferCard(o: MessageEntity, mine: Boolean, distanceM: Float?, onChat: ((Long) -> Unit)? = null) {
    val list = Resources.list(o.template)
    Card(border = resourceColor(list.firstOrNull() ?: 0)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (mine) "Twoje ogłoszenie" else Graph.inbox.nameOf(o.sender), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = K.text)
                Text(timeAgo(o.createdAt), color = K.muted, fontSize = 13.sp)
            }
            if (distanceM != null && !mine) {
                Row(
                    Modifier.background(K.blue.copy(alpha = 0.18f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.NearMe, null, Modifier.size(18.dp), tint = K.blue)
                    Text(" ${km(distanceM)}", color = K.text, fontSize = 17.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { Chip(Resources.label(it), resourceColor(it), resourceIcon(it)) }
        }
        if (o.text.isNotBlank()) Text(o.text, fontSize = 17.sp, color = K.text)
        if (o.lat != 0 || o.lon != 0) Text("📍 %.5f, %.5f".format(o.lat / 1e6, o.lon / 1e6), color = K.muted, fontSize = 13.sp)
        else Text("Autor nie miał lokalizacji – umówcie się przez czat", color = K.amber, fontSize = 14.sp)
        if (!mine && onChat != null) BigButton("Napisz do ${Graph.inbox.nameOf(o.sender)}", K.surface2, icon = Icons.AutoMirrored.Filled.Chat, fontSize = 17) { onChat(o.sender) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferForm(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var mask by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    val max = Graph.messenger.textMaxBytes() - 1
    Card(border = K.green) {
        Text("Czym możesz się podzielić?", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = K.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Resources.all.forEach { r ->
                val on = mask and r != 0
                FilterChip(
                    selected = on, onClick = { mask = mask xor r },
                    label = { Text(Resources.label(r), fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(if (on) Icons.Default.Check else resourceIcon(r), null, Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = K.surface2, labelColor = K.text, iconColor = resourceColor(r),
                        selectedContainerColor = resourceColor(r), selectedLabelColor = Color.Black, selectedLeadingIconColor = Color.Black,
                    ),
                )
            }
        }
        OutlinedTextField(
            note, { if (it.toByteArray().size <= max) note = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Szczegóły (opcjonalnie), np. 20 l wody, klatka B") }, maxLines = 3,
        )
        Text(if (Graph.location.e6().let { it.first != 0 || it.second != 0 }) "Dołączymy Twoją lokalizację, żeby inni widzieli odległość. Ważne 12 h."
            else "Brak GPS – wyślemy bez lokalizacji, chętni napiszą do Ciebie na czacie. Ważne 12 h.", color = K.muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                BigButton("Anuluj", K.surface2, icon = Icons.Default.Close, fontSize = 17) { onDone() }
            }
            Box(Modifier.weight(1.4f)) {
                BigButton("Opublikuj", K.green, icon = Icons.Default.Campaign, enabled = mask != 0, fontSize = 17) {
                    val err = Graph.messenger.sendOffer(mask, note)
                    Toast.makeText(ctx, err ?: "Ogłoszenie wysłane do okolicy", Toast.LENGTH_LONG).show()
                    if (err == null) onDone()
                }
            }
        }
    }
}
