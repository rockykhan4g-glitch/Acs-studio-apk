package com.example.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.ui.theme.SyntaxDarkColors
import com.example.ui.theme.SyntaxLightColors

class SyntaxVisualTransformation(
    private val extension: String,
    private val isDarkTheme: Boolean
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = SyntaxHighlighter.highlight(text.text, extension, isDarkTheme)
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

object SyntaxHighlighter {

    private val kotlinJavaKeywords = setOf(
        "package", "import", "class", "interface", "object", "enum", "sealed", "data",
        "fun", "val", "var", "override", "private", "public", "protected", "internal",
        "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "throw", "new", "extends", "implements", "static", "final", "void", "boolean",
        "int", "long", "float", "double", "char", "byte", "true", "false", "null",
        "this", "super", "companion", "suspend", "inline", "lateinit", "by", "in", "is", "as"
    )

    private val jsKeywords = setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while",
        "switch", "case", "break", "default", "try", "catch", "finally", "throw",
        "async", "await", "import", "export", "from", "class", "extends", "new",
        "true", "false", "null", "undefined", "typeof", "this", "document", "window", "console"
    )

    private val cssKeywords = setOf(
        "display", "flex", "grid", "position", "margin", "padding", "color", "background",
        "border", "border-radius", "width", "height", "max-width", "min-height", "font-size",
        "font-family", "font-weight", "text-align", "align-items", "justify-content", "cursor"
    )

    fun highlight(code: String, extension: String, isDark: Boolean): AnnotatedString {
        if (code.length > 60_000) {
            // Keep large files ultra-snappy on mobile
            return AnnotatedString(code)
        }
        val ext = extension.lowercase()
        val builder = AnnotatedString.Builder(code)
        val plain = if (isDark) SyntaxDarkColors.Plain else SyntaxLightColors.Plain
        val keyword = if (isDark) SyntaxDarkColors.Keyword else SyntaxLightColors.Keyword
        val str = if (isDark) SyntaxDarkColors.StringLiteral else SyntaxLightColors.StringLiteral
        val comment = if (isDark) SyntaxDarkColors.Comment else SyntaxLightColors.Comment
        val number = if (isDark) SyntaxDarkColors.Number else SyntaxLightColors.Number
        val type = if (isDark) SyntaxDarkColors.Type else SyntaxLightColors.Type
        val tag = if (isDark) SyntaxDarkColors.Tag else SyntaxLightColors.Tag
        val attr = if (isDark) SyntaxDarkColors.Attribute else SyntaxLightColors.Attribute
        val annotation = if (isDark) SyntaxDarkColors.Annotation else SyntaxLightColors.Annotation

        builder.addStyle(SpanStyle(color = plain), 0, code.length)

        when (ext) {
            "html", "htm", "xml" -> {
                applyRegex(builder, code, Regex("<(/?[a-zA-Z0-9:_-]+)"), SpanStyle(color = tag, fontWeight = FontWeight.SemiBold), group = 1)
                applyRegex(builder, code, Regex("""\s([a-zA-Z0-9:_-]+)=""")) { match ->
                    val g = match.groups[1] ?: return@applyRegex
                    builder.addStyle(SpanStyle(color = attr), g.range.first, g.range.last + 1)
                }
                applyRegex(builder, code, Regex(""""[^"]*"|'[^']*'"""), SpanStyle(color = str))
                applyRegex(builder, code, Regex("<!--([\\s\\S]*?)-->"), SpanStyle(color = comment, fontStyle = FontStyle.Italic))
            }
            "json" -> {
                applyRegex(builder, code, Regex(""""([^"\\]|\\.)*"\s*:"""), SpanStyle(color = attr, fontWeight = FontWeight.Medium))
                applyRegex(builder, code, Regex(""":\s*"([^"\\]|\\.)*"""")) { match ->
                    val idx = match.value.indexOf('"')
                    if (idx >= 0) {
                        builder.addStyle(SpanStyle(color = str), match.range.first + idx, match.range.last + 1)
                    }
                }
                applyRegex(builder, code, Regex("""\b(true|false|null)\b"""), SpanStyle(color = keyword, fontWeight = FontWeight.SemiBold))
                applyRegex(builder, code, Regex("""\b-?\d+(\.\d+)?\b"""), SpanStyle(color = number))
            }
            "css" -> {
                applyRegex(builder, code, Regex("""([.#]?[a-zA-Z_-][a-zA-Z0-9_-]*)\s*\{"""), SpanStyle(color = tag, fontWeight = FontWeight.SemiBold), group = 1)
                applyRegex(builder, code, Regex("""\b(${cssKeywords.joinToString("|")})\b"""), SpanStyle(color = attr))
                applyRegex(builder, code, Regex("""#[0-9a-fA-F]{3,8}\b|\b\d+(\.\d+)?(px|rem|em|vh|vw|%|s)?\b"""), SpanStyle(color = number))
                applyRegex(builder, code, Regex(""""[^"]*"|'[^']*'"""), SpanStyle(color = str))
                applyRegex(builder, code, Regex("""/\*[\s\S]*?\*/"""), SpanStyle(color = comment, fontStyle = FontStyle.Italic))
            }
            else -> {
                // Kotlin, Java, JS, Gradle
                val kwSet = if (ext == "js" || ext == "mjs" || ext == "ts") jsKeywords else kotlinJavaKeywords
                applyRegex(builder, code, Regex("""\b[A-Z][a-zA-Z0-9_]*\b"""), SpanStyle(color = type))
                applyRegex(builder, code, Regex("""\b(${kwSet.joinToString("|")})\b"""), SpanStyle(color = keyword, fontWeight = FontWeight.SemiBold))
                applyRegex(builder, code, Regex("""@[a-zA-Z_][a-zA-Z0-9_]*"""), SpanStyle(color = annotation))
                applyRegex(builder, code, Regex("""\b\d+(\.\d+)?[fFlL]?\b"""), SpanStyle(color = number))
                applyRegex(builder, code, Regex(""""([^"\\]|\\.)*"|'([^'\\]|\\.)*'|`([^`\\]|\\.)*`"""), SpanStyle(color = str))
                applyRegex(builder, code, Regex("""//.*$""", RegexOption.MULTILINE), SpanStyle(color = comment, fontStyle = FontStyle.Italic))
                applyRegex(builder, code, Regex("""/\*[\s\S]*?\*/"""), SpanStyle(color = comment, fontStyle = FontStyle.Italic))
            }
        }

        return builder.toAnnotatedString()
    }

    private fun applyRegex(
        builder: AnnotatedString.Builder,
        text: String,
        regex: Regex,
        style: SpanStyle,
        group: Int = 0
    ) {
        regex.findAll(text).forEach { match ->
            val g = match.groups[group] ?: return@forEach
            if (!g.range.isEmpty()) {
                builder.addStyle(style, g.range.first, g.range.last + 1)
            }
        }
    }

    private inline fun applyRegex(
        builder: AnnotatedString.Builder,
        text: String,
        regex: Regex,
        block: (MatchResult) -> Unit
    ) {
        regex.findAll(text).forEach(block)
    }
}
