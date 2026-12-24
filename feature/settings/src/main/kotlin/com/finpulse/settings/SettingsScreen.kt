package com.finpulse.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.finpulse.model.*
import com.finpulse.ui.*

class ExportCsvUseCase {
    operator fun invoke(state: FinanceState): String = buildString {
        fun escape(text: String): String {
            val safe = if (text.startsWith("=") || text.startsWith("+") || text.startsWith("-") || text.startsWith("@")) "'"+text else text
            return "\"" + safe.replace("\"","\"\"") + "\""
        }
        append('\uFEFF')
        appendLine("Дата;Тип;Счёт;Категория;Сумма;Валюта;Комментарий")
        state.transactions.filter { it.syncStatus != SyncStatus.DELETED }.forEach { t ->
            val a = state.accounts.find { it.id==t.accountId }
            val category = state.categories.find { it.id==t.categoryId }
            appendLine(listOf(localDate(t.timestamp).toString(), when(t.type){OperationType.INCOME->"Доход";OperationType.EXPENSE->"Расход";OperationType.TRANSFER->"Перевод"},
                a?.name.orEmpty(),category?.title.orEmpty(),java.math.BigDecimal.valueOf(t.amount,2).toPlainString(),a?.currency?.name.orEmpty(),t.note).joinToString(";"){escape(it)})
        }
    }
}

@Composable fun SettingsScreen(state: FinanceState, dark: Boolean, locked: Boolean, connectedUrl: String,
    onDark: (Boolean)->Unit, onLock:(Boolean)->Unit, onAccount:(Account)->Unit, onRename:(String,String)->Unit,
    onLogin:(String,String,String)->Unit,onLogout:()->Unit,onSync:()->Unit,onExport:()->Unit) {
    var accountDialog by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Account?>(null) }
    var login by remember { mutableStateOf(false) }
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { SectionTitle("Параметры приложения") }
        item {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("Оформление: тёмное");Switch(dark,onDark)}
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Защита при запуске");Text("Биометрия или код блокировки устройства",style=MaterialTheme.typography.bodySmall)};Switch(locked,onLock)}
        }
        item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){SectionTitle("Платёжные счета");FilledTonalButton(onClick={accountDialog=true}){Text("+ Добавить")}} }
        items(state.accounts,key={it.id}) { a ->
            Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(a.name);Text(a.currency.name,style=MaterialTheme.typography.bodySmall);TextButton(onClick={renaming=a}){Text("Изменить")}};AmountText(a.balance,a.currency)}
            }
        }
        item {
            SectionTitle("Резервная синхронизация")
            Text(if(connectedUrl.isBlank()) "Сервис не настроен. Приложение хранит данные на устройстве." else "Адрес сервиса: $connectedUrl")
            if(connectedUrl.isBlank()) Button(onClick={login=true},modifier=Modifier.fillMaxWidth()){Text("Настроить подключение")}
            else {
                Button(onClick=onSync,modifier=Modifier.fillMaxWidth()){Text("Обновить данные")}
                OutlinedButton(onClick=onLogout,modifier=Modifier.fillMaxWidth()){Text("Отключить сервис")}
            }
        }
        item {
            SectionTitle("Архив и перенос")
            OutlinedButton(onClick=onExport,modifier=Modifier.fillMaxWidth()){Text("Сохранить историю в CSV")}
            Text("FinPulse · управление личными финансами",color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if(accountDialog) {
        var name by remember {mutableStateOf("")}
        var amount by remember {mutableStateOf("0")}
        var currency by remember {mutableStateOf(Currency.RUB)}
        var error by remember {mutableStateOf(false)}
        AlertDialog(onDismissRequest={accountDialog=false},title={Text("Добавить платёжный счёт")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(name,{name=it},label={Text("Как назвать счёт?")})
                OutlinedTextField(amount,{amount=it},label={Text("Текущая сумма")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                ChoiceMenu("Валюта",Currency.entries,currency,{it.name},{currency=it})
                if(error) Text("Введите название и корректную сумму",color=MaterialTheme.colorScheme.error)
            }
        },confirmButton={TextButton(onClick={
            try{require(name.isNotBlank());onAccount(Account(name=name.trim(),balance=parseMoney(amount),currency=currency));accountDialog=false}catch(_:Exception){error=true}
        }){Text("Создать")}},dismissButton={TextButton(onClick={accountDialog=false}){Text("Отмена")}})
    }
    renaming?.let { account ->
        var name by remember(account.id) { mutableStateOf(account.name) }
        AlertDialog(onDismissRequest={renaming=null},title={Text("Изменить подпись счёта")},text={OutlinedTextField(name,{name=it},label={Text("Новое название")})},
            confirmButton={TextButton(onClick={onRename(account.id,name);renaming=null},enabled=name.isNotBlank()){Text("Сохранить")}},
            dismissButton={TextButton(onClick={renaming=null}){Text("Отмена")}})
    }
    if(login) AuthScreen(onDismiss={login=false},onLogin={url,email,password->onLogin(url,email,password);login=false})
}
@Composable fun AuthScreen(onDismiss:()->Unit,onLogin:(String,String,String)->Unit) {
    var url by remember {mutableStateOf("")}
    var email by remember {mutableStateOf("")}
    var password by remember {mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Подключение сервиса")},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Введите адрес API и учётные данные. Операции будут передаваться выбранному сервису.")
            OutlinedTextField(url,{url=it},label={Text("Адрес HTTPS API")},singleLine=true)
            OutlinedTextField(email,{email=it},label={Text("Электронная почта")},singleLine=true)
            OutlinedTextField(password,{password=it},label={Text("Код доступа")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
        }
    },confirmButton={TextButton(onClick={onLogin(url.trim(),email.trim(),password)},enabled=url.startsWith("https://")&&email.isNotBlank()&&password.isNotBlank()){Text("Войти")}},dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}})
}
