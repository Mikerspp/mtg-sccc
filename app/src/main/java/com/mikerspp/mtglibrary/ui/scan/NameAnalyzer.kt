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
    val setTop = top + height * 0.89f
    val setBottom = top + height + 0.03f
    val setLeft = LEFT - 0.02f
    val setRight = LEFT + (RIGHT - LEFT) * 0.6f
}

data class Collector(val set: String, val number: String, val lang: String?)

data class ScanRead(val name: String?, val collector: Collector?)

class NameAnalyzer(private val onResult: (ScanRead?) -> Unit) : ImageAnalysis.Analyzer {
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
            .addOnSuccessListener { onResult(read(it, w, h)) }
            .addOnFailureListener { onResult(null) }
            .addOnCompleteListener { proxy.close() }
    }

    fun close() = recognizer.close()
}

private fun read(result: Text, w: Float, h: Float): ScanRead {
    val lines = result.textBlocks.flatMap { it.lines }
    val name = extractName(lines.flatMap { it.elements }, w, h)
    val setLines = lines.filter { line ->
        val box = line.boundingBox ?: return@filter false
        val cx = box.exactCenterX() / w
        val cy = box.exactCenterY() / h
        cy in Guide.setTop..Guide.setBottom && box.left / w < Guide.setRight && cx > Guide.setLeft
    }.sortedBy { it.boundingBox?.top ?: 0 }.map { it.text }
    return ScanRead(name, parseCollectorLine(setLines))
}

private fun extractName(elements: List<Text.Element>, w: Float, h: Float): String? {
    val words = elements.mapNotNull { el ->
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

private val LANGS = mapOf(
    "EN" to "en", "ES" to "es", "FR" to "fr", "DE" to "de", "IT" to "it", "PT" to "pt", "JP" to "ja", "JA" to "ja",
    "KO" to "ko", "RU" to "ru", "CS" to "zhs", "CT" to "zht", "PH" to "ph",
)

private val SET_LANG = Regex("\\b([A-Z0-9]{3,5})\\s*[•·*.,+\\-]?\\s*(EN|ES|FR|DE|IT|PT|JP|JA|KO|RU|CS|CT|PH)\\b")
private val NUMBER_SLASH = Regex("\\b(\\d{1,4})\\s*/\\s*\\d{1,4}\\b")
private val NUMBER_PLAIN = Regex("\\b(\\d{1,4})\\b")

internal fun parseCollectorLine(lines: List<String>): Collector? {
    if (lines.isEmpty()) return null
    val text = lines.joinToString(" ").uppercase()
    val setMatch = SET_LANG.findAll(text).firstOrNull { m -> m.groupValues[1].any { it.isLetter() } } ?: return null
    val set = setMatch.groupValues[1]
    val withoutSet = text.removeRange(setMatch.range)
    val number = (NUMBER_SLASH.find(withoutSet) ?: NUMBER_PLAIN.find(withoutSet))?.groupValues?.get(1) ?: return null
    return Collector(set.lowercase(), number.trimStart('0').ifEmpty { "0" }, LANGS[setMatch.groupValues[2]])
}
