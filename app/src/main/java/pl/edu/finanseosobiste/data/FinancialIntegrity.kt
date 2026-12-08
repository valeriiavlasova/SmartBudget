package pl.edu.finanseosobiste.data

import androidx.sqlite.db.SupportSQLiteDatabase

/** Keep every supported aggregate and intermediate account calculation inside Long. */
internal object FinancialIntegrity {
    private const val MAX_AGGREGATE=Long.MAX_VALUE / 64
    fun validate(db: SupportSQLiteDatabase) {
        var total=0L
        val columns=MoneyMigration.moneyColumns + mapOf("accounts" to setOf("openingMinor"),"cash_entries" to setOf("amountMinor"))
        for((table,fields) in columns) {
            db.query("SELECT ${fields.joinToString(",")} FROM $table").use { rows ->
                require(rows.count<=100000)
                while(rows.moveToNext()) for(i in fields.indices) {
                    val value=rows.getLong(i)
                    require(value!=Long.MIN_VALUE)
                    total=Math.addExact(total,kotlin.math.abs(value))
                    require(total<=MAX_AGGREGATE)
                }
            }
        }
    }
}
