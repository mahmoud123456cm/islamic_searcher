package com.masadir.finder

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView

class MainActivity : BaseActivity() {
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var list: ListView
    private lateinit var retryBtn: Button
    private lateinit var copyBtn: Button
    private lateinit var adapter: LazyAdapter
    private var shown: List<CatalogEntry> = emptyList()
    private var lastError = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox()
        root.addView(heading("باحث المصادر"))

        input = field("اكتب اسم الكتاب أو اسم المؤلف")
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doSearch()
                true
            } else false
        }
        root.addView(input)
        root.addView(button("بحث عن الكتاب") { doSearch() })

        status = info("جارٍ تحميل قائمة الكتب…")
        root.addView(status)

        retryBtn = button("إعادة المحاولة") { load(true) }.also { it.visibility = View.GONE }
        copyBtn = button("نسخ تفاصيل الخطأ") {
            copyText("error", lastError)
            say("تم نسخ تفاصيل الخطأ")
        }.also { it.visibility = View.GONE }
        root.addView(retryBtn)
        root.addView(copyBtn)

        adapter = LazyAdapter(this)
        list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> shown.getOrNull(pos)?.let { open(it) } }
        root.addView(list, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(button("تحديث قائمة الكتب من الإنترنت") { load(true) })
        setRoot(root)
        load(false)
    }

    private fun open(e: CatalogEntry) {
        Prefs.addRecent(applicationContext, e)
        startActivity(
            Intent(this, BookActivity::class.java)
                .putExtra("id", e.id).putExtra("title", e.title).putExtra("author", e.author)
        )
    }

    private fun showList(items: List<CatalogEntry>) {
        shown = items
        adapter.set(items.size) { i ->
            val e = items[i]
            if (e.author.isNotEmpty()) "${e.title}\nالمؤلف: ${e.author}" else e.title
        }
    }

    private fun showRecents(announce: Boolean) {
        val r = Prefs.recents(applicationContext)
        showList(r)
        if (announce) {
            status.text = "قائمة الكتب جاهزة، فيها ${Catalog.entries.size} كتاب. " +
                if (r.isEmpty()) "اكتب اسم الكتاب أو المؤلف ثم اضغط بحث."
                else "الكتب التي فتحتها مؤخرًا ظاهرة في القائمة، أو اكتب اسمًا جديدًا للبحث."
        }
    }

    private fun doSearch() {
        val q = input.text.toString().trim()
        hideKeyboard()
        if (Catalog.entries.isEmpty()) {
            say("قائمة الكتب لم تُحمَّل بعد")
            return
        }
        if (q.isEmpty()) {
            showRecents(true)
            return
        }
        val res = Catalog.search(q)
        showList(res)
        status.text = when {
            res.isEmpty() -> "لم أجد كتابًا بهذا الاسم. جرّب كلمة أقصر، أو اسم المؤلف."
            res.size >= 100 -> "وجدت أكثر من 100 كتاب، هذه أول 100. اكتب كلمات أكثر لتضييق البحث."
            else -> "وجدت ${res.size} كتابًا. اضغط على الكتاب لفتحه."
        }
    }

    private fun load(force: Boolean) {
        retryBtn.visibility = View.GONE
        copyBtn.visibility = View.GONE
        if (!force && Catalog.entries.isNotEmpty()) {
            showRecents(true)
            return
        }
        status.text = "جارٍ تحميل قائمة الكتب…"
        Work.pool.execute {
            try {
                val cached = !force && CatalogStore.loadCache(applicationContext)
                if (cached) {
                    ui { showRecents(true) }
                    if (CatalogStore.ageDays(applicationContext) > 14) {
                        try {
                            CatalogStore.download(applicationContext) { }
                        } catch (ignored: Exception) {
                        }
                    }
                } else {
                    ui { status.text = "جارٍ تنزيل قائمة الكتب لأول مرة. يلزم اتصال بالإنترنت وقد تستغرق دقيقة." }
                    CatalogStore.download(applicationContext) { m -> ui { status.text = m } }
                    ui { showRecents(true) }
                }
            } catch (e: Throwable) {
                ui { showError(e) }
            }
        }
    }

    private fun showError(e: Throwable) {
        lastError = Net.technical(e)
        status.text = Net.friendly(e)
        retryBtn.visibility = View.VISIBLE
        copyBtn.visibility = View.VISIBLE
    }
}
