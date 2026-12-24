package com.finpulse.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.finpulse.model.*
import com.finpulse.ui.*
import java.time.LocalDate
import java.time.YearMonth
import java.math.BigDecimal
import java.math.RoundingMode

class CalculateStatsUseCase {
    operator fun invoke(state: FinanceState, currency: Currency, start: LocalDate, end: LocalDate) = state.summary(currency,start,end)
}
@Composable fun PieChartCanvas(totals: List<CategoryTotal>, currency: Currency, modifier: Modifier = Modifier) {
    val total = totals.sumOf { it.amount }
    val neutral = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            val stroke = Stroke(width = 30.dp.toPx())
            val inset = stroke.width/2
            val top = androidx.compose.ui.geometry.Offset(inset,inset)
            val arcSize = androidx.compose.ui.geometry.Size(size.width-2*inset,size.height-2*inset)
            if(total == 0L) drawArc(neutral,0f,360f,false,top,arcSize,style=stroke)
            var start = -90f
            totals.forEach { item ->
                val sweep = (item.amount.toDouble()/total.toDouble()*360).toFloat()
                drawArc(colorOf(item.category.colorHex),start,sweep,false,top,arcSize,style=stroke)
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Всего потрачено", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(money(total,currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable fun AnalyticsScreen(state: FinanceState, currency: Currency, onCurrency: (Currency) -> Unit) {
    val today = LocalDate.now()
    var period by remember { mutableStateOf("Месяц") }
    var startText by remember { mutableStateOf(today.withDayOfMonth(1).toString()) }
    var endText by remember { mutableStateOf(today.toString()) }
    var selected by remember { mutableStateOf<String?>(null) }
    val range = when(period) {
        "Неделя" -> today.minusDays(6) to today
        "Месяц" -> today.withDayOfMonth(1) to today
        else -> runCatching { LocalDate.parse(startText) to LocalDate.parse(endText) }.getOrNull()?.takeIf { !it.first.isAfter(it.second) }
    }
    val summary = range?.let { CalculateStatsUseCase()(state,currency,it.first,it.second) } ?: Summary(0,0,emptyList())
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { SectionTitle("Финансовый обзор"); Text("Сопоставьте поступления и траты за выбранные даты", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item {
            ChoiceMenu("Валюта", Currency.entries,currency,{it.name},onCurrency)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Неделя","Месяц","Период").forEach { p -> FilterChip(selected = p==period,onClick={period=p;selected=null},label={Text(p)}) }
            }
            if(period=="Период") {
                OutlinedTextField(startText,{startText=it},label={Text("С (ГГГГ-ММ-ДД)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(endText,{endText=it},label={Text("По (ГГГГ-ММ-ДД)")},modifier=Modifier.fillMaxWidth())
                if (range == null) Text("Укажите правильный диапазон дат", color = MaterialTheme.colorScheme.error)
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    SectionTitle("Куда уходят деньги")
                    PieChartCanvas(summary.categories,currency)
                    selected?.let { id ->
                        summary.categories.find { it.category.id == id }?.let { Text(it.category.title + ": " + money(it.amount,currency), color=MaterialTheme.colorScheme.primary) }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){ Text("Поступления");AmountText(summary.income,currency,true) }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){ Text("Траты");AmountText(summary.expenses,currency,false) }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){ Text("Разница");AmountText(summary.income-summary.expenses,currency) }
                }
            }
        }
        item { SectionTitle("Распределение трат") }
        if(summary.categories.isEmpty()) item { EmptyState("За этот интервал расходов нет") }
        items(summary.categories,key={it.category.id}) { t ->
            val share = if(summary.expenses>0) BigDecimal.valueOf(t.amount).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(summary.expenses),1,RoundingMode.HALF_UP).toPlainString() else "0"
            Card(onClick={ selected=t.category.id },colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(12.dp).background(colorOf(t.category.colorHex),CircleShape))
                    Column(Modifier.weight(1f)){Text(t.category.title);Text("$share%",style=MaterialTheme.typography.labelSmall)}
                    AmountText(t.amount,currency)
                }
            }
        }
        item { SectionTitle("Последние три месяца") }
        val months=(2 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
        val rows=months.map { m -> m to state.summary(currency,m.atDay(1),m.atEndOfMonth()) }
        val maximum=rows.maxOfOrNull { maxOf(it.second.income,it.second.expenses) }?.coerceAtLeast(1L) ?: 1L
        items(rows) { (m,s) ->
            Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(m.toString(),fontWeight=FontWeight.Bold)
                    Text("Доходы: "+money(s.income,currency))
                    LinearProgressIndicator(progress={ (s.income.toDouble()/maximum).toFloat() },modifier=Modifier.fillMaxWidth())
                    Text("Расходы: "+money(s.expenses,currency))
                    LinearProgressIndicator(progress={ (s.expenses.toDouble()/maximum).toFloat() },modifier=Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.error)
                    Text("Изменение: "+money(s.income-s.expenses,currency),color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
