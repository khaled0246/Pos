package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.data.local.*
import com.example.printing.BluetoothPrinterManager
import com.example.printing.InvoicePdfGenerator
import com.example.printing.PdfPaperFormat
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.SearchFieldBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ProfitGreen
import kotlinx.coroutines.launch

@Composable
fun InvoicesScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var search by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf<InvoiceType?>(null) }
    var selectedInvoice by remember { mutableStateOf<InvoiceEntity?>(null) }
    var purchaseItemsForSelected by remember { mutableStateOf<List<PurchaseItemEntity>>(emptyList()) }
    var confirmActionSale by remember { mutableStateOf<Pair<SaleEntity, Boolean>?>(null) } // true=delete, false=return

    val filtered = remember(state.invoices, search, filterType) {
        state.invoices.filter { inv ->
            val matchType = filterType == null || inv.invoiceType == filterType!!.name
            val q = search.trim().lowercase()
            val matchQ = q.isBlank() || inv.invoiceNumber.lowercase().contains(q) || inv.partyName.lowercase().contains(q)
            matchType && matchQ
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchFieldBar(
            query = search,
            onQueryChange = { search = it },
            placeholder = if (strings.isArabic) "ابحث برقم الفاتورة أو العميل/المورد..." else "Search invoice # or party..."
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = filterType == null,
                    onClick = { filterType = null },
                    label = { Text(if (strings.isArabic) "الكل" else "All") }
                )
            }
            items(InvoiceType.entries) { type ->
                FilterChip(
                    selected = filterType == type,
                    onClick = { filterType = type },
                    label = { Text(type.label(strings.isArabic)) }
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyStoreState(title = strings.noDataYet, subtitle = strings.invoicesTitle)
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.id }) { inv ->
                    val typeObj = InvoiceType.entries.firstOrNull { it.name == inv.invoiceType } ?: InvoiceType.SALE
                    ElevatedCard(
                        onClick = { selectedInvoice = inv },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("${inv.invoiceNumber} • ${typeObj.label(strings.isArabic)}", fontWeight = FontWeight.Bold)
                                Text(inv.partyName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = formatDateTime(inv.createdAt, strings.isArabic),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatEgp(inv.totalAmount, strings.isArabic),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (inv.invoiceType == InvoiceType.RETURN.name) DangerRed else ProfitGreen
                                )
                                if (inv.remainingAmount > 0.0) {
                                    Text(
                                        text = "${if (strings.isArabic) "متبقي" else "Due"}: ${formatEgp(inv.remainingAmount, strings.isArabic)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DangerRed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedInvoice?.let { inv ->
        val business = state.activeBusiness
        val linkedSale = state.sales.firstOrNull { it.id == inv.referenceId }
        val linkedPurchase = state.purchases.firstOrNull { it.id == inv.referenceId }
        LaunchedEffect(inv.id, linkedPurchase?.id) {
            purchaseItemsForSelected = if (linkedPurchase != null) {
                viewModel.loadPurchaseItems(linkedPurchase.id)
            } else emptyList()
        }
        val items = state.saleItems.filter { it.saleId == inv.referenceId }

        AlertDialog(
            onDismissRequest = { selectedInvoice = null },
            title = { Text("${inv.invoiceNumber} — ${inv.partyName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(inv.itemsSummary.ifBlank { inv.partyName }, style = MaterialTheme.typography.bodySmall)
                    Text("${strings.totalLabel}: ${formatEgp(inv.totalAmount, strings.isArabic)}", fontWeight = FontWeight.Bold)
                    Text("${strings.paidAmountLabel}: ${formatEgp(inv.paidAmount, strings.isArabic)}")
                    if (inv.remainingAmount > 0) {
                        Text("${strings.remainingOrChangeLabel}: ${formatEgp(inv.remainingAmount, strings.isArabic)}", color = DangerRed)
                    }
                    if (business != null) {
                        HorizontalDivider()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val res = BluetoothPrinterManager.printThermalReceipt(
                                            context, state.prefs.printerAddress, state.prefs.paperWidthMm, business, inv, items
                                        )
                                        viewModel.showMessage(if (res.isSuccess) "تمت الطباعة الحرارية" else (res.exceptionOrNull()?.message ?: "تعذرت الطباعة"))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(strings.printBluetooth) }

                            OutlinedButton(
                                onClick = {
                                    val pdf = if (linkedPurchase != null) {
                                        InvoicePdfGenerator.generatePurchaseBillPdf(context, business, linkedPurchase, purchaseItemsForSelected)
                                    } else {
                                        InvoicePdfGenerator.generateInvoicePdf(context, business, inv, linkedSale, items, PdfPaperFormat.A4)
                                    }
                                    BluetoothPrinterManager.printPdfViaSystemPrintManager(context, pdf, inv.invoiceNumber)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(strings.printA4) }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val pdf = if (linkedPurchase != null) {
                                        InvoicePdfGenerator.generatePurchaseBillPdf(context, business, linkedPurchase, purchaseItemsForSelected)
                                    } else {
                                        val fmt = if (state.prefs.paperWidthMm <= 58) PdfPaperFormat.THERMAL_58MM else PdfPaperFormat.THERMAL_80MM
                                        InvoicePdfGenerator.generateInvoicePdf(context, business, inv, linkedSale, items, fmt)
                                    }
                                    InvoicePdfGenerator.sharePdf(
                                        context, pdf,
                                        "فاتورة ${inv.invoiceNumber} من ${business.name} - الإجمالي ${formatEgp(inv.totalAmount)}",
                                        preferWhatsapp = true
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(strings.shareWhatsapp) }

                            if (linkedSale != null && linkedSale.status != SaleStatus.RETURNED.name && state.hasPermission(PermissionKey.PROCESS_RETURN)) {
                                OutlinedButton(
                                    onClick = {
                                        confirmActionSale = linkedSale to false
                                        selectedInvoice = null
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(strings.returnSaleBtn) }
                            }
                        }

                        if (linkedSale != null && state.hasPermission(PermissionKey.DELETE_INVOICE)) {
                            TextButton(
                                onClick = {
                                    confirmActionSale = linkedSale to true
                                    selectedInvoice = null
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = DangerRed)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(strings.delete)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedInvoice = null }) { Text(strings.cancel) } }
        )
    }

    confirmActionSale?.let { (sale, isDelete) ->
        AlertDialog(
            onDismissRequest = { confirmActionSale = null },
            icon = {
                Icon(
                    if (isDelete) Icons.Default.DeleteForever else Icons.Default.AssignmentReturn,
                    contentDescription = null,
                    tint = DangerRed
                )
            },
            title = {
                Text(
                    if (isDelete) strings.delete else strings.returnSaleBtn
                )
            },
            text = {
                Text(
                    if (isDelete) {
                        if (strings.isArabic) "هل تريد حذف الفاتورة ${sale.invoiceNumber} نهائياً؟" else "Delete invoice ${sale.invoiceNumber}?"
                    } else {
                        if (strings.isArabic) "هل تريد تسجيل مرتجع كامل للفاتورة ${sale.invoiceNumber} وإرجاع الأصناف للمخزون؟" else "Return all items from invoice ${sale.invoiceNumber} to stock?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isDelete) viewModel.deleteSale(sale) else viewModel.processReturn(sale)
                        confirmActionSale = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { confirmActionSale = null }) { Text(strings.cancel) }
            }
        )
    }
}
