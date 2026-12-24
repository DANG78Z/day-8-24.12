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
        val t=Transaction(accountId="a",categoryId="transfer",amount=1550,type=OperationType.TRANSFER,destinationAccountId="b")
        assertEquals(-1550L,balanceDelta(t,"a"))
        assertEquals(1550L,balanceDelta(t,"b"))
        assertEquals(0L,balanceDelta(t,"c"))
    }
    @Test fun threshold() {
        assertEquals(0,budgetLevel(79,100,80))
        assertEquals(80,budgetLevel(80,100,80))
        assertEquals(100,budgetLevel(100,100,80))
    }
    @Test fun filteredSummary() {
        val t=Transaction(accountId="a",categoryId="food",amount=500,type=OperationType.EXPENSE)
        val state=FinanceState(accounts=listOf(Account("a","Карта")),categories=defaultCategories,
            transactions=listOf(t,t.copy(id="deleted",syncStatus=SyncStatus.DELETED),t.copy(id="salary",type=OperationType.INCOME,categoryId="salary",amount=2000)))
        val today=LocalDate.now()
        assertEquals(500L,state.summary(Currency.RUB,today,today).expenses)
        assertEquals(2000L,state.summary(Currency.RUB,today,today).income)
        assertEquals(0L,state.summary(Currency.USD,today,today).expenses)
        assertEquals(500L,state.spent(Budget(categoryId="food",limitAmount=1000,periodMonth=monthOf(t.timestamp))))
    }
}
