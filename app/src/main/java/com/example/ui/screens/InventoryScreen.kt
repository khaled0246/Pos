package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
import com.example.data.repository.PosRepository
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.printing.BarcodeGenerator
import com.example.printing.BluetoothPrinterManager
import com.example.printing.InvoicePdfGenerator
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.PermissionRestrictedNotice
import com.example.ui.components.SearchFieldBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ProfitGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    if (!state.hasPermission(PermissionKey.MANAGE_INVENTORY)) {
        PermissionRestrictedNotice(strings.permissionDeniedMsg)
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Products, 1=Movements
    var query by remember { mutableStateOf("") }
    var onlyLowStock by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showAddProductSheet by remember { mutableStateOf(false) }
    var stockActionProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var printLabelProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var confirmDeleteProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showSearchScanner by remember { mutableStateOf(false) }

    val filteredProducts = remember(state.products, query, onlyLowStock) {
        state.products.filter { p ->
            val q = query.trim().lowercase()
            val matchQ = q.isBlank() || p.name.lowercase().contains(q) ||
                p.sku.lowercase().contains(q) || p.barcode.lowercase().contains(q) ||
                p.brand.lowercase().contains(q)
            val matchLow = !onlyLowStock || p.stockQty <= p.minStock
            matchQ && matchLow
        }
    }

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingProduct = null
                        showAddProductSheet = true
                    },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(strings.addProduct) },
                    modifier = Modifier.testTag("inventory_add_product_fab")
                )
            }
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
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(strings.productsCount) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(strings.movementsLog) }
                )
            }

            if (selectedTab == 0) {
                SearchFieldBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = strings.searchProductHint,
                    trailingContent = {
                        IconButton(onClick = { showSearchScanner = true }) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                        }
                    }
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = onlyLowStock,
                            onClick = { onlyLowStock = !onlyLowStock },
                            label = { Text("${strings.lowStockCount} (${state.products.count { it.stockQty <= it.minStock }})") },
                            leadingIcon = { Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { showAddCategoryDialog = true },
                            label = { Text(if (strings.isArabic) "+ تصنيف جديد" else "+ Category") }
                        )
                    }
                }

                if (filteredProducts.isEmpty()) {
                    EmptyStoreState(
                        title = strings.noDataYet,
                        subtitle = if (strings.isArabic) "أضف أول منتج بالباركود أو المقاسات والألوان" else "Add your first product with barcode and variants",
                        actionLabel = strings.addProduct,
                        onAction = {
                            editingProduct = null
                            showAddProductSheet = true
                        }
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(filteredProducts, key = { it.id }) { prod ->
                            val prodVariants = state.variants.filter { it.productId == prod.id }
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (prod.imageUri.isNotBlank()) {
                                            AsyncImage(
                                                model = Uri.parse(prod.imageUri),
                                                contentDescription = prod.name,
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.size(56.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                                }
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prod.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${prod.categoryName} • SKU: ${prod.sku} • ${prod.barcode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (prodVariants.isNotEmpty()) {
                                                Text(
                                                    text = "${prodVariants.size} ${strings.variantsLabel}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = formatEgp(prod.sellingPrice, strings.isArabic),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "${formatQty(prod.stockQty)} ${prod.unit}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (prod.stockQty <= prod.minStock) DangerRed else ProfitGreen
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        TextButton(onClick = { stockActionProduct = prod }) {
                                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.stocktakeBtn)
                                        }
                                        TextButton(onClick = { printLabelProduct = prod }) {
                                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.printLabelsBtn)
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                editingProduct = prod
                                                showAddProductSheet = true
                                            }) {
                                                Icon(Icons.Default.Edit, contentDescription = strings.editProduct)
                                            }
                                            IconButton(onClick = { confirmDeleteProduct = prod }) {
                                                Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Stock Movements Ledger
                if (state.stockMovements.isEmpty()) {
                    EmptyStoreState(title = strings.noDataYet, subtitle = strings.movementsLog)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(state.stockMovements, key = { it.id }) { mov ->
                            val type = StockMovementType.entries.firstOrNull { it.name == mov.movementType }
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mov.productName, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${type?.label(strings.isArabic) ?: mov.movementType} • ${mov.reason}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "${formatDateTime(mov.createdAt, strings.isArabic)} • ${mov.employeeName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        val sign = if (mov.quantityDelta >= 0) "+" else ""
                                        Text(
                                            text = "$sign${formatQty(mov.quantityDelta)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (mov.quantityDelta >= 0) ProfitGreen else DangerRed
                                        )
                                        Text(
                                            text = "${formatQty(mov.previousQty)} → ${formatQty(mov.newQty)}",
                                            style = MaterialTheme.typography.labelSmall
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

    // Add/Edit Product Sheet with Variants & Photo Picker & Barcode Scanner
    if (showAddProductSheet) {
        ProductEditorSheet(
            state = state,
            existing = editingProduct,
            existingVariants = editingProduct?.let { ep -> state.variants.filter { it.productId == ep.id } } ?: emptyList(),
            onDismiss = { showAddProductSheet = false },
            onSave = { product, variants ->
                viewModel.saveProduct(product, variants)
                showAddProductSheet = false
            }
        )
    }

    // Stocktake / Adjustment / Damaged / Transfer Dialog
    stockActionProduct?.let { prod ->
        StockActionDialog(
            product = prod,
            warehouses = state.warehouses,
            onDismiss = { stockActionProduct = null },
            onConfirm = { type, qty, isAbs, targetWh, reason ->
                viewModel.adjustOrTransferStock(prod, type, qty, isAbs, targetWh, reason)
                stockActionProduct = null
            }
        )
    }

    // Barcode & Price Label Preview + Print PDF Dialog
    printLabelProduct?.let { prod ->
        val bmp = remember(prod.barcode) { BarcodeGenerator.generateBarcodeBitmap(prod.barcode, 380, 96) }
        AlertDialog(
            onDismissRequest = { printLabelProduct = null },
            title = { Text("${strings.printLabelsBtn}: ${prod.name}") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    bmp?.let {
                        Image(bitmap = it.asImageBitmap(), contentDescription = prod.barcode, modifier = Modifier.fillMaxWidth().height(80.dp))
                    }
                    Text("${prod.barcode} • ${formatEgp(prod.sellingPrice, strings.isArabic)}", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val file = InvoicePdfGenerator.generateBarcodeLabelPdf(
                        context = context,
                        businessName = state.activeBusiness?.name ?: "Smart POS",
                        productName = prod.name,
                        sku = prod.sku,
                        barcode = prod.barcode,
                        price = prod.sellingPrice,
                        copies = 6
                    )
                    BluetoothPrinterManager.printPdfViaSystemPrintManager(context, file, "Labels_${prod.sku}")
                    printLabelProduct = null
                }) {
                    Text(strings.printA4)
                }
            },
            dismissButton = {
                TextButton(onClick = { printLabelProduct = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showAddCategoryDialog) {
        var catName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text(strings.categoryLabel) },
            text = {
                OutlinedTextField(
                    value = catName,
                    onValueChange = { catName = it },
                    label = { Text(strings.categoryLabel) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (catName.isNotBlank()) viewModel.saveCategory(catName)
                    showAddCategoryDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    confirmDeleteProduct?.let { prod ->
        AlertDialog(
            onDismissRequest = { confirmDeleteProduct = null },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = DangerRed) },
            title = { Text(strings.delete) },
            text = {
                Text(
                    if (strings.isArabic)
                        "هل أنت متأكد من حذف المنتج «${prod.name}» من المخزون؟"
                    else
                        "Delete product \"${prod.name}\" from inventory?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProduct(prod)
                        confirmDeleteProduct = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProduct = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showSearchScanner) {
        BarcodeScannerSheet(
            onBarcodeScanned = { code ->
                query = code
                showSearchScanner = false
            },
            onDismiss = { showSearchScanner = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProductEditorSheet(
    state: SmartPosUiState,
    existing: ProductEntity?,
    existingVariants: List<ProductVariantEntity>,
    onDismiss: () -> Unit,
    onSave: (ProductEntity, List<ProductVariantEntity>) -> Unit
) {
    val strings = LocalStrings.current
    val businessId = state.activeBusiness?.id ?: return
    val branchId = state.activeBranch?.id ?: ""
    val warehouseId = state.activeWarehouse?.id ?: ""

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "") }
    var barcode by remember { mutableStateOf(existing?.barcode ?: "") }
    var purchasePrice by remember { mutableStateOf(existing?.purchasePrice?.toString() ?: "") }
    var sellingPrice by remember { mutableStateOf(existing?.sellingPrice?.toString() ?: "") }
    var wholesalePrice by remember { mutableStateOf(existing?.wholesalePrice?.toString() ?: "") }
    var stockQty by remember { mutableStateOf(existing?.stockQty?.let { formatQty(it) } ?: "0") }
    var minStock by remember { mutableStateOf(existing?.minStock?.let { formatQty(it) } ?: "5") }
    var brand by remember { mutableStateOf(existing?.brand ?: "") }
    var unit by remember { mutableStateOf(existing?.unit ?: "قطعة") }
    var selectedCategory by remember { mutableStateOf(existing?.categoryName ?: state.categories.firstOrNull()?.name ?: "") }
    var imageUri by remember { mutableStateOf(existing?.imageUri ?: "") }
    var variants by remember { mutableStateOf(existingVariants) }
    var showScanner by remember { mutableStateOf(false) }

    // Variant quick-add fields
    var varSize by remember { mutableStateOf("") }
    var varColor by remember { mutableStateOf("") }
    var varModel by remember { mutableStateOf("") }
    var varQty by remember { mutableStateOf("1") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { imageUri = it.toString() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (existing == null) strings.addProduct else strings.editProduct,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (strings.isArabic) "صورة المنتج" else "Photo")
                }
                if (imageUri.isNotBlank()) {
                    AsyncImage(
                        model = Uri.parse(imageUri),
                        contentDescription = name,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(strings.productName) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("product_name_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sku,
                    onValueChange = { sku = it },
                    label = { Text(strings.skuLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text(strings.barcodeLabel) },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            IconButton(onClick = {
                                if (barcode.isBlank()) barcode = PosRepository.generateEan13()
                                if (sku.isBlank()) sku = "SKU-${System.currentTimeMillis().toString().takeLast(6)}"
                            }) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = if (strings.isArabic) "توليد باركود" else "Generate Barcode")
                            }
                            IconButton(onClick = { showScanner = true }) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = strings.scanBarcode)
                            }
                        }
                    },
                    modifier = Modifier.weight(1.45f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = purchasePrice,
                    onValueChange = { purchasePrice = it },
                    label = { Text(strings.costPrice) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = sellingPrice,
                    onValueChange = { sellingPrice = it },
                    label = { Text(strings.sellingPrice) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("product_price_input")
                )
                OutlinedTextField(
                    value = wholesalePrice,
                    onValueChange = { wholesalePrice = it },
                    label = { Text(strings.wholesalePrice) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = stockQty,
                    onValueChange = { stockQty = it },
                    label = { Text(strings.stockQuantity) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = variants.isEmpty(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = minStock,
                    onValueChange = { minStock = it },
                    label = { Text(strings.minStockAlert) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text(strings.unitLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = brand,
                onValueChange = { brand = it },
                label = { Text(strings.brandLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (state.categories.isNotEmpty()) {
                Text(strings.categoryLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat.name,
                            onClick = { selectedCategory = cat.name },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }

            // Multi-Option Variants Section (Sizes / Colors / Models)
            HorizontalDivider()
            Text(strings.variantsLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = varSize, onValueChange = { varSize = it }, label = { Text("مقاس") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = varColor, onValueChange = { varColor = it }, label = { Text("لون") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = varModel, onValueChange = { varModel = it }, label = { Text("موديل") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = varQty, onValueChange = { varQty = it }, label = { Text("كمية") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.8f))
            }
            OutlinedButton(
                onClick = {
                    if (varSize.isNotBlank() || varColor.isNotBlank() || varModel.isNotBlank()) {
                        val pCost = purchasePrice.toDoubleOrNull() ?: 0.0
                        val pSell = sellingPrice.toDoubleOrNull() ?: 0.0
                        val v = ProductVariantEntity(
                            id = newId("var"),
                            businessId = businessId,
                            productId = existing?.id ?: "",
                            size = varSize.trim(),
                            color = varColor.trim(),
                            model = varModel.trim(),
                            sku = "",
                            barcode = "",
                            purchasePrice = pCost,
                            sellingPrice = pSell,
                            stockQty = varQty.toDoubleOrNull() ?: 0.0
                        )
                        variants = variants + v
                        varSize = ""
                        varColor = ""
                        varModel = ""
                        varQty = "1"
                    }
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(strings.addVariant)
            }

            variants.forEach { v ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${v.displayLabel} — ${formatQty(v.stockQty)} ${unit.ifBlank { "قطعة" }}")
                        IconButton(onClick = { variants = variants.filterNot { it.id == v.id } }) {
                            Icon(Icons.Default.Close, contentDescription = strings.delete)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (name.isBlank()) return@Button
                    val pCost = purchasePrice.toDoubleOrNull() ?: 0.0
                    val pSell = sellingPrice.toDoubleOrNull() ?: 0.0
                    val pWhole = wholesalePrice.toDoubleOrNull() ?: pSell
                    val pQty = stockQty.toDoubleOrNull() ?: 0.0
                    val pMin = minStock.toDoubleOrNull() ?: 5.0
                    val catObj = state.categories.firstOrNull { it.name == selectedCategory }
                    val prod = ProductEntity(
                        id = existing?.id ?: newId("prod"),
                        businessId = businessId,
                        branchId = existing?.branchId ?: branchId,
                        warehouseId = existing?.warehouseId ?: warehouseId,
                        categoryId = catObj?.id ?: "",
                        categoryName = selectedCategory,
                        name = name.trim(),
                        imageUri = imageUri,
                        sku = sku.trim(),
                        barcode = barcode.trim(),
                        brand = brand.trim(),
                        unit = unit.trim().ifBlank { "قطعة" },
                        purchasePrice = pCost,
                        sellingPrice = pSell,
                        wholesalePrice = pWhole,
                        stockQty = pQty,
                        minStock = pMin,
                        hasVariants = variants.isNotEmpty(),
                        createdAt = existing?.createdAt ?: System.currentTimeMillis()
                    )
                    onSave(prod, variants)
                },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_product_btn")
            ) {
                Text(strings.save, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showScanner) {
        BarcodeScannerSheet(
            onBarcodeScanned = {
                barcode = it
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StockActionDialog(
    product: ProductEntity,
    warehouses: List<WarehouseEntity>,
    onDismiss: () -> Unit,
    onConfirm: (StockMovementType, Double, Boolean, WarehouseEntity?, String) -> Unit
) {
    val strings = LocalStrings.current
    val types = listOf(
        StockMovementType.STOCKTAKE,
        StockMovementType.ADJUSTMENT,
        StockMovementType.DAMAGED,
        StockMovementType.LOST,
        StockMovementType.TRANSFER_OUT
    )
    var selectedType by remember { mutableStateOf(StockMovementType.STOCKTAKE) }
    var qtyText by remember { mutableStateOf(formatQty(product.stockQty)) }
    var reason by remember { mutableStateOf("") }
    var targetWh by remember { mutableStateOf(warehouses.firstOrNull { it.id != product.warehouseId } ?: warehouses.firstOrNull()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${product.name} (${formatQty(product.stockQty)})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.label(strings.isArabic)) }
                        )
                    }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = {
                        Text(
                            if (selectedType == StockMovementType.STOCKTAKE)
                                (if (strings.isArabic) "الكمية الفعلية بالجرد" else "Actual Count")
                            else
                                (if (strings.isArabic) "الكمية" else "Quantity")
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                if (selectedType == StockMovementType.TRANSFER_OUT && warehouses.isNotEmpty()) {
                    Text(if (strings.isArabic) "المخزن المستلم:" else "Target Warehouse:", style = MaterialTheme.typography.labelMedium)
                    warehouses.forEach { wh ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = targetWh?.id == wh.id, onClick = { targetWh = wh })
                            Text(wh.name)
                        }
                    }
                }
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(if (strings.isArabic) "السبب / ملاحظات" else "Reason / Notes") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val qty = qtyText.toDoubleOrNull() ?: return@Button
                onConfirm(
                    selectedType,
                    qty,
                    selectedType == StockMovementType.STOCKTAKE,
                    targetWh,
                    reason
                )
            }) { Text(strings.confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
