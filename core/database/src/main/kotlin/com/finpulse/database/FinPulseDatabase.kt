package com.finpulse.database

import android.content.Context
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.room.*
import com.finpulse.model.*
import com.finpulse.model.Transaction
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName = "accounts")
data class AccountEntity(@PrimaryKey val id: String, val name: String, val balance: Long, val currency: String, val colorHex: String)
@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val id: String, val title: String, val type: String, val iconName: String, val colorHex: String)
@Entity(tableName = "transactions", indices = [Index("timestamp"), Index("categoryId"), Index("accountId"), Index("syncStatus")])
data class TransactionEntity(
    @PrimaryKey val id: String, val accountId: String, val categoryId: String, val amount: Long,
    val type: String, val timestamp: Long, val note: String, val syncStatus: String,
    val destinationAccountId: String?, val updatedAt: Long
)
@Entity(tableName = "budgets", indices = [Index(value = ["categoryId", "periodMonth", "currency"], unique = true)])
data class BudgetEntity(
    @PrimaryKey val id: String, val categoryId: String, val limitAmount: Long,
    val periodMonth: String, val notifyAtPercent: Int, val currency: String, val notifiedLevel: Int
)
fun AccountEntity.model() = Account(id, name, balance, Currency.valueOf(currency), colorHex)
fun Account.entity() = AccountEntity(id, name, balance, currency.name, colorHex)
fun CategoryEntity.model() = Category(id, title, OperationType.valueOf(type), iconName, colorHex)
fun Category.entity() = CategoryEntity(id, title, type.name, iconName, colorHex)
fun TransactionEntity.model() = Transaction(id, accountId, categoryId, amount, OperationType.valueOf(type), timestamp, note,
    SyncStatus.valueOf(syncStatus), destinationAccountId, updatedAt)
fun Transaction.entity() = TransactionEntity(id, accountId, categoryId, amount, type.name, timestamp, note,
    syncStatus.name, destinationAccountId, updatedAt)
fun BudgetEntity.model() = Budget(id, categoryId, limitAmount, periodMonth, notifyAtPercent, Currency.valueOf(currency), notifiedLevel)
fun Budget.entity() = BudgetEntity(id, categoryId, limitAmount, periodMonth, notifyAtPercent, currency.name, notifiedLevel)

@Dao interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY name") fun observe(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM accounts") suspend fun all(): List<AccountEntity>
    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun find(id: String): AccountEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(value: AccountEntity)
    @Upsert suspend fun upsert(value: AccountEntity)
    @Query("UPDATE accounts SET balance=:balance WHERE id=:id") suspend fun balance(id: String, balance: Long)
    @Query("UPDATE accounts SET name=:name WHERE id=:id") suspend fun rename(id: String, name: String)
    @Query("DELETE FROM accounts WHERE id=:id") suspend fun delete(id: String)
}
@Dao interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY title") fun observe(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM categories") suspend fun all(): List<CategoryEntity>
    @Query("SELECT * FROM categories WHERE id=:id") suspend fun find(id: String): CategoryEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(values: List<CategoryEntity>)
}
@Dao interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE syncStatus!='DELETED' ORDER BY timestamp DESC, id") fun observe(): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM transactions") suspend fun all(): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE id=:id") suspend fun find(id: String): TransactionEntity?
    @Query("SELECT * FROM transactions WHERE syncStatus!='SYNCED'") suspend fun pending(): List<TransactionEntity>
    @Upsert suspend fun upsert(value: TransactionEntity)
    @Query("UPDATE transactions SET syncStatus='SYNCED' WHERE id=:id AND updatedAt=:updatedAt AND syncStatus='PENDING'") suspend fun acknowledge(id: String, updatedAt: Long)
    @Query("DELETE FROM transactions WHERE id=:id") suspend fun remove(id: String)
    @Query("DELETE FROM transactions WHERE id=:id AND updatedAt=:updatedAt AND syncStatus='DELETED'") suspend fun removeAcknowledged(id: String, updatedAt: Long)
    @Query("""
        SELECT transactions.* FROM transactions LEFT JOIN categories ON transactions.categoryId=categories.id
        WHERE transactions.syncStatus!='DELETED'
        AND (:accountId='' OR transactions.accountId=:accountId OR transactions.destinationAccountId=:accountId)
        AND (:categoryId='' OR transactions.categoryId=:categoryId)
        AND (:search='' OR transactions.note LIKE '%' || :search || '%' OR categories.title LIKE '%' || :search || '%')
        ORDER BY transactions.timestamp DESC, transactions.id
    """)
    fun page(search: String, accountId: String, categoryId: String): PagingSource<Int, TransactionEntity>
}
@Dao interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY periodMonth DESC") fun observe(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM budgets") suspend fun all(): List<BudgetEntity>
    @Query("SELECT * FROM budgets WHERE categoryId=:categoryId AND periodMonth=:month AND currency=:currency")
    suspend fun find(categoryId: String, month: String, currency: String): BudgetEntity?
    @Upsert suspend fun upsert(value: BudgetEntity)
    @Query("DELETE FROM budgets WHERE id=:id") suspend fun delete(id: String)
}
@Database(entities = [AccountEntity::class, CategoryEntity::class, TransactionEntity::class, BudgetEntity::class],
    version = 1, exportSchema = false)
abstract class FinPulseDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun budgets(): BudgetDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provide(@ApplicationContext context: Context): FinPulseDatabase =
        Room.databaseBuilder(context, FinPulseDatabase::class.java, "finpulse.db").build()
}

@Singleton
class FinanceRepository @Inject constructor(private val db: FinPulseDatabase) {
    val state: Flow<FinanceState> = combine(db.accounts().observe(), db.categories().observe(),
        db.transactions().observe(), db.budgets().observe()) { accounts, categories, transactions, budgets ->
        FinanceState(accounts.map { it.model() }, categories.map { it.model() },
            transactions.map { it.model() }, budgets.map { it.model() })
    }
    suspend fun initialize() = db.withTransaction {
        db.categories().seed(defaultCategories.map { it.entity() })
        db.accounts().seed(Account("cash", "Наличные").entity())
        db.accounts().seed(Account("card", "Основная карта", colorHex = "#5975C9").entity())
    }
    fun pages(search: String, accountId: String, categoryId: String) =
        Pager(PagingConfig(pageSize = 30, enablePlaceholders = false)) {
            db.transactions().page(search, accountId, categoryId)
        }.flow

    private suspend fun apply(t: Transaction, reverse: Boolean) {
        val ids = listOfNotNull(t.accountId, t.destinationAccountId).distinct()
        for (id in ids) {
            val a = requireNotNull(db.accounts().find(id)) { "Счёт не найден" }
            val delta = balanceDelta(t, id)
            db.accounts().balance(id, Math.addExact(a.balance, if (reverse) -delta else delta))
        }
    }
    private suspend fun validate(t: Transaction) {
        require(t.amount > 0) { "Введите положительную сумму" }
        val account = requireNotNull(db.accounts().find(t.accountId)) { "Выберите счёт" }
        val category = requireNotNull(db.categories().find(t.categoryId)) { "Выберите категорию" }
        require(category.type == t.type.name) { "Категория не соответствует типу" }
        if (t.type == OperationType.TRANSFER) {
            val dest = requireNotNull(t.destinationAccountId?.let { db.accounts().find(it) }) { "Выберите счёт получателя" }
            require(dest.id != account.id && dest.currency == account.currency) { "Перевод возможен между разными счетами одной валюты" }
        } else require(t.destinationAccountId == null)
    }
    suspend fun save(t: Transaction) = db.withTransaction {
        validate(t)
        val old = db.transactions().find(t.id)?.model()
        if (old != null && old.syncStatus != SyncStatus.DELETED) apply(old, true)
        val next = t.copy(syncStatus = SyncStatus.PENDING,
            updatedAt = maxOf(System.currentTimeMillis(), (old?.updatedAt ?: 0) + 1))
        apply(next, false)
        db.transactions().upsert(next.entity())
    }
    suspend fun delete(id: String) = db.withTransaction {
        val old = db.transactions().find(id)?.model() ?: return@withTransaction
        if (old.syncStatus == SyncStatus.DELETED) return@withTransaction
        apply(old, true)
        db.transactions().upsert(old.copy(syncStatus = SyncStatus.DELETED,
            updatedAt = maxOf(System.currentTimeMillis(), old.updatedAt + 1)).entity())
    }
    suspend fun addAccount(account: Account) = db.withTransaction {
        require(account.name.isNotBlank()) { "Введите название счёта" }
        require(db.accounts().find(account.id) == null) { "Счёт уже существует" }
        db.accounts().upsert(account.entity())
    }
    suspend fun renameAccount(id: String, name: String) = db.withTransaction {
        require(name.isNotBlank()) { "Введите название счёта" }
        require(db.accounts().find(id) != null) { "Счёт не найден" }
        db.accounts().rename(id, name.trim())
    }
    suspend fun saveBudget(budget: Budget) = db.withTransaction {
        require(budget.limitAmount > 0) { "Лимит должен быть больше нуля" }
        require(budget.notifyAtPercent in 1..99)
        require(db.categories().find(budget.categoryId)?.type == "EXPENSE")
        YearMonth.parse(budget.periodMonth)
        val old = db.budgets().find(budget.categoryId, budget.periodMonth, budget.currency.name)
        db.budgets().upsert(budget.copy(id = old?.id ?: budget.id,
            notifiedLevel = if (old != null && old.limitAmount == budget.limitAmount && old.notifyAtPercent == budget.notifyAtPercent) old.notifiedLevel else 0).entity())
    }
    suspend fun deleteBudget(id: String) = db.budgets().delete(id)

    suspend fun snapshot(): FinanceState = db.withTransaction {
        FinanceState(db.accounts().all().map { it.model() }, db.categories().all().map { it.model() },
            db.transactions().all().map { it.model() }.filter { it.syncStatus != SyncStatus.DELETED }, db.budgets().all().map { it.model() })
    }
    suspend fun checkBudgets(): List<Pair<Budget,Int>> = db.withTransaction {
        val data = snapshot()
        val result = mutableListOf<Pair<Budget,Int>>()
        for (b in data.budgets.filter { it.periodMonth == YearMonth.now().toString() }) {
            val level = budgetLevel(data.spent(b), b.limitAmount, b.notifyAtPercent)
            if (level > b.notifiedLevel) result.add(b to level)
            if (level != b.notifiedLevel) db.budgets().upsert(b.copy(notifiedLevel = level).entity())
        }
        result
    }
    // Build both account definitions and pending changes from a single consistent snapshot.
    suspend fun syncPayload(): Pair<List<Account>, List<Transaction>> = db.withTransaction {
        val data = snapshot()
        val accounts = data.accounts.map { a -> a.copy(balance = data.transactions.fold(a.balance) { balance, t ->
            Math.subtractExact(balance, balanceDelta(t, a.id))
        }) }
        accounts to db.transactions().pending().map { it.model() }
    }
    suspend fun merge(sent: List<Transaction>, acceptedIds: Set<String>, remoteAccounts: List<Account>, remote: List<Transaction>) = db.withTransaction {
        for (account in remoteAccounts) db.accounts().seed(account.entity())
        for (t in remote) {
            val local = db.transactions().find(t.id)?.model()
            if (local != null && (local.updatedAt > t.updatedAt ||
                    (local.updatedAt == t.updatedAt && local.syncStatus != SyncStatus.SYNCED))) continue
            if (t.syncStatus != SyncStatus.DELETED) validate(t)
            if (local != null && local.syncStatus != SyncStatus.DELETED) apply(local, true)
            if (t.syncStatus == SyncStatus.DELETED) db.transactions().remove(t.id)
            else {
                apply(t, false)
                db.transactions().upsert(t.copy(syncStatus = SyncStatus.SYNCED).entity())
            }
        }
        for (t in sent.filter { it.id in acceptedIds }) {
            if (t.syncStatus == SyncStatus.DELETED) db.transactions().removeAcknowledged(t.id, t.updatedAt)
            else db.transactions().acknowledge(t.id, t.updatedAt)
        }
    }
}
