package com.danilkinkin.buckwheat.statementimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Renders each PDF page to a bitmap and OCRs it with ML Kit (same recognizer as the
// screenshot import). Returns recognized text lines in reading order; statement
// structure is recovered afterwards by StatementParser.parseTextLines.
suspend fun extractPdfTextLines(context: Context, uri: Uri): List<String> =
    withContext(Dispatchers.IO) {
        val lines = mutableListOf<String>()
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (pageIndex in 0 until renderer.pageCount) {
                    val page = renderer.openPage(pageIndex)
                    try {
                        val width = (page.width * 2).coerceAtLeast(1)
                        val height = (page.height * 2).coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            // PdfRenderer does not clear the bitmap in DISPLAY mode: without
                            // this the page renders black-on-transparent and OCR sees nothing.
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            // Diagnostic: sampled transparent pixel count (no image data logged).
                            var transparent = 0
                            var sampled = 0
                            for (y in 0 until bitmap.height step 8) {
                                for (x in 0 until bitmap.width step 8) {
                                    if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) == 0) transparent++
                                    sampled++
                                }
                            }
                            Log.i("PdfStatementExtractor", "page $pageIndex transparentSamples=$transparent/$sampled")
                            lines += recognizeLineTexts(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                    } finally {
                        page.close()
                    }
                }
            }
        } ?: throw IllegalStateException("Unable to open selected PDF file")
        // Count only — OCR line contents are financial data and must not hit logcat.
        Log.i("PdfStatementExtractor", "OCR lines extracted: ${lines.size}")
        lines
    }

private suspend fun recognizeLineTexts(bitmap: Bitmap): List<String> =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val pageLines = result.textBlocks.flatMap { it.lines }.map { it.text }
                if (cont.isActive) cont.resume(pageLines)
                recognizer.close()
            }
            .addOnFailureListener { e ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(e)
            }
    }
