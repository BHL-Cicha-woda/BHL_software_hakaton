package pl.krykom.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

object Permissions {
    fun required(): Array<String> {
        val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) p += listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
        return p.toTypedArray()
    }

    /** Bluetooth permissions are mandatory; location/notifications improve the experience. */
    fun allGranted(ctx: Context): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31)
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }
}

@Composable
fun PermissionScreen(onDone: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onDone() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Potrzebne zgody")
        Text("Bez nich telefon nie połączy się z innymi telefonami w okolicy.", color = K.muted, fontSize = 18.sp)
        Card {
            Text("Bluetooth – „Urządzenia w pobliżu”", fontSize = 19.sp, color = K.text)
            Text("Wiadomości idą z telefonu na telefon przez Bluetooth, bez internetu i zasięgu.", color = K.muted, fontSize = 16.sp)
        }
        Card {
            Text("Lokalizacja", fontSize = 19.sp, color = K.text)
            Text("Dołączamy ją tylko do SOS i odpowiedzi dla służb, żeby ratownicy wiedzieli, gdzie jesteś.", color = K.muted, fontSize = 16.sp)
        }
        Card {
            Text("Powiadomienia", fontSize = 19.sp, color = K.text)
            Text("Alarm od służb zadzwoni nawet przy wyciszonym telefonie.", color = K.muted, fontSize = 16.sp)
        }
        BigButton("Zezwól", K.green, icon = Icons.Default.CheckCircle) { launcher.launch(Permissions.required()) }
        Text("Włącz też Bluetooth. Tryb samolotowy może zostać włączony.", color = K.muted, fontSize = 15.sp)
    }
}
