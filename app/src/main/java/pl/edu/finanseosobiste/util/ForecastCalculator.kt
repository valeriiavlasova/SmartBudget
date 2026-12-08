package pl.edu.finanseosobiste.util

data class ForecastPoint(val day: Int,val balance: Long,val spending: Long)
object ForecastCalculator {
    fun project(start: Long,income: Long,spending: Long,days: Int): List<ForecastPoint> {
        require(start in -Money.MAX_MINOR..Money.MAX_MINOR && income in 0..Money.MAX_MINOR && spending in 0..Money.MAX_MINOR && days in 28..31)
        return (0..days).map { day -> ForecastPoint(day,Math.addExact(start,Money.prorate(income-spending,day,days)),Money.prorate(spending,day,days)) }
    }
}
