package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.graphics.Bitmap
import android.net.Uri
import com.danilkinkin.buckwheat.screenshotimport.OcrDocument
import com.danilkinkin.buckwheat.screenshotimport.OcrLine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BillAiFallbackTest {

    private val uri = Uri.parse("content://test/receipt")
    private val date = Date(1_700_000_000_000L)

    private fun doc(vararg lines: String): OcrDocument =
        OcrDocument(lines.mapIndexed { index, text -> OcrLine(text, 0, index * 20, 400, index * 20 + 18) })

    private fun strongDoc() = doc(
        "SHOP COFFEE CORNER AND SNACKS",
        "Coffee 50.00",
        "TOTAL 50.00",
    )

    private fun weakDoc() = doc("SHOP", "Coffee")

    private class FakePreprocessor : ReceiptImagePreprocessor {
        var enhanceCalls = 0
        override suspend fun decode(uri: Uri): Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        override fun enhance(source: Bitmap): Bitmap {
            enhanceCalls++
            return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        }
    }

    private class FakeRecognizer(private val documents: List<OcrDocument>) : ReceiptTextRecognizer {
        constructor(vararg documents: OcrDocument) : this(documents.toList())

        var calls = 0
        override suspend fun recognize(bitmap: Bitmap): OcrDocument {
            val result = documents[calls.coerceAtMost(documents.lastIndex)]
            calls++
            return result
        }
    }

    private class FakeAi(private val result: BillAiParseResult) : BillAiParser {
        var calls = 0
        override suspend fun parse(ocrText: String): BillAiParseResult {
            calls++
            return result
        }
    }

    private class FakeVision(private val result: BillAiParseResult) : BillVisionAiParser {
        var calls = 0
        override suspend fun parse(imageUri: Uri): BillAiParseResult {
            calls++
            return result
        }
    }

    private val extraction = BillAiExtraction(
        merchant = "AI Shop",
        date = date,
        total = BigDecimal("60.00"),
        tax = null,
        discount = null,
        items = listOf(BillAiItem("Coffee", BigDecimal.ONE, BigDecimal("60.00"), BigDecimal("60.00"))),
    )

    private fun scanner(
        recognizer: FakeRecognizer,
        local: FakeAi,
        homaie: FakeVision = FakeVision(BillAiParseResult(null)),
        vision: FakeVision = FakeVision(BillAiParseResult(null)),
    ): BillReceiptScanner = BillReceiptScanner(
        preprocessor = FakePreprocessor(),
        recognizer = recognizer,
        parser = BillOcrParser(),
        geminiVision = vision,
        homaieVision = homaie,
        localAi = local,
    )

    @Test
    fun splitReceiptColumnsAreReadAsRowsWithoutAi() = runBlocking {
        val rows = listOf(
            "Milk" to "49.75", "Bread" to "75.25", "SUBTOTAL" to "125.00",
            "DISCOUNT" to "5.00", "TAX" to "6.00", "TOTAL INR" to "126.00",
        )
        val labels = rows.mapIndexed { i, row -> OcrLine(row.first, 0, i * 30, 120, i * 30 + 20) }
        val prices = rows.mapIndexed { i, row -> OcrLine(row.second, 300, i * 30 + 1, 410, i * 30 + 21) }
        val units = listOf(OcrLine("1 x 49.75", 130, 0, 265, 20), OcrLine("1 x 75.25", 130, 30, 265, 50))
        val local = FakeAi(BillAiParseResult(null))
        val result = scanner(FakeRecognizer(OcrDocument(labels + units + prices)), local)
            .scan(uri, "Market", date, null)
        val draft = requireNotNull(result.draft)
        assertEquals(listOf("Milk", "Bread"), draft.items.map { it.itemName })
        assertEquals(listOf("49.75", "75.25"), draft.items.map { it.lineTotal.toPlainString() })
        assertEquals(0, BigDecimal("126").compareTo(requireNotNull(draft.extractedTotal)))
        assertEquals(0, BigDecimal("5").compareTo(requireNotNull(draft.discountTotal)))
        assertEquals(0, BigDecimal("6").compareTo(requireNotNull(draft.taxTotal)))
        assertEquals(0, local.calls)
    }

    @Test
    fun strongRulesResultSkipsAiEntirely() = runBlocking {
        val local = FakeAi(BillAiParseResult(extraction))
        val outcome = scanner(FakeRecognizer(strongDoc()), local).scan(uri, "Fallback", date, null)

        assertEquals(BillScanSource.RULES, outcome.source)
        assertEquals(0, local.calls)
        assertNotNull(outcome.draft?.extractedTotal)
    }

    @Test
    fun weakRulesResultUsesLocalAiWhenOnlineStepsFail() = runBlocking {
        val local = FakeAi(BillAiParseResult(extraction))
        val outcome = scanner(FakeRecognizer(weakDoc()), local).scan(uri, null, date, null)

        assertEquals(BillScanSource.LOCAL_AI, outcome.source)
        assertEquals(1, local.calls)
        assertEquals(1, outcome.draft?.items?.size)
        assertTrue(outcome.draft!!.items[0].aiAssisted)
    }

    @Test
    fun homaieVisionRunsAfterGeminiFails() = runBlocking {
        val local = FakeAi(BillAiParseResult(null))
        val homaie = FakeVision(BillAiParseResult(extraction))
        val outcome = scanner(FakeRecognizer(weakDoc()), local, homaie = homaie).scan(uri, null, date, null)

        assertEquals(BillScanSource.CLOUD_AI, outcome.source)
        assertEquals(1, homaie.calls)
        assertEquals(0, local.calls)
    }

    @Test
    fun bothAiFailuresKeepRulesDraftAndSurfaceError() = runBlocking {
        val local = FakeAi(BillAiParseResult(null, error = "not configured"))
        val outcome = scanner(FakeRecognizer(weakDoc()), local).scan(uri, null, date, null)

        assertEquals(BillScanSource.RULES, outcome.source)
        assertEquals("not configured", outcome.aiError)
        assertNotNull(outcome.draft)
        assertTrue(outcome.draft!!.items.isEmpty())
    }

    @Test
    fun secondOcrPassRunsOnlyWhenFirstIsWeakAndKeepsBetterDocument() = runBlocking {
        val preprocessor = FakePreprocessor()
        val recognizer = FakeRecognizer(weakDoc(), strongDoc())
        val scanner = BillReceiptScanner(
            preprocessor = preprocessor,
            recognizer = recognizer,
            parser = BillOcrParser(),
            geminiVision = FakeVision(BillAiParseResult(null)),
            homaieVision = FakeVision(BillAiParseResult(null)),
            localAi = FakeAi(BillAiParseResult(null)),
        )

        val outcome = scanner.scan(uri, null, date, null)

        assertEquals(2, recognizer.calls)
        assertEquals(1, preprocessor.enhanceCalls)
        assertNotNull(outcome.draft?.extractedTotal)
        assertEquals(0, BigDecimal("50.00").compareTo(outcome.draft!!.extractedTotal))
    }

    @Test
    fun secondOcrPassSkippedWhenFirstDocumentIsStrong() = runBlocking {
        val preprocessor = FakePreprocessor()
        val recognizer = FakeRecognizer(strongDoc())
        val scanner = BillReceiptScanner(
            preprocessor = preprocessor,
            recognizer = recognizer,
            parser = BillOcrParser(),
            geminiVision = FakeVision(BillAiParseResult(null)),
            homaieVision = FakeVision(BillAiParseResult(null)),
            localAi = FakeAi(BillAiParseResult(null)),
        )

        scanner.scan(uri, null, date, null)

        assertEquals(1, recognizer.calls)
        assertEquals(0, preprocessor.enhanceCalls)
    }

    @Test
    fun geminiVisionIsTriedBeforeLocalAi() = runBlocking {
        val vision = FakeVision(BillAiParseResult(extraction))
        val local = FakeAi(BillAiParseResult(extraction))
        val outcome = scanner(FakeRecognizer(weakDoc()), local, vision = vision).scan(uri, null, date, null)

        assertEquals(BillScanSource.CLOUD_AI, outcome.source)
        assertEquals(1, vision.calls)
        assertEquals(0, local.calls)
        assertEquals(1, outcome.draft?.items?.size)
    }

    @Test
    fun geminiVisionFailureFallsThroughToLocalAi() = runBlocking {
        val vision = FakeVision(BillAiParseResult(null, error = "no key"))
        val local = FakeAi(BillAiParseResult(extraction))
        val outcome = scanner(FakeRecognizer(weakDoc()), local, vision = vision).scan(uri, null, date, null)

        assertEquals(BillScanSource.LOCAL_AI, outcome.source)
        assertEquals(1, vision.calls)
        assertEquals(1, local.calls)
        // The on-device fallback succeeded, so the cloud error must not be shown
        // as a dead-end message over a usable draft.
        assertNull(outcome.aiError)
    }

    @Test
    fun aiFailureIsNotShownOverUsableRulesDraft() = runBlocking {
        val local = FakeAi(BillAiParseResult(null, error = "offline"))
        val outcome = scanner(FakeRecognizer(doc("SHOP", "Coffee 50.00")), local)
            .scan(uri, null, date, null)

        assertEquals(BillScanSource.RULES, outcome.source)
        assertEquals(1, outcome.draft?.items?.size)
        assertNull(outcome.aiError)
    }
}
