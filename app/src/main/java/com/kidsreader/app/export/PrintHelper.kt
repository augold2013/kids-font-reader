package com.kidsreader.app.export

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.model.ReadingSettings
import com.kidsreader.app.core.model.ReadingTheme
import com.kidsreader.app.ui.theme.readingPalette
import java.io.FileOutputStream

/**
 * 系统打印：用与 PDF 导出完全相同的 A4 分页与坐标绘制生成 PDF 字节，交给系统 PrintManager。
 * 打印固定使用浅色（白纸）配色以节省墨水；字号、行高、字距、标注比例仍按当前阅读设置。
 */
object PrintHelper {

    fun print(
        context: Context,
        jobName: String,
        document: AnnotatedDocument,
        settings: ReadingSettings,
    ): Boolean {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val colors = readingPalette(ReadingTheme.LIGHT).toExportColors()
        val adapter = PdfPrintAdapter(jobName, document, settings, colors)
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        return try {
            printManager.print(jobName, adapter, attributes)
            true
        } catch (e: Exception) {
            false
        }
    }

    private class PdfPrintAdapter(
        private val jobName: String,
        private val document: AnnotatedDocument,
        private val settings: ReadingSettings,
        private val colors: ExportColors,
    ) : PrintDocumentAdapter() {

        private var cached: PdfExportResult? = null

        private fun result(): PdfExportResult =
            cached ?: PdfExporter.exportBytes(document, settings, colors).also { cached = it }

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            try {
                val pdf = result()
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pdf.pageCount)
                    .build()
                callback.onLayoutFinished(info, oldAttributes != newAttributes)
            } catch (e: Exception) {
                callback.onLayoutFailed(e.message ?: "生成打印内容失败")
            }
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            if (destination == null) {
                callback.onWriteFailed("无效的打印目标")
                return
            }
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            try {
                val pdf = result()
                FileOutputStream(destination.fileDescriptor).use { it.write(pdf.bytes) }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                } else {
                    callback.onWriteFailed(e.message ?: "写入打印文件失败")
                }
            }
        }
    }
}
