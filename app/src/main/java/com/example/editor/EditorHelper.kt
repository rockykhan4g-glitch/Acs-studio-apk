package com.example.editor

object EditorHelper {

    fun findMatchRanges(content: String, query: String, ignoreCase: Boolean = true): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val results = mutableListOf<IntRange>()
        var index = content.indexOf(query, startIndex = 0, ignoreCase = ignoreCase)
        while (index >= 0) {
            results.add(index until (index + query.length))
            index = content.indexOf(query, startIndex = index + query.length.coerceAtLeast(1), ignoreCase = ignoreCase)
        }
        return results
    }

    fun replaceAll(content: String, query: String, replacement: String, ignoreCase: Boolean = true): String {
        if (query.isEmpty()) return content
        return content.replace(query, replacement, ignoreCase = ignoreCase)
    }

    fun applyAutoIndent(previousText: String, newText: String): String {
        // Trigger when exactly one newline character was inserted
        if (newText.length != previousText.length + 1) return newText
        var diffIndex = -1
        for (i in previousText.indices) {
            if (previousText[i] != newText[i]) {
                diffIndex = i
                break
            }
        }
        if (diffIndex == -1) diffIndex = previousText.length
        if (diffIndex !in newText.indices || newText[diffIndex] != '\n') return newText

        val lineStart = newText.lastIndexOf('\n', startIndex = (diffIndex - 1).coerceAtLeast(0))
            .let { if (it < 0) 0 else it + 1 }
        val currentLine = newText.substring(lineStart, diffIndex)
        val leadingWhitespace = currentLine.takeWhile { it == ' ' || it == '\t' }
        val trimmed = currentLine.trimEnd()
        val extraIndent = if (trimmed.endsWith("{") || trimmed.endsWith("(") || trimmed.endsWith(">")) {
            "  "
        } else {
            ""
        }
        val indent = leadingWhitespace + extraIndent
        if (indent.isEmpty()) return newText
        return newText.substring(0, diffIndex + 1) + indent + newText.substring(diffIndex + 1)
    }

    fun lineStartOffset(content: String, lineNumber1Based: Int): Int {
        if (lineNumber1Based <= 1) return 0
        var line = 1
        for (i in content.indices) {
            if (content[i] == '\n') {
                line++
                if (line == lineNumber1Based) return i + 1
            }
        }
        return content.length
    }
}
