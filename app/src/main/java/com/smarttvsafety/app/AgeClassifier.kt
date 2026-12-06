package com.smarttvsafety.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer
import kotlin.math.exp

/**
 * On-device age-group classifier (FairFace age model, 9 age buckets, 224x224 face crop).
 * childScore = P(0-2) + P(3-9) + 0.3 * P(10-19). Nothing leaves the device.
 */
class AgeClassifier(context: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String

    init {
        val bytes = context.assets.open("age_fairface_q4.onnx").use { it.readBytes() }
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        session = env.createSession(bytes, opts)
        inputName = session.inputNames.first()
    }

    fun close() { session.close() }

    fun childScore(face: Bitmap): Float {
        val s = Bitmap.createScaledBitmap(face, 224, 224, true)
        val px = IntArray(224 * 224); s.getPixels(px, 0, 224, 0, 0, 224, 224)
        val buf = preprocess(px)
        if (s !== face) s.recycle()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(buf), longArrayOf(1, 3, 224, 224)).use { t ->
            session.run(mapOf(inputName to t)).use { out ->
                @Suppress("UNCHECKED_CAST")
                val logits = (out[0].value as Array<FloatArray>)[0]
                return childScoreFromLogits(logits)
            }
        }
    }

    companion object {
        /** ARGB pixels of a 224x224 face crop -> CHW float tensor, normalised to -1..1. */
        fun preprocess(px: IntArray): FloatArray {
            val plane = 224 * 224
            val buf = FloatArray(3 * plane)
            for (i in 0 until plane) {
                val p = px[i]
                buf[i] = (((p shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
                buf[plane + i] = (((p shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
                buf[2 * plane + i] = ((p and 0xFF) / 255f - 0.5f) / 0.5f
            }
            return buf
        }

        /** Pure function so it can be unit tested. Buckets: 0-2, 3-9, 10-19, 20-29, ... */
        fun childScoreFromLogits(l: FloatArray): Float {
            val m = l.max(); val e = FloatArray(l.size) { exp(l[it] - m) }; val sum = e.sum()
            return (e[0] + e[1] + 0.3f * e[2]) / sum
        }
    }
}
