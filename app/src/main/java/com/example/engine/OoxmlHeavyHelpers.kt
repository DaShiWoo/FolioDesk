package com.example.engine

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared industrial OOXML DOM, Relationship, Color/HSL Transform, Image Extraction,
 * and @font-face CSS utilities used by PptxHeavyHtmlEngine and WordHeavyHtmlEngine.
 */
internal object OoxmlHeavyHelpers {

    fun parseDomXml(xmlRaw: String?): Document? {
        if (xmlRaw.isNullOrBlank()) return null
        val sanitized = OfficeDocumentEngine.sanitizeXmlForPullParser(xmlRaw)
        if (!sanitized.startsWith("<")) return null
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            factory.newDocumentBuilder().parse(InputSource(StringReader(sanitized)))
        }.getOrNull()
    }

    fun parseDomEntry(entries: Map<String, ByteArray>, path: String?): Document? {
        if (path.isNullOrBlank()) return null
        val text = OfficeDocumentEngine.findTextEntry(entries, path) ?: return null
        return parseDomXml(text)
    }

    fun localName(node: Node): String {
        val raw = node.nodeName ?: return ""
        return raw.substringAfter(':')
    }

    fun childElements(parent: Node): List<Element> {
        val list = ArrayList<Element>()
        val cn = parent.childNodes
        for (i in 0 until cn.length) {
            val n = cn.item(i)
            if (n is Element) list.add(n)
        }
        return list
    }

    fun firstChild(parent: Node, local: String): Element? {
        val cn = parent.childNodes
        for (i in 0 until cn.length) {
            val n = cn.item(i)
            if (n is Element && localName(n) == local) return n
        }
        return null
    }

    fun childrenNamed(parent: Node, local: String): List<Element> {
        val list = ArrayList<Element>()
        val cn = parent.childNodes
        for (i in 0 until cn.length) {
            val n = cn.item(i)
            if (n is Element && localName(n) == local) list.add(n)
        }
        return list
    }

    fun findDescendant(parent: Node, local: String): Element? {
        val cn = parent.childNodes
        for (i in 0 until cn.length) {
            val n = cn.item(i)
            if (n is Element) {
                if (localName(n) == local) return n
                findDescendant(n, local)?.let { return it }
            }
        }
        return null
    }

    fun findAllDescendants(parent: Node, local: String): List<Element> {
        val out = ArrayList<Element>()
        fun walk(n: Node) {
            val cn = n.childNodes
            for (i in 0 until cn.length) {
                val child = cn.item(i)
                if (child is Element) {
                    if (localName(child) == local) out.add(child)
                    walk(child)
                }
            }
        }
        walk(parent)
        return out
    }

    fun attr(el: Element?, localName: String): String {
        if (el == null) return ""
        el.getAttribute(localName)?.takeIf { it.isNotEmpty() }?.let { return it }
        val attrs = el.attributes ?: return ""
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val n = a.nodeName ?: continue
            if (n == localName || n.substringAfter(':') == localName) {
                return a.nodeValue ?: ""
            }
        }
        return ""
    }

    fun parseThemeSchemeColors(themeDoc: Document?): MutableMap<String, String> {
        val map = LinkedHashMap<String, String>()
        val root = themeDoc?.documentElement ?: return map
        val clrScheme = findDescendant(root, "clrScheme") ?: return map
        val keys = setOf("dk1", "lt1", "dk2", "lt2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")
        for (child in childElements(clrScheme)) {
            val k = localName(child)
            if (k !in keys) continue
            val srgb = firstChild(child, "srgbClr")
            val sys = firstChild(child, "sysClr")
            val hex = when {
                srgb != null -> normalizeHex6(attr(srgb, "val"))
                sys != null -> normalizeHex6(attr(sys, "lastClr")).ifEmpty { normalizeHex6(attr(sys, "val")) }
                else -> ""
            }
            if (hex.isNotEmpty()) map[k] = hex
        }
        if ("dk1" !in map) map["dk1"] = "#1F2421"
        if ("lt1" !in map) map["lt1"] = "#FFFFFF"
        if ("dk2" !in map) map["dk2"] = "#3A3F3B"
        if ("lt2" !in map) map["lt2"] = "#F4EFE6"
        return map
    }

    /**
     * Resolves DrawingML color element (<a:srgbClr>, <a:schemeClr>, <a:sysClr>, <a:prstClr>)
     * and applies child color transforms: lumMod, lumOff, tint, shade, alpha.
     * Returns CSS color string (#RRGGBB or rgba(r,g,b,a)).
     */
    fun resolveDrawingColorCss(
        colorNode: Element?,
        themeColors: Map<String, String>,
        clrMap: Map<String, String>,
        phClrCss: String? = null
    ): String? {
        if (colorNode == null) return null
        val tag = localName(colorNode)
        val baseHex: String = when (tag) {
            "srgbClr" -> normalizeHex6(attr(colorNode, "val"))
            "sysClr" -> normalizeHex6(attr(colorNode, "lastClr")).ifEmpty {
                when (attr(colorNode, "val").lowercase()) {
                    "windowtext", "captiontext", "menutext" -> "#000000"
                    "window", "highlighttext" -> "#FFFFFF"
                    else -> "#222222"
                }
            }
            "prstClr" -> presetColorToHex(attr(colorNode, "val"))
            "schemeClr" -> {
                val key = attr(colorNode, "val")
                if (key == "phClr" && !phClrCss.isNullOrBlank()) {
                    phClrCss.takeIf { it.startsWith("#") && it.length == 7 } ?: return phClrCss
                } else {
                    val mappedKey = clrMap[key] ?: key
                    themeColors[mappedKey] ?: themeColors[key] ?: when (mappedKey) {
                        "lt1", "bg1" -> "#FFFFFF"
                        "dk1", "tx1" -> "#1F2421"
                        "lt2", "bg2" -> "#EFECE6"
                        "dk2", "tx2" -> "#44494E"
                        else -> ""
                    }
                }
            }
            "scrgbClr" -> {
                val r = ((attr(colorNode, "r").toDoubleOrNull() ?: 0.0) / 100000.0 * 255.0).roundToInt().coerceIn(0, 255)
                val g = ((attr(colorNode, "g").toDoubleOrNull() ?: 0.0) / 100000.0 * 255.0).roundToInt().coerceIn(0, 255)
                val b = ((attr(colorNode, "b").toDoubleOrNull() ?: 0.0) / 100000.0 * 255.0).roundToInt().coerceIn(0, 255)
                String.format(Locale.US, "#%02X%02X%02X", r, g, b)
            }
            else -> ""
        }
        if (baseHex.length != 7) return null

        var r = baseHex.substring(1, 3).toInt(16)
        var g = baseHex.substring(3, 5).toInt(16)
        var b = baseHex.substring(5, 7).toInt(16)
        var alpha = 1.0

        val children = childElements(colorNode)
        if (children.isNotEmpty()) {
            var hsl = rgbToHsl(r, g, b)
            var hslDirty = false
            for (mod in children) {
                val modVal = (attr(mod, "val").toDoubleOrNull() ?: 0.0) / 100000.0
                when (localName(mod)) {
                    "lumMod" -> {
                        hsl[2] = (hsl[2] * modVal).coerceIn(0.0, 1.0)
                        hslDirty = true
                    }
                    "lumOff" -> {
                        hsl[2] = (hsl[2] + modVal).coerceIn(0.0, 1.0)
                        hslDirty = true
                    }
                    "satMod" -> {
                        hsl[1] = (hsl[1] * modVal).coerceIn(0.0, 1.0)
                        hslDirty = true
                    }
                    "satOff" -> {
                        hsl[1] = (hsl[1] + modVal).coerceIn(0.0, 1.0)
                        hslDirty = true
                    }
                    "tint" -> {
                        if (hslDirty) {
                            val rgb = hslToRgb(hsl[0], hsl[1], hsl[2])
                            r = rgb[0]; g = rgb[1]; b = rgb[2]
                            hslDirty = false
                        }
                        r = (r * modVal + 255.0 * (1.0 - modVal)).roundToInt().coerceIn(0, 255)
                        g = (g * modVal + 255.0 * (1.0 - modVal)).roundToInt().coerceIn(0, 255)
                        b = (b * modVal + 255.0 * (1.0 - modVal)).roundToInt().coerceIn(0, 255)
                        hsl = rgbToHsl(r, g, b)
                    }
                    "shade" -> {
                        if (hslDirty) {
                            val rgb = hslToRgb(hsl[0], hsl[1], hsl[2])
                            r = rgb[0]; g = rgb[1]; b = rgb[2]
                            hslDirty = false
                        }
                        r = (r * modVal).roundToInt().coerceIn(0, 255)
                        g = (g * modVal).roundToInt().coerceIn(0, 255)
                        b = (b * modVal).roundToInt().coerceIn(0, 255)
                        hsl = rgbToHsl(r, g, b)
                    }
                    "alpha" -> {
                        alpha = modVal.coerceIn(0.0, 1.0)
                    }
                }
            }
            if (hslDirty) {
                val rgb = hslToRgb(hsl[0], hsl[1], hsl[2])
                r = rgb[0]; g = rgb[1]; b = rgb[2]
            }
        }

        return if (alpha < 0.995) {
            String.format(Locale.US, "rgba(%d,%d,%d,%.3f)", r, g, b, alpha)
        } else {
            String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        }
    }

    fun findColorChild(parent: Element?): Element? {
        if (parent == null) return null
        val cTags = setOf("srgbClr", "schemeClr", "sysClr", "prstClr", "scrgbClr")
        return childElements(parent).firstOrNull { localName(it) in cTags }
    }

    fun resolveSolidFillCss(
        container: Element?,
        themeColors: Map<String, String>,
        clrMap: Map<String, String>,
        phClrCss: String? = null
    ): String? {
        if (container == null) return null
        val solid = firstChild(container, "solidFill") ?: return null
        return resolveDrawingColorCss(findColorChild(solid), themeColors, clrMap, phClrCss)
    }

    fun resolveGradFillCss(
        container: Element?,
        themeColors: Map<String, String>,
        clrMap: Map<String, String>,
        phClrCss: String? = null
    ): String? {
        if (container == null) return null
        val grad = firstChild(container, "gradFill") ?: return null
        val gsLst = firstChild(grad, "gsLst") ?: return null
        val stops = childrenNamed(gsLst, "gs").mapNotNull { gs ->
            val pos = (attr(gs, "pos").toDoubleOrNull() ?: 0.0) / 1000.0
            val col = resolveDrawingColorCss(findColorChild(gs), themeColors, clrMap, phClrCss) ?: return@mapNotNull null
            "${col} ${String.format(Locale.US, "%.1f", pos.coerceIn(0.0, 100.0))}%"
        }
        if (stops.isEmpty()) return null
        if (stops.size == 1) return stops[0].substringBefore(' ')
        val lin = firstChild(grad, "lin")
        return if (lin != null) {
            val angRaw = (attr(lin, "ang").toDoubleOrNull() ?: 0.0) / 60000.0
            // DrawingML 0deg is left->right (CSS 90deg)
            val cssDeg = (angRaw + 90.0) % 360.0
            "linear-gradient(${String.format(Locale.US, "%.1f", cssDeg)}deg, ${stops.joinToString(", ")})"
        } else {
            "linear-gradient(135deg, ${stops.joinToString(", ")})"
        }
    }

    private fun rgbToHsl(rInt: Int, gInt: Int, bInt: Int): DoubleArray {
        val r = rInt / 255.0
        val g = gInt / 255.0
        val b = bInt / 255.0
        val max = max(r, max(g, b))
        val min = min(r, min(g, b))
        var h = 0.0
        val s: Double
        val l = (max + min) / 2.0
        if (max == min) {
            h = 0.0; s = 0.0
        } else {
            val d = max - min
            s = if (l > 0.5) d / (2.0 - max - min) else d / (max + min)
            h = when (max) {
                r -> (g - b) / d + (if (g < b) 6.0 else 0.0)
                g -> (b - r) / d + 2.0
                else -> (r - g) / d + 4.0
            }
            h /= 6.0
        }
        return doubleArrayOf(h, s, l)
    }

    private fun hslToRgb(h: Double, s: Double, l: Double): IntArray {
        if (s == 0.0) {
            val v = (l * 255.0).roundToInt().coerceIn(0, 255)
            return intArrayOf(v, v, v)
        }
        fun hue2rgb(p: Double, q: Double, tIn: Double): Double {
            var t = tIn
            if (t < 0.0) t += 1.0
            if (t > 1.0) t -= 1.0
            return when {
                t < 1.0 / 6.0 -> p + (q - p) * 6.0 * t
                t < 1.0 / 2.0 -> q
                t < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - t) * 6.0
                else -> p
            }
        }
        val q = if (l < 0.5) l * (1.0 + s) else l + s - l * s
        val p = 2.0 * l - q
        val r = (hue2rgb(p, q, h + 1.0 / 3.0) * 255.0).roundToInt().coerceIn(0, 255)
        val g = (hue2rgb(p, q, h) * 255.0).roundToInt().coerceIn(0, 255)
        val b = (hue2rgb(p, q, h - 1.0 / 3.0) * 255.0).roundToInt().coerceIn(0, 255)
        return intArrayOf(r, g, b)
    }

    fun normalizeHex6(raw: String): String {
        val hex = raw.trim().removePrefix("#").uppercase()
        return if (hex.length == 6 && hex.all { it in "0123456789ABCDEF" }) "#$hex" else ""
    }

    fun applyWordTintShade(hex: String, tintHex: String, shadeHex: String): String {
        if (hex.length != 7 || !hex.startsWith("#")) return hex
        var r = hex.substring(1, 3).toIntOrNull(16) ?: return hex
        var g = hex.substring(3, 5).toIntOrNull(16) ?: return hex
        var b = hex.substring(5, 7).toIntOrNull(16) ?: return hex
        val tintVal = tintHex.trim().toIntOrNull(16)
        if (tintVal != null && tintVal in 1..255) {
            val f = tintVal / 255.0
            r = (r * f + 255.0 * (1.0 - f)).roundToInt().coerceIn(0, 255)
            g = (g * f + 255.0 * (1.0 - f)).roundToInt().coerceIn(0, 255)
            b = (b * f + 255.0 * (1.0 - f)).roundToInt().coerceIn(0, 255)
        }
        val shadeVal = shadeHex.trim().toIntOrNull(16)
        if (shadeVal != null && shadeVal in 1..255) {
            val f = shadeVal / 255.0
            r = (r * f).roundToInt().coerceIn(0, 255)
            g = (g * f).roundToInt().coerceIn(0, 255)
            b = (b * f).roundToInt().coerceIn(0, 255)
        }
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun presetColorToHex(name: String): String = when (name.lowercase()) {
        "black" -> "#000000"
        "white" -> "#FFFFFF"
        "red" -> "#FF0000"
        "green" -> "#008000"
        "blue" -> "#0000FF"
        "yellow" -> "#FFFF00"
        "cyan", "aqua" -> "#00FFFF"
        "magenta", "fuchsia" -> "#FF00FF"
        "gray", "grey" -> "#808080"
        "lightgray", "lightgrey" -> "#D3D3D3"
        "darkgray", "darkgrey" -> "#A9A9A9"
        "orange" -> "#FFA500"
        "navy" -> "#000080"
        "teal" -> "#008080"
        else -> ""
    }

    fun extractImageToMediaDir(
        entries: Map<String, ByteArray>,
        baseDir: String,
        target: String?,
        fallbackFolder: String,
        mediaOutputDir: File,
        prefix: String
    ): String {
        if (target.isNullOrBlank()) return ""
        val resolved = OfficeDocumentEngine.resolveZipTarget(baseDir, target)
        val fallbackMedia = "$fallbackFolder/${target.substringAfterLast('/')}"
        val actualKey = OfficeDocumentEngine.findEntryKey(entries, resolved)
            ?: OfficeDocumentEngine.findEntryKey(entries, fallbackMedia)
            ?: return ""
        val bytes = entries[actualKey] ?: return ""
        if (bytes.size !in 32..24_000_000) return ""
        val ext = actualKey.substringAfterLast('.', "png").lowercase()
        if (ext == "wmf" || ext == "emf") return "" // Vector metafiles not directly decodable in Chromium img
        mediaOutputDir.mkdirs()
        val outFile = File(mediaOutputDir, "${prefix}_${bytes.size}.$ext")
        return runCatching {
            if (!outFile.exists()) outFile.writeBytes(bytes)
            outFile.toURI().toString()
        }.getOrDefault("")
    }

    fun buildEmbeddedFontFaceCss(
        fontProfile: DocumentFontProfile?,
        customFontPath: String?
    ): String {
        val sb = StringBuilder()
        if (!customFontPath.isNullOrBlank()) {
            val f = File(customFontPath)
            if (f.exists()) {
                val formatHint = if (f.extension.equals("otf", true)) "opentype" else "truetype"
                sb.append("@font-face{font-family:'FolioUserFont';src:url('${f.toURI()}') format('$formatHint');font-display:swap;}\n")
            }
        }
        fontProfile?.embeddedFonts?.forEach { info ->
            val path = info.sourceFilePath ?: return@forEach
            val f = File(path)
            if (f.exists()) {
                val formatHint = if (f.extension.equals("otf", true)) "opentype" else "truetype"
                val fam = escapeCssString(info.displayName)
                sb.append("@font-face{font-family:'$fam';src:url('${f.toURI()}') format('$formatHint');font-display:swap;}\n")
            }
        }
        return sb.toString()
    }

    fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    fun escapeCssString(s: String): String = s
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\"", "\\\"")
}
