package com.ahcrazy.nexusai.tools

import java.math.BigDecimal
import java.math.MathContext

data class CsvTable(val header: List<String>, val rows: List<List<String>>)
data class ColumnStats(val count: Int, val missing: Int, val nonNumeric: Int, val sum: BigDecimal, val mean: BigDecimal?, val min: BigDecimal?, val max: BigDecimal?, val median: BigDecimal?)
object CsvAnalysis {
    private val mc = MathContext.DECIMAL128
    /** RFC4180-style bounded CSV, including escaped quotes and multiline quoted cells. */
    fun parse(text: String, delimiter: Char = ','): CsvTable {
        require(text.length <= 2_000_000 && delimiter in listOf(',', ';','\t')) { "CSV limit is 2 million characters" }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var closedQuote = false
        var i = if (text.startsWith('\uFEFF')) 1 else 0
        fun append(c: Char) { require(cell.length < 4096) { "CSV field exceeds 4096 characters" }; cell.append(c) }
        fun endCell() { require(row.size < 128) { "CSV has too many columns" }; row.add(cell.toString()); cell.setLength(0); closedQuote = false }
        fun endRow() { endCell(); if (row.any { it.isNotBlank() }) { require(rows.size < 20001) { "CSV limit is 20,000 data rows" }; rows.add(row.toList()) }; row = mutableListOf() }
        while (i < text.length) {
            val c = text[i++]
            if (quoted) {
                if (c == '"') {
                    if (text.getOrNull(i) == '"') { append('"'); i++ } else { quoted = false; closedQuote = true }
                } else append(c)
            } else when {
                c == delimiter -> endCell()
                c == '\n' -> endRow()
                c == '\r' -> { if (text.getOrNull(i) == '\n') i++; endRow() }
                c == '"' && cell.isEmpty() && !closedQuote -> quoted = true
                closedQuote -> require(c.isWhitespace()) { "Unexpected data after quoted field" }
                c == '"' -> error("Unexpected quote in unquoted field")
                else -> append(c)
            }
        }
        require(!quoted) { "Unclosed quoted field" }
        if (cell.isNotEmpty() || row.isNotEmpty() || closedQuote) endRow()
        require(rows.isNotEmpty()) { "CSV has no header" }
        val header = rows.first().mapIndexed { index, h -> h.ifBlank { "Column ${index+1}" } }
        require(rows.drop(1).all { it.size <= header.size }) { "CSV row has more columns than header" }
        return CsvTable(header, rows.drop(1))
    }
    fun summarize(table: CsvTable, column: Int): ColumnStats {
        require(column in table.header.indices)
        val nums = mutableListOf<BigDecimal>(); var missing = 0; var nonNumeric = 0
        for (row in table.rows) {
            val v = row.getOrNull(column).orEmpty().trim()
            if (v.isBlank()) { missing++; continue }
            val n = if (v.length <= 80 && v.matches(Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)"))) v.toBigDecimalOrNull() else null
            if (n == null) nonNumeric++ else nums.add(n)
        }
        nums.sort()
        val sum = nums.fold(BigDecimal.ZERO) { x,v -> x.add(v) }
        val median = if (nums.isEmpty()) null else if (nums.size % 2 == 1) nums[nums.size/2]
            else nums[nums.size/2-1].add(nums[nums.size/2]).divide(BigDecimal(2),mc)
        return ColumnStats(nums.size, missing, nonNumeric, sum, if (nums.isEmpty()) null else sum.divide(BigDecimal(nums.size), mc), nums.firstOrNull(), nums.lastOrNull(), median)
    }
}
