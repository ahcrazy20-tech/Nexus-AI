package com.ahcrazy.nexusai.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ahcrazy.nexusai.documents.DocumentText
import com.ahcrazy.nexusai.documents.DocumentReader
import com.ahcrazy.nexusai.documents.DocumentContext
import com.ahcrazy.nexusai.media.LocalImage
import com.ahcrazy.nexusai.media.LocalImageReader
import com.ahcrazy.nexusai.model.ModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class ChatState : ViewModel() {
    var selected by mutableStateOf<String?>(null)
    var history by mutableStateOf(listOf<ChatTurn>())
        private set
    var draft by mutableStateOf("")
    var answer by mutableStateOf("")
        private set
    var pendingPrompt by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set
    var running by mutableStateOf(false)
        private set
    var thinking by mutableStateOf(false)
    private var task: Job? = null
    var document by mutableStateOf<DocumentText?>(null)
        private set
    var image by mutableStateOf<LocalImage?>(null)
        private set
    var importing by mutableStateOf(false)
        private set

    fun attach(context: Context, uri: Uri, isImage: Boolean) {
        if (running || importing) return
        importing = true
        status = "Reading locally…"
        viewModelScope.launch {
            try {
                if (isImage) {
                    image = LocalImageReader.load(context.applicationContext, uri)
                    document = null
                } else {
                    document = DocumentReader.load(context.applicationContext, uri)
                    image = null
                }
                status = "Attachment ready"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Attachment failed" }
            finally { importing = false }
        }
    }
    fun detach() { if (!running && !importing) { document = null; image = null } }


    fun clear() {
        if (running) return
        history = emptyList()
        pendingPrompt = ""; answer = ""; status = ""
    }
    fun send(context: Context, spec: ModelSpec) {
        if (running || importing || draft.isBlank()) return
        val prompt = draft.trim()
        val selectedImage = image
        val modelPrompt = try {
            document?.let { DocumentContext.prompt(it, prompt) } ?: prompt
        } catch (e: Exception) { status = e.message ?: "Question too long"; return }
        draft = ""; pendingPrompt = prompt; answer = ""; status = ""; running = true
        task = viewModelScope.launch {
            try {
                LocalChat.generate(context.applicationContext, spec, history, modelPrompt, thinking,
                    onStatus = { message -> withContext(Dispatchers.Main) { status = message } },
                    onText = { chunk -> withContext(Dispatchers.Main) { answer += chunk } }, imageBytes = selectedImage?.jpeg)
                if (answer.isBlank()) error("Model returned no text")
                history = history + ChatTurn(prompt, answer)
                pendingPrompt = ""; answer = ""
                if (!status.startsWith("Context limit")) status = "Completed locally"
            } catch (cancelled: CancellationException) {
                status = "Stopped"; throw cancelled
            } catch (e: Exception) {
                status = e.message ?: "Local inference failed"
            } catch (e: LinkageError) {
                status = "Native runtime is unavailable for this device"
            } finally {
                running = false
            }
        }
    }
    fun stop() { task?.cancel() }
}

fun LazyListScope.chatPanel(
    context: Context, state: ChatState, models: List<ModelSpec>,
    onModels: () -> Unit
) {
    item {
        Text("Local chat", style = MaterialTheme.typography.headlineSmall)
        Text("Private, on-device responses • CPU baseline")
    }
    item {
        if (models.isEmpty()) {
            Button(onClick = onModels) { Text("Download a model") }
        } else {
            if (state.selected !in models.map { it.id } && !state.running) {
                LaunchedEffect(models) { state.selected = models.first().id }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                models.forEach { model ->
                    FilterChip(selected = state.selected == model.id,
                        onClick = { state.selected = model.id }, label = { Text(model.name) }, enabled = !state.running)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilterChip(selected = state.thinking, onClick = { state.thinking = !state.thinking },
                        label = { Text("Thinking mode") }, enabled = !state.running)
                    TextButton(onClick = state::clear, enabled = !state.running) { Text("New chat") }
                }
            }
        }
    }
    state.history.forEach { turn ->
        item { ChatBubble("You", turn.user) }
        item { ChatBubble("Nexus AI", turn.answer) }
    }
    if (state.pendingPrompt.isNotEmpty()) item { ChatBubble("You", state.pendingPrompt) }
    if (state.answer.isNotEmpty()) item { ChatBubble("Nexus AI", state.answer) }
    if (state.status.isNotEmpty()) item { Text(state.status, style = MaterialTheme.typography.bodySmall) }
    item {
        val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attach(context, it, false) }
        }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attach(context, it, true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { docPicker.launch(arrayOf("*/*")) }, enabled = !state.running && !state.importing) { Text("Document") }
            OutlinedButton(onClick = { imagePicker.launch(arrayOf("image/*")) }, enabled = !state.running && !state.importing) { Text("Image") }
        }
        state.document?.let { doc ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(doc.name, style = MaterialTheme.typography.titleSmall)
                    Text(if (doc.truncated) "Text extraction limited; local search uses excerpts." else "${doc.text.length} characters • local search")
                    Text(doc.text.take(300), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
                }
            }
        }
        state.image?.let { img ->
            Text(img.name + " • AI image analysis (not exact OCR)")
            TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
        }
        OutlinedTextField(value = state.draft, onValueChange = { if (it.length <= 6000) state.draft = it },
            label = { Text("Message") }, modifier = Modifier.fillMaxWidth(), enabled = !state.running)
        Row {
            if (state.running) Button(onClick = state::stop) { Text("Stop") }
            else Button(
                onClick = { models.find { it.id == state.selected }?.let { state.send(context, it) } },
                enabled = state.selected in models.map { it.id } && state.draft.isNotBlank() && !state.importing
            ) { Text("Send") }
        }
    }
}

@Composable
private fun ChatBubble(author: String, text: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(author, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(text)
        }
    }
}
