package pl.edu.finanseosobiste.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoneyRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    @Before fun setup()=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),AppDatabase::class.java).build()
        repo=BudgetRepository(db)
        db.budgetDao().insertCategory(CategoryEntity(1,"Food","#008800",10000))
        db.financeDao().addAccount(Account(1,"One",10000))
        db.financeDao().addAccount(Account(2,"Two",5000))
        Unit
    }
    @After fun close()=db.close()
    @Test fun savingsDepositAndWithdrawalMoveExactMoneyAtomically()=runBlocking {
        repo.addGoal(SavingsGoal(1,"Trip",20000))
        repo.contribute(1,1234,2,false)
        assertEquals(3766L,db.financeDao().balanceSnapshot().first { it.id==2L }.balanceMinor)
        assertEquals(1234L,db.budgetDao().goal(1)!!.saved)
        assertEquals(0L,repo.getTotalSpentThisMonth())
        repo.contribute(1,234,1,true)
        assertEquals(10234L,db.financeDao().balanceSnapshot().first { it.id==1L }.balanceMinor)
        assertEquals(1000L,db.budgetDao().goal(1)!!.saved)
        try { repo.deleteGoal(1);fail() } catch(_:FinanceRuleException) {}
    }
    @Test fun insufficientFundsAndFailedInsertDoNotChangeGoalOrAccount()=runBlocking {
        repo.addGoal(SavingsGoal(1,"Trip",20000))
        try { repo.contribute(1,10001,1,false);fail() } catch(_:FinanceRuleException) {}
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_saving BEFORE INSERT ON cash_entries WHEN NEW.kind='SAVING' BEGIN SELECT RAISE(ABORT,'test failure'); END")
        try { repo.contribute(1,100,1,false);fail() } catch(_:android.database.sqlite.SQLiteException) {}
        assertEquals(0L,db.budgetDao().goal(1)!!.saved)
        assertEquals(10000L,db.financeDao().balanceSnapshot().first { it.id==1L }.balanceMinor)
    }
    @Test fun recurringPaymentUsesSelectedAccountOnlyOnce()=runBlocking {
        val date=java.time.LocalDate.now()
        repo.addRecurring(RecurringPayment(1,"Subscription",1020,1,date.toString(),1,date.dayOfMonth,2))
        val payment=RecurringPayment(1,"Subscription",1020,1,date.toString(),1,date.dayOfMonth,2)
        assertTrue(repo.pay(payment));assertFalse(repo.pay(payment))
        val balances=db.financeDao().balanceSnapshot().associateBy { it.id }
        assertEquals(10000L,balances.getValue(1).balanceMinor)
        assertEquals(3980L,balances.getValue(2).balanceMinor)
        assertEquals(1020L,repo.getTotalSpentThisMonth())
    }
    @Test fun decimalLookingValuesNeverEnterRealColumns()=runBlocking {
        repo.insertExpense(ExpenseEntity(title="One",amount=10,categoryId=1))
        repo.insertExpense(ExpenseEntity(title="Two",amount=20,categoryId=1))
        assertEquals(30L,repo.getTotalSpentThisMonth())
        for((table,fields) in MoneyMigration.moneyColumns) for(field in fields) {
            db.openHelper.readableDatabase.query("SELECT 1 FROM $table WHERE typeof($field)!='integer'").use { assertFalse(it.moveToFirst()) }
        }
    }
}
