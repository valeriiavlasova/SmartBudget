package pl.edu.finanseosobiste.data

import androidx.lifecycle.LiveData
import java.time.YearMonth

interface FinanceRepository {
    val allCategories: LiveData<List<CategoryEntity>>
    val currentMonthExpenses: LiveData<List<ExpenseWithCategory>>
    val currentMonthCategorySummaries: LiveData<List<CategoryExpenseSummary>>
    val budgetConfig: LiveData<BudgetConfigEntity?>
    val recurringPayments: LiveData<List<RecurringPayment>>
    val savingsGoals: LiveData<List<SavingsGoal>>
    val accounts: LiveData<List<Account>>
    val balances: LiveData<List<AccountBalance>>
    val entries: LiveData<List<CashEntry>>
    suspend fun resetData(demo: Boolean)
    suspend fun exportExpenses(start: Long,end: Long): List<ExpenseWithCategory>
    fun summariesInMonth(start: Long,end: Long): LiveData<List<CategoryExpenseSummary>>
    fun monthBudgetLive(month: String): LiveData<Long?>
    fun expensesInMonth(start: Long,end: Long): LiveData<List<ExpenseWithCategory>>
    fun chartExpenses(start: Long,end: Long): LiveData<List<ExpenseEntity>>
    suspend fun getAllCategorySummaries(): List<CategoryExpenseSummary>
    suspend fun allExpenses(): List<ExpenseEntity>
    suspend fun insertExpense(expense: ExpenseEntity): Long
    suspend fun updateExpense(expense: ExpenseEntity): Int
    suspend fun deleteExpenseById(id: Long): Int
    suspend fun insertCategory(category: CategoryEntity): Long
    suspend fun updateCategory(category: CategoryEntity)
    suspend fun getCategoryById(id: Long): CategoryEntity?
    suspend fun getTotalSpentForCategoryThisMonth(id: Long): Long
    suspend fun getTotalSpentThisMonth(): Long
    suspend fun getBudgetConfig(): BudgetConfigEntity
    suspend fun updateTotalMonthlyLimit(amount: Long)
    suspend fun saveMonthBudget(rule: MonthBudget)
    suspend fun addRecurring(payment: RecurringPayment)
    suspend fun deleteRecurring(id: Long)
    suspend fun pay(payment: RecurringPayment): Boolean
    suspend fun addGoal(goal: SavingsGoal)
    suspend fun deleteGoal(id: Long)
    suspend fun contribute(id: Long,amount: Long,accountId: Long,withdraw: Boolean)
    suspend fun addAccount(name: String,opening: Long)
    suspend fun updateAccount(account: Account)
    suspend fun income(id: Long,title: String,amount: Long,date: Long)
    suspend fun transfer(from: Long,to: Long,amount: Long,date: Long,title: String)
    suspend fun editEntry(id: Long,title: String,amount: Long,from: Long,to: Long?,timestamp: Long)
    suspend fun removeEntry(entry: CashEntry)
    fun backup(context: android.content.Context,output: java.io.OutputStream)
    fun restoreBytes(context: android.content.Context,bytes: ByteArray)
}
