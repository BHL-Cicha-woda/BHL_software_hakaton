package pl.krykom.ui.resident

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.proto.Codes
import pl.krykom.ui.BigButton
import pl.krykom.ui.K
import pl.krykom.ui.QrImage
import pl.krykom.ui.QrPayload
import pl.krykom.ui.ScreenTitle

@Composable
fun RegistrationScreen(onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var created by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("KryKom")
        if (!created) {
            Text("Łączność kryzysowa bez internetu i bez zasięgu. Zarejestruj się raz – zajmie to chwilę.", color = K.muted, fontSize = 18.sp)
            OutlinedTextField(name, { name = it }, label = { Text("Imię i nazwisko") }, singleLine = true,
                textStyle = TextStyle(fontSize = 20.sp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it }, label = { Text("Numer telefonu") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                textStyle = TextStyle(fontSize = 20.sp), modifier = Modifier.fillMaxWidth())
            Text("Weryfikacja SMS / mObywatel – w prototypie symulowana.", color = K.muted, fontSize = 14.sp)
            BigButton("Utwórz mój kod", K.green, icon = Icons.Default.ArrowForward, enabled = name.isNotBlank()) {
                Graph.register(name.trim(), phone.trim())
                created = true
            }
        } else {
            val me = Graph.personal!!
            Text("Twój osobisty kod", color = K.muted, fontSize = 18.sp)
            Text(Codes.format(me.code), fontSize = 34.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = K.text)
            Text("Pokaż ten kod QR w punkcie sztabu (lub podyktuj kod). Po dodaniu do bazy Twoje wiadomości będą przekazywane w sieci.",
                color = K.muted, fontSize = 16.sp)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                QrImage(QrPayload.encode(me.publicKey, Graph.prefs.name, Graph.prefs.phone))
            }
            BigButton("Dalej", K.green, icon = Icons.Default.ArrowForward) { onDone() }
        }
    }
}
