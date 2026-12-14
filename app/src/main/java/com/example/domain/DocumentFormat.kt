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
    DOC("doc", "DOC", "application/msword", isBookCapable = true),
    ODT("odt", "ODT", "application/vnd.oasis.opendocument.text", isBookCapable = true),
    RTF("rtf", "RTF", "application/rtf", isBookCapable = true),
    XLSX("xlsx", "XLSX", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    XLS("xls", "XLS", "application/vnd.ms-excel"),
    ODS("ods", "ODS", "application/vnd.oasis.opendocument.spreadsheet"),
    CSV("csv", "CSV", "text/csv"),
    PPTX("pptx", "PPTX", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    PPT("ppt", "PPT", "application/vnd.ms-powerpoint"),
    EPUB("epub", "EPUB", "application/epub+zip", isBookCapable = true),
    FB2("fb2", "FB2", "application/x-fictionbook+xml", isBookCapable = true),
    MOBI("mobi", "MOBI", "application/x-mobipocket-ebook", isBookCapable = true),
    DJVU("djvu", "DJVU", "image/vnd.djvu", isBookCapable = true),
    CBZ("cbz", "CBZ", "application/vnd.comicbook+zip", isBookCapable = true),
    TXT("txt", "TXT", "text/plain", isBookCapable = true);

    fun matchesFilter(filter: WorkspaceFilter, isFavorite: Boolean): Boolean = when (filter) {
        WorkspaceFilter.ALL -> true
        WorkspaceFilter.MARKDOWN -> this == MARKDOWN
        WorkspaceFilter.CODE -> isCodeFormat
        WorkspaceFilter.PDF -> this == PDF
        WorkspaceFilter.WORD -> this in setOf(DOCX, DOC, ODT, RTF)
        WorkspaceFilter.SHEETS -> this in setOf(XLSX, XLS, ODS, CSV)
        WorkspaceFilter.SLIDES -> this in setOf(PPTX, PPT)
        WorkspaceFilter.BOOKS -> this in setOf(EPUB, FB2, MOBI, DJVU, CBZ) || isBookCapable
        WorkspaceFilter.FAVORITES -> isFavorite
    }

    companion object {
        private val CODE_EXTENSIONS = setOf(
            "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss",
            "sql", "sh", "bash", "zsh", "c", "h", "cpp", "hpp", "cs", "go", "rs",
            "php", "rb", "swift", "dart", "toml", "ini", "env", "properties", "gradle", "log"
        )

        fun fromFileName(fileName: String, contentHint: String? = null, mimeTypeHint: String? = null): DocumentFormat {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val byExt = when (ext) {
                "md", "markdown", "mdx" -> MARKDOWN
                "json", "jsonl", "geojson" -> JSON
                "xml", "svg", "plist", "xhtml" -> XML
                "yaml", "yml" -> YAML
                "html", "htm" -> HTML
                "pdf" -> PDF
                "docx" -> DOCX
                "doc" -> DOC
                "odt" -> ODT
                "rtf" -> RTF
                "xlsx", "xlsm" -> XLSX
                "xls" -> XLS
                "ods" -> ODS
                "csv", "tsv" -> CSV
                "pptx" -> PPTX
                "ppt" -> PPT
                "epub" -> EPUB
                "fb2" -> FB2
                "mobi", "prc", "azw", "azw3" -> MOBI
                "djvu", "djv" -> DJVU
                "cbz" -> CBZ
                in CODE_EXTENSIONS -> CODE
                "txt" -> detectFromContent(contentHint) ?: TXT
                else -> null
            }
            if (byExt != null) return byExt
            fromMimeType(mimeTypeHint)?.let { return it }
            return detectFromContent(contentHint) ?: TXT
        }

        fun fromMimeType(mimeType: String?): DocumentFormat? {
            val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            if (mime.isEmpty()) return null
            return when (mime) {
                "application/pdf" -> PDF
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> DOCX
                "application/msword" -> DOC
                "application/vnd.oasis.opendocument.text" -> ODT
                "application/rtf", "text/rtf" -> RTF
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> XLSX
                "application/vnd.ms-excel" -> XLS
                "application/vnd.oasis.opendocument.spreadsheet" -> ODS
                "text/csv", "text/comma-separated-values", "application/csv", "text/tab-separated-values" -> CSV
                "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> PPTX
                "application/vnd.ms-powerpoint" -> PPT
                "application/epub+zip" -> EPUB
                "application/x-fictionbook+xml", "application/fb2+xml" -> FB2
                "application/x-mobipocket-ebook" -> MOBI
                "image/vnd.djvu", "image/x-djvu" -> DJVU
                "application/vnd.comicbook+zip", "application/x-cbz" -> CBZ
                "text/markdown" -> MARKDOWN
                "application/json" -> JSON
                "text/html" -> HTML
                "application/xml", "text/xml" -> XML
                "application/yaml", "application/x-yaml", "text/yaml" -> YAML
                else -> null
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
