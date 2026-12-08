package pl.edu.finanseosobiste.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pl.edu.finanseosobiste.util.Money

object MoneyMigration {
    val moneyColumns = mapOf(
        "categories" to setOf("monthlyLimit"), "expenses" to setOf("amount"),
        "budget_config" to setOf("totalMonthlyLimit"), "month_budgets" to setOf("amount"),
        "recurring_payments" to setOf("amount"), "savings_goals" to setOf("target","saved")
    )
    val FROM_4 = object : Migration(4,5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            fun copy(table: String,createSql: String) {
                db.execSQL(createSql)
                db.query("SELECT * FROM $table").use { cursor ->
                    val columns=cursor.columnNames
                    while(cursor.moveToNext()) {
                        val values=columns.mapIndexed { index,column ->
                            when {
                                column in moneyColumns.getValue(table) -> Money.fromLegacyMajor(cursor.getString(index))
                                cursor.getType(index)==android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                                else -> cursor.getString(index)
                            }
                        }.toTypedArray()
                        db.execSQL("INSERT INTO ${table}_new (${columns.joinToString(",")}) VALUES (${columns.joinToString(",") { "?" }})",values)
                    }
                }
            }
            copy("categories","CREATE TABLE categories_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,name TEXT NOT NULL,colorHex TEXT NOT NULL,monthlyLimit INTEGER NOT NULL)")
            copy("expenses","CREATE TABLE expenses_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,amount INTEGER NOT NULL,categoryId INTEGER NOT NULL,timestamp INTEGER NOT NULL,note TEXT NOT NULL,accountId INTEGER NOT NULL DEFAULT 1)")
            db.execSQL("DROP TABLE expenses")
            db.execSQL("DROP TABLE categories")
            db.execSQL("ALTER TABLE categories_new RENAME TO categories")
            db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,title TEXT NOT NULL,amount INTEGER NOT NULL,categoryId INTEGER NOT NULL,timestamp INTEGER NOT NULL,note TEXT NOT NULL,accountId INTEGER NOT NULL DEFAULT 1,FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("INSERT INTO expenses SELECT * FROM expenses_new")
            db.execSQL("DROP TABLE expenses_new")
            db.execSQL("CREATE INDEX index_expenses_categoryId ON expenses(categoryId)")
            db.execSQL("CREATE INDEX index_expenses_timestamp ON expenses(timestamp)")
            for(table in listOf("budget_config","month_budgets","recurring_payments","savings_goals")) {
                val original=db.query("SELECT sql FROM sqlite_master WHERE type='table' AND name=?",arrayOf(table)).use { it.moveToFirst();it.getString(0) }
                val create=original.replace(Regex("(?i)CREATE TABLE(?: IF NOT EXISTS)? [`\"]?"+table+"[`\"]?"),"CREATE TABLE ${table}_new").replace(Regex("(?i)\\bREAL\\b"),"INTEGER")
                copy(table,create)
                db.execSQL("DROP TABLE $table")
                db.execSQL("ALTER TABLE ${table}_new RENAME TO $table")
            }
            db.execSQL("ALTER TABLE recurring_payments ADD COLUMN accountId INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE cash_entries ADD COLUMN goalId INTEGER NOT NULL DEFAULT 0")
            db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
        }
    }
}
