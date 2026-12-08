package pl.edu.finanseosobiste.data
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recurring_payments")
data class RecurringPayment(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String, val amount: Long, val categoryId: Long,
    val nextDate: String, val frequency: Int, val anchorDay: Int,
    @androidx.room.ColumnInfo(defaultValue="1") val accountId: Long = 1)

@Entity(tableName = "savings_goals")
data class SavingsGoal(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String, val target: Long, val saved: Long = 0L)
