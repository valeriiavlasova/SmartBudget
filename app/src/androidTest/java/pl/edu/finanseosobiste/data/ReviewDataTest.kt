package pl.edu.finanseosobiste.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*

@RunWith(AndroidJUnit4::class)
class ReviewDataTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var repository: BudgetRepository
    @Before fun setup() {
        db=Room.inMemoryDatabaseBuilder(context,AppDatabase::class.java).allowMainThreadQueries().build()
        DemoData.seedEmpty(db.openHelper.writableDatabase)
        repository=BudgetRepository(db)
    }
    @After fun close() { db.close() }
    private fun snapshot(): JSONObject = JSONObject(java.io.ByteArrayOutputStream().also { BackupStore.backup(db,context,it) }.toString("UTF-8"))
    private fun stamp(month: YearMonth)=month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun queriesBoundBothSidesOfSelectedAndCurrentMonths()=runBlocking {
        val month=YearMonth.now();val before=month.minusMonths(1)
        repository.insertExpense(ExpenseEntity(title="Earlier",amount=123,categoryId=1,timestamp=stamp(before)))
        repository.insertExpense(ExpenseEntity(title="Current",amount=456,categoryId=1,timestamp=stamp(month)))
        db.budgetDao().insertExpense(ExpenseEntity(title="Future fixture",amount=999,categoryId=1,timestamp=stamp(month.plusMonths(1))))
        assertEquals(listOf("Earlier"),repository.exportExpenses(stamp(before),stamp(month)).map { it.title })
        assertEquals(456L,repository.getTotalSpentThisMonth())
        assertEquals(456L,repository.getAllCategorySummaries().sumOf { it.totalSpent })
    }
    @Test fun zeroRecurringImportIsRejectedWithoutReplacingData()=runBlocking {
        repository.resetData(true)
        val before=snapshot()
        val invalid=JSONObject(before.toString())
        invalid.getJSONArray("recurring_payments").getJSONObject(0).put("amount",0)
        try { BackupStore.restoreBytes(db,context,invalid.toString().toByteArray());fail("Zero payment accepted") } catch(_:IllegalArgumentException) {}
        val after=snapshot()
        for(table in listOf("accounts","expenses","recurring_payments","cash_entries","savings_goals")) assertEquals(before.getJSONArray(table).toString(),after.getJSONArray(table).toString())
    }
    @Test fun excessiveAggregateImportRollsBack() {
        val before=snapshot();val invalid=JSONObject(before.toString());val accounts=JSONArray()
        for(i in 1..24000) accounts.put(JSONObject().put("id",i).put("name","Account $i").put("openingMinor",pl.edu.finanseosobiste.util.Money.MAX_MINOR))
        invalid.put("accounts",accounts)
        try { BackupStore.restoreBytes(db,context,invalid.toString().toByteArray());fail("Unbounded aggregate accepted") } catch(_:IllegalArgumentException) {}
        assertEquals(before.getJSONArray("accounts").toString(),snapshot().getJSONArray("accounts").toString())
    }
    @Test fun editingTransferMovesBothLegsAtomically()=runBlocking {
        repository.addAccount("Other",0)
        repository.transfer(1,2,123,0,"Original")
        val debit=db.financeDao().transferEntries(db.openHelper.readableDatabase.query("SELECT transferKey FROM cash_entries LIMIT 1").use { it.moveToFirst();it.getString(0) }).single { it.amountMinor<0 }
        repository.editEntry(debit.id,"Corrected",456,2,1,1)
        val pair=db.financeDao().transferEntries(debit.transferKey)
        assertEquals(0L,pair.sumOf { it.amountMinor });assertEquals(setOf("Corrected"),pair.map { it.title }.toSet())
        assertEquals(456L,db.financeDao().balanceSnapshot().first { it.id==1L }.balanceMinor)
        assertEquals(-456L,db.financeDao().balanceSnapshot().first { it.id==2L }.balanceMinor)
        try { repository.editEntry(debit.id,"Wrong",999,2,2,1);fail() } catch(_:IllegalArgumentException) {}
        assertEquals(456L,db.financeDao().balanceSnapshot().first { it.id==1L }.balanceMinor)
    }
    @Test fun emptyResetRemovesExamplesAndCreatesZeroBalance()=runBlocking {
        repository.resetData(true);assertTrue(repository.allExpenses().isNotEmpty())
        repository.resetData(false)
        assertTrue(repository.allExpenses().isEmpty());assertEquals(1,db.financeDao().balanceSnapshot().size)
        assertEquals(0L,db.financeDao().balanceSnapshot().single().balanceMinor)
        for(table in listOf("cash_entries","savings_goals","recurring_payments","month_budgets")) db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
        repository.resetData(true)
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cash_entries WHERE kind='SAVING'").use { it.moveToFirst();assertEquals(3,it.getInt(0)) }
    }
    @Test fun allSupportedLegacyVersionsReachCurrentSchemaWithOriginalExpense() {
        for(version in 1..4) {
            val name="review-migrate-$version-${java.util.UUID.randomUUID()}.db"
            val helper=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object:SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(sql:SupportSQLiteDatabase) {
                        sql.execSQL("CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,name TEXT NOT NULL,colorHex TEXT NOT NULL,monthlyLimit REAL NOT NULL)")
                        sql.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,amount REAL NOT NULL,categoryId INTEGER NOT NULL,timestamp INTEGER NOT NULL,note TEXT NOT NULL,FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        sql.execSQL("CREATE INDEX index_expenses_categoryId ON expenses(categoryId)")
                        sql.execSQL("CREATE INDEX index_expenses_timestamp ON expenses(timestamp)")
                        sql.execSQL("CREATE TABLE budget_config(id INTEGER NOT NULL PRIMARY KEY,totalMonthlyLimit REAL NOT NULL,warningThresholdPercent INTEGER NOT NULL)")
                        sql.execSQL("INSERT INTO categories VALUES(7,'Original','#000000',500.01)")
                        sql.execSQL("INSERT INTO expenses VALUES(41,'Keep me',0.10,7,0,'note')")
                        sql.execSQL("INSERT INTO budget_config VALUES(1,3500.99,80)")
                        AppDatabase.MIGRATIONS.filter { it.endVersion<=version }.forEach { it.migrate(sql) }
                    }
                    override fun onUpgrade(sql:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int) {}
                }).build())
            helper.writableDatabase;helper.close()
            val migrated=Room.databaseBuilder(context,AppDatabase::class.java,name).addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
            try {
                migrated.openHelper.readableDatabase.query("SELECT id,amount,categoryId,accountId,note FROM expenses").use {
                    assertTrue(it.moveToFirst());assertEquals(41L,it.getLong(0));assertEquals(10L,it.getLong(1));assertEquals(7L,it.getLong(2));assertEquals(1L,it.getLong(3));assertEquals("note",it.getString(4))
                }
            } finally { migrated.close();context.deleteDatabase(name) }
        }
    }
}
