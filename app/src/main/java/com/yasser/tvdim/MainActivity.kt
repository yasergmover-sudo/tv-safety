package com.yasser.tvdim

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import android.graphics.Bitmap
import android.graphics.Matrix
import java.util.concurrent.Executors

/**
 * Plays a video full screen like a TV. The front camera is analysed ON THE DEVICE ONLY:
 * no preview, no image is saved or sent. Only one number (face width / image width) is used.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var video: VideoView
    private lateinit var dimView: View
    private lateinit var offView: TextView
    private lateinit var info: TextView
    private lateinit var controls: LinearLayout
    private val controller = ProximityController()
    private val executor = Executors.newSingleThreadExecutor()
    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder().enableTracking()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.1f).build()
        )
    }
    private val tracker = ScoreTracker()
    private var classifier: AgeClassifier? = null
    private var classifierError: String? = null
    @Volatile private var mode = Mode.ALL
    private lateinit var btnAll: Button
    private lateinit var btnChild: Button
    private var videoWasPlaying = true
    private var debug = true

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("tvdim", Context.MODE_PRIVATE)
        controller.sensitivity = prefs.getFloat("sens", 1f)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        video = VideoView(this)
        root.addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        dimView = View(this).apply { setBackgroundColor(Color.BLACK); alpha = 0f }
        root.addView(dimView, FrameLayout.LayoutParams(-1, -1))
        offView = TextView(this).apply {
            text = "الشاشة اتقفلت\nابعد عن الشاشة وهترجع تشتغل"
            setTextColor(Color.WHITE); textSize = 28f; gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK); visibility = View.GONE
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(offView, FrameLayout.LayoutParams(-1, -1))

        info = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; setBackgroundColor(0x88000000.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        root.addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xAA000000.toInt()); setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }
        mode = if (prefs.getString("mode", "all") == "child") Mode.CHILD_ONLY else Mode.ALL
        btnChild = btn("للأطفال فقط") { setMode(Mode.CHILD_ONLY) }
        btnAll = btn("للجميع") { setMode(Mode.ALL) }
        controls.addView(btnChild); controls.addView(btnAll)
        refreshModeButtons()
        controls.addView(btn("فيديو تجريبي") { playUri(demoUri()) })
        controls.addView(btn("اختار فيديو من التابلت") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "video/*" }, 7)
        })
        controls.addView(TextView(this).apply { text = "  الحساسية "; setTextColor(Color.WHITE) })
        val seek = SeekBar(this).apply {
            max = 100; progress = ((controller.sensitivity - 0.6f) / 1.0f * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) {
                    controller.sensitivity = ProximityController.clampSensitivity(0.6f + p / 100f)
                    prefs.edit().putFloat("sens", controller.sensitivity).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        controls.addView(seek, LinearLayout.LayoutParams(dp(180), -2))
        controls.addView(btn("إخفاء") { controls.visibility = View.GONE })
        root.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        // tap on the video (when dim controls are hidden) brings the bar back
        video.setOnClickListener { controls.visibility = View.VISIBLE }
        root.setOnClickListener { controls.visibility = View.VISIBLE }
        setContentView(root)

        video.setOnPreparedListener { it.isLooping = true }
        val saved = prefs.getString("uri", null)
        playUri(if (saved != null) Uri.parse(saved) else demoUri())

        if (mode == Mode.CHILD_ONLY) executor.execute { ensureClassifier() }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
    }

    private fun setMode(m: Mode) {
        mode = m
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit().putString("mode", if (m == Mode.CHILD_ONLY) "child" else "all").apply()
        controller.reset(); tracker.clear(); refreshModeButtons()
        if (m == Mode.CHILD_ONLY) ensureClassifier()
    }

    private fun refreshModeButtons() {
        btnChild.alpha = if (mode == Mode.CHILD_ONLY) 1f else 0.45f
        btnAll.alpha = if (mode == Mode.ALL) 1f else 0.45f
        btnChild.setTypeface(null, if (mode == Mode.CHILD_ONLY) Typeface.BOLD else Typeface.NORMAL)
        btnAll.setTypeface(null, if (mode == Mode.ALL) Typeface.BOLD else Typeface.NORMAL)
    }

    @Synchronized private fun ensureClassifier(): AgeClassifier? {
        if (classifier == null && classifierError == null) {
            try { classifier = AgeClassifier(this) } catch (e: Throwable) { classifierError = e.message ?: "error" }
        }
        return classifier
    }

    private fun demoUri() = Uri.parse("android.resource://$packageName/${R.raw.demo}")

    private fun playUri(u: Uri) {
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit().putString("uri", u.toString()).apply()
        try { video.setVideoURI(u); video.start() } catch (e: Exception) {
            Toast.makeText(this, "مش قادر أشغل الفيديو ده", Toast.LENGTH_LONG).show(); video.setVideoURI(demoUri()); video.start()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7 && resultCode == RESULT_OK && data?.data != null) {
            try { contentResolver.takePersistableUriPermission(data.data!!, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            playUri(data.data!!)
        }
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) startCamera()
        else info.text = "محتاج إذن الكاميرا عشان يعرف الطفل قرب قد إيه"
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(android.util.Size(640, 480)).build()
            analysis.setAnalyzer(executor) { proxy -> analyze(proxy) }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (e: Exception) { info.text = "الكاميرا الأمامية مش شغالة: ${e.message}" }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        val rot = proxy.imageInfo.rotationDegrees
        val uprightW = if (rot % 180 == 0) proxy.width else proxy.height
        val input = InputImage.fromMediaImage(media, rot)
        detector.process(input)
            .addOnSuccessListener(executor) { faces ->
                val now = System.currentTimeMillis()
                val m = mode
                var upright: Bitmap? = null
                val obs = ArrayList<FaceObs>()
                var label: String? = null
                val sorted = faces.sortedByDescending { it.boundingBox.width() }
                var classifiedThisFrame = false
                for ((idx, f) in sorted.withIndex()) {
                    val frac = f.boundingBox.width().toFloat() / uprightW
                    val id = f.trackingId ?: (-1 - idx)
                    tracker.seen(id, now)
                    if (m == Mode.CHILD_ONLY && !classifiedThisFrame && frac >= 0.10f && tracker.due(id, now)) {
                        val clf = ensureClassifier()
                        if (clf != null) {
                            try {
                                if (upright == null) upright = uprightBitmap(proxy, rot)
                                val crop = cropFace(upright, f.boundingBox)
                                if (crop != null) { tracker.add(id, clf.childScore(crop), now); crop.recycle() }
                                classifiedThisFrame = true
                            } catch (e: Throwable) { classifierError = e.message ?: "error" }
                        }
                    }
                    obs.add(FaceObs(id, frac, if (m == Mode.CHILD_ONLY) tracker.mean(id) else null))
                }
                tracker.prune(now)
                if (m == Mode.CHILD_ONLY && obs.isNotEmpty()) {
                    val b = obs.first()
                    label = when {
                        classifierError != null -> "الموديل مش شغال"
                        b.childScore == null -> "بيحلل…"
                        ModeSelector.isChild(b.childScore) -> "طفل (%d%%)".format((b.childScore * 100).toInt())
                        else -> "كبير (%d%%)".format(((1 - b.childScore) * 100).toInt())
                    }
                }
                val frac = ModeSelector.pick(m, obs)
                val st = controller.update(frac, now)
                val shown = obs.firstOrNull()?.fraction
                runOnUiThread { render(st, shown, label) }
            }
            .addOnCompleteListener(executor) { proxy.close() } // frame is dropped here, never stored
    }

    private fun uprightBitmap(proxy: ImageProxy, rot: Int): Bitmap {
        val bmp = proxy.toBitmap()
        if (rot == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
    }

    private fun cropFace(src: Bitmap, box: android.graphics.Rect): Bitmap? {
        val mx = (box.width() * 0.1f).toInt(); val my = (box.height() * 0.1f).toInt()
        val l = (box.left - mx).coerceAtLeast(0); val t = (box.top - my).coerceAtLeast(0)
        val r = (box.right + mx).coerceAtMost(src.width); val b = (box.bottom + my).coerceAtMost(src.height)
        if (r - l < 16 || b - t < 16) return null
        return Bitmap.createBitmap(src, l, t, r - l, b - t)
    }

    private fun render(st: DimState, frac: Float?, label: String?) {
        dimView.alpha = if (st.off) 1f else st.dim
        if (st.off && offView.visibility != View.VISIBLE) {
            videoWasPlaying = video.isPlaying; video.pause(); offView.visibility = View.VISIBLE
        } else if (!st.off && offView.visibility == View.VISIBLE) {
            offView.visibility = View.GONE; if (videoWasPlaying) video.start()
        }
        info.text = if (!debug) "" else if (frac == null) "مفيش وجه ظاهر" else
            "قرب تقريبي: %d سم (تقدير)  |  تعتيم: %d%%".format(
                ProximityController.estimateCm(frac).toInt(), (dimView.alpha * 100).toInt()) + (if (label != null) "  |  $label" else "")
    }

    override fun onDestroy() { super.onDestroy(); executor.shutdown(); detector.close(); try { classifier?.close() } catch (_: Throwable) {} }
}
