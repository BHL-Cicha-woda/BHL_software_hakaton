package pl.krykom.ui.resident

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import pl.krykom.ui.Chip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import pl.krykom.data.MessageEntity
import pl.krykom.proto.MsgType
import pl.krykom.proto.Templates
import pl.krykom.registry.Trust
import pl.krykom.ui.BigButton
import pl.krykom.ui.Card
import pl.krykom.ui.Centered
import pl.krykom.ui.K
import pl.krykom.ui.ScreenTitle
import pl.krykom.ui.highlighted
import pl.krykom.ui.timeAgo

/** peer = 0 means the "Okolica" (neighbourhood) broadcast channel. */
@Composable
fun ChatList(onOpen: (Long) -> Unit) {
    val persons by remember { Graph.db.dao().persons() }.collectAsState(initial = emptyList())
    val me = Graph.myCode
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Czat") }
        item {
            Card(Modifier.clickable { onOpen(0L) }, border = K.blue) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(K.blue.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Groups, null, tint = K.blue)
                    }
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Okolica", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = K.text)
                        Text("wiadomość do wszystkich w pobliżu", fontSize = 14.sp, color = K.muted)
                    }
                }
            }
        }
        val contacts = persons.filter { it.code != me && !it.revoked }
        if (contacts.isEmpty()) item { Centered("Brak kontaktów. Osoby pojawią się po rejestracji w sztabie.") }
        items(contacts, key = { it.code }) { p ->
            Card(Modifier.clickable { onOpen(p.code) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(K.blue.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                        Text(p.name.trim().take(1).uppercase().ifEmpty { "?" }, fontSize = 20.sp, fontWeight = FontWeight.Black, color = K.blue)
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = K.text)
                        Chip(Trust.label(p.trust), if (p.trust == Trust.UNKNOWN) K.amber else K.green)
                    }
                    Icon(Icons.AutoMirrored.Filled.Send, null, tint = K.muted)
                }
            }
        }
    }
}

@Composable
fun Conversation(peer: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val me = Graph.myCode ?: 0L
    val flow = remember(peer) { if (peer == 0L) Graph.db.dao().neighbourhood() else Graph.db.dao().conversation(me, peer) }
    val msgs by flow.collectAsState(initial = emptyList())
    var text by remember { mutableStateOf("") }
    val urgent = Graph.keywords.isUrgent(text)
    val bytes = text.toByteArray().size
    val max = Graph.messenger.textMaxBytes()
    val list = rememberLazyListState()
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size - 1) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(K.surface).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = K.text) }
            Text(if (peer == 0L) "Okolica" else Graph.inbox.nameOf(peer), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = K.text)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msgs.isEmpty()) item { Centered("Brak wiadomości") }
            items(msgs, key = { it.id }) { Bubble(it, mine = it.sender == me) }
        }
        if (urgent) {
            Card(Modifier.padding(horizontal = 12.dp), border = K.red) {
                Text("Wygląda na pilną sprawę. Wysłać SOS z lokalizacją?", color = K.text, fontSize = 16.sp)
                BigButton("Wyślij jako SOS", K.red, icon = Icons.Default.Warning) {
                    Graph.messenger.sendTemplate(Templates.SOS, text.trim())
                    Toast.makeText(ctx, sosSentText(), Toast.LENGTH_LONG).show()
                    text = ""
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { if (it.toByteArray().size <= max) text = it },
                modifier = Modifier.weight(1f), label = { Text("Wiadomość ($bytes/$max B)") }, maxLines = 3,
            )
            IconButton(onClick = {
                val err = Graph.messenger.sendText(text, peer)
                if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show() else text = ""
            }, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, "Wyślij", tint = if (text.isNotBlank()) K.blue else K.muted)
            }
        }
    }
}

@Composable
private fun Bubble(m: MessageEntity, mine: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 300.dp)
                .background(if (mine) Color(0xFF1E3A5F) else K.surface2, RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            if (!mine) Text(Graph.inbox.nameOf(m.sender), color = K.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            val body = if (m.type == MsgType.SOS) "【${Templates.label(m.template, Graph.prefs.lang)}】 ${m.text}" else m.text
            Text(highlighted(body), color = K.text, fontSize = 18.sp)
            val state = if (mine) " · " + when (m.delivery) { 2 -> "✓✓ dostarczono"; 1 -> "✓ przekazano"; else -> "⏳ w drodze" } else ""
            Text(timeAgo(m.createdAt) + state, color = K.muted, fontSize = 12.sp)
        }
    }
}

/** Report on behalf of someone else: name + template + address. */
@Composable
fun ReportForOther() {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(Templates.NEED_HELP) }
    val lang = Graph.prefs.lang
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Zgłoś za kogoś")
        Text("Dla sąsiada bez telefonu – wyślemy zgłoszenie z Twoją lokalizacją.", color = K.muted, fontSize = 15.sp)
        OutlinedTextField(name, { name = it }, label = { Text("Imię osoby") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(address, { address = it }, label = { Text("Adres / piętro") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        listOf(Templates.NEED_HELP, Templates.CANNOT_EVACUATE, Templates.NEED_MEDS, Templates.SAFE).forEach { t ->
            val on = t == template
            BigButton(
                Templates.label(t, lang), if (on) K.blue else K.surface2,
                icon = if (on) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                textColor = if (on) Color.Black else K.text, fontSize = 18,
            ) { template = t }
        }
        BigButton("Wyślij zgłoszenie", K.red, icon = Icons.AutoMirrored.Filled.Send, enabled = name.isNotBlank()) {
            val err = Graph.messenger.sendTemplate(template, "za: ${name.trim()}${if (address.isNotBlank()) ", ${address.trim()}" else ""}")
            Toast.makeText(ctx, err ?: "Zgłoszenie wysłane", Toast.LENGTH_LONG).show()
            if (err == null) { name = ""; address = "" }
        }
    }
}
