package com.finpulse.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finpulse.model.*
import com.finpulse.ui.*
import java.time.LocalDate

class GetBalanceSummaryUseCase {
    operator fun invoke(state: FinanceState, currency: Currency) =
        state.accounts.filter { it.currency == currency }.sumOf { it.balance }
}

@Composable
fun DashboardScreen(state: FinanceState, currency: Currency, onCurrency: (Currency) -> Unit, onAdd: () -> Unit, onAll: () -> Unit) {
    val now = LocalDate.now()
    val summary = state.summary(currency, now.withDayOfMonth(1), now)
    val accounts = state.accounts.filter { it.currency == currency }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Ваши финансы", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Обзор за текущий месяц", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF124C3D)), shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF236F57), Color(0xFF103D35))))
                    .padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Общий баланс", color = Mint, modifier = Modifier.weight(1f))
                        var open by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { open = true }) { Text(currency.name + " ▾", color = Color.White) }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                Currency.entries.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { onCurrency(c); open = false }) }
                            }
                        }
                    }
                    Text(money(GetBalanceSummaryUseCase()(state, currency), currency), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) { Text("↗ Доходы", color = Mint, fontSize = 12.sp); Text(money(summary.income, currency), color = Color.White, fontWeight = FontWeight.SemiBold) }
                        Column(Modifier.weight(1f)) { Text("↘ Расходы", color = Mint, fontSize = 12.sp); Text(money(summary.expenses, currency), color = Color.White, fontWeight = FontWeight.SemiBold) }
                    }
                    Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF124C3D)), modifier = Modifier.fillMaxWidth()) { Text("+  Добавить операцию") }
                }
            }
        }
        item { SectionTitle("Счета") }
        if (accounts.isEmpty()) item { EmptyState("Нет счетов в этой валюте") }
        items(accounts, key = { it.id }) { a ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).background(colorOf(a.colorHex).copy(alpha=.17f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        Text(a.currency.symbol, color = colorOf(a.colorHex), fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    }
                    Text(a.name, Modifier.weight(1f))
                    AmountText(a.balance, a.currency)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Последние операции", Modifier.weight(1f))
                TextButton(onClick = onAll) { Text("Все") }
            }
        }
        val recent = state.transactions.filter { state.currencyOf(it) == currency }.take(5)
        if (recent.isEmpty()) item { EmptyState("Пока нет операций. Добавьте первую!") }
        items(recent, key = { it.id }) { TransactionRow(it, state) }
    }
}
