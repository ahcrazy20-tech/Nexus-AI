package com.ahcrazy.nexusai.tools

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.*

/** Bounded deterministic arithmetic; no code evaluation or model decisions. */
object Calculator {
    private val mc = MathContext(24, RoundingMode.HALF_EVEN)
    fun normalize(s: String) = buildString { s.forEach { c ->
        append(when (c) {
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            '٫' -> '.'; '×' -> '*'; '÷' -> '/'; '−' -> '-'; '٪' -> '%'
            else -> c
        })
    } }
    fun evaluate(expression: String): BigDecimal {
        require(expression.length in 1..256) { "Enter at most 256 characters" }
        return Parser(normalize(expression)).parse()
    }
    fun format(n: BigDecimal): String = n.round(mc).stripTrailingZeros().let { if (it.scale() in -12..30) it.toPlainString() else it.toEngineeringString() }

    private class Parser(private val s: String) {
        private var i = 0
        private var depth = 0
        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun take(c: Char): Boolean { skip(); if (s.getOrNull(i) == c) { i++; return true }; return false }
        private fun <T> nested(block: () -> T): T { require(++depth <= 32) { "Expression too deeply nested" }; return try { block() } finally { depth-- } }
        fun parse(): BigDecimal {
            val n = expr(); skip(); require(i == s.length) { "Unexpected character at position ${i+1}" }; return n
        }
        private fun expr(): BigDecimal {
            var x = term()
            while (true) x = when { take('+') -> x.add(term(), mc); take('-') -> x.subtract(term(), mc); else -> return x }
        }
        private fun term(): BigDecimal {
            var x = unary()
            while (true) x = when { take('*') -> x.multiply(unary(), mc); take('/') -> x.divide(unary(), mc); else -> return x }
        }
        private fun unary(): BigDecimal = when {
            take('+') -> nested { unary() }
            take('-') -> nested { unary().negate(mc) }
            else -> power()
        }
        private fun power(): BigDecimal {
            var x = atom()
            while (take('%')) x = x.divide(BigDecimal(100), mc)
            if (take('^')) {
                val exponent = nested { unary() }.intValueExact()
                require(exponent in -100..100) { "Exponent must be an integer between -100 and 100" }
                x = if (exponent < 0) BigDecimal.ONE.divide(x.pow(-exponent, mc), mc) else x.pow(exponent, mc)
            }
            return x
        }
        private fun atom(): BigDecimal {
            if (take('(')) return nested { expr().also { require(take(')')) { "Missing closing parenthesis" } } }
            skip()
            if (s.getOrNull(i)?.isLetter() == true) {
                val start = i
                while (s.getOrNull(i)?.isLetter() == true) i++
                val name = s.substring(start, i).lowercase()
                if (name == "pi") return BigDecimal.valueOf(PI)
                if (name == "e") return BigDecimal.valueOf(E)
                require(take('(')) { "Function requires parentheses" }
                val arg = nested { expr() }; require(take(')')) { "Missing closing parenthesis" }
                val a = arg.toDouble()
                val answer = when(name) {
                    "sqrt" -> sqrt(a); "sin" -> sin(a); "cos" -> cos(a); "tan" -> tan(a)
                    "ln" -> ln(a); "log" -> log10(a); "abs" -> abs(a)
                    else -> error("Unknown function $name")
                }
                require(answer.isFinite()) { "Function has no finite real result" }
                return BigDecimal.valueOf(answer)
            }
            val start = i
            while (s.getOrNull(i)?.let { it.isDigit() || it == '.' } == true) i++
            require(i > start && i-start <= 40) { "Expected number" }
            return s.substring(start, i).toBigDecimal(mc)
        }
    }
}
