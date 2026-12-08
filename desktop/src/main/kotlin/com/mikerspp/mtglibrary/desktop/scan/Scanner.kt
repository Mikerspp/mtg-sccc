package com.mikerspp.mtglibrary.desktop.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.similarity
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.openpnp.capture.CaptureFormat
import org.openpnp.capture.CaptureStream
import org.openpnp.capture.OpenPnpCapture
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.Executors

private data class ScanAction(val card: CardEntity, val exact: Boolean, val library: Int, val deck: String?, val foil: Boolean)

private fun daemon(name: String) = Executors.newSingleThreadExecutor { r -> Thread(r, name).apply { isDaemon = true } }.asCoroutineDispatcher()

class Scanner(private val repo: DesktopRepository, private val dir: File, private val scope: CoroutineScope) {
    var cameras by mutableStateOf<List<String>>(emptyList())
        private set
    var camera by mutableIntStateOf(0)
    var running by mutableStateOf(false)
        private set
    var preview by mutableStateOf<ImageBitmap?>(null)
        private set
    var status by mutableStateOf("Pick a camera and press Start.")
        private set
    var target by mutableStateOf<String?>(null)
    var auto by mutableStateOf(true)
    var foil by mutableStateOf(false)
    var pending by mutableStateOf<Pair<CardEntity, Boolean>?>(null)
        private set
    var last by mutableStateOf<CardEntity?>(null)
        private set
    var count by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set

    private val camThread = daemon("camera")
    private val ocrThread = daemon("ocr")
    private var capture: OpenPnpCapture? = null
    private var stream: CaptureStream? = null
    private var ocr: CardOcr? = null
    private var camJob: Job? = null
    private var ocrJob: Job? = null
    @Volatile private var latest: BufferedImage? = null

    private val history = ArrayDeque<ScanAction>()
    private val misses = HashMap<String, Long>()
    private var previous: String? = null
    private var locked: String? = null
    private var lastSeen = 0L
    private var stableSince = 0L
    @Volatile private var busy = false

    fun loadCameras() {
        scope.launch(camThread) {
            cameras = try {
                (capture ?: OpenPnpCapture().also { capture = it }).devices.map { it.name }
            } catch (e: Throwable) {
                status = "Camera support failed to load: ${e.message ?: e.javaClass.simpleName}"
                emptyList()
            }
            if (cameras.isEmpty() && status.startsWith("Pick")) status = "No camera found. Plug in a webcam and press Refresh."
        }
    }

    fun start() {
        if (running) return
        running = true
        pending = null
        camJob = scope.launch(camThread) { runCamera() }
        ocrJob = scope.launch(ocrThread) { runOcr() }
    }

    fun stop() {
        running = false
        camJob?.cancel()
        ocrJob?.cancel()
        scope.launch(camThread) {
            runCatching { stream?.close() }
            stream = null
        }
        preview = null
        latest = null
    }

    private suspend fun runCamera() {
        try {
            val c = capture ?: OpenPnpCapture().also { capture = it }
            val device = c.devices.getOrNull(camera) ?: run {
                status = "Camera not found."
                running = false
                return
            }
            val s = device.openStream(bestFormat(device.formats))
            stream = s
            while (running) {
                if (s.hasNewFrame()) {
                    val img = s.capture()
                    latest = img
                    preview = img.toComposeImageBitmap()
                }
                delay(30)
            }
        } catch (e: Throwable) {
            if (running) status = "Camera failed: ${e.message ?: e.javaClass.simpleName}"
            running = false
        }
    }

    private fun bestFormat(formats: List<CaptureFormat>): CaptureFormat {
        val ok = formats.filter { it.formatInfo.width <= 1920 }.ifEmpty { formats }
        val smooth = ok.filter { it.formatInfo.fps >= 10 }.ifEmpty { ok }
        return smooth.maxWith(compareBy({ it.formatInfo.width * it.formatInfo.height }, { it.formatInfo.fps }))
    }

    private suspend fun runOcr() {
        val reader = ocr ?: try {
            val data = File(dir, "tessdata")
            if (!File(data, "eng.traineddata").exists()) status = "Downloading text reader (4 MB)…"
            CardOcr(ensureTessData(data)).also { ocr = it }
        } catch (e: Throwable) {
            status = "Text reader failed: ${e.message ?: e.javaClass.simpleName}"
            return
        }
        status = "Hold a card inside the frame."
        var seen: BufferedImage? = null
        while (scope.isActive && running) {
            val frame = latest
            if (frame != null && frame !== seen) {
                seen = frame
                val read = try {
                    reader.read(frame)
                } catch (e: Throwable) {
                    null
                }
                onRead(read)
            }
            delay(120)
        }
    }

    private fun onRead(read: ScanRead?) {
        val now = System.currentTimeMillis()
        val text = read?.name
        if (text == null) {
            previous = null
            stableSince = 0L
            if (now - lastSeen > 1200) locked = null
            return
        }
        lastSeen = now
        val stable = previous?.let { similarity(it, text) >= 0.85 } == true
        previous = text
        if (!stable) {
            stableSince = 0L
            return
        }
        if (stableSince == 0L) stableSince = now
        if (busy || pending != null) return
        locked?.let {
            if (similarity(it, text) >= 0.6) return
            locked = null
        }
        val key = text.lowercase()
        misses[key]?.let { if (now - it < 4000) return }
        val printing = read.collector
        if (printing == null && now - stableSince < 500) return
        busy = true
        status = "Looking up \"$text\"…"
        scope.launch {
            try {
                val found = repo.lookupScan(text, printing?.set, printing?.number)
                if (found == null) {
                    misses[key] = System.currentTimeMillis()
                    status = "No match for \"$text\""
                } else {
                    locked = text
                    if (auto) {
                        status = apply(found.first, found.second)
                    } else {
                        pending = found
                        status = "Found ${found.first.name}. Add it?"
                    }
                }
            } catch (e: Exception) {
                misses[key] = System.currentTimeMillis() - 2_500
                status = "Lookup failed. Check the internet connection."
            } finally {
                busy = false
            }
        }
    }

    private fun apply(card: CardEntity, exact: Boolean): String {
        val deck = target
        val owned = repo.ownedCopies(card.oracleId)
        val f = foil
        val label = (if (exact) " (${card.setCode.uppercase()} #${card.collectorNumber})" else "") + if (f) " ✦ foil" else ""
        val library = if (deck == null || owned == 0) 1 else 0
        if (library == 1) repo.add(card.id, 1, chosen = exact, foil = f)
        if (deck != null) repo.addToDeck(deck, card, 1, BOARD_MAIN)
        history.addLast(ScanAction(card, exact, library, deck, f))
        canUndo = true
        count++
        last = card
        return when {
            deck == null -> "Added ${card.name}$label"
            library == 0 -> "Added ${card.name} to deck. Already owned."
            else -> "Added ${card.name}$label to deck and library"
        }
    }

    fun confirm() {
        val (card, exact) = pending ?: return
        pending = null
        status = apply(card, exact)
    }

    fun skip() {
        pending = null
        status = "Skipped"
    }

    fun again() {
        val a = history.lastOrNull() ?: return
        status = apply(a.card, a.exact)
    }

    fun undo() {
        val a = history.removeLastOrNull() ?: return
        if (a.library > 0) repo.add(a.card.id, -a.library, foil = a.foil)
        if (a.deck != null) repo.addToDeck(a.deck, a.card, -1, BOARD_MAIN)
        count = maxOf(0, count - 1)
        canUndo = history.isNotEmpty()
        last = history.lastOrNull()?.card
        locked = null
        status = "Undid ${a.card.name}"
    }

    fun shutdown() {
        stop()
        runBlocking {
            withTimeoutOrNull(2000) {
                withContext(ocrThread) {
                    ocr?.close()
                    ocr = null
                }
                withContext(camThread) {
                    runCatching { capture?.close() }
                    capture = null
                }
            }
        }
    }
}
