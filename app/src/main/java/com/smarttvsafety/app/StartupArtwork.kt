package com.smarttvsafety.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min

/** A disposable local overlay. It owns no camera, permission, video or lifecycle callbacks. */
internal class StartupArtwork(context: Context) : View(context) {
    private val plate = BitmapFactory.decodeResource(resources, R.drawable.intro_plate)
    private val mask = BitmapFactory.decodeResource(resources, R.drawable.intro_wordmark_mask)
    private val bounds = RectF(0f, 0f, 1920f, 1080f)
    private val letters = RectF(425f, 455f, 1500f, 611f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val star = Path()
    /** Shown below the logo after 800 ms, so a slow start never looks like a frozen app. */
    private val waitText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 32f
        color = 0xFF5EEAD4.toInt()
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val waitLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val waitTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x33FFFFFF }
    private var waitLayout: StaticLayout? = null
    private val waitTextValue = "بنجهّز الكاميرا…"
    internal fun waitingVisible(): Boolean = ms >= WAIT_MS
    companion object { const val WAIT_MS = 800f }
    private var timeline: ValueAnimator? = null
    private var ms = 0f
    internal fun setPreviewTime(ms: Float) { this.ms = ms; invalidate() }
    var onDismiss: (() -> Unit)? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        elevation = 32f * resources.displayMetrics.density
    }

    fun start() {
        timeline = ValueAnimator.ofFloat(0f, 5950f).apply {
            duration = 5950L
            interpolator = LinearInterpolator()
            addUpdateListener {
                ms = it.animatedValue as Float
                if (ms >= 5950f) onDismiss?.invoke() else invalidate()
            }
            start()
        }
        if (!ValueAnimator.areAnimatorsEnabled()) onDismiss?.invoke()
    }

    // Taps skip decoration; they never reach buttons underneath until the next gesture.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        onDismiss?.invoke()
        return true
    }

    override fun onDetachedFromWindow() {
        timeline?.cancel()
        timeline = null
        super.onDetachedFromWindow()
    }

    private fun ease(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val scale = min(width / 1920f, height / 1080f)
        if (scale <= 0f) return
        val opacity = (ease((ms - 160f) / 510f) * (1f - ease((ms - 5490f) / 380f)) * 255f).toInt()
        if (opacity == 0) return
        canvas.save()
        canvas.translate((width - 1920f * scale) / 2f, (height - 1080f * scale) / 2f)
        canvas.scale(scale, scale)
        paint.alpha = opacity
        canvas.drawBitmap(plate, null, bounds, paint)
        paint.alpha = 255
        if (ms in 670f..2270f) drawSweep(canvas, (ms - 670f) / 1600f)
        if (ms in 2270f..3030f) drawStar(canvas, (ms - 2270f) / 760f)
        if (ms >= WAIT_MS) drawWaiting(canvas)
        canvas.restore()
    }

    /** A quiet teal label and a thin line that fills as the start-up runs. */
    private fun drawWaiting(c: Canvas) {
        val shown = ease((ms - WAIT_MS) / 280f) * (1f - ease((ms - 5490f) / 380f))
        if (shown <= 0f) return
        val a = (shown * 255f).toInt()
        val layout = waitLayout ?: StaticLayout.Builder
            .obtain(waitTextValue, 0, waitTextValue.length, waitText, 700)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
            .also { waitLayout = it }
        waitText.alpha = a
        c.save()
        c.translate(610f, 790f)
        layout.draw(c)
        c.restore()
        val fraction = ((ms - WAIT_MS) / (5950f - WAIT_MS)).coerceIn(0f, 1f)
        waitTrack.alpha = (a * 0.22f).toInt()
        c.drawRoundRect(RectF(760f, 884f, 1160f, 892f), 4f, 4f, waitTrack)
        waitLine.color = 0xFF5EEAD4.toInt()
        waitLine.alpha = a
        c.drawRoundRect(RectF(760f, 884f, 760f + 400f * fraction, 892f), 4f, 4f, waitLine)
    }

    private fun drawSweep(c: Canvas, progress: Float) {
        val x = 300f + 1330f * progress
        paint.shader = LinearGradient(x - 190f, 463f, x + 115f, 582f,
            intArrayOf(0x00714728, 0x886A421F.toInt(), 0xEDFFFFFF.toInt(), Color.WHITE, 0x00FFFFFF),
            floatArrayOf(0f, 0.27f, 0.46f, 0.68f, 1f), Shader.TileMode.CLAMP)
        val save = c.saveLayer(letters, null)
        c.drawRect(letters, paint)
        c.drawBitmap(mask, null, letters, cut)
        c.restoreToCount(save)
        paint.shader = null
    }

    private fun drawStar(c: Canvas, progress: Float) {
        val alpha = ease(progress / .18f) * (1f - ease((progress - .57f) / .43f))
        if (alpha <= 0f) return
        val size = ease(progress / .18f) * (1f - .72f * ease((progress - .56f) / .44f))
        val x = 1486f
        val y = 506f
        c.save()
        c.translate(x, y)
        c.scale(size, size)
        paint.color = 0x32FFE1A8
        paint.alpha = (alpha * 25f).toInt()
        c.drawCircle(0f, 0f, 13f, paint)
        star.reset()
        star.moveTo(0f, -57f); star.lineTo(4f, -4f); star.lineTo(36f, 0f); star.lineTo(4f, 4f)
        star.lineTo(0f, 44f); star.lineTo(-4f, 4f); star.lineTo(-34f, 0f); star.lineTo(-4f, -4f)
        star.close()
        paint.color = 0xFFFFF4DC.toInt()
        paint.alpha = (alpha * 255f).toInt()
        c.drawPath(star, paint)
        paint.alpha = 255
        c.restore()
    }
}
