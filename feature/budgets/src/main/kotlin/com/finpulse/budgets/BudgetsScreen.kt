package com.finpulse.budgets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.finpulse.model.*
import com.finpulse.ui.*
import java.math.BigDecimal
import java.time.YearMonth

class CheckBudgetLimitUseCase {
    operator fun invoke(state: FinanceState, budget: Budget) = budgetLevel(state.spent(budget), budget.limitAmount, budget.notifyAtPercent)
}

@Composable fun BudgetsScreen(state: FinanceState, onSave: (Budget) -> Unit, onDelete: (String) -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    var existing by remember { mutableStateOf<Budget?>(null) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    val budgets = state.budgets.filter { it.periodMonth == month.toString() }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionTitle("План расходов")
                FilledTonalButton(onClick = { existing = null; dialog = true }) { Text("+ Категория") }
            }
            Text("Задайте ориентиры для ежемесячных трат", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(onClick = { month = month.minusMonths(1) }) { Text("‹") }
                Text(month.toString(), modifier = Modifier.padding(top=12.dp), fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { month = month.plusMonths(1) }) { Text("›") }
            }
        }
        if (budgets.isEmpty()) item { EmptyState("Для этого месяца ещё нет планов расходов") }
        items(budgets, key = { it.id }) { b ->
            val category = state.categories.find { it.id == b.categoryId }
            val spent = state.spent(b)
            val level = CheckBudgetLimitUseCase()(state,b)
            val progress = (spent.toDouble() / b.limitAmount.toDouble()).coerceIn(0.0,1.0).toFloat()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CategoryIcon(category)
                        Column(Modifier.weight(1f)) {
                            Text(category?.title ?: "Категория", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(if (level == 100) "План исчерпан" else if (level > 0) "Порог почти достигнут" else "Расходы в плане", color = if(level > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { existing = b; dialog = true }) { Text("Изменить") }
                    }
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = if (level > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Уже потрачено"); AmountText(spent,b.currency) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Запланировано"); AmountText(b.limitAmount,b.currency) }
                    Text("Доступно: " + money(b.limitAmount-spent,b.currency), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onDelete(b.id) }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
    if (dialog) CreateBudgetDialog(state,month,existing,{ dialog = false },{ onSave(it); dialog = false })
}
@Composable fun CreateBudgetDialog(state: FinanceState, month: YearMonth, existing: Budget?, onDismiss: () -> Unit, onSave: (Budget) -> Unit) {
    val categories = state.categories.filter { it.type == OperationType.EXPENSE && (existing == null || it.id == existing.categoryId) }
    var category by remember { mutableStateOf(existing?.categoryId ?: categories.firstOrNull()?.id ?: "") }
    var currency by remember { mutableStateOf(existing?.currency ?: Currency.RUB) }
    var limit by remember { mutableStateOf(existing?.let { BigDecimal.valueOf(it.limitAmount,2).toPlainString() } ?: "") }
    var threshold by remember { mutableStateOf(existing?.notifyAtPercent?.toString() ?: "80") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("План на месяц") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceMenu("Категория", categories, categories.find { it.id == category }, { it.title }, { category = it.id })
            ChoiceMenu("Валюта", existing?.let { listOf(it.currency) } ?: Currency.entries, currency, { it.name }, { currency = it })
            OutlinedTextField(limit, { limit = it }, label = { Text("Сумма на категорию") }, singleLine = true)
            OutlinedTextField(threshold, { threshold = it }, label = { Text("Напомнить при, %") }, singleLine = true)
            if (error) Text("Проверьте сумму и процент оповещения (от 1 до 99).", color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = {
        try {
            val amount = parseMoney(limit)
            val percent = threshold.toInt()
            require(amount > 0 && percent in 1..99 && category.isNotBlank())
            onSave(Budget(existing?.id ?: java.util.UUID.randomUUID().toString(),category,amount,month.toString(),percent,currency))
        } catch (_: Exception) { error = true }
    }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
