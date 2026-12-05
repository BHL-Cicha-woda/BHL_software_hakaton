package pl.krykom.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NotificationImportant
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.alarm.AlarmController
import pl.krykom.service.MeshService
import pl.krykom.ui.diagnostics.DiagnosticsScreen
import pl.krykom.ui.resident.AlertScreen
import pl.krykom.ui.resident.ChatList
import pl.krykom.ui.resident.Conversation
import pl.krykom.ui.resident.RegistrationScreen
import pl.krykom.ui.resident.OffersScreen
import pl.krykom.ui.resident.ReportForOther
import pl.krykom.ui.resident.ResidentHome
import pl.krykom.ui.resident.StatusStrip
import pl.krykom.ui.staff.AlertsTab
import pl.krykom.ui.staff.MapTab
import pl.krykom.ui.staff.NewAlertTab
import pl.krykom.ui.staff.PeopleTab
import pl.krykom.ui.staff.ToReactTab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        handle(intent)
        setContent { KryTheme { Box(Modifier.fillMaxSize().background(K.bg).safeDrawingPadding()) { Root() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra(AlarmController.EXTRA_ALERT_ID)?.let { Graph.alarm.show(it) }
    }
}

private enum class Overlay { NONE, SETTINGS, DIAGNOSTICS }

@Composable
private fun Root() {
    val ctx = LocalContext.current
    Graph.prefs.changes.collectAsState().value
    var permsOk by remember { mutableStateOf(Permissions.allGranted(ctx)) }
    var registeredStep by remember { mutableStateOf(Graph.prefs.registered) }
    val active by Graph.alarm.active.collectAsState()

    when {
        !registeredStep -> RegistrationScreen { registeredStep = true }
        !permsOk -> PermissionScreen {
            permsOk = Permissions.allGranted(ctx)
            if (permsOk && Graph.prefs.crisisMode) MeshService.start(ctx)
        }
        else -> {
            if (Graph.prefs.crisisMode) remember { MeshService.start(ctx); 0 }
            if (Graph.prefs.staffMode) StaffMain() else ResidentMain()
        }
    }
    active?.let { id ->
        BackHandler { Graph.alarm.dismiss() }
        AlertScreen(id) { Graph.alarm.dismiss() }
    }
}

@Composable
private fun OverlayHost(overlay: Overlay, setOverlay: (Overlay) -> Unit): Boolean {
    if (overlay == Overlay.NONE) return false
    BackHandler { setOverlay(if (overlay == Overlay.DIAGNOSTICS) Overlay.SETTINGS else Overlay.NONE) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(K.surface).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { setOverlay(if (overlay == Overlay.DIAGNOSTICS) Overlay.SETTINGS else Overlay.NONE) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = K.text)
            }
            Text("Wstecz", color = K.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        when (overlay) {
            Overlay.SETTINGS -> SettingsScreen { setOverlay(Overlay.DIAGNOSTICS) }
            Overlay.DIAGNOSTICS -> DiagnosticsScreen()
            else -> {}
        }
    }
    return true
}

private data class Tab(val label: String, val icon: ImageVector)

@Composable
private fun BottomBar(tabs: List<Tab>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(K.outline))
    NavigationBar(containerColor = K.surface, tonalElevation = 0.dp) {
        tabs.forEachIndexed { i, t ->
            NavigationBarItem(
                selected = i == selected, onClick = { onSelect(i) },
                icon = { Icon(t.icon, null) }, label = { Text(t.label, fontSize = 12.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.Black, indicatorColor = K.amber.copy(alpha = 0.95f),
                    unselectedIconColor = K.muted, unselectedTextColor = K.muted, selectedTextColor = K.text),
            )
        }
    }
}

@Composable
private fun ResidentMain() {
    var tab by rememberSaveable { mutableStateOf(0) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var chatPeer by remember { mutableStateOf<Long?>(null) }
    if (OverlayHost(overlay) { overlay = it }) return
    val tabs = listOf(Tab("Start", Icons.Default.Home), Tab("Ogłoszenia", Icons.Default.VolunteerActivism),
        Tab("Czat", Icons.AutoMirrored.Filled.Chat), Tab("Zgłoś", Icons.Default.PersonAdd), Tab("Ustawienia", Icons.Default.Settings))
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> ResidentHome { Graph.alarm.show(it) }
                1 -> OffersScreen { peer -> chatPeer = peer; tab = 2 }
                2 -> chatPeer?.let { peer ->
                    BackHandler { chatPeer = null }
                    Conversation(peer) { chatPeer = null }
                } ?: ChatList { chatPeer = it }
                3 -> Column { StatusStrip(); ReportForOther() }
                4 -> SettingsScreen { overlay = Overlay.DIAGNOSTICS }
            }
        }
        BottomBar(tabs, tab) { tab = it; if (it != 2) chatPeer = null }
    }
}

@Composable
private fun StaffMain() {
    var tab by rememberSaveable { mutableStateOf(0) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    if (OverlayHost(overlay) { overlay = it }) return
    val diag by Graph.engine.diag.collectAsState()
    val tabs = listOf(Tab("Do reakcji", Icons.Default.NotificationImportant), Tab("Nowy", Icons.Default.Campaign),
        Tab("Komunikaty", Icons.Default.ViewList), Tab("Mapa", Icons.Default.Map), Tab("Osoby", Icons.Default.People))
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(K.surface).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.background(K.amber, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, null, Modifier.size(18.dp), tint = Color.Black)
                Text(" SZTAB", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 1.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                Chip("Obok: ${diag.neighborCount}", if (diag.neighborCount > 0) K.green else K.amber, Icons.Default.Devices)
            }
            IconButton(onClick = { overlay = Overlay.SETTINGS }) { Icon(Icons.Default.Settings, "Ustawienia", tint = K.text) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(K.outline))
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> ToReactTab()
                1 -> NewAlertTab { tab = 2 }
                2 -> AlertsTab()
                3 -> MapTab()
                4 -> PeopleTab()
            }
        }
        BottomBar(tabs, tab) { tab = it }
    }
}
