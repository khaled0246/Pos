package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.printing.BluetoothPrinterManager
import com.example.printing.InvoicePdfGenerator
import com.example.printing.PdfPaperFormat
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.SearchFieldBar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PosScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel,
    onNavigateToInventory: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }
    var showHeldSheet by remember { mutableStateOf(false) }
    var variantPickProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var completedSaleReceipt by remember { mutableStateOf<Pair<SaleEntity, List<SaleItemEntity>>?>(null) }
    var hidBuffer by remember { mutableStateOf("") }

    val heldSales = remember(state.sales) { state.sales.filter { it.status == SaleStatus.HELD.name } }
    val filteredProducts = remember(state.products, searchQuery, selectedCategory) {
        state.products.filter { p ->
            val matchCat = selectedCategory.isBlank() || p.categoryName == selectedCategory
            val q = searchQuery.trim().lowercase()
            val matchQ = q.isBlank() ||
                p.name.lowercase().contains(q) ||
                p.sku.lowercase().contains(q) ||
                p.barcode.lowercase().contains(q)
            matchCat && matchQ
        }
    }

    val cart = state.cart
    val subtotal = cart.lines.sumOf { it.lineTotal }
    val discount = if (state.hasPermission(PermissionKey.APPLY_DISCOUNT)) {
        (cart.discountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, subtotal)
    } else 0.0
    val taxable = (subtotal - discount).coerceAtLeast(0.0)
    val taxRate = state.activeBusiness?.taxRatePercent ?: 14.0
    val taxAmount = if (cart.applyTax && (state.activeBusiness?.taxEnabled == true)) taxable * (taxRate / 100.0) else 0.0
    val grandTotal = taxable + taxAmount
    val totalCount = cart.lines.sumOf { it.quantity }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // Support external Bluetooth/USB HID barcode scanners ending with Enter
                if (event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.Enter && hidBuffer.length >= 4) {
                        val code = hidBuffer.trim()
                        hidBuffer = ""
                        viewModel.scanBarcodeIntoCart(code)
                        true
                    } else {
                        val ch = event.nativeKeyEvent.unicodeChar.toChar()
                        if (ch.isLetterOrDigit() || ch == '-' || ch == '_') {
                            hidBuffer += ch
                        }
                        false
                    }
                } else false
            }
    ) {
        val isWideScreen = maxWidth >= 840.dp

        Row(modifier = Modifier.fillMaxSize()) {
            // Left / Main Catalog Area
            Scaffold(
                modifier = Modifier.weight(1f),
                bottomBar = {
                    if (!isWideScreen) {
                        Surface(
                            tonalElevation = 6.dp,
                            shadowElevation = 8.dp,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "${formatQty(totalCount)} ${if (strings.isArabic) "صنف في السلة" else "items"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatEgp(grandTotal, strings.isArabic),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (heldSales.isNotEmpty()) {
                                        OutlinedButton(onClick = { showHeldSheet = true }) {
                                            Text("${strings.heldOrdersBtn} (${heldSales.size})")
                                        }
                                    }
                                    Button(
                                        onClick = { showCartSheet = true },
                                        modifier = Modifier.testTag("pos_open_cart_btn")
                                    ) {
                                        Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.checkoutBtn, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.searchProductHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = null)
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (searchQuery.isNotBlank()) {
                                    viewModel.scanBarcodeIntoCart(searchQuery.trim())
                                }
                            }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pos_search_input")
                        )
                        FilledTonalIconButton(
                            onClick = { showScanner = true },
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("pos_scan_barcode_btn")
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                        }
                        if (heldSales.isNotEmpty() && isWideScreen) {
                            OutlinedButton(onClick = { showHeldSheet = true }) {
                                Text("${strings.heldOrdersBtn} (${heldSales.size})")
                            }
                        }
                    }

                    // Category chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory.isBlank(),
                                onClick = { selectedCategory = "" },
                                label = { Text(if (strings.isArabic) "الكل" else "All") }
                            )
                        }
                        items(state.categories) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat.name,
                                onClick = { selectedCategory = cat.name },
                                label = { Text(cat.name) }
                            )
                        }
                    }

                    if (filteredProducts.isEmpty()) {
                        EmptyStoreState(
                            title = if (state.products.isEmpty())
                                (if (strings.isArabic) "أضف منتجاتك للبدء في الكاشير" else "Add products to start selling")
                            else
                                (if (strings.isArabic) "لا توجد نتائج مطابقة" else "No matching products"),
                            subtitle = if (strings.isArabic)
                                "يمكنك إضافة المنتجات بالباركود والمقاسات والألوان من شاشة المخزون"
                            else
                                "Add products with barcodes and variants in Inventory",
                            actionLabel = if (state.products.isEmpty()) strings.addProduct else null,
                            onAction = if (state.products.isEmpty()) onNavigateToInventory else null
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(filteredProducts, key = { it.id }) { product ->
                                val productVariants = state.variants.filter { it.productId == product.id }
                                ElevatedCard(
                                    onClick = {
                                        if (productVariants.isNotEmpty()) {
                                            variantPickProduct = product
                                        } else {
                                            viewModel.addToCart(product, null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = product.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${product.sku} • ${product.barcode}" +
                                                    if (productVariants.isNotEmpty()) " • ${productVariants.size} خيارات" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = formatEgp(product.sellingPrice, strings.isArabic),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Surface(
                                                color = if (product.stockQty <= product.minStock)
                                                    MaterialTheme.colorScheme.errorContainer
                                                else
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                shape = MaterialTheme.shapes.extraSmall
                                            ) {
                                                Text(
                                                    text = "${if (strings.isArabic) "المتاح" else "Qty"}: ${formatQty(product.stockQty)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Side Cart Pane on Tablets / Foldables
            if (isWideScreen) {
                VerticalDivider()
                Surface(
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight(),
                    tonalElevation = 2.dp
                ) {
                    PosCheckoutContent(
                        state = state,
                        subtotal = subtotal,
                        discount = discount,
                        taxAmount = taxAmount,
                        grandTotal = grandTotal,
                        viewModel = viewModel,
                        onSaleCompleted = { sale ->
                            scope.launch {
                                val items = viewModel.loadSaleItems(sale.id)
                                completedSaleReceipt = sale to items
                            }
                        }
                    )
                }
            }
        }
    }

    // Mobile Cart Checkout Bottom Sheet
    if (showCartSheet) {
        ModalBottomSheet(onDismissRequest = { showCartSheet = false }) {
            PosCheckoutContent(
                state = state,
                subtotal = subtotal,
                discount = discount,
                taxAmount = taxAmount,
                grandTotal = grandTotal,
                viewModel = viewModel,
                onSaleCompleted = { sale ->
                    showCartSheet = false
                    scope.launch {
                        val items = viewModel.loadSaleItems(sale.id)
                        completedSaleReceipt = sale to items
                    }
                }
            )
        }
    }

    // Variant Picker Dialog
    variantPickProduct?.let { prod ->
        val prodVariants = state.variants.filter { it.productId == prod.id }
        AlertDialog(
            onDismissRequest = { variantPickProduct = null },
            title = { Text(prod.name, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    prodVariants.forEach { variant ->
                        OutlinedCard(
                            onClick = {
                                viewModel.addToCart(prod, variant)
                                variantPickProduct = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(variant.displayLabel, fontWeight = FontWeight.SemiBold)
                                Text("${formatEgp(variant.sellingPrice, strings.isArabic)} (${formatQty(variant.stockQty)})")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { variantPickProduct = null }) { Text(strings.cancel) }
            }
        )
    }

    // Held Sales Sheet
    if (showHeldSheet) {
        ModalBottomSheet(onDismissRequest = { showHeldSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.heldOrdersBtn, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                heldSales.forEach { sale ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${sale.invoiceNumber} • ${sale.customerName}", fontWeight = FontWeight.Bold)
                                Text(sale.itemsSummary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                Text(formatEgp(sale.totalAmount, strings.isArabic), color = MaterialTheme.colorScheme.primary)
                            }
                            Row {
                                IconButton(onClick = { viewModel.deleteSale(sale) }) {
                                    Icon(Icons.Default.Delete, contentDescription = strings.delete)
                                }
                                Button(onClick = {
                                    viewModel.resumeHeldSale(sale)
                                    showHeldSheet = false
                                }) {
                                    Text(if (strings.isArabic) "استكمال" else "Resume")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Camera Barcode Scanner
    if (showScanner) {
        BarcodeScannerSheet(
            onBarcodeScanned = { code ->
                showScanner = false
                viewModel.scanBarcodeIntoCart(code)
            },
            onDismiss = { showScanner = false }
        )
    }

    // Post-Sale Invoice Receipt & Print Dialog
    completedSaleReceipt?.let { (sale, loadedItems) ->
        val business = state.activeBusiness
        val invoice = state.invoices.firstOrNull { it.referenceId == sale.id }
            ?: InvoiceEntity(
                id = sale.id,
                businessId = sale.businessId,
                branchId = sale.branchId,
                invoiceNumber = sale.invoiceNumber,
                invoiceType = sale.invoiceType,
                referenceId = sale.id,
                partyName = sale.customerName,
                totalAmount = sale.totalAmount,
                paidAmount = sale.paidAmount,
                remainingAmount = sale.remainingAmount,
                employeeName = sale.employeeName,
                itemsSummary = sale.itemsSummary,
                createdAt = sale.createdAt
            )
        val items = loadedItems.ifEmpty { state.saleItems.filter { it.saleId == sale.id } }

        AlertDialog(
            onDismissRequest = { completedSaleReceipt = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("${sale.invoiceNumber} — ${formatEgp(sale.totalAmount, strings.isArabic)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sale.itemsSummary, style = MaterialTheme.typography.bodySmall)
                    if (sale.remainingAmount > 0) {
                        Text("${strings.remainingOrChangeLabel}: ${formatEgp(sale.remainingAmount, strings.isArabic)}", color = MaterialTheme.colorScheme.error)
                    }
                    if (business != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val res = BluetoothPrinterManager.printThermalReceipt(
                                            context,
                                            state.prefs.printerAddress,
                                            state.prefs.paperWidthMm,
                                            business,
                                            invoice,
                                            items
                                        )
                                        viewModel.showMessage(
                                            if (res.isSuccess) "تمت الطباعة الحرارية" else (res.exceptionOrNull()?.message ?: "تعذرت الطباعة")
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.printBluetooth)
                            }
                            OutlinedButton(
                                onClick = {
                                    val pdf = InvoicePdfGenerator.generateInvoicePdf(
                                        context, business, invoice, sale, items, PdfPaperFormat.A4
                                    )
                                    BluetoothPrinterManager.printPdfViaSystemPrintManager(context, pdf, invoice.invoiceNumber)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.printA4)
                            }
                        }
                        Button(
                            onClick = {
                                val pdf = InvoicePdfGenerator.generateInvoicePdf(
                                    context, business, invoice, sale, items, PdfPaperFormat.THERMAL_80MM
                                )
                                InvoicePdfGenerator.sharePdf(
                                    context,
                                    pdf,
                                    "فاتورة #${invoice.invoiceNumber} من ${business.name} - الإجمالي: ${formatEgp(invoice.totalAmount)}",
                                    preferWhatsapp = true
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.shareWhatsapp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { completedSaleReceipt = null }) { Text(strings.confirm) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PosCheckoutContent(
    state: SmartPosUiState,
    subtotal: Double,
    discount: Double,
    taxAmount: Double,
    grandTotal: Double,
    viewModel: MainPosViewModel,
    onSaleCompleted: (SaleEntity) -> Unit
) {
    val strings = LocalStrings.current
    val cart = state.cart
    val canEditPrice = state.hasPermission(PermissionKey.EDIT_PRICES)
    val canDiscount = state.hasPermission(PermissionKey.APPLY_DISCOUNT)
    var editingPriceLine by remember { mutableStateOf<com.example.ui.CartItemUi?>(null) }
    var editingQtyLine by remember { mutableStateOf<com.example.ui.CartItemUi?>(null) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showQuickAddCustomer by remember { mutableStateOf(false) }

    val selectedCustomer = state.customers.firstOrNull { it.id == cart.selectedCustomerId }
    val paidNumeric = cart.paidText.toDoubleOrNull() ?: if (cart.paymentMethod == PaymentMethod.CREDIT) 0.0 else grandTotal
    val delta = paidNumeric - grandTotal

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.cartTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canEditPrice) {
                    FilterChip(
                        selected = cart.isWholesaleMode,
                        onClick = { viewModel.toggleWholesaleMode(!cart.isWholesaleMode) },
                        label = {
                            Text(
                                if (cart.isWholesaleMode)
                                    (if (strings.isArabic) "سعر الجملة" else "Wholesale")
                                else
                                    (if (strings.isArabic) "قطاعي" else "Retail"),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
                if (cart.lines.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearCart() }) {
                        Text(if (strings.isArabic) "إفراغ" else "Clear")
                    }
                }
            }
        }

        if (cart.lines.isEmpty()) {
            Text(strings.emptyCart, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }

        // Cart Lines
        cart.lines.forEach { line ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = line.product.name + (line.variant?.let { " (${it.displayLabel})" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatEgp(line.unitPrice, strings.isArabic),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (canEditPrice) {
                                TextButton(
                                    onClick = { editingPriceLine = line },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text(if (strings.isArabic) "تعديل السعر" else "Edit", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.updateCartQty(line.key, line.quantity - 1) }) {
                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "-")
                        }
                        TextButton(
                            onClick = { editingQtyLine = line },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(formatQty(line.quantity), fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { viewModel.updateCartQty(line.key, line.quantity + 1) }) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = "+")
                        }
                    }
                }
            }
        }

        // Customer Selector
        OutlinedCard(onClick = { showCustomerPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, contentDescription = null)
                    Text(selectedCustomer?.name ?: strings.walkInCustomer)
                }
                Text(strings.customerLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Discount & Tax Row
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canDiscount) {
                OutlinedTextField(
                    value = cart.discountText,
                    onValueChange = { viewModel.updateCartMeta(discountText = it) },
                    label = { Text(strings.discountLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.activeBusiness?.taxEnabled == true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = cart.applyTax,
                        onCheckedChange = { viewModel.updateCartMeta(applyTax = it) }
                    )
                    Text("${strings.taxLabel} ${state.activeBusiness.taxRatePercent.toInt()}%", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Payment Methods
        Text(strings.paymentMethodLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaymentMethod.entries.forEach { method ->
                FilterChip(
                    selected = cart.paymentMethod == method,
                    onClick = { viewModel.updateCartMeta(paymentMethod = method) },
                    label = { Text(method.label(strings.isArabic)) }
                )
            }
        }

        // Paid Amount (if Cash/Partial)
        if (cart.paymentMethod != PaymentMethod.CREDIT) {
            OutlinedTextField(
                value = cart.paidText,
                onValueChange = { viewModel.updateCartMeta(paidText = it) },
                label = { Text("${strings.paidAmountLabel} (${formatEgp(grandTotal, strings.isArabic)})") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Totals Summary Card
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SummaryRow(strings.subtotalLabel, formatEgp(subtotal, strings.isArabic))
                if (discount > 0) SummaryRow(strings.discountLabel, "- ${formatEgp(discount, strings.isArabic)}")
                if (taxAmount > 0) SummaryRow(strings.taxLabel, formatEgp(taxAmount, strings.isArabic))
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SummaryRow(strings.totalLabel, formatEgp(grandTotal, strings.isArabic), bold = true)
                val deltaLabel = when {
                    cart.paymentMethod == PaymentMethod.CREDIT -> if (strings.isArabic) "آجل على العميل" else "Balance Due"
                    delta >= 0 -> if (strings.isArabic) "الباقي للعميل" else "Change"
                    else -> if (strings.isArabic) "المتبقي آجل" else "Remaining Due"
                }
                SummaryRow(deltaLabel, formatEgp(kotlin.math.abs(delta), strings.isArabic))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { viewModel.completeOrHoldSale(isHoldOnly = true) },
                modifier = Modifier.weight(1f)
            ) {
                Text(strings.holdOrderBtn)
            }
            Button(
                onClick = { viewModel.completeOrHoldSale(isHoldOnly = false, onSuccess = onSaleCompleted) },
                modifier = Modifier
                    .weight(1.7f)
                    .testTag("pos_complete_sale_btn")
            ) {
                Text(strings.completeSaleBtn, fontWeight = FontWeight.Bold)
            }
        }
    }

    editingPriceLine?.let { line ->
        var priceTxt by remember { mutableStateOf(line.unitPrice.toString()) }
        AlertDialog(
            onDismissRequest = { editingPriceLine = null },
            title = { Text(line.product.name) },
            text = {
                OutlinedTextField(
                    value = priceTxt,
                    onValueChange = { priceTxt = it },
                    label = { Text(strings.sellingPrice) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    priceTxt.toDoubleOrNull()?.let { viewModel.updateCartPrice(line.key, it) }
                    editingPriceLine = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingPriceLine = null }) { Text(strings.cancel) }
            }
        )
    }

    editingQtyLine?.let { line ->
        var qtyTxt by remember { mutableStateOf(formatQty(line.quantity)) }
        AlertDialog(
            onDismissRequest = { editingQtyLine = null },
            title = { Text(line.product.name) },
            text = {
                OutlinedTextField(
                    value = qtyTxt,
                    onValueChange = { qtyTxt = it },
                    label = { Text(if (strings.isArabic) "الكمية (${line.product.unit})" else "Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    qtyTxt.toDoubleOrNull()?.let { viewModel.updateCartQty(line.key, it) }
                    editingQtyLine = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingQtyLine = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.customerLabel)
                    TextButton(onClick = {
                        showCustomerPicker = false
                        showQuickAddCustomer = true
                    }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "عميل جديد" else "New")
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedCard(
                        onClick = {
                            viewModel.updateCartMeta(customerId = "")
                            showCustomerPicker = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.walkInCustomer, modifier = Modifier.padding(12.dp))
                    }
                    state.customers.forEach { cust ->
                        OutlinedCard(
                            onClick = {
                                viewModel.updateCartMeta(customerId = cust.id)
                                showCustomerPicker = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cust.name, fontWeight = FontWeight.SemiBold)
                                Text(cust.phone, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerPicker = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showQuickAddCustomer) {
        val bizId = state.activeBusiness?.id ?: ""
        var cName by remember { mutableStateOf("") }
        var cPhone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showQuickAddCustomer = false },
            title = { Text(if (strings.isArabic) "عميل جديد" else "New Customer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cName, onValueChange = { cName = it }, label = { Text(if (strings.isArabic) "الاسم" else "Name") }, singleLine = true)
                    OutlinedTextField(value = cPhone, onValueChange = { cPhone = it }, label = { Text(strings.phone) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (cName.isNotBlank() && bizId.isNotBlank()) {
                        val cust = CustomerEntity(
                            id = newId("cust"),
                            businessId = bizId,
                            name = cName.trim(),
                            phone = cPhone.trim()
                        )
                        viewModel.saveCustomer(cust)
                        viewModel.updateCartMeta(customerId = cust.id)
                        showQuickAddCustomer = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showQuickAddCustomer = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold
        )
    }
}
