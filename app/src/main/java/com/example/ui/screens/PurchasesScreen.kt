package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.data.repository.PurchaseLineInput
import com.example.printing.BluetoothPrinterManager
import com.example.printing.InvoicePdfGenerator
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.PermissionRestrictedNotice
import com.example.ui.components.SearchFieldBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ProfitGreen
import kotlinx.coroutines.launch

private data class PurchaseDraftLine(
    val key: String,
    val product: ProductEntity,
    val variant: ProductVariantEntity?,
    val quantityText: String,
    val unitCostText: String
) {
    val quantity: Double get() = quantityText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val unitCost: Double get() = unitCostText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val lineTotal: Double get() = quantity * unitCost
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchasesScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel,
    initialSupplierId: String? = null,
    initialIsReturn: Boolean = false,
    onNavigateToInventory: () -> Unit = {}
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (!state.hasPermission(PermissionKey.MANAGE_SUPPLIERS)) {
        PermissionRestrictedNotice(strings.permissionDeniedMsg)
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=New Purchase, 1=History
    var isReturn by remember(initialIsReturn) { mutableStateOf(initialIsReturn) }
    var selectedSupplierId by remember(initialSupplierId, state.suppliers) {
        mutableStateOf(
            initialSupplierId?.takeIf { id -> state.suppliers.any { it.id == id } }
                ?: state.suppliers.firstOrNull()?.id
                ?: ""
        )
    }

    var productQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var variantPickProduct by remember { mutableStateOf<ProductEntity?>(null) }

    var draftLines by remember { mutableStateOf<List<PurchaseDraftLine>>(emptyList()) }
    var paidAmountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    var showNewSupplierDialog by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }
    var inspectPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }
    var inspectPurchaseItems by remember { mutableStateOf<List<PurchaseItemEntity>>(emptyList()) }

    val selectedSupplier = remember(state.suppliers, selectedSupplierId) {
        state.suppliers.firstOrNull { it.id == selectedSupplierId } ?: state.suppliers.firstOrNull()
    }

    val filteredProducts = remember(state.products, productQuery, selectedCategory) {
        state.products.filter { p ->
            val matchCat = selectedCategory.isBlank() || p.categoryName == selectedCategory
            val q = productQuery.trim().lowercase()
            val matchQ = q.isBlank() ||
                p.name.lowercase().contains(q) ||
                p.sku.lowercase().contains(q) ||
                p.barcode.lowercase().contains(q)
            matchCat && matchQ
        }
    }

    val totalAmount = remember(draftLines) { draftLines.sumOf { it.lineTotal } }
    val validLines = remember(draftLines) {
        draftLines.mapNotNull { line ->
            if (line.quantity > 0.0) {
                PurchaseLineInput(line.product, line.variant, line.quantity, line.unitCost)
            } else null
        }
    }

    fun addProductToDraft(product: ProductEntity, variant: ProductVariantEntity? = null) {
        val lineKey = "${product.id}_${variant?.id ?: "base"}"
        val existingIdx = draftLines.indexOfFirst { it.key == lineKey }
        if (existingIdx >= 0) {
            draftLines = draftLines.toMutableList().apply {
                val cur = this[existingIdx]
                val nextQty = (cur.quantity + 1.0)
                this[existingIdx] = cur.copy(
                    quantityText = if (nextQty % 1.0 == 0.0) nextQty.toInt().toString() else nextQty.toString()
                )
            }
        } else {
            val defaultCost = (variant?.purchasePrice?.takeIf { it > 0.0 } ?: product.purchasePrice).takeIf { it > 0.0 } ?: 0.0
            draftLines = draftLines + PurchaseDraftLine(
                key = lineKey,
                product = product,
                variant = variant,
                quantityText = "1",
                unitCostText = if (defaultCost % 1.0 == 0.0) defaultCost.toInt().toString() else defaultCost.toString()
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(if (strings.isArabic) "فاتورة شراء جديدة" else "New Purchase", maxLines = 1) },
                modifier = Modifier.testTag("purchases_tab_new")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(if (strings.isArabic) "سجل المشتريات (${state.purchases.size})" else "History (${state.purchases.size})", maxLines = 1) },
                modifier = Modifier.testTag("purchases_tab_history")
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Purchase vs Return mode selector
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isReturn,
                            onClick = { isReturn = false },
                            leadingIcon = { Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text(if (strings.isArabic) "فاتورة شراء للمخزون" else "Purchase Bill") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isReturn,
                            onClick = { isReturn = true },
                            leadingIcon = { Icon(Icons.Default.AssignmentReturn, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text(if (strings.isArabic) "مرتجع لمورد" else "Purchase Return") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Supplier Selection Card
                item {
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (strings.isArabic) "اختر المورد" else "Select Supplier",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                FilledTonalButton(
                                    onClick = { showNewSupplierDialog = true },
                                    modifier = Modifier.testTag("purchases_add_supplier_btn")
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isArabic) "مورد جديد" else "New Supplier")
                                }
                            }

                            if (state.suppliers.isEmpty()) {
                                Text(
                                    text = if (strings.isArabic)
                                        "لا يوجد موردون مسجلون بعد — أضف مورداً لتسجيل فواتير الشراء"
                                    else
                                        "No suppliers yet — add a supplier first",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DangerRed
                                )
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(state.suppliers, key = { it.id }) { sup ->
                                        FilterChip(
                                            selected = selectedSupplier?.id == sup.id,
                                            onClick = { selectedSupplierId = sup.id },
                                            label = { Text(sup.name) }
                                        )
                                    }
                                }
                                selectedSupplier?.let { sup ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (sup.phone.isNotBlank()) sup.phone else sup.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (sup.balanceDue > 0)
                                                "${if (strings.isArabic) "رصيد مستحق له" else "Payable"}: ${formatEgp(sup.balanceDue, strings.isArabic)}"
                                            else
                                                (if (strings.isArabic) "الحساب خالص" else "Settled"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (sup.balanceDue > 0) DangerRed else ProfitGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Draft Purchase Cart & Checkout Summary
                if (draftLines.isNotEmpty()) {
                    item {
                        PurchaseDraftCartCard(
                            draftLines = draftLines,
                            totalAmount = totalAmount,
                            paidAmountText = paidAmountText,
                            notes = notes,
                            isReturn = isReturn,
                            canSubmit = selectedSupplier != null && validLines.isNotEmpty(),
                            onUpdateLine = { updated ->
                                draftLines = draftLines.map { if (it.key == updated.key) updated else it }
                            },
                            onRemoveLine = { key ->
                                draftLines = draftLines.filterNot { it.key == key }
                            },
                            onPaidAmountChange = { paidAmountText = it },
                            onNotesChange = { notes = it },
                            onSubmit = {
                                val sup = selectedSupplier ?: return@PurchaseDraftCartCard
                                val paid = paidAmountText.toDoubleOrNull() ?: 0.0
                                viewModel.commitPurchase(
                                    supplier = sup,
                                    lines = validLines,
                                    paidAmount = paid,
                                    isReturn = isReturn,
                                    notes = notes.trim()
                                )
                                draftLines = emptyList()
                                paidAmountText = ""
                                notes = ""
                                selectedTab = 1
                            }
                        )
                    }
                }

                // Existing Products Picker Header + Search + Barcode Scan
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (strings.isArabic)
                                    "الأصناف المسجلة (${filteredProducts.size})"
                                else
                                    "Existing Products (${filteredProducts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = onNavigateToInventory) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "إضافة صنف للمخزون" else "New Product")
                            }
                        }
                        SearchFieldBar(
                            query = productQuery,
                            onQueryChange = { productQuery = it },
                            placeholder = strings.searchProductHint,
                            trailingContent = {
                                IconButton(
                                    onClick = { showScanner = true },
                                    modifier = Modifier.testTag("purchases_scan_barcode_btn")
                                ) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                                }
                            }
                        )
                        if (state.categories.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedCategory.isBlank(),
                                        onClick = { selectedCategory = "" },
                                        label = { Text(if (strings.isArabic) "الكل" else "All") }
                                    )
                                }
                                items(state.categories, key = { it.id }) { cat ->
                                    FilterChip(
                                        selected = selectedCategory == cat.name,
                                        onClick = { selectedCategory = cat.name },
                                        label = { Text(cat.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.products.isEmpty()) {
                    item {
                        EmptyStoreState(
                            title = if (strings.isArabic) "لا توجد أصناف في المخزون بعد" else "No products in inventory yet",
                            subtitle = if (strings.isArabic) "أضف أصنافك أولاً من شاشة المخزون لتتمكن من شرائها من الموردين" else "Add products in Inventory first to purchase from suppliers",
                            actionLabel = if (strings.isArabic) "الذهاب للمخزون" else "Open Inventory",
                            onAction = onNavigateToInventory
                        )
                    }
                } else if (filteredProducts.isEmpty()) {
                    item {
                        EmptyStoreState(
                            title = strings.noDataYet,
                            subtitle = if (strings.isArabic) "لا توجد أصناف مطابقة للبحث" else "No matching products"
                        )
                    }
                } else {
                    items(filteredProducts, key = { it.id }) { prod ->
                        val inDraftQty = draftLines.filter { it.product.id == prod.id }.sumOf { it.quantity }
                        val isLowStock = prod.stockQty <= prod.minStock
                        ElevatedCard(
                            onClick = {
                                val prodVars = state.variants.filter { it.productId == prod.id }
                                if (prodVars.isNotEmpty()) {
                                    variantPickProduct = prod
                                } else {
                                    addProductToDraft(prod, null)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("purchase_product_card_${prod.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = prod.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isLowStock) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                shape = MaterialTheme.shapes.extraSmall
                                            ) {
                                                Text(
                                                    text = if (strings.isArabic) "نواقص" else "Low",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${if (strings.isArabic) "المتاح" else "Stock"}: ${formatQty(prod.stockQty)} ${prod.unit} • ${if (strings.isArabic) "سعر التكلفة" else "Cost"}: ${formatEgp(prod.purchasePrice, strings.isArabic)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (inDraftQty > 0) {
                                    Badge(containerColor = EmeraldPrimary) {
                                        Text(formatQty(inDraftQty), modifier = Modifier.padding(horizontal = 4.dp))
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                FilledTonalIconButton(onClick = {
                                    val prodVars = state.variants.filter { it.productId == prod.id }
                                    if (prodVars.isNotEmpty()) {
                                        variantPickProduct = prod
                                    } else {
                                        addProductToDraft(prod, null)
                                    }
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = if (strings.isArabic) "إضافة" else "Add")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Purchases History Tab
            SearchFieldBar(
                query = historyQuery,
                onQueryChange = { historyQuery = it },
                placeholder = if (strings.isArabic) "ابحث برقم الفاتورة أو اسم المورد..." else "Search purchase # or supplier..."
            )
            val filteredPurchases = remember(state.purchases, historyQuery) {
                val q = historyQuery.trim().lowercase()
                state.purchases.filter { p ->
                    q.isBlank() ||
                        p.invoiceNumber.lowercase().contains(q) ||
                        p.supplierName.lowercase().contains(q) ||
                        p.itemsSummary.lowercase().contains(q)
                }
            }
            if (filteredPurchases.isEmpty()) {
                EmptyStoreState(
                    title = strings.noDataYet,
                    subtitle = strings.purchasesTitle
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredPurchases, key = { it.id }) { pur ->
                        ElevatedCard(
                            onClick = {
                                inspectPurchase = pur
                                scope.launch {
                                    inspectPurchaseItems = viewModel.loadPurchaseItems(pur.id)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${pur.invoiceNumber} • ${pur.supplierName}",
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = if (pur.isReturn)
                                            MaterialTheme.colorScheme.errorContainer
                                        else
                                            MaterialTheme.colorScheme.primaryContainer,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            text = if (pur.isReturn)
                                                (if (strings.isArabic) "مرتجع" else "Return")
                                            else
                                                (if (strings.isArabic) "شراء" else "Purchase"),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (pur.itemsSummary.isNotBlank()) {
                                    Text(
                                        text = pur.itemsSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${strings.totalLabel}: ${formatEgp(pur.totalAmount, strings.isArabic)}",
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldPrimary
                                    )
                                    Text(
                                        text = if (pur.remainingAmount > 0)
                                            "${if (strings.isArabic) "آجل" else "Due"}: ${formatEgp(pur.remainingAmount, strings.isArabic)}"
                                        else
                                            (if (strings.isArabic) "مسدد بالكامل" else "Paid"),
                                        color = if (pur.remainingAmount > 0) DangerRed else ProfitGreen,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = formatDateTime(pur.createdAt, strings.isArabic),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerSheet(
            onBarcodeScanned = { code ->
                showScanner = false
                val match = state.products.firstOrNull {
                    it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true)
                }
                if (match != null) {
                    val prodVars = state.variants.filter { it.productId == match.id }
                    if (prodVars.isNotEmpty()) {
                        variantPickProduct = match
                    } else {
                        addProductToDraft(match, null)
                    }
                } else {
                    productQuery = code
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    variantPickProduct?.let { prod ->
        val vars = state.variants.filter { it.productId == prod.id }
        AlertDialog(
            onDismissRequest = { variantPickProduct = null },
            title = { Text("${prod.name} — ${if (strings.isArabic) "اختر الصنف الفرعي" else "Select Variant"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vars.forEach { v ->
                        OutlinedButton(
                            onClick = {
                                addProductToDraft(prod, v)
                                variantPickProduct = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${v.displayLabel} (${if (strings.isArabic) "المتاح" else "Stock"}: ${formatQty(v.stockQty)})")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { variantPickProduct = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showNewSupplierDialog) {
        val bizId = state.activeBusiness?.id ?: ""
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewSupplierDialog = false },
            title = { Text(if (strings.isArabic) "إضافة مورد جديد" else "New Supplier") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (strings.isArabic) "اسم المورد / الشركة" else "Supplier Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(strings.phone) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(strings.address) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && bizId.isNotBlank()) {
                        val newSup = SupplierEntity(
                            id = newId("sup"),
                            businessId = bizId,
                            name = name.trim(),
                            phone = phone.trim(),
                            address = address.trim()
                        )
                        viewModel.saveSupplier(newSup)
                        selectedSupplierId = newSup.id
                        showNewSupplierDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showNewSupplierDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    inspectPurchase?.let { pur ->
        val business = state.activeBusiness
        AlertDialog(
            onDismissRequest = { inspectPurchase = null },
            title = { Text("${pur.invoiceNumber} — ${pur.supplierName}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(formatDateTime(pur.createdAt, strings.isArabic), style = MaterialTheme.typography.bodySmall)
                    Text("${strings.totalLabel}: ${formatEgp(pur.totalAmount, strings.isArabic)}", fontWeight = FontWeight.Bold)
                    Text("${strings.paidAmountLabel}: ${formatEgp(pur.paidAmount, strings.isArabic)}")
                    Text(
                        text = "${if (strings.isArabic) "المتبقي" else "Remaining"}: ${formatEgp(pur.remainingAmount, strings.isArabic)}",
                        color = if (pur.remainingAmount > 0) DangerRed else ProfitGreen,
                        fontWeight = FontWeight.Bold
                    )
                    if (pur.notes.isNotBlank()) {
                        Text("${if (strings.isArabic) "ملاحظات" else "Notes"}: ${pur.notes}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text(if (strings.isArabic) "بنود الفاتورة:" else "Items:", fontWeight = FontWeight.Bold)
                    if (inspectPurchaseItems.isEmpty()) {
                        Text(pur.itemsSummary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        inspectPurchaseItems.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${item.productName} × ${formatQty(item.quantity)} (${formatEgp(item.unitCost, strings.isArabic)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatEgp(item.lineTotal, strings.isArabic),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    if (business != null) {
                        HorizontalDivider()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val pdf = InvoicePdfGenerator.generatePurchaseBillPdf(context, business, pur, inspectPurchaseItems)
                                    BluetoothPrinterManager.printPdfViaSystemPrintManager(context, pdf, pur.invoiceNumber)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(strings.printA4) }
                            Button(
                                onClick = {
                                    val pdf = InvoicePdfGenerator.generatePurchaseBillPdf(context, business, pur, inspectPurchaseItems)
                                    InvoicePdfGenerator.sharePdf(
                                        context,
                                        pdf,
                                        "فاتورة شراء #${pur.invoiceNumber} — ${pur.supplierName} (${formatEgp(pur.totalAmount)})",
                                        preferWhatsapp = true
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(strings.shareWhatsapp) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectPurchase = null }) { Text(strings.confirm) }
            }
        )
    }
}

@Composable
private fun PurchaseDraftCartCard(
    draftLines: List<PurchaseDraftLine>,
    totalAmount: Double,
    paidAmountText: String,
    notes: String,
    isReturn: Boolean,
    canSubmit: Boolean,
    onUpdateLine: (PurchaseDraftLine) -> Unit,
    onRemoveLine: (String) -> Unit,
    onPaidAmountChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val strings = LocalStrings.current
    val paidVal = (paidAmountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, totalAmount)
    val remaining = (totalAmount - paidVal).coerceAtLeast(0.0)

    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (strings.isArabic)
                        "سلة ${if (isReturn) "المرتجع" else "الشراء"} (${draftLines.size} صنف)"
                    else
                        "${if (isReturn) "Return" else "Purchase"} Items (${draftLines.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = formatEgp(totalAmount, strings.isArabic),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = EmeraldPrimary
                )
            }

            HorizontalDivider()

            draftLines.forEach { line ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildString {
                                    append(line.product.name)
                                    if (line.variant != null) append(" (${line.variant.displayLabel})")
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${strings.totalLabel}: ${formatEgp(line.lineTotal, strings.isArabic)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldPrimary
                            )
                        }
                        IconButton(onClick = { onRemoveLine(line.key) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = DangerRed)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = line.quantityText,
                            onValueChange = { onUpdateLine(line.copy(quantityText = it)) },
                            label = { Text(if (strings.isArabic) "الكمية" else "Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = line.unitCostText,
                            onValueChange = { onUpdateLine(line.copy(unitCostText = it)) },
                            label = { Text(if (strings.isArabic) "سعر الشراء" else "Unit Cost") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        onPaidAmountChange(if (totalAmount % 1.0 == 0.0) totalAmount.toInt().toString() else String.format(java.util.Locale.US, "%.2f", totalAmount))
                    },
                    label = { Text(if (strings.isArabic) "دفع كامل" else "Pay Full") }
                )
                AssistChip(
                    onClick = { onPaidAmountChange("0") },
                    label = { Text(if (strings.isArabic) "آجل بالكامل" else "Credit 0") }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = paidAmountText,
                    onValueChange = onPaidAmountChange,
                    label = { Text(if (strings.isArabic) "المدفوع للمورد" else "Paid Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = onNotesChange,
                    label = { Text(if (strings.isArabic) "ملاحظات" else "Notes") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (strings.isArabic) "المتبقي آجل للمورد:" else "Remaining Payable:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = formatEgp(remaining, strings.isArabic),
                    fontWeight = FontWeight.Bold,
                    color = if (remaining > 0) DangerRed else ProfitGreen
                )
            }

            Button(
                onClick = onSubmit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("commit_purchase_btn")
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isReturn)
                        (if (strings.isArabic) "اعتماد مرتجع المشتريات" else "Confirm Return")
                    else
                        (if (strings.isArabic) "اعتماد فاتورة الشراء وإضافة للمخزون" else "Confirm Purchase & Add Stock"),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
