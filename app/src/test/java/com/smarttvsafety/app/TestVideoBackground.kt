package com.smarttvsafety.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View

/**
 * A stable illustrative video frame for Paparazzi only.
 *
 * The production VideoView renders a video surface, which Paparazzi cannot capture reliably.
 * This small Canvas scene gives screenshot tests a consistent video-like background without
 * relying on BitmapFactory, device video codecs, camera input, or network assets.
 */
internal object TestVideoBackground {
    fun view(context: Context, darken: Boolean = false): View = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width == 0 || height == 0) return

            canvas.save()
            canvas.scale(width / 1280f, height / 720f)

            // Sky
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                0f, 0f, 0f, 720f,
                intArrayOf(0xFF75C7E7.toInt(), 0xFFB9E6E3.toInt(), 0xFFF2E8C7.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, 1280f, 720f, paint)
            paint.shader = null

            // Soft sun and distant clouds
            paint.color = 0xFFFFE6A1.toInt()
            canvas.drawCircle(1040f, 150f, 66f, paint)
            paint.color = 0xBFFFFFFF.toInt()
            canvas.drawOval(175f, 120f, 365f, 180f, paint)
            canvas.drawOval(240f, 92f, 420f, 168f, paint)
            canvas.drawOval(330f, 122f, 475f, 177f, paint)
            canvas.drawOval(760f, 205f, 910f, 253f, paint)
            canvas.drawOval(820f, 182f, 960f, 246f, paint)
            canvas.drawOval(905f, 208f, 1035f, 253f, paint)

            // Distant hills
            paint.color = 0xFF91C5A0.toInt()
            val farHill = Path().apply {
                moveTo(0f, 420f)
                cubicTo(210f, 270f, 380f, 330f, 545f, 415f)
                cubicTo(735f, 300f, 925f, 290f, 1280f, 415f)
                lineTo(1280f, 720f)
                lineTo(0f, 720f)
                close()
            }
            canvas.drawPath(farHill, paint)

            // Foreground meadow
            paint.shader = LinearGradient(
                0f, 430f, 0f, 720f,
                intArrayOf(0xFF67A875.toInt(), 0xFF367C59.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
            val meadow = Path().apply {
                moveTo(0f, 510f)
                cubicTo(255f, 425f, 430f, 495f, 640f, 470f)
                cubicTo(900f, 420f, 1050f, 490f, 1280f, 455f)
                lineTo(1280f, 720f)
                lineTo(0f, 720f)
                close()
            }
            canvas.drawPath(meadow, paint)
            paint.shader = null

            // A stylised tree on the left
            paint.color = 0xFF80583D.toInt()
            canvas.drawRoundRect(112f, 310f, 158f, 635f, 18f, 18f, paint)
            paint.color = 0xFF2F7654.toInt()
            canvas.drawCircle(135f, 275f, 112f, paint)
            paint.color = 0xFF438E61.toInt()
            canvas.drawCircle(72f, 335f, 72f, paint)
            canvas.drawCircle(196f, 345f, 74f, paint)
            paint.color = 0xFF75AE70.toInt()
            canvas.drawCircle(92f, 225f, 44f, paint)
            canvas.drawCircle(176f, 236f, 48f, paint)

            // Fox body and tail
            paint.color = 0xFFE77C3B.toInt()
            canvas.drawOval(560f, 425f, 905f, 645f, paint)
            val tail = Path().apply {
                moveTo(805f, 518f)
                cubicTo(940f, 475f, 1015f, 555f, 970f, 625f)
                cubicTo(930f, 675f, 860f, 630f, 862f, 588f)
                cubicTo(895f, 610f, 925f, 588f, 911f, 560f)
                close()
            }
            canvas.drawPath(tail, paint)
            paint.color = 0xFFFFF2DC.toInt()
            canvas.drawOval(890f, 555f, 971f, 638f, paint)

            // Fox head, ears and cheeks
            paint.color = 0xFFE77C3B.toInt()
            val leftEar = Path().apply {
                moveTo(644f, 315f); lineTo(658f, 215f); lineTo(724f, 297f); close()
            }
            val rightEar = Path().apply {
                moveTo(788f, 294f); lineTo(862f, 215f); lineTo(868f, 330f); close()
            }
            canvas.drawPath(leftEar, paint)
            canvas.drawPath(rightEar, paint)
            canvas.drawOval(625f, 270f, 887f, 520f, paint)
            paint.color = 0xFFFFF2DC.toInt()
            canvas.drawOval(680f, 380f, 832f, 506f, paint)
            canvas.drawOval(745f, 390f, 850f, 492f, paint)

            // Eyes, nose and smile
            paint.color = 0xFF263B35.toInt()
            canvas.drawCircle(704f, 390f, 9f, paint)
            canvas.drawCircle(814f, 390f, 9f, paint)
            canvas.drawCircle(760f, 449f, 10f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            val smile = Path().apply {
                moveTo(760f, 459f); cubicTo(746f, 482f, 725f, 480f, 714f, 466f)
                moveTo(760f, 459f); cubicTo(775f, 482f, 796f, 480f, 807f, 466f)
            }
            canvas.drawPath(smile, paint)
            paint.style = Paint.Style.FILL

            // A small blue bird
            paint.color = 0xFF2D91B6.toInt()
            canvas.drawOval(1010f, 365f, 1125f, 472f, paint)
            paint.color = 0xFF60C4CF.toInt()
            canvas.drawCircle(1091f, 358f, 48f, paint)
            paint.color = 0xFFFFE5A5.toInt()
            val beak = Path().apply {
                moveTo(1130f, 360f); lineTo(1170f, 376f); lineTo(1130f, 390f); close()
            }
            canvas.drawPath(beak, paint)
            paint.color = 0xFF1F3942.toInt()
            canvas.drawCircle(1103f, 350f, 6f, paint)

            // Small flowers in the foreground
            paint.color = 0xFFFFE6A1.toInt()
            for (x in listOf(285f, 420f, 1010f, 1150f)) {
                canvas.drawCircle(x, 620f + (x % 2) * 20f, 7f, paint)
                canvas.drawCircle(x - 9f, 620f + (x % 2) * 20f, 5f, paint)
                canvas.drawCircle(x + 9f, 620f + (x % 2) * 20f, 5f, paint)
            }

            if (darken) canvas.drawColor(0xA6000000.toInt())
            canvas.restore()
        }
    }
}
