package com.example.service

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class OcrTextBlockBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

object OcrHelper {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String {
        val image = InputImage.fromBitmap(bitmap, 0)
        return runRecognition(image)?.text.orEmpty()
    }

    /**
     * Runs a single ML Kit OCR pass and separates text blocks into isolated split-screen panels
     * (Left vs Right in landscape/wide split, or Top vs Bottom in portrait split) so simultaneous
     * offers from two ride apps never merge into one calculation.
     */
    suspend fun recognizeBitmapPanels(bitmap: Bitmap): List<String> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = runRecognition(image) ?: return emptyList()
        val boxes = result.textBlocks.mapNotNull { block ->
            val rect = block.boundingBox ?: return@mapNotNull null
            val cleaned = block.text.trim()
            if (cleaned.isEmpty()) return@mapNotNull null
            OcrTextBlockBox(
                text = cleaned,
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom
            )
        }
        if (boxes.isEmpty()) {
            val fallback = result.text.trim()
            return if (fallback.isNotEmpty()) listOf(fallback) else emptyList()
        }
        return splitBlocksIntoPanels(boxes, bitmap.width, bitmap.height)
    }

    suspend fun recognizeUri(context: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        return runRecognition(image)?.text.orEmpty()
    }

    internal fun splitBlocksIntoPanels(
        blocks: List<OcrTextBlockBox>,
        width: Int,
        height: Int
    ): List<String> {
        if (blocks.isEmpty()) return emptyList()

        val midX = width / 2
        val midY = height / 2

        // 1. Check horizontal split-screen (side-by-side panes, typical on tablets)
        val xCrossMargin = (width * 0.12f).toInt().coerceAtLeast(16)
        val hasCenterCrossHorizontal = blocks.any {
            it.left < (midX - xCrossMargin) && it.right > (midX + xCrossMargin)
        }
        val leftBlocks = blocks.filter { it.centerX < midX }
        val rightBlocks = blocks.filter { it.centerX >= midX }

        if (!hasCenterCrossHorizontal && leftBlocks.isNotEmpty() && rightBlocks.isNotEmpty()) {
            return listOf(
                joinSortedBlocks(leftBlocks),
                joinSortedBlocks(rightBlocks)
            ).filter { it.isNotBlank() }
        }

        // 2. Check vertical split-screen (top/bottom panes, typical in portrait mode)
        if (height > width) {
            val yCrossMargin = (height * 0.08f).toInt().coerceAtLeast(16)
            val hasCenterCrossVertical = blocks.any {
                it.top < (midY - yCrossMargin) && it.bottom > (midY + yCrossMargin)
            }
            val topBlocks = blocks.filter { it.centerY < midY }
            val bottomBlocks = blocks.filter { it.centerY >= midY }

            if (!hasCenterCrossVertical && topBlocks.isNotEmpty() && bottomBlocks.isNotEmpty()) {
                return listOf(
                    joinSortedBlocks(topBlocks),
                    joinSortedBlocks(bottomBlocks)
                ).filter { it.isNotBlank() }
            }
        }

        // 3. Single full-screen app
        return listOf(joinSortedBlocks(blocks)).filter { it.isNotBlank() }
    }

    private fun joinSortedBlocks(blocks: List<OcrTextBlockBox>): String {
        return blocks
            .sortedWith(compareBy<OcrTextBlockBox> { it.top }.thenBy { it.left })
            .joinToString("\n") { it.text }
    }

    private suspend fun runRecognition(image: InputImage): Text? {
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                }
        }
    }
}
