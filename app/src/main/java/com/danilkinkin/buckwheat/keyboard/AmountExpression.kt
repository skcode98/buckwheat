package com.danilkinkin.buckwheat.keyboard

import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.util.AmountLimits
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class AmountExpressionError {
    EMPTY,
    INVALID,
    DIVISION_BY_ZERO,
    NEGATIVE,
    TOO_LARGE,
    TOO_LONG,
    TOO_DEEP,
}

sealed interface AmountExpressionResult {
    data class Success(val value: BigDecimal) : AmountExpressionResult
    data class Failure(val reason: AmountExpressionError) : AmountExpressionResult
}

/**
 * Evaluates the small arithmetic expressions typed on the amount keypad in
 * calculator mode (for example `12 + 3 * (4 - 1)%`).
 *
 * The grammar is intentionally tiny: numbers, `+ - * / %`, parentheses and an
 * implicit multiplication before `(`. `%` is a postfix operator that divides
 * its operand by 100. Everything runs on [BigDecimal] with
 * [MathContext.DECIMAL64], and the final amount is rounded HALF_UP to the
 * currency's fraction digits.
 */
object AmountExpression {
    const val MAX_LENGTH = 60
    const val MAX_NESTING = 3

    private const val MAX_FRACTION_DIGITS = 8
    private val HUNDRED = BigDecimal(100)

    private sealed interface Token {
        data class Number(val value: BigDecimal) : Token
        data class Operator(val symbol: Char) : Token
        data object LeftParen : Token
        data object RightParen : Token
    }

    fun evaluate(
        expression: String,
        maxFractionDigits: Int = 2,
        decimalDivider: Char = '.',
    ): AmountExpressionResult {
        val normalized = expression.trim().let { trimmed ->
            if (decimalDivider == '.') trimmed else trimmed.replace(decimalDivider, '.')
        }

        if (normalized.isEmpty()) return AmountExpressionResult.Failure(AmountExpressionError.EMPTY)
        if (normalized.length > MAX_LENGTH) {
            return AmountExpressionResult.Failure(AmountExpressionError.TOO_LONG)
        }
        if (maxNesting(normalized) > MAX_NESTING) {
            return AmountExpressionResult.Failure(AmountExpressionError.TOO_DEEP)
        }

        val tokens = tokenize(normalized)
            ?: return AmountExpressionResult.Failure(AmountExpressionError.INVALID)
        val rpn = toReversePolishNotation(tokens)
            ?: return AmountExpressionResult.Failure(AmountExpressionError.INVALID)

        return evaluateReversePolishNotation(rpn, maxFractionDigits)
    }

    private fun maxNesting(input: String): Int {
        var depth = 0
        var maxDepth = 0
        for (char in input) {
            if (char == '(') {
                depth += 1
                if (depth > maxDepth) maxDepth = depth
            } else if (char == ')') {
                depth -= 1
            }
        }
        return maxDepth
    }

    private fun tokenize(input: String): List<Token>? {
        val tokens = mutableListOf<Token>()
        var index = 0

        while (index < input.length) {
            val char = input[index]

            when {
                char.isWhitespace() -> index += 1

                char.isDigit() || char == '.' -> {
                    val start = index
                    while (index < input.length && (input[index].isDigit() || input[index] == '.')) {
                        index += 1
                    }
                    val raw = input.substring(start, index)
                    if (raw.count { it == '.' } > 1) return null

                    val value = try {
                        BigDecimal(
                            when {
                                raw.startsWith('.') && raw.endsWith('.') -> "0${raw}0"
                                raw.startsWith('.') -> "0$raw"
                                raw.endsWith('.') -> "${raw}0"
                                else -> raw
                            }
                        )
                    } catch (e: NumberFormatException) {
                        return null
                    }
                    tokens.add(Token.Number(value))
                }

                char == '(' -> {
                    val previous = tokens.lastOrNull()
                    if (previous is Token.Number ||
                        previous is Token.RightParen ||
                        (previous is Token.Operator && previous.symbol == '%')
                    ) {
                        // Implicit multiplication: 2(3 + 1), (1 + 2)(3), 50%(2).
                        tokens.add(Token.Operator('*'))
                    }
                    tokens.add(Token.LeftParen)
                    index += 1
                }

                char == ')' -> {
                    tokens.add(Token.RightParen)
                    index += 1
                }

                char == '+' || char == '-' || char == '*' || char == '/' || char == '%' -> {
                    tokens.add(Token.Operator(char))
                    index += 1
                }

                else -> return null
            }
        }

        return tokens
    }

    private fun precedence(symbol: Char): Int = when (symbol) {
        '%' -> 4
        '*', '/' -> 3
        '+', '-' -> 2
        else -> 0
    }

    private fun toReversePolishNotation(tokens: List<Token>): List<Token>? {
        val output = mutableListOf<Token>()
        val stack = ArrayDeque<Token>()

        for (token in tokens) {
            when (token) {
                is Token.Number -> output.add(token)
                Token.LeftParen -> stack.addLast(token)
                Token.RightParen -> {
                    while (stack.isNotEmpty() && stack.last() !is Token.LeftParen) {
                        output.add(stack.removeLast())
                    }
                    if (stack.isEmpty()) return null
                    stack.removeLast()
                }

                is Token.Operator -> {
                    // All operators are left-associative; '%' is postfix with the
                    // highest precedence, so it also pops a previous '%'.
                    while (stack.isNotEmpty()) {
                        val top = stack.last()
                        if (top !is Token.Operator) break
                        if (precedence(top.symbol) < precedence(token.symbol)) break
                        output.add(stack.removeLast())
                    }
                    stack.addLast(token)
                }
            }
        }

        while (stack.isNotEmpty()) {
            val token = stack.removeLast()
            if (token is Token.LeftParen) return null
            output.add(token)
        }

        return output
    }

    private fun evaluateReversePolishNotation(
        tokens: List<Token>,
        maxFractionDigits: Int,
    ): AmountExpressionResult {
        val values = ArrayDeque<BigDecimal>()

        for (token in tokens) {
            when (token) {
                is Token.Number -> values.addLast(token.value)

                is Token.Operator -> {
                    if (token.symbol == '%') {
                        if (values.isEmpty()) {
                            return AmountExpressionResult.Failure(AmountExpressionError.INVALID)
                        }
                        val operand = values.removeLast()
                        values.addLast(operand.divide(HUNDRED, MathContext.DECIMAL64))
                        continue
                    }

                    if (values.size < 2) {
                        return AmountExpressionResult.Failure(AmountExpressionError.INVALID)
                    }
                    val right = values.removeLast()
                    val left = values.removeLast()

                    val result = when (token.symbol) {
                        '+' -> left.add(right, MathContext.DECIMAL64)
                        '-' -> left.subtract(right, MathContext.DECIMAL64)
                        '*' -> left.multiply(right, MathContext.DECIMAL64)
                        '/' -> {
                            if (right.signum() == 0) {
                                return AmountExpressionResult.Failure(
                                    AmountExpressionError.DIVISION_BY_ZERO
                                )
                            }
                            left.divide(right, MathContext.DECIMAL64)
                        }

                        else -> return AmountExpressionResult.Failure(AmountExpressionError.INVALID)
                    }
                    values.addLast(result)
                }

                else -> return AmountExpressionResult.Failure(AmountExpressionError.INVALID)
            }
        }

        if (values.size != 1) return AmountExpressionResult.Failure(AmountExpressionError.INVALID)

        val value = values.removeLast()
        if (value.signum() < 0) {
            return AmountExpressionResult.Failure(AmountExpressionError.NEGATIVE)
        }

        val rounded = value.setScale(
            maxFractionDigits.coerceIn(0, MAX_FRACTION_DIGITS),
            RoundingMode.HALF_UP,
        )
        if (rounded > AmountLimits.MAX_MONEY) {
            return AmountExpressionResult.Failure(AmountExpressionError.TOO_LARGE)
        }

        return AmountExpressionResult.Success(rounded)
    }
}

internal fun AmountExpressionError.messageRes(): Int = when (this) {
    AmountExpressionError.EMPTY,
    AmountExpressionError.INVALID -> R.string.editor_calc_error_invalid

    AmountExpressionError.DIVISION_BY_ZERO -> R.string.editor_calc_error_division_by_zero
    AmountExpressionError.NEGATIVE -> R.string.editor_calc_error_negative
    AmountExpressionError.TOO_LARGE -> R.string.editor_calc_error_too_large
    AmountExpressionError.TOO_LONG -> R.string.editor_calc_error_too_long
    AmountExpressionError.TOO_DEEP -> R.string.editor_calc_error_too_deep
}
