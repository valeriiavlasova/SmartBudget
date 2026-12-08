package pl.edu.finanseosobiste.data
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
@RunWith(AndroidJUnit4::class)
class FinanceTest {
 private lateinit var db:AppDatabase
 @Before fun setup() { db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),AppDatabase::class.java).allowMainThreadQueries().build() }
 @After fun close() { db.close() }
 @Test fun transferIsAtomicAndNotAnExpense()=runBlocking {
  val dao=db.financeDao();val a=dao.addAccount(Account(name="Cash"));val b=dao.addAccount(Account(name="Card"))
  dao.income(a,"Salary",10000,0);dao.transfer(a,b,2500,0,"Move")
  db.openHelper.readableDatabase.query("SELECT SUM(amountMinor) FROM cash_entries").use { it.moveToFirst();assertEquals(10000L,it.getLong(0)) }
  assertEquals(0L,db.budgetDao().getTotalSpentSince(0))
  try { dao.transfer(a,999,100,0,"Invalid");fail() } catch(_:IllegalArgumentException) {}
  db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cash_entries").use { it.moveToFirst();assertEquals(3,it.getInt(0)) }
 }
 @Test fun migrationAddsAccountsAndPreservesExpenses() {
  // Run the migration against a minimal legacy v3 expense table in an isolated SQLite file.
  val context=ApplicationProvider.getApplicationContext<android.content.Context>()
  val file=java.io.File(context.cacheDir,"migration-"+java.util.UUID.randomUUID()+".db")
  val helper=androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context).name(file.absolutePath).callback(object:androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
   override fun onCreate(d:androidx.sqlite.db.SupportSQLiteDatabase) { d.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY, amount REAL)");d.execSQL("INSERT INTO expenses VALUES(7,12.34)") }
   override fun onUpgrade(d:androidx.sqlite.db.SupportSQLiteDatabase,a:Int,b:Int) {}
  }).build())
  try {
   val old=helper.writableDatabase;FinanceMigration.FROM_3.migrate(old)
   old.query("SELECT id,amount,accountId FROM expenses").use { it.moveToFirst();assertEquals(7,it.getInt(0));assertEquals(12.34,it.getDouble(1),0.0);assertEquals(1,it.getInt(2)) }
   old.query("SELECT openingMinor FROM accounts WHERE id=1").use { assertTrue(it.moveToFirst());assertEquals(0L,it.getLong(0)) }
  } finally { helper.close();file.delete() }
 }
 @Test fun backupRestoresAccountsAndRejectsBrokenTransfer() {
  val context=ApplicationProvider.getApplicationContext<android.content.Context>()
  val bytes=java.io.ByteArrayOutputStream().also { pl.edu.finanseosobiste.util.DataFiles.backup(context,it) }.toByteArray()
  pl.edu.finanseosobiste.util.DataFiles.restoreBytes(context,bytes)
  val bad=org.json.JSONObject(String(bytes,Charsets.UTF_8))
  bad.put("cash_entries",org.json.JSONArray().put(org.json.JSONObject().put("id",999).put("accountId",1).put("title","Bad").put("amountMinor",100).put("timestamp",0).put("kind","TRANSFER").put("transferKey","broken")))
  val before=java.io.ByteArrayOutputStream().also { pl.edu.finanseosobiste.util.DataFiles.backup(context,it) }.toByteArray()
  try { pl.edu.finanseosobiste.util.DataFiles.restoreBytes(context,bad.toString().toByteArray());fail() } catch(_:IllegalArgumentException) {}
  val after=java.io.ByteArrayOutputStream().also { pl.edu.finanseosobiste.util.DataFiles.backup(context,it) }.toByteArray()
  assertEquals(org.json.JSONObject(String(before)).getJSONArray("expenses").toString(),org.json.JSONObject(String(after)).getJSONArray("expenses").toString())
 }

 @Test fun balancesUseExactCentsAndExpenseEditsAndDeletes()=runBlocking {
  val f=db.financeDao();val a=f.addAccount(Account(name="Cash",openingMinor=10000));val b=f.addAccount(Account(name="Card"))
  val c=db.budgetDao().insertCategory(CategoryEntity(name="Food",colorHex="#000000",monthlyLimit=10000L))
  f.income(a,"Salary",50000,0);f.transfer(a,b,20000,0,"Move")
  val expense=ExpenseEntity(title="Coffee",amount=10L,categoryId=c,accountId=b)
  val id=db.budgetDao().insertExpense(expense)
  db.budgetDao().insertExpense(expense.copy(amount=20L))
  var values=f.balanceSnapshot().associateBy { it.id }
  assertEquals(40000L,values.getValue(a).balanceMinor);assertEquals(19970L,values.getValue(b).balanceMinor)
  db.budgetDao().updateExpense(expense.copy(id=id,amount=100L,accountId=a))
  values=f.balanceSnapshot().associateBy { it.id }
  assertEquals(39900L,values.getValue(a).balanceMinor);assertEquals(19980L,values.getValue(b).balanceMinor)
  db.budgetDao().deleteExpenseById(id)
  assertEquals(40000L,f.balanceSnapshot().first { it.id==a }.balanceMinor)
 }
 @Test fun failingSecondTransferInsertRollsBackFirstLeg()=runBlocking {
  val f=db.financeDao();val a=f.addAccount(Account(name="Cash"));val b=f.addAccount(Account(name="Card"))
  db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_transfer BEFORE INSERT ON cash_entries WHEN NEW.amountMinor > 0 AND NEW.kind='TRANSFER' BEGIN SELECT RAISE(ABORT,'test failure'); END")
  try { f.transfer(a,b,100,0,"Move");fail() } catch(_:android.database.sqlite.SQLiteException) {}
  db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cash_entries").use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
 }

 @Test fun legacyBackupImportsIntoMainAccount() {
  val ctx=ApplicationProvider.getApplicationContext<android.content.Context>()
  val original=java.io.ByteArrayOutputStream().also { pl.edu.finanseosobiste.util.DataFiles.backup(ctx,it) }.toByteArray()
  try {
   val root=org.json.JSONObject(String(original,Charsets.UTF_8)).put("version",1)
   root.remove("accounts");root.remove("cash_entries")
   for((table,fields) in MoneyMigration.moneyColumns) {
    val values=root.getJSONArray(table)
    for(i in 0 until values.length()) for(field in fields) values.getJSONObject(i).put(field,java.math.BigDecimal.valueOf(values.getJSONObject(i).getLong(field),2))
   }
   val recurring=root.getJSONArray("recurring_payments")
   for(i in 0 until recurring.length()) recurring.getJSONObject(i).remove("accountId")
   val rows=root.getJSONArray("expenses")
   for(i in 0 until rows.length()) rows.getJSONObject(i).remove("accountId")
   pl.edu.finanseosobiste.util.DataFiles.restoreBytes(ctx,root.toString().toByteArray())
   val result=org.json.JSONObject(java.io.ByteArrayOutputStream().also { pl.edu.finanseosobiste.util.DataFiles.backup(ctx,it) }.toString("UTF-8"))
   assertEquals(1,result.getJSONArray("accounts").length());assertEquals(0,result.getJSONArray("cash_entries").length())
   val expenses=result.getJSONArray("expenses")
   assertEquals(rows.length(),expenses.length())
   for(i in 0 until expenses.length()) assertEquals(1L,expenses.getJSONObject(i).getLong("accountId"))
  } finally { pl.edu.finanseosobiste.util.DataFiles.restoreBytes(ctx,original) }
 }

 @Test fun firstOpenCreatesEmptyBudgetBeforeReturning() {
  val seeded=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),AppDatabase::class.java)
   .allowMainThreadQueries().addCallback(AppDatabase.PrepopulateCallback()).build()
  try {
   val sql=seeded.openHelper.readableDatabase
   for((table,count) in listOf("accounts" to 1,"categories" to 6,"budget_config" to 1,"savings_goals" to 0,"recurring_payments" to 0,"month_budgets" to 0)) {
    sql.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst();assertEquals(count,it.getInt(0)) }
   }
   sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
   sql.query("SELECT COUNT(DISTINCT strftime('%Y-%m',timestamp/1000,'unixepoch','localtime')) FROM expenses").use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
   sql.query("SELECT COUNT(*) FROM expenses WHERE timestamp>?",arrayOf(System.currentTimeMillis())).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
   sql.query("SELECT transferKey FROM cash_entries WHERE kind='TRANSFER' GROUP BY transferKey HAVING COUNT(*)!=2 OR SUM(amountMinor)!=0").use { assertFalse(it.moveToFirst()) }
  } finally { seeded.close() }
 }
 @Test fun savingsCannotOverflowLimit()=runBlocking {
  db.budgetDao().addGoal(SavingsGoal(id=1,title="Limit",target=10000L,saved=100000000000000L-1))
  assertEquals(0,db.budgetDao().contribute(1,2))
  assertEquals(1,db.budgetDao().contribute(1,1))
 }
 @Test fun invalidTransferTitleAndDateLeaveNoEntries()=runBlocking {
  val f=db.financeDao();val a=f.addAccount(Account(name="A"));val b=f.addAccount(Account(name="B"))
  try { f.transfer(a,b,100,0," ");fail() } catch(_:IllegalArgumentException) {}
  try { f.income(a,"Salary",100,-1);fail() } catch(_:IllegalArgumentException) {}
  db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cash_entries").use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
 }
}
