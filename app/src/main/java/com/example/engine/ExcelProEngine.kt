package com.example.engine

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToLong
import kotlin.math.sqrt

enum class CellNumberFormat(val id: String, val labelUk: String, val labelEn: String) {
    AUTO("auto", "Авто", "Auto"),
    NUMBER("num", "0.00", "0.00"),
    INTEGER("int", "Ціле", "Int"),
    CURRENCY_UAH("uah", "₴ Грн", "₴ UAH"),
    CURRENCY_USD("usd", "$ USD", "$ USD"),
    PERCENT("pct", "% Відс.", "% Pct")
}

enum class CellHorizontalAlign { AUTO, LEFT, CENTER, RIGHT }

data class CellStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val fillColorHex: String = "",
    val textColorHex: String = "",
    val align: CellHorizontalAlign = CellHorizontalAlign.AUTO,
    val numberFormat: CellNumberFormat = CellNumberFormat.AUTO
)

enum class ConditionalFormatMode(val id: String, val labelUk: String, val labelEn: String) {
    NONE("none", "Вимкнено", "Off"),
    HEATMAP("heatmap", "Теплова карта", "Color Scale"),
    DATA_BARS("bars", "Гістограми в клітинках", "Data Bars"),
    HIGHLIGHT_GT("gt", "Більше ніж >", "Greater Than >"),
    HIGHLIGHT_LT("lt", "Менше ніж <", "Less Than <")
}

data class ConditionalFormatConfig(
    val mode: ConditionalFormatMode = ConditionalFormatMode.NONE,
    val columnIndex: Int = -1, // -1 means all numeric columns
    val threshold: Double = 0.0
)

enum class PivotAggregation(val labelUk: String, val labelEn: String) {
    SUM("Сума (SUM)", "Sum"),
    COUNT("Кількість (COUNT)", "Count"),
    AVERAGE("Середнє (AVG)", "Average"),
    MIN("Мінімум (MIN)", "Min"),
    MAX("Максимум (MAX)", "Max"),
    PERCENT_OF_TOTAL("% від суми", "% of Total")
}

data class PivotTableConfig(
    val rowFieldCol: Int = 0,
    val columnFieldCol: Int? = null,
    val valueFieldCol: Int = 1,
    val aggregation: PivotAggregation = PivotAggregation.SUM,
    val filterFieldCol: Int? = null,
    val filterValue: String? = null
)

data class PivotResult(
    val headers: List<String>,
    val rows: List<List<String>>,
    val grandTotalRow: List<String>
)

enum class ChartKind(val labelUk: String, val labelEn: String) {
    BAR("Стовпчикова", "Bar"),
    LINE("Лінійна", "Line"),
    PIE("Кругова", "Pie")
}

data class ChartDataPoint(
    val label: String,
    val value: Double
)

data class FormulaTemplateItem(
    val category: String,
    val name: String,
    val template: String,
    val descUk: String,
    val descEn: String
)

/**
 * Full-featured Offline Excel Engine:
 * - 55+ Excel functions (Math, Aggregation, SUMIF/COUNTIF, Logical IF/IFS/AND/OR/IFERROR,
 *   Lookup VLOOKUP/HLOOKUP/XLOOKUP/INDEX/MATCH, Text CONCAT/LEFT/RIGHT/MID/SUBSTITUTE,
 *   Financial PMT/FV/PV/NPV, Statistical STDEV/MEDIAN/PERCENTILE/RANK, Date TODAY/YEAR/MONTH/DAY).
 * - Nested expressions, cross-sheet refs (`Sheet2!A1:B5`), string literals, comparisons, `&`, `^`, `%`.
 * - Real 1D & 2D Cross-Tab Pivot Table generator with row/column subtotals & grand total.
 * - Sorting, filtering, duplicate removal, transpose, number formatting, and chart series extraction.
 */
object ExcelProEngine {

    val formulaCatalog: List<FormulaTemplateItem> = listOf(
        // Math & Aggregation
        FormulaTemplateItem("Math", "SUM", "=SUM(B2:B10)", "Сума діапазону", "Sum of range"),
        FormulaTemplateItem("Math", "AVERAGE", "=AVERAGE(B2:B10)", "Середнє арифметичне", "Arithmetic mean"),
        FormulaTemplateItem("Math", "SUMIF", "=SUMIF(A2:A10, \"Категорія\", B2:B10)", "Сума за умовою", "Conditional sum"),
        FormulaTemplateItem("Math", "COUNTIF", "=COUNTIF(A2:A10, \">100\")", "Кількість за умовою", "Conditional count"),
        FormulaTemplateItem("Math", "SUMPRODUCT", "=SUMPRODUCT(B2:B10, C2:C10)", "Сума добутків", "Sum of products"),
        FormulaTemplateItem("Math", "MIN / MAX", "=MAX(B2:B10)", "Максимум / Мінімум", "Max / Min value"),
        FormulaTemplateItem("Math", "MEDIAN", "=MEDIAN(B2:B10)", "Медіана вибірки", "Median of range"),
        FormulaTemplateItem("Math", "STDEV", "=STDEV(B2:B10)", "Стандартне відхилення", "Standard deviation"),
        FormulaTemplateItem("Math", "ROUND", "=ROUND(B2, 2)", "Округлення числа", "Round to decimals"),
        FormulaTemplateItem("Math", "COUNT / COUNTA", "=COUNTA(A2:A10)", "Кількість непорожніх", "Count non-empty"),
        // Logical
        FormulaTemplateItem("Logic", "IF", "=IF(B2>100, \"Так\", \"Ні\")", "Умова ЯКЩО", "Conditional IF"),
        FormulaTemplateItem("Logic", "IFS", "=IFS(B2>=90, \"A\", B2>=75, \"B\", TRUE, \"C\")", "Кілька умов IFS", "Multi-branch IFS"),
        FormulaTemplateItem("Logic", "AND / OR", "=IF(AND(B2>0, C2>0), \"OK\", \"-\")", "Логічні І / АБО", "Logical AND / OR"),
        FormulaTemplateItem("Logic", "IFERROR", "=IFERROR(B2/C2, 0)", "Захист від помилок", "Fallback on error"),
        // Lookup
        FormulaTemplateItem("Lookup", "VLOOKUP", "=VLOOKUP(A2, A2:D10, 3, FALSE)", "Вертикальний пошук", "Vertical table lookup"),
        FormulaTemplateItem("Lookup", "XLOOKUP", "=XLOOKUP(A2, A2:A10, C2:C10, \"Не знайдено\")", "Сучасний пошук", "Modern XLOOKUP"),
        FormulaTemplateItem("Lookup", "INDEX", "=INDEX(B2:B10, 3)", "Значення за індексом", "Value at index"),
        FormulaTemplateItem("Lookup", "MATCH", "=MATCH(A2, A2:A10, 0)", "Позиція в діапазоні", "Position in range"),
        // Text
        FormulaTemplateItem("Text", "CONCAT", "=CONCAT(A2, \" - \", B2)", "Об'єднання тексту", "Concatenate strings"),
        FormulaTemplateItem("Text", "LEFT / RIGHT", "=LEFT(A2, 5)", "Перші / останні символи", "Substring left/right"),
        FormulaTemplateItem("Text", "MID / LEN", "=LEN(A2)", "Довжина або фрагмент", "Length or substring"),
        FormulaTemplateItem("Text", "UPPER / LOWER", "=UPPER(A2)", "Зміна регістру", "Change letter case"),
        FormulaTemplateItem("Text", "SUBSTITUTE", "=SUBSTITUTE(A2, \"old\", \"new\")", "Заміна тексту", "Replace substring"),
        // Financial & Date
        FormulaTemplateItem("Finance", "PMT", "=PMT(0.12/12, 24, -10000)", "Щомісячний платіж кредиту", "Loan monthly payment"),
        FormulaTemplateItem("Finance", "FV", "=FV(0.08/12, 12, -500, -1000)", "Майбутня вартість", "Future investment value"),
        FormulaTemplateItem("Finance", "NPV", "=NPV(0.1, B2:B6)", "Чиста приведена вартість", "Net present value"),
        FormulaTemplateItem("Date", "TODAY", "=TODAY()", "Сьогоднішня дата", "Current date"),
        FormulaTemplateItem("Date", "YEAR / MONTH", "=YEAR(TODAY())", "Рік / Місяць / День", "Extract year/month/day")
    )

    // ===================== FORMULA EVALUATION =====================

    private sealed interface EvalVal {
        data class Num(val v: Double) : EvalVal
        data class Str(val s: String) : EvalVal
        data class Bool(val b: Boolean) : EvalVal
        data class Err(val code: String) : EvalVal
    }

    private val supportedFunctions: Set<String> = setOf(
        "SUM", "AVERAGE", "AVG", "MIN", "MAX", "COUNT", "COUNTA", "COUNTBLANK", "PRODUCT",
        "MEDIAN", "STDEV", "STDEV.S", "VAR", "VAR.S", "LARGE", "SMALL", "PERCENTILE", "RANK",
        "ABS", "SQRT", "POWER", "MOD", "INT", "ROUND", "ROUNDUP", "ROUNDDOWN", "PI", "RAND",
        "SUMPRODUCT", "COUNTIF", "SUMIF", "AVERAGEIF", "SUMIFS", "COUNTIFS",
        "IF", "IFS", "AND", "OR", "NOT", "XOR", "IFERROR", "IFNA", "ISBLANK", "ISNUMBER", "ISTEXT",
        "VLOOKUP", "HLOOKUP", "XLOOKUP", "INDEX", "MATCH", "CHOOSE",
        "CONCAT", "CONCATENATE", "TEXTJOIN", "LEFT", "RIGHT", "MID", "LEN", "TRIM",
        "UPPER", "LOWER", "PROPER", "FIND", "SEARCH", "SUBSTITUTE", "VALUE",
        "PMT", "FV", "PV", "NPV", "TODAY", "NOW", "YEAR", "MONTH", "DAY"
    )

    fun canEvaluateFormula(rawFormula: String): Boolean {
        val expr = rawFormula.trim().removePrefix("=").trim()
        if (expr.isEmpty()) return false
        if (expr.contains('{') || expr.contains('}') || expr.contains('[')) return false
        val strippedStrings = expr.replace(Regex("\"[^\"]*\""), "\"\"")
        val fnCalls = Regex("([A-Za-z_][A-Za-z0-9_.]*)\\s*\\(").findAll(strippedStrings)
        for (m in fnCalls) {
            val fnName = m.groupValues[1].uppercase(Locale.US)
            if (fnName !in supportedFunctions) return false
        }
        return true
    }

    fun evaluateCell(
        rawValue: String,
        sheet: SheetData,
        workbook: WorkbookData? = null,
        depth: Int = 0
    ): String {
        val trimmed = rawValue.trim()
        if (!trimmed.startsWith("=")) return rawValue
        if (depth > 14) return "#REF!"
        val expr = trimmed.drop(1).trim()
        if (expr.isEmpty()) return ""
        val result = runCatching {
            val parser = FormulaParser(expr, sheet, workbook, depth)
            val v = parser.parseExpression()
            v
        }.getOrElse { EvalVal.Err("#ERR!") }
        return valToDisplayString(result)
    }

    fun formatCellForDisplay(
        evaluatedValue: String,
        style: CellStyle?
    ): String {
        if (evaluatedValue.startsWith("#") || evaluatedValue.isBlank()) return evaluatedValue
        val fmt = style?.numberFormat ?: CellNumberFormat.AUTO
        if (fmt == CellNumberFormat.AUTO) return evaluatedValue
        val num = evaluatedValue.replace(",", ".").toDoubleOrNull() ?: return evaluatedValue
        val syms = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ' '
            decimalSeparator = '.'
        }
        return when (fmt) {
            CellNumberFormat.AUTO -> evaluatedValue
            CellNumberFormat.INTEGER -> DecimalFormat("#,##0", syms).format(num.roundToLong())
            CellNumberFormat.NUMBER -> DecimalFormat("#,##0.00", syms).format(num)
            CellNumberFormat.CURRENCY_UAH -> "${DecimalFormat("#,##0.00", syms).format(num)} ₴"
            CellNumberFormat.CURRENCY_USD -> "$${DecimalFormat("#,##0.00", syms).format(num)}"
            CellNumberFormat.PERCENT -> "${DecimalFormat("0.##", syms).format(num * 100.0)}%"
        }
    }

    private fun valToDisplayString(v: EvalVal): String = when (v) {
        is EvalVal.Err -> v.code
        is EvalVal.Str -> v.s
        is EvalVal.Bool -> if (v.b) "TRUE" else "FALSE"
        is EvalVal.Num -> formatDouble(v.v)
    }

    private fun toNumber(v: EvalVal): Double? = when (v) {
        is EvalVal.Num -> v.v
        is EvalVal.Bool -> if (v.b) 1.0 else 0.0
        is EvalVal.Str -> v.s.trim().replace(",", ".").removeSuffix("%").let { s ->
            val d = s.toDoubleOrNull()
            if (d != null && v.s.trim().endsWith("%")) d / 100.0 else d
        }
        is EvalVal.Err -> null
    }

    private fun toBool(v: EvalVal): Boolean = when (v) {
        is EvalVal.Bool -> v.b
        is EvalVal.Num -> v.v != 0.0
        is EvalVal.Str -> v.s.equals("TRUE", true) || v.s == "1"
        is EvalVal.Err -> false
    }

    private fun toStr(v: EvalVal): String = valToDisplayString(v)

    fun formatDouble(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "#DIV/0!"
        val rounded = round(value * 1_000_000.0) / 1_000_000.0
        return if (rounded % 1.0 == 0.0 && abs(rounded) < 1e14) {
            rounded.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.4f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    private class FormulaParser(
        private val input: String,
        private val activeSheet: SheetData,
        private val workbook: WorkbookData?,
        private val depth: Int
    ) {
        private var pos = 0

        private fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun peekChar(): Char {
            skipWs()
            return if (pos < input.length) input[pos] else '\u0000'
        }

        fun parseExpression(): EvalVal = parseComparison()

        private fun parseComparison(): EvalVal {
            var left = parseConcat()
            while (true) {
                skipWs()
                val op = when {
                    input.startsWith("<=", pos) -> { pos += 2; "<=" }
                    input.startsWith(">=", pos) -> { pos += 2; ">=" }
                    input.startsWith("<>", pos) || input.startsWith("!=", pos) -> { pos += 2; "<>" }
                    pos < input.length && input[pos] == '=' -> { pos += 1; "=" }
                    pos < input.length && input[pos] == '<' -> { pos += 1; "<" }
                    pos < input.length && input[pos] == '>' -> { pos += 1; ">" }
                    else -> null
                } ?: break
                val right = parseConcat()
                if (left is EvalVal.Err) return left
                if (right is EvalVal.Err) return right
                val cmp = compareValues(left, right)
                left = EvalVal.Bool(
                    when (op) {
                        "=" -> cmp == 0
                        "<>" -> cmp != 0
                        "<" -> cmp < 0
                        "<=" -> cmp <= 0
                        ">" -> cmp > 0
                        ">=" -> cmp >= 0
                        else -> false
                    }
                )
            }
            return left
        }

        private fun parseConcat(): EvalVal {
            var left = parseAddSub()
            while (peekChar() == '&') {
                pos++
                val right = parseAddSub()
                if (left is EvalVal.Err) return left
                if (right is EvalVal.Err) return right
                left = EvalVal.Str(toStr(left) + toStr(right))
            }
            return left
        }

        private fun parseAddSub(): EvalVal {
            var left = parseMulDiv()
            while (true) {
                val ch = peekChar()
                if (ch != '+' && ch != '-') break
                pos++
                val right = parseMulDiv()
                if (left is EvalVal.Err) return left
                if (right is EvalVal.Err) return right
                val l = toNumber(left) ?: return EvalVal.Err("#VALUE!")
                val r = toNumber(right) ?: return EvalVal.Err("#VALUE!")
                left = EvalVal.Num(if (ch == '+') l + r else l - r)
            }
            return left
        }

        private fun parseMulDiv(): EvalVal {
            var left = parsePower()
            while (true) {
                val ch = peekChar()
                if (ch != '*' && ch != '/') break
                pos++
                val right = parsePower()
                if (left is EvalVal.Err) return left
                if (right is EvalVal.Err) return right
                val l = toNumber(left) ?: return EvalVal.Err("#VALUE!")
                val r = toNumber(right) ?: return EvalVal.Err("#VALUE!")
                if (ch == '/' && r == 0.0) return EvalVal.Err("#DIV/0!")
                left = EvalVal.Num(if (ch == '*') l * r else l / r)
            }
            return left
        }

        private fun parsePower(): EvalVal {
            var left = parseUnary()
            if (peekChar() == '^') {
                pos++
                val right = parsePower()
                if (left is EvalVal.Err) return left
                if (right is EvalVal.Err) return right
                val l = toNumber(left) ?: return EvalVal.Err("#VALUE!")
                val r = toNumber(right) ?: return EvalVal.Err("#VALUE!")
                left = EvalVal.Num(l.pow(r))
            }
            return left
        }

        private fun parseUnary(): EvalVal {
            val ch = peekChar()
            if (ch == '+') { pos++; return parseUnary() }
            if (ch == '-') {
                pos++
                val v = parseUnary()
                if (v is EvalVal.Err) return v
                val n = toNumber(v) ?: return EvalVal.Err("#VALUE!")
                return EvalVal.Num(-n)
            }
            var primary = parsePrimary()
            if (peekChar() == '%') {
                pos++
                val n = toNumber(primary) ?: return EvalVal.Err("#VALUE!")
                primary = EvalVal.Num(n / 100.0)
            }
            return primary
        }

        private fun parsePrimary(): EvalVal {
            skipWs()
            if (pos >= input.length) return EvalVal.Num(0.0)
            val ch = input[pos]

            // Parenthesized expression
            if (ch == '(') {
                pos++
                val inner = parseExpression()
                if (peekChar() == ')') pos++
                return inner
            }

            // String literal "..."
            if (ch == '"') {
                pos++
                val sb = StringBuilder()
                while (pos < input.length) {
                    val c = input[pos++]
                    if (c == '"') {
                        if (pos < input.length && input[pos] == '"') {
                            sb.append('"')
                            pos++
                        } else break
                    } else {
                        sb.append(c)
                    }
                }
                return EvalVal.Str(sb.toString())
            }

            // Number literal
            if (ch.isDigit() || (ch == '.' && pos + 1 < input.length && input[pos + 1].isDigit())) {
                val start = pos
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
                return input.substring(start, pos).toDoubleOrNull()?.let { EvalVal.Num(it) } ?: EvalVal.Err("#VALUE!")
            }

            // Quoted sheet name reference e.g. 'Sheet 2'!A1
            if (ch == '\'') {
                val endQuote = input.indexOf('\'', pos + 1)
                if (endQuote > pos && endQuote + 1 < input.length && input[endQuote + 1] == '!') {
                    val sheetName = input.substring(pos + 1, endQuote)
                    pos = endQuote + 2
                    val refStart = pos
                    while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '$')) pos++
                    val refToken = input.substring(refStart, pos).replace("$", "")
                    val targetSheet = workbook?.sheets?.firstOrNull { it.name.equals(sheetName, true) } ?: activeSheet
                    return resolveSingleCell(refToken, targetSheet)
                }
            }

            // Identifier: Function call, Boolean, Sheet!Cell, or Cell Reference
            if (ch.isLetter() || ch == '_' || ch == '$') {
                val start = pos
                while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_' || input[pos] == '.' || input[pos] == '$')) {
                    pos++
                }
                val ident = input.substring(start, pos)
                skipWs()

                // Cross-sheet reference like Sheet2!B3
                if (pos < input.length && input[pos] == '!') {
                    pos++
                    val refStart = pos
                    while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '$')) pos++
                    val refToken = input.substring(refStart, pos).replace("$", "")
                    val targetSheet = workbook?.sheets?.firstOrNull { it.name.equals(ident, true) } ?: activeSheet
                    return resolveSingleCell(refToken, targetSheet)
                }

                // Function call IDENT(...)
                if (pos < input.length && input[pos] == '(') {
                    pos++ // consume '('
                    val rawArgs = splitRawArguments()
                    return invokeFunction(ident.uppercase(Locale.US), rawArgs)
                }

                // Booleans
                if (ident.equals("TRUE", true)) return EvalVal.Bool(true)
                if (ident.equals("FALSE", true)) return EvalVal.Bool(false)

                // Cell ref A1 or $A$1
                return resolveSingleCell(ident.replace("$", ""), activeSheet)
            }

            return EvalVal.Err("#NAME?")
        }

        private fun splitRawArguments(): List<String> {
            val args = mutableListOf<String>()
            val current = StringBuilder()
            var parenDepth = 0
            var inQuotes = false
            while (pos < input.length) {
                val c = input[pos++]
                when {
                    c == '"' -> {
                        inQuotes = !inQuotes
                        current.append(c)
                    }
                    inQuotes -> current.append(c)
                    c == '(' -> {
                        parenDepth++
                        current.append(c)
                    }
                    c == ')' -> {
                        if (parenDepth == 0) {
                            val s = current.toString().trim()
                            if (s.isNotEmpty() || args.isNotEmpty()) args.add(s)
                            return args
                        } else {
                            parenDepth--
                            current.append(c)
                        }
                    }
                    (c == ',' || c == ';') && parenDepth == 0 -> {
                        args.add(current.toString().trim())
                        current.clear()
                    }
                    else -> current.append(c)
                }
            }
            val tail = current.toString().trim()
            if (tail.isNotEmpty()) args.add(tail)
            return args
        }

        private fun evalArg(arg: String): EvalVal {
            if (arg.isBlank()) return EvalVal.Str("")
            return FormulaParser(arg, activeSheet, workbook, depth).parseExpression()
        }

        private fun resolveSingleCell(ref: String, sheet: SheetData): EvalVal {
            val m = Regex("^([A-Za-z]+)(\\d+)$").matchEntire(ref.trim()) ?: return EvalVal.Err("#NAME?")
            val c = OfficeDocumentEngine.colNameToIndex(m.groupValues[1])
            val r = m.groupValues[2].toInt() - 1
            val raw = sheet.rows.getOrNull(r)?.getOrNull(c).orEmpty()
            return rawCellToEvalVal(raw, sheet)
        }

        private fun rawCellToEvalVal(raw: String, sheet: SheetData): EvalVal {
            val t = raw.trim()
            if (t.isEmpty()) return EvalVal.Str("")
            val evaluated = if (t.startsWith("=")) {
                evaluateCell(t, sheet, workbook, depth + 1)
            } else t
            if (evaluated.startsWith("#")) return EvalVal.Err(evaluated)
            if (evaluated.equals("TRUE", true)) return EvalVal.Bool(true)
            if (evaluated.equals("FALSE", true)) return EvalVal.Bool(false)
            val num = evaluated.replace(",", ".").toDoubleOrNull()
            return if (num != null) EvalVal.Num(num) else EvalVal.Str(evaluated)
        }

        private fun resolveRangeMatrix(rangeExpr: String): List<List<EvalVal>>? {
            val trimmed = rangeExpr.trim()
            var targetSheet = activeSheet
            var body = trimmed
            val bangIdx = trimmed.indexOf('!')
            if (bangIdx > 0) {
                val sheetName = trimmed.substring(0, bangIdx).trim('\'')
                targetSheet = workbook?.sheets?.firstOrNull { it.name.equals(sheetName, true) } ?: activeSheet
                body = trimmed.substring(bangIdx + 1)
            }
            val cleanBody = body.replace("$", "")
            val parts = cleanBody.split(":")
            if (parts.size != 2) return null
            val sM = Regex("^([A-Za-z]+)(\\d+)$").matchEntire(parts[0].trim()) ?: return null
            val eM = Regex("^([A-Za-z]+)(\\d+)$").matchEntire(parts[1].trim()) ?: return null
            val c1 = OfficeDocumentEngine.colNameToIndex(sM.groupValues[1])
            val r1 = sM.groupValues[2].toInt() - 1
            val c2 = OfficeDocumentEngine.colNameToIndex(eM.groupValues[1])
            val r2 = eM.groupValues[2].toInt() - 1
            val rMin = minOf(r1, r2).coerceAtLeast(0)
            val rMax = maxOf(r1, r2).coerceAtMost((targetSheet.rows.size - 1).coerceAtLeast(0))
            val cMin = minOf(c1, c2).coerceAtLeast(0)
            val cMax = maxOf(c1, c2)
            return (rMin..rMax).map { r ->
                (cMin..cMax).map { c ->
                    val raw = targetSheet.rows.getOrNull(r)?.getOrNull(c).orEmpty()
                    rawCellToEvalVal(raw, targetSheet)
                }
            }
        }

        private fun collectFlatValues(args: List<String>): List<EvalVal> {
            val out = mutableListOf<EvalVal>()
            for (arg in args) {
                val matrix = resolveRangeMatrix(arg)
                if (matrix != null) {
                    matrix.forEach { row -> out.addAll(row) }
                } else {
                    out.add(evalArg(arg))
                }
            }
            return out
        }

        private fun collectNumbers(args: List<String>): List<Double> =
            collectFlatValues(args).mapNotNull { v ->
                when (v) {
                    is EvalVal.Num -> v.v
                    is EvalVal.Str -> v.s.trim().replace(",", ".").toDoubleOrNull()
                    else -> null
                }
            }

        private fun matchesCriteria(value: EvalVal, criteriaVal: EvalVal): Boolean {
            val critStr = toStr(criteriaVal).trim()
            val ops = listOf(">=", "<=", "<>", "!=", ">", "<", "=")
            val matchedOp = ops.firstOrNull { critStr.startsWith(it) }
            if (matchedOp != null) {
                val rhsRaw = critStr.removePrefix(matchedOp).trim()
                val rhsNum = rhsRaw.replace(",", ".").toDoubleOrNull()
                val lhsNum = toNumber(value)
                if (rhsNum != null && lhsNum != null) {
                    return when (matchedOp) {
                        ">=" -> lhsNum >= rhsNum
                        "<=" -> lhsNum <= rhsNum
                        "<>", "!=" -> lhsNum != rhsNum
                        ">" -> lhsNum > rhsNum
                        "<" -> lhsNum < rhsNum
                        "=" -> lhsNum == rhsNum
                        else -> false
                    }
                }
                val eq = toStr(value).equals(rhsRaw, ignoreCase = true)
                return if (matchedOp == "<>" || matchedOp == "!=") !eq else eq
            }
            val cNum = toNumber(criteriaVal)
            val vNum = toNumber(value)
            if (cNum != null && vNum != null) return abs(cNum - vNum) < 1e-9
            // Wildcard * support
            if (critStr.contains("*")) {
                val regex = Regex("^" + Regex.escape(critStr).replace("\\*", ".*") + "$", RegexOption.IGNORE_CASE)
                return regex.matches(toStr(value))
            }
            return toStr(value).equals(critStr, ignoreCase = true)
        }

        private fun compareValues(a: EvalVal, b: EvalVal): Int {
            val na = toNumber(a)
            val nb = toNumber(b)
            if (na != null && nb != null) return na.compareTo(nb)
            return toStr(a).compareTo(toStr(b), ignoreCase = true)
        }

        private fun invokeFunction(fn: String, args: List<String>): EvalVal = when (fn) {
            // ===== MATH & STATS =====
            "SUM" -> EvalVal.Num(collectNumbers(args).sum())
            "AVERAGE", "AVG" -> {
                val nums = collectNumbers(args)
                if (nums.isEmpty()) EvalVal.Err("#DIV/0!") else EvalVal.Num(nums.average())
            }
            "MIN" -> EvalVal.Num(collectNumbers(args).minOrNull() ?: 0.0)
            "MAX" -> EvalVal.Num(collectNumbers(args).maxOrNull() ?: 0.0)
            "COUNT" -> EvalVal.Num(collectNumbers(args).size.toDouble())
            "COUNTA" -> EvalVal.Num(collectFlatValues(args).count { toStr(it).isNotBlank() }.toDouble())
            "COUNTBLANK" -> EvalVal.Num(collectFlatValues(args).count { toStr(it).isBlank() }.toDouble())
            "PRODUCT" -> {
                val nums = collectNumbers(args)
                EvalVal.Num(if (nums.isEmpty()) 0.0 else nums.fold(1.0) { acc, d -> acc * d })
            }
            "MEDIAN" -> {
                val sorted = collectNumbers(args).sorted()
                if (sorted.isEmpty()) EvalVal.Num(0.0)
                else {
                    val mid = sorted.size / 2
                    EvalVal.Num(if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0)
                }
            }
            "STDEV", "STDEV.S" -> {
                val nums = collectNumbers(args)
                if (nums.size < 2) EvalVal.Err("#DIV/0!")
                else {
                    val mean = nums.average()
                    val variance = nums.sumOf { (it - mean).pow(2) } / (nums.size - 1)
                    EvalVal.Num(sqrt(variance))
                }
            }
            "VAR", "VAR.S" -> {
                val nums = collectNumbers(args)
                if (nums.size < 2) EvalVal.Err("#DIV/0!")
                else {
                    val mean = nums.average()
                    EvalVal.Num(nums.sumOf { (it - mean).pow(2) } / (nums.size - 1))
                }
            }
            "LARGE" -> {
                val nums = collectNumbers(listOf(args.getOrElse(0) { "" })).sortedDescending()
                val k = (toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1) - 1
                nums.getOrNull(k)?.let { EvalVal.Num(it) } ?: EvalVal.Err("#NUM!")
            }
            "SMALL" -> {
                val nums = collectNumbers(listOf(args.getOrElse(0) { "" })).sorted()
                val k = (toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1) - 1
                nums.getOrNull(k)?.let { EvalVal.Num(it) } ?: EvalVal.Err("#NUM!")
            }
            "PERCENTILE" -> {
                val nums = collectNumbers(listOf(args.getOrElse(0) { "" })).sorted()
                val k = toNumber(evalArg(args.getOrElse(1) { "0.5" })) ?: 0.5
                if (nums.isEmpty() || k !in 0.0..1.0) EvalVal.Err("#NUM!")
                else {
                    val idx = k * (nums.size - 1)
                    val lo = floor(idx).toInt()
                    val hi = ceil(idx).toInt()
                    val frac = idx - lo
                    EvalVal.Num(nums[lo] + frac * (nums[hi] - nums[lo]))
                }
            }
            "RANK" -> {
                val target = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: return EvalVal.Err("#VALUE!")
                val nums = collectNumbers(listOf(args.getOrElse(1) { "" }))
                val asc = (toNumber(evalArg(args.getOrElse(2) { "0" })) ?: 0.0) != 0.0
                val sorted = if (asc) nums.sorted() else nums.sortedDescending()
                val idx = sorted.indexOfFirst { abs(it - target) < 1e-9 }
                if (idx >= 0) EvalVal.Num((idx + 1).toDouble()) else EvalVal.Err("#N/A")
            }
            "ABS" -> EvalVal.Num(abs(toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0))
            "SQRT" -> {
                val n = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                if (n < 0) EvalVal.Err("#NUM!") else EvalVal.Num(sqrt(n))
            }
            "POWER" -> {
                val base = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val exp = toNumber(evalArg(args.getOrElse(1) { "1" })) ?: 1.0
                EvalVal.Num(base.pow(exp))
            }
            "MOD" -> {
                val a = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val b = toNumber(evalArg(args.getOrElse(1) { "1" })) ?: 1.0
                if (b == 0.0) EvalVal.Err("#DIV/0!") else EvalVal.Num(a % b)
            }
            "INT" -> EvalVal.Num(floor(toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0))
            "ROUND" -> {
                val n = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val digits = (toNumber(evalArg(args.getOrElse(1) { "0" })) ?: 0.0).toInt()
                val factor = 10.0.pow(digits)
                EvalVal.Num(round(n * factor) / factor)
            }
            "ROUNDUP" -> {
                val n = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val digits = (toNumber(evalArg(args.getOrElse(1) { "0" })) ?: 0.0).toInt()
                val factor = 10.0.pow(digits)
                EvalVal.Num((if (n >= 0) ceil(n * factor) else floor(n * factor)) / factor)
            }
            "ROUNDDOWN" -> {
                val n = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val digits = (toNumber(evalArg(args.getOrElse(1) { "0" })) ?: 0.0).toInt()
                val factor = 10.0.pow(digits)
                EvalVal.Num((if (n >= 0) floor(n * factor) else ceil(n * factor)) / factor)
            }
            "PI" -> EvalVal.Num(Math.PI)
            "RAND" -> EvalVal.Num(Math.random())
            "SUMPRODUCT" -> {
                val lists = args.map { collectFlatValues(listOf(it)).map { v -> toNumber(v) ?: 0.0 } }
                val len = lists.minOfOrNull { it.size } ?: 0
                var sum = 0.0
                for (i in 0 until len) {
                    var prod = 1.0
                    for (lst in lists) prod *= lst[i]
                    sum += prod
                }
                EvalVal.Num(sum)
            }

            // ===== CONDITIONAL AGGREGATION (SUMIF / COUNTIF / AVERAGEIF / SUMIFS / COUNTIFS) =====
            "COUNTIF" -> {
                val vals = collectFlatValues(listOf(args.getOrElse(0) { "" }))
                val crit = evalArg(args.getOrElse(1) { "" })
                EvalVal.Num(vals.count { matchesCriteria(it, crit) }.toDouble())
            }
            "SUMIF" -> {
                val condVals = collectFlatValues(listOf(args.getOrElse(0) { "" }))
                val crit = evalArg(args.getOrElse(1) { "" })
                val sumVals = if (args.size >= 3) collectFlatValues(listOf(args[2])) else condVals
                var total = 0.0
                for (i in condVals.indices) {
                    if (matchesCriteria(condVals[i], crit)) {
                        total += toNumber(sumVals.getOrElse(i) { EvalVal.Num(0.0) }) ?: 0.0
                    }
                }
                EvalVal.Num(total)
            }
            "AVERAGEIF" -> {
                val condVals = collectFlatValues(listOf(args.getOrElse(0) { "" }))
                val crit = evalArg(args.getOrElse(1) { "" })
                val sumVals = if (args.size >= 3) collectFlatValues(listOf(args[2])) else condVals
                var total = 0.0
                var cnt = 0
                for (i in condVals.indices) {
                    if (matchesCriteria(condVals[i], crit)) {
                        val n = toNumber(sumVals.getOrElse(i) { EvalVal.Str("") })
                        if (n != null) { total += n; cnt++ }
                    }
                }
                if (cnt == 0) EvalVal.Err("#DIV/0!") else EvalVal.Num(total / cnt)
            }
            "SUMIFS" -> {
                if (args.size < 3) return EvalVal.Err("#VALUE!")
                val sumVals = collectFlatValues(listOf(args[0]))
                val pairs = mutableListOf<Pair<List<EvalVal>, EvalVal>>()
                var i = 1
                while (i + 1 < args.size) {
                    pairs.add(collectFlatValues(listOf(args[i])) to evalArg(args[i + 1]))
                    i += 2
                }
                var total = 0.0
                for (rowIdx in sumVals.indices) {
                    if (pairs.all { (range, crit) -> matchesCriteria(range.getOrElse(rowIdx) { EvalVal.Str("") }, crit) }) {
                        total += toNumber(sumVals[rowIdx]) ?: 0.0
                    }
                }
                EvalVal.Num(total)
            }
            "COUNTIFS" -> {
                if (args.size < 2) return EvalVal.Err("#VALUE!")
                val pairs = mutableListOf<Pair<List<EvalVal>, EvalVal>>()
                var i = 0
                while (i + 1 < args.size) {
                    pairs.add(collectFlatValues(listOf(args[i])) to evalArg(args[i + 1]))
                    i += 2
                }
                val len = pairs.firstOrNull()?.first?.size ?: 0
                var count = 0
                for (rowIdx in 0 until len) {
                    if (pairs.all { (range, crit) -> matchesCriteria(range.getOrElse(rowIdx) { EvalVal.Str("") }, crit) }) {
                        count++
                    }
                }
                EvalVal.Num(count.toDouble())
            }

            // ===== LOGICAL =====
            "IF" -> {
                val cond = evalArg(args.getOrElse(0) { "FALSE" })
                if (cond is EvalVal.Err) return cond
                if (toBool(cond)) evalArg(args.getOrElse(1) { "TRUE" })
                else evalArg(args.getOrElse(2) { "FALSE" })
            }
            "IFS" -> {
                var i = 0
                while (i + 1 < args.size) {
                    val cond = evalArg(args[i])
                    if (toBool(cond)) return evalArg(args[i + 1])
                    i += 2
                }
                EvalVal.Err("#N/A")
            }
            "AND" -> EvalVal.Bool(collectFlatValues(args).all { toBool(it) })
            "OR" -> EvalVal.Bool(collectFlatValues(args).any { toBool(it) })
            "NOT" -> EvalVal.Bool(!toBool(evalArg(args.getOrElse(0) { "FALSE" })))
            "XOR" -> EvalVal.Bool(collectFlatValues(args).count { toBool(it) } % 2 == 1)
            "IFERROR" -> {
                val first = evalArg(args.getOrElse(0) { "" })
                if (first is EvalVal.Err) evalArg(args.getOrElse(1) { "" }) else first
            }
            "IFNA" -> {
                val first = evalArg(args.getOrElse(0) { "" })
                if (first is EvalVal.Err && first.code == "#N/A") evalArg(args.getOrElse(1) { "" }) else first
            }
            "ISBLANK" -> EvalVal.Bool(toStr(evalArg(args.getOrElse(0) { "" })).isBlank())
            "ISNUMBER" -> EvalVal.Bool(evalArg(args.getOrElse(0) { "" }) is EvalVal.Num)
            "ISTEXT" -> EvalVal.Bool(evalArg(args.getOrElse(0) { "" }) is EvalVal.Str)

            // ===== LOOKUP & REFERENCE =====
            "VLOOKUP" -> {
                val key = evalArg(args.getOrElse(0) { "" })
                val table = resolveRangeMatrix(args.getOrElse(1) { "" }) ?: return EvalVal.Err("#REF!")
                val colIdx = (toNumber(evalArg(args.getOrElse(2) { "1" }))?.toInt() ?: 1) - 1
                val approx = toBool(evalArg(args.getOrElse(3) { "FALSE" }))
                val row = table.firstOrNull { r ->
                    val cell = r.firstOrNull() ?: EvalVal.Str("")
                    if (!approx) compareValues(cell, key) == 0 else compareValues(cell, key) <= 0
                }
                row?.getOrNull(colIdx) ?: EvalVal.Err("#N/A")
            }
            "HLOOKUP" -> {
                val key = evalArg(args.getOrElse(0) { "" })
                val table = resolveRangeMatrix(args.getOrElse(1) { "" }) ?: return EvalVal.Err("#REF!")
                val rowIdx = (toNumber(evalArg(args.getOrElse(2) { "1" }))?.toInt() ?: 1) - 1
                val firstRow = table.firstOrNull() ?: return EvalVal.Err("#N/A")
                val colIdx = firstRow.indexOfFirst { compareValues(it, key) == 0 }
                if (colIdx >= 0) table.getOrNull(rowIdx)?.getOrNull(colIdx) ?: EvalVal.Err("#REF!")
                else EvalVal.Err("#N/A")
            }
            "XLOOKUP" -> {
                val key = evalArg(args.getOrElse(0) { "" })
                val lookupArr = collectFlatValues(listOf(args.getOrElse(1) { "" }))
                val returnArr = collectFlatValues(listOf(args.getOrElse(2) { "" }))
                val notFound = if (args.size >= 4) evalArg(args[3]) else EvalVal.Err("#N/A")
                val idx = lookupArr.indexOfFirst { compareValues(it, key) == 0 }
                if (idx >= 0 && idx in returnArr.indices) returnArr[idx] else notFound
            }
            "INDEX" -> {
                val matrix = resolveRangeMatrix(args.getOrElse(0) { "" }) ?: return EvalVal.Err("#REF!")
                val r = (toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1) - 1
                val c = (toNumber(evalArg(args.getOrElse(2) { "1" }))?.toInt() ?: 1) - 1
                matrix.getOrNull(r)?.getOrNull(c) ?: EvalVal.Err("#REF!")
            }
            "MATCH" -> {
                val key = evalArg(args.getOrElse(0) { "" })
                val arr = collectFlatValues(listOf(args.getOrElse(1) { "" }))
                val idx = arr.indexOfFirst { compareValues(it, key) == 0 }
                if (idx >= 0) EvalVal.Num((idx + 1).toDouble()) else EvalVal.Err("#N/A")
            }
            "CHOOSE" -> {
                val idx = toNumber(evalArg(args.getOrElse(0) { "1" }))?.toInt() ?: 1
                if (idx in 1 until args.size) evalArg(args[idx]) else EvalVal.Err("#VALUE!")
            }

            // ===== TEXT =====
            "CONCAT", "CONCATENATE" -> EvalVal.Str(collectFlatValues(args).joinToString("") { toStr(it) })
            "TEXTJOIN" -> {
                val delim = toStr(evalArg(args.getOrElse(0) { "" }))
                val ignoreEmpty = toBool(evalArg(args.getOrElse(1) { "TRUE" }))
                val vals = collectFlatValues(args.drop(2)).map { toStr(it) }
                    .let { if (ignoreEmpty) it.filter { s -> s.isNotEmpty() } else it }
                EvalVal.Str(vals.joinToString(delim))
            }
            "LEFT" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val n = (toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1).coerceAtLeast(0)
                EvalVal.Str(s.take(n))
            }
            "RIGHT" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val n = (toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1).coerceAtLeast(0)
                EvalVal.Str(s.takeLast(n))
            }
            "MID" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val start = ((toNumber(evalArg(args.getOrElse(1) { "1" }))?.toInt() ?: 1) - 1).coerceIn(0, s.length)
                val len = (toNumber(evalArg(args.getOrElse(2) { "1" }))?.toInt() ?: 1).coerceAtLeast(0)
                EvalVal.Str(s.substring(start, (start + len).coerceAtMost(s.length)))
            }
            "LEN" -> EvalVal.Num(toStr(evalArg(args.getOrElse(0) { "" })).length.toDouble())
            "TRIM" -> EvalVal.Str(toStr(evalArg(args.getOrElse(0) { "" })).trim().replace(Regex("\\s+"), " "))
            "UPPER" -> EvalVal.Str(toStr(evalArg(args.getOrElse(0) { "" })).uppercase(Locale.getDefault()))
            "LOWER" -> EvalVal.Str(toStr(evalArg(args.getOrElse(0) { "" })).lowercase(Locale.getDefault()))
            "PROPER" -> EvalVal.Str(
                toStr(evalArg(args.getOrElse(0) { "" }))
                    .lowercase(Locale.getDefault())
                    .split(" ")
                    .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.getDefault()) } }
            )
            "FIND", "SEARCH" -> {
                val needle = toStr(evalArg(args.getOrElse(0) { "" }))
                val hay = toStr(evalArg(args.getOrElse(1) { "" }))
                val idx = hay.indexOf(needle, ignoreCase = fn == "SEARCH")
                if (idx >= 0) EvalVal.Num((idx + 1).toDouble()) else EvalVal.Err("#VALUE!")
            }
            "SUBSTITUTE" -> {
                val text = toStr(evalArg(args.getOrElse(0) { "" }))
                val oldText = toStr(evalArg(args.getOrElse(1) { "" }))
                val newText = toStr(evalArg(args.getOrElse(2) { "" }))
                EvalVal.Str(text.replace(oldText, newText))
            }
            "VALUE" -> {
                val n = toNumber(evalArg(args.getOrElse(0) { "0" }))
                if (n != null) EvalVal.Num(n) else EvalVal.Err("#VALUE!")
            }

            // ===== FINANCIAL =====
            "PMT" -> {
                val rate = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val nper = toNumber(evalArg(args.getOrElse(1) { "1" })) ?: 1.0
                val pv = toNumber(evalArg(args.getOrElse(2) { "0" })) ?: 0.0
                val fv = toNumber(evalArg(args.getOrElse(3) { "0" })) ?: 0.0
                val res = if (rate == 0.0) -(pv + fv) / nper
                else {
                    val pvif = (1.0 + rate).pow(nper)
                    -rate * (pv * pvif + fv) / (pvif - 1.0)
                }
                EvalVal.Num(res)
            }
            "FV" -> {
                val rate = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val nper = toNumber(evalArg(args.getOrElse(1) { "1" })) ?: 1.0
                val pmt = toNumber(evalArg(args.getOrElse(2) { "0" })) ?: 0.0
                val pv = toNumber(evalArg(args.getOrElse(3) { "0" })) ?: 0.0
                val res = if (rate == 0.0) -(pv + pmt * nper)
                else {
                    val factor = (1.0 + rate).pow(nper)
                    -(pv * factor + pmt * ((factor - 1.0) / rate))
                }
                EvalVal.Num(res)
            }
            "PV" -> {
                val rate = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val nper = toNumber(evalArg(args.getOrElse(1) { "1" })) ?: 1.0
                val pmt = toNumber(evalArg(args.getOrElse(2) { "0" })) ?: 0.0
                val fv = toNumber(evalArg(args.getOrElse(3) { "0" })) ?: 0.0
                val res = if (rate == 0.0) -(fv + pmt * nper)
                else {
                    val factor = (1.0 + rate).pow(nper)
                    -(fv + pmt * ((factor - 1.0) / rate)) / factor
                }
                EvalVal.Num(res)
            }
            "NPV" -> {
                val rate = toNumber(evalArg(args.getOrElse(0) { "0" })) ?: 0.0
                val flows = collectNumbers(args.drop(1))
                var npv = 0.0
                flows.forEachIndexed { idx, cf ->
                    npv += cf / (1.0 + rate).pow((idx + 1).toDouble())
                }
                EvalVal.Num(npv)
            }

            // ===== DATE & TIME =====
            "TODAY", "NOW" -> {
                val cal = Calendar.getInstance()
                val d = String.format(
                    Locale.US, "%04d-%02d-%02d",
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)
                )
                EvalVal.Str(d)
            }
            "YEAR" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val yr = Regex("(\\d{4})").find(s)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Calendar.getInstance().get(Calendar.YEAR)
                EvalVal.Num(yr.toDouble())
            }
            "MONTH" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val m = Regex("\\d{4}-(\\d{1,2})").find(s)?.groupValues?.get(1)?.toIntOrNull()
                    ?: (Calendar.getInstance().get(Calendar.MONTH) + 1)
                EvalVal.Num(m.toDouble())
            }
            "DAY" -> {
                val s = toStr(evalArg(args.getOrElse(0) { "" }))
                val d = Regex("\\d{4}-\\d{1,2}-(\\d{1,2})").find(s)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
                EvalVal.Num(d.toDouble())
            }

            else -> EvalVal.Err("#NAME?")
        }
    }

    // ===================== REAL PIVOT TABLE ENGINE (Зведені таблиці) =====================

    fun buildPivotTable(
        sourceSheet: SheetData,
        workbook: WorkbookData?,
        config: PivotTableConfig,
        isUk: Boolean
    ): PivotResult {
        if (sourceSheet.rows.size < 2) {
            return PivotResult(
                headers = listOf(if (isUk) "Недостатньо даних" else "Not enough rows"),
                rows = emptyList(),
                grandTotalRow = emptyList()
            )
        }
        val headerRow = sourceSheet.rows.first()
        val dataRows = sourceSheet.rows.drop(1).filter { row -> row.any { it.isNotBlank() } }

        // Evaluate all cells once so Pivot respects formulas!
        val evalRows = dataRows.map { row ->
            row.map { cell -> evaluateCell(cell, sourceSheet, workbook) }
        }.filter { row ->
            val fCol = config.filterFieldCol
            val fVal = config.filterValue
            if (fCol != null && !fVal.isNullOrBlank()) {
                row.getOrNull(fCol).orEmpty().equals(fVal, ignoreCase = true)
            } else true
        }

        val rowFieldName = headerRow.getOrNull(config.rowFieldCol).orEmpty()
            .ifBlank { OfficeDocumentEngine.colIndexToName(config.rowFieldCol) }
        val valFieldName = headerRow.getOrNull(config.valueFieldCol).orEmpty()
            .ifBlank { OfficeDocumentEngine.colIndexToName(config.valueFieldCol) }

        val rowKeys = evalRows.map { it.getOrNull(config.rowFieldCol).orEmpty().ifBlank { "(—)" } }.distinct()

        fun aggregate(values: List<Double>, rawCount: Int, grandSum: Double): String {
            return when (config.aggregation) {
                PivotAggregation.SUM -> formatDouble(values.sum())
                PivotAggregation.COUNT -> rawCount.toString()
                PivotAggregation.AVERAGE -> if (values.isEmpty()) "0" else formatDouble(values.average())
                PivotAggregation.MIN -> if (values.isEmpty()) "0" else formatDouble(values.minOrNull() ?: 0.0)
                PivotAggregation.MAX -> if (values.isEmpty()) "0" else formatDouble(values.maxOrNull() ?: 0.0)
                PivotAggregation.PERCENT_OF_TOTAL -> {
                    if (grandSum == 0.0) "0%" else "${formatDouble((values.sum() / grandSum) * 100.0)}%"
                }
            }
        }

        val allNumericValues = evalRows.mapNotNull { it.getOrNull(config.valueFieldCol)?.replace(",", ".")?.toDoubleOrNull() }
        val grandSum = allNumericValues.sum()

        val colField = config.columnFieldCol
        if (colField == null || colField == config.rowFieldCol) {
            // 1D Pivot Table: Row Label | Aggregated Value | Count | Share %
            val headers = listOf(
                rowFieldName,
                "${config.aggregation.name}: $valFieldName",
                if (isUk) "К-сть" else "Count",
                if (isUk) "Частка %" else "Share %"
            )
            val rows = rowKeys.map { rk ->
                val matching = evalRows.filter { it.getOrNull(config.rowFieldCol).orEmpty().ifBlank { "(—)" } == rk }
                val nums = matching.mapNotNull { it.getOrNull(config.valueFieldCol)?.replace(",", ".")?.toDoubleOrNull() }
                val share = if (grandSum == 0.0) "0%" else "${formatDouble((nums.sum() / grandSum) * 100.0)}%"
                listOf(
                    rk,
                    aggregate(nums, matching.size, grandSum),
                    matching.size.toString(),
                    share
                )
            }
            val totalRow = listOf(
                if (isUk) "Разом (Grand Total)" else "Grand Total",
                aggregate(allNumericValues, evalRows.size, grandSum),
                evalRows.size.toString(),
                "100%"
            )
            return PivotResult(headers, rows, totalRow)
        } else {
            // 2D Cross-Tab Matrix Pivot Table: Row Label | ColKey1 | ColKey2 | ... | Row Total
            val colKeys = evalRows.map { it.getOrNull(colField).orEmpty().ifBlank { "(—)" } }.distinct()
            val totalLabel = if (isUk) "Разом" else "Total"
            val headers = listOf(rowFieldName) + colKeys + listOf(totalLabel)

            val rows = rowKeys.map { rk ->
                val rowMatching = evalRows.filter { it.getOrNull(config.rowFieldCol).orEmpty().ifBlank { "(—)" } == rk }
                val cells = colKeys.map { ck ->
                    val cellRows = rowMatching.filter { it.getOrNull(colField).orEmpty().ifBlank { "(—)" } == ck }
                    val nums = cellRows.mapNotNull { it.getOrNull(config.valueFieldCol)?.replace(",", ".")?.toDoubleOrNull() }
                    if (cellRows.isEmpty()) "0" else aggregate(nums, cellRows.size, grandSum)
                }
                val rowNums = rowMatching.mapNotNull { it.getOrNull(config.valueFieldCol)?.replace(",", ".")?.toDoubleOrNull() }
                listOf(rk) + cells + listOf(aggregate(rowNums, rowMatching.size, grandSum))
            }

            val colTotals = colKeys.map { ck ->
                val colMatching = evalRows.filter { it.getOrNull(colField).orEmpty().ifBlank { "(—)" } == ck }
                val nums = colMatching.mapNotNull { it.getOrNull(config.valueFieldCol)?.replace(",", ".")?.toDoubleOrNull() }
                aggregate(nums, colMatching.size, grandSum)
            }
            val grandRow = listOf(if (isUk) "Разом (Total)" else "Grand Total") + colTotals + listOf(
                aggregate(allNumericValues, evalRows.size, grandSum)
            )
            return PivotResult(headers, rows, grandRow)
        }
    }

    fun pivotResultToSheet(sheetName: String, pivot: PivotResult): SheetData {
        val allRows = buildList {
            add(pivot.headers)
            addAll(pivot.rows)
            if (pivot.grandTotalRow.isNotEmpty()) add(pivot.grandTotalRow)
        }
        val styles = mutableMapOf<String, CellStyle>()
        // Bold header row and grand total row
        pivot.headers.indices.forEach { c ->
            styles["0:$c"] = CellStyle(bold = true, fillColorHex = "#E8DFD1")
        }
        val lastRowIdx = allRows.lastIndex
        if (lastRowIdx > 0) {
            pivot.grandTotalRow.indices.forEach { c ->
                styles["$lastRowIdx:$c"] = CellStyle(bold = true, fillColorHex = "#F3E5D8")
            }
        }
        return SheetData(
            name = sheetName,
            rows = allRows,
            boldHeader = true,
            cellStyles = styles,
            freezeHeaderRow = true
        )
    }

    // ===================== DATA TOOLS (SORT, FILTER, DEDUPE, TRANSPOSE, CHARTS) =====================

    fun sortSheetByColumn(
        sheet: SheetData,
        workbook: WorkbookData?,
        colIndex: Int,
        ascending: Boolean,
        hasHeaderRow: Boolean = true
    ): SheetData {
        if (sheet.rows.size <= if (hasHeaderRow) 2 else 1) return sheet
        val header = if (hasHeaderRow) listOf(sheet.rows.first()) else emptyList()
        val body = if (hasHeaderRow) sheet.rows.drop(1) else sheet.rows
        val sorted = body.sortedWith { r1, r2 ->
            val v1 = evaluateCell(r1.getOrNull(colIndex).orEmpty(), sheet, workbook).trim()
            val v2 = evaluateCell(r2.getOrNull(colIndex).orEmpty(), sheet, workbook).trim()
            val n1 = v1.replace(",", ".").toDoubleOrNull()
            val n2 = v2.replace(",", ".").toDoubleOrNull()
            val cmp = when {
                v1.isEmpty() && v2.isEmpty() -> 0
                v1.isEmpty() -> 1
                v2.isEmpty() -> -1
                n1 != null && n2 != null -> n1.compareTo(n2)
                else -> v1.compareTo(v2, ignoreCase = true)
            }
            if (ascending) cmp else -cmp
        }
        return sheet.copy(rows = header + sorted)
    }

    fun removeDuplicateRows(sheet: SheetData): Pair<SheetData, Int> {
        val seen = LinkedHashSet<List<String>>()
        val kept = mutableListOf<List<String>>()
        var removed = 0
        sheet.rows.forEachIndexed { idx, row ->
            val norm = row.map { it.trim() }
            if (idx == 0 || norm.all { it.isEmpty() } || seen.add(norm)) {
                kept.add(row)
            } else {
                removed++
            }
        }
        return sheet.copy(rows = kept) to removed
    }

    fun transposeSheet(sheet: SheetData): SheetData {
        if (sheet.rows.isEmpty()) return sheet
        val maxCols = sheet.rows.maxOfOrNull { it.size } ?: return sheet
        val transposed = (0 until maxCols).map { c ->
            sheet.rows.indices.map { r -> sheet.rows[r].getOrNull(c).orEmpty() }
        }
        return sheet.copy(rows = transposed, cellStyles = emptyMap())
    }

    fun extractChartSeries(
        sheet: SheetData,
        workbook: WorkbookData?,
        labelCol: Int,
        valueCol: Int
    ): List<ChartDataPoint> {
        if (sheet.rows.size < 2) return emptyList()
        return sheet.rows.drop(1).mapNotNull { row ->
            val rawVal = evaluateCell(row.getOrNull(valueCol).orEmpty(), sheet, workbook)
            val num = rawVal.replace(",", ".").replace(" ", "").removeSuffix("%").toDoubleOrNull()
                ?: return@mapNotNull null
            val lbl = evaluateCell(row.getOrNull(labelCol).orEmpty(), sheet, workbook).ifBlank { "Row" }
            ChartDataPoint(lbl, num)
        }.take(24)
    }

    fun columnQuickStats(
        sheet: SheetData,
        workbook: WorkbookData?,
        colIndex: Int
    ): Map<String, String> {
        val nums = sheet.rows.drop(1).mapNotNull { row ->
            evaluateCell(row.getOrNull(colIndex).orEmpty(), sheet, workbook)
                .replace(",", ".")
                .toDoubleOrNull()
        }
        if (nums.isEmpty()) return emptyMap()
        return linkedMapOf(
            "SUM" to formatDouble(nums.sum()),
            "AVG" to formatDouble(nums.average()),
            "COUNT" to nums.size.toString(),
            "MIN" to formatDouble(nums.minOrNull() ?: 0.0),
            "MAX" to formatDouble(nums.maxOrNull() ?: 0.0)
        )
    }
}
