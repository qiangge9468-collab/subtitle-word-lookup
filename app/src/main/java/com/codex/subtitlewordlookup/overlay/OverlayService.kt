package com.codex.subtitlewordlookup.overlay

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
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
        makeDraggable(captureButton, params)
        windowManager.addView(captureButton, params)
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
            val groupHeight = group.sumOf { it.height } + rowGap * (group.size - 1).coerceAtLeast(0)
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
                displayWords += displayWordsForRow(row, nextTop)
                nextTop += row.height + rowGap
            }
        }

        layer.addView(
            WordOverlayView(this, displayWords, ::showDefinition),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        addWordLayerCloseButton(layer)

        layer.postDelayed({ clearWordLayer() }, wordLayerTimeoutMs())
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
        card.postDelayed({ removeView(card) }, 3200)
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
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> moved
                else -> false
            }
        }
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
                textSizePx = overlayTextSizePx(word)
            )
            val spaceWidth = paint.measureText("  ").coerceAtLeast(row.height * 0.36f)
            cursor += textWidth + spaceWidth
        }
        return result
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
            WordRow(
                words = rowWords.sortedBy { it.bounds.left },
                height = rowHeight,
                sourceTop = rowWords.minOf { it.lineBounds.top },
                sourceBottom = rowWords.maxOf { it.lineBounds.bottom },
                lineLeft = rowWords.minOf { it.lineBounds.left }
            )
        }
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
        return kotlin.math.abs(a.lineBounds.centerY() - b.lineBounds.centerY()) <= tolerance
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
    }
}

private data class WordRow(
    val words: List<RecognizedWord>,
    val height: Int,
    val sourceTop: Int,
    val sourceBottom: Int,
    val lineLeft: Int
)

private data class DisplayWord(
    val word: RecognizedWord,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val textSizePx: Float
)

private class WordOverlayView(
    context: Context,
    private val words: List<DisplayWord>,
    private val onWordClick: (RecognizedWord) -> Unit
) : View(context) {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00F5FF.toInt()
        isFakeBoldText = true
        setShadowLayer(4f, 0f, 0f, Color.BLACK)
    }
    private val touchRects = mutableListOf<Pair<RectF, RecognizedWord>>()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        touchRects.clear()
        words.forEach { item ->
            textPaint.textSize = item.textSizePx
            val metrics = textPaint.fontMetrics
            val baseline = item.top + (item.height - metrics.bottom + metrics.top) / 2f - metrics.top
            val x = item.left.toFloat()
            canvas.drawText(item.word.text, x, baseline, textPaint)
            touchRects += RectF(
                x - 8f,
                item.top.toFloat(),
                x + maxOf(textPaint.measureText(item.word.text), item.width.toFloat()) + 8f,
                (item.top + item.height).toFloat()
            ) to item.word
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val hit = touchRects.lastOrNull { (rect, _) -> rect.contains(event.x, event.y) }?.second
        if (hit != null) {
            onWordClick(hit)
            return true
        }
        return false
    }
}
