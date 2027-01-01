package com.ahcrazy.nexusai.tools

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ahcrazy.nexusai.documents.DocumentText
import com.ahcrazy.nexusai.documents.readBounded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate

@Composable
fun ToolsHub(context: Context, busy: Boolean, onWeb: (String) -> Unit, onLocal: (DocumentText) -> Unit) {
    var section by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Web", "Calculator", "Data").forEachIndexed { i, v ->
                FilterChip(selected = section == i, onClick = { section = i }, label = { Text(v) })
            }
        }
        when(section) {
            0 -> WebToolsPanel(context, busy, onWeb)
            1 -> CalculatorPanel(busy, onLocal)
            2 -> CsvPanel(context, busy, onLocal)
        }
    }
}

@Composable
private fun CalculatorPanel(busy: Boolean, onLocal: (DocumentText) -> Unit) {
    var expression by remember { mutableStateOf("") }; var calc by remember { mutableStateOf("") }; var calcOk by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(UnitGroup.LENGTH) }
    var from by remember { mutableStateOf(group.units.first()) }; var to by remember { mutableStateOf(group.units.last()) }
    var value by remember { mutableStateOf("") }; var conversion by remember { mutableStateOf("") }; var conversionOk by remember { mutableStateOf(false) }
    var date1 by remember { mutableStateOf(LocalDate.now().toString()) }; var date2 by remember { mutableStateOf(LocalDate.now().toString()) }
    var days by remember { mutableStateOf("7") }; var dateResult by remember { mutableStateOf("") }; var dateOk by remember { mutableStateOf(false) }
    Text("Scientific calculator", style = MaterialTheme.typography.headlineSmall)
    Text("Arithmetic, powers, percentages, sqrt, log, sin/cos/tan (radians).")
    OutlinedTextField(value = expression, onValueChange = { expression = it.take(256); calcOk = false; calc = "" }, label = { Text("Expression") }, modifier = Modifier.fillMaxWidth())
    Button(onClick = { try { calc = "$expression = ${Calculator.format(Calculator.evaluate(expression))}"; calcOk = true } catch(e: Exception) { calc = e.message ?: "Invalid expression"; calcOk = false } }) { Text("Calculate") }
    if (calc.isNotBlank()) Text(calc)
    if (calcOk) TextButton(onClick = { onLocal(DocumentText("Verified calculator result", calc)) }, enabled = !busy) { Text("Use result in chat") }
    HorizontalDivider()
    Text("Unit converter", style = MaterialTheme.typography.titleLarge)
    Choice("Dimension", group.label, UnitGroup.entries.map { it.label }) { label -> group = UnitGroup.entries.first { it.label == label }; from = group.units.first(); to = group.units.last(); conversion = ""; conversionOk = false }
    OutlinedTextField(value = value, onValueChange = { value = it.take(80); conversionOk = false; conversion = "" }, label = { Text("Amount") }, modifier = Modifier.fillMaxWidth())
    Choice("From", from, group.units) { from = it; conversionOk = false; conversion = "" }
    Choice("To", to, group.units) { to = it; conversionOk = false; conversion = "" }
    Button(onClick = { try { conversion = "$value $from = ${Calculator.format(Conversions.convert(Calculator.evaluate(value), group, from, to))} $to"; conversionOk = true } catch(e: Exception) { conversion = e.message ?: "Invalid value"; conversionOk = false } }) { Text("Convert") }
    if (conversion.isNotBlank()) Text(conversion)
    if (conversionOk) TextButton(onClick = { onLocal(DocumentText("Unit conversion", conversion)) }, enabled = !busy) { Text("Use result in chat") }
    HorizontalDivider()
    Text("Date calculations", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(value = date1, onValueChange = { date1 = it.take(10); dateOk = false; dateResult = "" }, label = { Text("Start date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = date2, onValueChange = { date2 = it.take(10); dateOk = false; dateResult = "" }, label = { Text("End date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
    Button(onClick = { try { dateResult = "$date1 → $date2: ${Conversions.daysBetween(date1,date2)} days"; dateOk = true } catch(e: Exception) { dateResult = "Invalid ISO date"; dateOk = false } }) { Text("Days between") }
    OutlinedTextField(value = days, onValueChange = { days = it.take(8); dateOk = false; dateResult = "" }, label = { Text("Days to add (negative to subtract)") }, modifier = Modifier.fillMaxWidth())
    Button(onClick = { try { dateResult = "$date1 + $days days = ${Conversions.addDays(date1,Calculator.normalize(days).toLong())}"; dateOk = true } catch(e: Exception) { dateResult = "Invalid date or days"; dateOk = false } }) { Text("Calculate date") }
    if(dateResult.isNotBlank()) Text(dateResult)
    if(dateOk) TextButton(onClick = { onLocal(DocumentText("Date calculation", dateResult)) }, enabled = !busy) { Text("Use result in chat") }
}

@Composable
private fun Choice(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$label: $value  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { v -> DropdownMenuItem(text = { Text(v) }, onClick = { open = false; onSelect(v) }) }
        }
    }
}

@Composable
private fun CsvPanel(context: Context, busy: Boolean, onLocal: (DocumentText) -> Unit) {
    val scope = rememberCoroutineScope()
    var table by remember { mutableStateOf<CsvTable?>(null) }; var column by remember { mutableIntStateOf(0) }
    var separator by remember { mutableStateOf(",") }; var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }; var loading by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            loading = true; table = null; result = ""; status = ""
            try {
                table = withContext(Dispatchers.IO) {
                    val data = context.contentResolver.openInputStream(uri)?.use { it.readBounded(2*1024*1024) } ?: error("Cannot open CSV")
                    val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString()
                    CsvAnalysis.parse(text, if (separator == "Tab") '\t' else separator.first())
                }
                column = 0; status = "File loaded locally"
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { status = e.message ?: "CSV import failed" }
            finally { loading = false }
        }
    }
    Text("Data analysis • CSV", style = MaterialTheme.typography.headlineSmall)
    Text("Select a UTF-8 CSV exported from Excel. Calculates real numeric statistics; does not execute formulas.")
    Choice("Delimiter", separator, listOf(",", ";", "Tab")) { separator = it }
    Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !loading && !busy) { Text("Open CSV") }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotBlank()) Text(status)
    table?.let { current ->
        Text("${current.rows.size} rows • ${current.header.size} columns")
        Choice("Numeric column", "${column+1}. ${current.header[column]}", current.header.mapIndexed { i, h -> "${i+1}. $h" }) {
            column = it.substringBefore('.').toInt() - 1; result = ""
        }
        Button(onClick = {
            val stats = CsvAnalysis.summarize(current, column)
            val fmt: (java.math.BigDecimal?) -> String = { it?.let(Calculator::format) ?: "N/A" }
            result = "Column: ${current.header[column]}\nRows: ${current.rows.size}\nNumeric: ${stats.count}\nMissing: ${stats.missing}\nNon-numeric: ${stats.nonNumeric}\nSum: ${fmt(stats.sum)}\nMean: ${fmt(stats.mean)}\nMin: ${fmt(stats.min)}\nMax: ${fmt(stats.max)}\nMedian: ${fmt(stats.median)}"
        }) { Text("Calculate statistics") }
        if (result.isNotBlank()) {
            Text(result)
            TextButton(onClick = { onLocal(DocumentText("CSV calculated statistics", result)) }, enabled = !busy) { Text("Explain result in chat") }
        }
    }
}
