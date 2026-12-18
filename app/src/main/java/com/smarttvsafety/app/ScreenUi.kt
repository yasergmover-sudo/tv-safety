package com.smarttvsafety.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** Shared breakpoint policy; kept pure so the design threshold is unit-testable. */
internal object ScreenLayoutPolicy {
    fun isLargeLandscape(widthPixels: Int, heightPixels: Int, density: Float): Boolean {
        if (!density.isFinite() || density <= 0f) return false
        val widthDp = widthPixels / density
        return widthPixels > heightPixels && widthDp > 900f
    }
}

/** What the screen should show. Pure data so the UI can be rendered in tests. */
data class UiState(
    val dim: Float = 0f,          // 0..1 black overlay
    val off: Boolean = false,
    val cm: Int? = null,          // estimated distance
    val hasFace: Boolean = false,
    val label: String? = null,    // e.g. child / adult (child mode only)
    val closeness: Float = 0f,    // 0..1 for the distance gauge
    val lowLight: Boolean = false, // the camera cannot see well: protection may not be working
    val danger: Boolean = false,    // show the new danger screen instead of the legacy off screen
)

/** 270 degree ring gauge with the distance in the middle. */
class GaugeView(ctx: Context) : View(ctx) {
    var progress = 0f; var color = 0xFF5EEAD4.toInt(); var big = "--"; var small = ""
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0x26FFFFFF }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val t1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF8FAFC.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val t2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB6C2D4.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val sw = w * 0.1f
        track.strokeWidth = sw; arc.strokeWidth = sw; arc.color = color
        val r = RectF(sw / 2, sw / 2, w - sw / 2, w - sw / 2)
        c.drawArc(r, 135f, 270f, false, track)
        if (progress > 0.01f) c.drawArc(r, 135f, 270f * progress.coerceIn(0f, 1f), false, arc)
        t1.textSize = w * 0.34f; t2.textSize = w * 0.16f
        c.drawText(big, w / 2, w * 0.54f, t1)
        c.drawText(small, w / 2, w * 0.54f + w * 0.17f, t2)
    }
}

/**
 * The danger sign: a solid warning triangle with a black exclamation mark inside, drawn from paths at
 * runtime so it stays crisp at any size. Filled, not an outline, so it still reads as a warning sign
 * from across a room; the glow behind it is a separate animated view.
 */
class WarningTriangleView(ctx: Context) : View(ctx) {
    private val red = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ScreenUi.DANGER_RED
        style = Paint.Style.FILL_AND_STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        // The stroke is the same colour as the fill: it only rounds the three corners.
        strokeWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22f, ctx.resources.displayMetrics)
    }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val pad = red.strokeWidth / 2f
        val left = pad + w * 0.015f
        val right = w - pad - w * 0.015f
        val top = pad + h * 0.02f
        val bottom = h - pad - h * 0.02f
        val cx = w / 2f
        val triangle = Path().apply {
            moveTo(cx, top)
            lineTo(right, bottom)
            lineTo(left, bottom)
            close()
        }
        canvas.drawPath(triangle, red)
        // A thick bar and a dot: the largest mark that still sits inside the narrow part of the triangle.
        val barHalf = w * 0.052f
        val barTop = top + (bottom - top) * 0.30f
        val barBottom = top + (bottom - top) * 0.62f
        canvas.drawRoundRect(RectF(cx - barHalf, barTop, cx + barHalf, barBottom), barHalf, barHalf, mark)
        canvas.drawCircle(cx, barBottom + (bottom - top) * 0.115f, barHalf * 1.02f, mark)
    }
}

/**
 * The quiet way out of the danger screen: a thin border that fills from the leading edge while he keeps
 * his finger down, so the hold visibly registers. Drawn, not animated, so it renders exactly as it looks.
 */
class HoldFillView(ctx: Context) : View(ctx) {
    var progress = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }

    /** Drawn brighter while the remote's focus is on the control, so it is visibly reachable. */
    var focused = false
        set(value) { field = value; invalidate() }

    private val stroke = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1.5f, ctx.resources.displayMetrics)
    private val radius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22f, ctx.resources.displayMetrics)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = stroke; color = 0x80FFFFFF.toInt()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = 0x66FFFFFF.toInt()
    }
    private val box = RectF()
    private val filled = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val half = stroke / 2f
        val r = h / 2f
        box.set(half, half, w - half, h - half)
        if (progress > 0.001f) {
            // Arabic reads right to left, so the fill grows from the right edge, the way the word starts.
            val full = w - 2f * half
            filled.set(w - half - full * progress, half, w - half, h - half)
            canvas.drawRoundRect(filled, r, r, fill)
        }
        // Focus from the remote, and the hold itself, both brighten the edge: the control answers.
        // Even before any press the pill keeps a visible outline, so it reads as something to hold.
        border.color = when {
            progress > 0.001f -> 0xFFFFFFFF.toInt()
            focused -> 0xFFFFFFFF.toInt()
            else -> 0xB3FFFFFF.toInt()
        }
        border.strokeWidth = if (focused) stroke * 1.6f else stroke
        box.set(border.strokeWidth / 2f, border.strokeWidth / 2f, w - border.strokeWidth / 2f, h - border.strokeWidth / 2f)
        canvas.drawRoundRect(box, r, r, border)
    }
}

enum class CheckStatus(val label: String) {
    IDLE(""),
    CHECKING("بيدوّر على تحديث…"),
    CURRENT("مفيش تحديث جديد"),
    FOUND("فيه تحديث جديد"),
    FAILED("مقدرناش نفحص. جرّب تاني"),
    INCOMPATIBLE("التحديث مش متوافق مع النسخة دي"),
}


/** All views, built in code (RTL Arabic, dark). Video is passed in so tests can use a placeholder. */
class ScreenUi(private val ctx: Context, private val videoLayer: View) {
    companion object {
        const val BG = 0xFF070B14.toInt(); const val CARD = 0xCC0E1626.toInt(); const val STROKE = 0x26FFFFFF
        const val TEAL = 0xFF5EEAD4.toInt(); const val AMBER = 0xFFFFB020.toInt(); const val RED = 0xFFFF6B6B.toInt()
        /** The warning sign's own red: deeper than the status text, so it reads as a sign and not a label. */
        const val DANGER_RED = 0xFFFF3B30.toInt()
        const val TEXT = 0xFFF8FAFC.toInt(); const val MUTED = 0xFFB6C2D4.toInt()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    /** Never wider than the screen: on a phone the tablet widths would run off the edge. */
    private fun capped(preferredDp: Int, marginDp: Int = 68): Int =
        minOf(dp(preferredDp), ctx.resources.displayMetrics.widthPixels - dp(marginDp))

    private val widthDp = ctx.resources.displayMetrics.widthPixels / ctx.resources.displayMetrics.density
    private val heightDp = ctx.resources.displayMetrics.heightPixels / ctx.resources.displayMetrics.density

    /** A phone is narrow, so rows of buttons stack instead of running off the screen. */
    private val narrow = widthDp < 600f

    /**
     * Large landscape tablets and TV displays are usually viewed farther away. Give their settings
     * panel more room and slightly larger type without changing the phone or compact-tablet layout.
     */
    private val largeLandscape = ScreenLayoutPolicy.isLargeLandscape(
        ctx.resources.displayMetrics.widthPixels,
        ctx.resources.displayMetrics.heightPixels,
        ctx.resources.displayMetrics.density,
    )

    /** A phone held sideways is short: the dock has to leave most of the height to the video. */
    private val short = ctx.resources.displayMetrics.heightPixels / ctx.resources.displayMetrics.density < 520f
    private fun round(color: Int, r: Int, stroke: Int = 0, sw: Int = 1) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(sw), stroke)
    }
    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = if (largeLandscape && size < 24f) size * 1.06f else size; setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        layoutDirection = View.LAYOUT_DIRECTION_RTL; textDirection = View.TEXT_DIRECTION_RTL
    }
    private fun scrim(top: Boolean) = View(ctx).apply {
        background = GradientDrawable(if (top) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xCC000000.toInt(), 0x00000000))
    }

    val root = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); layoutDirection = View.LAYOUT_DIRECTION_RTL }
    private val chrome = PlaybackChrome()
    private val topScrim = scrim(true)
    private val bottomScrim = scrim(false)
    private val dimView = View(ctx).apply { setBackgroundColor(Color.BLACK); alpha = 0f }

    // ---- legacy off screen and the new vector danger screen
    private val offTitle = tv("الشاشة اتقفلت", 48f, TEXT, true).apply { gravity = Gravity.CENTER }
    private val offSub = tv("ابعد عن الشاشة وهترجع تشتغل", 28f, MUTED).apply { gravity = Gravity.CENTER }
    private val offDist = tv("", 22f, MUTED).apply { gravity = Gravity.CENTER }
    /** The sign carries the whole message: a red triangle and nothing written on the screen. */
    private val dangerTriangle = WarningTriangleView(ctx)
    /** One plain line under the triangle: the sign shows the danger, this names it. */
    private val dangerSub = tv("قربت جداً من الشاشة", if (short) 18f else 24f, MUTED).apply { gravity = Gravity.CENTER; tag = "danger-sub" }
    private val offGlow = View(ctx).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x00000000)).apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dp(300).toFloat(); colors = intArrayOf(0x66FF3B3B, 0x00000000); setGradientCenter(0.5f, 0.5f)
        }
    }
    private val offIcon = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_power); setPadding(dp(38), dp(38), dp(38), dp(38))
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x26FF6B6B); setStroke(dp(4), 0xFFFF6B6B.toInt()) }
    }
    private val offContent = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        addView(offIcon, LinearLayout.LayoutParams(dp(170), dp(170)).apply { bottomMargin = dp(30) })
        addView(offTitle); addView(offSub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        addView(offDist, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(16) })
    }
    private val dangerContent = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        visibility = View.GONE
        // On a short phone the triangle leaves room for its line and the hold pill below it.
        addView(dangerTriangle, LinearLayout.LayoutParams(dp(if (short) 200 else 560), dp(if (short) 176 else 494)))
        addView(dangerSub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(if (short) 10 else 18) })
    }
    // ---- the way out of the danger screen: press and hold, never a tap
    private val holdFill = HoldFillView(ctx)
    private val holdLabel = tv("اضغط واستمر ثانيتين", if (short) 16f else 19f, TEXT, true).apply {
        gravity = Gravity.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val holdToLeave = HoldToLeave()
    private var dangerExitCb: (() -> Unit)? = null
    private var exitTicker: Runnable? = null
    private val dangerExit = FrameLayout(ctx).apply {
        tag = "danger-exit"
        visibility = View.GONE
        addView(holdFill, FrameLayout.LayoutParams(-1, -1))
        addView(holdLabel, FrameLayout.LayoutParams(-1, -1))
        isClickable = true; isFocusable = true; isFocusableInTouchMode = true; isHapticFeedbackEnabled = false
        contentDescription = "إعدادات: اضغط واستمر ثانيتين عشان تفتح إعدادات التطبيق"
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dangerExitDown(SystemClock.uptimeMillis()); startExitTicker() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dangerExitUp(); stopExitTicker() }
            }
            true
        }
        // A television has no touchscreen: holding the remote's centre/OK key does the same thing.
        setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                    dangerExitKey(event, SystemClock.uptimeMillis())
                else -> false
            }
        }
        setOnFocusChangeListener { _, focused ->
            holdFill.focused = focused
            holdLabel.setTextColor(if (focused) TEXT else MUTED)
        }
    }

    private val offView = FrameLayout(ctx).apply {
        visibility = View.GONE; alpha = 0f; background = ColorDrawableCompat(BG)
        addView(offGlow, FrameLayout.LayoutParams(dp(900), dp(900), Gravity.CENTER))
        addView(offContent, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        // On a short phone the triangle sits in the space above the hold pill instead of the whole
        // screen's centre, so its line can never land on the pill.
        addView(dangerContent, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = if (short) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
            bottomMargin = if (short) dp(74) else 0
        })
        addView(dangerExit, FrameLayout.LayoutParams(dp(if (short) 176 else 220), dp(if (short) 46 else 56), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(if (short) 16 else 30) })
    }

    private fun startExitTicker() {
        stopExitTicker()
        val tick = object : Runnable {
            override fun run() {
                if (dangerExitTick(SystemClock.uptimeMillis())) { exitTicker = null; return }
                dangerExit.postDelayed(this, 16L)
            }
        }
        exitTicker = tick
        dangerExit.post(tick)
    }

    private fun stopExitTicker() {
        exitTicker?.let { dangerExit.removeCallbacks(it) }
        exitTicker = null
    }

    /** Finger down on the control: the fill starts growing. */
    fun dangerExitDown(nowMs: Long) {
        holdToLeave.press(nowMs)
        holdFill.progress = holdToLeave.progress(nowMs)
    }

    /** One frame of the hold. True on the frame it completes; the callback then fires once. */
    fun dangerExitTick(nowMs: Long): Boolean {
        holdFill.progress = holdToLeave.progress(nowMs)
        if (!holdToLeave.tick(nowMs)) return false
        holdToLeave.release()
        holdFill.progress = 0f
        dangerExitCb?.invoke()
        return true
    }

    /** Finger lifted. Before two seconds that is just a tap: nothing happens. */
    fun dangerExitUp() {
        holdToLeave.release()
        holdFill.progress = 0f
    }

    /**
     * The remote's centre/OK key, held. Auto-repeat frames are ignored so the hold is measured from the
     * first press, and lifting the key early cancels it exactly like lifting a finger.
     */
    fun dangerExitKey(event: KeyEvent, nowMs: Long): Boolean {
        when {
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 -> { dangerExitDown(nowMs); startExitTicker() }
            event.action == KeyEvent.ACTION_UP -> { dangerExitUp(); stopExitTicker() }
        }
        return true
    }

    fun dangerExitFocused() = dangerExit.hasFocus()

    /** Lets a render show the pill with the remote's focus on it. */
    fun setDangerExitFocusedForRender(on: Boolean) {
        holdFill.focused = on
        holdLabel.setTextColor(if (on) TEXT else MUTED)
    }

    fun onDangerExit(cb: () -> Unit) { dangerExitCb = cb }

    fun dangerExitShown() = dangerExit.visibility == View.VISIBLE

    /** Lets a render show the fill part way through the hold. */
    fun setDangerExitProgressForRender(p: Float) { holdFill.progress = p }
    private var dangerPulse: ValueAnimator? = null
    private var showingDangerScreen = false

    // ---- status dock (bottom): gauge + status. The mode switch lives in the header menu now, so the
    // message gets the width the old tab strip used to take.
    private val gauge = GaugeView(ctx)
    private val statusText = tv("المسافة آمنة", if (short) 30f else 36f, TEXT, true)
    private val detailText = tv("", if (short) 18f else 21f, MUTED)
    private val statusCard = LinearLayout(ctx).apply {
        // Wide screen: gauge beside the message. Phone: the message gets the full width above the gauge,
        // otherwise the Arabic wraps letter by letter in a narrow column.
        orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(CARD, 40, STROKE, 2)
        setPadding(dp(if (short) 16 else 24), dp(if (short) 14 else 20), dp(if (short) 16 else 24), dp(if (short) 14 else 20))
        elevation = dp(10).toFloat()
        val side = dp(if (short) 104 else if (narrow) 132 else 150)
        val gp = LinearLayout.LayoutParams(side, side)
        if (narrow) { gp.gravity = Gravity.CENTER_HORIZONTAL; gp.bottomMargin = dp(10) } else { gp.marginEnd = dp(30) }
        addView(gauge, gp)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        statusText.gravity = if (narrow) Gravity.CENTER_HORIZONTAL else Gravity.START
        detailText.gravity = if (narrow) Gravity.CENTER_HORIZONTAL else Gravity.START
        col.addView(statusText, LinearLayout.LayoutParams(-1, -2))
        col.addView(detailText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        if (narrow) addView(col, LinearLayout.LayoutParams(-1, -2))
        else addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    }

    // ---- dock: the safe-distance bar, folded away behind a small arrow
    private val chevron = tv("\u25BE", 26f, TEXT).apply {
        gravity = Gravity.CENTER
        background = round(0xD90E1626.toInt(), 20, 0x8CFFFFFF.toInt(), 2); setPadding(dp(28), dp(6), dp(28), dp(6))
    }
    private val dock = FrameLayout(ctx).apply {
        val arrowSize = dp(48)
        val overlap = arrowSize / 2
        addView(statusCard, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            topMargin = overlap
        })
        addView(chevron, FrameLayout.LayoutParams(arrowSize, arrowSize, Gravity.TOP or Gravity.START).apply {
            // Sits inside the card, 8dp from its edge, never dangling over the gauge.
            marginStart = dp(8)
            topMargin = overlap + dp(8)
        })
        chevron.translationZ = dp(12).toFloat()
        chevron.setPadding(0, 0, 0, 0)
    }

    // ---- header: brand (right) + one small arrow button (left) that opens settings and the mode.
    // The old full-width strip of three tabs is gone; on a phone it ate the whole top of the screen.
    private fun menuRow(t: String) = tv(t, if (short) 20f else 22f, TEXT, true).apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setPadding(dp(22), dp(if (short) 10 else 15), dp(22), dp(if (short) 10 else 15))
    }
    private val menuSettings = menuRow("إعدادات")
    private val btnAll = menuRow("للجميع")
    private val btnChild = menuRow("للأطفال فقط")
    private val menuBtn = tv("\u2630", 24f, TEXT, true).apply {
        gravity = Gravity.CENTER
        // Solid on purpose: the one door to settings must stay readable over a bright video frame.
        background = round(0xCC0E1626.toInt(), 22, 0x66FFFFFF, 2)
        setPadding(dp(18), dp(8), dp(18), dp(8))
        minimumWidth = dp(48); minimumHeight = dp(48)
        contentDescription = "الإعدادات والوضع"
        tag = "menu-button"
    }
    private val menuCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(0xF20E1626.toInt(), 26, STROKE, 2); setPadding(dp(8), dp(8), dp(8), dp(8))
        visibility = View.GONE; elevation = dp(12).toFloat()
        addView(menuSettings, LinearLayout.LayoutParams(-1, -2))
        addView(btnAll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        addView(btnChild, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
    }
    private val topBar = FrameLayout(ctx).apply {
        val brand = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; tag = "brand" }
        val logo = ImageView(ctx).apply { setImageResource(R.drawable.ic_launcher_foreground) }
        brand.addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
        brand.addView(tv("  Smart TV", 24f, TEXT, true).apply { setShadowLayer(8f, 0f, 2f, Color.BLACK) })
        addView(brand, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        addView(menuBtn, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
    }

    // ---- settings panel
    /** 15 cm to 60 cm, one centimetre a stop. The same setting as the field beside it. */
    val seek = SeekBar(ctx).apply { max = (ProximityController.DIST_MAX - ProximityController.DIST_MIN).toInt() }

    /** The same setting as the slider, typed as whole centimetres. */
    val distanceField = EditText(ctx).apply {
        setText(ProximityController.formatDistance(ProximityController.DEFAULT_DISTANCE_CM))
        textSize = 26f
        setTextColor(TEXT)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER
        // A field has to look like one: lighter than the buttons around it, with a visible edge.
        background = round(0x33FFFFFF, 18, 0x8CFFFFFF.toInt(), 2)
        setPadding(dp(8), dp(6), dp(8), dp(6))
        inputType = InputType.TYPE_CLASS_NUMBER
        imeOptions = EditorInfo.IME_ACTION_DONE
        maxLines = 1
        // Whole centimetres, Latin digits, read left to right even inside the Arabic panel.
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_LTR
        tag = "distance-field"
        contentDescription = "مسافة التحذير بالسنتيمتر، من 15 لـ 60"
    }
    private val distanceUnit = tv("سم", 20f, MUTED).apply { gravity = Gravity.CENTER }
    private val distanceRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        addView(seek, LinearLayout.LayoutParams(0, dp(48), 1f))
        addView(distanceUnit, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
        addView(distanceField, LinearLayout.LayoutParams(dp(104), dp(48)).apply { marginStart = dp(8) })
    }
    private val distanceRowWrap = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        addView(distanceRow, LinearLayout.LayoutParams(-1, -2))
        addView(tv("من ١٥ لـ ٦٠ سم · يمين = ينبه من بعيد أكتر", if (short) 15f else 16f, MUTED).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    /** The distance alert's own switch, independent of the danger screen and of the alert's master switch. */
    private val distanceSwitch = switchFor("distance-alert-switch", "تحذير القرب بالكلام")
    private val distanceSwitchRow = switchRow("تحذير القرب بالكلام", distanceSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "distance-alert-row"
        isHapticFeedbackEnabled = false
    }
    private var distanceOn = true
    private val distanceSwitchLabel = distanceSwitchRow.getChildAt(1) as TextView
    /** Says plainly that the number is an estimate, with the band it can land in. */
    private val distanceNote = tv("", if (short) 15f else 16f, MUTED).apply {
        tag = "distance-note"
        setLineSpacing(dp(3).toFloat(), 1f)
    }
    private val btnDemo = pill("فيديو تجريبي")
    private val btnPick = pill("اختار فيديو من التابلت")
    private val btnHide = pill("إخفاء الأزرار")

    private val btnAlertTest = pill("اختبار صوت الإنذار")

    /** The black danger screen: its own switch, so the voice can stay on while the screen is off. */
    private val dangerSwitch = switchFor("danger-screen-switch", "شاشة الخطر")
    private val dangerRow = switchRow("شاشة الخطر (مثلث أحمر كبير)", dangerSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "danger-screen-row"
        isHapticFeedbackEnabled = false
    }
    private var dangerOn = true

    /** His own sentence, said out loud by the device's own Arabic voice. */
    val warningField = EditText(ctx).apply {
        setText(WarningText.DEFAULT)
        textSize = if (short) 18f else 20f
        setTextColor(TEXT)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        background = round(0x33FFFFFF, 18, 0x8CFFFFFF.toInt(), 2)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_DONE
        maxLines = 2
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        textDirection = View.TEXT_DIRECTION_RTL
        tag = "warning-text-field"
        isHapticFeedbackEnabled = false
        contentDescription = "الجملة اللي التطبيق بيقولها لما الطفل يقرب من الشاشة"
    }
    private val btnWarningTry = pill("جرّب").apply {
        tag = "warning-text-try"
        background = round(TEAL, 28); setTextColor(0xFF06201C.toInt())
        isFocusable = true; isHapticFeedbackEnabled = false
        contentDescription = "جرّب الجملة بصوت الجهاز قبل ما تحفظ"
    }
    /** Only ever filled when the device has no Arabic voice, which is said plainly here. */
    private val warningVoiceStatus = tv("", if (short) 15f else 16f, AMBER).apply {
        tag = "warning-text-status"
        visibility = View.GONE
    }
    private val warningRow = LinearLayout(ctx).apply {
        orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
        addView(warningField, LinearLayout.LayoutParams(0, -2, 1f))
        addView(btnWarningTry, LinearLayout.LayoutParams(-2, -2).apply {
            if (narrow) topMargin = dp(8) else marginStart = dp(10)
        })
    }
    private var alertOn = false
    private var alertMode = ProximityAlertMode.BOTH
    private val proximitySwitch = switchFor("proximity-alert-switch", "إنذار القرب")
    private val proximitySwitchRow = switchRow("تشغيل إنذار القرب", proximitySwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
    }
    private val btnAlertScreen = modePill("شاشة بس")
    private val btnAlertVoice = modePill("صوت بس")
    private val btnAlertBoth = modePill("الاتنين")
    private val alertModeRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; gravity = Gravity.CENTER_VERTICAL
        background = round(0xFF1AFFFFFF.toInt(), 20)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        addView(btnAlertScreen, LinearLayout.LayoutParams(0, dp(if (short) 38 else 44), 1f))
        addView(btnAlertVoice, LinearLayout.LayoutParams(0, dp(if (short) 38 else 44), 1f))
        addView(btnAlertBoth, LinearLayout.LayoutParams(0, dp(if (short) 38 else 44), 1f))
    }

    /**
     * Every alert line has its own switch, and every one of them is spoken in the same calm voice:
     * there is no harsh voice to choose any more, so there is no voice to pick between either.
     */
    private val soundSwitches = AppAlertSound.ALL.associateWith { sound ->
        switchFor("sound-switch-${sound.preferenceKey}", sound.label)
    }
    private val soundRows = AppAlertSound.ALL.associateWith { sound -> LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        tag = "sound-row-${sound.preferenceKey}"
        addView(switchRow(sound.label, soundSwitches.getValue(sound)), LinearLayout.LayoutParams(-1, dp(if (short) 46 else 54)))
        addView(tv(sound.explanation, if (short) 14f else 16f, MUTED).apply {
            setLineSpacing(dp(3).toFloat(), 1f); setPadding(dp(8), 0, dp(12), dp(4))
        }, LinearLayout.LayoutParams(-1, -2))
    } }
    private val soundList = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        var first = true
        for ((_, soundRow) in soundRows) {
            if (!first) addView(divider(), LinearLayout.LayoutParams(-1, dp(1)))
            first = false
            addView(soundRow, LinearLayout.LayoutParams(-1, -2))
        }
    }
    /** The two voices: the same calm register, one asking and one telling. */
    private val btnVoiceSoft = modePill("صوت هادي").apply { tag = "voice-soft" }
    private val btnVoiceFirm = modePill("صوت حازم").apply { tag = "voice-firm" }
    private val voiceToneRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; gravity = Gravity.CENTER_VERTICAL
        background = round(0xFF1AFFFFFF.toInt(), 20)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        tag = "voice-tone-row"
        addView(btnVoiceSoft, LinearLayout.LayoutParams(0, dp(if (short) 38 else 44), 1f))
        addView(btnVoiceFirm, LinearLayout.LayoutParams(0, dp(if (short) 38 else 44), 1f))
    }
    private var voiceTone = VoiceTone.SOFT
    /** One calm voice for the whole app: the device's own Arabic voice, at its natural pitch. */
    private val voiceInfo = tv("«صوت هادي» بيطلب من الطفل بهدوء، و«صوت حازم» بيقول نفس الكلام بنبرة أوضح. الاتنين كلام عادي مش إنذار.", 18f, MUTED).apply {
        tag = "voice-info"
        setPadding(dp(8), dp(8), dp(8), dp(2))
    }
    private val voiceNote = tv("كل التنبيهات بنفس النبرة الهادية، بكلام بيتقال للطفل مش بإنذار. لو الجهاز مش فيه صوت عربي، التطبيق بيشغّل التسجيلات المرفقة زي ما هي.", if (short) 15f else 16f, MUTED).apply {
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(dp(8), dp(2), dp(8), dp(8))
    }
    private var soundSettings = AppSoundSettings()

    private fun modePill(t: String) = tv(t, if (short) 15f else 17f, TEXT, true).apply {
        gravity = Gravity.CENTER; background = round(0x00000000, 16)
        setPadding(dp(6), dp(7), dp(6), dp(7)); maxLines = 1
    }
    private fun switchRow(title: String, toggle: Switch) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(8), 0, dp(8), 0)
        addView(toggle, LinearLayout.LayoutParams(dp(64), dp(48)).apply { gravity = Gravity.CENTER_VERTICAL })
        addView(tv(title, 18f, TEXT), LinearLayout.LayoutParams(0, -1, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        addView(switchStateWord(true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8); gravity = Gravity.CENTER_VERTICAL })
    }
    private val checkStatus = tv("", 16f, MUTED).apply {
        tag = "update-check-status"
        gravity = Gravity.RIGHT
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val checkLabel = tv("افحص التحديثات دلوقتي", if (short) 18f else 19f, TEXT, true).apply {
        tag = "update-check-label"
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
    }
    /** A dot, not a banner: the same row says «اضغط للتحديث» while this is showing. */
    private val checkBadge = View(ctx).apply {
        tag = "update-check-badge"
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(TEAL); setStroke(dp(2), 0xCC0E1626.toInt()) }
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val checkBell = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_update_bell)
        setColorFilter(TEAL)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val btnCheck = LinearLayout(ctx).apply {
        // Keep the bell right beside the Arabic label even in an Android LTR locale.
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
        tag = "update-check-button"
        minimumHeight = dp(48)
        val horizontalPadding = dp(if (short) 18 else 24)
        val verticalPadding = dp(if (short) 6 else 14)
        setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), round(0x405EEAD4, 26, TEAL, 2))
            addState(intArrayOf(android.R.attr.state_focused), round(0x285EEAD4, 26, TEAL, 2))
            addState(intArrayOf(), round(0x1AFFFFFF, 26, STROKE))
        }
        addView(checkLabel, LinearLayout.LayoutParams(-2, -2))
        addView(checkBadge, LinearLayout.LayoutParams(dp(12), dp(12)).apply { leftMargin = dp(10) })
        addView(checkBell, LinearLayout.LayoutParams(dp(20), dp(20)).apply { leftMargin = dp(10) })
        isFocusable = true
        isHapticFeedbackEnabled = false
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    }
    /** «التحديثات الجديدة»: opens the shipped changelog for the version installed on this device. */
    private val btnWhatsNew = LinearLayout(ctx).apply {
        // Label right, chevron left, even in an Android LTR locale, like the update-check row above it.
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
        tag = "whats-new-button"
        minimumHeight = dp(48)
        val hp = dp(if (short) 18 else 24); val vp = dp(if (short) 6 else 14)
        setPadding(hp, vp, hp, vp)
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), round(0x405EEAD4, 26, TEAL, 2))
            addState(intArrayOf(android.R.attr.state_focused), round(0x285EEAD4, 26, TEAL, 2))
            addState(intArrayOf(), round(0x1AFFFFFF, 26, STROKE))
        }
        addView(tv("التحديثات الجديدة", if (short) 18f else 19f, TEXT, true).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(-2, -2))
        addView(tv("\u2039", if (short) 22f else 24f, MUTED, true).apply {
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(10) })
        isFocusable = true
        isHapticFeedbackEnabled = false
        contentDescription = "التحديثات الجديدة: اللي اتضاف واللي اتغير واللي اتصلح في النسخة اللي على الجهاز"
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    }

    /** Dimming is its own behaviour: its own switch, independent of the black screen. */
    private val dimmingSwitch = switchFor("dimming-switch", "تعتيم الصورة")
    private val dimmingRow = switchRow("تعتيم الصورة لما حد يقرب", dimmingSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "dimming-row"
        isHapticFeedbackEnabled = false
    }
    private var dimmingOn = true

    /** The way out of the danger screen, as a normal feature he can turn off from here. */
    private val escapeSwitch = switchFor("danger-escape-switch", "تعديل الإعدادات من شاشة الخطر")
    private val escapeRow = switchRow("تعديل الإعدادات من شاشة الخطر", escapeSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "danger-escape-row"
        isHapticFeedbackEnabled = false
    }
    private var escapeOn = true

    /** The amber chip that says the room is too dark to trust. */
    private val lowLightSwitch = switchFor("low-light-switch", "تنبيه الإضاءة الضعيفة")
    private val lowLightRow = switchRow("تنبيه الإضاءة الضعيفة", lowLightSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "low-light-row"
        isHapticFeedbackEnabled = false
    }
    private var lowLightOn = true

    /** Automatic update check and download: off means only a check he asks for. */
    private val autoUpdateSwitch = switchFor("auto-update-switch", "نزّل التحديثات لوحدها")
    private val autoUpdateRow = switchRow("نزّل التحديثات لوحدها", autoUpdateSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "auto-update-row"
        isHapticFeedbackEnabled = false
    }
    private var autoUpdateOn = true
    private var autoInstallOn = false

    private val autoInstallSwitch = switchFor("auto-install-switch", "افتح المثبّت تلقائياً")
    private val autoInstallRow = switchRow("افتح المثبّت تلقائياً", autoInstallSwitch).apply {
        background = round(0x1AFFFFFF, 16, STROKE)
        tag = "auto-install-row"
        isHapticFeedbackEnabled = false
    }

    /** A unified switch: clear on/off colour, a readable label and a comfortable 48dp touch target. */
    private fun switchFor(tag: String, description: String) = Switch(ctx).apply {
        showText = false
        thumbTintList = android.content.res.ColorStateList.valueOf(TEXT)
        trackTintList = android.content.res.ColorStateList.valueOf(0xFF64748B.toInt())
        minimumWidth = dp(56); minimumHeight = dp(48)
        this.tag = tag
        isHapticFeedbackEnabled = false
        contentDescription = description
    }

    /** Reflects a switch's state in its colours and in the readable word beside the row title. */
    private fun paintSwitch(toggle: Switch, row: LinearLayout, on: Boolean, description: String) {
        toggle.isChecked = on
        toggle.jumpDrawablesToCurrentState()
        toggle.trackTintList = android.content.res.ColorStateList.valueOf(if (on) TEAL else 0xFF475569.toInt())
        toggle.thumbTintList = android.content.res.ColorStateList.valueOf(if (on) 0xFF06201C.toInt() else MUTED)
        toggle.contentDescription = "$description ${if (on) "شغال" else "مقفول"}"
        // The word beside the row is found by its tag, never by position: the row title is the next
        // text child, and painting it by index would rename the row instead of its state.
        val label = row.findViewWithTag<TextView>("switch-state")
        if (label != null) {
            label.text = if (on) "شغال" else "مقفول"
            label.setTextColor(if (on) TEAL else MUTED)
            // The chip's fill and outline follow the state with the word; it used to keep the
            // teal on-colours while saying «مقفول».
            label.background = round(
                if (on) 0x265EEAD4 else 0x1AFFFFFF,
                12,
                if (on) 0x805EEAD4.toInt() else STROKE,
                1,
            )
        }
        row.alpha = 1f
    }

    private fun switchStateWord(on: Boolean) = tv(if (on) "شغال" else "مقفول", 14f, if (on) TEAL else MUTED, true).apply {
        tag = "switch-state"
        gravity = Gravity.CENTER
        background = round(if (on) 0x265EEAD4 else 0x1AFFFFFF, 12, if (on) 0x805EEAD4.toInt() else STROKE, 1)
        setPadding(dp(10), dp(3), dp(10), dp(3))
    }

    private fun divider() = View(ctx).apply { setBackgroundColor(STROKE) }
    private fun pill(t: String) = tv(t, if (short) 18f else 19f, TEXT, true).apply {
        gravity = Gravity.CENTER; background = round(0x1AFFFFFF, 26, STROKE)
        setPadding(dp(if (short) 18 else 24), dp(if (short) 6 else 14), dp(if (short) 18 else 24), dp(if (short) 6 else 14))
    }
    /** The three settings pages, in reading order: updates, protection, and voice and video. */
    private val settingsPageKeys = arrayOf("updates", "protection", "media")
    private val settingsPageTitles = arrayOf("التحديثات", "الحماية", "الصوت والفيديو")
    private var settingsPage = 0
    private val settingsPages = Array(3) { i ->
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            tag = "settings-page-${settingsPageKeys[i]}"
            visibility = if (i == 0) View.VISIBLE else View.GONE
        }
    }
    private val settingsTabs = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        tag = "settings-tabs"
        settingsPageTitles.forEachIndexed { i, title ->
            addView(tv(title, if (short) 15f else 17f, TEXT, true).apply {
                gravity = Gravity.CENTER
                minHeight = dp(48)
                setPadding(dp(if (short) 8 else 14), dp(6), dp(if (short) 8 else 14), dp(6))
                tag = "settings-tab-${settingsPageKeys[i]}"
                isClickable = true; isFocusable = true
                setOnClickListener { selectSettingsPage(settingsPageKeys[i]) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) })
        }
    }
    private val panelContent = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(if (narrow) 0xFF0E1626.toInt() else 0xF50E1626.toInt(), 30, STROKE, 2)
        setPadding(dp(if (short) 20 else 24), dp(if (short) 10 else 16), dp(if (short) 20 else 24), dp(if (short) 12 else 20))
        val sectionGap = dp(if (short) 10 else 14)
        fun heading(p: LinearLayout, text: String, tag: String) {
            p.addView(tv(text, 20f, TEXT, true).apply { this.tag = tag }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = sectionGap })
        }
        // One muted line under a row, kept to two lines so the page stays short.
        fun note(p: LinearLayout, text: String, top: Int = 2) {
            p.addView(tv(text, if (short) 15f else 16f, MUTED).apply {
                setLineSpacing(dp(3).toFloat(), 1f); maxLines = 2; ellipsize = TextUtils.TruncateAt.END; tag = "setting-note"
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top); rightMargin = dp(12) })
        }
        // A long explanation folds behind a «؟» button that opens two plain lines on demand.
        fun explained(p: LinearLayout, text: String, top: Int = 4) {
            val line = tv(text, if (short) 15f else 16f, MUTED).apply {
                setLineSpacing(dp(3).toFloat(), 1f); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                tag = "setting-note"; visibility = View.GONE
            }
            val help = tv("؟", if (short) 16f else 18f, TEAL, true).apply {
                gravity = Gravity.CENTER
                background = round(0x265EEAD4, 20, 0x805EEAD4.toInt(), 1)
                minWidth = dp(44); minHeight = dp(44)
                setPadding(dp(10), 0, dp(10), 0)
                tag = "setting-help"; isClickable = true; isFocusable = true
                contentDescription = "اشرح أكتر"
                setOnClickListener {
                    val open = line.visibility != View.VISIBLE
                    line.visibility = if (open) View.VISIBLE else View.GONE
                    contentDescription = if (open) "اقفل الشرح" else "اشرح أكتر"
                }
            }
            p.addView(help, LinearLayout.LayoutParams(-2, dp(44)).apply { topMargin = dp(2); gravity = Gravity.RIGHT })
            p.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top); rightMargin = dp(12) })
        }
        fun rule(p: LinearLayout) { p.addView(divider(), LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = sectionGap }) }
        fun setting(p: LinearLayout, view: View, text: String) {
            p.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            explained(p, text)
        }

        addView(settingsTabs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(if (short) 6 else 10) })
        for (p in settingsPages) addView(p, LinearLayout.LayoutParams(-1, -2))

        // ---- page 1: التحديثات
        val up = settingsPages[0]
        up.addView(btnCheck, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.RIGHT })
        up.addView(checkStatus, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); rightMargin = dp(12) })
        up.addView(btnWhatsNew, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6); gravity = Gravity.RIGHT })
        explained(up, "التطبيق بيدوّر على نسخة أحدث وينزّلها لوحده. «التحديثات الجديدة» بتقرا فيها اللي اتغير في النسخة اللي على جهازك.", top = 6)
        setting(up, autoUpdateRow, "لما يشتغل، التطبيق بيدوّر على تحديث وينزّله لوحده من غير ما تسأل. لو قفلته، مش هيفحص ولا ينزّل غير لما تدوس «افحص التحديثات دلوقتي».")
        setting(up, autoInstallRow, "مقفول افتراضيًا: بعد ما التنزيل يخلص، التطبيق مش هيفتح المثبّت لوحده. لو شغلته، المثبّت يفتح تلقائيًا أول ما التنزيل يجهز.")

        // ---- page 2: الحماية
        val pr = settingsPages[1]
        heading(pr, "إنذار القرب", "alert-heading")
        setting(pr, proximitySwitchRow, "ده مفتاح الإنذار كله. لو قفلته، مفيش تنبيه ولا تعتيم ولا شاشة سودا لما حد يقرب، لكن تنبيه الكاميرا المتغطية والإضاءة الضعيفة لسه شغالين.")
        pr.addView(alertModeRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        note(pr, "«شاشة بس» يعني من غير كلام، «صوت بس» يعني من غير شاشة، و«الاتنين» يعني الاتنين مع بعض.", top = 6)
        pr.addView(btnAlertTest, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        note(pr, "بيسمّعك التحذير دلوقتي، عشان تعرف صوته قبل ما تحتاجه.", top = 4)
        rule(pr)
        heading(pr, "مسافة التحذير", "distance-heading")
        pr.addView(distanceRowWrap, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        pr.addView(distanceNote, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); rightMargin = dp(12) })
        rule(pr)
        heading(pr, "الشاشة والصورة", "screen-heading")
        setting(pr, dangerRow, "لما تشغلها، شاشة سودا بمثلث أحمر كبير تظهر لو حد قرب خالص. لو قفلتها، مفيش شاشة سودا خالص.")
        setting(pr, escapeRow, "لما يشتغل، الشاشة السودا مش بتغطي إعدادات التطبيق، وتفتحها من زرار «الإعدادات» اللي تحت لو ضغطت عليه ثانيتين. لو قفلته، الشاشة بتغطي كل حاجة ومفيش طريقة تخرج منها.")
        setting(pr, dimmingRow, "لما يشتغل، الصورة بتعتم شوية كل ما حد يقرب. لو قفلته، الصورة تفضل زي ما هي لحد ما الشاشة السودا تيجي.")
        rule(pr)
        heading(pr, "الكاميرا", "camera-heading")
        setting(pr, lowLightRow, "لما يشتغل، لو الأوضة ضلمة والكاميرا مش شايفة حد، بيظهر تنبيه صغير إن الحماية ممكن ماتشتغلش. لو قفلته، التنبيه ده مش هيظهر.")

        // ---- page 3: الصوت والفيديو
        val me = settingsPages[2]
        heading(me, "تحذير القرب بالكلام", "voice-distance-heading")
        setting(me, distanceSwitchRow, "لما يشتغل، التطبيق بيقول «${WarningText.DEFAULT}» لما حد يقرب. لو قفلته، مفيش كلام، لكن الصورة لسه بتعتم وبتقفل زي ما هي.")
        rule(me)
        heading(me, "صوت التنبيهات", "voice-heading")
        me.addView(voiceToneRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        me.addView(voiceInfo, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        me.addView(soundList, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        rule(me)
        heading(me, "جملة التحذير", "warning-heading")
        me.addView(warningRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        me.addView(warningVoiceStatus, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        note(me, "دي الجملة اللي التطبيق بيقولها للطفل لما يقرب. اكتبها بكلامك، واضغط «جرّب» تسمعها قبل ما تحفظ.", top = 4)
        rule(me)
        heading(me, "الفيديو", "video-heading")
        setting(me, btnDemo, "بيشغّل الفيديو اللي جوه التطبيق، عشان تجرب من غير ما تختار حاجة.")
        setting(me, btnPick, "بتختار فيديو من جهازك يتشغّل بدل التجريبي.")
        setting(me, btnHide, "بتخفي كل الأزرار وتسيب الفيديو لوحده. دوس على الشاشة ترجع تاني.")
    }
    private val panel = ScrollView(ctx).apply {
        isFillViewport = true
        clipToPadding = false
        visibility = View.GONE
        addView(panelContent, -1, -2)
    }

    // ---- update card (centre)
    private val updTitle = tv("", 30f, TEXT, true)
    private val updNotes = tv("", 20f, MUTED)
    private val updStatus = tv("", 18f, AMBER)
    private val updBtnInstall = pill("نزّل وثبّت").apply { background = round(TEAL, 28); setTextColor(0xFF06201C.toInt()) }
    private val updBtnLater = pill("بعدين")
    private val updateCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; background = round(0xF20E1626.toInt(), 32, STROKE, 2); visibility = View.GONE
        setPadding(dp(36), dp(30), dp(36), dp(30)); elevation = dp(14).toFloat()
        addView(updTitle)
        addView(updNotes, LinearLayout.LayoutParams(capped(520), -2).apply { topMargin = dp(12) })
        addView(updStatus, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        val r = LinearLayout(ctx).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        r.addView(updBtnInstall); r.addView(View(ctx), LinearLayout.LayoutParams(dp(14), 1)); r.addView(updBtnLater)
        addView(r, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(22) })
    }

    private val notice = tv("", 18f, 0xFF20180A.toInt(), true).apply {
        background = round(0xC4FFB020.toInt(), 18, 0x99FFE0A8.toInt(), 1)
        setPadding(dp(16), dp(10), dp(16), dp(10)); visibility = View.GONE
    }

    // ---- low-light warning: small amber chip in the top corner, on the dark fade, away from the video
    // centre and away from the safe-distance bar. It never takes focus and never blocks a tap target.
    private val lowLightChip = tv("الإضاءة ضعيفة — الحماية ممكن ماتشتغلش", 18f, 0xFF20180A.toInt(), true).apply {
        gravity = Gravity.CENTER
        background = round(0xC4FFB020.toInt(), 18, 0x99FFE0A8.toInt(), 1)
        setPadding(dp(20), dp(11), dp(20), dp(11))
        visibility = View.GONE; isFocusable = false; isClickable = false
        elevation = dp(6).toFloat()
    }

    // ---- overlay sheet: the shipped changelog, and the update download. One card at a time.
    private val sheetScrim = View(ctx).apply { setBackgroundColor(0xCC000000.toInt()); isClickable = true }
    private val sheetHeight = minOf(dp(760), ctx.resources.displayMetrics.heightPixels - dp(if (short) 52 else 120))

    private val whatsNewTitle = tv("التحديثات الجديدة", if (short) 21f else 30f, TEXT, true)
    private val whatsNewSub = tv("", if (short) 14f else 19f, MUTED).apply { tag = "whats-new-subtitle" }
    private val whatsNewEmpty = tv("مفيش تفاصيل مسجلة للنسخة دي", if (short) 17f else 19f, MUTED).apply { visibility = View.GONE }
    private val whatsNewList = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        tag = "whats-new-list"
    }
    private val whatsNewScroll = ScrollView(ctx).apply {
        isFillViewport = true; clipToPadding = false
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(whatsNewList, LinearLayout.LayoutParams(-1, -2))
            addView(whatsNewEmpty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }, -1, -2)
    }
    private val whatsNewClose = pill("تمام").apply {
        tag = "whats-new-close"
        background = round(TEAL, 28); setTextColor(0xFF06201C.toInt())
        isFocusable = true; isHapticFeedbackEnabled = false
    }
    private val whatsNewCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(0xF20E1626.toInt(), 32, STROKE, 2); visibility = View.GONE
        setPadding(dp(if (short) 22 else 36), dp(if (short) 14 else 26), dp(if (short) 22 else 36), dp(if (short) 14 else 24))
        elevation = dp(14).toFloat()
        // The close button rides in the header, so a short screen gives every spare pixel to the list.
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.TOP
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
                addView(whatsNewTitle, LinearLayout.LayoutParams(-1, -2))
                addView(whatsNewSub, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(if (short) 4 else 8) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(whatsNewClose, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(14) })
        }
        addView(header, LinearLayout.LayoutParams(-1, -2))
        addView(divider(), LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(if (short) 8 else 16) })
        addView(whatsNewScroll, LinearLayout.LayoutParams(-1, 0).apply { weight = 1f })
    }

    private val progTitle = tv("", if (short) 26f else 30f, TEXT, true).apply { tag = "update-progress-title" }
    private val progVersion = tv("", if (short) 16f else 18f, MUTED)
    private val progDetail = tv("", if (short) 17f else 19f, TEXT).apply { tag = "update-progress-detail" }
    private val progPercent = tv("", if (short) 28f else 34f, TEAL, true).apply { gravity = Gravity.CENTER; tag = "update-progress-percent" }
    /** Megabytes of the total, and the current speed, so he can see it is moving. */
    private val progFigures = tv("", if (short) 15f else 17f, MUTED).apply { gravity = Gravity.CENTER; tag = "update-progress-figures" }
    private val progBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        tag = "update-progress-bar"
        max = 100
        progressTintList = android.content.res.ColorStateList.valueOf(TEAL)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x33FFFFFF)
        isHapticFeedbackEnabled = false
    }
    private val progAction = pill("").apply {
        tag = "update-progress-action"
        background = round(TEAL, 28); setTextColor(0xFF06201C.toInt())
        isFocusable = true; isHapticFeedbackEnabled = false
    }
    private val progLater = pill("بعدين").apply {
        tag = "update-progress-later"
        isFocusable = true; isHapticFeedbackEnabled = false
    }
    private val progressCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = round(0xF20E1626.toInt(), 32, STROKE, 2); visibility = View.GONE
        setPadding(dp(36), dp(28), dp(36), dp(26)); elevation = dp(14).toFloat()
        addView(progTitle, LinearLayout.LayoutParams(-1, -2))
        addView(progVersion, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        addView(progDetail, LinearLayout.LayoutParams(capped(560, 130), -2).apply { topMargin = dp(14) })
        addView(progPercent, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        addView(progFigures, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        addView(progBar, LinearLayout.LayoutParams(-1, dp(16)).apply { topMargin = dp(10) })
        val buttons = LinearLayout(ctx).apply {
            orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(progAction, LinearLayout.LayoutParams(-2, -2))
            addView(progLater, LinearLayout.LayoutParams(-2, -2).apply {
                if (narrow) topMargin = dp(10) else marginStart = dp(12)
            })
        }
        addView(buttons, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(22) })
    }

    private val sheet = FrameLayout(ctx).apply {
        visibility = View.GONE
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        addView(sheetScrim, FrameLayout.LayoutParams(-1, -1))
        addView(whatsNewCard, FrameLayout.LayoutParams(capped(820), sheetHeight, Gravity.CENTER))
        addView(progressCard, FrameLayout.LayoutParams(capped(720), -2, Gravity.CENTER))
    }

    init {
        selectSettingsPage("updates", scroll = false)
        setAppSoundSettings(soundSettings)
        setDangerScreenEnabled(dangerOn)
        setDangerEscapeEnabled(escapeOn)
        setDimmingEnabled(dimmingOn)
        setLowLightEnabled(lowLightOn)
        setAutoUpdateEnabled(autoUpdateOn)
        setAutoInstallEnabled(autoInstallOn)
        setDistanceAlertEnabled(distanceOn)
        paintSwitch(proximitySwitch, proximitySwitchRow, alertOn, "إنذار القرب")
        setDistanceLabel(ProximityController.DEFAULT_DISTANCE_CM)
        root.addView(videoLayer, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        root.addView(topScrim, FrameLayout.LayoutParams(-1, dp(200), Gravity.TOP))
        root.addView(bottomScrim, FrameLayout.LayoutParams(-1, dp(300), Gravity.BOTTOM))
        root.addView(dimView, FrameLayout.LayoutParams(-1, -1))
        root.addView(offView, FrameLayout.LayoutParams(-1, -1))
        root.addView(dock, FrameLayout.LayoutParams(capped(900), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(18) })
        root.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(26); marginStart = dp(34); marginEnd = dp(34) })
        root.addView(lowLightChip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.RIGHT).apply { topMargin = dp(96); rightMargin = dp(34) })
        root.addView(panel, FrameLayout.LayoutParams(
            capped(if (largeLandscape) 760 else 648, if (largeLandscape) 96 else 68),
            minOf(dp(720), ctx.resources.displayMetrics.heightPixels - dp(if (short) 84 else 120)),
            Gravity.TOP or Gravity.START,
        ).apply { topMargin = dp(if (short) 64 else 100); marginStart = dp(34) })
        root.addView(menuCard, FrameLayout.LayoutParams(capped(240, 100), -2, Gravity.TOP or Gravity.START).apply { topMargin = dp(if (short) 62 else 96); marginStart = dp(34) })
        root.addView(updateCard, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(sheet, FrameLayout.LayoutParams(-1, -1))
        sheetScrim.setOnClickListener { if (sheetClosable) hideSheet() }
        root.addView(notice, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(100) })
    }

    // ---- API
    fun onModeSelected(cb: (Mode) -> Unit) {
        btnChild.setOnClickListener { cb(Mode.CHILD_ONLY); hideMenu() }
        btnAll.setOnClickListener { cb(Mode.ALL); hideMenu() }
    }
    fun onMenuButton(cb: () -> Unit) = menuBtn.setOnClickListener { cb() }
    fun onMenuToggle() {
        val open = menuCard.visibility != View.VISIBLE
        menuCard.visibility = if (open) View.VISIBLE else View.GONE
        if (open) menuCard.bringToFront()
    }
    fun hideMenu() { menuCard.visibility = View.GONE }
    fun menuShown() = menuCard.visibility == View.VISIBLE
    fun onMenuSettings(cb: () -> Unit) = menuSettings.setOnClickListener { hideMenu(); cb() }
    fun onDemo(cb: () -> Unit) = btnDemo.setOnClickListener { cb() }
    fun onPick(cb: () -> Unit) = btnPick.setOnClickListener { cb() }
    fun onTapBackground(cb: () -> Unit) { root.setOnClickListener {
        if (warningField.hasFocus()) commitWarningText()
        distanceField.clearFocus(); dropWarningFocus(); hideMenu(); cb()
    } }
    /** The panel is a sheet: while it is open the safe-distance bar steps aside instead of peeking out from behind. */
    fun settingsShown() = panel.visibility == View.VISIBLE

    /**
     * A live look at the views, not a remembered flag: is one of the app's own screens on screen
     * right now? The danger screen exists to cover the video, never these.
     */
    fun ownControlsOnScreen(): Boolean =
        panel.visibility == View.VISIBLE || menuCard.visibility == View.VISIBLE || sheet.visibility == View.VISIBLE

    /** Opens the settings sheet without closing it if it is already open. */
    fun openSettings() {
        if (panel.visibility != View.VISIBLE) onSettingsToggle()
    }

    /**
     * Shows one settings page: "updates", "protection" or "media" (voice and video). The tab strip
     * stays on top of every page, so a remote user only ever scrolls one short list.
     */
    fun selectSettingsPage(key: String, scroll: Boolean = true) {
        val index = settingsPageKeys.indexOf(key).let { if (it < 0) 0 else it }
        settingsPage = index
        settingsPages.forEachIndexed { i, p -> p.visibility = if (i == index) View.VISIBLE else View.GONE }
        for (i in 0 until settingsTabs.childCount) {
            val b = settingsTabs.getChildAt(i) as TextView
            val sel = i == index
            b.background = if (sel) round(TEAL, 22) else round(0x1AFFFFFF, 22, STROKE, 1)
            b.setTextColor(if (sel) 0xFF06201C.toInt() else TEXT)
            b.contentDescription = settingsPageTitles[i] + if (sel) "، الصفحة الحالية" else ""
        }
        if (scroll) panel.scrollTo(0, 0)
    }
    fun settingsPageShown(): String = settingsPageKeys[settingsPage]

    /** Scrolls the settings list so a tagged row is at the top. Used by the render tests to show a section. */
    fun scrollSettingsTo(tag: String) {
        fun go() {
            val target = panelContent.findViewWithTag<View>(tag) ?: return
            val owner = settingsPages.firstOrNull { it.indexOfChild(target) >= 0 }
            if (owner != null) selectSettingsPage(settingsPageKeys[settingsPages.indexOf(owner)], scroll = false)
            var y = 0
            var v: View? = target
            while (v != null && v !== panelContent) { y += v.top; v = v.parent as? View }
            panel.scrollTo(0, (y - dp(8)).coerceAtLeast(0))
        }
        go()
        panel.post { go() }
    }
    /**
     * Render-test hook: hides the rest of the page from [tag] onward, so a snapshot can show one
     * section in full without the sections below it crowding the frame.
     */
    fun hideSettingsFrom(tag: String) {
        val target = panelContent.findViewWithTag<View>(tag) ?: return
        val page = settingsPages.firstOrNull { it.indexOfChild(target) >= 0 } ?: return
        selectSettingsPage(settingsPageKeys[settingsPages.indexOf(page)], scroll = false)
        val start = page.indexOfChild(target)
        if (start < 0) return
        for (i in start until page.childCount) page.getChildAt(i).visibility = View.GONE
    }

    fun onSettingsToggle() {
        val open = panel.visibility != View.VISIBLE
        // Leaving the sheet is a commit, exactly like pressing done on the keyboard.
        if (!open) commitWarningText()
        withoutWarningCommit {
            panel.visibility = if (open) View.VISIBLE else View.GONE
            chrome.settingsOpen = open
            applyDock()
            if (!open) { distanceField.clearFocus(); warningField.clearFocus(); hideKeyboard() }
        }
    }

    /** Puts a distance in the number field. Never overwrites what he is typing, unless force is set. */
    fun setDistanceText(cm: Float, force: Boolean = false) {
        if (!force && distanceField.hasFocus()) return
        val t = ProximityController.formatDistance(cm)
        if (distanceField.text.toString() != t) distanceField.setText(t)
    }

    /**
     * Typing a distance. commit = he pressed done, tapped elsewhere or left the field;
     * the live call is every keystroke, so the slider follows while he types.
     */
    fun onDistanceTyped(cb: (text: String, commit: Boolean) -> Unit) {
        distanceField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { cb(s?.toString() ?: "", false) }
        })
        distanceField.setOnEditorActionListener { _, actionId, event ->
            val done = actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (done) { cb(distanceField.text.toString(), true); distanceField.clearFocus(); true } else false
        }
        distanceField.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) cb(distanceField.text.toString(), true) }
    }

    /** The distance alert's own switch. Independent of the danger screen and of the master switch. */
    fun setDistanceAlertEnabled(on: Boolean) {
        distanceOn = on
        distanceSwitch.setOnCheckedChangeListener(null)
        distanceSwitch.isChecked = on
        distanceSwitch.jumpDrawablesToCurrentState()
        paintSwitch(distanceSwitch, distanceSwitchRow, on, "تحذير القرب بالكلام")
    }

    fun distanceAlertEnabled() = distanceOn

    fun onDistanceAlertToggle(cb: (Boolean) -> Unit) {
        distanceSwitch.setOnCheckedChangeListener { _, on ->
            distanceOn = on
            paintSwitch(distanceSwitch, distanceSwitchRow, on, "تحذير القرب بالكلام")
            cb(on)
        }
    }

    /** The number under the switch label is the setting itself, so the row never disagrees with the field. */
    fun setDistanceLabel(cm: Float) {
        val c = ProximityController.quantizeDistance(cm)
        distanceSwitchLabel.text = "تحذير القرب بالكلام"
        val (lo, hi) = ProximityController.estimateError(c).let { it.start to it.endInclusive }
        distanceNote.text = "ده الرقم اللي التطبيق بيحذر عنده. كل ما تزوّده، ينبه من بعيد أكتر. الرقم تقريبي مش قياس، لأن عرض وش الطفل وزاوية الكاميرا مش معروفين بالظبط، فـ${fmt(c.toInt())} سم بتشتغل تقريبًا بين ${fmt(lo.toInt())} و${fmt(hi.toInt())} سم."
    }

    fun hideKeyboard() {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(distanceField.windowToken, 0)
    }
    fun onCheck(cb: () -> Unit) = btnCheck.setOnClickListener { cb() }
    fun setCheckStatus(status: CheckStatus) {
        checkStatus.text = status.label
        checkStatus.visibility = if (status == CheckStatus.IDLE) View.GONE else View.VISIBLE
        checkBell.setColorFilter(if (status == CheckStatus.FAILED || status == CheckStatus.INCOMPATIBLE) AMBER else TEAL)
    }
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

    /**
     * The update row keeps its one label. A green dot alone says a newer version exists; it is
     * cleared once the update is installed or its download is under way.
     */
    fun setUpdateBadge(show: Boolean) {
        checkBadge.visibility = if (show) View.VISIBLE else View.GONE
        btnCheck.contentDescription = if (show) "افحص التحديثات دلوقتي. فيه تحديث جديد متاح" else "افحص التحديثات دلوقتي"
    }
    fun updateBadgeShown() = checkBadge.visibility == View.VISIBLE

    fun onWhatsNew(cb: () -> Unit) = btnWhatsNew.setOnClickListener { cb() }
    fun onWhatsNewClose(cb: () -> Unit) { whatsNewClose.setOnClickListener { hideSheet(); cb() } }

    /** The changelog of the version installed on this device: version, date, then one column of entries. */
    fun showWhatsNew(release: ChangelogRelease) {
        sheetClosable = true
        whatsNewSub.text = release.subtitle
        whatsNewList.removeAllViews()
        val entrySize = if (short) 17f else 19f
        var first = true
        for (group in release.groups) {
            if (!first) whatsNewList.addView(divider(), LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10) })
            first = false
            val color = when (group.kind) {
                ChangelogKind.ADDED -> TEAL
                ChangelogKind.CHANGED -> AMBER
                ChangelogKind.FIXED -> MUTED
            }
            whatsNewList.addView(tv(group.title, if (short) 18f else 21f, color, true).apply {
                setPadding(0, dp(if (short) 8 else 16), 0, dp(if (short) 2 else 4))
            }, LinearLayout.LayoutParams(-1, -2))
            for (entry in group.entries) {
                whatsNewList.addView(divider(), LinearLayout.LayoutParams(-1, dp(1)))
                whatsNewList.addView(tv("• $entry", entrySize, TEXT).apply {
                    setLineSpacing(dp(4).toFloat(), 1f)
                    setPadding(dp(2), dp(if (short) 6 else 12), dp(2), dp(if (short) 6 else 12))
                }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        whatsNewEmpty.visibility = if (release.isEmpty) View.VISIBLE else View.GONE
        showCard(whatsNewCard)
    }
    fun whatsNewShown() = sheet.visibility == View.VISIBLE && whatsNewCard.visibility == View.VISIBLE

    fun onUpdateProgressAction(cb: () -> Unit) = progAction.setOnClickListener { cb() }
    fun onUpdateProgressLater(cb: () -> Unit) { progLater.setOnClickListener { hideSheet(); cb() } }

    /** The download screen: what is happening, how far it got, and what he can do next. */
    fun showUpdateProgress(state: UpdateProgressUi) {
        progTitle.text = state.title
        progVersion.text = "النسخة ${state.version}"
        progDetail.text = state.detail
        val downloading = state is UpdateProgressUi.Downloading
        progBar.visibility = if (downloading) View.VISIBLE else View.GONE
        progPercent.visibility = if (downloading) View.VISIBLE else View.GONE
        progFigures.visibility = if (downloading) View.VISIBLE else View.GONE
        if (state is UpdateProgressUi.Downloading) {
            progBar.progress = state.shown
            progPercent.text = fmtPercent(state.shown)
            progFigures.text = state.figures
        }
        progAction.text = when (state) {
            is UpdateProgressUi.Ready -> "ثبّت النسخة الجديدة"
            is UpdateProgressUi.Failed -> "جرّب تاني"
            else -> ""
        }
        progAction.visibility = if (downloading) View.GONE else View.VISIBLE
        // While bytes are moving there is no way out of this screen: no later button, no scrim tap.
        progLater.visibility = if (downloading) View.GONE else View.VISIBLE
        sheetClosable = !downloading
        showCard(progressCard)
    }
    fun updateProgressShown() = sheet.visibility == View.VISIBLE && progressCard.visibility == View.VISIBLE
    fun updateProgressPercent() = progBar.progress

    private var sheetClosable = true

    private fun showCard(card: View) {
        whatsNewCard.visibility = if (card === whatsNewCard) View.VISIBLE else View.GONE
        progressCard.visibility = if (card === progressCard) View.VISIBLE else View.GONE
        sheet.visibility = View.VISIBLE
        hideMenu()
    }
    fun hideSheet() {
        sheet.visibility = View.GONE
        whatsNewCard.visibility = View.GONE
        progressCard.visibility = View.GONE
    }
    fun sheetShown() = sheet.visibility == View.VISIBLE

    /** The handle sits on the card's leading edge. It folds only the idle card, never an alert. */
    fun onDockToggle(cb: (Boolean) -> Unit) {
        chevron.setOnClickListener {
            if (chrome.dockCanToggle) {
                val collapse = !chrome.dockCollapsed
                setDockCollapsed(collapse)
                cb(collapse)
            }
        }
    }
    fun setDockCollapsed(c: Boolean, animate: Boolean = true) {
        chrome.dockCollapsed = c
        applyDock()
        if (!c) hideMenu()
        if (animate && chrome.dockExpanded) {
            statusCard.alpha = .72f
            statusCard.animate().alpha(1f).setDuration(180).start()
        }
    }
    private fun applyDock() {
        dock.visibility = if (chrome.dockVisible) View.VISIBLE else View.GONE
        statusCard.visibility = if (chrome.dockExpanded) View.VISIBLE else View.GONE
        chevron.visibility = if (chrome.dockCanToggle) View.VISIBLE else View.GONE
        chevron.setTextIfChanged(if (chrome.dockCollapsed) "\u25B4" else "\u25BE")
        chevron.contentDescription = if (chrome.dockCollapsed) "افتح شريط المسافة الآمنة" else "اخفي شريط المسافة الآمنة"
    }
    fun dockCollapsed() = chrome.dockCollapsed
    fun dockBarVisible() = chrome.dockExpanded
    fun dockHandleVisible() = chrome.dockCanToggle
    fun dimAlpha() = dimView.alpha
    fun onHide(cb: () -> Unit) = btnHide.setOnClickListener { cb() }

    fun setAppSoundSettings(settings: AppSoundSettings) {
        soundSettings = settings
        for ((sound, toggle) in soundSwitches) {
            toggle.setOnCheckedChangeListener(null)
            paintSwitch(toggle, soundRows.getValue(sound), settings.isEnabled(sound), sound.label)
        }
        setVoiceTone(settings.choice)
    }

    /** Which of the two calm voices every line is said in. */
    fun setVoiceTone(tone: VoiceTone) {
        voiceTone = tone
        fun mark(button: TextView, selected: Boolean) {
            button.setTextColor(if (selected) 0xFF06201C.toInt() else MUTED)
            button.alpha = if (selected) 1f else 0.9f
            button.background = round(if (selected) TEAL else 0x00000000, 16)
        }
        mark(btnVoiceSoft, tone == VoiceTone.SOFT)
        mark(btnVoiceFirm, tone == VoiceTone.FIRM)
        btnVoiceSoft.contentDescription = "صوت هادي"
        btnVoiceFirm.contentDescription = "صوت حازم"
    }

    fun voiceTone() = voiceTone

    fun onVoiceToneSelected(cb: (VoiceTone) -> Unit) {
        btnVoiceSoft.setOnClickListener {
            if (voiceTone != VoiceTone.SOFT) { setVoiceTone(VoiceTone.SOFT); soundSettings = soundSettings.withChoice(VoiceTone.SOFT); cb(VoiceTone.SOFT) }
        }
        btnVoiceFirm.setOnClickListener {
            if (voiceTone != VoiceTone.FIRM) { setVoiceTone(VoiceTone.FIRM); soundSettings = soundSettings.withChoice(VoiceTone.FIRM); cb(VoiceTone.FIRM) }
        }
    }

    /** Every alert line keeps its own switch; none of them can silence another. */
    fun onAppSoundToggled(cb: (AppAlertSound, Boolean) -> Unit) {
        for ((sound, toggle) in soundSwitches) toggle.setOnCheckedChangeListener { _, enabled ->
            paintSwitch(toggle, soundRows.getValue(sound), enabled, sound.label)
            soundSettings = soundSettings.withEnabled(sound, enabled)
            cb(sound, enabled)
        }
    }
    fun soundRowFor(sound: AppAlertSound) = soundRows.getValue(sound)

    fun setProximityAlertSettings(settings: ProximityAlertSettings) {
        alertOn = settings.enabled
        alertMode = settings.mode
        proximitySwitch.setOnCheckedChangeListener(null)
        paintSwitch(proximitySwitch, proximitySwitchRow, alertOn, "إنذار القرب")
        setAlertMode(alertMode)
    }

    private fun setAlertMode(mode: ProximityAlertMode) {
        alertMode = mode
        fun mark(button: TextView, selected: Boolean) {
            button.setTextColor(if (selected) 0xFF06201C.toInt() else MUTED)
            button.alpha = if (selected) 1f else 0.9f
        }
        mark(btnAlertScreen, mode == ProximityAlertMode.SCREEN_ONLY)
        mark(btnAlertVoice, mode == ProximityAlertMode.VOICE_ONLY)
        mark(btnAlertBoth, mode == ProximityAlertMode.BOTH)
        btnAlertScreen.contentDescription = "شاشة سوداء فقط"
        btnAlertVoice.contentDescription = "إنذار صوتي فقط"
        btnAlertBoth.contentDescription = "شاشة سوداء وإنذار صوتي معًا"
        btnAlertScreen.background = round(if (mode == ProximityAlertMode.SCREEN_ONLY) TEAL else 0x00000000, 16)
        btnAlertVoice.background = round(if (mode == ProximityAlertMode.VOICE_ONLY) TEAL else 0x00000000, 16)
        btnAlertBoth.background = round(if (mode == ProximityAlertMode.BOTH) TEAL else 0x00000000, 16)
    }

    fun onProximityAlertToggle(cb: (Boolean) -> Unit) {
        proximitySwitch.setOnCheckedChangeListener { _, on ->
            alertOn = on
            paintSwitch(proximitySwitch, proximitySwitchRow, on, "إنذار القرب")
            cb(on)
        }
    }

    fun onProximityAlertModeSelected(cb: (ProximityAlertMode) -> Unit) {
        btnAlertScreen.setOnClickListener { if (alertMode != ProximityAlertMode.SCREEN_ONLY) { setAlertMode(ProximityAlertMode.SCREEN_ONLY); cb(alertMode) } }
        btnAlertVoice.setOnClickListener { if (alertMode != ProximityAlertMode.VOICE_ONLY) { setAlertMode(ProximityAlertMode.VOICE_ONLY); cb(alertMode) } }
        btnAlertBoth.setOnClickListener { if (alertMode != ProximityAlertMode.BOTH) { setAlertMode(ProximityAlertMode.BOTH); cb(alertMode) } }
    }

    fun onProximityAlertTest(cb: () -> Unit) = btnAlertTest.setOnClickListener { cb() }

    /** Puts his sentence in the field. Never overwrites what he is typing, unless force is set. */
    fun setWarningText(t: String, force: Boolean = false) {
        if (!force && warningField.hasFocus()) return
        if (warningField.text.toString() != t) warningField.setText(t)
    }

    fun warningText(): String = warningField.text.toString()

    private var warningCommitCb: ((String) -> Unit)? = null

    /**
     * Persists what is in the field right now, if anything is listening. Called when he finishes
     * typing, closes the sheet, switches settings pages, or leaves the app, so a sentence is never
     * lost just because he did not press done first.
     */
    fun commitWarningText() {
        val cb = warningCommitCb ?: return
        cb(warningField.text.toString())
    }

    /** He finished typing: done on the keyboard, or the field lost focus. */
    fun onWarningTextCommitted(cb: (String) -> Unit) {
        warningCommitCb = cb
        warningField.setOnEditorActionListener { _, actionId, event ->
            val done = actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (done) { commitWarningText(); dropWarningFocus(); true } else false
        }
        warningField.setOnFocusChangeListener { _, hasFocus ->
            // A focus loss already handled by an explicit commit must not save the same line twice.
            if (!hasFocus && !droppingWarningFocus) commitWarningText()
        }
    }

    private var droppingWarningFocus = false
    private fun dropWarningFocus() {
        if (!warningField.hasFocus()) return
        withoutWarningCommit { warningField.clearFocus() }
    }
    /** Hiding the sheet or its controls may drop focus; that is not a second commit. */
    private inline fun withoutWarningCommit(block: () -> Unit) {
        val previous = droppingWarningFocus
        droppingWarningFocus = true
        try { block() } finally { droppingWarningFocus = previous }
    }

    /** «جرّب»: says the sentence in the field right now, before anything is saved. */
    fun onWarningTextTry(cb: (String) -> Unit) = btnWarningTry.setOnClickListener { cb(warningField.text.toString()) }

    /** A device with no Arabic voice is told plainly here; the recorded warning keeps working. */
    fun setSpeechVoice(voice: SpeechVoice) {
        warningVoiceStatus.text = voice.label
        warningVoiceStatus.visibility = if (voice.label.isEmpty()) View.GONE else View.VISIBLE
    }

    fun speechVoiceShown() = warningVoiceStatus.visibility == View.VISIBLE

    /** The way out of the danger screen: a normal feature, on unless he turns it off here. */
    fun setDangerEscapeEnabled(on: Boolean) {
        escapeOn = on
        escapeSwitch.setOnCheckedChangeListener(null)
        escapeSwitch.isChecked = on
        escapeSwitch.jumpDrawablesToCurrentState()
        paintSwitch(escapeSwitch, escapeRow, on, "تعديل الإعدادات من شاشة الخطر")
        applyDangerExitVisibility()
    }

    fun dangerEscapeEnabled() = escapeOn

    fun onDangerEscapeToggle(cb: (Boolean) -> Unit) {
        escapeSwitch.setOnCheckedChangeListener { _, on ->
            escapeOn = on
            paintSwitch(escapeSwitch, escapeRow, on, "تعديل الإعدادات من شاشة الخطر")
            applyDangerExitVisibility()
            cb(on)
        }
    }

    /** The control exists only where it can be used: on the danger screen, with the escape switched on. */
    private fun applyDangerExitVisibility() {
        dangerExit.visibility = if (showingDangerScreen && escapeOn) View.VISIBLE else View.GONE
    }

    /** Puts the remote's focus on the pill the moment the danger screen appears, once per appearance. */
    private fun takeDangerExitFocus() {
        if (dangerExit.visibility == View.VISIBLE) dangerExit.requestFocus()
    }

    /** Dimming is its own behaviour and its own switch, independent of the black screen. */
    fun setDimmingEnabled(on: Boolean) {
        dimmingOn = on
        dimmingSwitch.setOnCheckedChangeListener(null)
        dimmingSwitch.isChecked = on
        dimmingSwitch.jumpDrawablesToCurrentState()
        paintSwitch(dimmingSwitch, dimmingRow, on, "تعتيم الصورة")
    }

    fun dimmingEnabled() = dimmingOn

    fun onDimmingToggle(cb: (Boolean) -> Unit) {
        dimmingSwitch.setOnCheckedChangeListener { _, on ->
            dimmingOn = on
            paintSwitch(dimmingSwitch, dimmingRow, on, "تعتيم الصورة")
            cb(on)
        }
    }

    /** The amber chip that says the room is too dark to trust. */
    fun setLowLightEnabled(on: Boolean) {
        lowLightOn = on
        lowLightSwitch.setOnCheckedChangeListener(null)
        lowLightSwitch.isChecked = on
        lowLightSwitch.jumpDrawablesToCurrentState()
        paintSwitch(lowLightSwitch, lowLightRow, on, "تنبيه الإضاءة الضعيفة")
    }

    fun lowLightEnabled() = lowLightOn

    fun onLowLightToggle(cb: (Boolean) -> Unit) {
        lowLightSwitch.setOnCheckedChangeListener { _, on ->
            lowLightOn = on
            paintSwitch(lowLightSwitch, lowLightRow, on, "تنبيه الإضاءة الضعيفة")
            cb(on)
        }
    }

    /** The update check and download that run on their own, with no tap from him. */
    fun setAutoUpdateEnabled(on: Boolean) {
        autoUpdateOn = on
        autoUpdateSwitch.setOnCheckedChangeListener(null)
        autoUpdateSwitch.isChecked = on
        autoUpdateSwitch.jumpDrawablesToCurrentState()
        paintSwitch(autoUpdateSwitch, autoUpdateRow, on, "نزّل التحديثات لوحدها")
    }

    fun autoUpdateEnabled() = autoUpdateOn

    fun onAutoUpdateToggle(cb: (Boolean) -> Unit) {
        autoUpdateSwitch.setOnCheckedChangeListener { _, on ->
            autoUpdateOn = on
            paintSwitch(autoUpdateSwitch, autoUpdateRow, on, "نزّل التحديثات لوحدها")
            cb(on)
        }
    }

    fun setDangerScreenEnabled(on: Boolean) {
        dangerOn = on
        dangerSwitch.setOnCheckedChangeListener(null)
        paintSwitch(dangerSwitch, dangerRow, on, "شاشة الخطر")
    }

    /** Automatic installer opening after a download: off by default, a separate consent from checking. */
    fun setAutoInstallEnabled(on: Boolean) {
        autoInstallOn = on
        autoInstallSwitch.setOnCheckedChangeListener(null)
        paintSwitch(autoInstallSwitch, autoInstallRow, on, "افتح المثبّت تلقائياً")
    }

    fun autoInstallEnabled() = autoInstallOn

    fun onAutoInstallToggle(cb: (Boolean) -> Unit) {
        autoInstallSwitch.setOnCheckedChangeListener { _, on ->
            autoInstallOn = on
            paintSwitch(autoInstallSwitch, autoInstallRow, on, "افتح المثبّت تلقائياً")
            cb(on)
        }
    }

    fun dangerScreenEnabled() = dangerOn

    fun onDangerScreenToggle(cb: (Boolean) -> Unit) {
        dangerSwitch.setOnCheckedChangeListener { _, on -> dangerOn = on; paintSwitch(dangerSwitch, dangerRow, on, "شاشة الخطر"); cb(on) }
    }

    private var chromeTarget = true
    private fun applyHeader(animate: Boolean) {
        val show = chrome.controlsVisible
        if (animate && show == chromeTarget) return
        chromeTarget = show
        for (view in listOf(topBar, topScrim, bottomScrim)) {
            view.animate().cancel()
            if (!animate) {
                view.alpha = if (show) 1f else 0f
                view.visibility = if (show) View.VISIBLE else View.GONE
            } else {
                if (show) view.visibility = View.VISIBLE
                view.animate().alpha(if (show) 1f else 0f).setDuration(250)
                    .withEndAction { if (!show) view.visibility = View.GONE }.start()
            }
        }
    }
    private fun closePanels() {
        if (warningField.hasFocus()) commitWarningText()
        // Hiding the panel or clearing focus must not fire the focus listener and save the same line twice.
        withoutWarningCommit {
            panel.visibility = View.GONE; chrome.settingsOpen = false; hideMenu()
            if (sheetClosable) hideSheet()
            if (distanceField.hasFocus()) { distanceField.clearFocus(); hideKeyboard() }
            if (warningField.hasFocus()) { warningField.clearFocus(); hideKeyboard() }
        }
    }
    fun showControls(show: Boolean, animate: Boolean = true) {
        chrome.controlsRequested = show
        if (!show) closePanels()
        applyHeader(animate)
        applyDock()
    }
    fun controlsVisible() = topBar.visibility == View.VISIBLE
    fun scrimsVisible() = topScrim.visibility == View.VISIBLE || bottomScrim.visibility == View.VISIBLE
    fun safetyScreenVisible() = offView.visibility == View.VISIBLE
    fun showNotice(t: String?) {
        notice.setTextIfChanged(t ?: "")
        notice.visibility = if (t == null) View.GONE else View.VISIBLE
    }
    fun lowLightShown() = lowLightChip.visibility == View.VISIBLE
    fun statusLine() = statusText.text.toString()

    fun setMode(m: Mode) {
        val on = round(TEAL, 26); val offBg = round(0x00000000, 26)
        // The tick and the filled pill both name the current mode, so colour is never the only clue.
        fun style(b: TextView, base: String, sel: Boolean) {
            b.background = if (sel) on else offBg
            b.setTextColor(if (sel) 0xFF06201C.toInt() else TEXT)
            b.setTextIfChanged(if (sel) "✓  $base" else base)
            b.contentDescription = if (sel) "$base، الوضع الحالي" else base
        }
        style(btnChild, "للأطفال فقط", m == Mode.CHILD_ONLY); style(btnAll, "للجميع", m == Mode.ALL)
    }

    private var offTarget = false
    private var dimTarget = 0f
    private fun setDangerPulse(active: Boolean, animate: Boolean) {
        if (!active) {
            dangerPulse?.cancel()
            dangerPulse = null
            offGlow.alpha = 0.45f
            return
        }
        if (!animate) {
            dangerPulse?.cancel()
            dangerPulse = null
            offGlow.alpha = 0.5f
            return
        }
        if (dangerPulse != null) return
        dangerPulse = ValueAnimator.ofFloat(0.22f, 0.58f).apply {
            duration = 3200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { offGlow.alpha = it.animatedValue as Float }
            start()
        }
    }

    fun render(s: UiState, animate: Boolean = true) {
        // The low-light switch is a real off switch: with it off the warning is not shown, and the
        // chrome does not believe a low-light alert is up either, so the bar folds and the status line
        // keeps reporting the distance instead of a warning he switched off.
        val lowLightActive = s.lowLight && lowLightOn
        chrome.update(s.off, s.dim, lowLightActive)
        if (s.off && !offTarget) closePanels()
        applyHeader(animate && !s.off)
        val d = if (s.off) 0f else s.dim
        if (d != dimTarget || !animate) {
            dimTarget = d
            dimView.animate().cancel()
            if (animate) dimView.animate().alpha(d).setDuration(260).start() else dimView.alpha = d
        }
        if (s.off != offTarget || !animate) {
            offTarget = s.off
            offView.animate().cancel()
            if (s.off) {
                // No fade-in: once unsafe is reported this must cover the video immediately.
                offView.visibility = View.VISIBLE
                offView.alpha = 1f
            } else if (animate && offView.visibility == View.VISIBLE) {
                offView.animate().alpha(0f).setDuration(300).withEndAction { offView.visibility = View.GONE }.start()
            } else { offView.alpha = 0f; offView.visibility = View.GONE }
        }
        val showDanger = s.off && s.danger
        if (showDanger != showingDangerScreen) {
            showingDangerScreen = showDanger
            offView.background = ColorDrawableCompat(if (showDanger) Color.BLACK else BG)
            if (showDanger) takeDangerExitFocus()
        }
        offContent.visibility = if (s.off && !showDanger) View.VISIBLE else View.GONE
        dangerContent.visibility = if (showDanger) View.VISIBLE else View.GONE
        // The danger screen keeps the display awake for exactly as long as it is showing.
        offView.keepScreenOn = showDanger
        applyDangerExitVisibility()
        setDangerPulse(showDanger, animate)
        val (txt, col) = when {
            s.off -> "قريب جدًا" to RED
            lowLightActive -> "الضوء واطي" to AMBER
            s.dim > 0f -> "ابعد شوية عن الشاشة" to AMBER
            else -> "المسافة آمنة" to TEAL
        }
        applyDock()
        lowLightChip.visibility = if (lowLightActive && !s.off) View.VISIBLE else View.GONE
        offDist.setTextIfChanged(if (s.off && s.cm != null) "≈ ${fmt(s.cm)} سم" else "")
        (statusCard.background as GradientDrawable).setStroke(dp(2), (col and 0x00FFFFFF) or 0x99000000.toInt())
        statusText.setTextIfChanged(txt)
        if (statusText.currentTextColor != col) statusText.setTextColor(col)
        val parts = ArrayList<String>()
        if (!s.hasFace) parts.add("مفيش وجه ظاهر") else {
            parts.add("تعتيم ${fmtPercent((d * 100).toInt().let { if (s.off) 100 else it })}")
            s.label?.let { parts.add(it) }
        }
        detailText.setTextIfChanged(parts.joinToString("   |   "))
        gauge.contentDescription = if (s.hasFace && s.cm != null)
            "المسافة المقدرة بين الوجه والشاشة حوالي ${fmt(s.cm)} سنتيمتر"
        else "لا يوجد وجه ظاهر أمام الكاميرا لعرض تقدير المسافة"
        gauge.color = col; gauge.progress = if (s.hasFace) s.closeness else 0f
        gauge.big = if (s.hasFace && s.cm != null) fmt(s.cm) else "--"; gauge.small = if (s.hasFace && s.cm != null) "سم" else ""
        gauge.invalidate()
    }
}

/** Tiny helper so the off screen can use a plain colour drawable. */
@Suppress("FunctionName")
private fun ColorDrawableCompat(c: Int) = android.graphics.drawable.ColorDrawable(c)

/**
 * The camera pipeline calls render() on every analyzed frame, and TextView.setText() posts an
 * accessibility content-changed event even when the text is unchanged. Skipping no-op writes keeps
 * the hierarchy reachable by uiautomator (which waits for an idle event stream) and avoids feeding
 * accessibility services identical content several times a second.
 */
private fun TextView.setTextIfChanged(value: CharSequence) {
    if (text?.toString() != value.toString()) text = value
}
