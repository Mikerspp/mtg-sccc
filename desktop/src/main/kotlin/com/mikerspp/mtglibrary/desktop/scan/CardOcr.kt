package com.mikerspp.mtglibrary.desktop.scan

import com.mikerspp.mtglibrary.data.Collector
import com.mikerspp.mtglibrary.data.USER_AGENT
import com.mikerspp.mtglibrary.data.cleanScanName
import com.mikerspp.mtglibrary.data.parseCollectorLine
import net.sourceforge.tess4j.ITessAPI
import net.sourceforge.tess4j.ITessAPI.TessPageIteratorLevel
import net.sourceforge.tess4j.TessAPI
import net.sourceforge.tess4j.util.LoadLibs
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.IntBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TESSDATA_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata"

data class ScanRead(val name: String?, val collector: Collector?)

object Guide {
    const val CARD = 63f / 88f

    fun card(w: Int, h: Int): Rectangle {
        var ch = h * 0.86f
        var cw = ch * CARD
        if (cw > w * 0.9f) {
            cw = w * 0.9f
            ch = cw / CARD
        }
        return Rectangle(((w - cw) / 2).roundToInt(), ((h - ch) / 2).roundToInt(), cw.roundToInt(), ch.roundToInt())
    }

    fun name(c: Rectangle) = Rectangle(c.x, c.y - (c.height * 0.04f).roundToInt(), c.width, (c.height * 0.24f).roundToInt())

    fun collector(c: Rectangle) = Rectangle(
        c.x - (c.width * 0.05f).roundToInt(),
        c.y + (c.height * 0.86f).roundToInt(),
        (c.width * 0.65f).roundToInt(),
        (c.height * 0.17f).roundToInt(),
    )
}

fun ensureTessData(dir: File): File {
    val target = File(dir, "eng.traineddata")
    if (target.length() > 1_000_000) return dir
    dir.mkdirs()
    val tmp = File(dir, "eng.traineddata.part")
    val conn = URL(TESSDATA_URL).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        if (conn.responseCode != 200) throw IllegalStateException("Download failed (${conn.responseCode})")
        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
    } finally {
        conn.disconnect()
    }
    if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
    }
    return dir
}

private data class OcrWord(val text: String, val conf: Float, val box: Rectangle)

class CardOcr(dataDir: File) {
    private val api: TessAPI = LoadLibs.getTessAPIInstance()
    private val handle: ITessAPI.TessBaseAPI = api.TessBaseAPICreate()

    init {
        if (api.TessBaseAPIInit3(handle, dataDir.absolutePath, "eng") != 0) {
            api.TessBaseAPIDelete(handle)
            throw IllegalStateException("Text reader failed to start")
        }
    }

    fun close() {
        api.TessBaseAPIEnd(handle)
        api.TessBaseAPIDelete(handle)
    }

    fun read(frame: BufferedImage): ScanRead {
        val card = Guide.card(frame.width, frame.height)
        return ScanRead(readName(frame, Guide.name(card)), readCollector(frame, Guide.collector(card)))
    }

    private fun setImage(img: BufferedImage, psm: Int) {
        val bytes = (img.raster.dataBuffer as DataBufferByte).data
        val buf = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.flip() }
        api.TessBaseAPISetPageSegMode(handle, psm)
        api.TessBaseAPISetImage(handle, buf, img.width, img.height, 1, img.width)
        api.TessBaseAPISetSourceResolution(handle, 300)
    }

    private fun words(img: BufferedImage, psm: Int): List<OcrWord> {
        setImage(img, psm)
        if (api.TessBaseAPIRecognize(handle, null) != 0) return emptyList()
        val out = ArrayList<OcrWord>()
        val ri = api.TessBaseAPIGetIterator(handle) ?: return out
        val pi = api.TessResultIteratorGetPageIterator(ri)
        val l = IntBuffer.allocate(1)
        val t = IntBuffer.allocate(1)
        val r = IntBuffer.allocate(1)
        val b = IntBuffer.allocate(1)
        val level = TessPageIteratorLevel.RIL_WORD
        api.TessPageIteratorBegin(pi)
        do {
            val ptr = api.TessResultIteratorGetUTF8Text(ri, level) ?: continue
            val text = ptr.getString(0, "UTF-8")
            api.TessDeleteText(ptr)
            val conf = api.TessResultIteratorConfidence(ri, level)
            api.TessPageIteratorBoundingBox(pi, level, l, t, r, b)
            out.add(OcrWord(text.trim(), conf, Rectangle(l[0], t[0], r[0] - l[0], b[0] - t[0])))
        } while (api.TessPageIteratorNext(pi, level) == ITessAPI.TRUE)
        api.TessResultIteratorDelete(ri)
        api.TessBaseAPIClear(handle)
        return out
    }

    private fun readName(frame: BufferedImage, band: Rectangle): String? {
        val img = prepare(frame, band, 160) ?: return null
        return listOfNotNull(nameIn(binarize(img)), nameIn(binarize(invert(img)))).maxByOrNull { it.second }?.first
    }

    private fun nameIn(img: BufferedImage): Pair<String, Float>? {
        val found = words(img, 6).filter { it.conf >= 40 && it.text.any { c -> c.isLetter() } }
        val ref = found.filter { w -> w.text.count { it.isLetter() } >= 3 }.maxByOrNull { it.box.height } ?: return null
        val h = ref.box.height
        val row = found
            .filter { abs(it.box.centerY - ref.box.centerY) < h * 0.6 && it.box.height > h * 0.6 }
            .sortedBy { it.box.x }
        val at = row.indexOf(ref)
        var from = at
        while (from > 0 && row[from].box.x - row[from - 1].box.let { it.x + it.width } < h * 1.2) from--
        var to = at
        while (to < row.lastIndex && row[to + 1].box.x - row[to].box.let { it.x + it.width } < h * 1.2) to++
        val line = row.subList(from, to + 1).toMutableList()
        while (line.size > 1 && line.last().text.count { it.isLetter() } <= 1) line.removeAt(line.lastIndex)
        while (line.size > 1 && line.first().text.count { it.isLetter() } <= 1 && line.first().text != "A") line.removeAt(0)
        val name = cleanScanName(line.joinToString(" ") { it.text }) ?: return null
        return name to line.sumOf { w -> (w.conf * w.text.count { it.isLetter() }).toDouble() }.toFloat()
    }

    private fun readCollector(frame: BufferedImage, band: Rectangle): Collector? {
        val img = prepare(frame, band, 280) ?: return null
        return collectorIn(invert(img)) ?: collectorIn(img) ?: collectorIn(binarize(invert(img)))
    }

    private fun collectorIn(img: BufferedImage): Collector? {
        setImage(img, 6)
        val ptr = api.TessBaseAPIGetUTF8Text(handle) ?: return null
        val text = ptr.getString(0, "UTF-8")
        api.TessDeleteText(ptr)
        api.TessBaseAPIClear(handle)
        return parseCollectorLine(text.lines().filter { it.isNotBlank() })
    }
}

fun prepare(src: BufferedImage, r: Rectangle, height: Int): BufferedImage? {
    val box = r.intersection(Rectangle(0, 0, src.width, src.height))
    if (box.width < 8 || box.height < 8) return null
    val scale = height.toDouble() / box.height
    val w = (box.width * scale).roundToInt()
    val out = BufferedImage(w, height, BufferedImage.TYPE_BYTE_GRAY)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.drawImage(src, 0, 0, w, height, box.x, box.y, box.x + box.width, box.y + box.height, null)
    g.dispose()
    return out
}

fun binarize(img: BufferedImage, radius: Int = img.height / 6, offset: Int = 14): BufferedImage {
    val w = img.width
    val h = img.height
    val px = IntArray(w * h)
    img.raster.getPixels(0, 0, w, h, px)
    val sum = LongArray((w + 1) * (h + 1))
    for (y in 0 until h) {
        var row = 0L
        for (x in 0 until w) {
            row += px[y * w + x]
            sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row
        }
    }
    val out = IntArray(w * h)
    for (y in 0 until h) {
        val y0 = maxOf(0, y - radius)
        val y1 = minOf(h, y + radius + 1)
        for (x in 0 until w) {
            val x0 = maxOf(0, x - radius)
            val x1 = minOf(w, x + radius + 1)
            val total = sum[y1 * (w + 1) + x1] - sum[y0 * (w + 1) + x1] - sum[y1 * (w + 1) + x0] + sum[y0 * (w + 1) + x0]
            val mean = total / ((x1 - x0) * (y1 - y0))
            out[y * w + x] = if (px[y * w + x] < mean - offset) 0 else 255
        }
    }
    val res = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
    res.raster.setPixels(0, 0, w, h, out)
    return res
}

fun invert(img: BufferedImage): BufferedImage {
    val out = BufferedImage(img.width, img.height, BufferedImage.TYPE_BYTE_GRAY)
    val px = IntArray(img.width * img.height)
    img.raster.getPixels(0, 0, img.width, img.height, px)
    for (i in px.indices) px[i] = 255 - px[i]
    out.raster.setPixels(0, 0, img.width, img.height, px)
    return out
}
