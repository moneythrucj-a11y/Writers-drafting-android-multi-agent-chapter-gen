package com.example.research

import com.example.data.OnlineSearchResult
import com.example.data.ResearchSource
import com.example.data.SearchDatabaseFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResponse(
    val results: List<OnlineSearchResult>,
    val warnings: List<String> = emptyList()
)

class OnlineResearchService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val userAgent = "QuillForge/1.0 (Android Novel Writing Studio)"

    suspend fun search(
        query: String,
        filter: SearchDatabaseFilter = SearchDatabaseFilter.ALL
    ): SearchResponse {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return SearchResponse(emptyList())

        val sources = when (filter) {
            SearchDatabaseFilter.ALL -> listOf(
                SearchDatabaseFilter.WIKIPEDIA,
                SearchDatabaseFilter.OPEN_LIBRARY,
                SearchDatabaseFilter.GUTENBERG,
                SearchDatabaseFilter.CROSSREF,
                SearchDatabaseFilter.DATAMUSE
            )
            else -> listOf(filter)
        }

        return coroutineScope {
            val outcomes = sources.map { source ->
                async(Dispatchers.IO) {
                    runSource(source, cleanQuery)
                }
            }.awaitAll()

            val combined = mutableListOf<OnlineSearchResult>()
            val warnings = mutableListOf<String>()

            if (filter == SearchDatabaseFilter.ALL) {
                // Interleave top results from each source for balanced discovery
                val lists = outcomes.mapNotNull { it.results }
                val maxLen = lists.maxOfOrNull { it.size } ?: 0
                for (i in 0 until maxLen) {
                    for (list in lists) {
                        if (i < list.size) combined.add(list[i])
                    }
                }
            } else {
                outcomes.forEach { out -> out.results?.let { combined.addAll(it) } }
            }

            outcomes.forEach { out -> out.warning?.let { warnings.add(it) } }
            SearchResponse(results = combined, warnings = warnings)
        }
    }

    private data class SourceOutcome(
        val results: List<OnlineSearchResult>? = null,
        val warning: String? = null
    )

    private suspend fun runSource(source: SearchDatabaseFilter, query: String): SourceOutcome {
        return try {
            val items = when (source) {
                SearchDatabaseFilter.WIKIPEDIA -> searchWikipedia(query)
                SearchDatabaseFilter.OPEN_LIBRARY -> searchOpenLibrary(query)
                SearchDatabaseFilter.GUTENBERG -> searchGutendex(query)
                SearchDatabaseFilter.CROSSREF -> searchCrossref(query)
                SearchDatabaseFilter.DATAMUSE -> searchDatamuse(query)
                SearchDatabaseFilter.ALL -> emptyList()
            }
            SourceOutcome(results = items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.localizedMessage?.take(90) ?: "Connection unavailable"
            SourceOutcome(warning = "${source.label}: $reason")
        }
    }

    private suspend fun getJsonBody(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            response.body?.string() ?: throw IllegalStateException("Empty response")
        }
    }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    // --- 1. Wikipedia Search & Extracts ---

    private suspend fun searchWikipedia(query: String): List<OnlineSearchResult> {
        val url = "https://en.wikipedia.org/w/api.php" +
            "?action=query&generator=search&gsrsearch=${encode(query)}&gsrlimit=5" +
            "&prop=extracts|pageimages|info&inprop=url&exintro=1&explaintext=1&exchars=950" +
            "&pithumbsize=240&format=json"
        val body = getJsonBody(url)
        val root = JSONObject(body)
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()

        val results = mutableListOf<OnlineSearchResult>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val page = pages.optJSONObject(key) ?: continue
            val title = page.optString("title").trim()
            if (title.isEmpty()) continue
            val extract = cleanText(page.optString("extract"))
            val fullUrl = page.optString("fullurl").ifBlank {
                "https://en.wikipedia.org/wiki/${encode(title.replace(' ', '_'))}"
            }
            val thumb = page.optJSONObject("thumbnail")?.optString("source").orEmpty()
            val index = page.optInt("index", 99)
            results.add(
                OnlineSearchResult(
                    id = "wiki_${page.optLong("pageid", index.toLong())}",
                    title = title,
                    source = ResearchSource.WIKIPEDIA,
                    category = "Worldbuilding",
                    summary = extract.take(260).ifBlank { "Encyclopedia entry for $title." },
                    excerpt = extract.ifBlank { "Encyclopedia reference retrieved from Wikipedia for \"$query\"." },
                    sourceUrl = fullUrl,
                    authorOrMeta = "Wikipedia Encyclopedia",
                    tags = extractKeywords(query, title),
                    thumbnailUrl = thumb
                )
            )
        }
        return results
    }

    // --- 2. Open Library Books Database ---

    private suspend fun searchOpenLibrary(query: String): List<OnlineSearchResult> {
        val url = "https://openlibrary.org/search.json?q=${encode(query)}&limit=5" +
            "&fields=key,title,author_name,first_publish_year,subject,first_sentence"
        val body = getJsonBody(url)
        val docs = JSONObject(body).optJSONArray("docs") ?: return emptyList()

        return buildList {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val title = doc.optString("title").trim()
                if (title.isEmpty()) continue
                val key = doc.optString("key")
                val authors = doc.optJSONArray("author_name").toStringList(3).joinToString(", ")
                val year = doc.optInt("first_publish_year", 0)
                val subjects = doc.optJSONArray("subject").toStringList(6)
                val firstSentence = readFirstSentence(doc.opt("first_sentence"))
                val meta = buildString {
                    if (authors.isNotBlank()) append(authors) else append("Unknown Author")
                    if (year > 0) append(" ($year)")
                }
                val summary = buildString {
                    if (firstSentence.isNotBlank()) {
                        append("\"${firstSentence.take(180)}\"")
                    } else if (subjects.isNotEmpty()) {
                        append("Subjects: ${subjects.take(4).joinToString(", ")}.")
                    } else {
                        append("Published book entry in Open Library.")
                    }
                }
                val excerpt = buildString {
                    appendLine("Book: $title")
                    appendLine("Author / Year: $meta")
                    if (firstSentence.isNotBlank()) appendLine("Opening line: \"$firstSentence\"")
                    if (subjects.isNotEmpty()) appendLine("Themes & Subjects: ${subjects.joinToString(", ")}")
                }.trim()

                add(
                    OnlineSearchResult(
                        id = "ol_${key.ifBlank { i.toString() }}",
                        title = title,
                        source = ResearchSource.OPEN_LIBRARY,
                        category = "Literature",
                        summary = summary.take(280),
                        excerpt = excerpt,
                        sourceUrl = if (key.isNotBlank()) "https://openlibrary.org$key" else "https://openlibrary.org",
                        authorOrMeta = meta,
                        tags = subjects.take(6).map { it.take(30) }
                    )
                )
            }
        }
    }

    // --- 3. Gutendex / Project Gutenberg Classic Literature ---

    private suspend fun searchGutendex(query: String): List<OnlineSearchResult> {
        val url = "https://gutendex.com/books/?search=${encode(query)}"
        val body = getJsonBody(url)
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()

        return buildList {
            val limit = minOf(arr.length(), 5)
            for (i in 0 until limit) {
                val book = arr.optJSONObject(i) ?: continue
                val title = book.optString("title").trim()
                if (title.isEmpty()) continue
                val id = book.optLong("id", i.toLong())
                val authorsArr = book.optJSONArray("authors")
                val authorNames = buildList {
                    if (authorsArr != null) {
                        for (j in 0 until minOf(authorsArr.length(), 2)) {
                            val name = authorsArr.optJSONObject(j)?.optString("name").orEmpty()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }.joinToString(", ")
                val subjects = book.optJSONArray("subjects").toStringList(6)
                val summaries = book.optJSONArray("summaries").toStringList(1)
                val downloads = book.optInt("download_count", 0)
                val formats = book.optJSONObject("formats")
                val thumb = formats?.optString("image/jpeg").orEmpty()
                val bookUrl = "https://www.gutenberg.org/ebooks/$id"
                val meta = buildString {
                    append(authorNames.ifBlank { "Public Domain Author" })
                    if (downloads > 0) append(" · $downloads downloads")
                }
                val summary = summaries.firstOrNull()?.let { cleanText(it) }?.take(280)
                    ?: if (subjects.isNotEmpty()) "Classic themes: ${subjects.take(3).joinToString("; ")}"
                    else "Public domain classic text available via Project Gutenberg."
                val excerpt = buildString {
                    if (summaries.isNotEmpty()) {
                        appendLine(cleanText(summaries.first()))
                        appendLine()
                    }
                    appendLine("Author: ${authorNames.ifBlank { "Unknown" }}")
                    if (subjects.isNotEmpty()) appendLine("Subjects: ${subjects.joinToString("; ")}")
                    append("Read full public-domain text at $bookUrl")
                }.trim()

                add(
                    OnlineSearchResult(
                        id = "gut_$id",
                        title = title,
                        source = ResearchSource.GUTENBERG,
                        category = "Literature",
                        summary = summary,
                        excerpt = excerpt,
                        sourceUrl = bookUrl,
                        authorOrMeta = meta,
                        tags = subjects.take(5).map { it.substringBefore(" -- ").take(30) },
                        thumbnailUrl = thumb
                    )
                )
            }
        }
    }

    // --- 4. Crossref Academic & Historical Papers ---

    private suspend fun searchCrossref(query: String): List<OnlineSearchResult> {
        val url = "https://api.crossref.org/works?query=${encode(query)}&rows=4"
        val body = getJsonBody(url)
        val items = JSONObject(body)
            .optJSONObject("message")
            ?.optJSONArray("items") ?: return emptyList()

        return buildList {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val title = cleanText(item.optJSONArray("title")?.optString(0).orEmpty())
                if (title.isEmpty()) continue
                val container = cleanText(item.optJSONArray("container-title")?.optString(0).orEmpty())
                val doi = item.optString("DOI")
                val link = item.optString("URL").ifBlank { if (doi.isNotBlank()) "https://doi.org/$doi" else "" }
                val abstractRaw = item.optString("abstract")
                val abstractText = cleanText(abstractRaw)
                val authorsArr = item.optJSONArray("author")
                val authorNames = buildList {
                    if (authorsArr != null) {
                        for (j in 0 until minOf(authorsArr.length(), 3)) {
                            val a = authorsArr.optJSONObject(j) ?: continue
                            val full = listOf(a.optString("given"), a.optString("family"))
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                            if (full.isNotBlank()) add(full)
                        }
                    }
                }.joinToString(", ")
                val year = item.optJSONObject("published-print")
                    ?.optJSONArray("date-parts")?.optJSONArray(0)?.optInt(0, 0)
                    ?: item.optJSONObject("issued")
                        ?.optJSONArray("date-parts")?.optJSONArray(0)?.optInt(0, 0)
                    ?: 0
                val meta = buildString {
                    append(authorNames.ifBlank { "Academic Contributor" })
                    if (year > 0) append(" ($year)")
                    if (container.isNotBlank()) append(" · $container")
                }
                val summary = abstractText.take(260).ifBlank {
                    "Scholarly citation${if (container.isNotBlank()) " published in $container" else ""}."
                }
                val excerpt = buildString {
                    appendLine(title)
                    appendLine("Citation: $meta")
                    if (doi.isNotBlank()) appendLine("DOI: $doi")
                    if (abstractText.isNotBlank()) {
                        appendLine()
                        appendLine(abstractText)
                    }
                }.trim()

                add(
                    OnlineSearchResult(
                        id = "cr_${doi.ifBlank { i.toString() }}",
                        title = title.take(190),
                        source = ResearchSource.CROSSREF,
                        category = "Science & Tech",
                        summary = summary,
                        excerpt = excerpt,
                        sourceUrl = link,
                        authorOrMeta = meta.take(280),
                        tags = extractKeywords(query, container.ifBlank { title })
                    )
                )
            }
        }
    }

    // --- 5. Datamuse Literary Lexicon & Sensory Vocabulary ---

    private suspend fun searchDatamuse(query: String): List<OnlineSearchResult> {
        val url = "https://api.datamuse.com/words?ml=${encode(query)}&md=d&max=12"
        val body = getJsonBody(url)
        val arr = JSONArray(body)
        if (arr.length() == 0) return emptyList()

        val entries = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val word = obj.optString("word").trim()
            if (word.isEmpty()) continue
            val defs = obj.optJSONArray("defs").toStringList(2)
            val cleanedDef = defs.firstOrNull()
                ?.replace(Regex("^[a-z]+\\t"), "")
                ?.trim()
                .orEmpty()
            entries.add(word to cleanedDef)
        }
        if (entries.isEmpty()) return emptyList()

        val topWords = entries.take(8).joinToString(", ") { it.first }
        val lexiconBody = entries.joinToString("\n") { (word, def) ->
            if (def.isNotBlank()) "• $word — $def" else "• $word"
        }

        val combinedCard = OnlineSearchResult(
            id = "dm_pack_${query.hashCode()}",
            title = "Sensory & Thematic Lexicon: \"$query\"",
            source = ResearchSource.DATAMUSE,
            category = "Vocabulary",
            summary = "Related literary terms: $topWords",
            excerpt = lexiconBody,
            sourceUrl = "https://www.onelook.com/?w=${encode(query)}",
            authorOrMeta = "Datamuse Semantic Dictionary · ${entries.size} terms",
            tags = entries.take(6).map { it.first.take(24) }
        )

        val singles = entries.take(3).filter { it.second.isNotBlank() }.mapIndexed { idx, (word, def) ->
            OnlineSearchResult(
                id = "dm_${word}_$idx",
                title = word.replaceFirstChar { it.uppercase() },
                source = ResearchSource.DATAMUSE,
                category = "Vocabulary",
                summary = def.take(220),
                excerpt = "$word\nDefinition: $def\n\nRelated to query: \"$query\"",
                sourceUrl = "https://www.onelook.com/?w=${encode(word)}",
                authorOrMeta = "Datamuse Literary Lexicon",
                tags = listOf(query.take(24), word.take(24)).distinct()
            )
        }

        return listOf(combinedCard) + singles
    }

    // --- Helpers ---

    private fun JSONArray?.toStringList(limit: Int): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(length(), limit)) {
                val value = optString(i).trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun readFirstSentence(raw: Any?): String {
        return when (raw) {
            is String -> cleanText(raw)
            is JSONArray -> cleanText(raw.optString(0))
            is JSONObject -> cleanText(raw.optString("value"))
            else -> ""
        }
    }

    private fun cleanText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractKeywords(query: String, title: String): List<String> {
        return ("$query $title")
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 }
            .distinct()
            .take(5)
    }
}
