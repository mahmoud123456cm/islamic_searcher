package com.masadir.finder

import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.IOException
import java.io.InputStreamReader

class BookFormatException(message: String, val head: String = "") : Exception(message)

class Book(
    val id: Int,
    val title: String,
    val author: String,
    val texts: Array<String>,
    val vols: Array<String>,
    val nums: Array<String>
) {
    val size: Int get() = texts.size
    private val hasVols: Boolean = vols.filter { it.isNotEmpty() }.toSet().size > 1
    private var norm: Array<String>? = null

    @Synchronized
    fun normalized(): Array<String> {
        norm?.let { return it }
        val n = Array(texts.size) { Arabic.norm(texts[it]) }
        norm = n
        return n
    }

    fun label(i: Int): String = buildString {
        if (hasVols && vols[i].isNotEmpty()) append("الجزء ").append(vols[i]).append("، ")
        if (nums[i].isNotEmpty()) append("الصفحة ").append(nums[i]) else append("الموضع ").append(i + 1)
    }

    /** مرجع جاهز للنسخ: الكتاب، المؤلف، الجزء والصفحة. */
    fun reference(i: Int): String {
        val parts = ArrayList<String>()
        parts.add(title)
        if (author.isNotEmpty()) parts.add(author)
        parts.add(label(i))
        return parts.joinToString("، ")
    }

    fun findPage(vol: String, num: String): Int {
        for (i in texts.indices) if (nums[i] == num && (vol.isEmpty() || vols[i] == vol)) return i
        return -1
    }
}

object BookParser {
    private val TAG = Regex("<[^>]*>")
    private val PAGES_KEY = setOf("pages")
    private val FALLBACK_KEYS = setOf("pages", "content", "texts", "data", "book")

    private class Pages {
        val t = ArrayList<String>()
        val v = ArrayList<String>()
        val n = ArrayList<String>()
    }

    fun head(file: File, n: Int = 500): String = try {
        file.inputStream().use {
            val b = ByteArray(n)
            val k = it.read(b)
            if (k <= 0) "" else String(b, 0, k, Charsets.UTF_8)
        }
    } catch (e: Exception) {
        ""
    }

    fun parse(file: File, id: Int, title: String, author: String): Book {
        val p = tryParse(file, PAGES_KEY) ?: tryParse(file, FALLBACK_KEYS)
        if (p == null || p.t.isEmpty()) throw BookFormatException("لم أجد صفحات في ملف الكتاب", head(file))
        return Book(id, title, author, p.t.toTypedArray(), p.v.toTypedArray(), p.n.toTypedArray())
    }

    private fun tryParse(file: File, keys: Set<String>): Pages? {
        val p = Pages()
        try {
            file.inputStream().buffered(1 shl 16).use { ins ->
                val r = JsonReader(InputStreamReader(ins, Charsets.UTF_8))
                when (r.peek()) {
                    JsonToken.BEGIN_ARRAY -> readPages(r, p)
                    JsonToken.BEGIN_OBJECT -> {
                        r.beginObject()
                        while (r.hasNext()) {
                            val name = r.nextName()
                            if (name in keys && p.t.isEmpty() && r.peek() == JsonToken.BEGIN_ARRAY) readPages(r, p) else r.skipValue()
                        }
                        r.endObject()
                    }
                    else -> {}
                }
            }
        } catch (e: IOException) {
            throw BookFormatException("الملف غير مكتمل أو تالف: ${e.message}", head(file))
        } catch (e: IllegalStateException) {
            throw BookFormatException("الملف غير مكتمل أو تالف: ${e.message}", head(file))
        }
        return if (p.t.isEmpty()) null else p
    }

    private fun readPages(r: JsonReader, p: Pages) {
        r.beginArray()
        while (r.hasNext()) {
            when (r.peek()) {
                JsonToken.STRING -> {
                    p.t.add(clean(r.nextString()))
                    p.v.add("")
                    p.n.add("")
                }
                JsonToken.BEGIN_OBJECT -> {
                    var t = ""
                    var v = ""
                    var n = ""
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "text", "t", "content", "body" -> t = if (r.peek() == JsonToken.STRING) r.nextString() else { r.skipValue(); "" }
                            "vol", "volume", "v", "part", "juz" -> v = scalar(r)
                            "page", "p", "pg", "num", "number", "n" -> n = scalar(r)
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    p.t.add(clean(t))
                    p.v.add(v)
                    p.n.add(n)
                }
                else -> r.skipValue()
            }
        }
        r.endArray()
    }

    private fun scalar(r: JsonReader): String = when (r.peek()) {
        JsonToken.STRING -> r.nextString().trim()
        JsonToken.NUMBER -> r.nextString().removeSuffix(".0")
        else -> {
            r.skipValue()
            ""
        }
    }

    private fun clean(s: String): String {
        var t = s
        if (t.indexOf('<') >= 0) t = TAG.replace(t, "")
        if (t.indexOf('&') >= 0) t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        return t.replace("\r", "").trim()
    }
}
