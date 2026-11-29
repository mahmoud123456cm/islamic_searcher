package com.masadir.finder

class SearchResult(
    val pages: IntArray,
    val cross: BooleanArray,
    val capped: Boolean,
    /** true إذا لم توجد العبارة كاملة فبحثنا بالكلمات المتفرقة. */
    val fellBack: Boolean,
    /** الوضع الفعلي المستخدم: كلمات متفرقة أم عبارة. */
    val allWords: Boolean
)

object Searcher {
    const val MAX_HITS = 1000
    private val WS = Regex("\\s+")

    fun search(book: Book, query: String, wantAllWords: Boolean): SearchResult {
        val q = Arabic.norm(query)
        if (q.isEmpty()) return SearchResult(IntArray(0), BooleanArray(0), false, false, wantAllWords)
        val words = q.split(' ').filter { it.isNotEmpty() }.distinct()
        val np = book.normalized()
        if (!wantAllWords || words.size == 1) {
            val r = phrase(np, q)
            if (r.pages.isNotEmpty() || words.size == 1) return r
            val r2 = allWords(np, words)
            return SearchResult(r2.pages, r2.cross, r2.capped, true, true)
        }
        return allWords(np, words)
    }

    private fun phrase(np: Array<String>, q: String): SearchResult {
        val pages = ArrayList<Int>()
        val cross = ArrayList<Boolean>()
        var capped = false
        var prevHit = false
        for (i in np.indices) {
            val cur = np[i]
            if (i > 0 && !prevHit && q.length > 1) {
                val joined = np[i - 1].takeLast(q.length - 1) + " " + cur.take(q.length - 1)
                if (joined.contains(q)) {
                    pages.add(i - 1)
                    cross.add(true)
                }
            }
            val hit = cur.contains(q)
            if (hit) {
                pages.add(i)
                cross.add(false)
            }
            prevHit = hit
            if (pages.size >= MAX_HITS) {
                capped = i < np.size - 1
                break
            }
        }
        return SearchResult(pages.toIntArray(), cross.toBooleanArray(), capped, false, false)
    }

    private fun allWords(np: Array<String>, words: List<String>): SearchResult {
        val pages = ArrayList<Int>()
        var capped = false
        for (i in np.indices) {
            val cur = np[i]
            if (words.all { cur.contains(it) }) pages.add(i)
            if (pages.size >= MAX_HITS) {
                capped = i < np.size - 1
                break
            }
        }
        return SearchResult(pages.toIntArray(), BooleanArray(pages.size), capped, false, true)
    }

    /** مواضع التمييز في النص الأصلي. */
    fun highlight(text: String, query: String, allWords: Boolean): List<IntRange> {
        val q = Arabic.norm(query)
        if (q.isEmpty()) return emptyList()
        val m = Arabic.normMapped(text)
        val needles = if (allWords) q.split(' ').filter { it.isNotEmpty() }.distinct() else listOf(q)
        val out = ArrayList<IntRange>()
        for (nd in needles) {
            var from = 0
            while (out.size < 500) {
                val at = m.text.indexOf(nd, from)
                if (at < 0) break
                val s = m.map[at]
                var e = m.map[at + nd.length - 1] + 1
                while (e < text.length && Arabic.isMark(text[e])) e++
                out.add(IntRange(s, e - 1))
                from = at + nd.length
            }
        }
        out.sortBy { it.first }
        return out
    }

    private fun flat(s: String): String = s.replace(WS, " ").trim()

    fun snippet(book: Book, page: Int, query: String, allWords: Boolean, cross: Boolean): String {
        val text = book.texts[page]
        val ranges = highlight(text, query, allWords)
        if (ranges.isEmpty()) {
            return if (cross) "…" + flat(text.takeLast(150)) else flat(text.take(150)) + "…"
        }
        val r = ranges.first()
        val from = (r.first - 70).coerceAtLeast(0)
        val to = (r.last + 1 + 130).coerceAtMost(text.length)
        return (if (from > 0) "…" else "") + flat(text.substring(from, to)) + (if (to < text.length) "…" else "")
    }
}
