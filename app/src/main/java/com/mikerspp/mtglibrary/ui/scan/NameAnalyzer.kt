package com.mikerspp.mtglibrary.ui.scan

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs

object Guide {
    private const val CARD = 63f / 88f
    private const val BOX = 3f / 4f
    const val LEFT = 0.1f
    const val RIGHT = 0.9f
    val height = (RIGHT - LEFT) * BOX / CARD
    val top = (1f - height) / 2f
    val nameTop = top - 0.02f
    val nameBottom = top + height * 0.15f
    val nameLeft = LEFT
    val nameRight = LEFT + (RIGHT - LEFT) * 0.8f
}

class NameAnalyzer(private val onResult: (String?) -> Unit) : ImageAnalysis.Analyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) {
            proxy.close()
            return
        }
        val rotation = proxy.imageInfo.rotationDegrees
        val upright = rotation % 180 == 0
        val w = (if (upright) proxy.width else proxy.height).toFloat()
        val h = (if (upright) proxy.height else proxy.width).toFloat()
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { onResult(extractName(it, w, h)) }
            .addOnFailureListener { onResult(null) }
            .addOnCompleteListener { proxy.close() }
    }

    fun close() = recognizer.close()
}

private fun extractName(result: Text, w: Float, h: Float): String? {
    val words = result.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { el ->
        val box = el.boundingBox ?: return@mapNotNull null
        val cx = box.exactCenterX() / w
        val cy = box.exactCenterY() / h
        if (cx in Guide.nameLeft..Guide.nameRight && cy in Guide.nameTop..Guide.nameBottom) el.text to box else null
    }
    if (words.isEmpty()) return null
    val ref = words.maxBy { it.second.height() }.second
    val line = words
        .filter { abs(it.second.exactCenterY() - ref.exactCenterY()) < ref.height() * 0.7f }
        .sortedBy { it.second.left }
    return clean(line.joinToString(" ") { it.first })
}

private fun clean(raw: String): String? {
    val t = raw.replace(Regex("[^\\p{L}',\\- ]"), " ").replace(Regex("\\s+"), " ").trim()
    return if (t.count { it.isLetter() } >= 3) t else null
}

fun similarity(a: String, b: String): Double {
    val x = a.lowercase()
    val y = b.lowercase()
    if (x == y) return 1.0
    if (x.isEmpty() || y.isEmpty()) return 0.0
    val d = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        var prev = d[0]
        d[0] = i
        for (j in 1..y.length) {
            val tmp = d[j]
            d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (x[i - 1] == y[j - 1]) 0 else 1)
            prev = tmp
        }
    }
    return 1.0 - d[y.length].toDouble() / maxOf(x.length, y.length)
}
