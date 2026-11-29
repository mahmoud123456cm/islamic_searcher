package com.masadir.finder

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object Work {
    val pool: ExecutorService = Executors.newFixedThreadPool(2)
}

abstract class BaseActivity : Activity() {
    protected fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    protected fun setRoot(v: View) {
        v.layoutDirection = View.LAYOUT_DIRECTION_RTL
        setContentView(v)
    }

    protected fun ui(block: () -> Unit) {
        runOnUiThread { if (!isFinishing && !isDestroyed) block() }
    }

    protected fun vbox(pad: Int = 12): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    protected fun heading(text: String, size: Float = 24f): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(8))
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    /** نص حالة؛ إذا كان live فسيقرؤه قارئ الشاشة تلقائيًا عند تغيّره. */
    protected fun info(text: String = "", live: Boolean = true): TextView = TextView(this).apply {
        this.text = text
        textSize = 18f
        setPadding(0, dp(6), 0, dp(6))
        if (live) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    protected fun button(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 18f
        minHeight = dp(56)
        setOnClickListener { onClick() }
    }

    protected fun field(hint: String): EditText = EditText(this).apply {
        this.hint = hint
        textSize = 20f
        minHeight = dp(56)
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_SEARCH
    }

    protected fun row(vararg btns: Button): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (b in btns) {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            addView(b, lp)
        }
    }

    protected fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    protected fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    protected fun say(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}

/** محوّل قائمة نصية يحسب نص كل صف عند الطلب (مفيد لمقتطفات النتائج). */
class LazyAdapter(private val ctx: Context) : BaseAdapter() {
    var size: Int = 0
    var provider: (Int) -> CharSequence = { "" }

    fun set(count: Int, p: (Int) -> CharSequence) {
        size = count
        provider = p
        notifyDataSetChanged()
    }

    override fun getCount(): Int = size
    override fun getItem(position: Int): Any = position
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val d = ctx.resources.displayMetrics.density
        val tv = (convertView as? TextView) ?: TextView(ctx).apply {
            textSize = 18f
            setPadding((12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt())
            minHeight = (56 * d).toInt()
        }
        tv.text = provider(position)
        return tv
    }
}
