package com.masadir.finder

import android.content.Context
import java.io.File

object CatalogStore {
    private const val URL_CATALOG = "https://files.turath.io/data-v3.json"

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, "catalog.tsv")

    fun ageDays(ctx: Context): Long {
        val f = cacheFile(ctx)
        return if (!f.exists()) Long.MAX_VALUE else (System.currentTimeMillis() - f.lastModified()) / 86_400_000L
    }

    fun loadCache(ctx: Context): Boolean {
        val f = cacheFile(ctx)
        if (!f.exists()) return false
        val list = ArrayList<CatalogEntry>()
        f.forEachLine { line ->
            val p = line.split('\t')
            if (p.size >= 2) {
                val id = p[0].toIntOrNull()
                if (id != null) list.add(CatalogEntry(id, p[1], if (p.size > 2) p[2] else ""))
            }
        }
        if (list.isEmpty()) return false
        Catalog.entries = list
        return true
    }

    fun download(ctx: Context, onProgress: (String) -> Unit) {
        val tmp = File(ctx.cacheDir, "data-v3.json")
        Net.download(URL_CATALOG, tmp, onProgress)
        try {
            onProgress("جارٍ تجهيز قائمة الكتب…")
            val list = CatalogParser.parse(tmp)
            val out = File(ctx.filesDir, "catalog.tsv.part")
            out.bufferedWriter().use { w ->
                for (e in list) {
                    w.write(e.id.toString())
                    w.write("\t")
                    w.write(clean(e.title))
                    w.write("\t")
                    w.write(clean(e.author))
                    w.write("\n")
                }
            }
            val dest = cacheFile(ctx)
            if (dest.exists()) dest.delete()
            out.renameTo(dest)
            Catalog.entries = list
        } finally {
            tmp.delete()
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}

object BookStore {
    @Volatile
    var current: Book? = null

    fun load(ctx: Context, id: Int, title: String, author: String, onProgress: (String) -> Unit): Book {
        current?.let { if (it.id == id) return it }
        current = null // نحرر الكتاب السابق من الذاكرة قبل قراءة الجديد
        val dir = File(ctx.filesDir, "books").apply { mkdirs() }
        val f = File(dir, "$id.json")
        if (!f.exists() || f.length() == 0L) {
            Net.download("https://files.turath.io/books-v3/$id.json", f, onProgress)
        }
        onProgress("جارٍ تجهيز الكتاب…")
        try {
            val b = BookParser.parse(f, id, title, author)
            current = b
            return b
        } catch (e: BookFormatException) {
            f.delete()
            throw e
        }
    }
}

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("masadir", Context.MODE_PRIVATE)

    fun recents(ctx: Context): List<CatalogEntry> {
        val raw = sp(ctx).getString("recent", "") ?: ""
        val out = ArrayList<CatalogEntry>()
        for (line in raw.split('\n')) {
            val p = line.split('\t')
            val id = p.getOrNull(0)?.toIntOrNull() ?: continue
            out.add(CatalogEntry(id, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }))
        }
        return out
    }

    fun addRecent(ctx: Context, e: CatalogEntry) {
        val list = ArrayList<CatalogEntry>()
        list.add(e)
        for (r in recents(ctx)) if (r.id != e.id) list.add(r)
        val text = list.take(20).joinToString("\n") {
            "${it.id}\t${it.title.replace('\t', ' ').replace('\n', ' ')}\t${it.author.replace('\t', ' ').replace('\n', ' ')}"
        }
        sp(ctx).edit().putString("recent", text).apply()
    }

    fun lastPage(ctx: Context, bookId: Int): Int = sp(ctx).getInt("pos_$bookId", -1)

    fun setLastPage(ctx: Context, bookId: Int, page: Int) {
        sp(ctx).edit().putInt("pos_$bookId", page).apply()
    }
}
