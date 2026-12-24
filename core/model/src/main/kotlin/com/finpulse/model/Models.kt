package com.finpulse.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

@Serializable enum class Currency(val symbol: String) { RUB("₽"), USD("$"), EUR("€") }
@Serializable enum class OperationType { INCOME, EXPENSE, TRANSFER }
@Serializable enum class SyncStatus { SYNCED, PENDING, DELETED }
@Serializable data class Account(
    val id: String = UUID.randomUUID().toString(), val name: String,
    val balance: Long = 0, val currency: Currency = Currency.RUB,
    val colorHex: String = "#087F6E"
)
@Serializable data class Category(
    val id: String, val title: String, val type: OperationType, val iconName: String, val colorHex: String
)
@Serializable data class Transaction(
    val id: String = UUID.randomUUID().toString(), val accountId: String,
    val categoryId: String, val amount: Long, val type: OperationType,
    val timestamp: Long = System.currentTimeMillis(), val note: String = "",
    val syncStatus: SyncStatus = SyncStatus.PENDING, val destinationAccountId: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
@Serializable data class Budget(
    val id: String = UUID.randomUUID().toString(), val categoryId: String,
    val limitAmount: Long, val periodMonth: String, val notifyAtPercent: Int = 80,
    val currency: Currency = Currency.RUB, val notifiedLevel: Int = 0
)
data class FinanceState(
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val budgets: List<Budget> = emptyList()
)
data class CategoryTotal(val category: Category, val amount: Long)
data class Summary(val income: Long, val expenses: Long, val categories: List<CategoryTotal>)
val defaultCategories = listOf(
    Category("food", "Покупки и продукты", OperationType.EXPENSE, "🛒", "#087F6E"),
    Category("transport", "Поездки", OperationType.EXPENSE, "🚌", "#5969D8"),
    Category("home", "Дом и быт", OperationType.EXPENSE, "🏠", "#8770C8"),
    Category("fun", "Досуг", OperationType.EXPENSE, "🎮", "#D58B42"),
    Category("health", "Здоровье", OperationType.EXPENSE, "✚", "#D85D78"),
    Category("other", "Прочее", OperationType.EXPENSE, "•", "#68758C"),
    Category("salary", "Оплата труда", OperationType.INCOME, "₽", "#087F6E"),
    Category("gift", "Подарки и бонусы", OperationType.INCOME, "🎁", "#8770C8"),
    Category("income_other", "Прочие поступления", OperationType.INCOME, "＋", "#68758C"),
    Category("transfer", "Между счетами", OperationType.TRANSFER, "↔", "#5969D8")
)
fun parseMoney(input: String): Long = input.trim().replace(',', '.').toBigDecimal()
    .setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact()
fun money(amount: Long, currency: Currency): String {
    val number = BigDecimal.valueOf(amount, 2).setScale(2).toPlainString()
    val parts = number.split(".")
    val whole = parts[0].reversed().chunked(3).joinToString(" ").reversed().replace("- ", "-")
    return "$whole,${parts[1]} ${currency.symbol}"
}
fun localDate(timestamp: Long): LocalDate = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
fun monthOf(timestamp: Long): String = YearMonth.from(localDate(timestamp)).toString()
fun FinanceState.currencyOf(t: Transaction): Currency? = accounts.find { it.id == t.accountId }?.currency
fun FinanceState.summary(currency: Currency, start: LocalDate, end: LocalDate): Summary {
    val selected = transactions.filter { it.syncStatus != SyncStatus.DELETED && currencyOf(it) == currency &&
        localDate(it.timestamp) in start..end }
    val expenses = selected.filter { it.type == OperationType.EXPENSE }
    val totals = expenses.groupBy { it.categoryId }.mapNotNull { (id, list) ->
        categories.find { it.id == id }?.let { CategoryTotal(it, list.sumOf { t -> t.amount }) }
    }.sortedByDescending { it.amount }
    return Summary(selected.filter { it.type == OperationType.INCOME }.sumOf { it.amount },
        expenses.sumOf { it.amount }, totals)
}
fun FinanceState.spent(budget: Budget): Long = transactions.filter {
    it.syncStatus != SyncStatus.DELETED && it.type == OperationType.EXPENSE &&
        it.categoryId == budget.categoryId && currencyOf(it) == budget.currency && monthOf(it.timestamp) == budget.periodMonth
}.sumOf { it.amount }
fun budgetLevel(spent: Long, limit: Long, threshold: Int): Int {
    if (limit <= 0) return 0
    val scaled = BigDecimal.valueOf(spent).multiply(BigDecimal.valueOf(100))
    return if (spent >= limit) 100 else if (scaled >= BigDecimal.valueOf(limit).multiply(BigDecimal.valueOf(threshold.toLong()))) threshold else 0
}
fun balanceDelta(t: Transaction, accountId: String): Long = when {
    t.type == OperationType.TRANSFER && t.destinationAccountId == accountId -> t.amount
    t.accountId != accountId -> 0
    t.type == OperationType.INCOME -> t.amount
    else -> -t.amount
}
