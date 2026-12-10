package com.example.printing

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
import java.io.File
import java.io.FileOutputStream

enum class PdfPaperFormat { THERMAL_58MM, THERMAL_80MM, A4 }

object InvoicePdfGenerator {

    fun generateInvoicePdf(
        context: Context,
        business: BusinessEntity,
        invoice: InvoiceEntity,
        sale: SaleEntity?,
        saleItems: List<SaleItemEntity>,
        format: PdfPaperFormat
    ): File {
        val pageWidth = when (format) {
            PdfPaperFormat.THERMAL_58MM -> 165 // ~58mm in points (72dpi)
            PdfPaperFormat.THERMAL_80MM -> 227 // ~80mm in points
            PdfPaperFormat.A4 -> 595
        }
        val estimatedHeight = when (format) {
            PdfPaperFormat.A4 -> 842
            else -> 420 + (saleItems.size * 28)
        }

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, estimatedHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val margin = if (format == PdfPaperFormat.A4) 36f else 10f
        val contentWidth = (pageWidth - margin * 2).toInt()
        var y = if (format == PdfPaperFormat.A4) 36f else 16f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (format == PdfPaperFormat.A4) 18f else 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (format == PdfPaperFormat.A4) 11f else 8f
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = if (format == PdfPaperFormat.A4) 10f else 7f
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        y = drawWrappedText(canvas, business.name, titlePaint, contentWidth, margin, y, Layout.Alignment.ALIGN_CENTER)
        if (business.address.isNotBlank()) {
            y = drawWrappedText(canvas, business.address, mutedPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_CENTER)
        }
        if (business.phone.isNotBlank()) {
            y = drawWrappedText(canvas, "هاتف: ${business.phone}", mutedPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_CENTER)
        }
        if (business.taxNumber.isNotBlank()) {
            y = drawWrappedText(canvas, "الرقم الضريبي: ${business.taxNumber}", mutedPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_CENTER)
        }

        y += 6f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        val typeLabel = InvoiceType.entries.firstOrNull { it.name == invoice.invoiceType }?.arLabel ?: "فاتورة"
        y = drawWrappedText(canvas, "$typeLabel #${invoice.invoiceNumber}", titlePaint, contentWidth, margin, y, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "التاريخ: ${formatDateTime(invoice.createdAt, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "الطرف: ${invoice.partyName}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        if (invoice.employeeName.isNotBlank()) {
            y = drawWrappedText(canvas, "الموظف: ${invoice.employeeName}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        }

        y += 6f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        if (saleItems.isNotEmpty()) {
            for (item in saleItems) {
                val variantTxt = if (item.variantLabel.isNotBlank()) " (${item.variantLabel})" else ""
                val line = "${item.productName}$variantTxt — ${formatQty(item.quantity)} × ${formatEgp(item.unitPrice, true)} = ${formatEgp(item.lineTotal, true)}"
                y = drawWrappedText(canvas, line, bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
            }
        } else if (invoice.itemsSummary.isNotBlank()) {
            y = drawWrappedText(canvas, invoice.itemsSummary, bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        }

        y += 6f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        if (sale != null) {
            y = drawWrappedText(canvas, "الإجمالي الفرعي: ${formatEgp(sale.subtotal, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
            if (sale.discountAmount > 0.0) {
                y = drawWrappedText(canvas, "الخصم: ${formatEgp(sale.discountAmount, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
            }
            if (sale.taxAmount > 0.0) {
                y = drawWrappedText(canvas, "الضريبة: ${formatEgp(sale.taxAmount, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
            }
        }
        y = drawWrappedText(canvas, "الإجمالي النهائي: ${formatEgp(invoice.totalAmount, true)}", titlePaint, contentWidth, margin, y + 4f, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "المدفوع: ${formatEgp(invoice.paidAmount, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        if (invoice.remainingAmount > 0.0) {
            y = drawWrappedText(canvas, "المتبقي (آجل): ${formatEgp(invoice.remainingAmount, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        }

        val qrSize = if (format == PdfPaperFormat.A4) 96 else 72
        BarcodeGenerator.generateQrBitmap(
            "SMARTPOS|${business.name}|${invoice.invoiceNumber}|${invoice.totalAmount}",
            qrSize
        )?.let { qr ->
            y += 10f
            canvas.drawBitmap(qr, (pageWidth - qrSize) / 2f, y, null)
            y += qrSize + 6f
        }

        if (business.receiptFooter.isNotBlank()) {
            drawWrappedText(canvas, business.receiptFooter, mutedPaint, contentWidth, margin, y + 4f, Layout.Alignment.ALIGN_CENTER)
        }

        doc.finishPage(page)

        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val safeNo = invoice.invoiceNumber.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(dir, "invoice_${safeNo}.pdf")
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun generateBarcodeLabelPdf(
        context: Context,
        businessName: String,
        productName: String,
        sku: String,
        barcode: String,
        price: Double,
        copies: Int = 6
    ): File {
        val pageWidth = 595
        val pageHeight = 842
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 8f
        }
        val borderPaint = Paint().apply {
            color = Color.LTGRAY
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }

        val cols = 2
        val cellW = 250f
        val cellH = 120f
        val startX = 36f
        val startY = 36f
        val gap = 20f
        val barcodeBmp = BarcodeGenerator.generateBarcodeBitmap(barcode, 220, 52)

        val count = copies.coerceIn(1, 10)
        for (i in 0 until count) {
            val col = i % cols
            val row = i / cols
            val x = startX + col * (cellW + gap)
            val y = startY + row * (cellH + gap)
            canvas.drawRect(x, y, x + cellW, y + cellH, borderPaint)
            var cy = drawWrappedText(canvas, "$businessName — $productName", labelPaint, (cellW - 16).toInt(), x + 8f, y + 8f, Layout.Alignment.ALIGN_CENTER)
            barcodeBmp?.let { bmp ->
                canvas.drawBitmap(bmp, x + 15f, cy + 4f, null)
                cy += bmp.height + 6f
            }
            drawWrappedText(canvas, "$sku  |  ${formatEgp(price, true)}", subPaint, (cellW - 16).toInt(), x + 8f, cy + 2f, Layout.Alignment.ALIGN_CENTER)
        }

        doc.finishPage(page)
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val file = File(dir, "labels_${sku}.pdf")
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun generateCustomerStatementPdf(
        context: Context,
        business: BusinessEntity,
        customer: CustomerEntity,
        sales: List<SaleEntity>,
        payments: List<PaymentEntity>
    ): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f
        }

        var y = 36f
        val w = 523
        y = drawWrappedText(canvas, "كشف حساب عميل — ${business.name}", titlePaint, w, 36f, y, Layout.Alignment.ALIGN_CENTER)
        y = drawWrappedText(canvas, "العميل: ${customer.name} (${customer.phone})", bodyPaint, w, 36f, y + 10f, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "إجمالي المشتريات: ${formatEgp(customer.totalPurchases)} | المدفوع: ${formatEgp(customer.paidAmount)} | المتبقي: ${formatEgp(customer.balanceDue)}", bodyPaint, w, 36f, y + 6f, Layout.Alignment.ALIGN_NORMAL)

        y += 14f
        y = drawWrappedText(canvas, "سجل الفواتير:", titlePaint, w, 36f, y, Layout.Alignment.ALIGN_NORMAL)
        sales.take(15).forEach { sale ->
            y = drawWrappedText(canvas, "${sale.invoiceNumber} — ${formatDateTime(sale.createdAt)} — الإجمالي ${formatEgp(sale.totalAmount)} (متبقي ${formatEgp(sale.remainingAmount)})", bodyPaint, w, 36f, y + 4f, Layout.Alignment.ALIGN_NORMAL)
        }

        y += 12f
        y = drawWrappedText(canvas, "سجل المدفوعات:", titlePaint, w, 36f, y, Layout.Alignment.ALIGN_NORMAL)
        payments.take(15).forEach { pay ->
            y = drawWrappedText(canvas, "${formatDateTime(pay.createdAt)} — دفعة ${formatEgp(pay.amount)} (${pay.notes})", bodyPaint, w, 36f, y + 4f, Layout.Alignment.ALIGN_NORMAL)
        }

        doc.finishPage(page)
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val file = File(dir, "statement_${customer.id}.pdf")
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun generatePurchaseBillPdf(
        context: Context,
        business: BusinessEntity,
        purchase: PurchaseEntity,
        items: List<PurchaseItemEntity>
    ): File {
        val pageWidth = 595
        val estimatedHeight = maxOf(842, 340 + (items.size * 28))
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, estimatedHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val margin = 36f
        val contentWidth = (pageWidth - margin * 2).toInt()
        var y = 36f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 10f
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        y = drawWrappedText(canvas, business.name, titlePaint, contentWidth, margin, y, Layout.Alignment.ALIGN_CENTER)
        if (business.phone.isNotBlank()) {
            y = drawWrappedText(canvas, "هاتف: ${business.phone}", mutedPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_CENTER)
        }
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        val docType = if (purchase.isReturn) "إشعار مرتجع مشتريات" else "فاتورة مشتريات من مورد"
        y = drawWrappedText(canvas, "$docType #${purchase.invoiceNumber}", titlePaint, contentWidth, margin, y, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "المورد: ${purchase.supplierName}", bodyPaint, contentWidth, margin, y + 4f, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "التاريخ: ${formatDateTime(purchase.createdAt, true)}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        if (purchase.employeeName.isNotBlank()) {
            y = drawWrappedText(canvas, "المسؤول: ${purchase.employeeName}", bodyPaint, contentWidth, margin, y + 2f, Layout.Alignment.ALIGN_NORMAL)
        }

        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        if (items.isNotEmpty()) {
            items.forEach { item ->
                val line = "${item.productName} — ${formatQty(item.quantity)} × ${formatEgp(item.unitCost, true)} = ${formatEgp(item.lineTotal, true)}"
                y = drawWrappedText(canvas, line, bodyPaint, contentWidth, margin, y + 3f, Layout.Alignment.ALIGN_NORMAL)
            }
        } else if (purchase.itemsSummary.isNotBlank()) {
            y = drawWrappedText(canvas, purchase.itemsSummary, bodyPaint, contentWidth, margin, y + 3f, Layout.Alignment.ALIGN_NORMAL)
        }

        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 8f

        y = drawWrappedText(canvas, "الإجمالي: ${formatEgp(purchase.totalAmount, true)}", titlePaint, contentWidth, margin, y, Layout.Alignment.ALIGN_NORMAL)
        y = drawWrappedText(canvas, "المدفوع: ${formatEgp(purchase.paidAmount, true)}", bodyPaint, contentWidth, margin, y + 3f, Layout.Alignment.ALIGN_NORMAL)
        if (purchase.remainingAmount > 0.0) {
            y = drawWrappedText(canvas, "المتبقي آجل: ${formatEgp(purchase.remainingAmount, true)}", bodyPaint, contentWidth, margin, y + 3f, Layout.Alignment.ALIGN_NORMAL)
        }
        if (purchase.notes.isNotBlank()) {
            y = drawWrappedText(canvas, "ملاحظات: ${purchase.notes}", mutedPaint, contentWidth, margin, y + 6f, Layout.Alignment.ALIGN_NORMAL)
        }

        doc.finishPage(page)
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val safeNo = purchase.invoiceNumber.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(dir, "purchase_${safeNo}.pdf")
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun sharePdf(context: Context, file: File, textSummary: String, preferWhatsapp: Boolean) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, textSummary)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (preferWhatsapp) {
                setPackage("com.whatsapp")
            }
        }
        try {
            context.startActivity(
                if (preferWhatsapp) intent else Intent.createChooser(intent, "مشاركة الفاتورة")
            )
        } catch (_: Exception) {
            // Fallback to standard chooser if WhatsApp is not installed
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, textSummary)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(fallback, "مشاركة الفاتورة"))
        }
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        width: Int,
        x: Float,
        y: Float,
        alignment: Layout.Alignment
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(alignment)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return y + layout.height
    }
}
