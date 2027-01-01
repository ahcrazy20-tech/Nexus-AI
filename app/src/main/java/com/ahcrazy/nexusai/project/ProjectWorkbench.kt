package com.ahcrazy.nexusai.project

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ahcrazy.nexusai.documents.DocumentText
import com.ahcrazy.nexusai.documents.readBounded
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun importSources(context: Context, uris: List<Uri>): List<SourceFile> = withContext(Dispatchers.IO) {
    require(uris.size in 1..16) { "Select 1–16 source files" }
    uris.distinct().map { uri ->
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: error("Unable to read source filename")
        require(ProjectText.supported(name)) { "Unsupported file: " + name }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBounded(512 * 1024) }
            ?: error("Unable to open " + name)
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        require(!text.contains('\u0000')) { "Binary files are not supported" }
        SourceFile(name, text)
    }
}

@Composable
fun ProjectWorkbench(context: Context, busy: Boolean, lastAnswer: String?, onAttach: (DocumentText) -> Unit) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(emptyList<SourceFile>()) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                working = true
                try { files = importSources(context, uris); status = "Source files loaded locally" }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { status = e.message ?: "Import failed" }
                finally { working = false }
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && lastAnswer != null) scope.launch {
            working = true
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(lastAnswer.toByteArray(Charsets.UTF_8)) }
                        ?: error("Cannot write selected document")
                }
                status = "Answer exported"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = e.message ?: "Export failed" }
            finally { working = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Code workspace", style = MaterialTheme.typography.headlineSmall)
        Text("Review selected source files with your local model. Nothing is executed or changed automatically.")
        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy && !working) { Text("Select source files") }
        files.forEach { file -> Text(file.name + " • " + file.content.length + " characters") }
        if (files.isNotEmpty()) {
            Button(onClick = { onAttach(ProjectText.combine(files)) }, enabled = !busy && !working) { Text("Analyze in chat") }
            Text("The model receives relevant excerpts, not the entire project.")
        }
        Divider()
        Text("Export the last response", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { export.launch("nexus-response.txt") }, enabled = !busy && !working && !lastAnswer.isNullOrBlank()) { Text("Save as text file") }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}
