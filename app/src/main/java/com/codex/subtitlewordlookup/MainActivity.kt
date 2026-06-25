package com.codex.subtitlewordlookup

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.codex.subtitlewordlookup.data.VocabularyBook
import com.codex.subtitlewordlookup.ocr.ScreenCaptureService
import com.codex.subtitlewordlookup.overlay.OverlayService

class MainActivity : Activity() {
    private val captureRequestCode = 42
    private lateinit var statusText: TextView
    private var captureRequestInFlight = false
    private var showingVocabularyBook = false
    private var selectedVocabularyDate: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        buildUi()
        handleIntent(intent)
    }

    override fun onBackPressed() {
        if (selectedVocabularyDate != null) {
            showVocabularyBook()
        } else if (showingVocabularyBook) {
            buildUi()
        } else {
            super.onBackPressed()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            setIntent(intent)
            handleIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        captureRequestInFlight = false
        if (requestCode == captureRequestCode && resultCode == RESULT_OK && data != null) {
            val intent = Intent(this, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            ContextCompat.startForegroundService(this, intent)
            if (Settings.canDrawOverlays(this)) {
                ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
            }
            Toast.makeText(this, "屏幕识别已准备好，可回到 YouTube 点“识别”", Toast.LENGTH_LONG).show()
            updateStatus()
        } else if (requestCode == captureRequestCode) {
            Toast.makeText(this, "屏幕识别未授权，请选择共享整个屏幕", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 72, 48, 48)
            setBackgroundColor(0xFFF6F8F8.toInt())
        }

        val title = TextView(this).apply {
            text = "字幕点词"
            textSize = 30f
            setTextColor(0xFF102027.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        statusText = TextView(this).apply {
            textSize = 16f
            setTextColor(0xFF334044.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
        }
        root.addView(statusText, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        root.addView(primaryButton("1. 开启悬浮窗权限") {
            if (Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })

        root.addView(primaryButton("2. 授权屏幕识别（选择共享整个屏幕）") { requestScreenCapture() })

        root.addView(primaryButton("3. 启动悬浮点词") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先开启悬浮窗权限", Toast.LENGTH_SHORT).show()
                return@primaryButton
            }
            ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
            Toast.makeText(this, "已显示悬浮按钮，打开 YouTube 后点它识别字幕", Toast.LENGTH_LONG).show()
            updateStatus()
        })

        root.addView(secondaryButton("停止悬浮点词") {
            stopService(Intent(this, OverlayService::class.java))
            stopService(Intent(this, ScreenCaptureService::class.java))
            updateStatus()
        })

        root.addView(secondaryButton("查看生词本") { showVocabularyBook() })

        addTimeoutSetting(root)
        addDefinitionTimeoutSetting(root)

        val tips = TextView(this).apply {
            text = "使用方式：授权屏幕识别时请选择共享整个屏幕。再打开英文字幕，点屏幕上的“识别”悬浮按钮；识别出的单词会覆盖在字幕位置，点单词即可看中文释义。"
            textSize = 14f
            setTextColor(0xFF59686D.toInt())
            setPadding(0, 34, 0, 0)
            gravity = Gravity.CENTER
        }
        root.addView(tips, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        setContentView(root)
        showingVocabularyBook = false
        selectedVocabularyDate = null
        updateStatus()
    }

    private fun primaryButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 16f
            isAllCaps = false
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 12, 0, 0) }
        }
    }

    private fun secondaryButton(label: String, action: () -> Unit): Button {
        return primaryButton(label, action).apply {
            setTextColor(0xFF3C4A50.toInt())
        }
    }

    private fun addTimeoutSetting(root: LinearLayout) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val savedSeconds = prefs.getInt(
            KEY_WORD_LAYER_TIMEOUT_SECONDS,
            DEFAULT_WORD_LAYER_TIMEOUT_SECONDS
        ).coerceIn(MIN_WORD_LAYER_TIMEOUT_SECONDS, MAX_WORD_LAYER_TIMEOUT_SECONDS)

        val label = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF334044.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 4)
        }
        fun updateLabel(seconds: Int) {
            label.text = "词块停留时间：${seconds} 秒"
        }
        updateLabel(savedSeconds)
        root.addView(label, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val seekBar = SeekBar(this).apply {
            max = MAX_WORD_LAYER_TIMEOUT_SECONDS - MIN_WORD_LAYER_TIMEOUT_SECONDS
            progress = savedSeconds - MIN_WORD_LAYER_TIMEOUT_SECONDS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val seconds = MIN_WORD_LAYER_TIMEOUT_SECONDS + progress
                    updateLabel(seconds)
                    if (fromUser) {
                        prefs.edit().putInt(KEY_WORD_LAYER_TIMEOUT_SECONDS, seconds).apply()
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(seekBar, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun addDefinitionTimeoutSetting(root: LinearLayout) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val savedSeconds = prefs.getInt(
            KEY_DEFINITION_CARD_TIMEOUT_SECONDS,
            DEFAULT_DEFINITION_CARD_TIMEOUT_SECONDS
        ).coerceIn(MIN_DEFINITION_CARD_TIMEOUT_SECONDS, MAX_DEFINITION_CARD_TIMEOUT_SECONDS)

        val label = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF334044.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 4)
        }
        fun updateLabel(seconds: Int) {
            label.text = "中文释义停留时间：${seconds} 秒"
        }
        updateLabel(savedSeconds)
        root.addView(label, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val seekBar = SeekBar(this).apply {
            max = MAX_DEFINITION_CARD_TIMEOUT_SECONDS - MIN_DEFINITION_CARD_TIMEOUT_SECONDS
            progress = savedSeconds - MIN_DEFINITION_CARD_TIMEOUT_SECONDS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val seconds = MIN_DEFINITION_CARD_TIMEOUT_SECONDS + progress
                    updateLabel(seconds)
                    if (fromUser) {
                        prefs.edit().putInt(KEY_DEFINITION_CARD_TIMEOUT_SECONDS, seconds).apply()
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(seekBar, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun updateStatus() {
        val overlay = if (Settings.canDrawOverlays(this)) "已开启" else "未开启"
        statusText.text = "悬浮窗权限：$overlay\n屏幕识别：授权时必须选择共享整个屏幕"
    }

    private fun showVocabularyBook() {
        showingVocabularyBook = true
        selectedVocabularyDate = null
        val book = VocabularyBook(this)
        val summaries = book.daySummaries()
        book.close()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 56, 42, 42)
            setBackgroundColor(0xFFF6F8F8.toInt())
        }

        val title = TextView(this).apply {
            text = "生词本"
            textSize = 28f
            setTextColor(0xFF102027.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        root.addView(secondaryButton("返回") { buildUi() })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
        }

        if (summaries.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "还没有记录。看视频时点击单词或短语查看释义后，会自动按日期保存到这里。"
                textSize = 16f
                setTextColor(0xFF59686D.toInt())
                gravity = Gravity.CENTER
                setPadding(0, 80, 0, 0)
            })
        } else {
            summaries.forEach { summary ->
                val itemParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 12)
                }
                list.addView(Button(this).apply {
                    text = "${summary.date}    ${summary.entryCount} 个单词/短语"
                    textSize = 17f
                    isAllCaps = false
                    setTextColor(0xFF102027.toInt())
                    setBackgroundColor(0xFFFFFFFF.toInt())
                    setPadding(22, 18, 22, 18)
                    setOnClickListener { showVocabularyDay(summary.date) }
                }, itemParams)
            }
        }

        val scroll = ScrollView(this).apply {
            addView(list)
        }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(root)
    }

    private fun showVocabularyDay(date: String) {
        showingVocabularyBook = true
        selectedVocabularyDate = date
        val book = VocabularyBook(this)
        val entries = book.entriesForDate(date)
        book.close()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 56, 42, 42)
            setBackgroundColor(0xFFF6F8F8.toInt())
        }

        val title = TextView(this).apply {
            text = "$date  (${entries.size} 个)"
            textSize = 24f
            setTextColor(0xFF102027.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        root.addView(secondaryButton("返回日期列表") { showVocabularyBook() })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
        }

        entries.forEach { entry ->
            val itemParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 10)
            }
            list.addView(TextView(this).apply {
                text = buildString {
                    append(entry.word)
                    if (entry.phonetic.isNotBlank()) append("  /").append(entry.phonetic).append("/")
                    if (entry.lookupCount > 1) append("  ×").append(entry.lookupCount)
                    append("\n").append(entry.meaning)
                }
                textSize = 15f
                setTextColor(0xFF102027.toInt())
                setBackgroundColor(0xFFFFFFFF.toInt())
                setPadding(22, 18, 22, 18)
            }, itemParams)
        }

        val scroll = ScrollView(this).apply {
            addView(list)
        }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(root)
    }
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_REQUEST_CAPTURE) {
            mainHandler.post { requestScreenCapture() }
        }
    }

    private fun requestScreenCapture() {
        if (captureRequestInFlight) return
        captureRequestInFlight = true
        Toast.makeText(this, "下一步请选择“共享整个屏幕”，不要选单个 App", Toast.LENGTH_LONG).show()
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
    }

    companion object {
        const val ACTION_REQUEST_CAPTURE = "com.codex.subtitlewordlookup.REQUEST_CAPTURE"
        const val PREFS_NAME = "subtitle_word_lookup_settings"
        const val KEY_WORD_LAYER_TIMEOUT_SECONDS = "word_layer_timeout_seconds"
        const val KEY_DEFINITION_CARD_TIMEOUT_SECONDS = "definition_card_timeout_seconds"
        const val MIN_WORD_LAYER_TIMEOUT_SECONDS = 5
        const val MAX_WORD_LAYER_TIMEOUT_SECONDS = 60
        const val DEFAULT_WORD_LAYER_TIMEOUT_SECONDS = 30
        const val MIN_DEFINITION_CARD_TIMEOUT_SECONDS = 3
        const val MAX_DEFINITION_CARD_TIMEOUT_SECONDS = 30
        const val DEFAULT_DEFINITION_CARD_TIMEOUT_SECONDS = 8
    }
}
