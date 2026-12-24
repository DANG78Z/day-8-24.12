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
    val today = LocalDate.now()
    val monthSummary = state.summary(currency, today.withDayOfMonth(1), today)
    val matchingAccounts = state.accounts.filter { it.currency == currency }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Text("Деньги под контролем", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Сводка с начала месяца", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF202B76)), shape = RoundedCornerShape(30.dp)) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF4659C9), Color(0xFF252F7E))))
                    .padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Баланс счетов", color = Mint, modifier = Modifier.weight(1f))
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
                        Column(Modifier.weight(1f)) { Text("↗ Поступления", color = Mint, fontSize = 12.sp); Text(money(monthSummary.income, currency), color = Color.White, fontWeight = FontWeight.SemiBold) }
                        Column(Modifier.weight(1f)) { Text("↘ Траты", color = Mint, fontSize = 12.sp); Text(money(monthSummary.expenses, currency), color = Color.White, fontWeight = FontWeight.SemiBold) }
                    }
                    Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF202B76)), modifier = Modifier.fillMaxWidth()) { Text("+  Новая запись") }
                }
            }
        }
        item { SectionTitle("Мои счета") }
        if (matchingAccounts.isEmpty()) item { EmptyState("Для выбранной валюты пока нет счетов") }
        items(matchingAccounts, key = { it.id }) { a ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                SectionTitle("Недавние записи", Modifier.weight(1f))
                TextButton(onClick = onAll) { Text("История") }
            }
        }
        val recent = state.transactions.filter { state.currencyOf(it) == currency }.take(5)
        if (recent.isEmpty()) item { EmptyState("Здесь появятся ваши первые операции") }
        items(recent, key = { it.id }) { TransactionRow(it, state) }
    }
}
