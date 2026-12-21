package com.example.util

import com.google.firebase.Timestamp
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

private val moneyFormat = DecimalFormat("#,##0.00")
private val compactNumberFormat = DecimalFormat("#,##0.####")
private val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
private val dateTimeFormat = SimpleDateFormat("MMM d • h:mm a", Locale.getDefault())

fun formatCurrency(amount: Double, symbol: String): String {
    val negative = amount < -0.0001
    val formatted = moneyFormat.format(abs(amount))
    return if (negative) "-$symbol$formatted" else "$symbol$formatted"
}

fun formatNumber(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "Error"
    return if (abs(value - floor(value)) < 1e-9 && abs(value) < 1e12) {
        DecimalFormat("#,##0").format(value.toLong())
    } else {
        compactNumberFormat.format(value)
    }
}

fun formatPlainDecimal(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return ""
    return if (abs(value - floor(value)) < 1e-9 && abs(value) < 1e12) {
        value.toLong().toString()
    } else {
        DecimalFormat("0.##").format(value)
    }
}

fun formatShortDate(timestamp: Timestamp?): String {
    val date = (timestamp ?: Timestamp.now()).toDate()
    return dateFormat.format(date)
}

fun formatDateTime(timestamp: Timestamp?): String {
    val date = (timestamp ?: Timestamp.now()).toDate()
    return dateTimeFormat.format(date)
}

/**
 * Safe recursive-descent arithmetic parser supporting +, -, ×, ÷, *, /, parentheses, decimals, and unary minus.
 */
object SafeExpressionEvaluator {
    fun evaluate(rawExpression: String): Double? {
        val expr = rawExpression
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(",", "")
            .replace(" ", "")
        if (expr.isEmpty()) return null
        // Trim trailing binary operators for live preview
        val cleaned = expr.trimEnd('+', '-', '*', '/')
        if (cleaned.isEmpty()) return null

        val parser = Parser(cleaned)
        return try {
            val value = parser.parseExpression()
            if (parser.isAtEnd() && !value.isNaN() && !value.isInfinite()) value else null
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val input: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= input.length

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun consume(): Char = input[pos++]

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> {
                        consume()
                        left += parseTerm()
                    }
                    '-' -> {
                        consume()
                        left -= parseTerm()
                    }
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parseFactor()
            while (true) {
                when (peek()) {
                    '*' -> {
                        consume()
                        left *= parseFactor()
                    }
                    '/' -> {
                        consume()
                        val right = parseFactor()
                        if (abs(right) < 1e-12) throw ArithmeticException("Division by zero")
                        left /= right
                    }
                    else -> return left
                }
            }
        }

        private fun parseFactor(): Double {
            return when (peek()) {
                '+' -> {
                    consume()
                    parseFactor()
                }
                '-' -> {
                    consume()
                    -parseFactor()
                }
                '(' -> {
                    consume()
                    val v = parseExpression()
                    if (peek() == ')') consume()
                    v
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            var seenDot = false
            while (pos < input.length) {
                val c = input[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            if (start == pos) throw IllegalArgumentException("Expected number")
            var value = input.substring(start, pos).toDouble()
            if (peek() == '%') {
                consume()
                value /= 100.0
            }
            return value
        }
    }
}
