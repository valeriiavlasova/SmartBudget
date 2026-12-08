package pl.edu.finanseosobiste.data

import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal object DemoData {
    private fun seedCategories(db: SupportSQLiteDatabase) {
        val categories = listOf(
            CategoryEntity(1, "Jedzenie i zakupy", "#4CAF50", 100000L),
            CategoryEntity(2, "Mieszkanie i rachunki", "#9C27B0", 180000L),
            CategoryEntity(3, "Transport i paliwo", "#2196F3", 40000L),
            CategoryEntity(4, "Rozrywka i kultura", "#FF9800", 30000L),
            CategoryEntity(5, "Zdrowie i sport", "#E91E63", 35000L),
            CategoryEntity(6, "Inne wydatki", "#607D8B", 25000L)
        )
        categories.forEach {
            db.execSQL("INSERT INTO categories(id,name,colorHex,monthlyLimit) VALUES(?,?,?,?)",
                arrayOf(it.id,it.name,it.colorHex,it.monthlyLimit))
        }
    }
    fun seedEmpty(db: SupportSQLiteDatabase) {
        seedCategories(db)
        db.execSQL("INSERT INTO accounts(id,name,openingMinor) VALUES(1,'Main account',0)")
        db.execSQL("INSERT INTO budget_config(id,totalMonthlyLimit,warningThresholdPercent) VALUES(1,410000,80)")
    }
    fun seed(db: SupportSQLiteDatabase, today: LocalDate = LocalDate.now()) {
        fun stamp(date: LocalDate) = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val current = YearMonth.from(today)
        seedCategories(db)
        db.execSQL("INSERT INTO accounts(id,name,openingMinor) VALUES(1,'Main account',250000),(2,'Gotówka',40000),(3,'Oszczędności',600000)")
        db.execSQL("INSERT INTO budget_config(id,totalMonthlyLimit,warningThresholdPercent) VALUES(1,410000,80)")
        for (ago in 5 downTo -1) {
            val month = current.minusMonths(ago.toLong())
            val budget = when { ago >= 4 -> 3800; ago >= 2 -> 3950; ago >= 0 -> 4100; else -> 4300 }
            db.execSQL("INSERT INTO month_budgets(month,amount) VALUES(?,?)", arrayOf(month.toString(),budget*100L))
            if (ago < 0) continue
            fun cash(day: Int, account: Long, title: String, minor: Long, kind: String = "INCOME", key: String = "") {
                val date = month.atDay(day)
                if (date <= today) db.execSQL("INSERT INTO cash_entries(accountId,title,amountMinor,timestamp,kind,transferKey) VALUES(?,?,?,?,?,?)",
                    arrayOf(account,title,minor,stamp(date),kind,key))
            }
            cash(1,1,"Wynagrodzenie",560000 + (5-ago)*5000L)
            cash(8,1,"Zlecenie dodatkowe",45000 + (ago%3)*5000L)
            cash(2,1,"Wypłata gotówki",-35000,"TRANSFER","demo-cash-$month")
            cash(2,2,"Wypłata gotówki",35000,"TRANSFER","demo-cash-$month")
            cash(3,1,"Przelew na oszczędności",-50000,"TRANSFER","demo-save-$month")
            cash(3,3,"Przelew na oszczędności",50000,"TRANSFER","demo-save-$month")
            fun expense(day: Int, title: String, amount: Long, category: Long, account: Long = 1) {
                val date = month.atDay(day)
                if (date <= today) db.execSQL("INSERT INTO expenses(title,amount,categoryId,timestamp,note,accountId) VALUES(?,?,?,?,?,?)",
                    arrayOf(title,amount,category,stamp(date),"Przykład demonstracyjny",account))
            }
            val variation = (ago%3)*1200L
            expense(1,"Czynsz za mieszkanie",145000L,2)
            expense(2,"Zakupy spożywcze — Biedronka",18640L+variation,1)
            expense(3,"Bilet miesięczny",11000L,3)
            expense(4,"Internet i telefon",10900L,2)
            expense(5,"Karnet na siłownię",14900L,5)
            expense(6,"Lunch na uczelni",3200L,1,2)
            expense(7,"Zakupy spożywcze — Lidl",21275L-variation,1)
            expense(9,"Kino ze znajomymi",5800L,4,2)
            expense(10,"Paliwo",16000L+variation,3)
            expense(11,"Leki i witaminy",6490L,5)
            expense(12,"Książki i materiały do nauki",8600L+variation,6)
            expense(13,"Kawa i ciasto",2750L,1,2)
            expense(14,"Zakupy na tydzień",17820L+variation,1)
            expense(15,"Rachunek za prąd",17240L,2)
            expense(16,"Koncert",18900L,4)
            expense(17,"Warzywa i owoce",7260L,1,2)
            expense(18,"Dojazd na uczelnię",2400L,3,2)
            expense(20,"Zakupy spożywcze",16380L,1)
            expense(22,"Spotkanie ze znajomymi",7800L,4,2)
            expense(24,"Artykuły do domu",4990L,6)
            expense(26,"Wizyta u dentysty",12000L,5)
            expense(28,"Zakupy na weekend",14530L,1)
        }
        db.execSQL("INSERT INTO savings_goals(title,target,saved) VALUES('Poduszka finansowa',1000000,420000),('Wakacje',450000,180000),('Nowy laptop',600000,150000)")
        listOf(1L to 420000L,2L to 180000L,3L to 150000L).forEach { (goal,amount) ->
            db.execSQL("INSERT INTO cash_entries(accountId,title,amountMinor,timestamp,kind,transferKey,goalId) SELECT 3,title,?,?, 'SAVING','',id FROM savings_goals WHERE id=?",arrayOf(-amount,stamp(today),goal))
        }
        fun recurring(title: String, amount: Long, category: Long, date: LocalDate, frequency: Int) {
            db.execSQL("INSERT INTO recurring_payments(title,amount,categoryId,nextDate,frequency,anchorDay) VALUES(?,?,?,?,?,?)",
                arrayOf(title,amount,category,date.toString(),frequency,date.dayOfMonth))
        }
        recurring("Subskrypcja muzyczna",2499L,4,today,1)
        recurring("Czynsz za mieszkanie",145000L,2,current.plusMonths(1).atDay(1),1)
        recurring("Zajęcia jogi",3500L,5,today.plusDays(4),0)
        recurring("Ubezpieczenie mieszkania",24000L,2,today.plusMonths(2),2)
    }
}
