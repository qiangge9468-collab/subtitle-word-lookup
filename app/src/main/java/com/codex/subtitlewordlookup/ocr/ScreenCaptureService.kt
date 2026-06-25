package com.codex.subtitlewordlookup.ocr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.nio.ByteBuffer
import kotlin.math.abs

class ScreenCaptureService : Service() {
    private var mediaProjection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensityDpi = 0
    private var capturePending = false
    private var captureAttempts = 0
    private var foregroundStarted = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CAPTURE -> captureOnce()
            else -> initializeProjection(intent)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseProjection()
        recognizer.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun initializeProjection(intent: Intent?) {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: return
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        } ?: return

        releaseProjection()
        ensureForegroundStarted()
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = manager.getMediaProjection(resultCode, data).also { projection ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                projection.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        virtualDisplay?.release()
                        virtualDisplay = null
                        imageReader?.close()
                        imageReader = null
                        mediaProjection = null
                    }
                }, mainHandler)
            }
        }
        createVirtualDisplay()
    }

    private fun ensureForegroundStarted() {
        if (foregroundStarted) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        foregroundStarted = true
    }

    private fun createVirtualDisplay() {
        val projection = mediaProjection ?: return
        val metrics = currentDisplayMetrics()

        imageReader?.close()
        virtualDisplay?.release()
        captureWidth = metrics.widthPixels
        captureHeight = metrics.heightPixels
        captureDensityDpi = metrics.densityDpi
        imageReader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        )
        virtualDisplay = projection.createVirtualDisplay(
            "subtitle-capture",
            captureWidth,
            captureHeight,
            captureDensityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )
    }

    private fun captureOnce() {
        if (mediaProjection == null) {
            OcrBus.publishFailure("请先回到 App 重新授权屏幕识别")
            return
        }
        if (imageReader == null || virtualDisplay == null) {
            createVirtualDisplay()
        } else if (displayMetricsChanged()) {
            resizeVirtualDisplay()
        }
        val reader = imageReader ?: run {
            OcrBus.publishFailure("截图服务还没有准备好，请重新授权屏幕识别")
            return
        }
        captureAttempts = 0
        capturePending = true
        reader.setOnImageAvailableListener({ availableReader ->
            consumeLatestImage(availableReader)
        }, mainHandler)
        mainHandler.postDelayed({ consumeLatestImage(reader) }, CAPTURE_RETRY_DELAY_MS)
    }

    private fun consumeLatestImage(reader: ImageReader) {
        if (!capturePending) return
        val image = reader.acquireLatestImage()
        if (image == null) {
            captureAttempts += 1
            if (captureAttempts < MAX_CAPTURE_ATTEMPTS) {
                mainHandler.postDelayed({ consumeLatestImage(reader) }, CAPTURE_RETRY_DELAY_MS)
            } else {
                finishCapture(reader)
                releaseProjection()
                OcrBus.publishFailure("没有截到屏幕画面，请回到 App 重新授权屏幕识别，并选择共享整个屏幕")
                stopSelf()
            }
            return
        }
        capturePending = false
        reader.setOnImageAvailableListener(null, null)
        val bitmap = image.toBitmap()
        image.close()
        recognize(bitmap)
    }

    private fun finishCapture(reader: ImageReader) {
        capturePending = false
        reader.setOnImageAvailableListener(null, null)
    }

    private fun releaseProjection() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        captureWidth = 0
        captureHeight = 0
        captureDensityDpi = 0
    }

    private fun currentDisplayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    private fun displayMetricsChanged(): Boolean {
        val metrics = currentDisplayMetrics()
        return metrics.widthPixels != captureWidth ||
            metrics.heightPixels != captureHeight ||
            metrics.densityDpi != captureDensityDpi
    }

    private fun resizeVirtualDisplay() {
        val display = virtualDisplay ?: run {
            createVirtualDisplay()
            return
        }
        val metrics = currentDisplayMetrics()
        val nextReader = ImageReader.newInstance(
            metrics.widthPixels,
            metrics.heightPixels,
            PixelFormat.RGBA_8888,
            2
        )
        val oldReader = imageReader
        imageReader = nextReader
        captureWidth = metrics.widthPixels
        captureHeight = metrics.heightPixels
        captureDensityDpi = metrics.densityDpi
        display.resize(captureWidth, captureHeight, captureDensityDpi)
        display.surface = nextReader.surface
        oldReader?.close()
    }

    private fun recognize(bitmap: Bitmap) {
        recognizeAttempts(
            source = bitmap,
            rotations = OCR_ROTATIONS,
            results = mutableListOf()
        )
    }

    private fun recognizeAttempts(
        source: Bitmap,
        rotations: List<Int>,
        results: MutableList<OcrAttemptResult>
    ) {
        val rotation = rotations.firstOrNull() ?: run {
            val best = results.maxByOrNull { it.selectedWords(source.width, source.height).englishWordCount() }
            val words = best?.selectedWords(source.width, source.height).orEmpty()
            Log.d(TAG, "OCR selected rotation=${best?.rotation} words=${words.map { it.lookupText }}")
            if (words.isEmpty()) {
                Log.d(TAG, "OCR no subtitle words. Attempts=${results.map { it.summary(source.width, source.height) }}")
            }
            OcrBus.publish(words)
            return
        }
        val rotatedBitmap = source.rotated(rotation)
        val image = InputImage.fromBitmap(rotatedBitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                val attempt = OcrAttemptResult(
                    rotation = rotation,
                    candidates = result.toLineCandidates(rotatedBitmap.width, rotatedBitmap.height)
                        .map { it.toSourceCoordinates(rotation, source.width, source.height) }
                )
                results += attempt
                Log.d(TAG, attempt.summary(source.width, source.height))

                val selectedWords = attempt.selectedWords(source.width, source.height)
                if (selectedWords.englishWordCount() >= EARLY_OCR_WORD_COUNT) {
                    if (rotatedBitmap !== source) rotatedBitmap.recycle()
                    Log.d(TAG, "OCR early selected rotation=$rotation words=${selectedWords.map { it.lookupText }}")
                    OcrBus.publish(selectedWords)
                    return@addOnSuccessListener
                }

                if (rotatedBitmap !== source) rotatedBitmap.recycle()
                recognizeAttempts(source, rotations.drop(1), results)
            }
            .addOnFailureListener {
                Log.w(TAG, "OCR attempt failed rotation=$rotation", it)
                if (rotatedBitmap !== source) rotatedBitmap.recycle()
                if (results.isEmpty() && rotations.size == 1) {
                    OcrBus.publishFailure("OCR 识别失败，请稍后再试")
                } else {
                    recognizeAttempts(source, rotations.drop(1), results)
                }
            }
    }

    private fun OcrAttemptResult.selectedWords(bitmapWidth: Int, bitmapHeight: Int): List<RecognizedWord> {
        return subtitleCandidates(candidates, bitmapWidth, bitmapHeight)
            .flatMap { candidate -> candidate.words }
    }

    private fun OcrAttemptResult.summary(bitmapWidth: Int, bitmapHeight: Int): String {
        val selected = selectedWords(bitmapWidth, bitmapHeight)
        val candidateSummaries = candidates
            .sortedByDescending { it.words.englishWordCount() }
            .take(5)
            .map { "${it.rawText}:${it.words.map { word -> word.lookupText }}" }
        return "OCR rotation=$rotation candidates=${candidates.size} selected=${selected.map { it.lookupText }} top=$candidateSummaries"
    }

    private fun List<RecognizedWord>.englishWordCount(): Int {
        return count { it.lookupText.any { ch -> ch.isLetter() } }
    }

    private fun Text.toLineCandidates(bitmapWidth: Int, bitmapHeight: Int): List<OcrLineCandidate> {
        return textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val lineBounds = line.boundingBox ?: mergedBounds(line.elements.mapNotNull { it.boundingBox })
                if (lineBounds == null) {
                    val text = line.text.trim()
                    val lookupText = cleanLookupText(text)
                    return@mapNotNull if (lookupText.any { it.isLetter() }) {
                        val fallbackBounds = Rect(
                            bitmapWidth / 4,
                            (bitmapHeight * 0.72f).toInt(),
                            bitmapWidth * 3 / 4,
                            (bitmapHeight * 0.78f).toInt()
                        )
                        OcrLineCandidate(
                            words = listOf(
                                RecognizedWord(
                                    text = text,
                                    lookupText = lookupText,
                                    bounds = fallbackBounds,
                                    lineBounds = fallbackBounds,
                                    fontSizePx = fallbackBounds.height().coerceAtLeast(24)
                                )
                            ),
                            bounds = fallbackBounds,
                            rawText = text
                        )
                    } else {
                        null
                    }
                }
                val fontSizePx = lineBounds.height().coerceAtLeast(18)
                val words = recognizedWordsForLineText(line.text, lineBounds, fontSizePx)
                    .ifEmpty {
                        correctLineWords(
                            line.elements.flatMap { element ->
                                recognizedWordsForElement(element, lineBounds, fontSizePx)
                            }
                        )
                    }
                if (words.isEmpty()) null else OcrLineCandidate(words, lineBounds, line.text.trim())
            }
    }

    private fun Bitmap.rotated(rotation: Int): Bitmap {
        if (rotation == 0) return this
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    private fun OcrLineCandidate.toSourceCoordinates(rotation: Int, sourceWidth: Int, sourceHeight: Int): OcrLineCandidate {
        if (rotation == 0) return this
        val mappedBounds = bounds.fromRotatedCoordinates(rotation, sourceWidth, sourceHeight)
        return copy(
            bounds = mappedBounds,
            words = words.map { word ->
                val mappedLineBounds = word.lineBounds.fromRotatedCoordinates(rotation, sourceWidth, sourceHeight)
                val mappedWordBounds = word.bounds.fromRotatedCoordinates(rotation, sourceWidth, sourceHeight)
                word.copy(
                    bounds = mappedWordBounds,
                    lineBounds = mappedLineBounds,
                    fontSizePx = maxOf(mappedWordBounds.height(), mappedWordBounds.width()).coerceAtLeast(18)
                )
            }
        )
    }

    private fun Rect.fromRotatedCoordinates(rotation: Int, sourceWidth: Int, sourceHeight: Int): Rect {
        val points = listOf(
            left to top,
            right to top,
            right to bottom,
            left to bottom
        ).map { (x, y) -> pointFromRotatedCoordinates(x, y, rotation, sourceWidth, sourceHeight) }
        return Rect(
            points.minOf { it.first }.coerceIn(0, sourceWidth),
            points.minOf { it.second }.coerceIn(0, sourceHeight),
            points.maxOf { it.first }.coerceIn(0, sourceWidth),
            points.maxOf { it.second }.coerceIn(0, sourceHeight)
        )
    }

    private fun pointFromRotatedCoordinates(
        x: Int,
        y: Int,
        rotation: Int,
        sourceWidth: Int,
        sourceHeight: Int
    ): Pair<Int, Int> {
        return when (rotation) {
            90 -> y to sourceHeight - x
            180 -> sourceWidth - x to sourceHeight - y
            270 -> sourceWidth - y to x
            else -> x to y
        }
    }

    private fun cleanLookupText(text: String): String {
        return text
            .replace('’', '\'')
            .trim { !it.isLetter() && it != '\'' && it != '-' }
    }

    private fun recognizedWordsForLineText(
        lineText: String,
        lineBounds: Rect,
        fontSizePx: Int
    ): List<RecognizedWord> {
        val normalizedLine = normalizeLineText(lineText)
        val matches = WORD_WITH_PUNCTUATION.findAll(normalizedLine).toList()
        if (matches.isEmpty()) return emptyList()

        val textLength = normalizedLine.length.coerceAtLeast(1)
        val words = matches.mapNotNull { match ->
            val displayText = match.value
            val lookupText = cleanLookupText(displayText)
            if (!lookupText.any { it.isLetter() }) return@mapNotNull null

            val leftRatio = match.range.first.toFloat() / textLength.toFloat()
            val rightRatio = (match.range.last + 1).toFloat() / textLength.toFloat()
            val left = lineBounds.left + (lineBounds.width() * leftRatio).toInt()
            val right = lineBounds.left + (lineBounds.width() * rightRatio).toInt()
            RecognizedWord(
                text = displayText,
                lookupText = lookupText,
                bounds = Rect(left, lineBounds.top, maxOf(right, left + 1), lineBounds.bottom),
                lineBounds = lineBounds,
                fontSizePx = fontSizePx
            )
        }
        return correctLineWords(words)
    }

    private fun normalizeLineText(text: String): String {
        return text
            .replace('’', '\'')
            .replace(Regex("\\b[Ii][Ww]as\\b"), "I was")
            .replace(Regex("\\b[Ii][Aa]m\\b"), "I am")
            .replace(Regex("\\b[Ii]ve\\b"), "I've")
            .replace(Regex("\\b[Ii]ll\\b"), "I'll")
            .replace(Regex("\\b[Ii]d\\b"), "I'd")
            .replace(
                Regex("\\b([Ii]t's|[Tt]hat's|[Tt]here's|[Ww]hat's|[Hh]ere's|[Ll]et's)([A-Za-z])"),
                "$1 $2"
            )
            .replace(
                Regex("\\b([Yy]ou're|[Ww]e're|[Tt]hey're|[Ii]'m|[Ii]'ll|[Ii]'ve|[Ii]'d)([A-Za-z])"),
                "$1 $2"
            )
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun recognizedWordsForElement(
        element: Text.Element,
        lineBounds: Rect,
        fontSizePx: Int
    ): List<RecognizedWord> {
        val bounds = element.boundingBox ?: return emptyList()
        val text = element.text.trim()
        val lookupText = cleanLookupText(text)
        if (!lookupText.any { it.isLetter() }) return emptyList()

        val split = splitFusedShortPhrase(text)
        if (split == null) {
            return listOf(
                RecognizedWord(
                    text = text,
                    lookupText = lookupText,
                    bounds = bounds,
                    lineBounds = lineBounds,
                    fontSizePx = fontSizePx
                )
            )
        }

        val totalLetters = split.sumOf { cleanLookupText(it).length }.coerceAtLeast(1)
        var cursor = bounds.left
        return split.mapIndexed { index, part ->
            val partLetters = cleanLookupText(part).length.coerceAtLeast(1)
            val partWidth = if (index == split.lastIndex) {
                bounds.right - cursor
            } else {
                (bounds.width() * partLetters.toFloat() / totalLetters.toFloat()).toInt().coerceAtLeast(1)
            }
            val partBounds = Rect(cursor, bounds.top, cursor + partWidth, bounds.bottom)
            cursor += partWidth
            RecognizedWord(
                text = part,
                lookupText = cleanLookupText(part),
                bounds = partBounds,
                lineBounds = lineBounds,
                fontSizePx = fontSizePx
            )
        }
    }

    private fun splitFusedShortPhrase(text: String): List<String>? {
        val clean = cleanLookupText(text)
        val lower = clean.lowercase()
        return when {
            lower == "iwas" -> listOf("I", "was")
            lower == "iam" -> listOf("I", "am")
            lower == "ive" -> listOf("I've")
            lower == "ill" -> listOf("I'll")
            lower == "id" -> listOf("I'd")
            else -> null
        }
    }

    private fun correctLineWords(words: List<RecognizedWord>): List<RecognizedWord> {
        if (words.isEmpty()) return emptyList()
        return words.mapIndexed { index, word ->
            val current = word.lookupText.lowercase()
            val previous = words.getOrNull(index - 1)?.lookupText?.lowercase().orEmpty()
            val next = words.getOrNull(index + 1)?.lookupText?.lowercase().orEmpty()
            val singleIShape = current in SINGLE_I_SHAPES
            when {
                current == "o" && shouldReadAsOn(previous, next) -> word.copy(text = "on", lookupText = "on")
                singleIShape && shouldReadAsPronounI(index, previous, next) -> word.copy(text = "I", lookupText = "I")
                singleIShape && shouldReadAsIn(previous, next) -> word.copy(text = "in", lookupText = "in")
                singleIShape -> word.copy(text = "I", lookupText = "I")
                else -> word
            }
        }
    }

    private fun shouldReadAsOn(previous: String, next: String): Boolean {
        return previous in ON_PREVIOUS_WORDS || next in ON_NEXT_WORDS
    }

    private fun shouldReadAsIn(previous: String, next: String): Boolean {
        return next in IN_NEXT_WORDS || previous in IN_PREVIOUS_WORDS
    }

    private fun shouldReadAsPronounI(index: Int, previous: String, next: String): Boolean {
        return index == 0 && previous !in IN_PREVIOUS_WORDS || next in I_NEXT_WORDS || previous in I_PREVIOUS_WORDS
    }

    private fun mergedBounds(bounds: List<Rect>): Rect? {
        if (bounds.isEmpty()) return null
        val merged = Rect(bounds.first())
        bounds.drop(1).forEach { merged.union(it) }
        return merged
    }

    private fun subtitleCandidates(
        candidates: List<OcrLineCandidate>,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<OcrLineCandidate> {
        if (candidates.isEmpty()) return emptyList()

        if (bitmapHeight >= bitmapWidth) {
            val videoSubtitleCandidates = preferredVideoSubtitleCandidates(candidates, bitmapWidth, bitmapHeight)
            if (videoSubtitleCandidates.isNotEmpty()) return videoSubtitleCandidates
        }

        val scored = candidates
            .map { it to subtitleScore(it, bitmapWidth, bitmapHeight) }
            .filter { (_, score) -> score >= SUBTITLE_MIN_SCORE }
            .sortedWith(compareByDescending<Pair<OcrLineCandidate, Int>> { it.second }.thenBy { it.first.bounds.top })

        if (scored.isEmpty()) return relaxedSubtitleCandidates(candidates)

        val best = scored.first().first
        val subtitleBandTolerance = maxOf(best.bounds.height() * 5, bitmapHeight / 8)
        return scored
            .filter { (candidate, score) ->
                score >= SUBTITLE_SECONDARY_SCORE &&
                    abs(candidate.bounds.centerY() - best.bounds.centerY()) <= subtitleBandTolerance
            }
            .map { it.first }
            .sortedBy { it.bounds.top }
    }

    private fun preferredVideoSubtitleCandidates(
        candidates: List<OcrLineCandidate>,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<OcrLineCandidate> {
        val subtitleLike = candidates
            .filter { candidate ->
                val centerYRatio = candidate.bounds.centerY().toFloat() / bitmapHeight.toFloat()
                val centerXRatio = candidate.bounds.centerX().toFloat() / bitmapWidth.toFloat()
                val widthRatio = candidate.bounds.width().toFloat() / bitmapWidth.toFloat()
                val heightRatio = candidate.bounds.height().toFloat() / bitmapHeight.toFloat()
                val wordCount = candidate.words.count { it.lookupText.any { ch -> ch.isLetter() } }
                wordCount >= 2 &&
                    centerYRatio in 0.34f..0.76f &&
                    centerXRatio in 0.12f..0.88f &&
                    widthRatio >= 0.12f &&
                    heightRatio >= 0.018f &&
                    !looksLikeVideoUi(candidate.rawText)
            }
            .sortedWith(
                compareByDescending<OcrLineCandidate> { it.bounds.height() }
                    .thenBy { it.bounds.top }
            )
        if (subtitleLike.isEmpty()) return emptyList()

        val best = subtitleLike.first()
        val tolerance = maxOf(best.bounds.height() * 4, bitmapHeight / 9)
        return subtitleLike
            .filter { abs(it.bounds.centerY() - best.bounds.centerY()) <= tolerance }
            .sortedBy { it.bounds.top }
    }

    private fun relaxedSubtitleCandidates(candidates: List<OcrLineCandidate>): List<OcrLineCandidate> {
        val usable = candidates
            .filter { candidate ->
                candidate.words.englishWordCount() >= 1 &&
                    !looksLikeVideoUi(candidate.rawText)
            }
            .sortedWith(
                compareByDescending<OcrLineCandidate> { it.words.englishWordCount() }
                    .thenByDescending { it.bounds.bottom }
            )
        if (usable.isEmpty()) return emptyList()

        val best = usable.first()
        val tolerance = maxOf(best.bounds.height() * 5, 72)
        val nearby = usable
            .filter { abs(it.bounds.centerY() - best.bounds.centerY()) <= tolerance }
            .sortedBy { it.bounds.top }
        return nearby.ifEmpty { listOf(best) }
    }

    private fun subtitleScore(candidate: OcrLineCandidate, bitmapWidth: Int, bitmapHeight: Int): Int {
        val bounds = candidate.bounds
        val centerYRatio = bounds.centerY().toFloat() / bitmapHeight.toFloat()
        val centerXRatio = bounds.centerX().toFloat() / bitmapWidth.toFloat()
        val widthRatio = bounds.width().toFloat() / bitmapWidth.toFloat()
        val heightRatio = bounds.height().toFloat() / bitmapHeight.toFloat()
        val wordCount = candidate.words.count { it.lookupText.any { ch -> ch.isLetter() } }
        val letterCount = candidate.rawText.count { it.isLetter() }

        var score = 0
        score += when {
            centerYRatio in 0.52f..0.88f -> 80
            centerYRatio in 0.25f..0.94f -> 45
            else -> -55
        }
        score += if (centerXRatio in 0.10f..0.90f) 24 else -18
        score += when {
            wordCount >= 3 -> 42
            wordCount == 2 -> 30
            wordCount == 1 && candidate.rawText.any { it in ".,!?;:" } -> 4
            wordCount == 1 -> -28
            else -> -25
        }
        score += when {
            widthRatio in 0.06f..0.82f -> 18
            widthRatio < 0.08f -> -42
            else -> -8
        }
        score += when {
            heightRatio in 0.008f..0.16f -> 18
            else -> -8
        }
        if (candidate.rawText.any { it in ".,!?;:" }) score += 6
        if (looksLikeVideoUi(candidate.rawText)) score -= 80
        return score
    }

    private fun looksLikeVideoUi(text: String): Boolean {
        val normalized = text.lowercase()
        return VIDEO_UI_WORDS.any { normalized.contains(it) } ||
            normalized.contains("@") ||
            normalized.contains("#") ||
            normalized.contains("http")
    }

    private fun Image.toBitmap(): Bitmap {
        val plane = planes[0]
        val buffer: ByteBuffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedBitmap = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888
        )
        paddedBitmap.copyPixelsFromBuffer(buffer)
        return Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "字幕点词屏幕识别",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("字幕点词正在待命")
            .setContentText("点击悬浮按钮即可识别当前字幕")
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_CAPTURE = "com.codex.subtitlewordlookup.CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_CAPTURE_ATTEMPTS = 12
        private const val CAPTURE_RETRY_DELAY_MS = 120L
        private const val SUBTITLE_MIN_SCORE = 72
        private const val SUBTITLE_SECONDARY_SCORE = 55
        private const val EARLY_OCR_WORD_COUNT = 2
        private const val TAG = "ScreenCaptureService"
        private val OCR_ROTATIONS = listOf(0, 90, 270)
        private val WORD_WITH_PUNCTUATION = Regex("[A-Za-z]+(?:['-][A-Za-z]+)?[.,!?;:]*")
        private val VIDEO_UI_WORDS = setOf(
            "subscribe",
            "subscribed",
            "more videos",
            "share",
            "dislike",
            "comments",
            "settings",
            "autoplay",
            "skip ad"
        )
        private val ON_PREVIOUS_WORDS = setOf(
            "planning",
            "plan",
            "plans",
            "planned",
            "going",
            "go",
            "ride",
            "riding",
            "camping",
            "camp",
            "keep",
            "turn"
        )
        private val ON_NEXT_WORDS = setOf(
            "camping",
            "camp",
            "the",
            "this",
            "that",
            "my",
            "your",
            "it",
            "a",
            "an"
        )
        private val IN_PREVIOUS_WORDS = setOf(
            "camping",
            "camp",
            "stay",
            "staying",
            "sleep",
            "sleeping",
            "living",
            "live",
            "was",
            "am",
            "is",
            "are"
        )
        private val IN_NEXT_WORDS = setOf(
            "the",
            "this",
            "that",
            "these",
            "those",
            "my",
            "your",
            "his",
            "her",
            "our",
            "their",
            "a",
            "an",
            "field",
            "forest",
            "woods",
            "tent",
            "there",
            "here"
        )
        private val I_PREVIOUS_WORDS = setOf(
            "and",
            "but",
            "so",
            "because",
            "when",
            "if"
        )
        private val I_NEXT_WORDS = setOf(
            "am",
            "was",
            "were",
            "wasn't",
            "weren't",
            "will",
            "won't",
            "would",
            "wouldn't",
            "can",
            "can't",
            "could",
            "couldn't",
            "should",
            "shouldn't",
            "have",
            "haven't",
            "had",
            "did",
            "didn't",
            "don't",
            "think",
            "know",
            "guess",
            "want",
            "need"
        )
        private val SINGLE_I_SHAPES = setOf("i", "l")

        fun captureIntent(context: Context): Intent {
            return Intent(context, ScreenCaptureService::class.java).setAction(ACTION_CAPTURE)
        }
    }
}

private data class OcrLineCandidate(
    val words: List<RecognizedWord>,
    val bounds: Rect,
    val rawText: String
)

private data class OcrAttemptResult(
    val rotation: Int,
    val candidates: List<OcrLineCandidate>
)
