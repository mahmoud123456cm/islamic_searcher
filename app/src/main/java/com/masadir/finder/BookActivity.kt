package com.masadir.finder

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

class BookActivity : BaseActivity() {
    private var book: Book? = null
    private var bookId = 0
    private var title = ""
    private var author = ""

    private lateinit var status: TextView
    private lateinit var controls: LinearLayout
    private lateinit var input: EditText
    private lateinit var wordsBox: CheckBox
    private lateinit var resumeBtn: Button
    private lateinit var retryBtn: Button
    private lateinit var copyBtn: Button
    private lateinit var list: ListView
    private lateinit var adapter: LazyAdapter

    private var result: SearchResult? = null
    private var lastQuery = ""
    private var lastError = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bookId = intent.getIntExtra("id", 0)
        title = intent.getStringExtra("title") ?: ""
        author = intent.getStringExtra("author") ?: ""

        val root = vbox()
        root.addView(heading(title, 22f))
        if (author.isNotEmpty()) root.addView(info("المؤلف: $author", live = false))

        status = info("")
        root.addView(status)

        retryBtn = button("إعادة المحاولة") { load() }.also { it.visibility = View.GONE }
        copyBtn = button("نسخ تفاصيل الخطأ") {
            copyText("error", lastError)
            say("تم نسخ تفاصيل الخطأ")
        }.also { it.visibility = View.GONE }
        root.addView(retryBtn)
        root.addView(copyBtn)

        controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        input = field("ما الذي تبحث عنه داخل الكتاب؟ كلمة أو عبارة")
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doSearch()
                true
            } else false
        }
        wordsBox = CheckBox(this).apply {
            text = "البحث بكلمات متفرقة بدل العبارة كما كتبتها"
            textSize = 18f
            minHeight = dp(48)
        }
        controls.addView(input)
        controls.addView(wordsBox)
        controls.addView(button("بحث داخل الكتاب") { doSearch() })
        resumeBtn = button("متابعة القراءة") { }.also { it.visibility = View.GONE }
        controls.addView(row(button("تصفح الكتاب من أوله") { openPage(0, null) }, resumeBtn))
        root.addView(controls)

        adapter = LazyAdapter(this)
        list = ListView(this)
        list.adapter = adapter
        list.visibility = View.GONE
        list.setOnItemClickListener { _, _, pos, _ -> openHit(pos) }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setRoot(root)
        load()
    }

    override fun onResume() {
        super.onResume()
        refreshResume()
    }

    private fun refreshResume() {
        val b = book ?: return
        val p = Prefs.lastPage(applicationContext, bookId)
        if (p in 0 until b.size) {
            resumeBtn.text = "متابعة من ${b.label(p)}"
            resumeBtn.setOnClickListener { openPage(p, null) }
            resumeBtn.visibility = View.VISIBLE
        } else {
            resumeBtn.visibility = View.GONE
        }
    }

    private fun load() {
        retryBtn.visibility = View.GONE
        copyBtn.visibility = View.GONE
        controls.visibility = View.GONE
        status.text = "جارٍ تجهيز الكتاب. التنزيل أول مرة قد يستغرق دقيقة، وبعدها يعمل الكتاب بدون إنترنت."
        Work.pool.execute {
            try {
                val b = BookStore.load(applicationContext, bookId, title, author) { m -> ui { status.text = m } }
                ui { onLoaded(b) }
            } catch (e: Throwable) {
                ui { showError(e) }
            }
        }
    }

    private fun onLoaded(b: Book) {
        book = b
        controls.visibility = View.VISIBLE
        status.text = "الكتاب جاهز، فيه ${b.size} صفحة. اكتب ما تريد البحث عنه ثم اضغط بحث داخل الكتاب."
        refreshResume()
        input.requestFocus()
    }

    private fun showError(e: Throwable) {
        lastError = Net.technical(e)
        status.text = Net.friendly(e)
        retryBtn.visibility = View.VISIBLE
        copyBtn.visibility = View.VISIBLE
    }

    private fun doSearch() {
        val b = book ?: return
        val q = input.text.toString().trim()
        if (q.isEmpty()) {
            say("اكتب كلمة أو عبارة أولًا")
            return
        }
        hideKeyboard()
        status.text = "جارٍ البحث…"
        val wantWords = wordsBox.isChecked
        Work.pool.execute {
            try {
                val res = Searcher.search(b, q, wantWords)
                ui { showResults(b, q, res) }
            } catch (e: Throwable) {
                ui { showError(e) }
            }
        }
    }

    private fun showResults(b: Book, q: String, res: SearchResult) {
        result = res
        lastQuery = q
        val n = res.pages.size
        if (n == 0) {
            adapter.set(0) { "" }
            list.visibility = View.GONE
            status.text = "لم أجد نتائج لـ «$q». جرّب كلمات أقل، أو فعّل البحث بكلمات متفرقة."
            return
        }
        val sb = StringBuilder()
        sb.append("وجدت ").append(n).append(" نتيجة")
        if (res.capped) sb.append(" (أول ${Searcher.MAX_HITS} فقط، حدّد البحث أكثر)")
        sb.append(". ")
        if (res.fellBack) sb.append("لم أجد العبارة كاملة، فبحثت بالكلمات المتفرقة. ")
        sb.append("اضغط على أي نتيجة لفتح الصفحة.")
        status.text = sb.toString()
        list.visibility = View.VISIBLE
        adapter.set(n) { i ->
            val snip = Searcher.snippet(b, res.pages[i], q, res.allWords, res.cross[i])
            "النتيجة ${i + 1} من $n. ${b.label(res.pages[i])}.\n$snip"
        }
        list.setSelection(0)
    }

    private fun openHit(pos: Int) {
        val res = result ?: return
        openPage(res.pages[pos], res)
    }

    private fun openPage(page: Int, res: SearchResult?) {
        val i = Intent(this, PageActivity::class.java)
            .putExtra("id", bookId).putExtra("title", title).putExtra("author", author)
            .putExtra("page", page)
        if (res != null) {
            i.putExtra("hits", res.pages).putExtra("cross", res.cross)
                .putExtra("q", lastQuery).putExtra("all", res.allWords)
        }
        startActivity(i)
    }
}
