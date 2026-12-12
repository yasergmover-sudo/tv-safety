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
        canvas.restore()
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
