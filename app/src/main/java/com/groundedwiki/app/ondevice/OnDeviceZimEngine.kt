package com.groundedwiki.app.ondevice

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.groundedwiki.app.data.AnswerUnit
import com.groundedwiki.app.data.ArchiveInfo
import com.groundedwiki.app.data.AskResponse
import com.groundedwiki.app.data.Citation
import com.groundedwiki.app.data.HealthResponse
import com.groundedwiki.app.data.NearbyArticle
import com.groundedwiki.app.data.Snapshot
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.kiwix.libkiwix.JNIKiwix
import org.kiwix.libzim.Archive
import org.kiwix.libzim.Query
import org.kiwix.libzim.Searcher
import org.kiwix.libzim.SuggestionSearcher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

class OnDeviceZimEngine(private val context: Context) {
    private val archiveRef = AtomicReference<Archive?>(null)
    @Volatile private var archiveName: String = ""
    @Volatile private var archiveUri: String = ""
    @Volatile private var nativeReady: Boolean = false

    private val nativeHandleField by lazy {
        Archive::class.java.getDeclaredField("nativeHandle").apply { isAccessible = true }
    }

    private fun hasNativeHandle(archive: Archive): Boolean =
        runCatching { nativeHandleField.getLong(archive) != 0L }.getOrDefault(false)

    @Synchronized
    private fun ensureNative() {
        if (nativeReady) return
        // Load native libs explicitly. JNIKiwix loads kiwix-side libs, but the
        // libzim Archive/Search classes need zim_wrapper (and its deps) linked.
        val libs = listOf("c++_shared", "zim", "zim_wrapper", "kiwix", "kiwix_wrapper")
        for (lib in libs) {
            runCatching { System.loadLibrary(lib) }
        }
        // Initialize JNIKiwix (sets data dirs / completes kiwix init).
        runCatching { JNIKiwix(context) }
        nativeReady = true
    }

    @Synchronized
    fun open(uriString: String): Archive {
        ensureNative()
        val uri = Uri.parse(uriString)
        val name = displayName(uri)
        val archive = when (uri.scheme) {
            "file" -> {
                val path = uri.path ?: throw IllegalArgumentException("Invalid file URI")
                openByPath(path)
            }
            "content" -> {
                // Direct paths are often unreadable under scoped storage, and
                // kiwixlib 11's FileDescriptor constructor swallows open errors
                // (leaving a null native handle that crashes on first use). Use
                // an app-private copy so libzim always sees a real file path.
                val direct = resolveFilePath(uri)?.let { path ->
                    runCatching { openByPath(path) }.getOrNull()
                }
                direct ?: openFromCopy(uri, name)
            }
            else -> {
                // Plain paths are often unreadable under scoped storage. If the
                // direct path works (e.g. an app-private file), use it; otherwise
                // tell the user to pick the file so we get a readable content URI.
                runCatching { openByPath(uriString) }.getOrElse {
                    throw IOException("Cannot read ZIM at $uriString; select it with the file picker")
                }
            }
        }
        runCatching { archiveRef.getAndSet(archive)?.dispose() }
        archiveName = name
        archiveUri = uriString
        return archive
    }

    private fun openByPath(path: String): Archive {
        val archive = Archive(path)
        if (!hasNativeHandle(archive)) {
            // libzim returns an unusable wrapper when native open fails; never
            // call native getters on it (that dereferences a null handle).
            runCatching { archive.dispose() }
            throw IOException("libzim could not open ZIM: $path")
        }
        return archive
    }

    private fun openFromCopy(uri: Uri, name: String): Archive {
        val target = copyToAppStorage(uri, name)
        return runCatching { openByPath(target.absolutePath) }.getOrElse { firstError ->
            // Stale/corrupt cached copy: delete it and copy once more.
            target.delete()
            val fresh = copyToAppStorage(uri, name)
            runCatching { openByPath(fresh.absolutePath) }.getOrElse { throw firstError }
        }
    }

    private fun copyToAppStorage(uri: Uri, name: String): File {
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "archive.zim" }
        val dir = File(context.filesDir, "zims")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Cannot create local ZIM directory")
        val target = File(dir, safeName)
        val expected = fileSize(uri)
        if (target.exists() && (expected <= 0L || target.length() == expected)) return target

        val tmp = File(dir, "$safeName.part")
        if (tmp.exists() && !tmp.delete()) throw IOException("Cannot replace partial ZIM copy")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot read selected ZIM")
        input.use { source ->
            FileOutputStream(tmp).use { output ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        if (expected > 0L && tmp.length() != expected) {
            tmp.delete()
            throw IOException("ZIM copy incomplete (${tmp.length()} of $expected bytes)")
        }
        if (target.exists() && !target.delete()) throw IOException("Cannot replace cached ZIM")
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IOException("Cannot finalize local ZIM copy")
        }
        return target
    }

    private fun fileSize(uri: Uri): Long {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getLong(idx) else -1L
        } ?: -1L
    }

    @Synchronized
    fun getOrOpen(uriString: String): Archive {
        val current = archiveRef.get()
        if (current != null && archiveUri == uriString) return current
        return open(uriString)
    }

    fun isOpen(): Boolean = archiveRef.get() != null

    fun currentName(): String = archiveName

    @Synchronized
    fun close() {
        runCatching { archiveRef.getAndSet(null)?.dispose() }
        archiveName = ""
        archiveUri = ""
    }

    fun health(uriString: String): HealthResponse {
        val a = try {
            getOrOpen(uriString)
        } catch (e: Throwable) {
            throw RuntimeException("Open ZIM failed (${e.javaClass.simpleName}): ${e.message}", e)
        }
        // NOTE: some kiwixlib builds segfault on getMetadata() for fd-opened
        // archives; avoid native metadata reads. Filename/count are enough.
        val title = archiveName.ifBlank { "ZIM archive" }
        val articleCount = runCatching { a.articleCount }.getOrDefault(0)
        val uuid = runCatching { a.uuid }.getOrDefault("")
        return HealthResponse(
            status = "ok",
            version = "android-on-device",
            archive = ArchiveInfo(
                path = archiveName,
                title = title,
                language = "",
                snapshotDate = "",
                flavour = "local-zim",
                uuid = uuid,
                articleCount = articleCount,
            ),
        )
    }

    fun ask(uriString: String, question: String, limit: Int = 3): AskResponse {
        val a = getOrOpen(uriString)
        // Avoid native metadata reads: they segfault with some fd-opened archives.
        val title = archiveName.ifBlank { "ZIM archive" }
        val snapshot = Snapshot(
            archive = "local-zim",
            title = title,
            date = "",
            uuid = runCatching { a.uuid }.getOrDefault(""),
        )
        val query = question.trim()
        if (query.isEmpty()) {
            return AskResponse(query = question, snapshot = snapshot, refused = true, reason = "empty_query")
        }
        val tokens = contentTokens(query)
        if (tokens.isEmpty()) {
            return AskResponse(query = question, snapshot = snapshot, refused = true, reason = "empty_query")
        }

        val hits = search(a, query, maxOf(8, limit * 4))
        if (hits.isEmpty()) {
            return AskResponse(query = question, snapshot = snapshot, refused = true, reason = "no_results")
        }

        val candidates = mutableListOf<ScoredUnit>()
        val nearby = mutableListOf<NearbyArticle>()
        for ((idx, hit) in hits.withIndex()) {
            val entry = runCatching { a.getEntryByPath(hit.path) }.getOrNull() ?: continue
            val item = runCatching { if (entry.isRedirect) entry.redirect else entry.getItem(true) }.getOrNull() ?: continue
            val mime = runCatching { item.mimetype }.getOrDefault("")
            if (!mime.contains("html")) continue
            val html = runCatching { String(item.data.data, Charsets.UTF_8) }.getOrDefault("")
            if (html.isBlank()) continue
            val doc = Jsoup.parse(html)
            val articleTitle = hit.title.ifBlank { runCatching { entry.title }.getOrDefault(hit.path) }
            val blocks = extractBlocks(doc)
            val scored = scoreBlocks(articleTitle, hit.path, snapshot, blocks, tokens, query)
            if (scored.isNotEmpty()) {
                candidates.addAll(scored.map { it.copy(searchRank = idx) })
            } else if (nearby.size < 3) {
                nearby.add(
                    NearbyArticle(
                        title = articleTitle,
                        path = hit.path,
                        url = "zim://article/${hit.path}",
                        snippet = hit.snippet,
                    )
                )
            }
        }

        val ranked = candidates
            .sortedWith(compareByDescending<ScoredUnit> { it.score }.thenBy { it.searchRank }.thenBy { it.unitIndex })
            .distinctBy { normalize(it.text) }
            .take(limit)

        if (ranked.isEmpty()) {
            return AskResponse(query = question, snapshot = snapshot, refused = true, reason = "no_matching_units", nearby = nearby.take(3))
        }
        val best = ranked.first()
        if (best.coverage < 0.34 || best.score < 0.45) {
            return AskResponse(query = question, snapshot = snapshot, refused = true, reason = "low_coverage", nearby = hits.take(3).map {
                NearbyArticle(title = it.title, path = it.path, url = "zim://article/${it.path}", snippet = it.snippet)
            })
        }

        val units = ranked.map { s ->
            AnswerUnit(
                unitType = "paragraph",
                text = s.text,
                citation = Citation(
                    article = s.articleTitle,
                    section = s.section,
                    sectionPath = s.section,
                    path = s.path,
                    anchor = s.anchor,
                    url = "zim://article/${s.path}${s.anchor?.let { "#$it" } ?: ""}",
                    sourceUrl = "https://en.wikipedia.org/wiki/${s.path}",
                    snapshotUuid = snapshot.uuid,
                    snapshotDate = snapshot.date,
                ),
            )
        }
        return AskResponse(query = question, snapshot = snapshot, refused = false, units = units)
    }

    fun readArticleHtml(uriString: String, path: String): String {
        val a = getOrOpen(uriString)
        val entry = a.getEntryByPath(path)
        val item = if (entry.isRedirect) entry.redirect else entry.getItem(true)
        val mime = runCatching { item.mimetype }.getOrDefault("text/html")
        val bytes = item.data.data
        val html = String(bytes, Charsets.UTF_8)
        return rewriteHtml(html)
    }

    fun readAsset(uriString: String, path: String): ByteArray? {
        val a = getOrOpen(uriString)
        return runCatching {
            val entry = a.getEntryByPath(path)
            val item = if (entry.isRedirect) entry.redirect else entry.getItem(true)
            item.data.data
        }.getOrNull()
    }

    fun assetMime(uriString: String, path: String): String {
        val a = getOrOpen(uriString)
        return runCatching {
            val entry = a.getEntryByPath(path)
            val item = if (entry.isRedirect) entry.redirect else entry.getItem(true)
            item.mimetype
        }.getOrDefault("application/octet-stream")
    }

    private data class Hit(val path: String, val title: String, val snippet: String)

    private fun search(a: Archive, query: String, count: Int): List<Hit> {
        // NOTE: libzim Xapian fulltext search (Searcher/SuggestionSearcher)
        // segfaults on this device because kiwixlib 11.0.0's JNIICU binding is
        // broken (mangled symbol) so ICU transliteration data can't be set.
        // Until a working JNI shim is built (needs a functional Android NDK),
        // use safe title-index lookups + Python-like query/title candidates.
        val best = linkedMapOf<String, Pair<Int, Hit>>()
        fun add(hit: Hit, rank: Int) {
            val prev = best[hit.path]
            if (prev == null || rank < prev.first) best[hit.path] = rank to hit
        }

        // Title candidates (mirrors Python _title_hits / _title_candidates).
        titleHits(a, query, count).forEachIndexed { rank, hit -> add(hit, rank) }

        // Fallback: prefix scan by title for query terms/synonym forms.
        if (best.size < count) {
            for (phrase in querySearchTexts(query)) {
                val it = runCatching { a.findByTitle(phrase) }.getOrNull() ?: continue
                try {
                    var guard = 0
                    while (it.hasNext() && best.size < count * 3 && guard++ < 300) {
                        val entry = runCatching { it.next() }.getOrNull() ?: break
                        val path = runCatching { entry.path }.getOrDefault("")
                        if (path.isBlank()) continue
                        val title = runCatching { entry.title }.getOrDefault(path)
                        add(Hit(path = path, title = title, snippet = ""), 100 + guard)
                    }
                } finally { runCatching { it.dispose() } }
                if (best.size >= count) break
            }
        }

        return best.values.sortedBy { it.first }.map { it.second }.take(count)
    }

    private fun titleHits(a: Archive, query: String, count: Int): List<Hit> {
        val out = linkedMapOf<String, Hit>()
        for (candidate in titleCandidates(query)) {
            val entry = runCatching {
                if (a.hasEntryByTitle(candidate)) a.getEntryByTitle(candidate) else null
            }.getOrNull() ?: continue
            val item = runCatching { if (entry.isRedirect) entry.redirect else entry.getItem(true) }.getOrNull() ?: continue
            val path = runCatching { item.path }.getOrDefault(runCatching { entry.path }.getOrDefault(""))
            if (path.isBlank()) continue
            val title = runCatching { item.title }.getOrDefault(runCatching { entry.title }.getOrDefault(candidate))
            out.putIfAbsent(path, Hit(path = path, title = title, snippet = ""))
            if (out.size >= count) break
        }
        return out.values.toList()
    }

    private fun titleCandidates(query: String): List<String> {
        val rawWords = Regex("[A-Za-z0-9]+(?:[-'][A-Za-z0-9]+)*").findAll(query.lowercase(Locale.ROOT)).map { it.value }.toList()
        val raw = rawWords.filter { it !in STOPWORDS }
        val ordered = linkedSetOf<String>()
        fun add(text: String) {
            val cleaned = text.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isEmpty()) return
            ordered.add(cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() })
            if (cleaned.length <= 5 && cleaned.all { it.isLetterOrDigit() }) ordered.add(cleaned.uppercase(Locale.ROOT))
        }
        val surface = rawWords.toMutableList()
        while (surface.isNotEmpty() && surface.first() in STOPWORDS) surface.removeAt(0)
        for (size in minOf(6, surface.size) downTo 2) {
            val window = surface.take(size).toMutableList()
            while (window.isNotEmpty() && window.last() in STOPWORDS) window.removeAt(window.lastIndex)
            if (window.size > 1) add(window.joinToString(" "))
        }
        for (size in minOf(5, raw.size) downTo 2) {
            for (start in 0..(raw.size - size)) add(raw.subList(start, start + size).joinToString(" "))
        }
        for (concept in analyzeQuery(query).concepts) {
            val forms = concept.forms
            add(forms.first().joinToString(" "))
            for (alt in forms.drop(1)) add(alt.joinToString(" "))
        }
        if (surface.isNotEmpty()) add(surface.joinToString(" "))
        if (raw.isNotEmpty()) add(raw.joinToString(" "))
        return ordered.toList()
    }

    private data class QueryConcept(val forms: List<List<String>>)
    private data class AnalyzedQuery(val raw: String, val contentTokens: List<String>, val concepts: List<QueryConcept>)

    private fun analyzeQuery(text: String): AnalyzedQuery {
        val tokens = Regex("[A-Za-z0-9]+(?:[-'][A-Za-z0-9]+)*").findAll(text.lowercase(Locale.ROOT))
            .map { stem(it.value) }.toList()
        val content = tokens.filter { it !in STOPWORDS }
        val concepts = mutableListOf<QueryConcept>()
        var i = 0
        while (i < content.size) {
            val phrase = longestPhraseMatch(content, i)
            val (seq, alts) = if (phrase != null) phrase else (listOf(content[i]) to tokenSynonyms(content[i]))
            if (concepts.none { it.forms.first() == seq }) concepts.add(QueryConcept(listOf(seq) + alts))
            i += seq.size
        }
        return AnalyzedQuery(text, content, concepts)
    }

    private fun querySearchTexts(query: String): List<String> {
        val q = analyzeQuery(query)
        val original = q.contentTokens.joinToString(" ")
        val subject = q.contentTokens.filter { it !in GENERIC_TERMS }.joinToString(" ")
        val synonym = q.concepts.flatMap { concept -> (concept.forms.getOrNull(1) ?: concept.forms.first()) }.joinToString(" ")
        return linkedSetOf(original, subject, synonym, query.trim()).filter { it.isNotBlank() }
    }

    private data class Block(val text: String, val section: String, val anchor: String?, val index: Int)
    private data class ScoredUnit(
        val text: String, val articleTitle: String, val path: String, val section: String, val anchor: String?,
        val score: Double, val coverage: Double, val searchRank: Int, val unitIndex: Int,
    )

    private fun extractBlocks(doc: Document): List<Block> {
        doc.select("script,style,noscript,.navbox,.infobox,.mw-editsection,.reference,.reflist,table.navbox").remove()
        val blocks = mutableListOf<Block>()
        var section = "Lead"
        var anchor: String? = null
        var idx = 0
        val body = doc.selectFirst(".mw-parser-output") ?: doc.body()
        val nodes = body.select("h1,h2,h3,h4,p,li,blockquote,dd,dt")
        for (el in nodes) {
            val tag = el.tagName().lowercase(Locale.ROOT)
            if (tag.startsWith("h")) {
                val heading = clean(el.text())
                    .replace(Regex("\\[edit\\]$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (heading.isNotBlank()) {
                    section = heading
                    anchor = el.id().ifBlank { el.selectFirst("[id]")?.id() }
                }
                continue
            }
            val text = clean(el.text())
            if (text.length < 40) continue
            if (text.count { it.isLetterOrDigit() } < 20) continue
            blocks.add(Block(text = text, section = section, anchor = anchor, index = idx++))
        }
        return blocks
    }

    private fun scoreBlocks(
        articleTitle: String, path: String, snapshot: Snapshot,
        blocks: List<Block>, tokens: List<String>, query: String,
    ): List<ScoredUnit> {
        val qNorm = normalize(query)
        val out = mutableListOf<ScoredUnit>()
        for (b in blocks) {
            val hay = normalize(b.text)
            val titleHay = normalize("$articleTitle ${b.section}")
            var hits = 0
            var titleHits = 0
            for (t in tokens) {
                if (hay.contains(t)) hits++
                if (titleHay.contains(t)) titleHits++
            }
            val coverage = hits.toDouble() / tokens.size.toDouble()
            val titleCoverage = titleHits.toDouble() / tokens.size.toDouble()
            val phrase = if (qNorm.length >= 12 && hay.contains(qNorm)) 0.25 else 0.0
            val lead = if (b.section.equals("Lead", true)) 0.05 else 0.0
            val score = (coverage * 0.7) + (titleCoverage * 0.15) + phrase + lead
            if (coverage >= 0.34 && score >= 0.40) {
                out.add(ScoredUnit(b.text, articleTitle, path, b.section, b.anchor, score, coverage, 0, b.index))
            }
        }
        return out.sortedByDescending { it.score }.take(5)
    }

    private fun rewriteHtml(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("script,iframe,object,embed,meta[http-equiv=refresh]").remove()
        // rewrite links/images to zim:// scheme handled by WebViewClient
        doc.select("[src]").forEach { el ->
            val src = el.attr("src").trim()
            if (src.isNotEmpty() && !src.startsWith("data:") && !src.startsWith("http") && !src.startsWith("zim://")) {
                el.attr("src", "zim://asset/${normalizePath(src)}")
            }
        }
        doc.select("[href]").forEach { el ->
            val href = el.attr("href").trim()
            if (href.isEmpty() || href.startsWith("#") || href.startsWith("data:") || href.startsWith("zim://")) return@forEach
            if (href.startsWith("http://") || href.startsWith("https://") || href.startsWith("//")) {
                el.attr("target", "_blank")
                return@forEach
            }
            el.attr("href", "zim://article/${normalizePath(href)}")
        }
        doc.head().append("""<meta name="viewport" content="width=device-width, initial-scale=1">""")
        doc.head().append("""<style>body{padding:12px;font-size:16px;line-height:1.5;} img{max-width:100%;height:auto;} table{display:block;overflow-x:auto;}</style>""")
        return doc.outerHtml()
    }

    private fun normalizePath(raw: String): String {
        var p = raw.substringBefore('#').substringBefore('?').trim()
        while (p.startsWith("./")) p = p.removePrefix("./")
        if (p.startsWith("../")) p = p.removePrefix("../")
        return p.trimStart('/')
    }

    private fun displayName(uri: Uri): String {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        } ?: (uri.lastPathSegment ?: "archive.zim")
    }

    private fun resolveFilePath(uri: Uri): String? {
        // Common case for files on shared storage.
        val projection = arrayOf(android.provider.MediaStore.MediaColumns.DATA)
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx)?.takeIf { File(it).exists() } else null
            }
        }.getOrNull()
    }

    private fun contentTokens(query: String): List<String> {
        return Regex("[A-Za-z0-9]+(?:[-'][A-Za-z0-9]+)*").findAll(query.lowercase(Locale.ROOT))
            .map { stem(it.value) }
            .filter { it.length > 2 && it !in STOPWORDS }
            .distinct()
            .toList()
    }

    private fun stem(token: String): String {
        if (token.length > 3 && token.endsWith("s") && !token.endsWith("ss")) return token.dropLast(1)
        return token
    }

    private fun tokenSynonyms(token: String): List<List<String>> = TOKEN_SYNONYMS[listOf(token)].orEmpty()

    private fun longestPhraseMatch(content: List<String>, index: Int): Pair<List<String>, List<List<String>>>? {
        val limit = minOf(MAX_PHRASE, content.size - index)
        for (length in limit downTo 1) {
            val seq = content.subList(index, index + length)
            if (length > 1 && PHRASE_SYNONYMS.containsKey(seq)) return seq to PHRASE_SYNONYMS.getValue(seq)
            if (length == 1 && TOKEN_SYNONYMS.containsKey(seq)) return seq to TOKEN_SYNONYMS.getValue(seq)
        }
        return null
    }

    private fun clean(s: String): String = s.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    private fun normalize(s: String): String = clean(s).lowercase(Locale.ROOT)

    companion object {
        private val STOPWORDS = setOf(
            "a","about","above","after","also","am","an","and","are","as","at","be","been","being","before","below","between","but","by","can","could","describe","diagram","diagrams","did","display","displays","do","doe","does","done","during","explain","figure","figures","for","from","he","her","here","his","how","i","if","image","images","in","into","is","it","its","may","me","might","must","my","of","on","or","our","over","photo","photos","picture","pictures","please","shall","she","should","show","showing","shown","shows","such","tell","than","that","the","their","them","then","there","these","they","thi","this","those","to","under","us","use","used","uses","using","was","we","were","what","when","where","which","who","whom","whose","why","will","with","would","you","your"
        )
        private val GENERIC_TERMS = setOf(
            "cause","causes","common","commonly","complication","complications","definition","diagnose","diagnosed","diagnosis","effect","effects","happen","happens","prevent","prevention","risk","risks","sign","signs","symptom","symptoms","treat","treated","treating","treatment","treatments","treats","work","works"
        )
        private val PHRASE_SYNONYMS: Map<List<String>, List<List<String>>> = mapOf(
            listOf("heart","attack") to listOf(listOf("myocardial","infarction")),
            listOf("high","blood","pressure") to listOf(listOf("hypertension")),
            listOf("low","blood","pressure") to listOf(listOf("hypotension")),
            listOf("side","effect") to listOf(listOf("adverse","effect"), listOf("adverse","reaction"), listOf("side","effects")),
            listOf("side","effects") to listOf(listOf("adverse","effects"), listOf("adverse","reactions"), listOf("side","effect")),
            listOf("blood","sugar") to listOf(listOf("blood","glucose"), listOf("glucose")),
            listOf("blood","clot") to listOf(listOf("thrombus"), listOf("thrombosis")),
            listOf("stomach","ulcer") to listOf(listOf("peptic","ulcer")),
            listOf("kidney","failure") to listOf(listOf("renal","failure")),
            listOf("kidney","disease") to listOf(listOf("renal","disease")),
            listOf("liver","disease") to listOf(listOf("hepatic","disease")),
            listOf("lung","cancer") to listOf(listOf("lung","carcinoma")),
            listOf("breast","cancer") to listOf(listOf("breast","carcinoma")),
        )
        private val TOKEN_SYNONYMS: Map<List<String>, List<List<String>>> = mapOf(
            listOf("kidney") to listOf(listOf("renal")),
            listOf("liver") to listOf(listOf("hepatic")),
            listOf("heart") to listOf(listOf("cardiac")),
            listOf("lung") to listOf(listOf("pulmonary")),
            listOf("symptom") to listOf(listOf("sign")),
            listOf("symptoms") to listOf(listOf("signs")),
            listOf("treatment") to listOf(listOf("management"), listOf("therapy")),
            listOf("treatments") to listOf(listOf("management"), listOf("therapies")),
            listOf("dose") to listOf(listOf("dosage"), listOf("dosing")),
            listOf("doses") to listOf(listOf("dosage"), listOf("dosing")),
        )
        private val MAX_PHRASE = (PHRASE_SYNONYMS.keys + TOKEN_SYNONYMS.keys).maxOf { it.size }
    }
}
