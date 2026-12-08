package pl.edu.finanseosobiste.util

import java.math.BigDecimal
import java.math.RoundingMode

object Money {
    const val MAX_MINOR = 100_000_000_000_000L
    fun parse(text: String, allowZero: Boolean = false): Long {
        val value=BigDecimal(text.trim().replace(',', '.')).setScale(2,RoundingMode.UNNECESSARY).movePointRight(2).longValueExact()
        require(value in (if(allowZero) 0L else 1L)..MAX_MINOR)
        return value
    }
    fun parseOrNull(text: String, allowZero: Boolean = false): Long? = try { parse(text,allowZero) } catch(_:IllegalArgumentException) { null } catch(_:ArithmeticException) { null }
    fun decimal(minor: Long): BigDecimal = BigDecimal.valueOf(minor,2)
    fun input(minor: Long): String = decimal(minor).toPlainString()
    fun fromLegacyMajor(value: String): Long = BigDecimal(value).setScale(2,RoundingMode.HALF_UP).movePointRight(2).longValueExact().also { require(it in 0..MAX_MINOR) }
    fun percent(part: Long,total: Long): Int = if(total<=0) 0 else BigDecimal(part).multiply(BigDecimal(100)).divide(BigDecimal(total),0,RoundingMode.HALF_UP).min(BigDecimal(Int.MAX_VALUE)).toInt()
    fun prorate(minor: Long,numerator: Int,denominator: Int): Long = BigDecimal(minor).multiply(BigDecimal(numerator)).divide(BigDecimal(denominator),0,RoundingMode.HALF_UP).longValueExact()
}
