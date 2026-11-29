package com.masadir.finder

import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

class HttpError(val code: Int, url: String) : IOException("HTTP $code for $url")

object Net {
    private const val UA = "MasadirFinder/1.0 (Android study tool)"

    /** ينزّل الملف إلى مسار مؤقت ثم ينقله إلى dest؛ يبلّغ عن التقدم كل 5 ميغابايت. */
    fun download(url: String, dest: File, onProgress: (String) -> Unit) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 40_000
        c.setRequestProperty("User-Agent", UA)
        try {
            val code = c.responseCode
            if (code != 200) throw HttpError(code, url)
            var total = 0L
            val step = 5L * 1024 * 1024
            var nextReport = step
            c.inputStream.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        total += n
                        if (total >= nextReport) {
                            onProgress("تم تنزيل ${total / 1048576} ميغابايت…")
                            nextReport += step
                        }
                    }
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("تعذر حفظ الملف")
        } catch (e: Exception) {
            tmp.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    fun friendly(e: Throwable): String = when (e) {
        is UnknownHostException, is ConnectException, is SocketTimeoutException ->
            "تعذر الاتصال بالإنترنت. تأكد من الاتصال ثم اضغط إعادة المحاولة."
        is HttpError ->
            if (e.code == 404 || e.code == 403) "هذا الكتاب غير متوفر في الخادم بصيغة يمكن البحث فيها."
            else "الخادم لم يستجب بشكل صحيح، الرمز ${e.code}."
        is BookFormatException -> "تعذر قراءة الملف لأن شكله غير متوقع. اضغط نسخ تفاصيل الخطأ وأرسلها للمطوّر."
        is OutOfMemoryError -> "ذاكرة الجهاز لا تكفي لهذا الكتاب الكبير."
        else -> "حدث خطأ غير متوقع."
    }

    fun technical(e: Throwable): String {
        val sb = StringBuilder()
        sb.append(friendly(e)).append('\n').append(e.javaClass.name).append(": ").append(e.message ?: "")
        if (e is BookFormatException && e.head.isNotEmpty()) sb.append("\n--- بداية الملف ---\n").append(e.head)
        return sb.toString()
    }
}
