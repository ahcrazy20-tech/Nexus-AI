package com.ahcrazy.nexusai.tools

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class UnitGroup(val label: String, val units: List<String>) {
    LENGTH("Length", listOf("mm","cm","m","km","in","ft","mi")),
    MASS("Mass", listOf("mg","g","kg","t","lb","oz")),
    AREA("Area", listOf("cm²","m²","ha","km²","ft²")),
    VOLUME("Volume", listOf("mL","L","m³","US gal")),
    SPEED("Speed", listOf("m/s","km/h","mph")),
    TIME("Duration", listOf("s","min","h","day")),
    DATA("Data", listOf("B","kB","MB","GB","KiB","MiB","GiB")),
    TEMP("Temperature", listOf("°C","°F","K"))
}

object Conversions {
    private val mc = MathContext.DECIMAL128
    private val factors = mapOf(
        "mm" to "0.001", "cm" to "0.01", "m" to "1", "km" to "1000", "in" to "0.0254", "ft" to "0.3048", "mi" to "1609.344",
        "mg" to "0.000001", "g" to "0.001", "kg" to "1", "t" to "1000", "lb" to "0.45359237", "oz" to "0.028349523125",
        "cm²" to "0.0001", "m²" to "1", "ha" to "10000", "km²" to "1000000", "ft²" to "0.09290304",
        "mL" to "0.001", "L" to "1", "m³" to "1000", "US gal" to "3.785411784",
        "m/s" to "3.6", "km/h" to "1", "mph" to "1.609344",
        "s" to "1", "min" to "60", "h" to "3600", "day" to "86400",
        "B" to "1", "kB" to "1000", "MB" to "1000000", "GB" to "1000000000", "KiB" to "1024", "MiB" to "1048576", "GiB" to "1073741824"
    )
    private fun b(s: String) = s.toBigDecimal()
    fun convert(value: BigDecimal, group: UnitGroup, from: String, to: String): BigDecimal {
        require(from in group.units && to in group.units) { "Units must have the same dimension" }
        if (group != UnitGroup.TEMP) return value.multiply(b(factors.getValue(from)), mc).divide(b(factors.getValue(to)), mc)
        val c = when(from) { "°C" -> value; "°F" -> value.subtract(b("32")).multiply(b("5"),mc).divide(b("9"),mc); else -> value.subtract(b("273.15")) }
        require(c >= b("-273.15")) { "Temperature is below absolute zero" }
        return when(to) { "°C" -> c; "°F" -> c.multiply(b("9"),mc).divide(b("5"),mc).add(b("32")); else -> c.add(b("273.15")) }
    }
    fun daysBetween(start: String, end: String): Long = ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end))
    fun addDays(start: String, days: Long): String { require(days in -365000..365000); return LocalDate.parse(start).plusDays(days).toString() }
}
