package com.masadir.finder

/** تطبيع النص العربي للبحث: حذف التشكيل والتطويل وتوحيد الألف والياء والتاء المربوطة وتحويل الرموز إلى مسافة. */
object Arabic {
    private const val SKIP = '\uFFFF'

    fun isMark(c: Char): Boolean {
        val code = c.code
        return code in 0x064B..0x065F || code == 0x0670 || code == 0x0640 ||
            code in 0x06D6..0x06DC || code in 0x06DF..0x06E8 || code in 0x06EA..0x06ED ||
            code == 0x200C || code == 0x200D || code == 0x200E || code == 0x200F || code == 0x061C
    }

    private fun mapChar(c: Char): Char {
        if (isMark(c)) return SKIP
        val code = c.code
        return when {
            c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> 'ا'
            c == 'ى' || c == 'ی' -> 'ي'
            c == 'ة' -> 'ه'
            c == 'ؤ' || c == 'ئ' -> 'ء'
            c == 'ک' -> 'ك'
            code in 0x0660..0x0669 -> '0' + (code - 0x0660)
            code in 0x06F0..0x06F9 -> '0' + (code - 0x06F0)
            Character.isLetterOrDigit(c) -> c.lowercaseChar()
            else -> ' '
        }
    }

    fun norm(s: String): String {
        val sb = StringBuilder(s.length)
        var lastSpace = true
        for (ch in s) {
            val m = mapChar(ch)
            if (m == SKIP) continue
            if (m == ' ') {
                if (!lastSpace) {
                    sb.append(' ')
                    lastSpace = true
                }
            } else {
                sb.append(m)
                lastSpace = false
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.setLength(sb.length - 1)
        return sb.toString()
    }

    /** نص مطبَّع مع خريطة: map[i] = موضع الحرف i في النص الأصلي. */
    class Mapped(val text: String, val map: IntArray)

    fun normMapped(s: String): Mapped {
        val sb = StringBuilder(s.length)
        val map = IntArray(s.length + 1)
        var lastSpace = true
        for (i in s.indices) {
            val m = mapChar(s[i])
            if (m == SKIP) continue
            if (m == ' ') {
                if (!lastSpace) {
                    map[sb.length] = i
                    sb.append(' ')
                    lastSpace = true
                }
            } else {
                map[sb.length] = i
                sb.append(m)
                lastSpace = false
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.setLength(sb.length - 1)
        return Mapped(sb.toString(), map)
    }

    fun words(q: String): List<String> = norm(q).split(' ').filter { it.isNotEmpty() }.distinct()

    /** يحوّل الأرقام الهندية (٠١٢) إلى لاتينية ويحذف ما ليس رقمًا. */
    fun digits(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            val code = c.code
            when {
                c in '0'..'9' -> sb.append(c)
                code in 0x0660..0x0669 -> sb.append('0' + (code - 0x0660))
                code in 0x06F0..0x06F9 -> sb.append('0' + (code - 0x06F0))
            }
        }
        return sb.toString().trimStart('0').ifEmpty { if (sb.isNotEmpty()) "0" else "" }
    }
}
