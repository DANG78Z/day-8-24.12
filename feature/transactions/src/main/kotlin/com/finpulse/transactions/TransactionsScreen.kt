package com.finpulse.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.finpulse.model.*
import com.finpulse.ui.*
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class TransactionFilter(val query: String = "", val accountId: String = "", val categoryId: String = "")
class FilterUseCase {
    operator fun invoke(filter: TransactionFilter) = filter.copy(query = filter.query.trim())
}

@Composable fun TransactionsListScreen(state: FinanceState, page: LazyPagingItems<Transaction>, filter: TransactionFilter,
    onFilter: (TransactionFilter) -> Unit, onAdd: () -> Unit, onEdit: (Transaction) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionTitle("История операций")
            FilledTonalButton(onClick = onAdd) { Text("+ Запись") }
        }
        OutlinedTextField(filter.query, { onFilter(filter.copy(query = it)) }, label = { Text("Найти по названию или заметке") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val accountChoices = listOf(Account("", "Любой счёт")) + state.accounts
            val categoryChoices = listOf(Category("", "Любая категория", OperationType.EXPENSE, "", "#68758C")) + state.categories
            ChoiceMenu("Счёт", accountChoices, accountChoices.find { it.id == filter.accountId }, { it.name },
                { onFilter(filter.copy(accountId = it.id)) }, Modifier.weight(1f))
            ChoiceMenu("Категория", categoryChoices, categoryChoices.find { it.id == filter.categoryId }, { it.title },
                { onFilter(filter.copy(categoryId = it.id)) }, Modifier.weight(1f))
        }
        if (page.loadState.refresh is LoadState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (page.loadState.refresh is LoadState.Error) TextButton(onClick = page::retry) { Text("Загрузка не удалась · попробовать снова") }
        if (page.itemCount == 0 && page.loadState.refresh is LoadState.NotLoading) EmptyState("Подходящих записей пока нет")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(page.itemCount, key = page.itemKey { it.id }) { index ->
                val t = page[index]
                if (t != null) {
                    val previous = if (index > 0) page.peek(index-1) else null
                    if (previous == null || localDate(previous.timestamp) != localDate(t.timestamp)) {
                        Text(localDate(t.timestamp).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")), modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    TransactionRow(t, state, Modifier.clickable { onEdit(t) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            if (page.loadState.append is LoadState.Loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AddTransactionSheet(state: FinanceState, existing: Transaction?, onDismiss: () -> Unit,
    onSave: (Transaction) -> Unit, onDelete: (String) -> Unit) {
    var type by remember { mutableStateOf(existing?.type ?: OperationType.EXPENSE) }
    var amount by remember { mutableStateOf(existing?.let { BigDecimal.valueOf(it.amount,2).toPlainString().replace('.',',') } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: state.accounts.firstOrNull()?.id ?: "") }
    var destination by remember { mutableStateOf(existing?.destinationAccountId ?: "") }
    var categoryId by remember { mutableStateOf(existing?.categoryId ?: "food") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var date by remember { mutableStateOf(existing?.let { localDate(it.timestamp).toString() } ?: LocalDate.now().toString()) }
    var error by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val categoryOptions = state.categories.filter { it.type == type }
    val account = state.accounts.find { it.id == accountId }
    val destinations = state.accounts.filter { it.id != accountId && it.currency == account?.currency }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,bottom=28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(if (existing == null) "Добавить запись" else "Изменить запись")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(OperationType.EXPENSE to "Расход", OperationType.INCOME to "Доход", OperationType.TRANSFER to "Перевод").forEach { (t, label) ->
                    FilterChip(selected = type == t, onClick = { type = t; categoryId = state.categories.firstOrNull { it.type == t }?.id ?: "" }, label = { Text(label) })
                }
            }
            Text((amount.ifBlank { "0" }) + " " + (account?.currency?.symbol ?: "₽"), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            NumPadView(amount) { amount = it }
            ChoiceMenu("Счёт", state.accounts, account, { it.name + " · " + it.currency.name }, { accountId = it.id; destination = "" })
            if (type == OperationType.TRANSFER) ChoiceMenu("Счёт получателя", destinations, destinations.find { it.id == destination }, { it.name }, { destination = it.id })
            else ChoiceMenu("Категория", categoryOptions, categoryOptions.find { it.id == categoryId }, { it.title }, { categoryId = it.id })
            OutlinedTextField(date, { date = it }, label = { Text("Дата (ГГГГ-ММ-ДД)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Заметка (необязательно)") }, modifier = Modifier.fillMaxWidth())
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                try {
                    val value = parseMoney(amount)
                    require(value > 0 && accountId.isNotBlank()) { "Укажите сумму и счёт" }
                    require(type != OperationType.TRANSFER || destinations.any { it.id == destination }) { "Выберите счёт получателя" }
                    val cat = if (type == OperationType.TRANSFER) "transfer" else categoryOptions.find { it.id == categoryId }?.id ?: throw IllegalArgumentException("Выберите категорию")
                    val parsedDate = LocalDate.parse(date)
                    val timestamp = if (existing != null && date == localDate(existing.timestamp).toString()) existing.timestamp else if (parsedDate == LocalDate.now()) System.currentTimeMillis() else parsedDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val t = Transaction(id = existing?.id ?: java.util.UUID.randomUUID().toString(), accountId = accountId, categoryId = cat, amount = value, type = type, timestamp = timestamp, note = note.trim(), destinationAccountId = destination.takeIf { type == OperationType.TRANSFER })
                    onSave(t)
                } catch (_: Exception) { error = "Не удалось проверить введённые данные." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Готово") }
            if (existing != null) OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete && existing != null) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Удалить операцию?") },
        text = { Text("Сумма будет исключена из баланса счёта.") }, confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(existing.id) }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } })
}
