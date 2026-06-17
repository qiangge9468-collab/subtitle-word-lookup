package com.codex.subtitlewordlookup.ocr

import android.graphics.Rect

data class RecognizedWord(
    val text: String,
    val lookupText: String,
    val bounds: Rect,
    val lineBounds: Rect,
    val fontSizePx: Int
)

sealed class OcrResult {
    data class Success(val words: List<RecognizedWord>) : OcrResult()
    data class Failure(val message: String) : OcrResult()
}

object OcrBus {
    private val listeners = linkedSetOf<(OcrResult) -> Unit>()

    fun addListener(listener: (OcrResult) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (OcrResult) -> Unit) {
        listeners -= listener
    }

    fun publish(words: List<RecognizedWord>) {
        publish(OcrResult.Success(words))
    }

    fun publishFailure(message: String) {
        publish(OcrResult.Failure(message))
    }

    private fun publish(result: OcrResult) {
        listeners.toList().forEach { it(result) }
    }
}
