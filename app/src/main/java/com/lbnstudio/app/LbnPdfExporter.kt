package com.lbnstudio.app

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Small, dependency-free local PDF renderer for exported lecture notes. */
object LbnPdfExporter {
    fun render(title: String, markdown: String): ByteArray {
        val document = PdfDocument()
        val output = ByteArrayOutputStream()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f
            color = android.graphics.Color.rgb(35, 35, 40)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val heading = Paint(body).apply {
            textSize = 17f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val subheading = Paint(body).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val footer = Paint(body).apply { textSize = 8f; color = android.graphics.Color.GRAY }
        var pageNumber = 0
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
        var canvas = page.canvas
        var y = 54f

        fun nextPage() {
            document.finishPage(page)
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
            canvas = page.canvas
            y = 54f
        }
        fun drawWrapped(text: String, paint: Paint, indent: Float = 0f, lineGap: Float = 4f) {
            val available = pageWidth - margin * 2 - indent
            val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            var line = ""
            val lines = mutableListOf<String>()
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) <= available) line = candidate
                else {
                    if (line.isNotEmpty()) lines += line
                    line = word
                }
            }
            if (line.isNotEmpty()) lines += line
            if (lines.isEmpty()) lines += ""
            val lineHeight = paint.textSize * 1.45f
            for (part in lines) {
                if (y + lineHeight + 34f > pageHeight) nextPage()
                canvas.drawText(part, margin + indent, y, paint)
                y += lineHeight
            }
            y += lineGap
        }

        drawWrapped(title, heading, lineGap = 12f)
        markdown.lines().forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.isBlank() -> y += 4f
                line.startsWith("# ") -> drawWrapped(line.removePrefix("# "), heading, lineGap = 8f)
                line.startsWith("## ") -> drawWrapped(line.removePrefix("## "), subheading, lineGap = 6f)
                line.startsWith("### ") -> drawWrapped(line.removePrefix("### "), subheading, lineGap = 4f)
                line.startsWith("- ") || line.startsWith("* ") ->
                    drawWrapped("• " + line.drop(2), body, indent = 12f)
                else -> drawWrapped(line.replace(Regex("\\*\\*(.*?)\\*\\*"), "\$1")
                    .replace(Regex("`([^`]+)`"), "\$1"), body)
            }
        }
        canvas.drawText("LBN Studio · Local export · Page $pageNumber", margin, pageHeight - 22f, footer)
        document.finishPage(page)
        document.writeTo(output)
        document.close()
        return output.toByteArray()
    }
}
