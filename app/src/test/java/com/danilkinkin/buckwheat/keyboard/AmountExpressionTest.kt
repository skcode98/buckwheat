package com.danilkinkin.buckwheat.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class AmountExpressionTest {

    private fun value(
        expression: String,
        maxFractionDigits: Int = 2,
        decimalDivider: Char = '.',
    ): BigDecimal {
        val result = AmountExpression.evaluate(expression, maxFractionDigits, decimalDivider)
        assertTrue("Expected success for '$expression' but was $result", result is AmountExpressionResult.Success)
        return (result as AmountExpressionResult.Success).value
    }

    private fun failure(
        expression: String,
        maxFractionDigits: Int = 2,
        decimalDivider: Char = '.',
    ): AmountExpressionError {
        val result = AmountExpression.evaluate(expression, maxFractionDigits, decimalDivider)
        assertTrue("Expected failure for '$expression' but was $result", result is AmountExpressionResult.Failure)
        return (result as AmountExpressionResult.Failure).reason
    }

    private fun assertAmount(
        expected: String,
        expression: String,
        maxFractionDigits: Int = 2,
    ) {
        assertEquals(BigDecimal(expected), value(expression, maxFractionDigits))
    }

    @Test
    fun multipliesBeforeAdding() {
        assertAmount("14.00", "2 + 3 * 4")
        assertAmount("14.00", "3 * 4 + 2")
    }

    @Test
    fun respectsParentheses() {
        assertAmount("20.00", "(2 + 3) * 4")
        assertAmount("2.00", "2 * (3 - 2)")
    }

    @Test
    fun multipliesImplicitlyBeforeParenthesis() {
        assertAmount("8.00", "2(3 + 1)")
        assertAmount("9.00", "(1 + 2)(1 + 2)")
    }

    @Test
    fun appliesPercentAsPostfixDivisionByHundred() {
        assertAmount("0.50", "50%")
        assertAmount("20.00", "200 * 10%")
        assertAmount("0.05", "(2 + 3)%")
        assertAmount("2.03", "2 + 3%")
    }

    @Test
    fun divides() {
        assertAmount("2.50", "10 / 4")
    }

    @Test
    fun rejectsDivisionByZero() {
        assertEquals(AmountExpressionError.DIVISION_BY_ZERO, failure("10 / 0"))
        assertEquals(AmountExpressionError.DIVISION_BY_ZERO, failure("10 / (2 - 2)"))
    }

    @Test
    fun rejectsNegativeResult() {
        assertEquals(AmountExpressionError.NEGATIVE, failure("3 - 5"))
    }

    @Test
    fun allowsZeroResult() {
        assertAmount("0.00", "5 - 5")
    }

    @Test
    fun rejectsResultAboveMaxMoney() {
        assertEquals(AmountExpressionError.TOO_LARGE, failure("999999999999 + 1"))
        assertEquals(AmountExpressionError.TOO_LARGE, failure("999999999999 * 2"))
    }

    @Test
    fun allowsMaxMoney() {
        assertAmount("999999999999.00", "999999999999")
    }

    @Test
    fun rejectsTooLongExpression() {
        assertEquals(AmountExpressionError.TOO_LONG, failure("1+".repeat(31)))
    }

    @Test
    fun rejectsTooDeepNesting() {
        assertEquals(AmountExpressionError.TOO_DEEP, failure("((((1))))"))
    }

    @Test
    fun allowsMaxNesting() {
        assertAmount("1.00", "(((1)))")
    }

    @Test
    fun roundsHalfUpToCurrencyFractionDigits() {
        assertAmount("0.33", "1 / 3", maxFractionDigits = 2)
        assertAmount("0.333", "1 / 3", maxFractionDigits = 3)
        assertAmount("0", "1 / 3", maxFractionDigits = 0)
        assertAmount("0.67", "2 / 3", maxFractionDigits = 2)
    }

    @Test
    fun normalizesLocaleDecimalDivider() {
        assertEquals(
            BigDecimal("2.50"),
            value("1,5 + 1", maxFractionDigits = 2, decimalDivider = ','),
        )
    }

    @Test
    fun skipsWhitespace() {
        assertAmount("3.00", " 1 + 2 ")
    }

    @Test
    fun rejectsEmptyExpression() {
        assertEquals(AmountExpressionError.EMPTY, failure(""))
        assertEquals(AmountExpressionError.EMPTY, failure("   "))
    }

    @Test
    fun rejectsInvalidSyntax() {
        assertEquals(AmountExpressionError.INVALID, failure("1 +"))
        assertEquals(AmountExpressionError.INVALID, failure("()"))
        assertEquals(AmountExpressionError.INVALID, failure("1 2"))
        assertEquals(AmountExpressionError.INVALID, failure("1..2"))
        assertEquals(AmountExpressionError.INVALID, failure("abc"))
        assertEquals(AmountExpressionError.INVALID, failure("-1"))
        assertEquals(AmountExpressionError.INVALID, failure("* 2"))
        assertEquals(AmountExpressionError.INVALID, failure("(1 + 2"))
        assertEquals(AmountExpressionError.INVALID, failure("1 + 2)"))
    }
}
