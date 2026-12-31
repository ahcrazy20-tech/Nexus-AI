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

    fun clear() {
        if (running) return
        history = emptyList()
        pendingPrompt = ""; answer = ""; status = ""
    }
    fun send(context: Context, spec: ModelSpec) {
        if (running || draft.isBlank()) return
        val prompt = draft.trim()
        draft = ""; pendingPrompt = prompt; answer = ""; status = ""; running = true
        task = viewModelScope.launch {
            try {
                LocalChat.generate(context.applicationContext, spec, history, prompt, thinking,
                    onStatus = { message -> withContext(Dispatchers.Main) { status = message } },
                    onText = { chunk -> withContext(Dispatchers.Main) { answer += chunk } })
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
        OutlinedTextField(value = state.draft, onValueChange = { if (it.length <= 6000) state.draft = it },
            label = { Text("Message") }, modifier = Modifier.fillMaxWidth(), enabled = !state.running)
        Row {
            if (state.running) Button(onClick = state::stop) { Text("Stop") }
            else Button(
                onClick = { models.find { it.id == state.selected }?.let { state.send(context, it) } },
                enabled = state.selected in models.map { it.id } && state.draft.isNotBlank()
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
