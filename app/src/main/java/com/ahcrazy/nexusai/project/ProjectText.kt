package com.ahcrazy.nexusai.project

import com.ahcrazy.nexusai.documents.DocumentText

data class SourceFile(val name: String, val content: String, val truncated: Boolean = false)

object ProjectText {
    private val extensions = setOf("kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "html", "css", "xml", "json", "yaml", "yml", "toml", "md", "txt", "sql", "bas", "vba", "cpp", "c", "h", "hpp", "rs", "go", "sh", "gradle", "properties")
    fun supported(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in extensions
    fun combine(files: List<SourceFile>): DocumentText {
        require(files.size in 1..16) { "Select 1–16 source files" }
        require(files.all { supported(it.name) }) { "Only supported text source files can be imported" }
        val output = StringBuilder()
        var truncated = false
        val perFile = 90_000 / files.size
        for ((index, file) in files.withIndex()) {
            val name = file.name.replace(Regex("[\\r\\n\\p{Cntrl}]"), "_").take(160)
            val snippet = file.content.take(perFile)
            truncated = truncated || file.truncated || snippet.length < file.content.length
            output.append("\n[File ").append(index + 1).append(": ").append(name).append("]\n")
            output.append(snippet)
            if (snippet.length < file.content.length || file.truncated) output.append("\n[File truncated]")
            output.append("\n[End file ").append(index + 1).append("]\n")
        }
        return DocumentText("Project (" + files.size + " source files)", output.toString(), truncated)
    }
}
