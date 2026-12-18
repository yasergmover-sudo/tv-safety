package com.smarttvsafety.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Renders the REAL ScreenUi frame by frame, driven by the REAL ProximityController and ModeSelector (a simulation, not a device recording). */
class DemoVideoTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1280, screenHeight = 800, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    /** Placeholder "video": moving colourful shapes. */
    class FakeVideo(ctx: Context) : View(ctx) {
        var t = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            c.drawColor(0xFF1E3A8A.toInt())
            p.color = 0xFF2563EB.toInt(); c.drawRect(0f, height * 0.62f, width.toFloat(), height.toFloat(), p)
            p.color = 0xFFFDE047.toInt(); c.drawCircle(width * 0.85f, height * 0.18f, height * 0.09f, p)
            val cols = intArrayOf(0xFFF97316.toInt(), 0xFF22C55E.toInt(), 0xFFEC4899.toInt(), 0xFFA855F7.toInt())
            for (i in 0 until 4) {
                val x = ((t * 90f + i * width / 4f) % (width + 200f)) - 100f
                val y = height * 0.5f + Math.sin((t * 2f + i).toDouble()).toFloat() * height * 0.12f
                p.color = cols[i]; c.drawCircle(x, y, height * 0.07f + i * 6, p)
            }
        }
    }

    @Test fun demo() {
        // Deliberate local video exports only. The generated frames are not golden fixtures.
        assumeTrue(System.getenv("TV_SAFETY_RENDER_DEMO") == "1")
        val ctx = paparazzi.context.withRtlSupport()
        val video = FakeVideo(ctx)
        val ui = ScreenUi(ctx, video)
        val note = TextView(ctx).apply {
            text = "محاكاة للواجهة الحقيقية، مش تسجيل من جهاز"; textSize = 13f; setTextColor(0xFFE2E8F0.toInt()); setBackgroundColor(0xCC000000.toInt())
            setPadding(24, 10, 24, 10); layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val caption = TextView(ctx).apply {
            textSize = 20f; setTextColor(Color.WHITE); setBackgroundColor(0xFF0B1020.toInt()); setPadding(30, 14, 30, 14)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        ui.root.addView(note, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        ui.root.addView(caption, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 150 })

        val ctrl = ProximityController()
        var mode = Mode.ALL
        var panel = false
        var panelOpened = false
        val fps = 8; val total = 30 * fps
        fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k.coerceIn(0f, 1f)
        for (f in 0 until total) {
            val t = f / fps.toFloat()
            // timeline: (face fraction, who, caption)
            var frac: Float; var score: Float? = null; var cap: String
            when {
                t < 4 -> { frac = 0.15f; cap = "١) مسافة آمنة: الشاشة عادية" }
                t < 12 -> { frac = lerp(0.15f, 0.58f, (t - 4) / 7f); cap = "٢) الوجه بيقرب: التعتيم بيزيد تدريجيا" }
                t < 15 -> { frac = 0.62f; cap = "٣) قريب جدا: الشاشة بتتقفل" }
                t < 18 -> { frac = lerp(0.62f, 0.15f, (t - 15) / 2f); cap = "٤) بيبعد: الشاشة بترجع" }
                t < 20 -> { frac = 0.15f; cap = "٥) نغيّر الوضع لـ: للأطفال فقط" }
                t < 24 -> { frac = if (t < 21) 0.15f else 0.62f; score = 0.03f; cap = "٦) وضع الأطفال: شخص كبير قرب، مفيش تعتيم" }
                t < 28 -> { frac = if (t < 25) 0.15f else lerp(0.15f, 0.62f, (t - 25) / 3f); score = 0.9f; cap = "٧) وضع الأطفال: طفل قرب، بيعتّم وبيقفل" }
                else -> { frac = 0.15f; cap = "٨) الإعدادات: الحساسية واختيار الفيديو" }
            }
            if (t >= 18 && mode == Mode.ALL) { mode = Mode.CHILD_ONLY; ctrl.reset() }
            if (t >= 28 && !panelOpened) { panel = true; panelOpened = true }
            if (t < 18) mode = Mode.ALL
            val faces = listOf(FaceObs(1, frac, if (mode == Mode.CHILD_ONLY) score else null))
            val st = ctrl.update(ModeSelector.pick(mode, faces), (f * 1000L / fps) + 1000L)
            val label = if (mode == Mode.CHILD_ONLY) { if (ModeSelector.isChild(score)) "طفل ${fmtPercent(((score ?: 0.9f) * 100).toInt())}" else "كبير ${fmtPercent(97)}" } else null
            video.t = t
            ui.setMode(mode)
            ui.render(UiState(dim = st.dim, off = st.off, cm = ProximityController.estimateCm(frac).toInt(), hasFace = true, label = label,
                closeness = ctrl.closeness(st.smoothed).coerceIn(0f, 1f)), animate = false)
            if (panel) { ui.onSettingsToggle(); panel = false }
            caption.text = cap
            paparazzi.snapshot(ui.root, "f%03d".format(f))
        }
    }
}
