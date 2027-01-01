package com.ahcrazy.nexusai.tools

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WebSources(sources: List<WebSource>) {
    val uriHandler = LocalUriHandler.current
    if (sources.isEmpty()) return
    Text("Verified search result links", style = MaterialTheme.typography.titleSmall)
    sources.forEachIndexed { i, source ->
        TextButton(onClick = { if (WebSearch.safeUrl(source.url)) runCatching { uriHandler.openUri(source.url) } }) { Text("[Web ${i+1}] ${source.title}") }
    }
}

@Composable
fun WebToolsPanel(context: Context, busy: Boolean, onUse: (String) -> Unit) {
    val settings = remember { SearchSettings(context) }
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(settings.provider) }
    var secret by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(settings.hasKey(provider)) }
    var query by remember { mutableStateOf("") }
    var sources by remember { mutableStateOf(emptyList<WebSource>()) }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Web research", style = MaterialTheme.typography.headlineSmall)
        Text("Only the search query is sent to the selected online provider. Your model, chat history and attachments stay local.")
        SearchProvider.entries.forEach { p ->
            FilterChip(selected = p == provider, onClick = { provider = p; settings.provider = p; hasKey = settings.hasKey(p); secret = ""; sources = emptyList(); status = "" },
                enabled = !working && !busy, label = { Text(p.label) })
        }
        if (provider != SearchProvider.WIKIPEDIA) {
            Text(if (hasKey) "API key stored with Android Keystore" else "A provider API key is required")
            OutlinedTextField(value = secret, onValueChange = { secret = it.take(500) }, visualTransformation = PasswordVisualTransformation(),
                label = { Text("API key") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !working)
            Row {
                Button(onClick = { try { settings.saveKey(provider, secret.trim()); secret = ""; hasKey = true; status = "Key saved securely" }
                    catch(e: Exception) { status = "Could not store key; check format and device security" } }, enabled = secret.isNotBlank() && !working) { Text("Save key") }
                TextButton(onClick = { settings.clearKey(provider); hasKey = false; secret = ""; status = "Key removed" }, enabled = hasKey && !working) { Text("Remove") }
            }
        } else Text("Wikipedia lookup is free and does not cover the full web or guarantee current data.")
        OutlinedTextField(value = query, onValueChange = { query = it.take(600) }, label = { Text("Search query") }, modifier = Modifier.fillMaxWidth(), enabled = !working)
        Button(onClick = {
            val chosen = provider
            val q = query
            scope.launch {
                working = true; status = ""; sources = emptyList()
                try {
                    val k = withContext(Dispatchers.IO) { settings.readKey(chosen) }
                    sources = WebSearch.search(chosen, q, k); status = "Search completed"
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { status = e.message?.take(200) ?: "Search failed" }
                finally { working = false }
            }
        }, enabled = !working && !busy && query.isNotBlank() && (provider == SearchProvider.WIKIPEDIA || hasKey)) { Text("Search internet") }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status)
        WebSources(sources)
        sources.forEach { Text(it.excerpt.take(350), style = MaterialTheme.typography.bodySmall) }
        if (sources.isNotEmpty()) OutlinedButton(onClick = { onUse(query) }, enabled = !busy && !working) { Text("Ask local model about this query") }
    }
}
