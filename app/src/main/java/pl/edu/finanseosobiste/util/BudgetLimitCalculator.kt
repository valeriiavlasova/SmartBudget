package pl.edu.finanseosobiste.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class LimitStatus {
    SAFE,
    WARNING,
    EXCEEDED
}

data class LimitEvaluation(
    val spent: Long,
    val limit: Long,
    val percentage: Int,
    val remaining: Long,
    val status: LimitStatus
)

object BudgetLimitCalculator {

    @Volatile var currencyCode: String = "PLN"
    @Volatile var displayLocale: Locale = Locale.ENGLISH

    const val DEFAULT_WARNING_THRESHOLD = 80

    fun evaluateLimit(
        spent: Long,
        limit: Long,
        warningThresholdPercent: Int = DEFAULT_WARNING_THRESHOLD
    ): LimitEvaluation {
        require(spent >= 0L && limit in 0..Money.MAX_MINOR)
        require(warningThresholdPercent in 0..100)
        val safeSpent = spent.coerceAtLeast(0L)
        if (limit <= 0L) {
            val status = if (safeSpent > 0L) LimitStatus.EXCEEDED else LimitStatus.SAFE
            return LimitEvaluation(
                spent = safeSpent,
                limit = 0L,
                percentage = if (safeSpent > 0L) 100 else 0,
                remaining = -safeSpent,
                status = status
            )
        }

        val rawPercentage = Money.percent(safeSpent,limit)
        val remaining = limit - safeSpent

        val status = when {
            safeSpent >= limit -> LimitStatus.EXCEEDED
            java.math.BigInteger.valueOf(safeSpent).multiply(java.math.BigInteger.valueOf(100)) >= java.math.BigInteger.valueOf(limit).multiply(java.math.BigInteger.valueOf(warningThresholdPercent.toLong())) -> LimitStatus.WARNING
            else -> LimitStatus.SAFE
        }

        return LimitEvaluation(
            spent = safeSpent,
            limit = limit,
            percentage = rawPercentage,
            remaining = remaining,
            status = status
        )
    }

    fun validateExpenseInput(title: String, amountText: String): Long? {
        if (title.trim().isEmpty()) return null
        return try { Money.parse(amountText) } catch (_: IllegalArgumentException) { null } catch (_: ArithmeticException) { null }
    }

    fun formatCurrency(amount: Long): String {
        val formatter=java.text.NumberFormat.getNumberInstance(displayLocale).apply { minimumFractionDigits=2; maximumFractionDigits=2 }
        return formatter.format(Money.decimal(amount)) + " " + currencyCode
    }

    fun formatDate(timestampMillis: Long): String {
        val sdf = SimpleDateFormat("dd.MM.yyyy", displayLocale)
        return sdf.format(Date(timestampMillis))
    }

    fun getStartOfCurrentMonthMillis(): Long {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
