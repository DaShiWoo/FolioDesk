package com.example.domain

enum class WorkspaceFilter {
    ALL,
    MARKDOWN,
    CODE,
    PDF,
    WORD,
    SHEETS,
    SLIDES,
    BOOKS,
    FAVORITES
}

enum class DocumentFormat(
    val ext: String,
    val badgeLabel: String,
    val mimeType: String,
    val isBookCapable: Boolean = false,
    val isCodeFormat: Boolean = false
) {
    MARKDOWN("md", "MD", "text/markdown", isBookCapable = true),
    JSON("json", "JSON", "application/json", isCodeFormat = true),
    XML("xml", "XML", "application/xml", isCodeFormat = true),
    YAML("yaml", "YAML", "text/yaml", isCodeFormat = true),
    HTML("html", "HTML", "text/html", isBookCapable = true, isCodeFormat = true),
    CODE("code", "CODE", "text/plain", isCodeFormat = true),
    PDF("pdf", "PDF", "application/pdf", isBookCapable = true),
    DOCX("docx", "DOCX", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", isBookCapable = true),
    ODT("odt", "ODT", "application/vnd.oasis.opendocument.text", isBookCapable = true),
    RTF("rtf", "RTF", "application/rtf", isBookCapable = true),
    XLSX("xlsx", "XLSX", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    CSV("csv", "CSV", "text/csv"),
    PPTX("pptx", "PPTX", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    EPUB("epub", "EPUB", "application/epub+zip", isBookCapable = true),
    FB2("fb2", "FB2", "application/x-fictionbook+xml", isBookCapable = true),
    TXT("txt", "TXT", "text/plain", isBookCapable = true);

    fun matchesFilter(filter: WorkspaceFilter, isFavorite: Boolean): Boolean = when (filter) {
        WorkspaceFilter.ALL -> true
        WorkspaceFilter.MARKDOWN -> this == MARKDOWN
        WorkspaceFilter.CODE -> isCodeFormat
        WorkspaceFilter.PDF -> this == PDF
        WorkspaceFilter.WORD -> this in setOf(DOCX, ODT, RTF)
        WorkspaceFilter.SHEETS -> this in setOf(XLSX, CSV)
        WorkspaceFilter.SLIDES -> this == PPTX
        WorkspaceFilter.BOOKS -> this in setOf(EPUB, FB2) || isBookCapable
        WorkspaceFilter.FAVORITES -> isFavorite
    }

    companion object {
        private val CODE_EXTENSIONS = setOf(
            "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss",
            "sql", "sh", "bash", "zsh", "c", "h", "cpp", "hpp", "cs", "go", "rs",
            "php", "rb", "swift", "dart", "toml", "ini", "env", "properties", "gradle", "log"
        )

        fun fromFileName(fileName: String, contentHint: String? = null): DocumentFormat {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "md", "markdown", "mdx" -> MARKDOWN
                "json", "jsonl", "geojson" -> JSON
                "xml", "svg", "plist", "xhtml" -> XML
                "yaml", "yml" -> YAML
                "html", "htm" -> HTML
                "pdf" -> PDF
                "docx", "doc" -> DOCX
                "odt" -> ODT
                "rtf" -> RTF
                "xlsx", "xls" -> XLSX
                "csv", "tsv" -> CSV
                "pptx", "ppt" -> PPTX
                "epub" -> EPUB
                "fb2" -> FB2
                in CODE_EXTENSIONS -> CODE
                "txt" -> detectFromContent(contentHint) ?: TXT
                else -> detectFromContent(contentHint) ?: TXT
            }
        }

        private fun detectFromContent(content: String?): DocumentFormat? {
            if (content.isNullOrBlank()) return null
            val trimmed = content.trim()
            if ((trimmed.startsWith("{") && trimmed.endsWith("}")) ||
                (trimmed.startsWith("[") && trimmed.endsWith("]"))
            ) {
                return JSON
            }
            if (trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
                trimmed.startsWith("<html", ignoreCase = true)
            ) {
                return HTML
            }
            if (trimmed.startsWith("<?xml") || (trimmed.startsWith("<") && trimmed.contains("</"))) {
                return if (trimmed.contains("<FictionBook", ignoreCase = true)) FB2 else XML
            }
            if (trimmed.startsWith("#!/") ||
                Regex("\\b(fun |class |import |def |const |let |function |SELECT |CREATE TABLE )").containsMatchIn(trimmed.take(500))
            ) {
                return CODE
            }
            if (trimmed.contains("```") || Regex("^#{1,6}\\s+", RegexOption.MULTILINE).containsMatchIn(trimmed.take(600))) {
                return MARKDOWN
            }
            return null
        }

        fun fromId(name: String?): DocumentFormat =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: TXT
    }
}

enum class CodeLanguage(val label: String, val fenceTag: String) {
    JSON("JSON", "json"),
    XML("XML", "xml"),
    HTML("HTML", "html"),
    YAML("YAML", "yaml"),
    MARKDOWN("Markdown", "markdown"),
    KOTLIN("Kotlin", "kotlin"),
    JAVA("Java", "java"),
    PYTHON("Python", "python"),
    JAVASCRIPT("JavaScript", "javascript"),
    TYPESCRIPT("TypeScript", "typescript"),
    SQL("SQL", "sql"),
    BASH("Bash / Shell", "bash"),
    CSS("CSS", "css"),
    C_CPP("C / C++", "cpp"),
    GO("Go", "go"),
    RUST("Rust", "rust"),
    INI("INI / Config", "ini"),
    PLAIN("Plain Text", "text");

    companion object {
        fun detect(fileName: String, content: String): CodeLanguage {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            when (ext) {
                "json", "jsonl", "geojson" -> return JSON
                "xml", "svg", "xhtml", "plist" -> return XML
                "html", "htm" -> return HTML
                "yaml", "yml" -> return YAML
                "md", "markdown", "mdx" -> return MARKDOWN
                "kt", "kts" -> return KOTLIN
                "java" -> return JAVA
                "py" -> return PYTHON
                "js", "jsx", "mjs" -> return JAVASCRIPT
                "ts", "tsx" -> return TYPESCRIPT
                "sql" -> return SQL
                "sh", "bash", "zsh" -> return BASH
                "css", "scss" -> return CSS
                "c", "h", "cpp", "hpp", "cc" -> return C_CPP
                "go" -> return GO
                "rs" -> return RUST
                "ini", "env", "properties", "toml", "cfg" -> return INI
            }
            val sample = content.trim().take(1200)
            if (sample.isEmpty()) return PLAIN
            if ((sample.startsWith("{") && sample.endsWith("}")) ||
                (sample.startsWith("[") && sample.endsWith("]"))
            ) {
                if (sample.contains("\":") || sample.contains("\" :")) return JSON
            }
            if (sample.startsWith("<!DOCTYPE html", ignoreCase = true) || sample.contains("<html", ignoreCase = true)) {
                return HTML
            }
            if (sample.startsWith("<?xml") || (sample.startsWith("<") && sample.contains("</"))) return XML
            if (sample.startsWith("#!/")) return BASH
            if (Regex("\\b(fun\\s+\\w+|val\\s+\\w+|var\\s+\\w+|data class|suspend fun)\\b").containsMatchIn(sample)) return KOTLIN
            if (Regex("\\b(def\\s+\\w+\\(|elif\\b|import\\s+\\w+\\s+as\\b|print\\()").containsMatchIn(sample)) return PYTHON
            if (Regex("\\b(interface\\s+\\w+|type\\s+\\w+\\s*=|:\\s*(string|number|boolean))\\b").containsMatchIn(sample)) return TYPESCRIPT
            if (Regex("\\b(const\\s+\\w+|let\\s+\\w+|function\\s+\\w+|=>|console\\.log)\\b").containsMatchIn(sample)) return JAVASCRIPT
            if (Regex("\\b(SELECT\\s+.+\\s+FROM|CREATE\\s+TABLE|INSERT\\s+INTO|WHERE\\s+)\\b", RegexOption.IGNORE_CASE).containsMatchIn(sample)) return SQL
            if (Regex("\\b(public class|System\\.out\\.println|@Override)\\b").containsMatchIn(sample)) return JAVA
            if (Regex("\\b(fn\\s+main|let\\s+mut|impl\\s+\\w+)\\b").containsMatchIn(sample)) return RUST
            if (Regex("\\b(package\\s+main|func\\s+\\w+|fmt\\.Print)\\b").containsMatchIn(sample)) return GO
            if (Regex("^\\s*[\\w.-]+:\\s+.+$", RegexOption.MULTILINE).findAll(sample).count() >= 3 && !sample.contains(";")) return YAML
            if (Regex("^#{1,6}\\s+", RegexOption.MULTILINE).containsMatchIn(sample) || sample.contains("```")) return MARKDOWN
            return PLAIN
        }

        fun fromFenceTag(tag: String): CodeLanguage {
            val clean = tag.trim().lowercase()
            return when (clean) {
                "json", "jsonc" -> JSON
                "xml", "svg" -> XML
                "html", "htm" -> HTML
                "yaml", "yml" -> YAML
                "md", "markdown" -> MARKDOWN
                "kt", "kotlin" -> KOTLIN
                "java" -> JAVA
                "py", "python" -> PYTHON
                "js", "javascript", "jsx" -> JAVASCRIPT
                "ts", "typescript", "tsx" -> TYPESCRIPT
                "sql" -> SQL
                "sh", "bash", "shell", "zsh" -> BASH
                "css", "scss" -> CSS
                "c", "cpp", "c++", "h" -> C_CPP
                "go", "golang" -> GO
                "rs", "rust" -> RUST
                "ini", "toml", "env" -> INI
                else -> PLAIN
            }
        }
    }
}
