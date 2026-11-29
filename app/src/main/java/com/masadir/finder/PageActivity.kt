package com.masadir.finder

import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Arrays

class PageActivity : BaseActivity() {
    private var book: Book? = null
    private var bookId = 0
    private var title = ""
    private var author = ""
    private var page = 0
    private var hits = IntArray(0)
    private var cross = BooleanArray(0)
    private var query = ""
    private var allWords = false

    private lateinit var status: TextView
    private lateinit var scroll: ScrollView
    private lateinit var paraBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bookId = intent.getIntExtra("id", 0)
        title = intent.getStringExtra("title") ?: ""
        author = intent.getStringExtra("author") ?: ""
        page = intent.getIntExtra("page", 0)
        hits = intent.getIntArrayExtra("hits") ?: IntArray(0)
        cross = intent.getBooleanArrayExtra("cross") ?: BooleanArray(0)
        query = intent.getStringExtra("q") ?: ""
        allWords = intent.getBooleanExtra("all", false)

        val root = vbox(8)
        status = TextView(this).apply {
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        scroll = ScrollView(this)
        paraBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        scroll.addView(paraBox)
        root.addView(status)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(row(button("الصفحة السابقة") { go(page - 1) }, button("الصفحة التالية") { go(page + 1) }))
        if (hits.isNotEmpty()) {
            root.addView(row(button("النتيجة السابقة") { gotoHit(-1) }, button("النتيجة التالية") { gotoHit(1) }))
        }
        root.addView(row(
            button("نسخ المرجع") { copyRef() },
            button("نسخ نص الصفحة") { copyPage() }
        ))
        root.addView(row(button("الانتقال إلى صفحة") { askPage() }, button("رجوع") { finish() }))
        setRoot(root)

        val cur = BookStore.current
        if (cur != null && cur.id == bookId) {
            start(cur)
        } else {
            status.text = "جارٍ فتح الكتاب…"
            Work.pool.execute {
                try {
                    val b = BookStore.load(applicationContext, bookId, title, author) { }
                    ui { start(b) }
                } catch (e: Throwable) {
                    ui { status.text = Net.friendly(e) }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (book != null) Prefs.setLastPage(applicationContext, bookId, page)
    }

    private fun start(b: Book) {
        book = b
        if (page !in 0 until b.size) page = 0
        show(page)
    }

    private fun go(i: Int) {
        val b = book ?: return
        when {
            i < 0 -> say("هذه أول صفحة في الكتاب")
            i >= b.size -> say("هذه آخر صفحة في الكتاب")
            else -> show(i)
        }
    }

    private fun gotoHit(dir: Int) {
        if (hits.isEmpty()) return
        val idx = Arrays.binarySearch(hits, page)
        val target = if (idx >= 0) idx + dir else if (dir > 0) -(idx + 1) else -(idx + 1) - 1
        when {
            target < 0 -> say("هذه أول نتيجة")
            target >= hits.size -> say("هذه آخر نتيجة")
            else -> show(hits[target])
        }
    }

    private fun resultInfo(i: Int): String {
        if (hits.isEmpty()) return ""
        val idx = Arrays.binarySearch(hits, i)
        return if (idx >= 0) "، النتيجة ${idx + 1} من ${hits.size}" else "، خارج النتائج"
    }

    private fun show(i: Int) {
        val b = book ?: return
        page = i
        val text = b.texts[i]
        val label = b.label(i)
        val info = resultInfo(i)
        status.text = "${b.title} — $label$info"

        val ranges = if (query.isNotBlank()) Searcher.highlight(text, query, allWords) else emptyList()
        val idxHit = if (hits.isNotEmpty()) Arrays.binarySearch(hits, i) else -1
        val crossHere = idxHit >= 0 && idxHit < cross.size && cross[idxHit]

        paraBox.removeAllViews()
        var firstPara: TextView? = null
        var lastPara: TextView? = null
        var hitPara: TextView? = null
        var hitParaText = ""
        var firstParaText = ""
        var lastParaText = ""

        if (text.isBlank()) {
            val tv = paragraphView(SpannableString("(صفحة فارغة)"))
            paraBox.addView(tv)
            firstPara = tv
            lastPara = tv
            firstParaText = "صفحة فارغة"
            lastParaText = firstParaText
        } else {
            var start = 0
            while (start <= text.length) {
                var end = text.indexOf('\n', start)
                if (end < 0) end = text.length
                val seg = text.substring(start, end)
                if (seg.isNotBlank()) {
                    val sp = SpannableString(seg)
                    var hasHit = false
                    for (r in ranges) {
                        if (r.first < end && r.last + 1 > start) {
                            val a = maxOf(r.first, start) - start
                            val z = minOf(r.last + 1, end) - start
                            sp.setSpan(BackgroundColorSpan(0xFFFFEB3B.toInt()), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sp.setSpan(StyleSpan(Typeface.BOLD), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            hasHit = true
                        }
                    }
                    val tv = paragraphView(sp)
                    paraBox.addView(tv)
                    if (firstPara == null) {
                        firstPara = tv
                        firstParaText = seg
                    }
                    lastPara = tv
                    lastParaText = seg
                    if (hasHit && hitPara == null) {
                        hitPara = tv
                        hitParaText = seg
                    }
                }
                if (end >= text.length) break
                start = end + 1
            }
        }

        val target: TextView? = hitPara ?: (if (crossHere) lastPara else firstPara)
        val targetText = when {
            hitPara != null -> hitParaText
            crossHere -> lastParaText
            else -> firstParaText
        }
        if (target != null) {
            // يبدأ القارئ بذكر الصفحة والنتيجة ثم نص الفقرة المطلوبة
            target.contentDescription = "$label$info. $targetText"
            scroll.post { scroll.scrollTo(0, maxOf(0, target.top - dp(16))) }
            target.postDelayed({
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            }, 350)
        }
    }

    private fun paragraphView(sp: CharSequence): TextView = TextView(this).apply {
        text = sp
        textSize = 21f
        setLineSpacing(0f, 1.25f)
        setPadding(dp(4), dp(10), dp(4), dp(10))
    }

    private fun copyRef() {
        val b = book ?: return
        copyText("المرجع", b.reference(page))
        say("تم نسخ المرجع")
    }

    private fun copyPage() {
        val b = book ?: return
        copyText("نص الصفحة", b.texts[page] + "\n\n" + b.reference(page))
        say("تم نسخ نص الصفحة مع المرجع")
    }

    private fun askPage() {
        val b = book ?: return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val vol = EditText(this).apply {
            hint = "رقم الجزء (اختياري)"
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 20f
        }
        val num = EditText(this).apply {
            hint = "رقم الصفحة"
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 20f
        }
        box.addView(vol)
        box.addView(num)
        AlertDialog.Builder(this)
            .setTitle("الانتقال إلى صفحة")
            .setView(box)
            .setPositiveButton("انتقال") { _, _ ->
                val v = Arabic.digits(vol.text.toString())
                val n = Arabic.digits(num.text.toString())
                val at = if (n.isEmpty()) -1 else b.findPage(v, n)
                if (at >= 0) show(at) else say("لم أجد هذه الصفحة. تأكد من الجزء ورقم الصفحة.")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
