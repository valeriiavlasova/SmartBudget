package pl.edu.finanseosobiste.ui

import androidx.lifecycle.*
import kotlinx.coroutines.*
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.*
import java.time.YearMonth
import java.time.ZoneId
import java.time.LocalDate

class BudgetViewModel(private val repository: FinanceRepository,private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO, private val state: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    val drafts=FormDrafts(state)
    val selectedMonth=object : MutableLiveData<YearMonth>(YearMonth.parse(state["selected_month"] ?: YearMonth.now().toString())) {
        override fun setValue(value: YearMonth?) { if(value!=null) { state["selected_month"]=value.toString();super.setValue(value) } }
    }
    val currentDay=MutableLiveData(LocalDate.now())
    private val currentMonth=currentDay.map { YearMonth.from(it) }.distinctUntilChanged()
    var search: String get()=state["search"] ?: ""; set(value) { state["search"]=value }
    var categoryFilter: Long? get()=state["category_filter"]; set(value) { state["category_filter"]=value }
    var minimum: Long get()=state["minimum"] ?: 0L; set(value) { state["minimum"]=value }
    var maximum: Long get()=state["maximum"] ?: Long.MAX_VALUE; set(value) { state["maximum"]=value }
    var showAllRows: Boolean get()=state["show_all"] ?: false; set(value) { state["show_all"]=value }
    var pendingExport: String? get()=state["export_path"]; set(value) { state["export_path"]=value }
    var pendingExportType: String? get()=state["export_type"]; set(value) { state["export_type"]=value }
    var pendingExportMonth: String? get()=state["export_month"]; set(value) { state["export_month"]=value }
    var pendingExportCount: Int get()=state["export_count"] ?: 0; set(value) { state["export_count"]=value }
    fun resetPresentation() {
        selectedMonth.value=YearMonth.now();search="";categoryFilter=null;minimum=0L;maximum=Long.MAX_VALUE;showAllRows=false;drafts.clear()
    }
    fun refreshDate(today: LocalDate=LocalDate.now()) {
        val previous=YearMonth.from(currentDay.value ?: today)
        currentDay.value=today
        if(selectedMonth.value==previous && previous!=YearMonth.from(today)) selectedMonth.value=YearMonth.from(today)
    }
    fun filter(rows: List<ExpenseWithCategory>,categoryLabel: (String)->String): List<ExpenseWithCategory> =
        filterRows(rows,search,categoryFilter,minimum,maximum,categoryLabel)
    suspend fun exportSnapshot(categoryLabel: (String)->String): Pair<YearMonth,List<ExpenseWithCategory>> {
        val month=selectedMonth.value ?: YearMonth.now()
        val query=search;val category=categoryFilter;val low=minimum;val high=maximum
        val zone=ZoneId.systemDefault()
        val rows=withContext(ioDispatcher) { repository.exportExpenses(month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()) }
        return month to filterRows(rows,query,category,low,high,categoryLabel).toList()
    }
    private fun filterRows(rows: List<ExpenseWithCategory>,query: String,category: Long?,low: Long,high: Long,label: (String)->String)=rows.filter {
        (category==null || it.categoryId==category) && it.amount in low..high &&
            (query.isBlank() || listOf(it.title,it.note,label(it.categoryName)).any { text -> text.contains(query,ignoreCase=true) })
    }
    private fun bounds(month: YearMonth): Pair<Long,Long> {
        val zone=ZoneId.systemDefault()
        return month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val effectiveBudget=selectedMonth.switchMap { repository.monthBudgetLive(it.toString()) }
    val history=selectedMonth.switchMap { month -> repository.expensesInMonth(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),month.plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    val chartExpenses=selectedMonth.switchMap { month -> repository.chartExpenses(month.minusMonths(5).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),month.plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()).map { month to it } }
    val allCategories=repository.allCategories
    val currentMonthExpenses=currentMonth.switchMap { month -> bounds(month).let { (start,end) -> repository.expensesInMonth(start,end) } }
    val categorySummaries=currentMonth.switchMap { month -> bounds(month).let { (start,end) -> repository.summariesInMonth(start,end) } }
    val budgetConfig=repository.budgetConfig
    val recurringPayments=repository.recurringPayments
    val savingsGoals=repository.savingsGoals
    val accounts=repository.accounts
    val plannerMessage=MutableLiveData<Int?>()
    val busy=MutableLiveData(false)
    private fun action(block: suspend ()->Unit): Deferred<Boolean> = viewModelScope.async {
        if(busy.value==true) return@async false
        busy.value=true
        try { withContext(ioDispatcher) { block() };plannerMessage.value=R.string.saved_success;drafts.clear();true }
        catch(e:CancellationException) { throw e }
        catch(e:FinanceRuleException) { plannerMessage.value=ruleMessage(e.rule);false }
        catch(_:Exception) { plannerMessage.value=R.string.save_error;false }
        finally { busy.value=false }
    }
    private fun ruleMessage(rule: FinanceRule)=when(rule) {
        FinanceRule.INSUFFICIENT_FUNDS -> R.string.insufficient_funds
        FinanceRule.GOAL_NOT_EMPTY -> R.string.goal_not_empty
        FinanceRule.ALREADY_DONE -> R.string.operation_already_done
        FinanceRule.NOT_FOUND -> R.string.record_not_found
    }
    fun setFutureBudget(amount: Long)=action { repository.saveMonthBudget(MonthBudget(YearMonth.now().plusMonths(1).toString(),amount)) }
    fun addRecurring(payment: RecurringPayment)=action { repository.addRecurring(payment) }
    fun removeRecurring(id: Long)=action { repository.deleteRecurring(id) }
    fun pay(payment: RecurringPayment)=action { if(!repository.pay(payment)) throw FinanceRuleException(FinanceRule.ALREADY_DONE) }
    fun addGoal(goal: SavingsGoal)=action { repository.addGoal(goal) }
    fun removeGoal(id: Long)=action { repository.deleteGoal(id) }
    fun contribute(id: Long,amount: Long,accountId: Long,withdraw: Boolean=false)=action { repository.contribute(id,amount,accountId,withdraw) }
    fun addExpense(title: String,amount: Long,categoryId: Long,note: String,timestamp: Long=System.currentTimeMillis(),accountId: Long=1)=action { repository.insertExpense(ExpenseEntity(title=title.trim(),amount=amount,categoryId=categoryId,note=note.trim(),timestamp=timestamp,accountId=accountId)) }
    fun editExpense(expense: ExpenseEntity)=action { if(repository.updateExpense(expense)==0) throw FinanceRuleException(FinanceRule.NOT_FOUND) }
    fun deleteExpense(id: Long)=action { if(repository.deleteExpenseById(id)==0) throw FinanceRuleException(FinanceRule.NOT_FOUND) }
    fun restoreExpense(e: ExpenseWithCategory)=action { repository.insertExpense(ExpenseEntity(e.id,e.title,e.amount,e.categoryId,e.timestamp,e.note,e.accountId)) }
    fun deleteWithUndo(e: ExpenseWithCategory,onDeleted: ()->Unit)=viewModelScope.launch {
        try { if(withContext(ioDispatcher) { repository.deleteExpenseById(e.id) }>0) onDeleted() }
        catch(ex:CancellationException) { throw ex }
        catch(e:FinanceRuleException) { plannerMessage.value=ruleMessage(e.rule) }
        catch(_:Exception) { plannerMessage.value=R.string.save_error }
    }
    fun updateCategoryLimit(id: Long,amount: Long)=action { val category=repository.getCategoryById(id) ?: throw FinanceRuleException(FinanceRule.NOT_FOUND);repository.updateCategory(category.copy(monthlyLimit=amount)) }
    fun addCategory(name: String,monthlyLimit: Long,colorHex: String)=action { repository.insertCategory(CategoryEntity(name=name.trim(),colorHex=colorHex,monthlyLimit=monthlyLimit)) }
    fun updateGlobalMonthlyLimit(amount: Long)=action { repository.updateTotalMonthlyLimit(amount) }
}
