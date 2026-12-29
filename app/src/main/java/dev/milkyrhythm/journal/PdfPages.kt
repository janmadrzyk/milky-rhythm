package dev.milkyrhythm.journal

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

internal class PdfPages {
    private val document = PdfDocument()
    private val margin = 44f
    private val bottom = 788f
    private val contentWidth = 595f - margin * 2
    private var page: PdfDocument.Page? = null
    private var number = 0
    private var y = 0f

    fun newPage() {
        finishPage()
        number++
        val next = document.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
        page = next
        next.canvas.reportText(APP_NAME, margin, 33f, size = 10f, color = reportMuted)
        next.canvas.reportText(JournalMessage.Page.text(number), 595f - margin, 814f, size = 9f, color = reportMuted, align = Paint.Align.RIGHT)
        y = 52f
    }

    fun reserve(height: Float) {
        if (page == null || y + height > bottom) newPage()
    }

    fun gap(height: Float = 8f) {
        y += height
    }

    fun text(value: String, size: Float = 11f, bold: Boolean = false, color: Int = reportInk) {
        if (value.isBlank()) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        fun layout(start: Int, end: Int) = StaticLayout.Builder.obtain(value, start, end, paint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(2f, 1f)
            .build()
        val full = layout(0, value.length)
        var firstLine = 0
        while (firstLine < full.lineCount) {
            val top = full.getLineTop(firstLine)
            var next = firstLine + 1
            reserve((full.getLineTop(next) - top).toFloat())
            while (next < full.lineCount && y + full.getLineTop(next + 1) - top <= bottom) next++
            val part = if (firstLine == 0 && next == full.lineCount) full else {
                layout(full.getLineStart(firstLine), full.getLineVisibleEnd(next - 1))
            }
            if (part.text.isNotEmpty()) {
                val canvas = requireNotNull(page).canvas
                canvas.save()
                canvas.translate(margin, y)
                part.draw(canvas)
                canvas.restore()
            }
            y += part.height
            firstLine = next
        }
    }

    fun graphic(height: Float, draw: (Canvas, Float, Float, Float) -> Unit) {
        reserve(height)
        draw(requireNotNull(page).canvas, margin, y, contentWidth)
        y += height
    }

    fun writeTo(output: OutputStream) {
        finishPage()
        document.writeTo(output)
    }

    fun close() {
        finishPage()
        document.close()
    }

    private fun finishPage() {
        page?.let(document::finishPage)
        page = null
    }
}

internal val reportInk = Color.rgb(37, 41, 34)
internal val reportMuted = Color.rgb(68, 80, 68)
internal val reportGrid = Color.rgb(211, 218, 210)

internal fun Canvas.reportText(
    value: String,
    x: Float,
    baseline: Float,
    size: Float = 9f,
    color: Int = reportInk,
    align: Paint.Align = Paint.Align.LEFT,
) {
    drawText(value, x, baseline, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        textAlign = align
    })
}
