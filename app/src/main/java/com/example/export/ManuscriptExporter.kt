package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.core.ArtworkStorage
import com.example.data.Chapter
import com.example.data.ExportFormat
import com.example.data.ExportOptions
import com.example.data.Novel
import com.example.data.NovelCharacter
import com.example.data.ResearchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ManuscriptExporter(
    private val context: Context,
    private val artworkStorage: ArtworkStorage
) {
    private val appContext = context.applicationContext

    fun sanitizeFileName(title: String, extension: String): String {
        val base = title.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
            .ifEmpty { "quillforge_manuscript" }
        return "$base.$extension"
    }

    suspend fun exportToCacheFile(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        format: ExportFormat,
        options: ExportOptions,
        research: List<ResearchItem> = emptyList()
    ): File = withContext(Dispatchers.IO) {
        val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, sanitizeFileName(novel.title, format.extension))
        FileOutputStream(file).use { out ->
            writeManuscript(novel, characters, chapters, research, format, options, out)
        }
        file
    }

    suspend fun exportToStream(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        format: ExportFormat,
        options: ExportOptions,
        out: OutputStream,
        research: List<ResearchItem> = emptyList()
    ) = withContext(Dispatchers.IO) {
        writeManuscript(novel, characters, chapters, research, format, options, out)
    }

    fun buildShareIntent(file: File, format: ExportFormat, title: String): Intent {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$title (${format.title})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private suspend fun writeManuscript(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        format: ExportFormat,
        options: ExportOptions,
        out: OutputStream
    ) {
        val sortedChapters = chapters.sortedBy { it.chapterNumber }
        when (format) {
            ExportFormat.MARKDOWN -> out.write(buildMarkdown(novel, characters, sortedChapters, research, options).toByteArray(Charsets.UTF_8))
            ExportFormat.TXT -> out.write(buildPlainText(novel, characters, sortedChapters, research, options).toByteArray(Charsets.UTF_8))
            ExportFormat.JSON -> out.write(buildJson(novel, characters, sortedChapters, research).toByteArray(Charsets.UTF_8))
            ExportFormat.HTML -> out.write(buildHtml(novel, characters, sortedChapters, research, options).toByteArray(Charsets.UTF_8))
            ExportFormat.EPUB -> buildEpub(novel, characters, sortedChapters, research, options, out)
            ExportFormat.PDF -> buildPdf(novel, characters, sortedChapters, research, options, out)
        }
        out.flush()
    }

    // --- 1. Markdown ---

    private fun buildMarkdown(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        options: ExportOptions
    ): String = buildString {
        val totalWords = chapters.sumOf { it.wordCount }
        appendLine("# ${novel.title}")
        if (novel.subtitle.isNotBlank()) appendLine("### *${novel.subtitle}*")
        appendLine()
        appendLine("**Author:** ${novel.authorName.ifBlank { "Anonymous" }}  ")
        appendLine("**Genre:** ${novel.genre} · **Tone:** ${novel.tone}  ")
        appendLine("**Word Count:** $totalWords words · **Chapters:** ${chapters.size}")
        appendLine()
        if (novel.synopsis.isNotBlank()) {
            appendLine("## Synopsis")
            appendLine(novel.synopsis)
            appendLine()
        }
        appendLine("## Table of Contents")
        chapters.forEach { ch ->
            appendLine("- Chapter ${ch.chapterNumber}: ${ch.title} (${ch.wordCount} words)")
        }
        appendLine()
        if (options.includeCharacterCodex && characters.isNotEmpty()) {
            appendLine("---")
            appendLine("## Character Codex")
            characters.forEach { c ->
                appendLine("### ${c.name} — ${c.role}")
                if (c.archetype.isNotBlank()) appendLine("**Archetype:** ${c.archetype}")
                if (c.motivation.isNotBlank()) appendLine("**Motivation:** ${c.motivation}")
                if (c.arc.isNotBlank()) appendLine("**Arc:** ${c.arc}")
                if (c.backstory.isNotBlank()) appendLine("\n${c.backstory}")
                appendLine()
            }
        }
        if (options.includePlotOutline && chapters.isNotEmpty()) {
            appendLine("---")
            appendLine("## Plot Outline (${novel.plotStructure})")
            chapters.forEach { ch ->
                appendLine("- **Ch. ${ch.chapterNumber}: ${ch.title}** (*${ch.actLabel}*) — ${ch.outlineBeat}")
            }
            appendLine()
        }
        chapters.forEach { ch ->
            appendLine("---")
            appendLine()
            appendLine("## Chapter ${ch.chapterNumber}: ${ch.title}")
            if (ch.actLabel.isNotBlank()) appendLine("*${ch.actLabel}*")
            appendLine()
            if (options.includeChapterIllustrations && ch.imagePrompt.isNotBlank()) {
                appendLine("> *Illustration note: ${ch.imagePrompt}*")
                appendLine()
            }
            appendLine(ch.content.ifBlank { "_[Chapter draft pending]_" })
            appendLine()
        }
        if (options.includeResearchNotes && research.isNotEmpty()) {
            appendLine("---")
            appendLine("## Research & Sources")
            research.forEach { item ->
                appendLine("### ${item.title}")
                appendLine("**Source:** ${item.parsedSource.label} · **Category:** ${item.category}")
                if (item.authorOrMeta.isNotBlank()) appendLine("**Reference:** ${item.authorOrMeta}")
                if (item.sourceUrl.isNotBlank()) appendLine("**Link:** ${item.sourceUrl}")
                appendLine()
                appendLine(item.excerpt.ifBlank { item.summary })
                appendLine()
            }
        }
    }

    // --- 2. Plain Text Manuscript ---

    private fun buildPlainText(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        options: ExportOptions
    ): String = buildString {
        val totalWords = chapters.sumOf { it.wordCount }
        val dateStr = SimpleDateFormat("MMMM d, yyyy", Locale.US).format(Date())
        appendLine("=".repeat(64))
        appendLine(novel.title.uppercase(Locale.US))
        if (novel.subtitle.isNotBlank()) appendLine(novel.subtitle)
        appendLine("by ${novel.authorName.ifBlank { "Author" }}")
        appendLine("=".repeat(64))
        appendLine("Genre: ${novel.genre} | Approx. $totalWords words | $dateStr")
        appendLine()
        if (novel.synopsis.isNotBlank()) {
            appendLine("SYNOPSIS")
            appendLine("-".repeat(32))
            appendLine(novel.synopsis)
            appendLine()
        }
        if (options.includeCharacterCodex && characters.isNotEmpty()) {
            appendLine("DRAMATIS PERSONAE")
            appendLine("-".repeat(32))
            characters.forEach { c ->
                appendLine("* ${c.name} (${c.role}): ${c.motivation.ifBlank { c.personality }}")
            }
            appendLine()
        }
        chapters.forEach { ch ->
            appendLine()
            appendLine("CHAPTER ${ch.chapterNumber}")
            appendLine(ch.title.uppercase(Locale.US))
            appendLine("-".repeat(40))
            appendLine()
            appendLine(ch.content.ifBlank { "[Chapter draft pending]" })
            appendLine()
            appendLine("          * * *")
            appendLine()
        }
        appendLine("THE END")
        if (options.includeResearchNotes && research.isNotEmpty()) {
            appendLine()
            appendLine("RESEARCH & SOURCES")
            appendLine("-".repeat(32))
            research.forEach { item ->
                appendLine("* ${item.title} [${item.parsedSource.label}]")
                if (item.authorOrMeta.isNotBlank()) appendLine("  ${item.authorOrMeta}")
                if (item.sourceUrl.isNotBlank()) appendLine("  ${item.sourceUrl}")
                if (item.summary.isNotBlank()) appendLine("  ${item.summary}")
                appendLine()
            }
        }
    }

    // --- 3. Structured JSON Archive ---

    private fun buildJson(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>
    ): String {
        val root = JSONObject().apply {
            put("format", "quillforge-manuscript-v1")
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            put("novel", JSONObject().apply {
                put("title", novel.title)
                put("subtitle", novel.subtitle)
                put("authorName", novel.authorName)
                put("genre", novel.genre)
                put("tone", novel.tone)
                put("premise", novel.premise)
                put("plotStructure", novel.plotStructure)
                put("setting", novel.setting)
                put("themes", novel.themes)
                put("artStyle", novel.artStyle)
                put("coverPrompt", novel.coverPrompt)
                put("synopsis", novel.synopsis)
                put("totalWords", chapters.sumOf { it.wordCount })
                put("targetChapterCount", novel.targetChapterCount)
                put("targetWordsPerChapter", novel.targetWordsPerChapter)
                put("agentConcurrency", novel.agentConcurrency)
            })
            put("characters", JSONArray().apply {
                characters.forEach { c ->
                    put(JSONObject().apply {
                        put("name", c.name)
                        put("role", c.role)
                        put("archetype", c.archetype)
                        put("age", c.age)
                        put("appearance", c.appearance)
                        put("personality", c.personality)
                        put("backstory", c.backstory)
                        put("motivation", c.motivation)
                        put("arc", c.arc)
                        put("voiceNotes", c.voiceNotes)
                        put("relationships", c.relationships)
                    })
                }
            })
            put("chapters", JSONArray().apply {
                chapters.forEach { ch ->
                    put(JSONObject().apply {
                        put("chapterNumber", ch.chapterNumber)
                        put("title", ch.title)
                        put("actLabel", ch.actLabel)
                        put("outlineBeat", ch.outlineBeat)
                        put("keyCharacters", JSONArray(ch.keyCharacters))
                        put("sceneGoals", ch.sceneGoals)
                        put("summary", ch.summary)
                        put("content", ch.content)
                        put("wordCount", ch.wordCount)
                        put("imagePrompt", ch.imagePrompt)
                        put("status", ch.status)
                    })
                }
            })
            put("research", JSONArray().apply {
                research.forEach { r ->
                    put(JSONObject().apply {
                        put("title", r.title)
                        put("source", r.source)
                        put("category", r.category)
                        put("summary", r.summary)
                        put("excerpt", r.excerpt)
                        put("sourceUrl", r.sourceUrl)
                        put("authorOrMeta", r.authorOrMeta)
                        put("tags", JSONArray(r.tags))
                        put("useInDrafting", r.useInDrafting)
                    })
                }
            })
        }
        return root.toString(2)
    }

    // --- 4. Self-Contained HTML Book Edition ---

    private suspend fun buildHtml(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        options: ExportOptions
    ): String {
        val coverDataUri = if (options.includeCoverArt && novel.coverFileName.isNotBlank()) {
            artworkStorage.loadBase64DataUri(novel.id, novel.coverFileName)
        } else null

        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE html>")
        sb.appendLine("<html lang=\"en\"><head><meta charset=\"UTF-8\">")
        sb.appendLine("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
        sb.appendLine("<title>${esc(novel.title)}</title>")
        sb.appendLine(
            """
            <style>
              body { font-family: Georgia, 'Times New Roman', serif; background: #FAF7F2; color: #1F2430; max-width: 740px; margin: 0 auto; padding: 48px 24px; line-height: 1.78; }
              .cover { text-align: center; padding: 36px 0 48px; border-bottom: 1px solid #D4CBB8; page-break-after: always; }
              .cover img { max-width: 340px; width: 100%; border-radius: 10px; box-shadow: 0 18px 40px rgba(31,36,48,0.22); margin-bottom: 24px; }
              h1 { font-size: 2.5rem; margin: 0 0 8px; letter-spacing: -0.02em; }
              .subtitle { font-style: italic; color: #5D626E; font-size: 1.2rem; margin: 0 0 16px; }
              .meta { font-family: system-ui, sans-serif; font-size: 0.85rem; color: #B45F32; text-transform: uppercase; letter-spacing: 0.12em; }
              .chapter { margin-top: 56px; page-break-before: always; }
              .chapter-num { font-family: system-ui, sans-serif; font-size: 0.8rem; text-transform: uppercase; letter-spacing: 0.16em; color: #B45F32; }
              .chapter h2 { font-size: 1.9rem; margin: 4px 0 20px; }
              .chapter img { width: 100%; border-radius: 10px; margin: 8px 0 24px; }
              p { text-indent: 1.4em; margin: 0 0 1em; text-align: justify; }
              p.first { text-indent: 0; }
              .card { background: #FFFFFF; border: 1px solid #E6DEC9; border-radius: 12px; padding: 18px 20px; margin: 14px 0; }
              .toc a { color: #1F2430; text-decoration: none; border-bottom: 1px dotted #B45F32; }
            </style>
            """.trimIndent()
        )
        sb.appendLine("</head><body>")
        sb.appendLine("<section class=\"cover\">")
        if (coverDataUri != null) sb.appendLine("<img src=\"$coverDataUri\" alt=\"Cover art\" />")
        sb.appendLine("<div class=\"meta\">${esc(novel.genre)} · ${chapters.sumOf { it.wordCount }} Words</div>")
        sb.appendLine("<h1>${esc(novel.title)}</h1>")
        if (novel.subtitle.isNotBlank()) sb.appendLine("<div class=\"subtitle\">${esc(novel.subtitle)}</div>")
        sb.appendLine("<p class=\"first\" style=\"text-align:center\">By <strong>${esc(novel.authorName.ifBlank { "Author" })}</strong></p>")
        if (novel.synopsis.isNotBlank()) sb.appendLine("<div class=\"card\" style=\"text-align:left\">${paragraphsHtml(novel.synopsis)}</div>")
        sb.appendLine("</section>")

        sb.appendLine("<section class=\"toc\"><h2>Contents</h2><ol>")
        chapters.forEach { ch ->
            sb.appendLine("<li><a href=\"#ch-${ch.chapterNumber}\">${esc(ch.title)}</a> <small>(${ch.wordCount} words)</small></li>")
        }
        sb.appendLine("</ol></section>")

        if (options.includeCharacterCodex && characters.isNotEmpty()) {
            sb.appendLine("<section><h2>Character Codex</h2>")
            characters.forEach { c ->
                sb.appendLine("<div class=\"card\"><strong>${esc(c.name)}</strong> · <em>${esc(c.role)}</em>")
                if (c.motivation.isNotBlank()) sb.appendLine("<p class=\"first\">${esc(c.motivation)}</p>")
                if (c.backstory.isNotBlank()) sb.appendLine("<p class=\"first\">${esc(c.backstory)}</p>")
                sb.appendLine("</div>")
            }
            sb.appendLine("</section>")
        }

        if (options.includePlotOutline && chapters.isNotEmpty()) {
            sb.appendLine("<section><h2>Plot Outline</h2>")
            chapters.forEach { ch ->
                sb.appendLine("<div class=\"card\"><strong>Ch. ${ch.chapterNumber}: ${esc(ch.title)}</strong> <small>(${esc(ch.actLabel)})</small><p class=\"first\">${esc(ch.outlineBeat)}</p></div>")
            }
            sb.appendLine("</section>")
        }

        chapters.forEach { ch ->
            sb.appendLine("<article class=\"chapter\" id=\"ch-${ch.chapterNumber}\">")
            sb.appendLine("<div class=\"chapter-num\">Chapter ${ch.chapterNumber}${if (ch.actLabel.isNotBlank()) " · ${esc(ch.actLabel)}" else ""}</div>")
            sb.appendLine("<h2>${esc(ch.title)}</h2>")
            if (options.includeChapterIllustrations && ch.imageFileName.isNotBlank()) {
                val uri = artworkStorage.loadBase64DataUri(novel.id, ch.imageFileName)
                if (uri != null) sb.appendLine("<img src=\"$uri\" alt=\"Chapter ${ch.chapterNumber} illustration\" />")
            }
            sb.appendLine(paragraphsHtml(ch.content.ifBlank { "Draft pending." }))
            sb.appendLine("</article>")
        }
        if (options.includeResearchNotes && research.isNotEmpty()) {
            sb.appendLine("<section class=\"chapter\"><h2>Research &amp; Sources</h2>")
            research.forEach { item ->
                sb.appendLine("<div class=\"card\"><div class=\"chapter-num\">${esc(item.parsedSource.label)} · ${esc(item.category)}</div>")
                sb.appendLine("<strong>${esc(item.title)}</strong>")
                if (item.authorOrMeta.isNotBlank()) sb.appendLine("<p class=\"first\"><small>${esc(item.authorOrMeta)}</small></p>")
                sb.appendLine(paragraphsHtml(item.excerpt.ifBlank { item.summary }))
                if (item.sourceUrl.isNotBlank()) sb.appendLine("<p class=\"first\"><small>${esc(item.sourceUrl)}</small></p>")
                sb.appendLine("</div>")
            }
            sb.appendLine("</section>")
        }
        sb.appendLine("</body></html>")
        return sb.toString()
    }

    // --- 5. Valid EPUB 3 E-Book ---

    private suspend fun buildEpub(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        options: ExportOptions,
        out: OutputStream
    ) {
        val bookId = "urn:uuid:${UUID.randomUUID()}"
        val coverBytes = if (options.includeCoverArt && novel.coverFileName.isNotBlank()) {
            artworkStorage.loadJpegBytes(novel.id, novel.coverFileName, maxDimension = 1200)
        } else null

        val chapterImages = mutableMapOf<Long, ByteArray>()
        if (options.includeChapterIllustrations) {
            chapters.forEach { ch ->
                if (ch.imageFileName.isNotBlank()) {
                    artworkStorage.loadJpegBytes(novel.id, ch.imageFileName, maxDimension = 1100)?.let {
                        chapterImages[ch.chapterNumber] = it
                    }
                }
            }
        }

        ZipOutputStream(out).use { zip ->
            // mimetype MUST be first and stored uncompressed per EPUB spec
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mimeBytes)
            zip.closeEntry()

            putZipText(
                zip,
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>"""
            )

            putZipText(
                zip,
                "OEBPS/styles.css",
                """body { font-family: Georgia, serif; line-height: 1.65; color: #1F2430; margin: 4%; }
h1, h2 { font-family: Georgia, serif; color: #1F2430; }
.label { font-family: sans-serif; text-transform: uppercase; letter-spacing: 0.12em; color: #B45F32; font-size: 0.8em; }
img { max-width: 100%; height: auto; display: block; margin: 1em auto; }
p { text-indent: 1.2em; margin: 0 0 0.7em; }
p.first { text-indent: 0; }"""
            )

            val manifestItems = StringBuilder()
            val spineItems = StringBuilder()
            manifestItems.appendLine("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            manifestItems.appendLine("""<item id="css" href="styles.css" media-type="text/css"/>""")

            if (coverBytes != null) {
                putZipBytes(zip, "OEBPS/images/cover.jpg", coverBytes)
                manifestItems.appendLine("""<item id="cover-img" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>""")
            }

            // Title page
            val coverXhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><head><title>${esc(novel.title)}</title><link rel="stylesheet" href="styles.css"/></head>
<body style="text-align:center;">
${if (coverBytes != null) """<img src="images/cover.jpg" alt="Cover"/>""" else ""}
<p class="first label">${esc(novel.genre)}</p>
<h1>${esc(novel.title)}</h1>
${if (novel.subtitle.isNotBlank()) """<p class="first"><em>${esc(novel.subtitle)}</em></p>""" else ""}
<p class="first">By ${esc(novel.authorName.ifBlank { "Author" })}</p>
${if (novel.synopsis.isNotBlank()) """<p class="first" style="text-align:left;margin-top:2em;">${esc(novel.synopsis)}</p>""" else ""}
</body></html>"""
            putZipText(zip, "OEBPS/title.xhtml", coverXhtml)
            manifestItems.appendLine("""<item id="title" href="title.xhtml" media-type="application/xhtml+xml"/>""")
            spineItems.appendLine("""<itemref idref="title"/>""")

            if (options.includeCharacterCodex && characters.isNotEmpty()) {
                val charsHtml = buildString {
                    appendLine("""<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>Characters</title><link rel="stylesheet" href="styles.css"/></head><body><h1>Character Codex</h1>""")
                    characters.forEach { c ->
                        appendLine("<h2>${esc(c.name)}</h2><p class=\"first label\">${esc(c.role)}</p><p class=\"first\">${esc(c.motivation.ifBlank { c.backstory })}</p>")
                    }
                    appendLine("</body></html>")
                }
                putZipText(zip, "OEBPS/characters.xhtml", charsHtml)
                manifestItems.appendLine("""<item id="characters" href="characters.xhtml" media-type="application/xhtml+xml"/>""")
                spineItems.appendLine("""<itemref idref="characters"/>""")
            }

            val navLinks = StringBuilder()
            chapters.forEach { ch ->
                val imgBytes = chapterImages[ch.chapterNumber]
                var imgTag = ""
                if (imgBytes != null) {
                    val imgPath = "images/ch_${ch.chapterNumber}.jpg"
                    putZipBytes(zip, "OEBPS/$imgPath", imgBytes)
                    manifestItems.appendLine("""<item id="ch-img-${ch.chapterNumber}" href="$imgPath" media-type="image/jpeg"/>""")
                    imgTag = """<img src="$imgPath" alt="Chapter ${ch.chapterNumber}"/>"""
                }
                val chFile = "ch_${ch.chapterNumber}.xhtml"
                val chXhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><head><title>${esc(ch.title)}</title><link rel="stylesheet" href="styles.css"/></head>
<body>
<p class="first label">Chapter ${ch.chapterNumber}</p>
<h2>${esc(ch.title)}</h2>
$imgTag
${paragraphsHtml(ch.content.ifBlank { "Draft pending." })}
</body></html>"""
                putZipText(zip, "OEBPS/$chFile", chXhtml)
                manifestItems.appendLine("""<item id="ch-${ch.chapterNumber}" href="$chFile" media-type="application/xhtml+xml"/>""")
                spineItems.appendLine("""<itemref idref="ch-${ch.chapterNumber}"/>""")
                navLinks.appendLine("""<li><a href="$chFile">Chapter ${ch.chapterNumber}: ${esc(ch.title)}</a></li>""")
            }

            if (options.includeResearchNotes && research.isNotEmpty()) {
                val resHtml = buildString {
                    appendLine("""<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>Research &amp; Sources</title><link rel="stylesheet" href="styles.css"/></head><body><h1>Research &amp; Sources</h1>""")
                    research.forEach { item ->
                        appendLine("<h2>${esc(item.title)}</h2><p class=\"first label\">${esc(item.parsedSource.label)} · ${esc(item.category)}</p>")
                        if (item.authorOrMeta.isNotBlank()) appendLine("<p class=\"first\"><em>${esc(item.authorOrMeta)}</em></p>")
                        appendLine(paragraphsHtml(item.excerpt.ifBlank { item.summary }))
                        if (item.sourceUrl.isNotBlank()) appendLine("<p class=\"first\"><small>${esc(item.sourceUrl)}</small></p>")
                    }
                    appendLine("</body></html>")
                }
                putZipText(zip, "OEBPS/research.xhtml", resHtml)
                manifestItems.appendLine("""<item id="research" href="research.xhtml" media-type="application/xhtml+xml"/>""")
                spineItems.appendLine("""<itemref idref="research"/>""")
                navLinks.appendLine("""<li><a href="research.xhtml">Research &amp; Sources</a></li>""")
            }

            val navXhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>Table of Contents</title><link rel="stylesheet" href="styles.css"/></head>
<body><nav epub:type="toc"><h1>Contents</h1><ol>$navLinks</ol></nav></body></html>"""
            putZipText(zip, "OEBPS/nav.xhtml", navXhtml)

            val modified = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
            val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="pub-id" version="3.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="pub-id">$bookId</dc:identifier>
    <dc:title>${esc(novel.title)}</dc:title>
    <dc:creator>${esc(novel.authorName.ifBlank { "Author" })}</dc:creator>
    <dc:language>en</dc:language>
    <meta property="dcterms:modified">$modified</meta>
  </metadata>
  <manifest>$manifestItems</manifest>
  <spine>$spineItems</spine>
</package>"""
            putZipText(zip, "OEBPS/content.opf", opf)
        }
    }

    // --- 6. Typeset PDF Manuscript ---

    private suspend fun buildPdf(
        novel: Novel,
        characters: List<NovelCharacter>,
        chapters: List<Chapter>,
        research: List<ResearchItem>,
        options: ExportOptions,
        out: OutputStream
    ) {
        val pageWidth = 612 // US Letter 8.5 in at 72 dpi
        val pageHeight = 792 // 11 in at 72 dpi
        val marginX = 58f
        val contentWidth = (pageWidth - marginX * 2).toInt()
        val topMargin = 62f
        val bottomMargin = pageHeight - 58f

        val pdf = PdfDocument()
        var pageNum = 0

        val serifRegular = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        val serifBold = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val serifItalic = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2430")
            textSize = 28f
            typeface = serifBold
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5D626E")
            textSize = 14f
            typeface = serifItalic
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B45F32")
            textSize = 9.5f
            typeface = sansBold
            letterSpacing = 0.14f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2430")
            textSize = 11f
            typeface = serifRegular
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A7F8A")
            textSize = 8.5f
            typeface = serifItalic
        }
        val bgPaint = Paint().apply { color = Color.parseColor("#FAF7F2") }

        fun startPage(drawRunningHeader: Boolean = true): Pair<PdfDocument.Page, Canvas> {
            pageNum++
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = pdf.startPage(info)
            val canvas = page.canvas
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)
            if (drawRunningHeader) {
                canvas.drawText(novel.title.take(54), marginX, 38f, headerPaint)
                val numStr = "$pageNum"
                val w = headerPaint.measureText(numStr)
                canvas.drawText(numStr, pageWidth - marginX - w, pageHeight - 28f, headerPaint)
            }
            return page to canvas
        }

        // Cover / Title Page
        run {
            val (page, canvas) = startPage(drawRunningHeader = false)
            var y = 78f
            val coverBmp = if (options.includeCoverArt && novel.coverFileName.isNotBlank()) {
                artworkStorage.loadBitmap(novel.id, novel.coverFileName)
            } else null

            if (coverBmp != null) {
                val targetW = 280f
                val targetH = (targetW * coverBmp.height / coverBmp.width.coerceAtLeast(1)).coerceAtMost(380f)
                val left = (pageWidth - targetW) / 2f
                val dest = RectF(left, y, left + targetW, y + targetH)
                canvas.drawBitmap(coverBmp, null, dest, null)
                coverBmp.recycle()
                y += targetH + 40f
            } else {
                y = 210f
            }

            val genreStr = "${novel.genre.uppercase(Locale.US)}  ·  ${chapters.sumOf { it.wordCount }} WORDS"
            val gw = labelPaint.measureText(genreStr)
            canvas.drawText(genreStr, (pageWidth - gw) / 2f, y, labelPaint)
            y += 28f

            val titleLayout = StaticLayout.Builder.obtain(novel.title, 0, novel.title.length, titlePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
            canvas.save()
            canvas.translate(marginX, y)
            titleLayout.draw(canvas)
            canvas.restore()
            y += titleLayout.height + 10f

            if (novel.subtitle.isNotBlank()) {
                val subLayout = StaticLayout.Builder.obtain(novel.subtitle, 0, novel.subtitle.length, subtitlePaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .build()
                canvas.save()
                canvas.translate(marginX, y)
                subLayout.draw(canvas)
                canvas.restore()
                y += subLayout.height + 20f
            }

            val authorStr = "by ${novel.authorName.ifBlank { "Author" }}"
            val aw = bodyPaint.measureText(authorStr)
            canvas.drawText(authorStr, (pageWidth - aw) / 2f, y + 10f, bodyPaint)
            pdf.finishPage(page)
        }

        // Chapters
        chapters.forEach { ch ->
            var (page, canvas) = startPage()
            var y = topMargin

            canvas.drawText("CHAPTER ${ch.chapterNumber}", marginX, y, labelPaint)
            y += 24f

            val chTitlePaint = TextPaint(titlePaint).apply { textSize = 21f }
            val tLayout = StaticLayout.Builder.obtain(ch.title, 0, ch.title.length, chTitlePaint, contentWidth)
                .build()
            canvas.save()
            canvas.translate(marginX, y)
            tLayout.draw(canvas)
            canvas.restore()
            y += tLayout.height + 16f

            if (options.includeChapterIllustrations && ch.imageFileName.isNotBlank()) {
                val bmp = artworkStorage.loadBitmap(novel.id, ch.imageFileName)
                if (bmp != null) {
                    val drawW = contentWidth.toFloat()
                    val drawH = (drawW * bmp.height / bmp.width.coerceAtLeast(1)).coerceAtMost(240f)
                    if (y + drawH > bottomMargin) {
                        pdf.finishPage(page)
                        val next = startPage()
                        page = next.first
                        canvas = next.second
                        y = topMargin
                    }
                    canvas.drawBitmap(bmp, null, RectF(marginX, y, marginX + drawW, y + drawH), null)
                    bmp.recycle()
                    y += drawH + 18f
                }
            }

            val paragraphs = ch.content.ifBlank { "[Chapter draft pending]" }
                .split(Regex("\\n\\s*\\n|\\n"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            paragraphs.forEach { para ->
                val layout = StaticLayout.Builder.obtain(para, 0, para.length, bodyPaint, contentWidth)
                    .setLineSpacing(4f, 1.15f)
                    .build()
                var lineIndex = 0
                while (lineIndex < layout.lineCount) {
                    val lineHeight = layout.getLineBottom(lineIndex) - layout.getLineTop(lineIndex)
                    if (y + lineHeight > bottomMargin) {
                        pdf.finishPage(page)
                        val next = startPage()
                        page = next.first
                        canvas = next.second
                        y = topMargin
                    }
                    val start = layout.getLineStart(lineIndex)
                    val end = layout.getLineEnd(lineIndex)
                    val lineText = para.substring(start, end)
                    canvas.drawText(lineText, marginX, y + lineHeight - layout.getLineDescent(lineIndex), bodyPaint)
                    y += lineHeight
                    lineIndex++
                }
                y += 10f
            }

            pdf.finishPage(page)
        }

        // Character Appendix
        if (options.includeCharacterCodex && characters.isNotEmpty()) {
            var (page, canvas) = startPage()
            var y = topMargin
            canvas.drawText("APPENDIX", marginX, y, labelPaint)
            y += 22f
            canvas.drawText("Character Codex", marginX, y, TextPaint(titlePaint).apply { textSize = 20f })
            y += 28f
            characters.forEach { c ->
                val block = "${c.name} (${c.role}): ${c.motivation.ifBlank { c.backstory }}"
                val layout = StaticLayout.Builder.obtain(block, 0, block.length, bodyPaint, contentWidth).build()
                if (y + layout.height > bottomMargin) {
                    pdf.finishPage(page)
                    val next = startPage()
                    page = next.first
                    canvas = next.second
                    y = topMargin
                }
                canvas.save()
                canvas.translate(marginX, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 14f
            }
            pdf.finishPage(page)
        }

        // Research & Sources Appendix
        if (options.includeResearchNotes && research.isNotEmpty()) {
            var (page, canvas) = startPage()
            var y = topMargin
            canvas.drawText("APPENDIX", marginX, y, labelPaint)
            y += 22f
            canvas.drawText("Research & Sources", marginX, y, TextPaint(titlePaint).apply { textSize = 20f })
            y += 28f
            research.forEach { r ->
                val block = "${r.title} [${r.parsedSource.label}]\n${r.authorOrMeta.ifBlank { r.category }}: ${r.summary.ifBlank { r.excerpt.take(400) }}" +
                    if (r.sourceUrl.isNotBlank()) "\n${r.sourceUrl}" else ""
                val layout = StaticLayout.Builder.obtain(block, 0, block.length, bodyPaint, contentWidth).build()
                if (y + layout.height > bottomMargin) {
                    pdf.finishPage(page)
                    val next = startPage()
                    page = next.first
                    canvas = next.second
                    y = topMargin
                }
                canvas.save()
                canvas.translate(marginX, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 16f
            }
            pdf.finishPage(page)
        }

        pdf.writeTo(out)
        pdf.close()
    }

    private fun putZipText(zip: ZipOutputStream, name: String, content: String) {
        putZipBytes(zip, name, content.toByteArray(Charsets.UTF_8))
    }

    private fun putZipBytes(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun paragraphsHtml(text: String): String {
        val parts = text.split(Regex("\\n\\s*\\n|\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return parts.mapIndexed { idx, p ->
            val cls = if (idx == 0) " class=\"first\"" else ""
            "<p$cls>${esc(p)}</p>"
        }.joinToString("\n")
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
