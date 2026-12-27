package com.lbnstudio.app

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class LbnDocxExporterTest {
    @Test fun createsValidDocxPackageWithStyledContentAndEscapedText() {
        val bytes = LbnDocxExporter.render("Indian Polity", "# Topic\n\nA doctrine & its <elements>.\n\n- First point")
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        assertNotNull(entries["[Content_Types].xml"])
        assertNotNull(entries["_rels/.rels"])
        assertNotNull(entries["word/styles.xml"])
        val document = entries["word/document.xml"] ?: error("Missing document.xml")
        assertTrue(document.contains("Heading1"))
        assertTrue(document.contains("A doctrine &amp; its &lt;elements&gt;."))
        assertTrue(document.contains("• First point"))
        assertTrue(entries["word/_rels/document.xml.rels"]!!.contains("styles.xml"))
    }
}
