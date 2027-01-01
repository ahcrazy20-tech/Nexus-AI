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
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.ahcrazy.nexusai.memory.LocalMemory
import com.ahcrazy.nexusai.voice.OfflineRecognizer
import com.ahcrazy.nexusai.voice.OfflineSpeaker
import com.ahcrazy.nexusai.voice.QwenAsr
import com.ahcrazy.nexusai.voice.NeuralArabicVoice
import com.ahcrazy.nexusai.voice.MicCapture
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ahcrazy.nexusai.documents.DocumentText
import com.ahcrazy.nexusai.documents.DocumentReader
import com.ahcrazy.nexusai.documents.DocumentContext
import com.ahcrazy.nexusai.documents.LibraryRetrieval
import com.ahcrazy.nexusai.documents.LibraryHit
import com.ahcrazy.nexusai.tools.WebSearch
import com.ahcrazy.nexusai.tools.WebSource
import com.ahcrazy.nexusai.tools.WebSources
import com.ahcrazy.nexusai.tools.SearchSettings
import com.ahcrazy.nexusai.media.LocalImage
import com.ahcrazy.nexusai.media.LocalOcr
import com.ahcrazy.nexusai.media.LocalImageReader
import com.ahcrazy.nexusai.media.LocalAudio
import com.ahcrazy.nexusai.media.LocalVideo
import com.ahcrazy.nexusai.media.LocalMediaReader
import com.ahcrazy.nexusai.model.ModelSpec
import com.ahcrazy.nexusai.model.ModelRouter
import android.app.ActivityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class ChatState(application: Application) : AndroidViewModel(application) {
    private val memory = LocalMemory(application)
    var savedDocuments by mutableStateOf(listOf<Pair<Long, DocumentText>>())
        private set
    var memoryReady by mutableStateOf(false)
        private set
    var selected by mutableStateOf<String?>(null)
    var autoSelect by mutableStateOf(true)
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
    var webEnabled by mutableStateOf(false)
    var webHits by mutableStateOf(listOf<WebSource>())
        private set
    var searchLibrary by mutableStateOf(false)
    var libraryHits by mutableStateOf(listOf<LibraryHit>())
        private set
    var thinking by mutableStateOf(false)
    private var task: Job? = null
    private var speechTask: Job? = null
    private var micTask: Job? = null
    private val micActive = AtomicBoolean(false)
    var neuralRecording by mutableStateOf(false)
        private set
    var neuralSpeaking by mutableStateOf(false)
        private set
    init {
        viewModelScope.launch {
            try {
                history = withContext(Dispatchers.IO) { memory.recentTurns() }
                savedDocuments = withContext(Dispatchers.IO) { memory.documents() }
            } catch (e: Exception) { status = "Local memory unavailable" }
            finally { memoryReady = true }
        }
    }
    fun voiceStatus(message: String) { status = message }
    fun saveAttachment() {
        val doc = document ?: return
        viewModelScope.launch {
            try {
                savedDocuments = withContext(Dispatchers.IO) { memory.saveDocument(doc); memory.documents() }
                status = "Document saved locally"
            } catch (e: Exception) { status = e.message ?: "Save failed" }
        }
    }
    fun chooseSaved(doc: DocumentText) { if (!running && !importing) { document = doc; image = null; audio = null; video = null } }
    fun deleteSaved(id: Long) {
        viewModelScope.launch {
            try { savedDocuments = withContext(Dispatchers.IO) { memory.deleteDocument(id); memory.documents() } }
            catch (e: Exception) { status = e.message ?: "Delete failed" }
        }
    }

    var document by mutableStateOf<DocumentText?>(null)
        private set
    var image by mutableStateOf<LocalImage?>(null)
        private set
    var audio by mutableStateOf<LocalAudio?>(null)
        private set
    var video by mutableStateOf<LocalVideo?>(null)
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
                audio = null; video = null
                status = "Attachment ready"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Attachment failed" }
            finally { importing = false }
        }
    }
    fun ocr(context: Context, language: String, accuracy: Boolean) {
        val source = image ?: return
        if (running || importing) return
        importing = true
        status = "Recognizing text on device…"
        viewModelScope.launch {
            try {
                document = LocalOcr.extract(context.applicationContext, source, language, accuracy)
                image = null; audio = null; video = null
                status = "OCR complete; review extracted text"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "OCR failed" }
            catch (e: LinkageError) { status = "OCR runtime unavailable on this device" }
            finally { importing = false }
        }
    }
    fun startNeuralMic(context: Context) {
        if (running || importing || neuralRecording) return
        micActive.set(true); neuralRecording = true; importing = true
        status = "Recording locally; tap Finish or wait 30 seconds"
        micTask = viewModelScope.launch {
            try {
                val clip = MicCapture.record(context.applicationContext) { micActive.get() }
                neuralRecording = false
                status = "Transcribing microphone with Qwen3-ASR…"
                val text = QwenAsr.transcribe(context.applicationContext, clip)
                draft = text.take(6000)
                status = "Microphone transcript ready; review before sending"
            } catch (e: CancellationException) { status = "Recording canceled"; throw e }
            catch (e: Exception) { status = e.message ?: "Microphone transcription failed" }
            catch (e: LinkageError) { status = "Qwen3-ASR runtime unavailable" }
            finally { micActive.set(false); neuralRecording = false; importing = false }
        }
    }
    fun finishNeuralMic() { micActive.set(false) }
    fun cancelNeuralMic() { micActive.set(false); micTask?.cancel() }
    fun transcribeAudio(context: Context) {
        val clip = audio ?: return
        if (running || importing) return
        importing = true
        status = "Preparing local Qwen3-ASR model…"
        viewModelScope.launch {
            try {
                val text = QwenAsr.transcribe(context.applicationContext, clip)
                document = DocumentText(clip.name + " (transcript)", text, clip.clipLimited)
                audio = null; image = null; video = null
                status = "Transcription complete; review the text"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Transcription failed" }
            catch (e: LinkageError) { status = "Speech runtime unavailable on this device" }
            finally { importing = false }
        }
    }
    fun detach() { if (!running && !importing) { document = null; image = null; audio = null; video = null } }
    fun attachMedia(context: Context, uri: Uri, isVideo: Boolean) {
        if (running || importing) return
        importing = true
        status = "Decoding media locally…"
        viewModelScope.launch {
            try {
                if (isVideo) { video = LocalMediaReader.video(context.applicationContext, uri); audio = null }
                else { audio = LocalMediaReader.audio(context.applicationContext, uri); video = null }
                document = null; image = null
                status = "Media ready"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Media import failed" }
            finally { importing = false }
        }
    }


    fun clear() {
        if (running) return
        if (!memoryReady) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { memory.clearTurns() }
                history = emptyList()
                pendingPrompt = ""; answer = ""; status = ""
            } catch (e: Exception) { status = "Could not clear local history" }
        }
    }
    fun send(context: Context, spec: ModelSpec) {
        if (running || importing || !memoryReady || draft.isBlank()) return
        val prompt = draft.trim()
        val selectedImage = image
        val selectedVideo = video
        val selectedAudio = audio
        val librarySnapshot = if (searchLibrary && document == null && selectedImage == null && selectedVideo == null && selectedAudio == null) savedDocuments.toList() else null
        val useWeb = webEnabled
        if (useWeb && (document != null || selectedImage != null || selectedAudio != null || selectedVideo != null)) {
            status = "Remove attachment or disable web search; private attachments are not sent"; return
        }
        if (useWeb && prompt.length > 600) { status = "Web query must be 600 characters or fewer"; return }
        if (librarySnapshot != null && prompt.length > 3000) { status = "Memory search question is too long"; return }
        val modelPrompt = try {
            document?.let { DocumentContext.prompt(it, prompt) }
                ?: selectedVideo?.let { ("Analyze only these ${it.frames} sampled video stills, not the entire video or audio. " + prompt).take(6000) }
                ?: selectedAudio?.let { ("Analyze only the attached ${"%.1f".format(java.util.Locale.US, it.seconds)} seconds of audio. " + prompt).take(6000) }
                ?: prompt
        } catch (e: Exception) { status = e.message ?: "Question too long"; return }
        draft = ""; pendingPrompt = prompt; answer = ""; status = ""; libraryHits = emptyList(); webHits = emptyList(); running = true
        task = viewModelScope.launch {
            try {
                val effectivePrompt = if (useWeb) {
                    status = "Retrieving web sources…"
                    val settings = SearchSettings(context.applicationContext)
                    val provider = settings.provider
                    val key = withContext(Dispatchers.IO) { settings.readKey(provider) }
                    webHits = WebSearch.search(provider, prompt, key)
                    WebSearch.ground(prompt, webHits, provider)
                } else if (librarySnapshot != null) {
                    status = "Searching saved documents locally…"
                    libraryHits = withContext(Dispatchers.Default) { LibraryRetrieval.search(librarySnapshot, prompt, 2) }
                    LibraryRetrieval.prompt(prompt, libraryHits)
                } else modelPrompt
                LocalChat.generate(context.applicationContext, spec, history, effectivePrompt, thinking,
                    onStatus = { message -> withContext(Dispatchers.Main) { status = message } },
                    onText = { chunk -> withContext(Dispatchers.Main) { answer += chunk } }, imageBytes = selectedImage?.jpeg ?: selectedVideo?.jpg, audioBytes = selectedAudio?.wav)
                if (answer.isBlank()) error("Model returned no text")
                val sourceList = if (webHits.isEmpty()) "" else webHits.mapIndexed { i, source -> "[Web ${i+1}] ${source.title} — ${source.url}" }.joinToString("\n", prefix = "\n\nSources:\n")
                val turn = ChatTurn(prompt, answer + sourceList)
                history = (history + turn).takeLast(100)
                try { withContext(Dispatchers.IO) { memory.addTurn(turn) } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { status = "Answer generated; local history save failed" }
                pendingPrompt = ""; answer = ""
                if (!status.startsWith("Context limit") && !status.contains("save failed")) status = if (useWeb) "Web retrieval + local answer completed" else "Completed locally"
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
    fun speakNeural(context: Context) {
        val answer = history.lastOrNull()?.answer ?: return
        if (running || importing || neuralSpeaking) return
        neuralSpeaking = true; importing = true
        status = "Loading Arabic neural voice…"
        speechTask = viewModelScope.launch {
            try {
                NeuralArabicVoice.speak(context.applicationContext, answer)
                status = if (answer.length > 800) "Spoke first 800 characters" else "Neural speech complete"
            } catch (e: CancellationException) { status = "Speech stopped"; throw e }
            catch (e: Exception) { status = e.message ?: "Neural speech failed" }
            catch (e: LinkageError) { status = "Neural speech runtime unavailable" }
            finally { neuralSpeaking = false; importing = false }
        }
    }
    fun stopSpeech() { speechTask?.cancel() }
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
                FilterChip(selected = state.autoSelect, onClick = { state.autoSelect = !state.autoSelect },
                    label = { Text("Smart model choice") }, enabled = !state.running)
                models.forEach { model ->
                    FilterChip(selected = !state.autoSelect && state.selected == model.id,
                        onClick = { state.selected = model.id; state.autoSelect = false }, label = { Text(model.name) }, enabled = !state.running)
                }
                FilterChip(selected = state.webEnabled, onClick = { state.webEnabled = !state.webEnabled; if (state.webEnabled) state.searchLibrary = false }, enabled = !state.running, label = { Text("Web search") })
                if (state.webEnabled) Text("Sends only question to selected search provider; answer generated on device.", style = MaterialTheme.typography.bodySmall)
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
    if (state.webHits.isNotEmpty()) item { WebSources(state.webHits) }
    item {
        val recognizer = remember { OfflineRecognizer(context, { state.draft = it.take(6000) }, state::voiceStatus) }
        val speaker = remember { OfflineSpeaker(context, state::voiceStatus) }
        DisposableEffect(recognizer, speaker) { onDispose { recognizer.close(); speaker.close() } }
        val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) recognizer.start() else state.voiceStatus("Microphone permission denied")
        }
        val neuralMicPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) state.startNeuralMic(context) else state.voiceStatus("Microphone permission denied")
        }
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) state.cancelNeuralMic() }
            lifecycle?.addObserver(observer)
            onDispose { lifecycle?.removeObserver(observer); state.cancelNeuralMic() }
        }
        val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attach(context, it, false) }
        }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attach(context, it, true) }
        }
        val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attachMedia(context, it, false) }
        }
        val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { state.attachMedia(context, it, true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { docPicker.launch(arrayOf("*/*")) }, enabled = !state.running && !state.importing) { Text("Document") }
            OutlinedButton(onClick = { imagePicker.launch(arrayOf("image/*")) }, enabled = !state.running && !state.importing) { Text("Image") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { audioPicker.launch(arrayOf("audio/*", "video/*")) }, enabled = !state.running && !state.importing) { Text("Audio clip") }
            OutlinedButton(onClick = { videoPicker.launch(arrayOf("video/*")) }, enabled = !state.running && !state.importing) { Text("Video stills") }
        }
        state.audio?.let { clip ->
            Text(clip.name + " • " + "%.1f s".format(java.util.Locale.US, clip.seconds) + if (clip.clipLimited) " • first 30 seconds only" else "")
            TextButton(onClick = { state.transcribeAudio(context) }, enabled = !state.running && !state.importing) { Text("Transcribe with Qwen3-ASR") }
            TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
        }
        state.video?.let { clip ->
            Text(clip.name + " • ${clip.frames} sampled stills; no audio")
            TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
        }
        state.document?.let { doc ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(doc.name, style = MaterialTheme.typography.titleSmall)
                    Text(if (doc.truncated) "Text extraction limited; local search uses excerpts." else "${doc.text.length} characters • local search")
                    Text(doc.text.take(300), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = state::saveAttachment, enabled = !state.running && !state.importing && state.memoryReady) { Text("Save to memory") }
                        TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
                    }
                }
            }
        }
        state.image?.let { img ->
            Text(img.name + " • AI image analysis or OCR")
            var ocrLanguage by remember { mutableStateOf("ara+eng") }
            var accuracyOcr by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("ara" to "Arabic", "eng" to "English", "ara+eng" to "Both").forEach { (code, label) ->
                    FilterChip(selected = ocrLanguage == code, onClick = { ocrLanguage = code },
                        enabled = !state.running && !state.importing, label = { Text(label) })
                }
            }
            FilterChip(selected = accuracyOcr, onClick = { accuracyOcr = !accuracyOcr },
                enabled = !state.running && !state.importing, label = { Text("Accuracy OCR (experimental)") })
            Text(if (accuracyOcr) "Uses selected tessdata_best language pack; Arabic quality not yet validated on device." else "Uses selected fast OCR language pack.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { state.ocr(context, ocrLanguage, accuracyOcr) }, enabled = !state.running && !state.importing) { Text("Extract text locally") }
            TextButton(onClick = state::detach, enabled = !state.running && !state.importing) { Text("Remove") }
        }
        if (state.savedDocuments.isNotEmpty()) {
            FilterChip(selected = state.searchLibrary, onClick = { state.searchLibrary = !state.searchLibrary; if (state.searchLibrary) state.webEnabled = false }, enabled = !state.running, label = { Text("Search saved library") })
            if (state.searchLibrary) Text("Searches relevant saved documents when no attachment is selected.", style = MaterialTheme.typography.bodySmall)
            if (state.libraryHits.isNotEmpty()) {
                Text("Sources for last query", style = MaterialTheme.typography.titleSmall)
                state.libraryHits.forEachIndexed { index, hit -> Text("${index + 1}. ${hit.name} — excerpt ${hit.excerpt}", style = MaterialTheme.typography.bodySmall) }
            }
            var showSaved by remember { mutableStateOf(false) }
            TextButton(onClick = { showSaved = !showSaved }) { Text("Saved documents (${state.savedDocuments.size})") }
            if (showSaved) state.savedDocuments.forEach { (id, doc) ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { state.chooseSaved(doc) }, enabled = !state.running && !state.importing, modifier = Modifier.weight(1f)) { Text(doc.name) }
                    TextButton(onClick = { state.deleteSaved(id) }) { Text("Delete") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) recognizer.start()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }, enabled = !state.running && !state.importing) { Text("Arabic mic") }
            OutlinedButton(onClick = {
                val answer = state.history.lastOrNull()?.answer ?: return@OutlinedButton
                speaker.speak(answer, if (answer.any { it in '\u0600'..'\u06FF' }) "ar" else "en")
            }, enabled = state.history.isNotEmpty() && !state.neuralSpeaking) { Text("Read answer") }
            TextButton(onClick = { speaker.stop(); state.stopSpeech() }) { Text("Stop audio") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.neuralRecording) Button(onClick = state::finishNeuralMic) { Text("Finish neural recording") }
            else OutlinedButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) state.startNeuralMic(context)
                else neuralMicPermission.launch(Manifest.permission.RECORD_AUDIO)
            }, enabled = !state.running && !state.importing) { Text("Neural mic (Qwen3)") }
        }
        OutlinedButton(onClick = { speaker.stop(); state.speakNeural(context) }, enabled = state.history.isNotEmpty() && !state.running && !state.importing) { Text("Neural Arabic voice") }
        OutlinedTextField(value = state.draft, onValueChange = { if (it.length <= 6000) state.draft = it },
            label = { Text("Message") }, modifier = Modifier.fillMaxWidth(), enabled = !state.running)
        Row {
            if (state.running) Button(onClick = state::stop) { Text("Stop") }
            else Button(
                onClick = {
                    val chosen = if (state.autoSelect) {
                        val manager = context.getSystemService(ActivityManager::class.java)
                        val ram = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
                        val media = state.image != null || state.video != null || state.audio != null
                        val eligible = models.filter { !media || it.url.substringBefore('?').endsWith(".litertlm") }
                        if (ram.lowMemory) null else ModelRouter.choose(eligible, ram.availMem, state.thinking,
                            media || state.document != null)
                    } else models.find { it.id == state.selected }
                    if (chosen == null) state.voiceStatus("No installed model fits current available memory")
                    else state.send(context, chosen)
                },
                enabled = (state.autoSelect && models.isNotEmpty() || state.selected in models.map { it.id }) && state.draft.isNotBlank() && !state.importing && state.memoryReady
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
