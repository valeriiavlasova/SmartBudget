package pl.edu.finanseosobiste.util

import org.junit.Assert.*
import org.junit.Test

class BudgetLimitCalculatorTest {
    @Test fun centsStayExactThroughParsingAndFormatting() {
        assertEquals(30L,Money.parse("0.10")+Money.parse("0,20"))
        assertEquals("0.30",Money.input(30))
        assertEquals(12550L,BudgetLimitCalculator.validateExpenseInput("Food","125,50"))
    }
    @Test fun roundingPercentageDoesNotChangeThreshold() {
        assertEquals(LimitStatus.SAFE,BudgetLimitCalculator.evaluateLimit(7960,10000).status)
        assertEquals(LimitStatus.WARNING,BudgetLimitCalculator.evaluateLimit(9960,10000).status)
        assertEquals(LimitStatus.EXCEEDED,BudgetLimitCalculator.evaluateLimit(10000,10000).status)
    }
    @Test fun remainingCanBeNegativeExactly() {
        val result=BudgetLimitCalculator.evaluateLimit(115001,100000)
        assertEquals(-15001L,result.remaining)
        assertEquals(115,result.percentage)
    }
    @Test fun largeAmountsDoNotOverflowThresholdMultiplication() {
        assertEquals(LimitStatus.SAFE,BudgetLimitCalculator.evaluateLimit(Money.MAX_MINOR-1,Money.MAX_MINOR,100).status)
    }
    @Test fun invalidPrecisionAndTitlesAreRejected() {
        for(value in listOf("1.001","NaN","Infinity","-1","0","1000000000001")) assertNull(BudgetLimitCalculator.validateExpenseInput("X",value))
        assertNull(BudgetLimitCalculator.validateExpenseInput("","1"))
    }
    @Test fun zeroBudgetHasDefinedResult() {
        assertEquals(LimitStatus.SAFE,BudgetLimitCalculator.evaluateLimit(0,0).status)
        assertEquals(LimitStatus.EXCEEDED,BudgetLimitCalculator.evaluateLimit(1,0).status)
    }
    @Test(expected=IllegalArgumentException::class) fun oversizedLimitIsRejected() { BudgetLimitCalculator.evaluateLimit(1,Money.MAX_MINOR+1) }
    @Test fun legacyValuesHaveOneExplicitRoundingBoundary() {
        assertEquals(101L,Money.fromLegacyMajor("1.005"))
        assertEquals(268L,Money.fromLegacyMajor("2.675"))
    }
}
