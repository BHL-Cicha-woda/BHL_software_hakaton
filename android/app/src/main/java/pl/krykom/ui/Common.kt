package pl.krykom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.krykom.Graph
import pl.krykom.proto.AlertLevel

object K {
    val bg = Color(0xFF0B0F14)
    val surface = Color(0xFF18202B)
    val surface2 = Color(0xFF232E3D)
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFFB8C4D4)
    val red = Color(0xFFE53935)
    val redDark = Color(0xFFB71C1C)
    val amber = Color(0xFFFFB300)
    val green = Color(0xFF43A047)
    val blue = Color(0xFF42A5F5)
    val highlight = Color(0xFFFFEB3B)

    fun levelColor(level: Int) = when (level) { AlertLevel.ALARM -> red; AlertLevel.WARNING -> amber; else -> blue }
    fun levelName(level: Int) = when (level) { AlertLevel.ALARM -> "ALARM"; AlertLevel.WARNING -> "OSTRZEŻENIE"; else -> "INFORMACJA" }
}

@Composable
fun KryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = K.red, onPrimary = Color.White, background = K.bg, onBackground = K.text,
            surface = K.surface, onSurface = K.text, surfaceVariant = K.surface2, onSurfaceVariant = K.muted,
            secondary = K.blue, error = K.red,
        ),
        content = content,
    )
}

/** Large, high-contrast action button (min 64 dp tall). */
@Composable
fun BigButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textColor: Color = Color.White,
    enabled: Boolean = true,
    sub: String? = null,
    fontSize: Int = 21,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor,
            disabledContainerColor = K.surface2, disabledContentColor = K.muted),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(30.dp)); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            if (sub != null) Text(sub, fontSize = 14.sp)
        }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.fillMaxWidth().background(K.surface, RoundedCornerShape(14.dp))
    if (border != null) m = m.border(3.dp, border, RoundedCornerShape(14.dp))
    Column(m.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(), color = K.muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

/** Colour + icon + text – status is never conveyed by colour alone. */
@Composable
fun Chip(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier.background(color.copy(alpha = 0.22f), RoundedCornerShape(8.dp)).border(1.dp, color, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(16.dp), tint = color); Spacer(Modifier.width(4.dp)) }
        Text(text, color = K.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 26.sp, fontWeight = FontWeight.Black, color = K.text, modifier = modifier.padding(vertical = 6.dp))
}

@Composable
fun Centered(text: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = K.muted, fontSize = 17.sp, textAlign = TextAlign.Center)
    }
}

/** Highlights urgent keywords (staff view). */
fun highlighted(text: String): AnnotatedString {
    val hits = Graph.keywords.find(text)
    return buildAnnotatedString {
        var i = 0
        for (h in hits) {
            if (h.start < i || h.end > text.length) continue
            append(text.substring(i, h.start))
            withStyle(SpanStyle(background = K.highlight, color = Color.Black, fontWeight = FontWeight.Bold)) { append(text.substring(h.start, h.end)) }
            i = h.end
        }
        if (i < text.length) append(text.substring(i))
    }
}

fun timeAgo(epochSec: Long): String {
    val d = System.currentTimeMillis() / 1000 - epochSec
    return when {
        d < 60 -> "przed chwilą"
        d < 3600 -> "${d / 60} min temu"
        d < 86400 -> "${d / 3600} h temu"
        else -> "${d / 86400} dni temu"
    }
}

fun distanceText(m: Float) = if (m < 1000) "${m.toInt()} m" else "%.1f km".format(m / 1000)
