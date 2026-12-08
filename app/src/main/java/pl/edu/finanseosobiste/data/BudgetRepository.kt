package pl.edu.finanseosobiste.data

import androidx.room.withTransaction
import pl.edu.finanseosobiste.util.Money
import pl.edu.finanseosobiste.util.BudgetLimitCalculator
import pl.edu.finanseosobiste.util.PaymentSchedule
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class BudgetRepository(private val database: AppDatabase) : FinanceRepository {
    private val budget=database.budgetDao()
    private val finance=database.financeDao()
    private fun monthBounds(): Pair<Long,Long> {
        val month=YearMonth.now()
        val zone=ZoneId.systemDefault()
        return month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    override val allCategories=budget.getAllCategoriesLive()

    override val currentMonthExpenses get()=monthBounds().let { (start,end) -> budget.expensesInMonth(start,end) }

    override val currentMonthCategorySummaries get()=monthBounds().let { (start,end) -> budget.summariesInMonth(start,end) }

    override val budgetConfig=budget.getBudgetConfigLive()

    override val recurringPayments=budget.recurringPayments()

    override val savingsGoals=budget.savingsGoals()

    override val accounts=finance.accounts()

    override val balances=finance.balances()

    override val entries=finance.entries()

    override suspend fun exportExpenses(start: Long,end: Long)=budget.exportExpenses(start,end)

    override fun summariesInMonth(start: Long,end: Long)=budget.summariesInMonth(start,end)

    override fun monthBudgetLive(month: String)=budget.monthBudgetLive(month)

    override fun expensesInMonth(start: Long,end: Long)=budget.expensesInMonth(start,end)

    override fun chartExpenses(start: Long,end: Long)=budget.chartExpenses(start,end)

    override suspend fun getAllCategorySummaries()=monthBounds().let { (start,end) -> budget.summarySnapshot(start,end) }

    override suspend fun allExpenses()=finance.allExpenses()
    private suspend fun <T> moneyTransaction(block: suspend ()->T): T = database.withTransaction {
        val result=block()
        FinancialIntegrity.validate(database.openHelper.writableDatabase)
        result
    }

    override suspend fun resetData(demo: Boolean) {
        database.withTransaction {
            val db=database.openHelper.writableDatabase
            for(table in listOf("cash_entries","expenses","recurring_payments","savings_goals","month_budgets","accounts","budget_config","categories")) db.execSQL("DELETE FROM $table")
            db.execSQL("DELETE FROM sqlite_sequence")
            if(demo) DemoData.seed(db) else DemoData.seedEmpty(db)
            FinancialIntegrity.validate(db)
        }
    }
    private fun validMoney(value: Long,zero: Boolean=false) { require(value in (if(zero) 0L else 1L)..Money.MAX_MINOR) }
    private suspend fun validate(expense: ExpenseEntity) {
        validMoney(expense.amount)
        require(expense.title.isNotBlank() && expense.timestamp in 0..System.currentTimeMillis())
        require(finance.account(expense.accountId)!=null && budget.getCategoryById(expense.categoryId)!=null)
    }

    override suspend fun insertExpense(expense: ExpenseEntity): Long = moneyTransaction { validate(expense);budget.insertExpense(expense) }

    override suspend fun updateExpense(expense: ExpenseEntity): Int = moneyTransaction { validate(expense);budget.updateExpense(expense) }

    override suspend fun deleteExpenseById(id: Long)=budget.deleteExpenseById(id)

    override suspend fun insertCategory(category: CategoryEntity): Long = moneyTransaction { validMoney(category.monthlyLimit);require(category.name.isNotBlank());budget.insertCategory(category) }

    override suspend fun updateCategory(category: CategoryEntity) { validMoney(category.monthlyLimit);moneyTransaction { if(budget.getCategoryById(category.id)==null) throw FinanceRuleException(FinanceRule.NOT_FOUND);budget.updateCategory(category) } }

    override suspend fun getCategoryById(id: Long)=budget.getCategoryById(id)

    override suspend fun getTotalSpentForCategoryThisMonth(id: Long)=getAllCategorySummaries().firstOrNull { it.categoryId==id }?.totalSpent ?: 0L

    override suspend fun getTotalSpentThisMonth()=monthBounds().let { (start,end) -> budget.totalInMonth(start,end) }

    override suspend fun getBudgetConfig(): BudgetConfigEntity {
        val base=budget.getBudgetConfig() ?: BudgetConfigEntity()
        return base.copy(totalMonthlyLimit=budget.monthBudget(YearMonth.now().toString()) ?: base.totalMonthlyLimit)
    }

    override suspend fun updateTotalMonthlyLimit(amount: Long)=saveMonthBudget(MonthBudget(YearMonth.now().toString(),amount))

    override suspend fun saveMonthBudget(rule: MonthBudget) { validMoney(rule.amount);YearMonth.parse(rule.month);moneyTransaction { budget.saveMonthBudget(rule) } }

    override suspend fun addRecurring(payment: RecurringPayment) {
        validMoney(payment.amount)
        require(payment.title.isNotBlank() && payment.frequency in 0..2 && payment.anchorDay in 1..31)
        require(finance.account(payment.accountId)!=null && budget.getCategoryById(payment.categoryId)!=null)
        LocalDate.parse(payment.nextDate)
        moneyTransaction { budget.addRecurring(payment) }
    }

    override suspend fun deleteRecurring(id: Long) {
        if(budget.deleteRecurring(id)==0) throw FinanceRuleException(FinanceRule.NOT_FOUND)
    }

    override suspend fun pay(payment: RecurringPayment): Boolean = moneyTransaction {
        val actual=budget.recurring(payment.id) ?: throw FinanceRuleException(FinanceRule.NOT_FOUND)
        if(actual.nextDate!=payment.nextDate) return@moneyTransaction false
        validMoney(actual.amount)
        require(budget.getCategoryById(actual.categoryId)!=null)
        val due=LocalDate.parse(actual.nextDate)
        require(due<=LocalDate.now() && finance.account(actual.accountId)!=null)
        budget.recordPayment(actual,PaymentSchedule.next(due,actual.frequency,actual.anchorDay).toString(),due.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }

    override suspend fun addGoal(goal: SavingsGoal) { validMoney(goal.target);require(goal.title.isNotBlank() && goal.saved==0L);moneyTransaction { budget.addGoal(goal) } }

    override suspend fun deleteGoal(id: Long) {
        database.withTransaction {
            val goal=budget.goal(id) ?: throw FinanceRuleException(FinanceRule.NOT_FOUND)
            if(goal.saved!=0L) throw FinanceRuleException(FinanceRule.GOAL_NOT_EMPTY)
            if(budget.deleteGoal(id)==0) throw FinanceRuleException(FinanceRule.NOT_FOUND)
        }
    }

    override suspend fun contribute(id: Long,amount: Long,accountId: Long,withdraw: Boolean) = moneyTransaction {
        validMoney(amount)
        val goal=requireNotNull(budget.goal(id))
        require(finance.account(accountId)!=null)
        if(withdraw && goal.saved<amount) throw FinanceRuleException(FinanceRule.INSUFFICIENT_FUNDS)
        val saved=if(withdraw) Math.subtractExact(goal.saved,amount) else Math.addExact(goal.saved,amount)
        validMoney(saved,true)
        if(!withdraw && finance.balanceSnapshot().first { it.id==accountId }.balanceMinor<amount) throw FinanceRuleException(FinanceRule.INSUFFICIENT_FUNDS)
        finance.insertEntry(CashEntry(accountId=accountId,title=goal.title,amountMinor=if(withdraw) amount else -amount,timestamp=System.currentTimeMillis(),kind="SAVING",goalId=id))
        budget.setSaved(id,saved)
    }

    override suspend fun addAccount(name: String,opening: Long) { validMoney(opening,true);require(name.isNotBlank());moneyTransaction { finance.addAccount(Account(name=name.trim(),openingMinor=opening)) } }

    override suspend fun updateAccount(account: Account) { validMoney(account.openingMinor,true);require(account.name.isNotBlank());moneyTransaction { if(finance.updateAccount(account)==0) throw FinanceRuleException(FinanceRule.NOT_FOUND) } }

    override suspend fun income(id: Long,title: String,amount: Long,date: Long)=moneyTransaction { finance.income(id,title,amount,date) }

    override suspend fun transfer(from: Long,to: Long,amount: Long,date: Long,title: String)=moneyTransaction { finance.transfer(from,to,amount,date,title) }

    override suspend fun editEntry(id: Long,title: String,amount: Long,from: Long,to: Long?,timestamp: Long) {
        moneyTransaction {
            validMoney(amount)
            require(title.isNotBlank() && timestamp in 0..System.currentTimeMillis() && finance.account(from)!=null)
            val entry=finance.entry(id) ?: throw FinanceRuleException(FinanceRule.NOT_FOUND)
            if(entry.kind=="INCOME") {
                require(to==null)
                finance.updateEntry(entry.copy(title=title.trim(),amountMinor=amount,accountId=from,timestamp=timestamp))
            } else {
                require(entry.kind=="TRANSFER" && entry.amountMinor<0 && to!=null && to!=from && finance.account(to)!=null)
                val pair=finance.transferEntries(entry.transferKey)
                require(pair.size==2)
                val credit=pair.single { it.amountMinor>0 }
                finance.updateEntry(entry.copy(title=title.trim(),amountMinor=-amount,accountId=from,timestamp=timestamp))
                finance.updateEntry(credit.copy(title=title.trim(),amountMinor=amount,accountId=to,timestamp=timestamp))
            }
        }
    }

    override suspend fun removeEntry(entry: CashEntry) {
        database.withTransaction {
            val actual=finance.entry(entry.id) ?: throw FinanceRuleException(FinanceRule.NOT_FOUND)
            require(actual.kind in listOf("INCOME","TRANSFER"))
            val changed=if(actual.kind=="INCOME") finance.deleteIncome(actual.id) else finance.deleteTransfer(actual.transferKey)
            if(changed==0) throw FinanceRuleException(FinanceRule.NOT_FOUND)
        }
    }

    override fun backup(context: android.content.Context,output: java.io.OutputStream)=BackupStore.backup(database,context,output)

    override fun restoreBytes(context: android.content.Context,bytes: ByteArray)=BackupStore.restoreBytes(database,context,bytes)
}
