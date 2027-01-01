package com.ahcrazy.nexusai.tools
import org.junit.Assert.*
import org.junit.Test
class LocalToolsTest {
    @Test fun calculatorHandlesPrecedenceAndArabicDigits() {
        assertEquals("14", Calculator.format(Calculator.evaluate("٢+٣×٤")))
        assertEquals("-4", Calculator.format(Calculator.evaluate("-2^2")))
        assertEquals("512", Calculator.format(Calculator.evaluate("2^3^2")))
        assertEquals("25", Calculator.format(Calculator.evaluate("250*10%")))
        assertThrows(IllegalArgumentException::class.java) { Calculator.evaluate("2^101") }
    }
    @Test fun dimensionsAndDates() {
        assertEquals("32", Calculator.format(Conversions.convert("0".toBigDecimal(),UnitGroup.TEMP,"°C","°F")))
        assertEquals("1000", Calculator.format(Conversions.convert("1".toBigDecimal(),UnitGroup.LENGTH,"km","m")))
        assertEquals(2L, Conversions.daysBetween("2024-02-28","2024-03-01"))
        assertEquals("2024-02-29", Conversions.addDays("2024-02-28",1))
    }
    @Test fun csvQuotesMissingAndNumericStats() {
        val t = CsvAnalysis.parse("Name,Value\r\n\"a,b\",2\r\nb,4\r\nc,\r\nd,wrong\r\n")
        assertEquals("a,b",t.rows.first()[0])
        val s = CsvAnalysis.summarize(t,1)
        assertEquals(2,s.count); assertEquals(1,s.missing); assertEquals(1,s.nonNumeric)
        assertEquals("3", Calculator.format(s.median!!)); assertEquals("6", Calculator.format(s.sum))
    }
}
