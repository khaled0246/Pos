package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.preferences.AppPreferences
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserPrefsState
import com.example.data.cloud.CloudSubscriptionDto
import com.example.data.cloud.FirestoreSyncRepository
import com.example.data.local.*
import com.example.data.repository.CartLineInput
import com.example.data.repository.PosRepository
import com.example.data.repository.PosSyncCoordinator
import com.example.data.repository.PurchaseLineInput
import com.example.data.repository.SyncBannerState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class CartItemUi(
    val key: String,
    val product: ProductEntity,
    val variant: ProductVariantEntity?,
    val quantity: Double,
    val unitPrice: Double
) {
    val lineTotal: Double get() = quantity * unitPrice
}

data class PosCartState(
    val lines: List<CartItemUi> = emptyList(),
    val selectedCustomerId: String = "",
    val discountText: String = "",
    val applyTax: Boolean = true,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val paidText: String = "",
    val invoiceType: InvoiceType = InvoiceType.SIMPLIFIED,
    val notes: String = "",
    val resumedSaleId: String? = null,
    val isWholesaleMode: Boolean = false
)

data class SmartPosUiState(
    val isLoading: Boolean = true,
    val isCreatingStore: Boolean = false,
    val userId: String = "",
    val userEmail: String = "",
    val userDisplayName: String = "",
    val isSuperAdmin: Boolean = false,
    val prefs: UserPrefsState = UserPrefsState(),
    val userAccount: UserEntity? = null,
    val businesses: List<BusinessEntity> = emptyList(),
    val activeBusiness: BusinessEntity? = null,
    val branches: List<BranchEntity> = emptyList(),
    val warehouses: List<WarehouseEntity> = emptyList(),
    val activeBranch: BranchEntity? = null,
    val activeWarehouse: WarehouseEntity? = null,
    val employees: List<EmployeeEntity> = emptyList(),
    val activeEmployee: EmployeeEntity? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val variants: List<ProductVariantEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val invoices: List<InvoiceEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val cashRegisters: List<CashRegisterEntity> = emptyList(),
    val notifications: List<NotificationEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val pendingSyncCount: Int = 0,
    val isOnline: Boolean = true,
    val syncState: SyncBannerState = SyncBannerState.Idle,
    val cart: PosCartState = PosCartState(),
    val adminSubscriptions: List<CloudSubscriptionDto> = emptyList(),
    val snackbarMessage: String? = null
) {
    val activeOpenRegister: CashRegisterEntity?
        get() = cashRegisters.firstOrNull { it.isOpen && (activeBranch == null || it.branchId == activeBranch.id) }

    val unreadNotificationsCount: Int
        get() = notifications.count { !it.isRead }

    val isSubscriptionActive: Boolean
        get() {
            val u = userAccount ?: return true
            if (u.subscriptionStatus == SubscriptionStatus.SUSPENDED.name) return false
            if (u.subscriptionStatus == SubscriptionStatus.EXPIRED.name) return false
            if (u.planTier == PlanTier.TRIAL.name && System.currentTimeMillis() > u.trialEndsAt) return false
            return true
        }

    fun hasPermission(key: PermissionKey): Boolean {
        val emp = activeEmployee ?: return true
        return emp.hasPermission(key)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainPosViewModel(
    private val currentUserId: String,
    private val currentUserEmail: String,
    private val currentUserName: String,
    private val repo: PosRepository,
    private val syncCoordinator: PosSyncCoordinator,
    private val cloudRepo: FirestoreSyncRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _cart = MutableStateFlow(PosCartState())
    private val _snackbar = MutableStateFlow<String?>(null)
    private val _isCreatingStore = MutableStateFlow(false)
    private val _isInitialPullDone = MutableStateFlow(false)

    private val isSuperAdmin = currentUserEmail.equals("khaledgodaacc@gmail.com", ignoreCase = true)

    init {
        viewModelScope.launch {
            // Pull cloud backup on login if local DB has no businesses yet
            val firstLocal = repo.observeBusinesses(currentUserId).firstOrNull().orEmpty()
            if (firstLocal.isEmpty()) {
                val pulled = syncCoordinator.pullFromCloud(currentUserId).getOrNull()
                if (!pulled.isNullOrBlank()) {
                    val branches = repo.observeBranches(pulled).firstOrNull().orEmpty()
                    val emps = repo.observeEmployees(pulled).firstOrNull().orEmpty()
                    preferences.setActiveContext(
                        businessId = pulled,
                        branchId = branches.firstOrNull()?.id ?: "",
                        employeeId = emps.firstOrNull()?.id ?: ""
                    )
                }
            }
            _isInitialPullDone.value = true
        }

        // Auto-sync whenever internet returns
        viewModelScope.launch {
            syncCoordinator.isOnlineFlow
                .filter { it }
                .collect {
                    syncCoordinator.syncPending(currentUserId)
                }
        }
    }

    private val adminSubsFlow: Flow<List<CloudSubscriptionDto>> =
        if (isSuperAdmin) {
            cloudRepo.observeAllSubscriptionsForAdmin()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(emptyList())
                }
        } else {
            flowOf(emptyList())
        }

    private val activeBusinessIdFlow: Flow<String> = combine(
        preferences.prefsFlow,
        repo.observeBusinesses(currentUserId)
    ) { prefs, businesses ->
        businesses.firstOrNull { it.id == prefs.activeBusinessId }?.id
            ?: businesses.firstOrNull()?.id
            ?: ""
    }.distinctUntilChanged()

    private val coreDataFlow = activeBusinessIdFlow.flatMapLatest { bizId ->
        if (bizId.isBlank()) {
            flowOf(BusinessBundle())
        } else {
            combine(
                repo.observeBusiness(bizId),
                repo.observeBranches(bizId),
                repo.observeWarehouses(bizId),
                repo.observeEmployees(bizId),
                repo.observeCategories(bizId),
                repo.observeProducts(bizId),
                repo.observeVariants(bizId)
            ) { arr ->
                @Suppress("UNCHECKED_CAST")
                BusinessBundle(
                    business = arr[0] as BusinessEntity?,
                    branches = arr[1] as List<BranchEntity>,
                    warehouses = arr[2] as List<WarehouseEntity>,
                    employees = arr[3] as List<EmployeeEntity>,
                    categories = arr[4] as List<CategoryEntity>,
                    products = arr[5] as List<ProductEntity>,
                    variants = arr[6] as List<ProductVariantEntity>
                )
            }
        }
    }

    private val operationsDataFlow = activeBusinessIdFlow.flatMapLatest { bizId ->
        if (bizId.isBlank()) {
            flowOf(OperationsBundle())
        } else {
            combine(
                repo.observeCustomers(bizId),
                repo.observeSuppliers(bizId),
                repo.observeSales(bizId),
                repo.observeAllSaleItems(bizId),
                repo.observePurchases(bizId),
                repo.observeInvoices(bizId),
                repo.observePayments(bizId),
                repo.observeExpenses(bizId),
                repo.observeStockMovements(bizId),
                repo.observeCashRegisters(bizId),
                repo.observeNotifications(bizId),
                repo.observeAuditLogs(bizId),
                repo.observeOutbox(bizId)
            ) { arr ->
                @Suppress("UNCHECKED_CAST")
                OperationsBundle(
                    customers = arr[0] as List<CustomerEntity>,
                    suppliers = arr[1] as List<SupplierEntity>,
                    sales = arr[2] as List<SaleEntity>,
                    saleItems = arr[3] as List<SaleItemEntity>,
                    purchases = arr[4] as List<PurchaseEntity>,
                    invoices = arr[5] as List<InvoiceEntity>,
                    payments = arr[6] as List<PaymentEntity>,
                    expenses = arr[7] as List<ExpenseEntity>,
                    stockMovements = arr[8] as List<StockMovementEntity>,
                    cashRegisters = arr[9] as List<CashRegisterEntity>,
                    notifications = arr[10] as List<NotificationEntity>,
                    auditLogs = arr[11] as List<AuditLogEntity>,
                    outbox = arr[12] as List<SyncOutboxEntity>
                )
            }
        }
    }

    val uiState: StateFlow<SmartPosUiState> = combine(
        _isInitialPullDone,
        _isCreatingStore,
        preferences.prefsFlow,
        repo.observeUser(currentUserId),
        repo.observeBusinesses(currentUserId),
        coreDataFlow,
        operationsDataFlow,
        syncCoordinator.isOnlineFlow,
        syncCoordinator.syncState,
        _cart,
        adminSubsFlow,
        _snackbar
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val pullDone = arr[0] as Boolean
        val creatingStore = arr[1] as Boolean
        val prefs = arr[2] as UserPrefsState
        val userAccount = arr[3] as UserEntity?
        val businesses = arr[4] as List<BusinessEntity>
        val core = arr[5] as BusinessBundle
        val ops = arr[6] as OperationsBundle
        val isOnline = arr[7] as Boolean
        val syncState = arr[8] as SyncBannerState
        val cart = arr[9] as PosCartState
        val adminSubs = arr[10] as List<CloudSubscriptionDto>
        val snackbar = arr[11] as String?

        val activeBranch = core.branches.firstOrNull { it.id == prefs.activeBranchId } ?: core.branches.firstOrNull()
        val activeWarehouse = core.warehouses.firstOrNull { it.branchId == activeBranch?.id && it.isDefault }
            ?: core.warehouses.firstOrNull { it.branchId == activeBranch?.id }
            ?: core.warehouses.firstOrNull()
        val activeEmployee = core.employees.firstOrNull { it.id == prefs.activeEmployeeId } ?: core.employees.firstOrNull()

        SmartPosUiState(
            isLoading = !pullDone,
            isCreatingStore = creatingStore,
            userId = currentUserId,
            userEmail = currentUserEmail,
            userDisplayName = currentUserName,
            isSuperAdmin = isSuperAdmin,
            prefs = prefs,
            userAccount = userAccount,
            businesses = businesses,
            activeBusiness = core.business,
            branches = core.branches,
            warehouses = core.warehouses,
            activeBranch = activeBranch,
            activeWarehouse = activeWarehouse,
            employees = core.employees,
            activeEmployee = activeEmployee,
            categories = core.categories,
            products = core.products,
            variants = core.variants,
            customers = ops.customers,
            suppliers = ops.suppliers,
            sales = ops.sales,
            saleItems = ops.saleItems,
            purchases = ops.purchases,
            invoices = ops.invoices,
            payments = ops.payments,
            expenses = ops.expenses,
            stockMovements = ops.stockMovements,
            cashRegisters = ops.cashRegisters,
            notifications = ops.notifications,
            auditLogs = ops.auditLogs,
            pendingSyncCount = ops.outbox.size,
            isOnline = isOnline,
            syncState = syncState,
            cart = cart,
            adminSubscriptions = adminSubs,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SmartPosUiState(
            userId = currentUserId,
            userEmail = currentUserEmail,
            userDisplayName = currentUserName,
            isSuperAdmin = isSuperAdmin
        )
    )

    fun clearSnackbar() {
        _snackbar.value = null
    }

    fun showMessage(msg: String) {
        _snackbar.value = msg
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            val next = if (uiState.value.prefs.languageCode == "ar") "en" else "ar"
            preferences.setLanguage(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferences.setThemeMode(mode)
        }
    }

    fun selectBranch(branchId: String) {
        viewModelScope.launch {
            preferences.setActiveBranch(branchId)
        }
    }

    fun selectEmployee(employeeId: String) {
        viewModelScope.launch {
            preferences.setActiveEmployee(employeeId)
        }
    }

    fun savePrinterConfig(address: String, name: String, widthMm: Int) {
        viewModelScope.launch {
            preferences.setPrinterConfig(address, name, widthMm)
            _snackbar.value = "تم حفظ إعدادات الطابعة"
        }
    }

    fun createStore(
        storeName: String,
        storeType: StoreType,
        branchName: String,
        phone: String,
        address: String,
        taxNumber: String,
        taxEnabled: Boolean,
        taxRate: Double
    ) {
        viewModelScope.launch {
            _isCreatingStore.value = true
            try {
                val (bizId, branchId, empId) = repo.createBusinessSetup(
                    userId = currentUserId,
                    ownerName = currentUserName.ifBlank { "المالك" },
                    ownerEmail = currentUserEmail,
                    storeName = storeName,
                    storeType = storeType,
                    branchName = branchName,
                    phone = phone,
                    address = address,
                    taxNumber = taxNumber,
                    taxEnabled = taxEnabled,
                    taxRatePercent = taxRate
                )
                preferences.setActiveContext(bizId, branchId, empId)
            } catch (e: Exception) {
                _snackbar.value = e.localizedMessage ?: "تعذر إنشاء المتجر"
            } finally {
                _isCreatingStore.value = false
            }
        }
    }

    // POS Cart Operations
    fun addToCart(product: ProductEntity, variant: ProductVariantEntity? = null) {
        val key = "${product.id}_${variant?.id ?: "base"}"
        val useWholesale = _cart.value.isWholesaleMode
        val unitPrice = when {
            variant != null -> variant.sellingPrice
            useWholesale && product.wholesalePrice > 0.0 -> product.wholesalePrice
            else -> product.sellingPrice
        }
        _cart.update { current ->
            val existing = current.lines.firstOrNull { it.key == key }
            val updatedLines = if (existing != null) {
                current.lines.map {
                    if (it.key == key) it.copy(quantity = it.quantity + 1.0) else it
                }
            } else {
                current.lines + CartItemUi(key, product, variant, 1.0, unitPrice)
            }
            current.copy(lines = updatedLines)
        }
    }

    fun toggleWholesaleMode(enabled: Boolean) {
        if (!uiState.value.hasPermission(PermissionKey.EDIT_PRICES)) {
            _snackbar.value = "ليس لديك صلاحية تعديل الأسعار"
            return
        }
        _cart.update { current ->
            val updatedLines = current.lines.map { line ->
                if (line.variant == null) {
                    val newPrice = if (enabled && line.product.wholesalePrice > 0.0) {
                        line.product.wholesalePrice
                    } else {
                        line.product.sellingPrice
                    }
                    line.copy(unitPrice = newPrice)
                } else {
                    line
                }
            }
            current.copy(isWholesaleMode = enabled, lines = updatedLines)
        }
    }

    fun scanBarcodeIntoCart(code: String) {
        val bizId = uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch {
            val found = repo.findProductByCode(bizId, code.trim())
            if (found != null) {
                addToCart(found.first, found.second)
                _snackbar.value = "تمت إضافة: ${found.first.name}"
            } else {
                _snackbar.value = "لم يتم العثور على منتج بالباركود: $code"
            }
        }
    }

    fun updateCartQty(key: String, newQty: Double) {
        _cart.update { current ->
            val updated = if (newQty <= 0.0) {
                current.lines.filterNot { it.key == key }
            } else {
                current.lines.map { if (it.key == key) it.copy(quantity = newQty) else it }
            }
            current.copy(lines = updated)
        }
    }

    fun updateCartPrice(key: String, newPrice: Double) {
        if (!uiState.value.hasPermission(PermissionKey.EDIT_PRICES)) {
            _snackbar.value = "ليس لديك صلاحية تعديل الأسعار"
            return
        }
        _cart.update { current ->
            current.copy(lines = current.lines.map {
                if (it.key == key) it.copy(unitPrice = newPrice.coerceAtLeast(0.0)) else it
            })
        }
    }

    fun updateCartMeta(
        customerId: String? = null,
        discountText: String? = null,
        applyTax: Boolean? = null,
        paymentMethod: PaymentMethod? = null,
        paidText: String? = null,
        invoiceType: InvoiceType? = null,
        notes: String? = null
    ) {
        _cart.update { current ->
            current.copy(
                selectedCustomerId = customerId ?: current.selectedCustomerId,
                discountText = discountText ?: current.discountText,
                applyTax = applyTax ?: current.applyTax,
                paymentMethod = paymentMethod ?: current.paymentMethod,
                paidText = paidText ?: current.paidText,
                invoiceType = invoiceType ?: current.invoiceType,
                notes = notes ?: current.notes
            )
        }
    }

    fun clearCart() {
        _cart.value = PosCartState()
    }

    fun completeOrHoldSale(isHoldOnly: Boolean, onSuccess: (SaleEntity) -> Unit = {}) {
        val state = uiState.value
        val business = state.activeBusiness ?: return
        val branchId = state.activeBranch?.id ?: return
        val warehouseId = state.activeWarehouse?.id ?: ""
        val cart = state.cart
        if (cart.lines.isEmpty()) {
            _snackbar.value = "السلة فارغة"
            return
        }
        if (!state.isSubscriptionActive) {
            _snackbar.value = "انتهت صلاحية الاشتراك، يرجى التجديد من قسم الاشتراكات"
            return
        }
        val discount = if (state.hasPermission(PermissionKey.APPLY_DISCOUNT)) {
            cart.discountText.toDoubleOrNull() ?: 0.0
        } else 0.0
        val customer = state.customers.firstOrNull { it.id == cart.selectedCustomerId }
        if ((cart.paymentMethod == PaymentMethod.CREDIT || cart.paymentMethod == PaymentMethod.PARTIAL) && customer == null && !isHoldOnly) {
            _snackbar.value = "يرجى اختيار العميل للدفع الآجل أو الجزئي"
            return
        }
        val paidVal = cart.paidText.toDoubleOrNull() ?: 0.0

        viewModelScope.launch {
            val sale = repo.commitSale(
                userId = currentUserId,
                business = business,
                branchId = branchId,
                warehouseId = warehouseId,
                employee = state.activeEmployee,
                customer = customer,
                lines = cart.lines.map { CartLineInput(it.product, it.variant, it.quantity, it.unitPrice) },
                discountAmount = discount,
                applyTax = cart.applyTax,
                paymentMethod = cart.paymentMethod,
                paidInput = paidVal,
                invoiceType = cart.invoiceType,
                notes = cart.notes,
                heldSaleId = cart.resumedSaleId,
                isHoldOnly = isHoldOnly
            )
            _cart.value = PosCartState()
            _snackbar.value = if (isHoldOnly) "تم تعليق الفاتورة ${sale.invoiceNumber}" else "تم إصدار الفاتورة ${sale.invoiceNumber}"
            onSuccess(sale)
        }
    }

    suspend fun loadSaleItems(saleId: String): List<SaleItemEntity> =
        repo.getSaleItems(saleId)

    fun resumeHeldSale(sale: SaleEntity) {
        val state = uiState.value
        viewModelScope.launch {
            val items = repo.getSaleItems(sale.id)
            val lines = items.mapNotNull { item ->
                val prod = state.products.firstOrNull { it.id == item.productId } ?: return@mapNotNull null
                val variant = state.variants.firstOrNull { it.id == item.variantId }
                CartItemUi("${prod.id}_${variant?.id ?: "base"}", prod, variant, item.quantity, item.unitPrice)
            }
            val parsedMethod = PaymentMethod.entries.firstOrNull { it.name == sale.paymentMethod } ?: PaymentMethod.CASH
            val parsedInvType = InvoiceType.entries.firstOrNull { it.name == sale.invoiceType } ?: InvoiceType.SIMPLIFIED
            _cart.value = PosCartState(
                lines = lines,
                selectedCustomerId = sale.customerId,
                discountText = if (sale.discountAmount > 0) sale.discountAmount.toString() else "",
                applyTax = sale.taxAmount > 0.0 || state.activeBusiness?.taxEnabled == true,
                paymentMethod = parsedMethod,
                paidText = if (sale.paidAmount > 0.0) sale.paidAmount.toString() else "",
                invoiceType = parsedInvType,
                notes = sale.notes,
                resumedSaleId = sale.id
            )
            _snackbar.value = "تم استرجاع الفاتورة المعلقة ${sale.invoiceNumber}"
        }
    }

    fun processReturn(sale: SaleEntity) {
        if (!uiState.value.hasPermission(PermissionKey.PROCESS_RETURN)) {
            _snackbar.value = "ليس لديك صلاحية تنفيذ المرتجعات"
            return
        }
        viewModelScope.launch {
            repo.processSaleReturn(currentUserId, sale, uiState.value.activeEmployee?.name ?: "الكاشير")
            _snackbar.value = "تم تسجيل مرتجع الفاتورة ${sale.invoiceNumber}"
        }
    }

    fun deleteSale(sale: SaleEntity) {
        if (!uiState.value.hasPermission(PermissionKey.DELETE_INVOICE)) {
            _snackbar.value = "ليس لديك صلاحية حذف الفواتير"
            return
        }
        viewModelScope.launch {
            repo.deleteHeldOrSale(currentUserId, sale, uiState.value.activeEmployee?.name ?: "الكاشير")
            _snackbar.value = "تم حذف الفاتورة"
        }
    }

    // Inventory & Catalog
    fun saveCategory(name: String) {
        val bizId = uiState.value.activeBusiness?.id ?: return
        if (name.isBlank()) return
        viewModelScope.launch { repo.saveCategory(currentUserId, bizId, name) }
    }

    fun saveProduct(product: ProductEntity, variants: List<ProductVariantEntity>) {
        if (!uiState.value.hasPermission(PermissionKey.MANAGE_INVENTORY)) {
            _snackbar.value = "ليس لديك صلاحية إدارة المخزون"
            return
        }
        viewModelScope.launch {
            repo.saveProduct(currentUserId, product, variants, uiState.value.activeEmployee?.name ?: "المسؤول")
            _snackbar.value = "تم حفظ المنتج ${product.name}"
        }
    }

    fun deleteProduct(product: ProductEntity) {
        if (!uiState.value.hasPermission(PermissionKey.MANAGE_INVENTORY)) {
            _snackbar.value = "ليس لديك صلاحية حذف المنتجات"
            return
        }
        viewModelScope.launch {
            repo.deleteProduct(currentUserId, product, uiState.value.activeEmployee?.name ?: "المسؤول")
            _snackbar.value = "تم حذف المنتج"
        }
    }

    fun adjustOrTransferStock(
        product: ProductEntity,
        type: StockMovementType,
        qty: Double,
        isAbsolute: Boolean,
        targetWarehouse: WarehouseEntity?,
        reason: String
    ) {
        if (!uiState.value.hasPermission(PermissionKey.MANAGE_INVENTORY)) {
            _snackbar.value = "ليس لديك صلاحية تعديل المخزون"
            return
        }
        viewModelScope.launch {
            repo.adjustOrTransferStock(
                currentUserId, product, type, qty, isAbsolute, targetWarehouse,
                uiState.value.activeEmployee?.name ?: "المسؤول", reason
            )
            _snackbar.value = "تم تحديث حركة المخزون"
        }
    }

    // Customers & Suppliers & Purchases
    fun saveCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            repo.saveCustomer(currentUserId, customer)
            _snackbar.value = "تم حفظ بيانات العميل"
        }
    }

    fun recordCustomerPayment(customer: CustomerEntity, amount: Double, method: PaymentMethod, notes: String) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.MANAGE_CUSTOMERS)) {
            _snackbar.value = "ليس لديك صلاحية تحصيل ديون العملاء"
            return
        }
        if (amount <= 0.0) return
        val bizId = state.activeBusiness?.id ?: return
        val branchId = state.activeBranch?.id ?: return
        viewModelScope.launch {
            repo.recordCustomerPayment(
                currentUserId, bizId, branchId, customer, amount, method,
                state.activeEmployee?.name ?: "المسؤول", notes
            )
            _snackbar.value = "تم تسجيل دفعة العميل"
        }
    }

    fun saveSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            repo.saveSupplier(currentUserId, supplier)
            _snackbar.value = "تم حفظ بيانات المورد"
        }
    }

    suspend fun loadPurchaseItems(purchaseId: String): List<PurchaseItemEntity> =
        repo.getPurchaseItems(purchaseId)

    fun commitPurchase(
        supplier: SupplierEntity,
        lines: List<PurchaseLineInput>,
        paidAmount: Double,
        isReturn: Boolean,
        notes: String
    ) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.MANAGE_SUPPLIERS)) {
            _snackbar.value = "ليس لديك صلاحية تسجيل المشتريات"
            return
        }
        val validLines = lines.filter { it.quantity > 0.0 }
        if (validLines.isEmpty()) {
            _snackbar.value = "أضف صنفاً واحداً على الأقل بكمية صحيحة"
            return
        }
        val bizId = state.activeBusiness?.id ?: return
        val branchId = state.activeBranch?.id ?: return
        val whId = state.activeWarehouse?.id ?: ""
        viewModelScope.launch {
            repo.commitPurchase(
                currentUserId, bizId, branchId, whId, supplier,
                state.activeEmployee?.name ?: "المسؤول", validLines, paidAmount, isReturn, notes
            )
            _snackbar.value = if (isReturn) "تم تسجيل مرتجع المشتريات" else "تم تسجيل فاتورة الشراء وتحديث المخزون"
        }
    }

    fun recordSupplierPayment(supplier: SupplierEntity, amount: Double, method: PaymentMethod, notes: String) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.MANAGE_SUPPLIERS)) {
            _snackbar.value = "ليس لديك صلاحية سداد الموردين"
            return
        }
        if (amount <= 0.0) return
        val bizId = state.activeBusiness?.id ?: return
        val branchId = state.activeBranch?.id ?: return
        viewModelScope.launch {
            repo.recordSupplierPayment(
                currentUserId, bizId, branchId, supplier, amount, method,
                state.activeEmployee?.name ?: "المسؤول", notes
            )
            _snackbar.value = "تم تسجيل السداد للمورد"
        }
    }

    // Accounting & Shifts
    fun recordExpense(category: ExpenseCategory, title: String, amount: Double, method: PaymentMethod, notes: String) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.VIEW_REPORTS) && !state.hasPermission(PermissionKey.CLOSE_SHIFT)) {
            _snackbar.value = "ليس لديك صلاحية تسجيل المصروفات"
            return
        }
        if (amount <= 0.0 || title.isBlank()) return
        val bizId = state.activeBusiness?.id ?: return
        val branchId = state.activeBranch?.id ?: return
        viewModelScope.launch {
            repo.recordExpense(
                currentUserId, bizId, branchId, category, title, amount, method,
                state.activeEmployee?.name ?: "المحاسب", notes
            )
            _snackbar.value = "تم تسجيل المصروف"
        }
    }

    fun openOrCloseShift(cashAmount: Double, isClosing: Boolean) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.CLOSE_SHIFT)) {
            _snackbar.value = "ليس لديك صلاحية فتح أو إغلاق الوردية"
            return
        }
        val bizId = state.activeBusiness?.id ?: return
        val branchId = state.activeBranch?.id ?: return
        viewModelScope.launch {
            repo.openOrCloseShift(
                currentUserId, bizId, branchId,
                state.activeEmployee?.name ?: "الكاشير", cashAmount, isClosing
            )
            _snackbar.value = if (isClosing) "تم إغلاق الوردية بنجاح" else "تم فتح الوردية بنجاح"
        }
    }

    // Employees, Branches, Sync, Settings, SaaS & Admin
    fun saveEmployee(employee: EmployeeEntity) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.MANAGE_EMPLOYEES)) {
            _snackbar.value = "ليس لديك صلاحية إدارة الموظفين"
            return
        }
        val maxEmp = state.userAccount?.maxEmployees ?: 5
        val isNew = state.employees.none { it.id == employee.id }
        if (isNew && state.employees.size >= maxEmp) {
            _snackbar.value = "تم بلوغ الحد الأقصى للموظفين في باقتك ($maxEmp)"
            return
        }
        viewModelScope.launch {
            repo.saveEmployee(currentUserId, employee)
            _snackbar.value = "تم حفظ بيانات الموظف"
        }
    }

    fun addBranch(branchName: String, address: String, phone: String, warehouseName: String) {
        val state = uiState.value
        if (!state.hasPermission(PermissionKey.MANAGE_BRANCHES)) {
            _snackbar.value = "ليس لديك صلاحية إدارة الفروع"
            return
        }
        val bizId = state.activeBusiness?.id ?: return
        val maxBranches = state.userAccount?.maxBranches ?: 2
        if (state.branches.size >= maxBranches) {
            _snackbar.value = "تم بلوغ الحد الأقصى للفروع في باقتك ($maxBranches)"
            return
        }
        viewModelScope.launch {
            repo.saveBranchAndWarehouse(currentUserId, bizId, branchName, address, phone, warehouseName)
            _snackbar.value = "تم إضافة الفرع والمخزن"
        }
    }

    fun updateBusinessSettings(updated: BusinessEntity) {
        viewModelScope.launch {
            repo.updateBusinessSettings(currentUserId, updated)
            _snackbar.value = "تم تحديث إعدادات المتجر"
        }
    }

    fun updateSubscriptionPlan(tier: PlanTier) {
        viewModelScope.launch {
            repo.updateSubscriptionPlan(currentUserId, tier)
            _snackbar.value = "تم تحديث الباقة إلى ${tier.arLabel}"
        }
    }

    fun adminUpdateTenantSubscription(
        targetUserId: String,
        tier: PlanTier,
        status: SubscriptionStatus,
        maxBranches: Int,
        maxEmployees: Int
    ) {
        if (!isSuperAdmin) return
        viewModelScope.launch {
            val res = cloudRepo.adminUpdateSubscription(targetUserId, tier, status, maxBranches, maxEmployees)
            _snackbar.value = if (res.isSuccess) "تم تحديث اشتراك العميل" else "تعذر تحديث الاشتراك"
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch { repo.markNotificationRead(id) }
    }

    fun markAllNotificationsRead() {
        val bizId = uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch { repo.markAllNotificationsRead(bizId) }
    }

    fun syncNow() {
        viewModelScope.launch {
            if (!cloudRepo.isSignedIn()) {
                _snackbar.value = "الوضع التجريبي المحلي مفعّل — سجل بحساب Google للمزامنة مع السحابة"
                return@launch
            }
            val pushRes = syncCoordinator.syncPending(currentUserId)
            val pullRes = syncCoordinator.pullFromCloud(currentUserId)
            _snackbar.value = if (pushRes.isSuccess && pullRes.isSuccess) {
                "تمت المزامنة السحابية بنجاح"
            } else {
                "تعذرت المزامنة — العمليات محفوظة محلياً بأمان"
            }
        }
    }
}

private data class BusinessBundle(
    val business: BusinessEntity? = null,
    val branches: List<BranchEntity> = emptyList(),
    val warehouses: List<WarehouseEntity> = emptyList(),
    val employees: List<EmployeeEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val variants: List<ProductVariantEntity> = emptyList()
)

private data class OperationsBundle(
    val customers: List<CustomerEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val invoices: List<InvoiceEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val cashRegisters: List<CashRegisterEntity> = emptyList(),
    val notifications: List<NotificationEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val outbox: List<SyncOutboxEntity> = emptyList()
)
