package pl.edu.finanseosobiste.ui

import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import androidx.lifecycle.*
import java.lang.reflect.Proxy
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.*
import pl.edu.finanseosobiste.util.*

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewRegressionTest {
    private val dispatcher=StandardTestDispatcher()
    @Before fun setup() {
        ArchTaskExecutor.getInstance().setDelegate(object: TaskExecutor() {
            override fun executeOnDiskIO(r: Runnable)=r.run()
            override fun postToMainThread(r: Runnable)=r.run()
            override fun isMainThread()=true
        })
        Dispatchers.setMain(dispatcher)
    }
    @After fun teardown() { Dispatchers.resetMain();ArchTaskExecutor.getInstance().setDelegate(null) }
    private fun repository(action: (String,Array<out Any?>)->Any?): FinanceRepository=Proxy.newProxyInstance(
        FinanceRepository::class.java.classLoader,arrayOf(FinanceRepository::class.java)
    ) { _,method,args ->
        if(LiveData::class.java.isAssignableFrom(method.returnType)) MutableLiveData<Any>(emptyList<Any>()) else action(method.name,args ?: emptyArray())
    } as FinanceRepository
    private fun row(month: YearMonth,title: String,amount: Long=123L)=ExpenseWithCategory(1,title,amount,1,month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),"","Food","#000000")

    @Test fun exportQueriesSelectedMonthWithoutDashboardAndKeepsFilters()=runTest(dispatcher) {
        val selected=YearMonth.of(2026,11)
        var requestedStart=0L;var requestedEnd=0L
        val model=BudgetViewModel(repository { name,args ->
            check(name=="exportExpenses");requestedStart=args[0] as Long;requestedEnd=args[1] as Long
            listOf(row(selected,"Coffee"),row(selected,"Other",500))
        },dispatcher)
        model.selectedMonth.value=selected
        model.search="coffee";model.maximum=200
        val snapshot=model.exportSnapshot { it }
        assertEquals(selected,snapshot.first)
        assertEquals(listOf("Coffee"),snapshot.second.map { it.title })
        assertEquals(selected.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),requestedStart)
        assertEquals(selected.plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),requestedEnd)
        model.selectedMonth.value=selected.plusMonths(1);model.search=""
        assertEquals(selected,snapshot.first);assertEquals(1,snapshot.second.size)
    }
    @Test fun declinedRecurringPaymentDoesNotReportSavedSuccess()=runTest(dispatcher) {
        val model=BudgetViewModel(repository { name,_ -> check(name=="pay");false },dispatcher)
        val result=model.pay(RecurringPayment(1,"Bill",100,1,"2026-01-01",1,1))
        advanceUntilIdle()
        assertFalse(result.await());assertEquals(R.string.operation_already_done,model.plannerMessage.value)
    }
    @Test fun missingExpenseCannotReportSuccessfulEditOrDeletion()=runTest(dispatcher) {
        val model=BudgetViewModel(repository { _,_ -> 0 },dispatcher)
        assertFalse(model.editExpense(ExpenseEntity(99,"Missing",100,1)).await())
        assertEquals(R.string.record_not_found,model.plannerMessage.value)
        assertFalse(model.deleteExpense(99).await())
        assertEquals(R.string.record_not_found,model.plannerMessage.value)
    }
    @Test fun validIndividualAmountsHaveDisplayableCombinedTotal() {
        val first=Money.parse("600000000000");val second=Money.parse("600000000000")
        val result=BudgetLimitCalculator.evaluateLimit(first+second,Money.MAX_MINOR)
        assertEquals(first+second,result.spent);assertEquals(LimitStatus.EXCEEDED,result.status)
    }
    @Test fun calendarRolloverUpdatesCurrentPeriodButPreservesExplicitHistory()=runTest(dispatcher) {
        val model=BudgetViewModel(repository { _,_ -> error("unexpected") },dispatcher)
        model.refreshDate(LocalDate.of(2026,1,31));model.selectedMonth.value=YearMonth.of(2026,1)
        model.refreshDate(LocalDate.of(2026,2,1))
        assertEquals(YearMonth.of(2026,2),model.selectedMonth.value)
        model.selectedMonth.value=YearMonth.of(2025,9)
        model.refreshDate(LocalDate.of(2026,3,1))
        assertEquals(YearMonth.of(2025,9),model.selectedMonth.value)
    }
    @Test fun activeCurrentMonthQueryIsRecreatedWithBothBoundsAfterRollover() {
        val periods=mutableListOf<Pair<Long,Long>>()
        val repo=Proxy.newProxyInstance(FinanceRepository::class.java.classLoader,arrayOf(FinanceRepository::class.java)) { _,method,args ->
            if(method.name=="expensesInMonth") periods.add((args[0] as Long) to (args[1] as Long))
            MutableLiveData<Any>(emptyList<Any>())
        } as FinanceRepository
        val model=BudgetViewModel(repo,dispatcher)
        val observer=Observer<List<ExpenseWithCategory>> { }
        model.currentMonthExpenses.observeForever(observer)
        try {
            model.refreshDate(LocalDate.of(2026,1,31))
            model.refreshDate(LocalDate.of(2026,2,1))
            val zone=ZoneId.systemDefault()
            assertEquals(LocalDate.of(2026,2,1).atStartOfDay(zone).toInstant().toEpochMilli() to LocalDate.of(2026,3,1).atStartOfDay(zone).toInstant().toEpochMilli(),periods.last())
        } finally { model.currentMonthExpenses.removeObserver(observer) }
    }
    @Test fun savedPeriodAndFiltersSurviveNewViewModel() {
        val state=SavedStateHandle()
        val repo=repository { _,_ -> error("unexpected") }
        BudgetViewModel(repo,dispatcher,state).apply { selectedMonth.value=YearMonth.of(2024,2);search="Food";categoryFilter=8;minimum=20;maximum=300;showAllRows=true }
        val restored=BudgetViewModel(repo,dispatcher,SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) }))
        assertEquals(YearMonth.of(2024,2),restored.selectedMonth.value);assertEquals("Food",restored.search)
        assertEquals(8L,restored.categoryFilter);assertEquals(20L,restored.minimum);assertEquals(300L,restored.maximum);assertTrue(restored.showAllRows)
    }
}
