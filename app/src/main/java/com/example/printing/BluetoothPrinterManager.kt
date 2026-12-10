package com.example.printing

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.BusinessEntity
import com.example.data.local.InvoiceEntity
import com.example.data.local.SaleItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.UUID

data class PairedPrinterInfo(val name: String, val address: String)

object BluetoothPrinterManager {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FD")

    @SuppressLint("MissingPermission")
    fun getPairedDevices(context: Context): List<PairedPrinterInfo> {
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = bm?.adapter
            adapter?.bondedDevices?.map { dev: BluetoothDevice ->
                PairedPrinterInfo(name = dev.name ?: dev.address, address = dev.address)
            } ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun printThermalReceipt(
        context: Context,
        printerAddress: String,
        paperWidthMm: Int,
        business: BusinessEntity,
        invoice: InvoiceEntity,
        items: List<SaleItemEntity>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (printerAddress.isBlank()) {
            return@withContext Result.failure(IllegalStateException("لم يتم اختيار طابعة بلوتوث"))
        }
        return@withContext try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return@withContext Result.failure(IllegalStateException("Bluetooth غير متاح"))
            val device = adapter.getRemoteDevice(printerAddress)
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            socket.outputStream.use { out ->
                val cols = if (paperWidthMm <= 58) 32 else 48
                val divider = "-".repeat(cols)
                val sb = StringBuilder()
                sb.appendLine(business.name)
                if (business.phone.isNotBlank()) sb.appendLine("Tel: ${business.phone}")
                sb.appendLine(divider)
                sb.appendLine("Invoice: #${invoice.invoiceNumber}")
                sb.appendLine("Date: ${formatDateTime(invoice.createdAt, false)}")
                sb.appendLine("Customer: ${invoice.partyName}")
                sb.appendLine(divider)
                items.forEach { item ->
                    sb.appendLine("${item.productName} x${formatQty(item.quantity)} = ${formatEgp(item.lineTotal, false)}")
                }
                if (items.isEmpty() && invoice.itemsSummary.isNotBlank()) {
                    sb.appendLine(invoice.itemsSummary)
                }
                sb.appendLine(divider)
                sb.appendLine("TOTAL: ${formatEgp(invoice.totalAmount, false)}")
                sb.appendLine("PAID:  ${formatEgp(invoice.paidAmount, false)}")
                if (invoice.remainingAmount > 0.0) {
                    sb.appendLine("DUE:   ${formatEgp(invoice.remainingAmount, false)}")
                }
                sb.appendLine(divider)
                sb.appendLine("Thank you!")
                sb.appendLine("\n\n\n")

                // ESC/POS init + text + partial paper cut
                out.write(byteArrayOf(0x1B, 0x40))
                out.write(sb.toString().toByteArray(Charset.forName("UTF-8")))
                out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
                out.flush()
            }
            socket.close()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printPdfViaSystemPrintManager(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }
}
