package com.danilkinkin.buckwheat.screenshotimport

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// ML Kit OCR entry points, moved verbatim from ScreenshotSpendImport.kt (module
// split slice A) so the app module no longer compiles against ML Kit directly.
// Same package + signatures: callers in the app module are unchanged.

suspend fun recognizeTextFromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val image = InputImage.fromFilePath(context, uri)
    recognizeText(image)
}

suspend fun recognizeTextFromBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
    val image = InputImage.fromBitmap(bitmap, 0)
    recognizeText(image)
}

private suspend fun recognizeText(image: InputImage): String = suspendCancellableCoroutine { cont ->
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    recognizer.process(image)
        .addOnSuccessListener { result ->
            cont.resume(result.text.orEmpty())
            recognizer.close()
        }
        .addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
            recognizer.close()
        }
}
