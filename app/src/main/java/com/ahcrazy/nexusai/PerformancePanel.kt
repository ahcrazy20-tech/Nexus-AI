package com.ahcrazy.nexusai

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ahcrazy.nexusai.chat.PerformanceLog

@Composable
fun PerformancePanel(context: Context, busy: Boolean) {
    val log = remember { PerformanceLog(context) }
    var threads by remember { mutableIntStateOf(log.threads) }
    var record by remember { mutableStateOf(log.latest()) }
    LaunchedEffect(busy) { if (!busy) record = log.latest() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Local performance", style = MaterialTheme.typography.titleLarge)
            Text("GGUF CPU threads")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(2, 4, 6, 8).forEach { n ->
                    FilterChip(selected = threads == n, onClick = { log.threads = n; threads = n }, enabled = !busy, label = { Text(n.toString()) })
                }
            }
            Text("Try the same model and prompt with different thread counts. This does not change LiteRT.")
            record?.let { r ->
                Text(r.model + " • " + r.runtime)
                if (r.threads > 0) Text("Threads used: " + r.threads)
                Text("First text: " + "%.2f s".format(java.util.Locale.US, r.firstTextMs / 1000.0))
                Text("Total generation request: " + "%.2f s".format(java.util.Locale.US, r.elapsedMs / 1000.0))
                r.native?.let { n ->
                    Text("Generated tokens: " + n.generatedTokens)
                    if (n.decodeMs > 0) Text("Measured decode rate: " + "%.2f tokens/s".format(java.util.Locale.US, n.generatedTokens * 1000.0 / n.decodeMs))
                    Text("Prefill: " + n.promptTokens + " tokens in " + n.prefillMs + " ms")
                } ?: Text("Output characters: " + r.outputChars + " (token count unavailable)")
                Text("RAM available before load: " + "%.2f GiB".format(java.util.Locale.US, r.availableRam / 1073741824.0))
            } ?: Text("Generate an answer first to see measurements.")
        }
    }
}
