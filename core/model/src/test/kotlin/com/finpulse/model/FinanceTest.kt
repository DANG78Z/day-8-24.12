package com.finpulse.model

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FinanceTest {
    @Test fun exactMoney() {
        assertEquals(123456L,parseMoney("1234,56"))
        assertEquals(10L,parseMoney("0.10"))
        assertEquals("-1 234,56 ₽",money(-123456,Currency.RUB))
        assertThrows(ArithmeticException::class.java){parseMoney("1.234")}
    }
    @Test fun transferDeltas() {
        val transfer=Transaction(accountId="wallet",categoryId="transfer",amount=4275,type=OperationType.TRANSFER,destinationAccountId="travel")
        assertEquals(-4275L,balanceDelta(transfer,"wallet"))
        assertEquals(4275L,balanceDelta(transfer,"travel"))
        assertEquals(0L,balanceDelta(transfer,"savings"))
    }
    @Test fun threshold() {
        assertEquals(0,budgetLevel(79,100,80))
        assertEquals(80,budgetLevel(80,100,80))
        assertEquals(100,budgetLevel(100,100,80))
    }
    @Test fun filteredSummary() {
        val grocery=Transaction(accountId="wallet",categoryId="food",amount=2845,type=OperationType.EXPENSE)
        val state=FinanceState(accounts=listOf(Account("wallet","Кошелёк")),categories=defaultCategories,
            transactions=listOf(grocery,grocery.copy(id="archived-entry",syncStatus=SyncStatus.DELETED),
                grocery.copy(id="payday",type=OperationType.INCOME,categoryId="salary",amount=186500)))
        val today=LocalDate.now()
        assertEquals(2845L,state.summary(Currency.RUB,today,today).expenses)
        assertEquals(186500L,state.summary(Currency.RUB,today,today).income)
        assertEquals(0L,state.summary(Currency.USD,today,today).expenses)
        assertEquals(2845L,state.spent(Budget(categoryId="food",limitAmount=15000,periodMonth=monthOf(grocery.timestamp))))
    }
}
