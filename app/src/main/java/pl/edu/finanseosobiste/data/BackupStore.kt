package pl.edu.finanseosobiste.data

import android.content.Context
import android.database.Cursor
import org.json.*
import java.io.OutputStream
import pl.edu.finanseosobiste.util.*

internal object BackupStore {
    private val tables=listOf("categories","budget_config","accounts","expenses","recurring_payments","savings_goals","month_budgets","cash_entries")
    fun backup(database: AppDatabase,context: Context, output: OutputStream) {
        val root=JSONObject().put("format","SmartBudget").put("version",3).put("moneyUnit","minor").put("createdAt",java.time.Instant.now().toString())
        database.runInTransaction {
            val db=database.openHelper.writableDatabase
            for(table in tables) {
                val rows=JSONArray()
                db.query("SELECT * FROM $table").use { c ->
                    while(c.moveToNext()) {
                        require(rows.length()<100000)
                        val row=JSONObject()
                        c.columnNames.forEachIndexed { index,name -> row.put(name,when(c.getType(index)) { Cursor.FIELD_TYPE_INTEGER -> c.getLong(index);Cursor.FIELD_TYPE_FLOAT -> error("Non-integer money in v5 database");else -> c.getString(index) }) }
                        rows.put(row)
                    }
                }
                root.put(table,rows)
            }
        }
        root.put("currency",BudgetLimitCalculator.currencyCode)
        val prefs=pl.edu.finanseosobiste.ui.AppSettings.preferences(context)
        root.put("demonstration",prefs.getBoolean("demonstration",false))
        val settings=JSONObject()
        for(key in listOf("language","theme","dark","forecast_start","forecast_income","forecast_spend","savings_contribution")) {
            prefs.all[key]?.let { settings.put(key,it) }
        }
        for (key in listOf("notify_limits")) {
            settings.put(key, prefs.getBoolean(key, true))
        }
        root.put("settings",settings)
        val bytes=root.toString(2).toByteArray(Charsets.UTF_8)
        require(bytes.size<=10*1024*1024)
        output.write(bytes)
    }
    fun restoreBytes(database: AppDatabase,context: Context, bytes: ByteArray) {
        require(bytes.size<=10*1024*1024)
        val root=JSONObject(String(bytes,Charsets.UTF_8))
        require(root.getString("format")=="SmartBudget" && root.getInt("version") in 1..3)
        if(root.getInt("version")==1) {
            root.put("accounts",JSONArray().put(JSONObject().put("id",1).put("name","Main account").put("openingMinor",0)))
            root.put("cash_entries",JSONArray())
            val expenses=root.getJSONArray("expenses")
            for(i in 0 until expenses.length()) expenses.getJSONObject(i).put("accountId",1)
        }
        if(root.getInt("version")<3) {
            for((table,fields) in MoneyMigration.moneyColumns) {
                val rows=root.getJSONArray(table)
                for(i in 0 until rows.length()) {
                    val row=rows.getJSONObject(i)
                    for(field in fields) row.put(field,Money.fromLegacyMajor(row.get(field).toString()))
                }
            }
            val recurring=root.getJSONArray("recurring_payments")
            for(i in 0 until recurring.length()) recurring.getJSONObject(i).put("accountId",1)
            val entries=root.getJSONArray("cash_entries")
            for(i in 0 until entries.length()) entries.getJSONObject(i).put("goalId",0)
        } else require(root.getString("moneyUnit")=="minor")
        val currency=root.getString("currency")
        require(currency in pl.edu.finanseosobiste.ui.AppSettings.currencies)
        val settings=root.optJSONObject("settings") ?: JSONObject()
        if(settings.has("language")) require(settings.getString("language") in listOf("en","uk","pl"))
        if(settings.has("theme")) require(settings.getInt("theme") in 0..12)
        if(settings.has("dark")) require(settings.get("dark") is Boolean)
        for(key in listOf("forecast_start","forecast_income","forecast_spend","savings_contribution")) if(settings.has(key)) Money.parse(settings.getString(key),true)
        val notificationKeys = listOf("notify_limits")
        for (key in notificationKeys) if (settings.has(key)) require(settings.get(key) is Boolean)
        database.runInTransaction {
            val db=database.openHelper.writableDatabase
            // Validate every row before clearing anything; the transaction rolls back on any failure.
            val columns=mutableMapOf<String,List<String>>()
            for(table in tables) {
                val names=mutableListOf<String>()
                val types=mutableMapOf<String,String>()
                db.query("PRAGMA table_info($table)").use { c -> while(c.moveToNext()) { names.add(c.getString(1));types[c.getString(1)]=c.getString(2) } }
                columns[table]=names
                val rows=root.getJSONArray(table)
                require(rows.length()<=100000)
                for(i in 0 until rows.length()) {
                    val row=rows.getJSONObject(i)
                    require(row.keys().asSequence().toSet()==names.toSet())
                    names.forEach { name ->
                        val value=row.get(name)
                        if(types[name]=="TEXT") require(value is String)
                        else require(value is Number)
                        if(types[name]=="INTEGER") require(value is Number && java.math.BigDecimal(value.toString()).longValueExact()==value.toLong())

                    }
                    listOf("amount","target","monthlyLimit","totalMonthlyLimit").filter { row.has(it) }.forEach { require(row.getLong(it) in 0..Money.MAX_MINOR) }
                    if(table in listOf("expenses","recurring_payments","savings_goals")) require(row.getLong(if(table=="savings_goals") "target" else "amount")>0)
                    if(table=="expenses") {
                        require(row.getLong("amount")>0)
                        val time=row.getLong("timestamp")
                        require(time in 0..System.currentTimeMillis())
                        require(java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).year in 1970..2100)
                    }
                    if(row.has("saved")) require(row.getLong("saved")<=Money.MAX_MINOR)
                    if(row.has("title")) require(row.getString("title").isNotBlank())
                    if(row.has("name")) require(row.getString("name").isNotBlank())
                    if(row.has("id")) require(row.getLong("id")>0)
                    if(row.has("warningThresholdPercent")) { require(row.getInt("id")==1);require(row.getInt("warningThresholdPercent") in 0..100) }
                    if(row.has("target")) require(row.getLong("target")>0)
                    if(row.has("saved")) require(row.getLong("saved")>=0)
                    if(row.has("frequency")) { require(row.getInt("frequency") in 0..2);require(row.getInt("anchorDay") in 1..31);java.time.LocalDate.parse(row.getString("nextDate")) }
                    if(table=="accounts") require(row.getLong("openingMinor") in 0..Money.MAX_MINOR)
                    if(table=="cash_entries") {
                        val amount=row.getLong("amountMinor")
                        require(amount!=0L && amount in -Money.MAX_MINOR..Money.MAX_MINOR)
                        require(row.getLong("timestamp") in 0..System.currentTimeMillis())
                        require(row.getString("kind") in listOf("INCOME","TRANSFER","SAVING"))
                        require(amount!=0L)
                        if(row.getString("kind")!="SAVING") require(row.getLong("goalId")==0L)
                        if(row.getString("kind")=="INCOME") require(amount>0 && row.getString("transferKey").isEmpty())
                        else if(row.getString("kind")=="TRANSFER") require(row.getString("transferKey").isNotBlank())
                        else require(row.getLong("goalId")>0 && row.getString("transferKey").isEmpty())
                    }
                    if(row.has("month")) java.time.YearMonth.parse(row.getString("month"))
                }
            }
            val entries=root.getJSONArray("cash_entries")
            val transfers=(0 until entries.length()).map { entries.getJSONObject(it) }.filter { it.getString("kind")=="TRANSFER" }.groupBy { it.getString("transferKey") }
            transfers.values.forEach { pair ->
                require(pair.size==2 && pair[0].getLong("accountId")!=pair[1].getLong("accountId"))
                require(pair[0].getLong("amountMinor")==-pair[1].getLong("amountMinor"))
                require(pair[0].getLong("timestamp")==pair[1].getLong("timestamp"))
            }
            for((table,fields) in MoneyMigration.moneyColumns) {
                val values=root.getJSONArray(table)
                for(field in fields) (0 until values.length()).fold(0L) { sum,i -> Math.addExact(sum,values.getJSONObject(i).getLong(field)) }
            }
            val accounts=root.getJSONArray("accounts")
            require((0 until accounts.length()).any { accounts.getJSONObject(it).getLong("id")==1L })
            for(table in tables.reversed()) db.execSQL("DELETE FROM $table")
            for(table in tables) {
                val rows=root.getJSONArray(table);val names=columns.getValue(table)
                for(i in 0 until rows.length()) {
                    val row=rows.getJSONObject(i)
                    val placeholders=names.joinToString(",") { "?" }
                    db.execSQL("INSERT INTO $table (${names.joinToString(",")}) VALUES ($placeholders)",names.map { row.get(it) }.toTypedArray())
                }
            }
            db.query("SELECT 1 FROM expenses WHERE accountId NOT IN (SELECT id FROM accounts)").use { require(!it.moveToFirst()) }
            FinancialIntegrity.validate(db)
            db.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) }
            db.query("SELECT 1 FROM recurring_payments WHERE categoryId NOT IN (SELECT id FROM categories) OR accountId NOT IN (SELECT id FROM accounts)").use { require(!it.moveToFirst()) }
        }
        val editor=pl.edu.finanseosobiste.ui.AppSettings.preferences(context).edit().putString("currency",currency)
        for(key in listOf("language","forecast_start","forecast_income","forecast_spend","savings_contribution")) if(settings.has(key)) editor.putString(key,settings.getString(key))
        if(settings.has("theme")) editor.putInt("theme",settings.getInt("theme"))
        if(settings.has("dark")) editor.putBoolean("dark",settings.getBoolean("dark"))
        for (key in notificationKeys) editor.putBoolean(key, settings.optBoolean(key, true))
        editor.putBoolean("demonstration",root.optBoolean("demonstration",false)).putBoolean("setup_pending",false)
        editor.commit()
        context.getSharedPreferences("budget_alert_history",Context.MODE_PRIVATE).edit().clear().commit()
        pl.edu.finanseosobiste.ui.AppSettings.configureMoney(context)
    }
}
