package pl.krykom.ui.staff

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.data.MessageEntity
import pl.krykom.data.StatusEntity
import pl.krykom.proto.AlertLevel
import pl.krykom.proto.Codes
import pl.krykom.proto.StatusState
import pl.krykom.proto.Templates
import pl.krykom.registry.Trust
import pl.krykom.service.LocationHelper
import pl.krykom.ui.BigButton
import pl.krykom.ui.Card
import pl.krykom.ui.Centered
import pl.krykom.ui.Chip
import pl.krykom.ui.K
import pl.krykom.ui.QrScanner
import pl.krykom.ui.ScreenTitle
import pl.krykom.ui.SectionTitle
import pl.krykom.ui.distanceText
import pl.krykom.ui.highlighted
import pl.krykom.ui.timeAgo
import pl.krykom.ui.resident.OfferCard
import pl.krykom.ui.resident.resourceColor
import pl.krykom.proto.Resources
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

private fun distanceFromMe(lat: Int, lon: Int): Float? {
    if (lat == 0 && lon == 0) return null
    val (mLat, mLon) = Graph.location.e6()
    if (mLat == 0 && mLon == 0) return null
    return LocationHelper.distanceM(mLat, mLon, lat, lon)
}

private fun responseColor(code: Int) = when (code) {
    Templates.SAFE -> K.green
    Templates.NEED_MEDS -> K.amber
    Templates.SOS, Templates.NEED_HELP, Templates.CANNOT_EVACUATE -> K.red
    else -> K.muted
}

private fun responseIcon(code: Int) = when (code) {
    Templates.SAFE -> Icons.Default.CheckCircle
    Templates.SOS, Templates.NEED_HELP, Templates.CANNOT_EVACUATE, Templates.NEED_MEDS -> Icons.Default.Warning
    else -> Icons.Default.HelpOutline
}

// ------------------------------------------------------------------ Do reakcji

@Composable
fun ToReactTab() {
    val items by remember { Graph.db.dao().toReact() }.collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Do reakcji (${items.count { !it.handled }})") }
        if (items.isEmpty()) item { Centered("Brak zgłoszeń. Nowe SOS uruchomią sygnał dźwiękowy.") }
        items(items, key = { it.id }) { ReportCard(it) }
    }
}

@Composable
private fun ReportCard(m: MessageEntity) {
    val ctx = LocalContext.current
    var helpDialog by remember { mutableStateOf(false) }
    var helpNote by remember { mutableStateOf("") }
    if (helpDialog) AlertDialog(
        onDismissRequest = { helpDialog = false },
        title = { Text("Powiadomić, że pomoc jedzie?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${if (m.unknownSender) "Nadawca" else Graph.inbox.nameOf(m.sender)} dostanie powiadomienie na telefonie.")
                OutlinedTextField(helpNote, { helpNote = it }, label = { Text("Np. karetka, ok. 15 min") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({
            helpDialog = false
            Toast.makeText(ctx, Graph.messenger.sendHelpComing(m, helpNote) ?: "Wysłano: pomoc jedzie", Toast.LENGTH_LONG).show()
        }) { Text("Wyślij", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ helpDialog = false }) { Text("Anuluj") } },
        containerColor = K.surface2,
    )
    val trust = when {
        m.unknownSender -> Trust.UNKNOWN
        else -> Graph.registry.get(m.sender)?.trust ?: Trust.UNKNOWN
    }
    val color = if (m.template >= 0) responseColor(m.template) else K.amber
    Card(border = if (m.handled) null else color) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(if (m.template >= 0) Templates.label(m.template) else "PILNA WIADOMOŚĆ", color, responseIcon(m.template))
        }
        if (m.text.isNotBlank()) Text(highlighted(m.text), fontSize = 18.sp, color = K.text)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (m.unknownSender) "NIEZNANY NADAWCA" else Graph.inbox.nameOf(m.sender), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = K.text)
            Chip(Trust.label(trust), if (trust == Trust.UNKNOWN) K.red else K.green)
        }
        val dist = distanceFromMe(m.lat, m.lon)
        Text(listOfNotNull(
            timeAgo(m.createdAt),
            dist?.let { "${distanceText(it)} od Ciebie" },
            if (m.lat != 0) "%.5f, %.5f".format(m.lat / 1e6, m.lon / 1e6) else "brak lokalizacji",
            "przeskoki: ${m.hops}",
        ).joinToString(" · "), color = K.muted, fontSize = 14.sp)
        if (m.response == StatusState.HELP_COMING) Chip("Pomoc w drodze – powiadomiono", K.blue, Icons.Default.LocalShipping)
        else BigButton("Pomoc jedzie", K.blue, textColor = Color.Black, icon = Icons.Default.LocalShipping, sub = "powiadom zgłaszającego") { helpDialog = true }
        if (m.handled) Chip("Przyjęte", K.green, Icons.Default.CheckCircle)
        else BigButton("Przyjęte", K.green, icon = Icons.Default.CheckCircle) { Graph.db.dao().markHandled(m.id) }
    }
}

// ------------------------------------------------------------------ Nowy komunikat

private val defaultTexts = mapOf(
    Templates.EVACUATION to "Ewakuacja z ul. Lipowej. Schronienie: Szkoła nr 5",
    Templates.WATER_POINT to "Punkt wody pitnej: Szkoła nr 5, ul. Szkolna 1",
    Templates.CHARGING_POINT to "Punkt ładowania telefonów: Remiza OSP",
    Templates.ROAD_HAZARD to "Zagrożenie na drodze – omijaj most na ul. Rzecznej",
)

@Composable
fun NewAlertTab(onSent: () -> Unit) {
    val ctx = LocalContext.current
    var template by remember { mutableStateOf<Int?>(null) }
    var level by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf(0) }
    var ttl by remember { mutableStateOf(6) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Nowy komunikat")
        val t = template
        val l = level
        when {
            t == null -> {
                SectionTitle("1. Szablon")
                Templates.staffTemplates.forEach { code ->
                    BigButton(Templates.label(code), K.surface2) { template = code; text = defaultTexts[code] ?: Templates.label(code) }
                }
            }
            l == null -> {
                SectionTitle("2. Poziom – ${Templates.label(t)}")
                BigButton("ALARM – syrena na telefonach", K.red, icon = Icons.Default.Warning) { level = AlertLevel.ALARM }
                BigButton("OSTRZEŻENIE", K.amber, textColor = Color.Black) { level = AlertLevel.WARNING }
                BigButton("INFORMACJA", K.blue, textColor = Color.Black) { level = AlertLevel.INFO }
                BigButton("Wstecz", K.surface2) { template = null }
            }
            else -> {
                SectionTitle("3. Wyślij")
                Card(border = K.levelColor(l)) {
                    Chip(K.levelName(l), K.levelColor(l))
                    Text(Templates.label(t), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = K.text)
                    OutlinedTextField(text, { if (it.toByteArray().size <= 105) text = it }, label = { Text("Treść (można edytować)") },
                        modifier = Modifier.fillMaxWidth())
                }
                BigButton("WYŚLIJ", K.levelColor(l), icon = Icons.AutoMirrored.Filled.Send,
                    textColor = if (l == AlertLevel.ALARM) Color.White else Color.Black) {
                    val err = Graph.messenger.sendAlert(l, t, text.trim(), radius, ttl)
                    Toast.makeText(ctx, err ?: "Komunikat wysłany", Toast.LENGTH_LONG).show()
                    if (err == null) { template = null; level = null; onSent() }
                }
                SectionTitle("Opcjonalnie: obszar")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Cały", 500 to "500 m", 1000 to "1 km", 3000 to "3 km").forEach { (r, label) ->
                        BigButton(label, if (radius == r) K.blue else K.surface2, Modifier.weight(1f), fontSize = 16) { radius = r }
                    }
                }
                Text("Obszar liczony od Twojej bieżącej lokalizacji.", color = K.muted, fontSize = 13.sp)
                SectionTitle("Ważność")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 6, 24).forEach { h -> BigButton("$h h", if (ttl == h) K.blue else K.surface2, Modifier.weight(1f)) { ttl = h } }
                }
                BigButton("Wstecz", K.surface2) { level = null }
            }
        }
    }
}

// ------------------------------------------------------------------ Komunikaty

data class Counters(val delivered: Int, val read: Int, val safe: Int, val help: Int, val cannot: Int)

private fun count(st: List<StatusEntity>) = Counters(
    st.count { it.state >= StatusState.DELIVERED }, st.count { it.state >= StatusState.READ },
    st.count { it.response == Templates.SAFE }, st.count { it.response == Templates.NEED_HELP },
    st.count { it.response == Templates.CANNOT_EVACUATE },
)

/** Statuses for every version of an alert (an update must not reset the counters), one per person. */
private fun seriesStatuses(st: List<StatusEntity>, ids: Set<String>) =
    st.filter { it.refId in ids }.groupBy { it.person }.values.map { l ->
        l.maxBy { it.updatedAt }.copy(
            state = l.maxOf { it.state },
            response = l.filter { it.response > 0 }.maxByOrNull { it.updatedAt }?.response ?: 0,
        )
    }

@Composable
private fun CounterRow(c: Counters) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Big("${c.delivered}", "dostarczono", K.blue, Modifier.weight(1f))
        Big("${c.read}", "przeczytano", K.blue, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Big("${c.safe}", "bezpieczni", K.green, Modifier.weight(1f))
        Big("${c.help}", "pomocy", K.red, Modifier.weight(1f))
        Big("${c.cannot}", "nie mogą wyjść", K.purple, Modifier.weight(1f))
    }
}

@Composable
private fun Big(n: String, label: String, color: Color, modifier: Modifier) {
    Column(
        modifier.background(color.copy(alpha = 0.13f), RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(n, fontSize = 30.sp, fontWeight = FontWeight.Black, color = if (n == "0") K.text else color.copy(alpha = 1f))
        Text(label, fontSize = 12.sp, color = K.muted, maxLines = 1, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun AlertsTab() {
    val alerts by remember { Graph.db.dao().ownAlerts() }.collectAsState(initial = emptyList())
    val statuses by remember { Graph.db.dao().allStatuses() }.collectAsState(initial = emptyList())
    var open by remember { mutableStateOf<String?>(null) }
    val idsBySeries = alerts.groupBy { it.series }.mapValues { (_, l) -> l.map { it.id }.toSet() }
    fun idsOf(a: MessageEntity) = idsBySeries[a.series] ?: setOf(a.id)
    val current = open?.let { id -> alerts.firstOrNull { it.id == id } }
    if (current != null) { AlertDetail(current, seriesStatuses(statuses, idsOf(current))) { open = null }; return }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Komunikaty") }
        if (alerts.isEmpty()) item { Centered("Nie wysłano jeszcze komunikatów") }
        items(alerts, key = { it.id }) { a ->
            Card(Modifier.clickable { open = a.id }, border = if (a.cancelled) null else K.levelColor(a.level)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(K.levelName(a.level), K.levelColor(a.level))
                    if (a.cancelled) Chip("odwołany/nieaktualny", K.muted)
                    if (a.version > 1) Chip("wersja ${a.version}", K.blue)
                }
                Text(a.text, fontSize = 18.sp, color = K.text)
                Text(timeAgo(a.createdAt) + if (a.radiusM > 0) " · obszar ${a.radiusM} m" else " · cały obszar", color = K.muted, fontSize = 14.sp)
                CounterRow(count(seriesStatuses(statuses, idsOf(a))))
            }
        }
    }
}

@Composable
private fun AlertDetail(a: MessageEntity, statuses: List<StatusEntity>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val persons by remember { Graph.db.dao().persons() }.collectAsState(initial = emptyList())
    val seen by remember { Graph.db.dao().lastSeen() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf(false) }
    var newText by remember { mutableStateOf(a.text) }
    val seenMap = seen.associateBy { it.code }
    val byPerson = statuses.associateBy { it.person }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = K.text) }
                Text(K.levelName(a.level), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = K.levelColor(a.level))
            }
        }
        item { Text(a.text, fontSize = 18.sp, color = K.text) }
        item { CounterRow(count(statuses)) }
        if (!a.cancelled) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Aktualizuj", K.blue, Modifier.weight(1f), icon = Icons.Default.Edit, textColor = Color.Black) { editing = !editing }
                BigButton("Odwołaj", K.redDark, Modifier.weight(1f), icon = Icons.Default.Cancel) {
                    Toast.makeText(ctx, Graph.messenger.cancelAlert(a) ?: "Komunikat odwołany", Toast.LENGTH_SHORT).show()
                    onBack()
                }
            }
        }
        if (editing) item {
            OutlinedTextField(newText, { if (it.toByteArray().size <= 105) newText = it }, label = { Text("Nowa treść") }, modifier = Modifier.fillMaxWidth())
            BigButton("Wyślij aktualizację", K.blue, textColor = Color.Black, icon = Icons.AutoMirrored.Filled.Send) {
                Toast.makeText(ctx, Graph.messenger.updateAlert(a, newText.trim()) ?: "Aktualizacja wysłana", Toast.LENGTH_SHORT).show()
                onBack()
            }
        }
        item { SectionTitle("Osoby") }
        val people = persons.filter { !it.revoked && it.code != Graph.myCode }
        items(people, key = { it.code }) { p ->
            val st = byPerson[p.code]
            val last = seenMap[p.code]
            val (label, color) = when {
                st != null && st.response > 0 -> "${Templates.label(st.response)}" to responseColor(st.response)
                st != null && st.state >= StatusState.READ -> "potwierdzono (przeczytano)" to K.blue
                st != null -> "potwierdzono (dostarczono)" to K.blue
                last != null -> "brak informacji (ostatni kontakt ${timeAgo(last.at / 1000)})" to K.amber
                else -> "brak kontaktu od początku" to K.red
            }
            Card {
                Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = K.text)
                Chip(label, color, if (st?.response ?: 0 > 0) responseIcon(st!!.response) else null)
                if (st != null && st.address.isNotBlank()) Text("Adres: ${st.address}", color = K.text)
                val d = st?.let { distanceFromMe(it.lat, it.lon) }
                if (d != null) Text("${distanceText(d)} od Ciebie", color = K.muted, fontSize = 14.sp)
            }
        }
    }
}

// ------------------------------------------------------------------ Mapa (radar offline)

private data class Pin(val code: Long, val name: String, val lat: Int, val lon: Int, val response: Int, val at: Long)

@Composable
fun MapTab() {
    val seen by remember { Graph.db.dao().lastSeen() }.collectAsState(initial = emptyList())
    val statuses by remember { Graph.db.dao().allStatuses() }.collectAsState(initial = emptyList())
    val reports by remember { Graph.db.dao().allReports() }.collectAsState(initial = emptyList())
    val alerts by remember { Graph.db.dao().ownAlerts() }.collectAsState(initial = emptyList())
    val nowSec = System.currentTimeMillis() / 1000
    val offers by remember { Graph.db.dao().offers(nowSec) }.collectAsState(initial = emptyList())
    val liveOffers = offers.filter { it.expiresAt > nowSec }
    val placedOffers = liveOffers.filter { it.lat != 0 || it.lon != 0 }

    // Latest known response per person: from reports (SOS/templates) and alert replies.
    val latestResponse = HashMap<Long, Pair<Int, Long>>()
    reports.forEach { r -> if (r.template >= 0) latestResponse.merge(r.sender, r.template to r.createdAt * 1000) { a, b -> if (a.second >= b.second) a else b } }
    statuses.forEach { s -> if (s.response > 0) latestResponse.merge(s.person, s.response to s.updatedAt) { a, b -> if (a.second >= b.second) a else b } }
    val pins = seen.filter { it.lat != 0 || it.lon != 0 }.map {
        Pin(it.code, Graph.inbox.nameOf(it.code), it.lat, it.lon, latestResponse[it.code]?.first ?: -1, it.at)
    }
    val (myLat, myLon) = Graph.location.e6()
    val hasMe = myLat != 0 || myLon != 0
    val cLat = if (hasMe) myLat else pins.map { it.lat }.average().takeIf { !it.isNaN() }?.toInt() ?: 0
    val cLon = if (hasMe) myLon else pins.map { it.lon }.average().takeIf { !it.isNaN() }?.toInt() ?: 0
    fun xy(lat: Int, lon: Int): Pair<Float, Float> {
        val dx = ((lon - cLon) / 1e6 * 111_320 * cos(Math.toRadians(cLat / 1e6))).toFloat()
        val dy = ((lat - cLat) / 1e6 * 110_540).toFloat()
        return dx to dy
    }
    val maxR = max(200f, (pins.map { it.lat to it.lon } + placedOffers.map { it.lat to it.lon })
        .maxOfOrNull { (la, lo) -> val (x, y) = xy(la, lo); sqrt(x * x + y * y) } ?: 0f) * 1.15f

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ScreenTitle("Mapa (offline)") }
        item {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black, RoundedCornerShape(14.dp))) {
                val c = Offset(size.width / 2, size.height / 2)
                val scale = (size.minDimension / 2) / maxR
                for (i in 1..3) drawCircle(Color(0xFF2E7D32), radius = size.minDimension / 2 * i / 3, center = c, style = Stroke(2f))
                alerts.filter { !it.cancelled && it.radiusM > 0 }.forEach { a ->
                    val (x, y) = xy(a.lat, a.lon)
                    drawCircle(K.levelColor(a.level).copy(alpha = 0.25f), radius = a.radiusM * scale, center = Offset(c.x + x * scale, c.y - y * scale))
                }
                pins.forEach { p ->
                    val (x, y) = xy(p.lat, p.lon)
                    val o = Offset(c.x + x * scale, c.y - y * scale)
                    drawCircle(Color.White, 15f, o)
                    drawCircle(responseColor(p.response), 11f, o)
                }
                placedOffers.forEach { o ->
                    val (x, y) = xy(o.lat, o.lon)
                    val tl = Offset(c.x + x * scale - 13f, c.y - y * scale - 13f)
                    drawRect(Color.White, tl, androidx.compose.ui.geometry.Size(26f, 26f))
                    drawRect(resourceColor(Resources.list(o.template).firstOrNull() ?: 0), Offset(tl.x + 4f, tl.y + 4f), androidx.compose.ui.geometry.Size(18f, 18f))
                }
                if (hasMe) { drawCircle(Color.White, 12f, c); drawCircle(K.blue, 8f, c) }
            }
        }
        item { Text("Pierścienie co ${distanceText(maxR / 3)}. Niebieski = Ty. Zielony = bezpieczny, czerwony = pomoc, żółty = leki, szary = brak odpowiedzi. Kwadrat = ogłoszenie z zasobami.", color = K.muted, fontSize = 13.sp) }
        item { SectionTitle("Zasoby od mieszkańców (${liveOffers.size})") }
        if (liveOffers.isEmpty()) item { Centered("Nikt jeszcze nie zgłosił wody, jedzenia ani prądu do podzielenia się") }
        val offersSorted = liveOffers.sortedBy { distanceFromMe(it.lat, it.lon) ?: Float.MAX_VALUE }
        items(offersSorted, key = { "o" + it.id }) { o -> OfferCard(o, mine = false, distanceM = distanceFromMe(o.lat, o.lon)) }
        item { SectionTitle("Osoby wg odległości") }
        val sorted = pins.sortedBy { distanceFromMe(it.lat, it.lon) ?: Float.MAX_VALUE }
        if (sorted.isEmpty()) item { Centered("Brak pozycji – pojawią się z SOS i odpowiedziami") }
        items(sorted, key = { it.code }) { p ->
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(if (p.response >= 0) Templates.label(p.response) else "brak odpowiedzi", responseColor(p.response), responseIcon(p.response))
                }
                Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = K.text)
                Text(listOfNotNull(distanceFromMe(p.lat, p.lon)?.let(::distanceText), "%.5f, %.5f".format(p.lat / 1e6, p.lon / 1e6), timeAgo(p.at / 1000))
                    .joinToString(" · "), color = K.muted, fontSize = 14.sp)
            }
        }
    }
}

// ------------------------------------------------------------------ Osoby

@Composable
fun PeopleTab() {
    val ctx = LocalContext.current
    val persons by remember { Graph.db.dao().persons() }.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(0) } // 0 list, 1 scan, 2 manual
    var codeText by remember { mutableStateOf("") }
    var nameText by remember { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ScreenTitle("Osoby (${persons.count { !it.revoked }})") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Skanuj QR", if (mode == 1) K.blue else K.green, Modifier.weight(1f), icon = Icons.Default.QrCodeScanner) { mode = if (mode == 1) 0 else 1 }
                BigButton("Wpisz kod", if (mode == 2) K.blue else K.surface2, Modifier.weight(1f), icon = Icons.Default.Keyboard) { mode = if (mode == 2) 0 else 2 }
            }
        }
        if (mode == 1) item {
            QrScanner { data ->
                val err = Graph.messenger.registerPerson(data.code, data.publicKey, data.name.ifBlank { "Bez imienia" }, data.phone)
                Toast.makeText(ctx, err ?: "Dodano: ${data.name} (${Codes.format(data.code)})", Toast.LENGTH_LONG).show()
                mode = 0
            }
        }
        if (mode == 2) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(codeText, { codeText = it }, label = { Text("Kod osoby, np. 1ABC-DEFG-HJKMN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(nameText, { nameText = it }, label = { Text("Imię") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Klucz publiczny dotrze później w wiadomości HELLO tej osoby.", color = K.muted, fontSize = 13.sp)
                BigButton("Dodaj do bazy", K.green) {
                    val code = Codes.parse(codeText)
                    if (code == null) Toast.makeText(ctx, "Niepoprawny kod", Toast.LENGTH_SHORT).show()
                    else {
                        Toast.makeText(ctx, Graph.messenger.registerPerson(code, null, nameText.ifBlank { "Bez imienia" }, "") ?: "Dodano", Toast.LENGTH_SHORT).show()
                        codeText = ""; nameText = ""; mode = 0
                    }
                }
            }
        }
        item { OutlinedTextField(query, { query = it }, label = { Text("Szukaj") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        val shown = persons.filter { query.isBlank() || it.name.contains(query, true) || Codes.format(it.code).contains(query, true) }
        items(shown, key = { it.code }) { p ->
            Card(border = if (p.revoked) K.red else null) {
                Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = K.text)
                Text(Codes.format(p.code), fontFamily = FontFamily.Monospace, color = K.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p.revoked) Chip("ZABLOKOWANY", K.red, Icons.Default.Block)
                    else Chip(Trust.label(p.trust), K.green)
                    if (p.publicKey == null) Chip("czeka na klucz", K.amber)
                }
                if (!p.revoked && p.code != Graph.myCode) BigButton("Zablokuj kod", K.redDark, icon = Icons.Default.Block) {
                    Toast.makeText(ctx, Graph.messenger.revoke(p.code) ?: "Zablokowano", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
