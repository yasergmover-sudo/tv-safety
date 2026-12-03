package com.yasser.tvdim

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

/** What the screen should show. Pure data so the UI can be rendered in tests. */
data class UiState(
    val dim: Float = 0f,          // 0..1 black overlay
    val off: Boolean = false,
    val cm: Int? = null,          // estimated distance
    val hasFace: Boolean = false,
    val label: String? = null,    // e.g. child / adult (child mode only)
    val closeness: Float = 0f,    // 0..1 for the distance bar
)

/** All views, built in code (RTL Arabic, dark). Video is passed in so tests can use a placeholder. */
class ScreenUi(private val ctx: Context, private val videoLayer: View) {
    companion object {
        const val BG = 0xFF0B1020.toInt(); const val CARD = 0xE6141B30.toInt(); const val STROKE = 0x33FFFFFF
        const val TEAL = 0xFF2DD4BF.toInt(); const val AMBER = 0xFFFBBF24.toInt(); const val RED = 0xFFF87171.toInt()
        const val TEXT = 0xFFF1F5F9.toInt(); const val MUTED = 0xFF94A3B8.toInt()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()
    private fun round(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = size; setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        layoutDirection = View.LAYOUT_DIRECTION_RTL; textDirection = View.TEXT_DIRECTION_RTL
    }

    val root = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); layoutDirection = View.LAYOUT_DIRECTION_RTL }
    private val dimView = View(ctx).apply { setBackgroundColor(Color.BLACK); alpha = 0f }

    // ---- off screen
    private val offTitle = tv("الشاشة اتقفلت", 44f, TEXT, true).apply { gravity = Gravity.CENTER }
    private val offSub = tv("ابعد عن الشاشة وهترجع تشتغل", 26f, 0xFFCBD5E1.toInt()).apply { gravity = Gravity.CENTER }
    private val offDist = tv("", 20f, MUTED).apply { gravity = Gravity.CENTER }
    private val offIcon = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_power); setPadding(dp(34), dp(34), dp(34), dp(34))
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x22F87171); setStroke(dp(2), 0x66F87171) }
    }
    private val offView = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE; alpha = 0f
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF0B1020.toInt(), 0xFF05070F.toInt()))
        addView(offIcon, LinearLayout.LayoutParams(dp(140), dp(140)).apply { bottomMargin = dp(26) })
        addView(offTitle); addView(offSub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
        addView(offDist, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })
    }

    // ---- status chip (bottom)
    private val dot = View(ctx).apply { background = round(TEAL, 8) }
    private val statusText = tv("المسافة آمنة", 26f, TEXT, true)
    private val detailText = tv("", 18f, 0xFFCBD5E1.toInt())
    private val barTrack = FrameLayout(ctx).apply { background = round(0x26FFFFFF, 7) }
    private val barFill = View(ctx).apply { background = round(TEAL, 7) }
    private val statusCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; background = round(CARD, 22, STROKE)
        setPadding(dp(26), dp(18), dp(26), dp(20)); elevation = dp(8).toFloat()
        val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        row.addView(dot, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(12) })
        row.addView(statusText)
        addView(row)
        addView(detailText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        barTrack.addView(barFill, FrameLayout.LayoutParams(0, -1))
        addView(barTrack, LinearLayout.LayoutParams(-1, dp(14)).apply { topMargin = dp(16) })
    }

    // ---- top bar: title + mode switch + settings button
    private val btnChild = tv("للأطفال فقط", 20f, TEXT, true).apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(12), dp(24), dp(12)) }
    private val btnAll = tv("للجميع", 20f, TEXT, true).apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(12), dp(24), dp(12)) }
    private val gear = tv("إعدادات", 18f, TEXT, true).apply {
        gravity = Gravity.CENTER; background = round(0x26FFFFFF, 24); setPadding(dp(20), dp(10), dp(20), dp(10))
    }
    private val topBar = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(CARD, 36, STROKE); setPadding(dp(22), dp(10), dp(12), dp(10)); elevation = dp(8).toFloat()
        val logo = ImageView(ctx).apply { setImageResource(R.drawable.ic_launcher_foreground); setBackgroundColor(0xFF0B1020.toInt().let { 0 }) }
        addView(logo, LinearLayout.LayoutParams(dp(44), dp(44))); addView(tv("  Smart TV Safety", 22f, TEXT, true))
        addView(View(ctx), LinearLayout.LayoutParams(dp(22), 1))
        val seg = LinearLayout(ctx).apply { background = round(0x22FFFFFF, 30); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        seg.addView(btnChild); seg.addView(btnAll); addView(seg)
        addView(View(ctx), LinearLayout.LayoutParams(dp(12), 1))
        addView(gear, LinearLayout.LayoutParams(-2, dp(52)))
    }

    // ---- settings panel
    val seek = SeekBar(ctx).apply { max = 100 }
    private val btnDemo = pill("فيديو تجريبي")
    private val btnPick = pill("اختار فيديو من التابلت")
    private val btnHide = pill("إخفاء الأزرار")
    private val btnCheck = pill("دوّر على تحديث")
    private val checkStatus = tv("", 16f, MUTED)
    private fun pill(t: String) = tv(t, 18f, TEXT, true).apply { gravity = Gravity.CENTER; background = round(0x26FFFFFF, 24, STROKE); setPadding(dp(22), dp(13), dp(22), dp(13)) }
    private val panel = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; background = round(CARD, 24, STROKE); setPadding(dp(26), dp(20), dp(26), dp(22)); visibility = View.GONE
        addView(tv("الحساسية", 20f, TEXT, true))
        addView(seek, LinearLayout.LayoutParams(dp(440), dp(44)))
        addView(tv("يمين = يتقفل من بعيد أكتر", 16f, MUTED))
        val r = LinearLayout(ctx).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        r.addView(btnDemo); r.addView(View(ctx), LinearLayout.LayoutParams(dp(10), 1)); r.addView(btnPick)
        addView(r, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })
        addView(btnHide, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
        val r2 = LinearLayout(ctx).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; gravity = Gravity.CENTER_VERTICAL }
        r2.addView(btnCheck); r2.addView(checkStatus, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        addView(r2, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
    }

    // ---- update card (centre)
    private val updTitle = tv("", 26f, TEXT, true)
    private val updNotes = tv("", 18f, 0xFFCBD5E1.toInt())
    private val updStatus = tv("", 17f, AMBER)
    private val updBtnInstall = pill("نزّل وثبّت").apply { background = round(TEAL, 24); setTextColor(0xFF06201C.toInt()) }
    private val updBtnLater = pill("بعدين")
    private val updateCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; background = round(0xF2141B30.toInt(), 28, STROKE); visibility = View.GONE
        setPadding(dp(32), dp(26), dp(32), dp(26)); elevation = dp(12).toFloat()
        addView(updTitle)
        addView(updNotes, LinearLayout.LayoutParams(dp(480), -2).apply { topMargin = dp(10) })
        addView(updStatus, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
        val r = LinearLayout(ctx).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        r.addView(updBtnInstall); r.addView(View(ctx), LinearLayout.LayoutParams(dp(12), 1)); r.addView(updBtnLater)
        addView(r, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18) })
    }

    private val notice = tv("", 18f, TEXT).apply {
        background = round(0xCC7F1D1D.toInt(), 16); setPadding(dp(14), dp(8), dp(14), dp(8)); visibility = View.GONE
    }

    init {
        root.addView(videoLayer, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        root.addView(dimView, FrameLayout.LayoutParams(-1, -1))
        root.addView(offView, FrameLayout.LayoutParams(-1, -1))
        root.addView(statusCard, FrameLayout.LayoutParams(dp(560), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(32) })
        root.addView(topBar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(20) })
        root.addView(panel, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(104) })
        root.addView(updateCard, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(notice, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = dp(104); marginStart = dp(20) })
    }

    // ---- API
    fun onModeSelected(cb: (Mode) -> Unit) { btnChild.setOnClickListener { cb(Mode.CHILD_ONLY) }; btnAll.setOnClickListener { cb(Mode.ALL) } }
    fun onDemo(cb: () -> Unit) = btnDemo.setOnClickListener { cb() }
    fun onPick(cb: () -> Unit) = btnPick.setOnClickListener { cb() }
    fun onTapBackground(cb: () -> Unit) { root.setOnClickListener { cb() } }
    fun onSettingsToggle() { panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
    fun onCheck(cb: () -> Unit) = btnCheck.setOnClickListener { cb() }
    fun setCheckStatus(t: String) { checkStatus.text = t }
    fun showUpdate(version: String, notes: String, status: String = "", canInstall: Boolean = true) {
        updTitle.text = "في تحديث جديد: $version"; updNotes.text = notes; updStatus.text = status
        updBtnInstall.visibility = if (canInstall) View.VISIBLE else View.GONE
        updateCard.visibility = View.VISIBLE
    }
    fun setUpdateStatus(t: String, canInstall: Boolean) { updStatus.text = t; updBtnInstall.visibility = if (canInstall) View.VISIBLE else View.GONE }
    fun hideUpdate() { updateCard.visibility = View.GONE }
    fun updateShown() = updateCard.visibility == View.VISIBLE
    fun onUpdateInstall(cb: () -> Unit) = updBtnInstall.setOnClickListener { cb() }
    fun onUpdateLater(cb: () -> Unit) = updBtnLater.setOnClickListener { cb() }
    fun onGear(cb: () -> Unit) = gear.setOnClickListener { cb() }
    fun onHide(cb: () -> Unit) = btnHide.setOnClickListener { cb() }
    fun showControls(show: Boolean) {
        topBar.animate().alpha(if (show) 1f else 0f).setDuration(250).withEndAction { topBar.visibility = if (show) View.VISIBLE else View.GONE }.also { if (show) topBar.visibility = View.VISIBLE }.start()
        if (!show) panel.visibility = View.GONE
    }
    fun controlsVisible() = topBar.visibility == View.VISIBLE
    fun showNotice(t: String?) { notice.text = t ?: ""; notice.visibility = if (t == null) View.GONE else View.VISIBLE }

    fun setMode(m: Mode) {
        val on = round(TEAL, 26); val offBg = round(0x00000000, 26)
        fun style(b: TextView, sel: Boolean) { b.background = if (sel) on else offBg; b.setTextColor(if (sel) 0xFF06201C.toInt() else TEXT) }
        style(btnChild, m == Mode.CHILD_ONLY); style(btnAll, m == Mode.ALL)
    }

    private var shownDim = 0f
    fun render(s: UiState, animate: Boolean = true) {
        val d = if (s.off) 0f else s.dim
        if (animate) dimView.animate().alpha(d).setDuration(260).start() else dimView.alpha = d
        if (s.off) { offView.visibility = View.VISIBLE; if (animate) offView.animate().alpha(1f).setDuration(380).start() else offView.alpha = 1f }
        else if (offView.visibility == View.VISIBLE) {
            if (animate) offView.animate().alpha(0f).setDuration(300).withEndAction { offView.visibility = View.GONE }.start() else { offView.alpha = 0f; offView.visibility = View.GONE }
        }
        val (txt, col) = when {
            s.off -> "قريب جدًا" to RED
            s.dim > 0.05f -> "ابعد شوية عن الشاشة" to AMBER
            else -> "المسافة آمنة" to TEAL
        }
        statusCard.visibility = if (s.off) View.GONE else View.VISIBLE
        offDist.text = if (s.off && s.cm != null) "≈ ${s.cm} سم" else ""
        statusText.text = txt; (dot.background as GradientDrawable).setColor(col); (barFill.background as GradientDrawable).setColor(col)
        val parts = ArrayList<String>()
        if (!s.hasFace) parts.add("مفيش وجه ظاهر") else {
            s.cm?.let { parts.add("≈ $it سم") }
            parts.add("تعتيم ${(d * 100).toInt().let { if (s.off) 100 else it }} بالمية")
            s.label?.let { parts.add(it) }
        }
        detailText.text = parts.joinToString("   |   ")
        barTrack.post { applyBar(s.closeness) }
        applyBar(s.closeness)
        shownDim = d
    }
    private fun applyBar(c: Float) {
        val w = ((dp(560) - dp(52)) * c.coerceIn(0f, 1f)).toInt()
        barFill.layoutParams = (barFill.layoutParams as FrameLayout.LayoutParams).apply { width = w }
        barFill.requestLayout()
    }
}
