package com.example.engine

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.domain.CodeLanguage
import com.example.ui.theme.SyntaxColors
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

data class SyntaxValidationResult(
    val isValid: Boolean,
    val message: String,
    val stats: String = ""
)

data class JsonTreeNode(
    val path: String,
    val key: String,
    val typeLabel: String,
    val preview: String,
    val rawValue: String,
    val depth: Int,
    val isContainer: Boolean,
    val children: List<JsonTreeNode> = emptyList()
)

object CodeSyntaxEngine {

    private val KEYWORD_MAP: Map<CodeLanguage, Set<String>> = mapOf(
        CodeLanguage.JSON to setOf("true", "false", "null"),
        CodeLanguage.YAML to setOf("true", "false", "null", "yes", "no", "on", "off"),
        CodeLanguage.KOTLIN to setOf(
            "package", "import", "class", "interface", "object", "fun", "val", "var", "data",
            "sealed", "enum", "override", "private", "public", "internal", "protected", "return",
            "if", "else", "when", "for", "while", "do", "try", "catch", "finally", "throw",
            "suspend", "companion", "init", "this", "super", "true", "false", "null", "in", "is", "as"
        ),
        CodeLanguage.JAVA to setOf(
            "package", "import", "class", "interface", "extends", "implements", "public", "private",
            "protected", "static", "final", "void", "return", "if", "else", "switch", "case",
            "for", "while", "try", "catch", "finally", "new", "this", "super", "true", "false", "null"
        ),
        CodeLanguage.PYTHON to setOf(
            "def", "class", "import", "from", "as", "return", "if", "elif", "else", "for", "while",
            "in", "not", "and", "or", "try", "except", "finally", "with", "yield", "lambda",
            "pass", "break", "continue", "async", "await", "True", "False", "None"
        ),
        CodeLanguage.JAVASCRIPT to setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "switch",
            "case", "break", "continue", "class", "extends", "new", "this", "import", "export",
            "default", "from", "async", "await", "try", "catch", "throw", "true", "false", "null", "undefined"
        ),
        CodeLanguage.TYPESCRIPT to setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "interface",
            "type", "enum", "class", "implements", "extends", "public", "private", "readonly",
            "import", "export", "default", "from", "async", "await", "as", "true", "false", "null", "undefined"
        ),
        CodeLanguage.SQL to setOf(
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
            "CREATE", "TABLE", "ALTER", "DROP", "JOIN", "LEFT", "RIGHT", "INNER", "ON", "GROUP",
            "BY", "ORDER", "ASC", "DESC", "LIMIT", "AND", "OR", "NOT", "NULL", "AS", "DISTINCT", "COUNT"
        ),
        CodeLanguage.BASH to setOf(
            "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac",
            "function", "export", "local", "return", "echo", "exit", "true", "false", "cd", "grep", "awk", "sed"
        ),
        CodeLanguage.C_CPP to setOf(
            "int", "long", "double", "float", "char", "void", "bool", "const", "auto", "struct",
            "class", "namespace", "using", "return", "if", "else", "for", "while", "switch",
            "case", "break", "public", "private", "virtual", "override", "nullptr", "true", "false"
        ),
        CodeLanguage.GO to setOf(
            "package", "import", "func", "type", "struct", "interface", "var", "const", "return",
            "if", "else", "for", "range", "switch", "case", "go", "defer", "chan", "select", "nil", "true", "false"
        ),
        CodeLanguage.RUST to setOf(
            "fn", "let", "mut", "pub", "struct", "enum", "impl", "trait", "use", "mod", "match",
            "if", "else", "for", "in", "while", "loop", "return", "async", "await", "Some", "None", "Ok", "Err", "true", "false"
        ),
        CodeLanguage.CSS to setOf(
            "display", "flex", "grid", "color", "background", "margin", "padding", "border",
            "font-size", "font-family", "position", "width", "height", "important", "media"
        )
    )

    private val TOKEN_REGEX = Regex(
        """(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*|--[^\n]*|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`|</?[\w:-]+|/?\>|@\w+|\b\d+(?:\.\d+)?(?:[eE][+-]?\d+)?\b|\b[A-Za-z_][\w-]*\b(?=\s*:)|\b[A-Za-z_]\w*\b|[{}()\[\]:;,=<>+\-*/&|!])"""
    )

    fun highlight(code: String, language: CodeLanguage, colors: SyntaxColors): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        if (language == CodeLanguage.PLAIN) return AnnotatedString(code)
        // Guard very large files to keep 60fps UI snappy
        val safeHighlightLimit = 35_000
        val head = if (code.length > safeHighlightLimit) code.substring(0, safeHighlightLimit) else code
        val tail = if (code.length > safeHighlightLimit) code.substring(safeHighlightLimit) else ""

        val keywords = KEYWORD_MAP[language].orEmpty()
        val sqlIgnoreCase = language == CodeLanguage.SQL

        return buildAnnotatedString {
            append(head)
            for (match in TOKEN_REGEX.findAll(head)) {
                val token = match.value
                val start = match.range.first
                val end = match.range.last + 1

                val style: SpanStyle? = when {
                    // Comments
                    token.startsWith("//") || token.startsWith("/*") ||
                        (token.startsWith("#") && language in setOf(CodeLanguage.PYTHON, CodeLanguage.BASH, CodeLanguage.YAML, CodeLanguage.INI)) ||
                        (token.startsWith("--") && language == CodeLanguage.SQL) ->
                        SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic)

                    // Strings & JSON property keys
                    token.startsWith("\"") || token.startsWith("'") || token.startsWith("`") -> {
                        val afterIdx = end
                        val nextNonSpace = head.indexOfFirstFrom(afterIdx) { !it.isWhitespace() }
                        val isJsonKey = (language == CodeLanguage.JSON || language == CodeLanguage.JAVASCRIPT || language == CodeLanguage.TYPESCRIPT) &&
                            nextNonSpace != -1 && head[nextNonSpace] == ':'
                        if (isJsonKey) {
                            SpanStyle(color = colors.propertyKey, fontWeight = FontWeight.SemiBold)
                        } else {
                            SpanStyle(color = colors.string)
                        }
                    }

                    // XML / HTML tags
                    (token.startsWith("<") || token == ">" || token == "/>") &&
                        (language == CodeLanguage.XML || language == CodeLanguage.HTML) ->
                        SpanStyle(color = colors.typeOrTag, fontWeight = FontWeight.SemiBold)

                    // Annotations
                    token.startsWith("@") ->
                        SpanStyle(color = colors.typeOrTag)

                    // Numbers
                    token[0].isDigit() ->
                        SpanStyle(color = colors.number)

                    // Punctuation
                    token.length == 1 && token[0] in "{}()[]:;,=<>+-*/&|!" ->
                        SpanStyle(color = colors.punctuation)

                    // YAML / CSS / INI keys before ':'
                    (language == CodeLanguage.YAML || language == CodeLanguage.CSS || language == CodeLanguage.INI) &&
                        end < head.length && head[end] == ':' ->
                        SpanStyle(color = colors.propertyKey, fontWeight = FontWeight.SemiBold)

                    // Keywords
                    (sqlIgnoreCase && token.uppercase() in keywords) || token in keywords ->
                        SpanStyle(color = colors.keyword, fontWeight = FontWeight.SemiBold)

                    // PascalCase Type names
                    token[0].isUpperCase() && token.length > 1 && token.any { it.isLowerCase() } ->
                        SpanStyle(color = colors.typeOrTag)

                    else -> null
                }

                if (style != null) {
                    addStyle(style, start, end)
                }
            }
            if (tail.isNotEmpty()) append(tail)
        }
    }

    private fun String.indexOfFirstFrom(startIndex: Int, predicate: (Char) -> Boolean): Int {
        for (i in startIndex until length) {
            if (predicate(this[i])) return i
        }
        return -1
    }

    fun formatCode(content: String, language: CodeLanguage): Result<String> = runCatching {
        when (language) {
            CodeLanguage.JSON -> {
                val parsed = JSONTokener(content.trim()).nextValue()
                when (parsed) {
                    is JSONObject -> parsed.toString(2)
                    is JSONArray -> parsed.toString(2)
                    else -> error("Root JSON must be an object or array")
                }
            }
            CodeLanguage.XML, CodeLanguage.HTML -> prettyPrintXml(content)
            else -> normalizeIndentation(content)
        }
    }

    fun minifyCode(content: String, language: CodeLanguage): Result<String> = runCatching {
        when (language) {
            CodeLanguage.JSON -> {
                val parsed = JSONTokener(content.trim()).nextValue()
                when (parsed) {
                    is JSONObject -> parsed.toString()
                    is JSONArray -> parsed.toString()
                    else -> content.trim()
                }
            }
            CodeLanguage.XML, CodeLanguage.HTML -> content.replace(Regex(">\\s+<"), "><").trim()
            else -> content.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        }
    }

    fun validate(content: String, language: CodeLanguage, isUk: Boolean): SyntaxValidationResult {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return SyntaxValidationResult(
                isValid = true,
                message = if (isUk) "Файл порожній" else "File is empty"
            )
        }
        return when (language) {
            CodeLanguage.JSON -> {
                try {
                    val parsed = JSONTokener(trimmed).nextValue()
                    val stats = when (parsed) {
                        is JSONObject -> if (isUk) "Об’єкт: ${parsed.length()} ключів" else "Object: ${parsed.length()} keys"
                        is JSONArray -> if (isUk) "Масив: ${parsed.length()} елементів" else "Array: ${parsed.length()} items"
                        else -> "JSON"
                    }
                    SyntaxValidationResult(
                        isValid = true,
                        message = if (isUk) "JSON валідний" else "Valid JSON",
                        stats = stats
                    )
                } catch (e: Exception) {
                    SyntaxValidationResult(false, e.localizedMessage ?: "Invalid JSON")
                }
            }
            CodeLanguage.XML -> {
                try {
                    val factory = XmlPullParserFactory.newInstance()
                    val parser = factory.newPullParser()
                    parser.setInput(StringReader(trimmed))
                    var tags = 0
                    while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                        if (parser.eventType == XmlPullParser.START_TAG) tags++
                        parser.next()
                    }
                    SyntaxValidationResult(
                        isValid = true,
                        message = if (isUk) "XML валідний ($tags тегів)" else "Valid XML ($tags tags)"
                    )
                } catch (e: Exception) {
                    SyntaxValidationResult(false, e.localizedMessage ?: "Invalid XML")
                }
            }
            else -> {
                val balanceError = checkBracketBalance(content)
                if (balanceError == null) {
                    SyntaxValidationResult(
                        isValid = true,
                        message = if (isUk) "Дужки та структура збалансовані" else "Brackets & structure balanced"
                    )
                } else {
                    SyntaxValidationResult(false, balanceError)
                }
            }
        }
    }

    fun parseJsonTree(rawJson: String): Result<List<JsonTreeNode>> = runCatching {
        val parsed = JSONTokener(rawJson.trim()).nextValue()
        when (parsed) {
            is JSONObject -> listOf(buildJsonNode("$", "root", parsed, 0))
            is JSONArray -> listOf(buildJsonNode("$", "root", parsed, 0))
            else -> error("Not a JSON object or array")
        }
    }

    private fun buildJsonNode(path: String, key: String, value: Any?, depth: Int): JsonTreeNode {
        return when (value) {
            is JSONObject -> {
                val keys = value.keys().asSequence().toList()
                val children = keys.map { childKey ->
                    buildJsonNode("$path.$childKey", childKey, value.opt(childKey), depth + 1)
                }
                JsonTreeNode(
                    path = path,
                    key = key,
                    typeLabel = "{${keys.size}}",
                    preview = "{ ${keys.take(3).joinToString(", ")}${if (keys.size > 3) ", …" else ""} }",
                    rawValue = value.toString(2),
                    depth = depth,
                    isContainer = true,
                    children = children
                )
            }
            is JSONArray -> {
                val children = (0 until value.length()).map { idx ->
                    buildJsonNode("$path[$idx]", "[$idx]", value.opt(idx), depth + 1)
                }
                JsonTreeNode(
                    path = path,
                    key = key,
                    typeLabel = "[${value.length()}]",
                    preview = "[ ${value.length()} items ]",
                    rawValue = value.toString(2),
                    depth = depth,
                    isContainer = true,
                    children = children
                )
            }
            is String -> JsonTreeNode(path, key, "str", "\"$value\"", value, depth, false)
            is Number -> JsonTreeNode(path, key, "num", value.toString(), value.toString(), depth, false)
            is Boolean -> JsonTreeNode(path, key, "bool", value.toString(), value.toString(), depth, false)
            else -> JsonTreeNode(path, key, "null", "null", "null", depth, false)
        }
    }

    private fun prettyPrintXml(xml: String): String {
        val compact = xml.replace(Regex(">\\s+<"), "><").trim()
        val tokens = Regex("(<[^>]+>|[^<]+)").findAll(compact).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        val sb = StringBuilder()
        var indent = 0
        for (token in tokens) {
            when {
                token.startsWith("</") -> {
                    indent = (indent - 1).coerceAtLeast(0)
                    sb.append("  ".repeat(indent)).append(token).append('\n')
                }
                token.startsWith("<?") || token.startsWith("<!") || token.endsWith("/>") -> {
                    sb.append("  ".repeat(indent)).append(token).append('\n')
                }
                token.startsWith("<") -> {
                    sb.append("  ".repeat(indent)).append(token).append('\n')
                    indent++
                }
                else -> {
                    sb.append("  ".repeat(indent)).append(token).append('\n')
                }
            }
        }
        return sb.toString().trimEnd()
    }

    private fun normalizeIndentation(code: String): String {
        return code.lines().joinToString("\n") { it.trimEnd() }.trimEnd()
    }

    private fun checkBracketBalance(code: String): String? {
        val stack = ArrayDeque<Pair<Char, Int>>()
        var inString: Char? = null
        var escaped = false
        var line = 1
        for (ch in code) {
            if (ch == '\n') line++
            if (inString != null) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == inString) {
                    inString = null
                }
                continue
            }
            when (ch) {
                '"', '\'' -> inString = ch
                '{', '[', '(' -> stack.addLast(ch to line)
                '}', ']', ')' -> {
                    if (stack.isEmpty()) return "Unexpected '$ch' at line $line"
                    val (open, openLine) = stack.removeLast()
                    val expected = when (open) {
                        '{' -> '}'
                        '[' -> ']'
                        else -> ')'
                    }
                    if (ch != expected) return "Mismatched '$open' (line $openLine) and '$ch' (line $line)"
                }
            }
        }
        if (stack.isNotEmpty()) {
            val (open, openLine) = stack.last()
            return "Unclosed '$open' from line $openLine"
        }
        return null
    }
}
