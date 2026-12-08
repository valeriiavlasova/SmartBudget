package pl.edu.finanseosobiste.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import pl.edu.finanseosobiste.util.DataFiles
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class MoneyMigrationTest {
    @Test fun versionFourMigratesEveryMoneyColumnAndPreservesLinksAndBalances() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="money-v4-${java.util.UUID.randomUUID()}.db"
        val helper=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object: SupportSQLiteOpenHelper.Callback(4) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val sql=listOf(
                        "CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,name TEXT NOT NULL,colorHex TEXT NOT NULL,monthlyLimit REAL NOT NULL)",
                        "CREATE TABLE accounts(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,name TEXT NOT NULL,openingMinor INTEGER NOT NULL)",
                        "CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,amount REAL NOT NULL,categoryId INTEGER NOT NULL,timestamp INTEGER NOT NULL,note TEXT NOT NULL,accountId INTEGER NOT NULL DEFAULT 1,FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                        "CREATE INDEX index_expenses_categoryId ON expenses(categoryId)",
                        "CREATE INDEX index_expenses_timestamp ON expenses(timestamp)",
                        "CREATE TABLE cash_entries(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,accountId INTEGER NOT NULL,title TEXT NOT NULL,amountMinor INTEGER NOT NULL,timestamp INTEGER NOT NULL,kind TEXT NOT NULL,transferKey TEXT NOT NULL,FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT)",
                        "CREATE INDEX index_cash_entries_accountId ON cash_entries(accountId)",
                        "CREATE TABLE budget_config(id INTEGER NOT NULL PRIMARY KEY,totalMonthlyLimit REAL NOT NULL,warningThresholdPercent INTEGER NOT NULL)",
                        "CREATE TABLE month_budgets(month TEXT NOT NULL PRIMARY KEY,amount REAL NOT NULL)",
                        "CREATE TABLE savings_goals(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,target REAL NOT NULL,saved REAL NOT NULL)",
                        "CREATE TABLE recurring_payments(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,amount REAL NOT NULL,categoryId INTEGER NOT NULL,nextDate TEXT NOT NULL,frequency INTEGER NOT NULL,anchorDay INTEGER NOT NULL)"
                    )
                    sql.forEach(db::execSQL)
                    db.execSQL("INSERT INTO categories VALUES(7,'Food','#000000',100.01)")
                    db.execSQL("INSERT INTO accounts VALUES(1,'Main account',10000)")
                    db.execSQL("INSERT INTO expenses VALUES(41,'One',0.1,7,0,'keep',1),(42,'Two',0.2,7,0,'keep',1)")
                    db.execSQL("INSERT INTO cash_entries VALUES(1,1,'Income',20000,0,'INCOME','')")
                    db.execSQL("INSERT INTO budget_config VALUES(1,3500.99,80)")
                    db.execSQL("INSERT INTO month_budgets VALUES('2026-11',4200.01)")
                    db.execSQL("INSERT INTO savings_goals VALUES(1,'Opening reserve',1000.0,12.34)")
                    db.execSQL("INSERT INTO recurring_payments VALUES(1,'Bill',10.20,7,'2026-11-01',1,1)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase,oldVersion: Int,newVersion: Int) {}
            }).build())
        helper.writableDatabase;helper.close()
        val migrated=Room.databaseBuilder(context,AppDatabase::class.java,name).addMigrations(MoneyMigration.FROM_4).allowMainThreadQueries().build()
        try {
            val db=migrated.openHelper.readableDatabase
            db.query("SELECT SUM(amount),MIN(id),MAX(id) FROM expenses").use { it.moveToFirst();assertEquals(30L,it.getLong(0));assertEquals(41L,it.getLong(1));assertEquals(42L,it.getLong(2)) }
            for((table,fields) in MoneyMigration.moneyColumns) for(field in fields) db.query("SELECT typeof($field) FROM $table").use { while(it.moveToNext()) assertEquals("integer",it.getString(0)) }
            db.query("SELECT amount,accountId FROM recurring_payments").use { it.moveToFirst();assertEquals(1020L,it.getLong(0));assertEquals(1L,it.getLong(1)) }
            db.query("SELECT saved FROM savings_goals").use { it.moveToFirst();assertEquals(1234L,it.getLong(0)) }
            db.query("SELECT openingMinor+(SELECT SUM(amountMinor) FROM cash_entries)-(SELECT SUM(amount) FROM expenses) FROM accounts").use { it.moveToFirst();assertEquals(29970L,it.getLong(0)) }
            db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        } finally { migrated.close();context.deleteDatabase(name) }
    }

    @Test fun legacyJsonImportsAsCentsAndV3RoundTripsWithoutScalingAgain() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val original=java.io.ByteArrayOutputStream().also { DataFiles.backup(context,it) }.toByteArray()
        try {
            val bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("legacy-v2.json").use { it.readBytes() }
            DataFiles.restoreBytes(context,bytes)
            fun snapshot()=java.io.ByteArrayOutputStream().also { DataFiles.backup(context,it) }.toByteArray()
            val first=snapshot()
            val json=JSONObject(String(first,Charsets.UTF_8))
            assertEquals(3,json.getInt("version"));assertEquals("minor",json.getString("moneyUnit"))
            val old=JSONObject(String(bytes,Charsets.UTF_8)).getJSONArray("expenses")
            val current=json.getJSONArray("expenses")
            assertEquals(old.length(),current.length())
            for(i in 0 until old.length()) assertEquals(pl.edu.finanseosobiste.util.Money.fromLegacyMajor(old.getJSONObject(i).get("amount").toString()),current.getJSONObject(i).getLong("amount"))
            DataFiles.restoreBytes(context,first)
            val second=JSONObject(String(snapshot(),Charsets.UTF_8))
            assertEquals(json.getJSONArray("expenses").toString(),second.getJSONArray("expenses").toString())
            val invalid=JSONObject(String(first,Charsets.UTF_8))
            invalid.getJSONArray("expenses").getJSONObject(0).put("amount",1.5)
            try { DataFiles.restoreBytes(context,invalid.toString().toByteArray());fail() } catch(_:ArithmeticException) {} catch(_:IllegalArgumentException) {}
            assertEquals(second.getJSONArray("expenses").toString(),JSONObject(String(snapshot(),Charsets.UTF_8)).getJSONArray("expenses").toString())
        } finally { DataFiles.restoreBytes(context,original) }
    }
}
