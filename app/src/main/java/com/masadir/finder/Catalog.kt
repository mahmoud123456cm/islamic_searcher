package com.masadir.finder

import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.IOException
import java.io.InputStreamReader

class CatalogEntry(val id: Int, val title: String, val author: String) {
    val key: String = Arabic.norm("$title $author")
    val titleKey: String = Arabic.norm(title)
}

object Catalog {
    @Volatile
    var entries: List<CatalogEntry> = emptyList()

    fun search(query: String, limit: Int = 100): List<CatalogEntry> {
        val words = Arabic.words(query)
        if (words.isEmpty()) return emptyList()
        val full = Arabic.norm(query)
        val scored = ArrayList<Pair<Int, CatalogEntry>>()
        for (e in entries) {
            if (words.all { e.key.contains(it) }) {
                val score = when {
                    e.titleKey == full -> 0
                    e.titleKey.startsWith(full) -> 1
                    e.titleKey.contains(full) -> 2
                    words.all { e.titleKey.contains(it) } -> 3
                    else -> 4
                }
                scored.add(score to e)
            }
        }
        scored.sortWith(compareBy({ it.first }, { it.second.title.length }))
        return scored.take(limit).map { it.second }
    }
}

object CatalogParser {
    private class Raw(val id: Int, val name: String, val authorRef: String)

    fun parse(file: File): List<CatalogEntry> {
        val authorName = HashMap<String, String>()
        val bookAuthor = HashMap<Int, String>()
        val raws = ArrayList<Raw>()
        try {
            file.inputStream().buffered(1 shl 16).use { ins ->
                val r = JsonReader(InputStreamReader(ins, Charsets.UTF_8))
                if (r.peek() != JsonToken.BEGIN_OBJECT) {
                    throw BookFormatException("شكل فهرس الكتب غير متوقع", BookParser.head(file))
                }
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "authors" -> collection(r) { key -> author(r, key, authorName, bookAuthor) }
                        "books" -> collection(r) { key -> book(r, key, raws) }
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            }
        } catch (e: IOException) {
            throw BookFormatException("ملف الفهرس غير مكتمل أو تالف: ${e.message}", BookParser.head(file))
        } catch (e: IllegalStateException) {
            throw BookFormatException("ملف الفهرس غير مكتمل أو تالف: ${e.message}", BookParser.head(file))
        }
        val list = raws.map { rw ->
            val byId = authorName[rw.authorRef]
            val asText = if (rw.authorRef.isNotEmpty() && rw.authorRef.toIntOrNull() == null) rw.authorRef else null
            CatalogEntry(rw.id, rw.name, byId ?: asText ?: bookAuthor[rw.id] ?: "")
        }
        if (list.isEmpty()) throw BookFormatException("لم أجد كتبًا في الفهرس", BookParser.head(file))
        return list
    }

    /** يقرأ مجموعة (كائن مفاتيحه أرقام أو مصفوفة) ويستدعي each لكل عنصر؛ each يستهلك قيمة واحدة بالضبط. */
    private fun collection(r: JsonReader, each: (String?) -> Unit) {
        when (r.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                r.beginObject()
                while (r.hasNext()) {
                    val k = r.nextName()
                    each(k)
                }
                r.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                while (r.hasNext()) each(null)
                r.endArray()
            }
            else -> r.skipValue()
        }
    }

    private fun scalar(r: JsonReader): String = when (r.peek()) {
        JsonToken.STRING -> r.nextString().trim()
        JsonToken.NUMBER -> r.nextString().removeSuffix(".0")
        else -> {
            r.skipValue()
            ""
        }
    }

    private fun author(r: JsonReader, key: String?, names: HashMap<String, String>, bookAuthor: HashMap<Int, String>) {
        if (r.peek() != JsonToken.BEGIN_OBJECT) {
            r.skipValue()
            return
        }
        var id = key ?: ""
        var name = ""
        val bids = ArrayList<Int>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "id" -> id = scalar(r)
                "name", "n", "title" -> name = scalar(r)
                "books" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray()
                    while (r.hasNext()) {
                        val pk = r.peek()
                        if (pk == JsonToken.NUMBER || pk == JsonToken.STRING) scalar(r).toIntOrNull()?.let { bids.add(it) } else r.skipValue()
                    }
                    r.endArray()
                } else r.skipValue()
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (name.isNotEmpty()) {
            if (id.isNotEmpty()) names[id] = name
            for (b in bids) if (!bookAuthor.containsKey(b)) bookAuthor[b] = name
        }
    }

    private fun book(r: JsonReader, key: String?, raws: ArrayList<Raw>) {
        when (r.peek()) {
            JsonToken.STRING -> {
                val n = r.nextString()
                key?.toIntOrNull()?.let { raws.add(Raw(it, n, "")) }
            }
            JsonToken.BEGIN_ARRAY -> {
                var n = ""
                r.beginArray()
                while (r.hasNext()) {
                    if (n.isEmpty() && r.peek() == JsonToken.STRING) n = r.nextString() else r.skipValue()
                }
                r.endArray()
                if (n.isNotEmpty()) key?.toIntOrNull()?.let { raws.add(Raw(it, n, "")) }
            }
            JsonToken.BEGIN_OBJECT -> {
                var id = key ?: ""
                var name = ""
                var a = ""
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "id" -> id = scalar(r)
                        "name", "title", "n", "t" -> name = scalar(r)
                        "author", "author_id", "auth", "a" -> a = scalar(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                id.toIntOrNull()?.let { if (name.isNotEmpty()) raws.add(Raw(it, name, a)) }
            }
            else -> r.skipValue()
        }
    }
}
