package com.codex.subtitlewordlookup.overlay

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.codex.subtitlewordlookup.MainActivity
import com.codex.subtitlewordlookup.data.Dictionary
import com.codex.subtitlewordlookup.data.PhraseLibrary
import com.codex.subtitlewordlookup.data.PhraseMatch
import com.codex.subtitlewordlookup.data.VocabularyBook
import com.codex.subtitlewordlookup.ocr.OcrBus
import com.codex.subtitlewordlookup.ocr.OcrResult
import com.codex.subtitlewordlookup.ocr.RecognizedWord
import com.codex.subtitlewordlookup.ocr.ScreenCaptureService
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var captureButton: TextView
    private lateinit var dictionary: Dictionary
    private lateinit var vocabularyBook: VocabularyBook
    private var captureButtonParams: WindowManager.LayoutParams? = null
    private var wordLayer: FrameLayout? = null
    private var definitionCard: View? = null
    private val ocrListener: (OcrResult) -> Unit = { result -> handleOcrResult(result) }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, notification())
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        dictionary = Dictionary(this)
        vocabularyBook = VocabularyBook(this)
        OcrBus.addListener(ocrListener)
        addCaptureButton()
    }

    override fun onDestroy() {
        OcrBus.removeListener(ocrListener)
        removeView(captureButton)
        removeView(wordLayer)
        removeView(definitionCard)
        dictionary.close()
        vocabularyBook.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        captureButtonParams?.let { params ->
            captureButton.post { keepViewInBounds(captureButton, params) }
        }
    }

    private fun addCaptureButton() {
        captureButton = TextView(this).apply {
            text = "识别"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundColor(0xDD0B7A75.toInt())
            setPadding(20, 10, 20, 10)
            setOnClickListener {
                clearWordLayer()
                text = "识别中..."
                ContextCompat.startForegroundService(
                    this@OverlayService,
                    ScreenCaptureService.captureIntent(this@OverlayService)
                )
            }
        }

        val params = overlayParams(
            width = WindowManager.LayoutParams.WRAP_CONTENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 28
            y = 180
        }
        captureButtonParams = params
        makeDraggable(captureButton, params)
        windowManager.addView(captureButton, params)
        captureButton.post { keepViewInBounds(captureButton, params) }
    }

    private fun handleOcrResult(result: OcrResult) {
        captureButton.text = "识别"
        when (result) {
            is OcrResult.Success -> showWords(result.words)
            is OcrResult.Failure -> {
                clearWordLayer()
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                if (result.message.contains("重新授权")) {
                    openCaptureAuthorization()
                }
            }
        }
    }

    private fun showWords(words: List<RecognizedWord>) {
        clearWordLayer()
        if (words.isEmpty()) {
            Toast.makeText(this, "没有识别到英文单词，请确认字幕可见", Toast.LENGTH_SHORT).show()
            return
        }

        val layer = FrameLayout(this)
        val params = overlayParams(
            width = WindowManager.LayoutParams.MATCH_PARENT,
            height = WindowManager.LayoutParams.MATCH_PARENT,
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
				WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        )
        windowManager.addView(layer, params)
        wordLayer = layer

        val rows = wordRows(words)
        val rowGap = if (isPortrait()) 8 else 6
        val displayWords = mutableListOf<DisplayWord>()
        rowGroups(rows).forEach { group ->
            val groupHeight = group.sumOf { rowDisplayHeight(it) } + rowGap * (group.size - 1).coerceAtLeast(0)
            val sourceTop = group.minOf { it.sourceTop }
            val sourceBottom = group.maxOf { it.sourceBottom }
            val safeGap = if (isPortrait()) max(groupHeight / 2, 44) else max(group.maxOf { it.height } / 2, 26)
            val top = when {
                sourceTop - groupHeight - safeGap >= 0 -> sourceTop - groupHeight - safeGap
                sourceBottom + safeGap + groupHeight <= currentScreenHeight() -> sourceBottom + safeGap
                else -> max(sourceTop - groupHeight - safeGap, 0)
            }
            var nextTop = top
            group.forEach { row ->
                val phraseMatches = rowPhraseMatches(row)
                val phraseHeight = phraseRowHeight(row, phraseMatches)
                displayWords += displayPhrasesForRow(row, nextTop, phraseMatches)
                val wordTop = nextTop + if (phraseMatches.isEmpty()) 0 else phraseHeight + 4
                displayWords += displayWordsForRow(row, wordTop)
                nextTop += rowDisplayHeight(row) + rowGap
            }
        }

        val overlayView = WordOverlayView(this, displayWords, ::showDefinition).apply {
            setOffset(wordLayerOffsetX(), wordLayerOffsetY())
        }
        layer.addView(
            overlayView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        addWordLayerDragHandle(layer, overlayView)
        addWordLayerCloseButton(layer)

        layer.postDelayed({ clearWordLayer() }, wordLayerTimeoutMs())
    }

    private fun addWordLayerDragHandle(layer: FrameLayout, overlayView: WordOverlayView) {
        val handle = TextView(this).apply {
            text = "拖动"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF00F5FF.toInt())
            setBackgroundColor(0xCC102027.toInt())
            setPadding(18, 8, 18, 8)
        }
        var downRawX = 0f
        var downRawY = 0f
        var startOffsetX = 0
        var startOffsetY = 0
        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startOffsetX = overlayView.offsetX
                    startOffsetY = overlayView.offsetY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nextX = startOffsetX + (event.rawX - downRawX).toInt()
                    val nextY = startOffsetY + (event.rawY - downRawY).toInt()
                    overlayView.setOffset(clampWordLayerOffsetX(nextX), clampWordLayerOffsetY(nextY))
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveWordLayerOffset(overlayView.offsetX, overlayView.offsetY)
                    true
                }
                else -> false
            }
        }
        layer.addView(
            handle,
            FrameLayout.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                topMargin = 28
                leftMargin = 28
            }
        )
    }

    private fun addWordLayerCloseButton(layer: FrameLayout) {
        val closeButton = TextView(this).apply {
            text = "×"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC102027.toInt())
            setPadding(14, 4, 14, 6)
            setOnClickListener { clearWordLayer() }
        }
        layer.addView(
            closeButton,
            FrameLayout.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = 28
                rightMargin = 28
            }
        )
    }

    private fun showDefinition(word: RecognizedWord) {
        removeView(definitionCard)
        val meaning = dictionary.lookup(word.lookupText)
        vocabularyBook.record(meaning)
        val card = TextView(this).apply {
            text = buildString {
                append(meaning.word)
                if (meaning.phonetic.isNotBlank()) append("  /").append(meaning.phonetic).append("/")
                append("\n")
                append(meaning.meaning)
                if (meaning.example.isNotBlank()) append("\n").append(meaning.example)
            }
            textSize = 16f
            maxWidth = (currentScreenWidth() * 0.42f).toInt().coerceAtLeast(420)
            setTextColor(0xFF102027.toInt())
            setBackgroundColor(0xF8FFFFFF.toInt())
            setPadding(28, 22, 28, 22)
            setOnClickListener { removeView(this) }
        }

        val params = overlayParams(
            width = min((currentScreenWidth() * 0.46f).toInt(), 760),
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = definitionCardX(word)
            y = definitionCardY(word)
        }
        windowManager.addView(card, params)
        definitionCard = card
        card.postDelayed({ removeView(card) }, definitionCardTimeoutMs())
    }

    private fun clearWordLayer() {
        removeView(wordLayer)
        wordLayer = null
        removeView(definitionCard)
        definitionCard = null
    }

    private fun overlayParams(width: Int, height: Int, flags: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            overlayType(),
            flags,
            PixelFormat.TRANSLUCENT
        )
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun makeDraggable(view: View, params: WindowManager.LayoutParams) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    moved = moved || kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6
                    params.x = startX - dx.toInt()
                    params.y = startY + dy.toInt()
                    keepViewInBounds(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    keepViewInBounds(view, params)
                    moved
                }
                else -> false
            }
        }
    }

    private fun keepViewInBounds(view: View, params: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        val margin = dpPx(12f)
        val viewWidth = max(view.width, dpPx(72f))
        val viewHeight = max(view.height, dpPx(48f))
        val maxX = max(margin, metrics.widthPixels - viewWidth - margin)
        val maxY = max(margin, metrics.heightPixels - viewHeight - margin)
        params.x = params.x.coerceIn(margin, maxX)
        params.y = params.y.coerceIn(margin, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun dpPx(value: Float): Int {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
            .roundToInt()
    }

    private fun removeView(view: View?) {
        if (view == null) return
        runCatching { windowManager.removeView(view) }
    }

    private fun openCaptureAuthorization() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_REQUEST_CAPTURE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
    }

    private fun wordLayerTimeoutMs(): Long {
        val seconds = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
            .getInt(
                MainActivity.KEY_WORD_LAYER_TIMEOUT_SECONDS,
                MainActivity.DEFAULT_WORD_LAYER_TIMEOUT_SECONDS
            )
            .coerceIn(
                MainActivity.MIN_WORD_LAYER_TIMEOUT_SECONDS,
                MainActivity.MAX_WORD_LAYER_TIMEOUT_SECONDS
            )
        return seconds * 1000L
    }

    private fun definitionCardTimeoutMs(): Long {
        val seconds = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
            .getInt(
                MainActivity.KEY_DEFINITION_CARD_TIMEOUT_SECONDS,
                MainActivity.DEFAULT_DEFINITION_CARD_TIMEOUT_SECONDS
            )
            .coerceIn(
                MainActivity.MIN_DEFINITION_CARD_TIMEOUT_SECONDS,
                MainActivity.MAX_DEFINITION_CARD_TIMEOUT_SECONDS
            )
        return seconds * 1000L
    }

    private fun wordLayerOffsetX(): Int {
        return getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
            .getInt(KEY_WORD_LAYER_OFFSET_X, 0)
            .let(::clampWordLayerOffsetX)
    }

    private fun wordLayerOffsetY(): Int {
        return getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
            .getInt(KEY_WORD_LAYER_OFFSET_Y, 0)
            .let(::clampWordLayerOffsetY)
    }

    private fun saveWordLayerOffset(offsetX: Int, offsetY: Int) {
        getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putInt(KEY_WORD_LAYER_OFFSET_X, clampWordLayerOffsetX(offsetX))
            .putInt(KEY_WORD_LAYER_OFFSET_Y, clampWordLayerOffsetY(offsetY))
            .apply()
    }

    private fun clampWordLayerOffsetX(offset: Int): Int {
        return offset.coerceIn(-currentScreenWidth() / 2, currentScreenWidth() / 2)
    }

    private fun clampWordLayerOffsetY(offset: Int): Int {
        return offset.coerceIn(-currentScreenHeight() / 2, currentScreenHeight() / 2)
    }

    private fun overlayTextSizePx(word: RecognizedWord): Float {
        val scale = if (isPortrait()) 0.92f else 0.95f
        return (word.fontSizePx * scale).coerceIn(10f, 58f)
    }

    private fun displayWordsForRow(row: WordRow, top: Int): List<DisplayWord> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFakeBoldText = true
        }
        val screenWidth = currentScreenWidth()
        val result = mutableListOf<DisplayWord>()
        val leftNudge = max(row.height * 0.65f, 18f)
        var cursor = (row.lineLeft - leftNudge).coerceAtLeast(0f)
        row.words.forEach { word ->
            paint.textSize = overlayTextSizePx(word)
            val textWidth = paint.measureText(word.text).coerceAtLeast(word.bounds.width().toFloat())
            val left = cursor.roundToInt().coerceIn(0, max(screenWidth - 1, 0))
            val maxWidth = screenWidth - left
            result += DisplayWord(
                word = word,
                left = left,
                top = top,
                width = min(max(textWidth.roundToInt(), 40), maxWidth),
                height = row.height,
                textSizePx = overlayTextSizePx(word),
                isPhrase = false
            )
            val spaceWidth = paint.measureText("  ").coerceAtLeast(row.height * 0.36f)
            cursor += textWidth + spaceWidth
        }
        return result
    }

    private fun displayPhrasesForRow(
        row: WordRow,
        phraseTop: Int,
        matches: List<PhraseMatch>
    ): List<DisplayWord> {
        if (matches.isEmpty()) return emptyList()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFakeBoldText = true
            textSize = phraseTextSizePx(row)
        }
        val screenWidth = currentScreenWidth()
        val height = phraseRowHeight(row, matches)
        var cursor = row.lineLeft.coerceAtLeast(0).toFloat()
        val result = mutableListOf<DisplayWord>()
        matches.forEach { match ->
            val displayText = match.text.replace(Regex("\\s+"), " ").trim()
            if (displayText.isBlank()) return@forEach
            val width = max(paint.measureText(displayText).roundToInt(), 64)
            if (cursor + width > screenWidth) return@forEach
            val left = cursor.roundToInt()
            val phraseWord = RecognizedWord(
                text = displayText,
                lookupText = match.definition.canonical,
                bounds = Rect(left, phraseTop, left + width, phraseTop + height),
                lineBounds = Rect(left, row.sourceTop, left + width, row.sourceBottom),
                fontSizePx = row.height
            )
            result += DisplayWord(
                word = phraseWord,
                left = left,
                top = phraseTop,
                width = width,
                height = height,
                textSizePx = paint.textSize,
                isPhrase = true
            )
            cursor += width + paint.measureText("   ")
        }
        return result
    }

    private fun rowPhraseMatches(row: WordRow): List<PhraseMatch> {
        return PhraseLibrary.findMatches(row.words.map { it.lookupText })
    }

    private fun phraseRowHeight(row: WordRow, matches: List<PhraseMatch>): Int {
        return if (matches.isEmpty()) 0 else max((phraseTextSizePx(row) * 1.28f).roundToInt(), 40)
    }

    private fun phraseTextSizePx(row: WordRow): Float {
        return (row.height * 0.82f).coerceIn(18f, 48f)
    }

    private fun rowDisplayHeight(row: WordRow): Int {
        val matches = rowPhraseMatches(row)
        return row.height + if (matches.isEmpty()) 0 else phraseRowHeight(row, matches) + 4
    }

    private fun wordRows(words: List<RecognizedWord>): List<WordRow> {
        val sorted = words.sortedWith(compareBy<RecognizedWord> { it.lineBounds.top }.thenBy { it.bounds.left })
        val rows = mutableListOf<MutableList<RecognizedWord>>()
        sorted.forEach { word ->
            val row = rows.lastOrNull()
            val previous = row?.firstOrNull()
            if (previous != null && sameSubtitleLine(previous, word)) {
                row += word
            } else {
                rows += mutableListOf(word)
            }
        }
        return rows.map { rowWords ->
            val rowHeight = rowWords.maxOf { word ->
                max(max(word.lineBounds.height(), word.bounds.height()) + 12, 40)
            }
            val vertical = isPortrait() && isVerticalSubtitleRow(rowWords)
            val sortedRowWords = sortedWordsForRow(rowWords, vertical)
            WordRow(
                words = sortedRowWords,
                height = rowHeight,
                sourceTop = rowWords.minOf { it.lineBounds.top },
                sourceBottom = rowWords.maxOf { it.lineBounds.bottom },
                lineLeft = rowWords.minOf { it.lineBounds.left },
                vertical = vertical
            )
        }
    }

    private fun sortedWordsForRow(rowWords: List<RecognizedWord>, vertical: Boolean): List<RecognizedWord> {
        if (!vertical) return rowWords.sortedBy { it.bounds.left }
        val averageWordWidth = rowWords.map { max(it.bounds.width(), it.lineBounds.width()) }.average().toFloat()
        val columnTolerance = (averageWordWidth * 0.35f).roundToInt().coerceIn(14, 26)
        val columns = mutableListOf<MutableList<RecognizedWord>>()
        rowWords.sortedByDescending { it.bounds.centerX() }.forEach { word ->
            val centerX = word.bounds.centerX()
            val lastColumn = columns.lastOrNull()
            val lastColumnCenter = lastColumn?.map { it.bounds.centerX() }?.average()
            if (lastColumnCenter == null || kotlin.math.abs(lastColumnCenter - centerX) > columnTolerance) {
                columns += mutableListOf(word)
            } else {
                lastColumn += word
            }
        }
        return columns
            .sortedByDescending { column -> column.map { it.bounds.centerX() }.average() }
            .flatMap { column -> column.sortedBy { it.bounds.top } }
    }

    private fun rowGroups(rows: List<WordRow>): List<List<WordRow>> {
        if (rows.isEmpty()) return emptyList()
        val sorted = rows.sortedBy { it.sourceTop }
        val groups = mutableListOf<MutableList<WordRow>>()
        sorted.forEach { row ->
            val group = groups.lastOrNull()
            val previous = group?.lastOrNull()
            val maxRowHeight = max(previous?.height ?: row.height, row.height)
            val gap = if (previous == null) Int.MAX_VALUE else row.sourceTop - previous.sourceBottom
            if (previous != null && gap <= max(maxRowHeight * 2, 56)) {
                group += row
            } else {
                groups += mutableListOf(row)
            }
        }
        return groups
    }

    private fun sameSubtitleLine(a: RecognizedWord, b: RecognizedWord): Boolean {
        val tolerance = max(max(a.lineBounds.height(), b.lineBounds.height()) / 2, 8)
        val sameHorizontalLine = kotlin.math.abs(a.lineBounds.centerY() - b.lineBounds.centerY()) <= tolerance
        if (sameHorizontalLine) return true
        if (!isPortrait()) return false

        val xTolerance = max(max(a.lineBounds.width(), b.lineBounds.width()), 18)
        val verticalGap = max(0, max(a.lineBounds.top, b.lineBounds.top) - min(a.lineBounds.bottom, b.lineBounds.bottom))
        return kotlin.math.abs(a.lineBounds.centerX() - b.lineBounds.centerX()) <= xTolerance &&
            verticalGap <= max(max(a.lineBounds.height(), b.lineBounds.height()) * 2, 80)
    }

    private fun isVerticalSubtitleRow(words: List<RecognizedWord>): Boolean {
        if (words.size < 2) return false
        val left = words.minOf { it.lineBounds.left }
        val right = words.maxOf { it.lineBounds.right }
        val top = words.minOf { it.lineBounds.top }
        val bottom = words.maxOf { it.lineBounds.bottom }
        return bottom - top > max(right - left, 1) * 2
    }

    private fun currentScreenWidth(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.width()
        } else {
            @Suppress("DEPRECATION")
            android.util.DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }.widthPixels
        }
    }

    private fun currentScreenHeight(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            @Suppress("DEPRECATION")
            android.util.DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }.heightPixels
        }
    }

    private fun isPortrait(): Boolean = currentScreenHeight() >= currentScreenWidth()

    private fun definitionCardX(word: RecognizedWord): Int {
        val cardWidth = min((currentScreenWidth() * 0.46f).toInt(), 760)
        val preferred = word.bounds.left
        return preferred.coerceIn(24, max(currentScreenWidth() - cardWidth - 24, 24))
    }

    private fun definitionCardY(word: RecognizedWord): Int {
        val above = word.lineBounds.top - 180
        val below = word.lineBounds.bottom + 28
        return if (above > 60) {
            above
        } else {
            below.coerceAtMost(max(currentScreenHeight() - 240, 80))
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "字幕点词悬浮按钮",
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
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("字幕点词悬浮按钮已开启")
            .setContentText("回到视频后点击“识别”提取当前字幕")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "overlay_button"
        private const val NOTIFICATION_ID = 1002
        private const val KEY_WORD_LAYER_OFFSET_X = "word_layer_offset_x"
        private const val KEY_WORD_LAYER_OFFSET_Y = "word_layer_offset_y"
    }
}

private data class WordRow(
    val words: List<RecognizedWord>,
    val height: Int,
    val sourceTop: Int,
    val sourceBottom: Int,
    val lineLeft: Int,
    val vertical: Boolean
)

private data class DisplayWord(
    val word: RecognizedWord,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val textSizePx: Float,
    val isPhrase: Boolean
)

private class WordOverlayView(
    context: Context,
    private val words: List<DisplayWord>,
    private val onWordClick: (RecognizedWord) -> Unit
) : View(context) {
    var offsetX: Int = 0
        private set
    var offsetY: Int = 0
        private set

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00F5FF.toInt()
        isFakeBoldText = true
        setShadowLayer(4f, 0f, 0f, Color.BLACK)
    }
    private val touchRects = mutableListOf<Pair<RectF, RecognizedWord>>()

    fun setOffset(x: Int, y: Int) {
        offsetX = x
        offsetY = y
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        touchRects.clear()
        words.forEach { item ->
            textPaint.textSize = item.textSizePx
            textPaint.color = if (item.isPhrase) 0xFFFFD166.toInt() else 0xFF00F5FF.toInt()
            val metrics = textPaint.fontMetrics
            val top = item.top + offsetY
            val baseline = top + (item.height - metrics.bottom + metrics.top) / 2f - metrics.top
            val x = (item.left + offsetX).toFloat()
            canvas.drawText(item.word.text, x, baseline, textPaint)
            touchRects += RectF(
                x - 24f,
                top - 28f,
                x + maxOf(textPaint.measureText(item.word.text), item.width.toFloat()) + 24f,
                top + item.height + 28f
            ) to item.word
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val hit = touchRects.lastOrNull { (rect, _) -> rect.contains(event.x, event.y) }?.second
            ?: nearestWordOnSameLine(event.x, event.y)
        if (hit != null) {
            onWordClick(hit)
            return true
        }
        return true
    }

    private fun nearestWordOnSameLine(x: Float, y: Float): RecognizedWord? {
        val nearest = touchRects
            .filter { (rect, _) -> y >= rect.top - 48f && y <= rect.bottom + 48f }
            .minByOrNull { (rect, _) ->
                when {
                    x < rect.left -> rect.left - x
                    x > rect.right -> x - rect.right
                    else -> 0f
                }
            }
            ?: return null
        val distance = when {
            x < nearest.first.left -> nearest.first.left - x
            x > nearest.first.right -> x - nearest.first.right
            else -> 0f
        }
        return nearest.second.takeIf { distance <= 180f }
    }
}
