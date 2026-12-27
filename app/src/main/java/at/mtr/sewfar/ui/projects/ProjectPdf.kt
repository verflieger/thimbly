package at.mtr.sewfar.ui.projects

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.style.StyleSpan
import android.text.TextPaint
import android.text.TextUtils
import at.mtr.sewfar.R
import at.mtr.sewfar.data.ProjectDetailState
import at.mtr.sewfar.data.db.FabricEntity
import at.mtr.sewfar.data.db.LinkedFabric
import at.mtr.sewfar.data.db.endedOn
import at.mtr.sewfar.domain.Durations
import at.mtr.sewfar.domain.MachineTemplates
import at.mtr.sewfar.domain.MachineType
import at.mtr.sewfar.ui.common.fieldLabel
import at.mtr.sewfar.ui.common.formatDuration
import at.mtr.sewfar.ui.common.formatAmount
import at.mtr.sewfar.ui.common.formatWidth
import at.mtr.sewfar.domain.LengthUnits
import at.mtr.sewfar.ui.common.label
import at.mtr.sewfar.ui.library.colourWords
import at.mtr.sewfar.ui.library.linkedFabricTitle
import at.mtr.sewfar.ui.library.Stash
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max

/** A linked machine setting with its machine's type, values and notes, for the sheet. */
data class SheetSetup(val setupId: String, val type: MachineType, val values: Map<String, String>, val notes: String = "")

/**
 * The project sheet (SPEC 3.6): an A4 PDF of what the project page shows, without the person's measurements.
 * Content is cut into blocks that never split across pages (notes go line by line); a first pass places them on
 * pages, so the footer can say "page / pages".
 */
object ProjectPdf {
    private const val Mm = 72f / 25.4f // PdfDocument draws in points
    private const val PageW = 595
    private const val PageH = 842
    private const val Margin = 18 * Mm
    private const val ContentW = PageW - 2 * Margin
    private const val CoverW = 70 * Mm // a third of A4
    private const val CoverH = CoverW * 3 / 4
    private const val Gap = 4 * Mm
    private const val TileW = (ContentW - 2 * Gap) / 3
    private const val TileH = TileW * 3 / 4
    private const val Dpi = 150f
    private const val Grey = 0xFF707070.toInt()

    private class Block(val height: Float, val keepWithNext: Boolean = false, val draw: (Canvas) -> Unit)

    /** The laid-out pages: [draw] paints page [n] (from 0) on a canvas of A4 in points. */
    class Sheet(val pageCount: Int, val draw: (n: Int, canvas: Canvas) -> Unit)

    fun write(
        res: Resources, state: ProjectDetailState, setups: List<SheetSetup>, trackTime: Boolean, units: LengthUnits, now: Long,
        photoFile: (String) -> File, out: OutputStream,
    ) {
        val sheet = layOut(res, state, setups, trackTime, units, now, photoFile)
        val doc = PdfDocument()
        try {
            repeat(sheet.pageCount) { n ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PageW, PageH, n + 1).create())
                sheet.draw(n, page.canvas)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    internal fun layOut(
        res: Resources, state: ProjectDetailState, setups: List<SheetSetup>, trackTime: Boolean, units: LengthUnits, now: Long, photoFile: (String) -> File,
    ): Sheet {
        val project = requireNotNull(state.project)
        val locale = res.configuration.locales[0]
        val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(dates)
        val title = paint(20f, bold = true)
        val heading = paint(11f, bold = true)
        val body = paint(10f)
        val bodyBold = paint(10f, bold = true)
        val small = paint(8.5f, Grey)
        val caption = paint(8f)
        val captionGrey = paint(8f, Grey)
        val blocks = mutableListOf<Block>()

        // Header: name and facts on the left, the cover on the right (SPEC 3.6).
        val photos = state.photos.filter { photoFile(it.id).isFile }
        val cover = photos.firstOrNull { it.id == state.coverPhotoId } ?: photos.firstOrNull()
        val textW = if (cover != null) ContentW - CoverW - 6 * Mm else ContentW
        val total = Durations.total(state.time.map { it.startedAt to it.endedAt }, now)
        val facts = listOfNotNull(
            res.getString(project.status.label),
            listOfNotNull(project.startedOn, project.endedOn).distinct().takeIf { it.isNotEmpty() }?.joinToString(" – ") { it.format(dates) }, // one day: one date
            formatDuration(res, total).takeIf { trackTime && total >= 60_000 },
        ).joinToString(" · ")
        val headerLines = listOfNotNull(
            layout(project.name.ifBlank { res.getString(R.string.project_untitled) }, title, textW),
            layout(facts, body, textW),
            state.person?.let { layout(res.getString(R.string.pdf_sewn_for, it.name), body, textW) },
            state.tags.takeIf { it.isNotEmpty() }?.let { tags -> layout(tags.joinToString(" · ") { it.name }, small, textW) },
        )
        val headerH = max(headerLines.sumOf { it.height.toDouble() }.toFloat() + 2 * Mm * (headerLines.size - 1), if (cover != null) CoverH else 0f)
        blocks += Block(headerH + 6 * Mm) { c ->
            var y = 0f
            headerLines.forEach { l -> drawAt(c, l, 0f, y); y += l.height + 2 * Mm }
            if (cover != null) photo(photoFile(cover.id), CoverW, CoverH)?.let { drawPhoto(c, it, ContentW - CoverW, 0f, CoverW, CoverH) }
        }

        fun section(name: Int) {
            val l = layout(res.getString(name), heading, ContentW)
            blocks += Block(3 * Mm + l.height + 2 * Mm, keepWithNext = true) { c ->
                c.drawLine(0f, 0f, ContentW, 0f, Paint().apply { color = 0xFFBDBDBD.toInt(); strokeWidth = 0.5f })
                drawAt(c, l, 0f, 3 * Mm)
            }
        }
        /** A few lines drawn one below the other as one block. */
        fun lines(vararg ls: StaticLayout?, right: StaticLayout? = null) {
            val shown = ls.filterNotNull()
            blocks += Block(shown.sumOf { it.height.toDouble() }.toFloat() + 3 * Mm) { c ->
                var y = 0f
                shown.forEach { l -> drawAt(c, l, 0f, y); y += l.height }
                right?.let { drawAt(c, it, ContentW - it.width, 0f) }
            }
        }

        if (state.patterns.isNotEmpty()) {
            section(R.string.project_patterns)
            state.patterns.forEach { p ->
                val details = listOfNotNull(
                    p.size.takeIf { it.isNotBlank() }?.let { res.getString(R.string.pattern_link_size, it) },
                    p.adjustments.takeIf { it.isNotBlank() }?.replace("\n", " · "),
                ).joinToString(" · ")
                // "Twirl dress Frieda by Keine Naht · Dress", only the name bold.
                val name = p.name.ifBlank { res.getString(R.string.untitled) }
                val title = SpannableStringBuilder(name).apply {
                    setSpan(StyleSpan(Typeface.BOLD), 0, name.length, 0)
                    if (p.designer.isNotBlank()) append(" ").append(res.getString(R.string.pdf_by, p.designer.trim()))
                    p.garmentType?.let { append(" · ").append(res.getString(it.label)) }
                }
                // Typed from paper: without "https://" and "www.", which browsers add back.
                val link = p.url.trim().replace(Regex("^(https?://)?(www\\.)?", RegexOption.IGNORE_CASE), "")
                lines(
                    layout(title, body, ContentW),
                    details.takeIf { it.isNotEmpty() }?.let { layout(it, body, ContentW, maxLines = 6) }, // a block never outgrows a page
                    link.takeIf { it.isNotEmpty() }?.let { layout(it, small, ContentW) },
                )
            }
        } else if (project.size.isNotBlank()) {
            section(R.string.project_size)
            lines(layout(project.size, body, ContentW))
        }
        Stash.entries.forEach { stash ->
            val links = state.fabrics.filter { Stash.of(it.fabric.notionKind) == stash }
            if (links.isNotEmpty()) section(stash.section)
            links.forEach { link ->
                val f = link.fabric
                val used = usedText(res, link, units)?.let { layout(it, body, 40 * Mm, Layout.Alignment.ALIGN_OPPOSITE) }
                val name = linkedFabricTitle(res, f)
                val bold = if (f.name.isNotBlank()) f.name.length else name.length
                val details = detailsText(res, f, units)
                lines(
                    layout(SpannableStringBuilder(name).apply { setSpan(StyleSpan(Typeface.BOLD), 0, bold, 0) }, body, ContentW - if (used != null) 44 * Mm else 0f),
                    details.takeIf { it.isNotEmpty() }?.let { layout(it, body, ContentW, maxLines = 6) },
                    right = used,
                )
            }
        }
        if (state.setups.isNotEmpty()) {
            section(R.string.project_setups)
            state.setups.forEach { s ->
                val setup = setups.firstOrNull { it.setupId == s.setupId }
                val values = setup?.let { MachineTemplates.of(it.type).mapNotNull { key -> it.values[key]?.takeIf(String::isNotBlank)?.let { v -> "${res.getString(fieldLabel(key))}: $v" } } }.orEmpty()
                lines(
                    layout(typedLabel(s.title.ifBlank { res.getString(R.string.setup_untitled) }, s.machineName), bodyBold, ContentW),
                    values.takeIf { it.isNotEmpty() }?.let { layout(it.joinToString(" · "), body, ContentW, maxLines = 6) },
                    setup?.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { layout(it, body, ContentW, maxLines = 6) },
                )
            }
        }
        if (project.notes.isNotBlank()) {
            section(R.string.project_notes)
            val l = layout(project.notes.trim(), body, ContentW)
            // Line by line, so long notes continue on the next page.
            for (i in 0 until l.lineCount) {
                val top = l.getLineTop(i).toFloat()
                val h = l.getLineBottom(i) - top
                blocks += Block(h + if (i == l.lineCount - 1) 3 * Mm else 0f) { c ->
                    c.save(); c.clipRect(0f, 0f, ContentW, h); c.translate(0f, -top); l.draw(c); c.restore()
                }
            }
        }
        val others = photos.filter { it.id != cover?.id }
        if (others.isNotEmpty()) {
            section(R.string.project_photos)
            others.chunked(3).forEach { row ->
                val texts = row.map { p ->
                    listOfNotNull(
                        p.caption.takeIf { it.isNotBlank() }?.let { layout(it, caption, TileW, maxLines = 2) },
                        layout(day(p.createdAt), captionGrey, TileW),
                    )
                }
                val textH = texts.maxOf { t -> t.sumOf { it.height.toDouble() }.toFloat() }
                blocks += Block(TileH + 1.5f * Mm + textH + Gap) { c ->
                    row.forEachIndexed { i, p ->
                        val x = i * (TileW + Gap)
                        photo(photoFile(p.id), TileW, TileH)?.let { drawPhoto(c, it, x, 0f, TileW, TileH) }
                        var y = TileH + 1.5f * Mm
                        texts[i].forEach { l -> drawAt(c, l, x, y); y += l.height }
                    }
                }
            }
        }

        val pages = paginate(blocks.map { it.height to it.keepWithNext }, Margin, PageH - Margin)
        val footer = paint(7.5f, Grey)
        val footerLeft = res.getString(R.string.pdf_footer, day(now))
        return Sheet(pages.size) { n, c ->
            pages[n].forEach { (index, y) -> c.save(); c.translate(Margin, y); blocks[index].draw(c); c.restore() }
            val baseline = PageH - 10 * Mm
            c.drawText(footerLeft, Margin, baseline, footer)
            val number = "${n + 1} / ${pages.size}"
            c.drawText(number, PageW - Margin - footer.measureText(number), baseline, footer)
        }
    }

    /**
     * "95% cotton, 5% elastane · 220 g/m² · 150 cm wide" below a fabric, only what is set. Below a named notion its size and
     * colours; without a name they are in its label (SPEC 4.5).
     */
    internal fun detailsText(res: Resources, f: FabricEntity, units: LengthUnits): String = if (f.notionKind != null) listOfNotNull(
        f.size.takeIf { it.isNotEmpty() }, colourWords(res, f.colour).ifEmpty { null },
    ).takeIf { f.name.isNotBlank() }.orEmpty().joinToString(" · ") else listOfNotNull(
        f.composition.trim().takeIf { it.isNotEmpty() },
        f.weightGsm?.let { "$it ${res.getString(R.string.unit_gsm)}" },
        f.widthCm?.let { res.getString(R.string.fabric_wide, formatWidth(res, it, units)) },
    ).joinToString(" · ")

    /** "4 pcs used", "1.5 m used"; null without an amount. */
    internal fun usedText(res: Resources, link: LinkedFabric, units: LengthUnits): String? =
        link.usedCm?.let { res.getString(if (link.planned) R.string.fabric_link_planned else R.string.fabric_link_used, formatAmount(res, it, link.fabric.notionKind, units)) }

    /**
     * Places blocks of the given heights on pages between [top] and [bottom]: index and y of each, page by page. A
     * block that doesn't fit starts a new page; one marked keep-with-next (a heading) moves along with the next.
     */
    internal fun paginate(blocks: List<Pair<Float, Boolean>>, top: Float, bottom: Float): List<List<Pair<Int, Float>>> {
        val pages = mutableListOf(mutableListOf<Pair<Int, Float>>())
        var y = top
        blocks.forEachIndexed { i, (height, keepWithNext) ->
            val needed = height + if (keepWithNext) blocks.getOrNull(i + 1)?.first ?: 0f else 0f
            if (y + needed > bottom && pages.last().isNotEmpty()) {
                pages += mutableListOf<Pair<Int, Float>>()
                y = top
            }
            pages.last() += i to y
            y += height
        }
        return pages
    }

    /** "<name>.pdf" without characters file systems or apps reject, at most 80 characters before ".pdf" (SPEC 3.6). */
    fun fileName(name: String, untitled: String): String {
        var base = name.replace(Regex("\\s+"), " ").replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]"), "_").trim().take(80)
        if (base.lastOrNull()?.isHighSurrogate() == true) base = base.dropLast(1) // don't cut an emoji in half
        return "${base.trim().ifEmpty { untitled }}.pdf"
    }

    private fun paint(size: Float, colour: Int = 0xFF000000.toInt(), bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = colour
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, maxLines: Int = Int.MAX_VALUE) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt()).setAlignment(align).setLineSpacing(0f, 1.15f)
            .setIncludePad(false).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()

    private fun drawAt(c: Canvas, l: StaticLayout, x: Float, y: Float) {
        c.save(); c.translate(x, y); l.draw(c); c.restore()
    }

    private fun drawPhoto(c: Canvas, bitmap: Bitmap, x: Float, y: Float, w: Float, h: Float) {
        // Not recycled: a PDF page records the drawing and may read the pixels only at finishPage.
        c.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** The photo cut to [w]:[h] around its centre and scaled to [Dpi] for that size, so the PDF stays small; null if unreadable. */
    private fun photo(file: File, w: Float, h: Float): Bitmap? {
        val wPx = (w / 72 * Dpi).toInt()
        val hPx = (h / 72 * Dpi).toInt()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= wPx && bounds.outHeight / (sample * 2) >= hPx) sample *= 2
        val src = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = max(wPx.toFloat() / src.width, hPx.toFloat() / src.height)
        val cropW = (wPx / scale).toInt()
        val cropH = (hPx / scale).toInt()
        val left = (src.width - cropW) / 2
        val top = (src.height - cropH) / 2
        val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Rect(left, top, left + cropW, top + cropH), Rect(0, 0, wPx, hPx), Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        return out
    }
}
