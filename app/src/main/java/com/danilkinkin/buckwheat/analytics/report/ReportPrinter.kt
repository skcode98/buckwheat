package com.danilkinkin.buckwheat.analytics.report

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReportPrinter(
    private val filename: String,
    private val report: PeriodReport,
    private val labels: ReportLabels,
    private val scope: CoroutineScope,
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?, newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?,
    ) {
        if (cancellationSignal.isCanceled || NumberDisplayConfig.maskAmounts) return callback.onLayoutCancelled()
        val info = PrintDocumentInfo.Builder(filename)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PdfReportWriter.pageCount(report)).build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>, destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal, callback: WriteResultCallback,
    ) {
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.AutoCloseOutputStream(destination).use { stream ->
                        PdfReportWriter.write(stream, report, labels) { index ->
                            cancellationSignal.throwIfCanceled()
                            check(!NumberDisplayConfig.maskAmounts)
                            pages.any { index in it.start..it.end }
                        }
                    }
                }
            }
            when {
                cancellationSignal.isCanceled || NumberDisplayConfig.maskAmounts -> callback.onWriteCancelled()
                result.isFailure -> callback.onWriteFailed(null)
                else -> callback.onWriteFinished(pages.copyOf())
            }
        }
    }
}
