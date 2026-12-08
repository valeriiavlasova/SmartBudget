package pl.edu.finanseosobiste.ui

import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.FinanceRepository
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelRepositoryTest {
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
    private fun repository(action: (String,Array<out Any?>)->Any?): FinanceRepository = Proxy.newProxyInstance(
        FinanceRepository::class.java.classLoader,arrayOf(FinanceRepository::class.java)
    ) { _,method,args ->
        if(LiveData::class.java.isAssignableFrom(method.returnType)) MutableLiveData<Any>(emptyList<Any>())
        else action(method.name,args ?: emptyArray())
    } as FinanceRepository

    @Test fun incomeReachesOnlyInjectedRepositoryWithExactCents()=runTest(dispatcher) {
        var received: Long?=null
        val repo=repository { name,args -> check(name=="income");received=args[2] as Long;Unit }
        val model=FinanceViewModel(repo,dispatcher)
        model.income(1,"Salary",1020,0)
        advanceUntilIdle()
        assertEquals(1020L,received)
        assertEquals(R.string.saved_success,model.message.value)
    }
    @Test fun repositoryFailureIsReportedWithoutOpeningDatabase()=runTest(dispatcher) {
        val model=FinanceViewModel(repository { _,_ -> throw IllegalStateException("database unavailable") },dispatcher)
        model.income(1,"Salary",1020,0)
        advanceUntilIdle()
        assertEquals(R.string.save_error,model.message.value)
    }
    @Test fun deleteCallbackRunsOnlyWhenAnExpenseWasActuallyRemoved()=runTest(dispatcher) {
        var deleted=0
        val model=BudgetViewModel(repository { name,_ -> check(name=="deleteExpenseById");deleted },dispatcher)
        var callbacks=0
        val row=pl.edu.finanseosobiste.data.ExpenseWithCategory(1,"Coffee",123,1,0,"","Food","#000000")
        model.deleteWithUndo(row) { callbacks++ };advanceUntilIdle()
        assertEquals(0,callbacks)
        deleted=1
        model.deleteWithUndo(row) { callbacks++ };advanceUntilIdle()
        assertEquals(1,callbacks)
    }
}
