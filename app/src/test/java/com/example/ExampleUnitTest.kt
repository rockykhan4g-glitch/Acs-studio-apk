package com.example

import com.example.builder.AxmlBinaryBuilder
import com.example.editor.EditorHelper
import com.example.editor.SyntaxHighlighter
import com.example.localization.stringsFor
import com.example.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Adler32

class ExampleUnitTest {

    @Test
    fun `binary axml manifest has valid RES_XML_TYPE header`() {
        val bytes = AxmlBinaryBuilder.buildBinaryManifest(
            packageName = "com.acs.demo",
            appName = "Demo App",
            versionName = "1.0",
            versionCode = 1
        )
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x0003.toShort(), buf.getShort(0))
        assertEquals(bytes.size, buf.getInt(4))
    }

    @Test
    fun `minimal classes dex has valid dex 035 magic and adler32 checksum`() {
        val dex = AxmlBinaryBuilder.buildMinimalClassesDex()
        val magic = String(dex.copyOfRange(0, 8), Charsets.US_ASCII)
        assertEquals("dex\n035\u0000", magic)

        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val storedAdler = buf.getInt(8)
        val computedAdler = Adler32().apply { update(dex, 12, dex.size - 12) }.value.toInt()
        assertEquals(computedAdler, storedAdler)
    }

    @Test
    fun `auto indent and search replace work accurately`() {
        val prev = "  if (ok) {"
        val after = "  if (ok) {\n"
        assertEquals("  if (ok) {\n    ", EditorHelper.applyAutoIndent(prev, after))

        val matches = EditorHelper.findMatchRanges("hello world hello", "hello")
        assertEquals(2, matches.size)
        assertEquals("hi world hi", EditorHelper.replaceAll("hello world hello", "hello", "hi"))
    }

    @Test
    fun `syntax highlighter preserves exact text across languages`() {
        val kt = "fun main() { val x = \"acs\" // comment\n}"
        val html = "<html><body class=\"dark\">Hello</body></html>"
        val json = "{\"name\": \"ACS\", \"ok\": true}"
        assertEquals(kt, SyntaxHighlighter.highlight(kt, "kt", true).text)
        assertEquals(html, SyntaxHighlighter.highlight(html, "html", true).text)
        assertEquals(json, SyntaxHighlighter.highlight(json, "json", false).text)
    }

    @Test
    fun `bilingual and bangla localization strings are populated`() {
        val en = stringsFor(AppLanguage.ENGLISH)
        val bn = stringsFor(AppLanguage.BANGLA)
        val dual = stringsFor(AppLanguage.BILINGUAL)
        assertTrue(en.getStarted.isNotBlank())
        assertTrue(bn.getStarted.isNotBlank())
        assertTrue(dual.htmlToApk.contains("HTML"))
    }
}
