package pl.edu.finanseosobiste.util
import org.junit.Assert.*
import org.junit.Test
class ForecastCalculatorTest {
    @Test fun forecastEndsWithExactCentBalance() {
        val points=ForecastCalculator.project(10001,200003,150002,30)
        assertEquals(10001L,points.first().balance)
        assertEquals(60002L,points.last().balance)
        assertEquals(150002L,points.last().spending)
    }
    @Test fun deficitAndOpeningDebtAreSupported() {
        assertEquals(-40000L,ForecastCalculator.project(10000,50000,100000,28).last().balance)
        assertTrue(ForecastCalculator.project(-10000,0,0,31).all { it.balance == -10000L })
    }
    @Test fun fractionalCentsAreRoundedOnlyAtEachPredictionOutput() {
        assertEquals(1L,ForecastCalculator.project(0,1,0,30).last().balance)
        assertEquals(0L,ForecastCalculator.project(0,1,0,30)[1].balance)
    }
    @Test(expected=IllegalArgumentException::class) fun invalidSpendingIsRejected() { ForecastCalculator.project(0,0,-1,30) }
    @Test(expected=IllegalArgumentException::class) fun oversizedIncomeIsRejected() { ForecastCalculator.project(0,Long.MAX_VALUE,0,30) }
}
