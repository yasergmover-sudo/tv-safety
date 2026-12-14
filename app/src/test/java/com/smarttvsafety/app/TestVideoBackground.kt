package com.smarttvsafety.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

/**
 * Stable video-frame stand-in for Paparazzi only.
 *
 * The production VideoView renders a video surface, which Paparazzi cannot capture reliably.
 * Use a bundled illustrative still so screenshots show the real UI over a meaningful video image.
 */
internal object TestVideoBackground {
    private val frame: Bitmap by lazy {
        val candidates = listOf(
            File("src/test/resources/illustrative_video_frame.png"),
            File("app/src/test/resources/illustrative_video_frame.png")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Missing Paparazzi video frame. Checked: ${candidates.joinToString()}")
        requireNotNull(BitmapFactory.decodeFile(file.absolutePath)) {
            "Could not decode Paparazzi video frame: ${file.absolutePath}"
        }
    }

    fun view(context: Context, darken: Boolean = false): View = FrameLayout(context).apply {
        addView(
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(frame)
                isClickable = false
                isFocusable = false
            },
            FrameLayout.LayoutParams(-1, -1)
        )
        if (darken) {
            addView(
                View(context).apply { setBackgroundColor(0xB805070C.toInt()) },
                FrameLayout.LayoutParams(-1, -1)
            )
        }
    }
}
