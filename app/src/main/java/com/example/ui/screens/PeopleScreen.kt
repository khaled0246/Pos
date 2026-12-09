package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.data.local.*
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.data.repository.PurchaseLineInput
import com.example.printing.InvoicePdfGenerator
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.SearchFieldBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ProfitGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel,
    initialTab: Int = 0
) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) } // 0=Customers, 1=Suppliers & Purchases
    var search by remember { mutableStateOf("") }

    var showCustomerDialog by remember { mutableStateOf<CustomerEntity?>(null) }
    var createNewCustomer by remember { mutableStateOf(false) }
    var payCustomerTarget by remember { mutableStateOf<CustomerEntity?>(null) }
    var inspectCustomer by remember { mutableStateOf<CustomerEntity?>(null) }

    var showSupplierDialog by remember { mutableStateOf<SupplierEntity?>(null) }
    var createNewSupplier by remember { mutableStateOf(false) }
    var paySupplierTarget by remember { mutableStateOf<SupplierEntity?>(null) }
    var purchaseSupplierTarget by remember { mutableStateOf<Pair<SupplierEntity, Boolean>?>(null) } // Boolean = isReturn

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (selectedTab == 0) {
                        showCustomerDialog = null
                        createNewCustomer = true
                    } else {
                        showSupplierDialog = null
                        createNewSupplier = true
                    }
                },
                icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                text = {
                    Text(
                        if (selectedTab == 0)
                            (if (strings.isArabic) "عميل جديد" else "New Customer")
                        else
                            (if (strings.isArabic) "مورد جديد" else "New Supplier")
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(strings.customersTitle) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(strings.suppliersTitle) })
            }

            SearchFieldBar(
                query = search,
                onQueryChange = { search = it },
                placeholder = if (strings.isArabic) "ابحث بالاسم أو الهاتف..." else "Search name or phone..."
            )

            if (selectedTab == 0) {
                val customers = state.customers.filter {
                    search.isBlank() || it.name.contains(search, true) || it.phone.contains(search, true)
                }
                if (customers.isEmpty()) {
                    EmptyStoreState(title = strings.noDataYet, subtitle = strings.customersTitle)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(customers, key = { it.id }) { cust ->
                            ElevatedCard(
                                onClick = { inspectCustomer = cust },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(cust.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            if (cust.phone.isNotBlank()) {
                                                Text(cust.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (cust.balanceDue > 0) "${if (strings.isArabic) "مستحق" else "Due"}: ${formatEgp(cust.balanceDue, strings.isArabic)}" else (if (strings.isArabic) "خالص" else "Settled"),
                                                color = if (cust.balanceDue > 0) DangerRed else ProfitGreen,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${if (strings.isArabic) "المشتريات" else "Purchases"}: ${formatEgp(cust.totalPurchases, strings.isArabic)}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (cust.balanceDue > 0) {
                                            FilledTonalButton(onClick = { payCustomerTarget = cust }) {
                                                Text(if (strings.isArabic) "تحصيل دفعة" else "Collect Payment")
                                            }
                                        }
                                        OutlinedButton(onClick = {
                                            val biz = state.activeBusiness ?: return@OutlinedButton
                                            val custSales = state.sales.filter { it.customerId == cust.id }
                                            val custPays = state.payments.filter { it.partyId == cust.id }
                                            val pdf = InvoicePdfGenerator.generateCustomerStatementPdf(context, biz, cust, custSales, custPays)
                                            InvoicePdfGenerator.sharePdf(
                                                context, pdf,
                                                "كشف حساب ${cust.name} - الرصيد المستحق: ${formatEgp(cust.balanceDue)}",
                                                preferWhatsapp = true
                                            )
                                        }) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.shareWhatsapp)
                                        }
                                        IconButton(onClick = {
                                            showCustomerDialog = cust
                                            createNewCustomer = true
                                        }) {
                                            Icon(Icons.Default.Edit, contentDescription = null)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val suppliers = state.suppliers.filter {
                    search.isBlank() || it.name.contains(search, true) || it.phone.contains(search, true)
                }
                if (suppliers.isEmpty()) {
                    EmptyStoreState(title = strings.noDataYet, subtitle = strings.suppliersTitle)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(suppliers, key = { it.id }) { sup ->
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sup.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            if (sup.phone.isNotBlank()) Text(sup.phone, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (sup.balanceDue > 0) "${if (strings.isArabic) "علينا" else "Payable"}: ${formatEgp(sup.balanceDue, strings.isArabic)}" else (if (strings.isArabic) "خالص" else "Settled"),
                                                color = if (sup.balanceDue > 0) DangerRed else ProfitGreen,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${if (strings.isArabic) "التوريدات" else "Total"}: ${formatEgp(sup.totalPurchases, strings.isArabic)}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(onClick = { purchaseSupplierTarget = sup to false }) {
                                            Text(if (strings.isArabic) "فاتورة شراء" else "Purchase")
                                        }
                                        OutlinedButton(onClick = { purchaseSupplierTarget = sup to true }) {
                                            Text(if (strings.isArabic) "مرتجع" else "Return")
                                        }
                                        if (sup.balanceDue > 0) {
                                            FilledTonalButton(onClick = { paySupplierTarget = sup }) {
                                                Text(if (strings.isArabic) "سداد" else "Pay")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Customer Add/Edit Dialog
    if (createNewCustomer) {
        val existing = showCustomerDialog
        val bizId = state.activeBusiness?.id ?: ""
        var name by remember { mutableStateOf(existing?.name ?: "") }
        var phone by remember { mutableStateOf(existing?.phone ?: "") }
        var address by remember { mutableStateOf(existing?.address ?: "") }
        var notes by remember { mutableStateOf(existing?.notes ?: "") }
        AlertDialog(
            onDismissRequest = { createNewCustomer = false },
            title = { Text(if (existing == null) strings.customersTitle else existing.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.saveCustomer(
                            (existing ?: CustomerEntity(id = newId("cust"), businessId = bizId, name = name)).copy(
                                name = name.trim(), phone = phone.trim(), address = address.trim(), notes = notes.trim()
                            )
                        )
                    }
                    createNewCustomer = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { createNewCustomer = false }) { Text(strings.cancel) } }
        )
    }

    // Customer Detail Profile Sheet
    inspectCustomer?.let { cust ->
        val custSales = state.sales.filter { it.customerId == cust.id }
        val custPayments = state.payments.filter { it.partyId == cust.id }
        AlertDialog(
            onDismissRequest = { inspectCustomer = null },
            title = { Text(cust.name, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("${strings.phone}: ${cust.phone}")
                    if (cust.address.isNotBlank()) Text("${strings.address}: ${cust.address}")
                    if (cust.notes.isNotBlank()) Text("ملاحظات: ${cust.notes}")
                    cust.lastVisitAt?.let { Text("آخر زيارة: ${formatDateTime(it, strings.isArabic)}") }
                    Text("إجمالي المشتريات: ${formatEgp(cust.totalPurchases, strings.isArabic)}", fontWeight = FontWeight.SemiBold)
                    Text("المدفوع: ${formatEgp(cust.paidAmount, strings.isArabic)}")
                    Text("المتبقي: ${formatEgp(cust.balanceDue, strings.isArabic)}", color = DangerRed, fontWeight = FontWeight.Bold)
                    HorizontalDivider()
                    Text("سجل المشتريات (${custSales.size}):", fontWeight = FontWeight.Bold)
                    custSales.take(6).forEach { s ->
                        Text("• ${s.invoiceNumber}: ${formatEgp(s.totalAmount)} (${formatDateTime(s.createdAt)})", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("سجل الديون والمدفوعات (${custPayments.size}):", fontWeight = FontWeight.Bold)
                    custPayments.take(6).forEach { p ->
                        Text("• ${formatEgp(p.amount)} — ${p.notes}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectCustomer = null }) { Text(strings.confirm) } }
        )
    }

    // Customer Payment Collection Dialog
    payCustomerTarget?.let { cust ->
        var amtText by remember { mutableStateOf(cust.balanceDue.toString()) }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { payCustomerTarget = null },
            title = { Text("تحصيل من ${cust.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amtText, onValueChange = { amtText = it }, label = { Text("المبلغ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amtText.toDoubleOrNull() ?: 0.0
                    if (amt > 0) viewModel.recordCustomerPayment(cust, amt, PaymentMethod.CASH, notes)
                    payCustomerTarget = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { payCustomerTarget = null }) { Text(strings.cancel) } }
        )
    }

    // Supplier Add/Edit Dialog
    if (createNewSupplier) {
        val existing = showSupplierDialog
        val bizId = state.activeBusiness?.id ?: ""
        var name by remember { mutableStateOf(existing?.name ?: "") }
        var phone by remember { mutableStateOf(existing?.phone ?: "") }
        var address by remember { mutableStateOf(existing?.address ?: "") }
        AlertDialog(
            onDismissRequest = { createNewSupplier = false },
            title = { Text(strings.suppliersTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم المورد / الشركة") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.saveSupplier(
                            (existing ?: SupplierEntity(id = newId("sup"), businessId = bizId, name = name)).copy(
                                name = name.trim(), phone = phone.trim(), address = address.trim()
                            )
                        )
                    }
                    createNewSupplier = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { createNewSupplier = false }) { Text(strings.cancel) } }
        )
    }

    // Supplier Payment Dialog
    paySupplierTarget?.let { sup ->
        var amtText by remember { mutableStateOf(sup.balanceDue.toString()) }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paySupplierTarget = null },
            title = { Text("سداد للمورد ${sup.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amtText, onValueChange = { amtText = it }, label = { Text("المبلغ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amtText.toDoubleOrNull() ?: 0.0
                    if (amt > 0) viewModel.recordSupplierPayment(sup, amt, PaymentMethod.CASH, notes)
                    paySupplierTarget = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { paySupplierTarget = null }) { Text(strings.cancel) } }
        )
    }

    // Supplier Purchase / Purchase Return Invoice Dialog
    purchaseSupplierTarget?.let { (sup, isReturn) ->
        var selectedProd by remember { mutableStateOf(state.products.firstOrNull()) }
        var qtyText by remember { mutableStateOf("10") }
        var costText by remember { mutableStateOf(selectedProd?.purchasePrice?.toString() ?: "0") }
        var paidText by remember { mutableStateOf("0") }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { purchaseSupplierTarget = null },
            title = { Text(if (isReturn) "مرتجع مشتريات — ${sup.name}" else "فاتورة شراء — ${sup.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.products.isEmpty()) {
                        Text("يرجى إضافة منتج أولاً من المخزون لتسجيل فاتورة شراء عليه")
                    } else {
                        Text("اختر المنتج:", fontWeight = FontWeight.SemiBold)
                        state.products.take(8).forEach { prod ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedProd?.id == prod.id,
                                    onClick = {
                                        selectedProd = prod
                                        costText = prod.purchasePrice.toString()
                                    }
                                )
                                Text("${prod.name} (المتاح ${prod.stockQty.toInt()})")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = qtyText, onValueChange = { qtyText = it }, label = { Text("الكمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = costText, onValueChange = { costText = it }, label = { Text("سعر التكلفة") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = paidText, onValueChange = { paidText = it }, label = { Text("المبلغ المدفوع نقداً") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") })
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedProd != null,
                    onClick = {
                        val prod = selectedProd ?: return@Button
                        val qty = qtyText.toDoubleOrNull() ?: 1.0
                        val cost = costText.toDoubleOrNull() ?: prod.purchasePrice
                        val paid = paidText.toDoubleOrNull() ?: 0.0
                        viewModel.commitPurchase(
                            sup,
                            listOf(PurchaseLineInput(prod, null, qty, cost)),
                            paid,
                            isReturn,
                            notes
                        )
                        purchaseSupplierTarget = null
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = { TextButton(onClick = { purchaseSupplierTarget = null }) { Text(strings.cancel) } }
        )
    }
}
