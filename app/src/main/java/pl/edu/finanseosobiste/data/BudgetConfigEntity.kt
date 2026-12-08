package pl.edu.finanseosobiste.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "budget_config")
data class BudgetConfigEntity(
    @PrimaryKey
    val id: Int = 1,
    val totalMonthlyLimit: Long = 350000L,
    val warningThresholdPercent: Int = 80
)
