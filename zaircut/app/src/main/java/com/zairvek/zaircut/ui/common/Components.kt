package com.zairvek.zaircut.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.ui.theme.LocalUiPrefs

/** Botón de herramienta: icono con su nombre debajo, área táctil amplia. */
@Composable
fun ToolButton(icon: ImageVector, label: String, onClick: () -> Unit, selected: Boolean = false, enabled: Boolean = true, badge: String? = null) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.widthIn(min = 68.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick)
            .background(if (selected) c.primary.copy(alpha = 0.18f) else Color.Transparent).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Icon(icon, null, Modifier.size(26.dp), tint = if (!enabled) c.onSurface.copy(alpha = 0.35f) else if (selected) c.primary else c.onSurface)
            if (badge != null) Text(badge, Modifier.align(Alignment.TopEnd).background(c.primary, CircleShape).padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, color = c.onPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center, color = if (!enabled) c.onSurface.copy(alpha = 0.35f) else c.onSurface, modifier = Modifier.widthIn(max = 84.dp))
    }
}

@Composable
fun ToolRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) { content() }
}

/** Deslizador con nombre, valor visible y botón para volver al valor por defecto. */
@Composable
fun SliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, onDone: () -> Unit = {},
    default: Float? = null, format: (Float) -> String = { "%.0f".format(it * 100) + if (range.start < 0f) "" else "" }, hint: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(format(value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (default != null && value != default) TextButton(onClick = { onChange(default); onDone() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(t("Restablecer", "Reset")) }
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
        if (hint != null && LocalUiPrefs.current.showHints) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Deslizador que solo confirma al soltar (para no reconstruir la vista previa en cada píxel). */
@Composable
fun LiveSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, default: Float? = null, hint: String? = null, format: (Float) -> String = { "%.2f".format(it) }, onLive: (Float) -> Unit = {}, onCommit: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    SliderRow(label, v, range, { v = it; onLive(it) }, { onCommit(v) }, default, format, hint)
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null && LocalUiPrefs.current.showHints) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, l) -> FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
    }
}

val PaletteColors = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFF3D6E, 0xFFFF1744, 0xFFFF9100, 0xFFFFD400, 0xFF00E676, 0xFF00BFA5,
    0xFF00E5FF, 0xFF2979FF, 0xFF651FFF, 0xFFD500F9, 0xFF8D6E63, 0xFF9E9E9E, 0x00000000, 0x99000000,
)

@Composable
fun ColorRow(label: String, value: Long, onPick: (Long) -> Unit, allowTransparent: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaletteColors.filter { allowTransparent || (it ushr 24) == 0xFFL }.forEach { col ->
                val sel = col == value
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(col.toInt()))
                    .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(col) }.semantics { contentDescription = "#%08X".format(col) }) {
                    if ((col ushr 24) == 0L) Text("∅", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp))
}

@Composable
fun Hint(text: String) {
    if (LocalUiPrefs.current.showHints) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, dismissLabel: String? = null) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel ?: t("Cancelar", "Cancel")) } })
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
}

@Composable
fun Spacer8() = Spacer(Modifier.width(8.dp).height(8.dp))
