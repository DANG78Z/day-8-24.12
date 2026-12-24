package com.finpulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finpulse.model.*

val Green = Color(0xFF176B52)
val Mint = Color(0xFFBDEDD3)
val Coral = Color(0xFFB84645)
private val Light = lightColorScheme(primary = Green, onPrimary = Color.White,
    secondary = Color(0xFF50695D), background = Color(0xFFF4F6F2), surface = Color.White,
    surfaceVariant = Color(0xFFE7EEE9), onSurface = Color(0xFF172920), onBackground = Color(0xFF172920))
private val Dark = darkColorScheme(primary = Color(0xFF8DD9B5), background = Color(0xFF111C17),
    surface = Color(0xFF1F2C25), surfaceVariant = Color(0xFF33483C), onSurface = Color(0xFFE1EEE5))
@Composable fun FinPulseTheme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)

fun colorOf(hex: String): Color = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { Green }
@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = modifier)
}
@Composable fun AmountText(amount: Long, currency: Currency, positive: Boolean? = null, modifier: Modifier = Modifier) {
    val color = when (positive) { true -> MaterialTheme.colorScheme.primary; false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.onSurface }
    Text(money(amount, currency), color = color, fontWeight = FontWeight.SemiBold, modifier = modifier)
}
@Composable fun CategoryIcon(category: Category?) {
    Box(Modifier.size(44.dp).background(colorOf(category?.colorHex ?: "#75929F").copy(alpha = .17f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Text(category?.iconName ?: "•", fontSize = 20.sp, color = colorOf(category?.colorHex ?: "#75929F"))
    }
}
@Composable fun <T> ChoiceMenu(label: String, items: List<T>, selected: T?, title: (T) -> String, onChoose: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                Text(selected?.let(title) ?: "Выбрать")
            }
            Text("⌄")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item -> DropdownMenuItem(text = { Text(title(item)) }, onClick = { onChoose(item); open = false }) }
        }
    }
}
@Composable fun NumPadView(value: String, onValue: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(listOf("1","2","3"), listOf("4","5","6"), listOf("7","8","9"), listOf(",", "0", "⌫")).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key -> FilledTonalButton(onClick = {
                    val next = when {
                        key == "⌫" -> value.dropLast(1)
                        key == "," && !value.contains(',') && !value.contains('.') -> (value.ifBlank { "0" }) + ","
                        key == "," -> value
                        value.length >= 13 -> value
                        value.contains(',') && value.substringAfter(',').length >= 2 -> value
                        else -> value + key
                    }
                    onValue(next)
                }, modifier = Modifier.weight(1f)) { Text(key, fontSize = 18.sp) } }
            }
        }
    }
}
@Composable fun TransactionRow(t: Transaction, state: FinanceState, modifier: Modifier = Modifier) {
    val cat = state.categories.find { it.id == t.categoryId }
    val account = state.accounts.find { it.id == t.accountId }
    Row(modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CategoryIcon(cat)
        Column(Modifier.weight(1f)) {
            Text(cat?.title ?: "Операция", fontWeight = FontWeight.Medium)
            Text(listOfNotNull(account?.name, t.note.takeIf { it.isNotBlank() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AmountText(if (t.type == OperationType.EXPENSE) -t.amount else t.amount, account?.currency ?: Currency.RUB,
            when(t.type) { OperationType.INCOME -> true; OperationType.EXPENSE -> false; else -> null })
    }
}
@Composable fun EmptyState(message: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
