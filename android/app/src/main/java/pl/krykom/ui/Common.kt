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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
    // Pure black background: OLED pixels are off, which saves battery during a long outage.
    val bg = Color.Black
    val surface = Color(0xFF0E0E0E)
    val surface2 = Color(0xFF1B1B1B)
    val outline = Color(0xFF2C2C2C)
    val text = Color(0xFFF5F7FA)
    val muted = Color(0xFFA3B1C2)
    val red = Color(0xFFE5393B)
    val redDark = Color(0xFFB3261E)
    val amber = Color(0xFFFFB020)
    val green = Color(0xFF2E9E4F)
    val blue = Color(0xFF4DA3FF)
    val purple = Color(0xFF6A3DC4)
    val highlight = Color(0xFFFFEB3B)

    fun levelColor(level: Int) = when (level) { AlertLevel.ALARM -> red; AlertLevel.WARNING -> amber; else -> blue }
    fun levelName(level: Int) = when (level) { AlertLevel.ALARM -> "ALARM"; AlertLevel.WARNING -> "OSTRZEŻENIE"; else -> "INFORMACJA" }
}

/** Slightly darker shade, for gradients and pressed looks. */
fun Color.darker(f: Float = 0.82f) = Color(red * f, green * f, blue * f, alpha)

@Composable
fun KryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = K.blue, onPrimary = Color.Black, background = K.bg, onBackground = K.text,
            surface = K.surface, onSurface = K.text, surfaceVariant = K.surface2, onSurfaceVariant = K.muted,
            secondary = K.amber, error = K.red, outline = K.outline,
        ),
        content = content,
    )
}

/** Large, high-contrast action button (min 64 dp tall) with a soft gradient and the icon in a round badge. */
@Composable
fun BigButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textColor: Color = Color.White,
    enabled: Boolean = true,
    sub: String? = null,
    fontSize: Int = 20,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val flat = color == K.surface2 || color == K.surface
    val bgMod = when {
        !enabled -> Modifier.background(K.surface2, shape)
        flat -> Modifier.background(color, shape).border(1.dp, K.outline, shape)
        else -> Modifier.background(Brush.verticalGradient(listOf(color, color.darker())), shape)
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).then(bgMod),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = textColor,
            disabledContainerColor = Color.Transparent, disabledContentColor = K.muted),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            val tint = if (enabled) textColor else K.muted
            Box(Modifier.size(42.dp).background(tint.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(26.dp), tint = tint)
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = (fontSize + 4).sp)
            if (sub != null) Text(sub, fontSize = 14.sp, color = (if (enabled) textColor else K.muted).copy(alpha = 0.8f))
        }
    }
}

/** Panel with a hairline outline; [border] adds a coloured accent stripe on the left (status at a glance). */
@Composable
fun Card(modifier: Modifier = Modifier, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    var m = modifier.fillMaxWidth().clip(shape).background(K.surface)
        .border(1.dp, border?.copy(alpha = 0.55f) ?: K.outline, shape)
    if (border != null) m = m.drawBehind { drawRect(border, size = Size(6.dp.toPx(), size.height)) }
    Column(m.padding(start = if (border != null) 20.dp else 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(), color = K.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

/** Colour + icon + text – status is never conveyed by colour alone. */
@Composable
fun Chip(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier.background(color.copy(alpha = 0.18f), RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(16.dp), tint = color); Spacer(Modifier.width(5.dp)) }
        Text(text, color = K.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 28.sp, fontWeight = FontWeight.Black, color = K.text, letterSpacing = (-0.3).sp,
        modifier = modifier.padding(top = 4.dp, bottom = 6.dp))
}

/** Empty state: a soft outlined panel, so a blank screen still looks intentional. */
@Composable
fun Centered(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp)
            .border(1.dp, K.outline, RoundedCornerShape(18.dp)).padding(horizontal = 20.dp, vertical = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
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
