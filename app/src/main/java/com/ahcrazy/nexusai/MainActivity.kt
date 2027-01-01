package com.ahcrazy.nexusai

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.*
import com.ahcrazy.nexusai.model.*
import com.ahcrazy.nexusai.chat.*
import com.ahcrazy.nexusai.project.ProjectWorkbench
import com.ahcrazy.nexusai.tools.ToolsHub
import androidx.lifecycle.viewmodel.compose.viewModel
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF82E3CD), onPrimary = Color(0xFF00382F),
                background = Color(0xFF10151E), surface = Color(0xFF19212D),
                surfaceVariant = Color(0xFF263244), onSurface = Color(0xFFEAF0F7))) {
                NexusHome(this) {
                    if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
}

private class Registry(context: Context) {
    private val prefs = context.getSharedPreferences("model_registry", Context.MODE_PRIVATE)
    fun load(): List<ModelSpec> {
        val arr = JSONArray(prefs.getString("specs", "[]") ?: "[]")
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val j = arr.getJSONObject(i)
                ModelSpec(j.getString("id"), j.getString("name"), j.getString("url"), j.getString("sha"), j.getLong("bytes"))
            }.getOrNull()
        }
    }
    fun save(items: List<ModelSpec>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)
            .put("url", it.url).put("sha", it.sha256).put("bytes", it.bytes)) }
        prefs.edit().putString("specs", arr.toString()).apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NexusHome(context: Context, askNotifications: () -> Unit) {
    val work = remember { WorkManager.getInstance(context) }
    val registry = remember { Registry(context) }
    val files = remember { ModelFiles(context) }
    var models by remember { mutableStateOf(builtInPacks + registry.load().filterNot { m -> (builtInPacks).any { it.id == m.id } }) }
    val chat: ChatState = viewModel()
    var add by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(0) }
    Scaffold(topBar = {
        TopAppBar(title = { Column {
            Text("Nexus AI", fontWeight = FontWeight.Bold)
            Text("Local AI • optional web research", style = MaterialTheme.typography.labelMedium)
        } })
    }, bottomBar = {
        NavigationBar {
            listOf("Chat", "Models", "Device", "Project", "Tools").forEachIndexed { i, text ->
                NavigationBarItem(selected = screen == i, onClick = { screen = i },
                    icon = { Text(listOf("◈", "▤", "◉", "⌘", "⚙")[i]) }, label = { Text(text) })
            }
        }
    }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 18.dp)) {
            when (screen) {
                0 -> {
                    chatPanel(context, chat, models.filter { (it.url.substringBefore('?').endsWith(".litertlm") || it.url.substringBefore('?').endsWith(".gguf")) &&
                        files.complete(it).exists() && files.complete(it).length() == it.bytes }) { screen = 1 }
                }
                1 -> {
                    item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Model library", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        Button(onClick = { add = true }) { Text("Add source") }
                    } }
                    item {
                        Text("Download only the capabilities you need. All packs are optional; model performance varies by device.")
                        Text("Free storage: " + formatBytes(files.root.usableSpace), style = MaterialTheme.typography.bodySmall)
                    }
                    PackGroup.entries.forEach { group ->
                        val choices = models.filter { packProfile(it).group == group }
                        if (choices.isNotEmpty()) {
                            item {
                                Text(group.title, style = MaterialTheme.typography.titleLarge)
                                Text(group.description, style = MaterialTheme.typography.bodySmall)
                            }
                            items(choices, key = { it.id }) { spec ->
                        ModelCard(context, spec, work, files, onStart = {
                            askNotifications()
                            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                                .setInputData(workDataOf("id" to spec.id, "name" to spec.name, "url" to spec.url,
                                    "sha" to spec.sha256, "bytes" to spec.bytes)).build()
                            work.enqueueUniqueWork("model-${spec.id}", ExistingWorkPolicy.KEEP, request)
                        })
                            }
                        }
                    }
                    item { Text("Planned model families", style = MaterialTheme.typography.titleLarge) }
                    items(plannedModels.filterNot { planned -> (verifiedCatalog + listOf(qwenAsrPack)).any { it.name.startsWith(planned.name) } }) { candidate ->
                        OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                            Text(candidate.name, fontWeight = FontWeight.SemiBold)
                            Text(candidate.purpose + " • " + candidate.runtime.name, style = MaterialTheme.typography.bodySmall)
                            Text("Awaiting verified artifact and compatibility test", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        } }
                    }
                }
                4 -> item {
                    ToolsHub(context, busy = chat.running || chat.importing,
                        onWeb = { q -> chat.detach(); chat.draft = q; chat.webEnabled = true; chat.searchLibrary = false; screen = 0 },
                        onLocal = { doc -> chat.chooseSaved(doc); chat.webEnabled = false; chat.searchLibrary = false; chat.draft = "Explain this calculated result."; screen = 0 })
                }
                3 -> item {
                    ProjectWorkbench(context, busy = chat.running || chat.importing, lastAnswer = chat.history.lastOrNull()?.answer,
                        onAttach = { doc -> chat.chooseSaved(doc); screen = 0 })
                }
                else -> {
                    item { Text("Device", style = MaterialTheme.typography.headlineSmall) }
                    item { PerformancePanel(context, busy = chat.running || chat.importing) }
                    item {
                        val am = context.getSystemService(android.app.ActivityManager::class.java)
                        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
                        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(Build.MANUFACTURER + " " + Build.MODEL, style = MaterialTheme.typography.titleLarge)
                            Text("Total RAM: " + formatBytes(info.totalMem))
                            Text("Available RAM: " + formatBytes(info.availMem))
                            Text("Free model storage: " + formatBytes(files.root.usableSpace))
                            Text("ABI: " + Build.SUPPORTED_ABIS.joinToString())
                        } }
                    }
                }
            }
        }
    }
    if (add) AddSourceDialog(onClose = { add = false }, onSave = { spec ->
        if (models.any { it.id == spec.id }) "Model ID already exists" else {
            models = models + spec
            registry.save(models.filterNot { m -> (builtInPacks).any { it.id == m.id } })
            add = false
            null
        }
    })
}

@Composable
private fun ModelCard(context: Context, spec: ModelSpec, work: WorkManager, files: ModelFiles, onStart: () -> Unit) {
    val flow = remember(spec.id) { work.getWorkInfosForUniqueWorkFlow("model-${spec.id}") }
    val infos by flow.collectAsState(initial = emptyList())
    val active = infos.firstOrNull { !it.state.isFinished }
    val last = active ?: infos.firstOrNull()
    val installed = files.complete(spec).exists() && files.complete(spec).length() == spec.bytes
    val bytes = last?.progress?.getLong("downloaded", 0) ?: 0
    val profile = packProfile(spec)
    val am = context.getSystemService(android.app.ActivityManager::class.java)
    val ram = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    val extracted = java.io.File(context.filesDir, "${spec.id}-runtime/.archive-sha256").isFile
    val spaceNeeded = remainingPackStorage(spec, files.partial(spec.id).length(), installed, extracted)
    val free = files.root.usableSpace
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(spec.name, style = MaterialTheme.typography.titleMedium)
            Text("Download: " + formatBytes(spec.bytes))
            profile.ramEstimate?.let {
                Text("Available RAM estimate: " + formatBytes(it), style = MaterialTheme.typography.bodySmall)
                if (ram.availMem < it) Text("Current available RAM is lower than this estimate", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (profile.extractionReserve > 0) Text("Additional extraction reserve: " + formatBytes(profile.extractionReserve), style = MaterialTheme.typography.bodySmall)
            if (free < spaceNeeded) Text("Free storage below required reserve", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Text(when {
                installed -> "Downloaded • checksum verified when published"
                last?.progress?.getBoolean("verifying", false) == true && active != null -> "Verifying SHA-256"
                active != null -> active.state.name
                last?.state == WorkInfo.State.FAILED -> last.outputData.getString("error") ?: "Download failed"
                else -> "Ready to download"
            }, style = MaterialTheme.typography.bodySmall)
            if (active != null) {
                LinearProgressIndicator(progress = { (bytes.toDouble() / spec.bytes).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { work.cancelUniqueWork("model-${spec.id}") }) { Text("Pause") }
            } else if (!installed) Button(onClick = onStart, enabled = free >= spaceNeeded) { Text("Download / resume") }
        }
    }
}

@Composable
private fun AddSourceDialog(onClose: () -> Unit, onSave: (ModelSpec) -> String?) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    var size by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Add verified artifact") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Use an exact HTTPS artifact URL, size, and publisher SHA-256.")
            OutlinedTextField(id, { id = it }, label = { Text("ID (letters, numbers, _)") }, singleLine = true)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(url, { url = it }, label = { Text("HTTPS URL") }, singleLine = true)
            OutlinedTextField(sha, { sha = it }, label = { Text("SHA-256") }, singleLine = true)
            OutlinedTextField(size, { size = it }, label = { Text("Exact bytes") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = {
        error = runCatching { onSave(ModelSpec(id.trim(), name.trim(), url.trim(), sha.trim(), size.toLong())) }
            .getOrElse { it.message ?: "Invalid source" }
    }) { Text("Save") } }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}
private fun formatBytes(bytes: Long): String = String.format(java.util.Locale.US, "%.2f GiB", bytes / 1073741824.0)
