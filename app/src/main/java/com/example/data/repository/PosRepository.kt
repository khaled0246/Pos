package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.i18n.formatQty
import com.example.data.local.*
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.data.repository.PosSyncCoordinator.Companion.outboxRecord
import kotlinx.coroutines.flow.Flow
import java.util.Locale
import kotlin.math.max

class PosRepository(
    private val db: SmartPosDatabase,
    private val syncCoordinator: PosSyncCoordinator
) {
    private val dao = db.posDao()

    fun observeUser(userId: String): Flow<UserEntity?> = dao.observeUser(userId)
    fun observeBusinesses(ownerUserId: String): Flow<List<BusinessEntity>> = dao.observeBusinesses(ownerUserId)
    fun observeBusiness(businessId: String): Flow<BusinessEntity?> = dao.observeBusiness(businessId)
    fun observeBranches(businessId: String): Flow<List<BranchEntity>> = dao.observeBranches(businessId)
    fun observeWarehouses(businessId: String): Flow<List<WarehouseEntity>> = dao.observeWarehouses(businessId)
    fun observeEmployees(businessId: String): Flow<List<EmployeeEntity>> = dao.observeEmployees(businessId)
    fun observeCategories(businessId: String): Flow<List<CategoryEntity>> = dao.observeCategories(businessId)
    fun observeProducts(businessId: String): Flow<List<ProductEntity>> = dao.observeProducts(businessId)
    fun observeVariants(businessId: String): Flow<List<ProductVariantEntity>> = dao.observeVariants(businessId)
    fun observeCustomers(businessId: String): Flow<List<CustomerEntity>> = dao.observeCustomers(businessId)
    fun observeSuppliers(businessId: String): Flow<List<SupplierEntity>> = dao.observeSuppliers(businessId)
    fun observeSales(businessId: String): Flow<List<SaleEntity>> = dao.observeSales(businessId)
    fun observeAllSaleItems(businessId: String): Flow<List<SaleItemEntity>> = dao.observeAllSaleItems(businessId)
    fun observePurchases(businessId: String): Flow<List<PurchaseEntity>> = dao.observePurchases(businessId)
    fun observeInvoices(businessId: String): Flow<List<InvoiceEntity>> = dao.observeInvoices(businessId)
    fun observePayments(businessId: String): Flow<List<PaymentEntity>> = dao.observePayments(businessId)
    fun observeExpenses(businessId: String): Flow<List<ExpenseEntity>> = dao.observeExpenses(businessId)
    fun observeStockMovements(businessId: String): Flow<List<StockMovementEntity>> = dao.observeStockMovements(businessId)
    fun observeCashRegisters(businessId: String): Flow<List<CashRegisterEntity>> = dao.observeCashRegisters(businessId)
    fun observeNotifications(businessId: String): Flow<List<NotificationEntity>> = dao.observeNotifications(businessId)
    fun observeAuditLogs(businessId: String): Flow<List<AuditLogEntity>> = dao.observeAuditLogs(businessId)
    fun observeOutbox(businessId: String): Flow<List<SyncOutboxEntity>> = dao.observeOutbox(businessId)

    suspend fun getSaleItems(saleId: String): List<SaleItemEntity> = dao.getSaleItems(saleId)
    suspend fun getPurchaseItems(purchaseId: String): List<PurchaseItemEntity> = dao.getPurchaseItems(purchaseId)
    suspend fun findProductByCode(businessId: String, code: String): Pair<ProductEntity, ProductVariantEntity?>? {
        val variant = dao.findVariantByCode(businessId, code)
        if (variant != null) {
            val parent = dao.getProduct(variant.productId)
            if (parent != null && !parent.isDeleted) return parent to variant
        }
        val product = dao.findProductByCode(businessId, code) ?: return null
        return product to null
    }

    suspend fun createBusinessSetup(
        userId: String,
        ownerName: String,
        ownerEmail: String,
        storeName: String,
        storeType: StoreType,
        branchName: String,
        phone: String,
        address: String,
        taxNumber: String,
        taxEnabled: Boolean,
        taxRatePercent: Double
    ): Triple<String, String, String> {
        val businessId = newId("biz")
        val branchId = newId("br")
        val warehouseId = newId("wh")
        val ownerEmpId = newId("emp")
        val now = System.currentTimeMillis()

        db.withTransaction {
            val existingUser = dao.getUser(userId)
            val user = existingUser ?: UserEntity(
                id = userId,
                fullName = ownerName.ifBlank { "المالك" },
                email = ownerEmail,
                planTier = PlanTier.TRIAL.name,
                subscriptionStatus = SubscriptionStatus.TRIALING.name,
                maxBranches = PlanTier.TRIAL.maxBranches,
                maxEmployees = PlanTier.TRIAL.maxEmployees,
                trialEndsAt = now + 14L * 86_400_000L,
                renewsAt = now + 14L * 86_400_000L
            )
            dao.upsertUser(user)

            val business = BusinessEntity(
                id = businessId,
                ownerUserId = userId,
                name = storeName.trim(),
                storeType = storeType.name,
                phone = phone.trim(),
                address = address.trim(),
                taxNumber = taxNumber.trim(),
                taxEnabled = taxEnabled,
                taxRatePercent = taxRatePercent
            )
            dao.upsertBusiness(business)

            val branch = BranchEntity(
                id = branchId,
                businessId = businessId,
                name = branchName.trim().ifBlank { "الفرع الرئيسي" },
                phone = phone.trim(),
                address = address.trim(),
                isMain = true
            )
            dao.upsertBranch(branch)

            val warehouse = WarehouseEntity(
                id = warehouseId,
                businessId = businessId,
                branchId = branchId,
                name = "المخزن الرئيسي",
                location = address.trim(),
                isDefault = true
            )
            dao.upsertWarehouse(warehouse)

            val roles = RoleType.entries.map { rt ->
                RoleEntity(
                    id = "${businessId}_${rt.name}",
                    businessId = businessId,
                    code = rt.name,
                    nameAr = rt.arLabel,
                    nameEn = rt.enLabel
                )
            }
            dao.upsertRoles(roles)

            val perms = RoleType.entries.flatMap { rt ->
                val defaultSet = RolePermissionsDefaults.permissionsFor(rt)
                PermissionKey.entries.map { pk ->
                    PermissionEntity(
                        id = "${businessId}_${rt.name}_${pk.name}",
                        businessId = businessId,
                        roleId = "${businessId}_${rt.name}",
                        permissionKey = pk.name,
                        granted = pk in defaultSet
                    )
                }
            }
            dao.upsertPermissions(perms)

            val ownerEmployee = EmployeeEntity(
                id = ownerEmpId,
                businessId = businessId,
                branchId = branchId,
                name = ownerName.ifBlank { "المالك" },
                phone = phone.trim(),
                roleCode = RoleType.OWNER.name,
                permissionsCsv = PermissionKey.entries.joinToString(",") { it.name },
                pinCode = "0000"
            )
            dao.upsertEmployee(ownerEmployee)

            val categories = storeType.defaultCategoriesAr.map { catName ->
                CategoryEntity(
                    id = newId("cat"),
                    businessId = businessId,
                    name = catName
                )
            }
            dao.upsertCategories(categories)

            val register = CashRegisterEntity(
                id = newId("reg"),
                businessId = businessId,
                branchId = branchId,
                openedByEmployee = ownerEmployee.name,
                openingCash = 0.0
            )
            dao.upsertCashRegister(register)

            val audit = AuditLogEntity(
                id = newId("aud"),
                businessId = businessId,
                branchId = branchId,
                employeeId = ownerEmpId,
                employeeName = ownerEmployee.name,
                action = "CREATE_BUSINESS",
                entityType = "BUSINESS",
                entityId = businessId,
                details = "تأسيس النشاط التجاري: ${business.name}"
            )
            dao.upsertAuditLog(audit)

            dao.upsertOutbox(
                outboxRecord(
                    businessId, "branches", "BRANCH", branchId,
                    mapOf("branchId" to branchId, "name" to branch.name, "phone" to branch.phone, "address" to branch.address, "isMain" to true, "isActive" to true)
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "warehouses", "WAREHOUSE", warehouseId,
                    mapOf("branchId" to branchId, "name" to warehouse.name, "location" to warehouse.location, "isDefault" to true)
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "employees", "EMPLOYEE", ownerEmpId,
                    mapOf("branchId" to branchId, "name" to ownerEmployee.name, "phone" to ownerEmployee.phone, "roleCode" to ownerEmployee.roleCode, "permissionsCsv" to ownerEmployee.permissionsCsv, "isActive" to true)
                )
            )
            categories.forEach { cat ->
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "categories", "CATEGORY", cat.id,
                        mapOf("name" to cat.name, "colorHex" to cat.colorHex)
                    )
                )
            }
        }
        syncCoordinator.triggerBackgroundSync(userId)
        return Triple(businessId, branchId, ownerEmpId)
    }

    suspend fun saveCategory(userId: String, businessId: String, name: String) {
        val cat = CategoryEntity(id = newId("cat"), businessId = businessId, name = name.trim())
        db.withTransaction {
            dao.upsertCategory(cat)
            dao.upsertOutbox(
                outboxRecord(businessId, "categories", "CATEGORY", cat.id, mapOf("name" to cat.name, "colorHex" to cat.colorHex))
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun saveProduct(
        userId: String,
        product: ProductEntity,
        variants: List<ProductVariantEntity>,
        employeeName: String
    ) {
        val now = System.currentTimeMillis()
        val finalBarcode = product.barcode.ifBlank { generateEan13() }
        val finalSku = product.sku.ifBlank { "SKU-${now.toString().takeLast(6)}" }
        val totalStock = if (variants.isNotEmpty()) variants.sumOf { it.stockQty } else product.stockQty
        val finalProduct = product.copy(
            sku = finalSku,
            barcode = finalBarcode,
            stockQty = totalStock,
            hasVariants = variants.isNotEmpty(),
            updatedAt = now
        )

        db.withTransaction {
            val prev = dao.getProduct(finalProduct.id)
            dao.upsertProduct(finalProduct)

            val existingVariants = dao.getVariantsForProduct(finalProduct.id)
            val incomingVariantIds = variants.map { it.id }.toSet()
            existingVariants
                .filter { it.id !in incomingVariantIds }
                .forEach { removed ->
                    dao.deleteVariant(removed.id)
                }

            variants.forEach { v ->
                val cleanVar = v.copy(
                    productId = finalProduct.id,
                    businessId = finalProduct.businessId,
                    barcode = v.barcode.ifBlank { generateEan13() },
                    sku = v.sku.ifBlank { "${finalSku}-${v.size}${v.color}".take(24) },
                    updatedAt = now
                )
                dao.upsertVariant(cleanVar)
                dao.upsertOutbox(
                    outboxRecord(
                        finalProduct.businessId, "product_variants", "PRODUCT_VARIANT", cleanVar.id,
                        mapOf(
                            "productId" to cleanVar.productId,
                            "size" to cleanVar.size,
                            "color" to cleanVar.color,
                            "model" to cleanVar.model,
                            "sku" to cleanVar.sku,
                            "barcode" to cleanVar.barcode,
                            "purchasePrice" to cleanVar.purchasePrice,
                            "sellingPrice" to cleanVar.sellingPrice,
                            "stockQty" to cleanVar.stockQty
                        )
                    )
                )
            }

            if (prev == null && totalStock > 0) {
                val mov = StockMovementEntity(
                    id = newId("mov"),
                    businessId = finalProduct.businessId,
                    branchId = finalProduct.branchId,
                    warehouseId = finalProduct.warehouseId,
                    productId = finalProduct.id,
                    productName = finalProduct.name,
                    movementType = StockMovementType.ADJUSTMENT.name,
                    quantityDelta = totalStock,
                    previousQty = 0.0,
                    newQty = totalStock,
                    employeeName = employeeName,
                    reason = "رصيد افتتاحي للمنتج"
                )
                dao.upsertStockMovement(mov)
                dao.upsertOutbox(
                    outboxRecord(
                        finalProduct.businessId, "stock_movements", "STOCK_MOVEMENT", mov.id,
                        mapOf("branchId" to mov.branchId, "productId" to mov.productId, "title" to mov.productName, "quantity" to mov.quantityDelta)
                    )
                )
            }

            if (totalStock <= finalProduct.minStock) {
                createStockAlert(finalProduct)
            }

            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = finalProduct.businessId,
                    branchId = finalProduct.branchId,
                    employeeName = employeeName,
                    action = if (prev == null) "ADD_PRODUCT" else "UPDATE_PRODUCT",
                    entityType = "PRODUCT",
                    entityId = finalProduct.id,
                    details = "${finalProduct.name} (${finalProduct.sku})"
                )
            )

            dao.upsertOutbox(
                outboxRecord(
                    finalProduct.businessId, "products", "PRODUCT", finalProduct.id,
                    mapOf(
                        "branchId" to finalProduct.branchId,
                        "warehouseId" to finalProduct.warehouseId,
                        "categoryId" to finalProduct.categoryId,
                        "categoryName" to finalProduct.categoryName,
                        "supplierId" to finalProduct.supplierId,
                        "name" to finalProduct.name,
                        "description" to finalProduct.description,
                        "sku" to finalProduct.sku,
                        "barcode" to finalProduct.barcode,
                        "brand" to finalProduct.brand,
                        "unit" to finalProduct.unit,
                        "purchasePrice" to finalProduct.purchasePrice,
                        "sellingPrice" to finalProduct.sellingPrice,
                        "wholesalePrice" to finalProduct.wholesalePrice,
                        "stockQty" to finalProduct.stockQty,
                        "minStock" to finalProduct.minStock,
                        "hasVariants" to finalProduct.hasVariants,
                        "isDeleted" to false
                    )
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun deleteProduct(userId: String, product: ProductEntity, employeeName: String) {
        val deleted = product.copy(isDeleted = true, updatedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertProduct(deleted)
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = product.businessId,
                    branchId = product.branchId,
                    employeeName = employeeName,
                    action = "DELETE_PRODUCT",
                    entityType = "PRODUCT",
                    entityId = product.id,
                    details = "حذف المنتج: ${product.name}"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    product.businessId, "products", "PRODUCT", product.id,
                    mapOf("name" to product.name, "isDeleted" to true)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun commitSale(
        userId: String,
        business: BusinessEntity,
        branchId: String,
        warehouseId: String,
        employee: EmployeeEntity?,
        customer: CustomerEntity?,
        lines: List<CartLineInput>,
        discountAmount: Double,
        applyTax: Boolean,
        paymentMethod: PaymentMethod,
        paidInput: Double,
        invoiceType: InvoiceType,
        notes: String,
        heldSaleId: String? = null,
        isHoldOnly: Boolean = false
    ): SaleEntity {
        val now = System.currentTimeMillis()
        val saleId = heldSaleId ?: newId("sale")
        val invoiceNumber = "INV-${(now % 1_000_000L).toString().padStart(6, '0')}"

        val subtotal = lines.sumOf { it.unitPrice * it.quantity }
        val cleanDiscount = discountAmount.coerceIn(0.0, subtotal)
        val taxable = (subtotal - cleanDiscount).coerceAtLeast(0.0)
        val taxAmount = if (applyTax && business.taxEnabled) taxable * (business.taxRatePercent / 100.0) else 0.0
        val totalAmount = taxable + taxAmount
        val totalCost = lines.sumOf { (it.variant?.purchasePrice ?: it.product.purchasePrice) * it.quantity }
        val netProfit = taxable - totalCost

        val effectivePaid = when {
            isHoldOnly -> 0.0
            paymentMethod == PaymentMethod.CREDIT -> 0.0
            paymentMethod == PaymentMethod.PARTIAL -> paidInput.coerceIn(0.0, totalAmount)
            else -> paidInput.coerceAtLeast(totalAmount).let { totalAmount }
        }
        val remainingAmount = (totalAmount - effectivePaid).coerceAtLeast(0.0)
        val itemsSummary = lines.joinToString("، ") {
            val vLabel = it.variant?.displayLabel?.let { lbl -> " ($lbl)" } ?: ""
            "${it.product.name}$vLabel × ${formatQty(it.quantity)}"
        }

        val sale = SaleEntity(
            id = saleId,
            businessId = business.id,
            branchId = branchId,
            warehouseId = warehouseId,
            invoiceNumber = invoiceNumber,
            customerId = customer?.id ?: "",
            customerName = customer?.name ?: "عميل نقدي",
            employeeId = employee?.id ?: "",
            employeeName = employee?.name ?: "الكاشير",
            subtotal = subtotal,
            discountAmount = cleanDiscount,
            taxAmount = taxAmount,
            totalAmount = totalAmount,
            totalCost = totalCost,
            profitAmount = netProfit,
            paidAmount = effectivePaid,
            remainingAmount = remainingAmount,
            paymentMethod = paymentMethod.name,
            status = if (isHoldOnly) SaleStatus.HELD.name else SaleStatus.COMPLETED.name,
            invoiceType = invoiceType.name,
            dueDateMillis = if (remainingAmount > 0.0) now + 7L * 86_400_000L else null,
            notes = notes,
            itemsSummary = itemsSummary,
            createdAt = now,
            updatedAt = now
        )

        db.withTransaction {
            if (heldSaleId != null) {
                dao.deleteSaleItemsForSale(heldSaleId)
            }
            dao.upsertSale(sale)

            val saleItems = lines.map { line ->
                val unitCost = line.variant?.purchasePrice ?: line.product.purchasePrice
                SaleItemEntity(
                    id = newId("si"),
                    businessId = business.id,
                    saleId = saleId,
                    productId = line.product.id,
                    variantId = line.variant?.id ?: "",
                    productName = line.product.name,
                    variantLabel = line.variant?.displayLabel ?: "",
                    sku = line.variant?.sku ?: line.product.sku,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    unitCost = unitCost,
                    lineTotal = line.unitPrice * line.quantity,
                    lineCost = unitCost * line.quantity
                )
            }
            dao.upsertSaleItems(saleItems)

            if (!isHoldOnly) {
                // Deduct inventory and record stock movements
                for (line in lines) {
                    val currentProd = dao.getProduct(line.product.id) ?: line.product
                    val prevStock = currentProd.stockQty
                    val newStock = max(0.0, prevStock - line.quantity)

                    if (line.variant != null) {
                        val currentVar = dao.getVariant(line.variant.id) ?: line.variant
                        val newVarQty = max(0.0, currentVar.stockQty - line.quantity)
                        val updatedVar = currentVar.copy(stockQty = newVarQty, updatedAt = now)
                        dao.upsertVariant(updatedVar)
                        dao.upsertOutbox(
                            outboxRecord(
                                business.id, "product_variants", "PRODUCT_VARIANT", updatedVar.id,
                                mapOf(
                                    "productId" to updatedVar.productId,
                                    "size" to updatedVar.size,
                                    "color" to updatedVar.color,
                                    "model" to updatedVar.model,
                                    "sku" to updatedVar.sku,
                                    "barcode" to updatedVar.barcode,
                                    "purchasePrice" to updatedVar.purchasePrice,
                                    "sellingPrice" to updatedVar.sellingPrice,
                                    "stockQty" to updatedVar.stockQty
                                )
                            )
                        )
                    }
                    val updatedProd = currentProd.copy(stockQty = newStock, updatedAt = now)
                    dao.upsertProduct(updatedProd)
                    dao.upsertOutbox(
                        outboxRecord(
                            business.id, "products", "PRODUCT", updatedProd.id,
                            mapOf("branchId" to updatedProd.branchId, "name" to updatedProd.name, "stockQty" to updatedProd.stockQty, "sellingPrice" to updatedProd.sellingPrice)
                        )
                    )

                    val mov = StockMovementEntity(
                        id = newId("mov"),
                        businessId = business.id,
                        branchId = branchId,
                        warehouseId = warehouseId,
                        productId = updatedProd.id,
                        variantId = line.variant?.id ?: "",
                        productName = updatedProd.name,
                        movementType = StockMovementType.SALE_OUT.name,
                        quantityDelta = -line.quantity,
                        previousQty = prevStock,
                        newQty = newStock,
                        referenceId = saleId,
                        employeeName = sale.employeeName,
                        reason = "بيع فاتورة $invoiceNumber"
                    )
                    dao.upsertStockMovement(mov)
                    dao.upsertOutbox(
                        outboxRecord(
                            business.id, "stock_movements", "STOCK_MOVEMENT", mov.id,
                            mapOf("branchId" to branchId, "productId" to mov.productId, "title" to mov.productName, "quantity" to mov.quantityDelta)
                        )
                    )

                    if (newStock <= updatedProd.minStock) {
                        createStockAlert(updatedProd)
                    }
                }

                // Invoice record
                dao.upsertInvoice(
                    InvoiceEntity(
                        id = newId("inv"),
                        businessId = business.id,
                        branchId = branchId,
                        invoiceNumber = invoiceNumber,
                        invoiceType = invoiceType.name,
                        referenceId = saleId,
                        partyName = sale.customerName,
                        partyPhone = customer?.phone ?: "",
                        totalAmount = totalAmount,
                        paidAmount = effectivePaid,
                        remainingAmount = remainingAmount,
                        employeeName = sale.employeeName,
                        itemsSummary = itemsSummary,
                        createdAt = now
                    )
                )

                // Customer CRM balance & purchase history
                if (customer != null) {
                    val freshCust = dao.getCustomer(customer.id) ?: customer
                    val updatedCust = freshCust.copy(
                        totalPurchases = freshCust.totalPurchases + totalAmount,
                        paidAmount = freshCust.paidAmount + effectivePaid,
                        balanceDue = freshCust.balanceDue + remainingAmount,
                        lastVisitAt = now,
                        updatedAt = now
                    )
                    dao.upsertCustomer(updatedCust)
                    dao.upsertOutbox(
                        outboxRecord(
                            business.id, "customers", "CUSTOMER", updatedCust.id,
                            mapOf("name" to updatedCust.name, "phone" to updatedCust.phone, "totalPurchases" to updatedCust.totalPurchases, "paidAmount" to updatedCust.paidAmount, "balanceDue" to updatedCust.balanceDue)
                        )
                    )
                }

                // Payment record
                if (effectivePaid > 0.0) {
                    val payment = PaymentEntity(
                        id = newId("pay"),
                        businessId = business.id,
                        branchId = branchId,
                        partyType = "SALE",
                        partyId = customer?.id ?: "",
                        partyName = sale.customerName,
                        referenceId = saleId,
                        amount = effectivePaid,
                        paymentMethod = paymentMethod.name,
                        employeeName = sale.employeeName,
                        notes = "تحصيل فاتورة $invoiceNumber"
                    )
                    dao.upsertPayment(payment)
                    dao.upsertOutbox(
                        outboxRecord(
                            business.id, "payments", "PAYMENT", payment.id,
                            mapOf("branchId" to branchId, "title" to payment.partyName, "amount" to payment.amount)
                        )
                    )
                }

                // Update open cash register
                dao.getOpenCashRegister(business.id, branchId)?.let { reg ->
                    val updatedReg = when (paymentMethod) {
                        PaymentMethod.CARD -> reg.copy(cardSalesTotal = reg.cardSalesTotal + effectivePaid)
                        PaymentMethod.E_WALLET -> reg.copy(walletSalesTotal = reg.walletSalesTotal + effectivePaid)
                        PaymentMethod.CASH, PaymentMethod.PARTIAL -> reg.copy(
                            cashSalesTotal = reg.cashSalesTotal + effectivePaid,
                            expectedClosingCash = reg.expectedClosingCash + effectivePaid
                        )
                        PaymentMethod.CREDIT -> reg
                    }
                    dao.upsertCashRegister(updatedReg)
                }

                // Notifications
                dao.upsertNotification(
                    NotificationEntity(
                        id = newId("not"),
                        businessId = business.id,
                        branchId = branchId,
                        type = NotificationType.SALE_RECORDED.name,
                        title = "فاتورة بيع جديدة $invoiceNumber",
                        message = "الإجمالي: ${String.format(Locale.US, "%.2f", totalAmount)} ج.م — ${sale.customerName}",
                        referenceId = saleId
                    )
                )
                if (remainingAmount > 0.0) {
                    dao.upsertNotification(
                        NotificationEntity(
                            id = newId("not"),
                            businessId = business.id,
                            branchId = branchId,
                            type = NotificationType.INVOICE_DUE.name,
                            title = "فاتورة آجلة مستحقة $invoiceNumber",
                            message = "متبقي ${String.format(Locale.US, "%.2f", remainingAmount)} ج.م على ${sale.customerName}",
                            referenceId = saleId
                        )
                    )
                }

                // Audit log
                dao.upsertAuditLog(
                    AuditLogEntity(
                        id = newId("aud"),
                        businessId = business.id,
                        branchId = branchId,
                        employeeId = employee?.id ?: "",
                        employeeName = sale.employeeName,
                        action = "COMPLETE_SALE",
                        entityType = "SALE",
                        entityId = saleId,
                        details = "$invoiceNumber — ${String.format(Locale.US, "%.2f", totalAmount)} ج.م"
                    )
                )
            }

            dao.upsertOutbox(
                outboxRecord(
                    business.id, "sales", "SALE", saleId,
                    mapOf(
                        "branchId" to branchId,
                        "warehouseId" to warehouseId,
                        "invoiceNumber" to invoiceNumber,
                        "customerId" to sale.customerId,
                        "customerName" to sale.customerName,
                        "employeeId" to sale.employeeId,
                        "employeeName" to sale.employeeName,
                        "subtotal" to subtotal,
                        "discountAmount" to cleanDiscount,
                        "taxAmount" to taxAmount,
                        "totalAmount" to totalAmount,
                        "totalCost" to totalCost,
                        "profitAmount" to netProfit,
                        "paidAmount" to effectivePaid,
                        "remainingAmount" to remainingAmount,
                        "paymentMethod" to paymentMethod.name,
                        "status" to sale.status,
                        "invoiceType" to invoiceType.name,
                        "itemsSummary" to itemsSummary,
                        "createdAt" to now
                    )
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
        return sale
    }

    suspend fun processSaleReturn(userId: String, sale: SaleEntity, employeeName: String) {
        if (sale.status == SaleStatus.RETURNED.name) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            val items = dao.getSaleItems(sale.id)
            for (item in items) {
                val prod = dao.getProduct(item.productId)
                if (prod != null) {
                    val prev = prod.stockQty
                    val next = prev + item.quantity
                    val updatedProd = prod.copy(stockQty = next, updatedAt = now)
                    dao.upsertProduct(updatedProd)
                    dao.upsertOutbox(
                        outboxRecord(
                            sale.businessId, "products", "PRODUCT", updatedProd.id,
                            mapOf("branchId" to updatedProd.branchId, "name" to updatedProd.name, "stockQty" to updatedProd.stockQty)
                        )
                    )
                    if (item.variantId.isNotBlank()) {
                        dao.getVariant(item.variantId)?.let { v ->
                            val updatedVar = v.copy(stockQty = v.stockQty + item.quantity, updatedAt = now)
                            dao.upsertVariant(updatedVar)
                            dao.upsertOutbox(
                                outboxRecord(
                                    sale.businessId, "product_variants", "PRODUCT_VARIANT", updatedVar.id,
                                    mapOf(
                                        "productId" to updatedVar.productId,
                                        "size" to updatedVar.size,
                                        "color" to updatedVar.color,
                                        "model" to updatedVar.model,
                                        "sku" to updatedVar.sku,
                                        "barcode" to updatedVar.barcode,
                                        "purchasePrice" to updatedVar.purchasePrice,
                                        "sellingPrice" to updatedVar.sellingPrice,
                                        "stockQty" to updatedVar.stockQty
                                    )
                                )
                            )
                        }
                    }
                    val mov = StockMovementEntity(
                        id = newId("mov"),
                        businessId = sale.businessId,
                        branchId = sale.branchId,
                        warehouseId = sale.warehouseId,
                        productId = prod.id,
                        variantId = item.variantId,
                        productName = prod.name,
                        movementType = StockMovementType.RETURN_IN.name,
                        quantityDelta = item.quantity,
                        previousQty = prev,
                        newQty = next,
                        referenceId = sale.id,
                        employeeName = employeeName,
                        reason = "مرتجع فاتورة ${sale.invoiceNumber}"
                    )
                    dao.upsertStockMovement(mov)
                    dao.upsertOutbox(
                        outboxRecord(
                            sale.businessId, "stock_movements", "STOCK_MOVEMENT", mov.id,
                            mapOf("branchId" to sale.branchId, "productId" to mov.productId, "title" to mov.productName, "quantity" to mov.quantityDelta)
                        )
                    )
                }
            }

            if (sale.customerId.isNotBlank()) {
                dao.getCustomer(sale.customerId)?.let { cust ->
                    val updatedCust = cust.copy(
                        totalPurchases = max(0.0, cust.totalPurchases - sale.totalAmount),
                        paidAmount = max(0.0, cust.paidAmount - sale.paidAmount),
                        balanceDue = max(0.0, cust.balanceDue - sale.remainingAmount),
                        updatedAt = now
                    )
                    dao.upsertCustomer(updatedCust)
                    dao.upsertOutbox(
                        outboxRecord(
                            sale.businessId, "customers", "CUSTOMER", updatedCust.id,
                            mapOf("name" to updatedCust.name, "paidAmount" to updatedCust.paidAmount, "balanceDue" to updatedCust.balanceDue)
                        )
                    )
                }
            }

            if (sale.paidAmount > 0 && sale.paymentMethod in listOf(PaymentMethod.CASH.name, PaymentMethod.PARTIAL.name)) {
                dao.getOpenCashRegister(sale.businessId, sale.branchId)?.let { reg ->
                    dao.upsertCashRegister(
                        reg.copy(
                            cashRefundsTotal = reg.cashRefundsTotal + sale.paidAmount,
                            expectedClosingCash = reg.expectedClosingCash - sale.paidAmount
                        )
                    )
                }
            }

            dao.upsertSale(sale.copy(status = SaleStatus.RETURNED.name, updatedAt = now))
            dao.upsertInvoice(
                InvoiceEntity(
                    id = newId("inv"),
                    businessId = sale.businessId,
                    branchId = sale.branchId,
                    invoiceNumber = "RET-${sale.invoiceNumber}",
                    invoiceType = InvoiceType.RETURN.name,
                    referenceId = sale.id,
                    partyName = sale.customerName,
                    totalAmount = sale.totalAmount,
                    paidAmount = sale.paidAmount,
                    remainingAmount = 0.0,
                    employeeName = employeeName,
                    itemsSummary = sale.itemsSummary
                )
            )
            dao.upsertNotification(
                NotificationEntity(
                    id = newId("not"),
                    businessId = sale.businessId,
                    branchId = sale.branchId,
                    type = NotificationType.RETURN_RECORDED.name,
                    title = "مرتجع مبيعات ${sale.invoiceNumber}",
                    message = "تم إرجاع ${String.format(Locale.US, "%.2f", sale.totalAmount)} ج.م للمخزن",
                    referenceId = sale.id
                )
            )
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = sale.businessId,
                    branchId = sale.branchId,
                    employeeName = employeeName,
                    action = "SALE_RETURN",
                    entityType = "SALE",
                    entityId = sale.id,
                    details = "استرجاع الفاتورة ${sale.invoiceNumber}"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    sale.businessId, "sales", "SALE", sale.id,
                    mapOf("branchId" to sale.branchId, "status" to SaleStatus.RETURNED.name, "totalAmount" to sale.totalAmount)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun deleteHeldOrSale(userId: String, sale: SaleEntity, employeeName: String) {
        db.withTransaction {
            dao.deleteSaleItemsForSale(sale.id)
            dao.deleteSaleById(sale.id)
            dao.getInvoiceByReference(sale.id)?.let { dao.deleteInvoiceById(it.id) }
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = sale.businessId,
                    branchId = sale.branchId,
                    employeeName = employeeName,
                    action = "DELETE_SALE",
                    entityType = "SALE",
                    entityId = sale.id,
                    details = "حذف فاتورة ${sale.invoiceNumber}"
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun commitPurchase(
        userId: String,
        businessId: String,
        branchId: String,
        warehouseId: String,
        supplier: SupplierEntity,
        employeeName: String,
        lines: List<PurchaseLineInput>,
        paidAmount: Double,
        isReturn: Boolean = false,
        notes: String = ""
    ) {
        val now = System.currentTimeMillis()
        val purchaseId = newId("pur")
        val invoiceNo = (if (isReturn) "PRET-" else "PUR-") + (now % 1_000_000L).toString().padStart(6, '0')
        val total = lines.sumOf { it.unitCost * it.quantity }
        val cleanPaid = paidAmount.coerceIn(0.0, total)
        val remaining = (total - cleanPaid).coerceAtLeast(0.0)
        val summary = lines.joinToString("، ") {
            val vLabel = it.variant?.displayLabel?.let { lbl -> " ($lbl)" } ?: ""
            "${it.product.name}$vLabel × ${formatQty(it.quantity)}"
        }

        val purchase = PurchaseEntity(
            id = purchaseId,
            businessId = businessId,
            branchId = branchId,
            warehouseId = warehouseId,
            invoiceNumber = invoiceNo,
            supplierId = supplier.id,
            supplierName = supplier.name,
            employeeName = employeeName,
            totalAmount = total,
            paidAmount = cleanPaid,
            remainingAmount = remaining,
            isReturn = isReturn,
            notes = notes,
            itemsSummary = summary,
            createdAt = now,
            updatedAt = now
        )

        db.withTransaction {
            dao.upsertPurchase(purchase)
            val items = lines.map {
                PurchaseItemEntity(
                    id = newId("pi"),
                    businessId = businessId,
                    purchaseId = purchaseId,
                    productId = it.product.id,
                    variantId = it.variant?.id ?: "",
                    productName = it.product.name,
                    quantity = it.quantity,
                    unitCost = it.unitCost,
                    lineTotal = it.unitCost * it.quantity
                )
            }
            dao.upsertPurchaseItems(items)

            for (line in lines) {
                val freshProd = dao.getProduct(line.product.id) ?: line.product
                val prev = freshProd.stockQty
                val delta = if (isReturn) -line.quantity else line.quantity
                val next = max(0.0, prev + delta)
                val updatedProd = freshProd.copy(
                    stockQty = next,
                    purchasePrice = if (!isReturn && line.unitCost > 0.0) line.unitCost else freshProd.purchasePrice,
                    updatedAt = now
                )
                dao.upsertProduct(updatedProd)
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "products", "PRODUCT", updatedProd.id,
                        mapOf(
                            "branchId" to updatedProd.branchId,
                            "name" to updatedProd.name,
                            "purchasePrice" to updatedProd.purchasePrice,
                            "stockQty" to updatedProd.stockQty
                        )
                    )
                )
                if (line.variant != null) {
                    dao.getVariant(line.variant.id)?.let { v ->
                        val updatedVar = v.copy(
                            stockQty = max(0.0, v.stockQty + delta),
                            purchasePrice = if (!isReturn && line.unitCost > 0.0) line.unitCost else v.purchasePrice,
                            updatedAt = now
                        )
                        dao.upsertVariant(updatedVar)
                        dao.upsertOutbox(
                            outboxRecord(
                                businessId, "product_variants", "PRODUCT_VARIANT", updatedVar.id,
                                mapOf(
                                    "productId" to updatedVar.productId,
                                    "size" to updatedVar.size,
                                    "color" to updatedVar.color,
                                    "model" to updatedVar.model,
                                    "sku" to updatedVar.sku,
                                    "barcode" to updatedVar.barcode,
                                    "purchasePrice" to updatedVar.purchasePrice,
                                    "sellingPrice" to updatedVar.sellingPrice,
                                    "stockQty" to updatedVar.stockQty
                                )
                            )
                        )
                    }
                }
                if (isReturn && next <= updatedProd.minStock) {
                    createStockAlert(updatedProd)
                }
                val mov = StockMovementEntity(
                    id = newId("mov"),
                    businessId = businessId,
                    branchId = branchId,
                    warehouseId = warehouseId,
                    productId = freshProd.id,
                    variantId = line.variant?.id ?: "",
                    productName = freshProd.name,
                    movementType = if (isReturn) StockMovementType.PURCHASE_RETURN_OUT.name else StockMovementType.PURCHASE_IN.name,
                    quantityDelta = delta,
                    previousQty = prev,
                    newQty = next,
                    referenceId = purchaseId,
                    employeeName = employeeName,
                    reason = if (isReturn) "مرتجع مشتريات $invoiceNo" else "توريد مشتريات $invoiceNo"
                )
                dao.upsertStockMovement(mov)
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "stock_movements", "STOCK_MOVEMENT", mov.id,
                        mapOf("branchId" to branchId, "productId" to mov.productId, "title" to mov.productName, "quantity" to mov.quantityDelta)
                    )
                )
            }

            val freshSup = dao.getSupplier(supplier.id) ?: supplier
            val updatedSup = if (isReturn) {
                freshSup.copy(
                    totalPurchases = max(0.0, freshSup.totalPurchases - total),
                    paidAmount = max(0.0, freshSup.paidAmount - cleanPaid),
                    balanceDue = max(0.0, freshSup.balanceDue - remaining),
                    updatedAt = now
                )
            } else {
                freshSup.copy(
                    totalPurchases = freshSup.totalPurchases + total,
                    paidAmount = freshSup.paidAmount + cleanPaid,
                    balanceDue = freshSup.balanceDue + remaining,
                    updatedAt = now
                )
            }
            dao.upsertSupplier(updatedSup)

            dao.upsertInvoice(
                InvoiceEntity(
                    id = newId("inv"),
                    businessId = businessId,
                    branchId = branchId,
                    invoiceNumber = invoiceNo,
                    invoiceType = if (isReturn) InvoiceType.RETURN.name else InvoiceType.PURCHASE.name,
                    referenceId = purchaseId,
                    partyName = supplier.name,
                    partyPhone = supplier.phone,
                    totalAmount = total,
                    paidAmount = cleanPaid,
                    remainingAmount = remaining,
                    employeeName = employeeName,
                    itemsSummary = summary
                )
            )

            if (cleanPaid > 0.0) {
                val pay = PaymentEntity(
                    id = newId("pay"),
                    businessId = businessId,
                    branchId = branchId,
                    partyType = "SUPPLIER",
                    partyId = supplier.id,
                    partyName = supplier.name,
                    referenceId = purchaseId,
                    amount = cleanPaid,
                    paymentMethod = PaymentMethod.CASH.name,
                    employeeName = employeeName,
                    notes = if (isReturn) "استرداد نقدي لمرتجع مشتريات $invoiceNo" else "سداد فاتورة شراء $invoiceNo"
                )
                dao.upsertPayment(pay)
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "payments", "PAYMENT", pay.id,
                        mapOf("branchId" to branchId, "title" to pay.partyName, "amount" to pay.amount)
                    )
                )
                dao.getOpenCashRegister(businessId, branchId)?.let { reg ->
                    dao.upsertCashRegister(
                        if (isReturn) {
                            reg.copy(
                                cashCollectionsTotal = reg.cashCollectionsTotal + cleanPaid,
                                expectedClosingCash = reg.expectedClosingCash + cleanPaid
                            )
                        } else {
                            reg.copy(
                                cashExpensesTotal = reg.cashExpensesTotal + cleanPaid,
                                expectedClosingCash = reg.expectedClosingCash - cleanPaid
                            )
                        }
                    )
                }
            }

            dao.upsertNotification(
                NotificationEntity(
                    id = newId("not"),
                    businessId = businessId,
                    branchId = branchId,
                    type = if (isReturn) NotificationType.RETURN_RECORDED.name else NotificationType.PURCHASE_RECORDED.name,
                    title = if (isReturn) "مرتجع مشتريات $invoiceNo" else "فاتورة شراء $invoiceNo",
                    message = "المورد: ${supplier.name} — الإجمالي: ${String.format(Locale.US, "%.2f", total)} ج.م",
                    referenceId = purchaseId
                )
            )
            val audit = AuditLogEntity(
                id = newId("aud"),
                businessId = businessId,
                branchId = branchId,
                employeeName = employeeName,
                action = if (isReturn) "PURCHASE_RETURN" else "CREATE_PURCHASE",
                entityType = "PURCHASE",
                entityId = purchaseId,
                details = "$invoiceNo — ${supplier.name} (${String.format(Locale.US, "%.2f", total)} ج.م)"
            )
            dao.upsertAuditLog(audit)
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "purchases", "PURCHASE", purchaseId,
                    mapOf(
                        "branchId" to branchId,
                        "warehouseId" to warehouseId,
                        "invoiceNumber" to invoiceNo,
                        "supplierId" to supplier.id,
                        "supplierName" to supplier.name,
                        "employeeName" to employeeName,
                        "totalAmount" to total,
                        "paidAmount" to cleanPaid,
                        "remainingAmount" to remaining,
                        "isReturn" to isReturn,
                        "notes" to notes,
                        "itemsSummary" to summary,
                        "createdAt" to now,
                        "title" to invoiceNo,
                        "amount" to total
                    )
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "suppliers", "SUPPLIER", updatedSup.id,
                    mapOf("name" to updatedSup.name, "phone" to updatedSup.phone, "totalPurchases" to updatedSup.totalPurchases, "paidAmount" to updatedSup.paidAmount, "balanceDue" to updatedSup.balanceDue)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun saveCustomer(userId: String, customer: CustomerEntity) {
        val clean = customer.copy(updatedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertCustomer(clean)
            dao.upsertOutbox(
                outboxRecord(
                    clean.businessId, "customers", "CUSTOMER", clean.id,
                    mapOf("name" to clean.name, "phone" to clean.phone, "address" to clean.address, "notes" to clean.notes, "totalPurchases" to clean.totalPurchases, "paidAmount" to clean.paidAmount, "balanceDue" to clean.balanceDue)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun saveSupplier(userId: String, supplier: SupplierEntity) {
        val clean = supplier.copy(updatedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertSupplier(clean)
            dao.upsertOutbox(
                outboxRecord(
                    clean.businessId, "suppliers", "SUPPLIER", clean.id,
                    mapOf("name" to clean.name, "phone" to clean.phone, "address" to clean.address, "notes" to clean.notes, "totalPurchases" to clean.totalPurchases, "paidAmount" to clean.paidAmount, "balanceDue" to clean.balanceDue)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun recordCustomerPayment(
        userId: String,
        businessId: String,
        branchId: String,
        customer: CustomerEntity,
        amount: Double,
        method: PaymentMethod,
        employeeName: String,
        notes: String
    ) {
        val now = System.currentTimeMillis()
        val cleanAmt = amount.coerceAtLeast(0.0)
        if (cleanAmt <= 0.0) return
        db.withTransaction {
            val fresh = dao.getCustomer(customer.id) ?: customer
            val updated = fresh.copy(
                paidAmount = fresh.paidAmount + cleanAmt,
                balanceDue = max(0.0, fresh.balanceDue - cleanAmt),
                updatedAt = now
            )
            dao.upsertCustomer(updated)
            val payment = PaymentEntity(
                id = newId("pay"),
                businessId = businessId,
                branchId = branchId,
                partyType = "CUSTOMER",
                partyId = updated.id,
                partyName = updated.name,
                amount = cleanAmt,
                paymentMethod = method.name,
                employeeName = employeeName,
                notes = notes.ifBlank { "تحصيل مديونية عميل" }
            )
            dao.upsertPayment(payment)
            if (method == PaymentMethod.CASH) {
                dao.getOpenCashRegister(businessId, branchId)?.let { reg ->
                    dao.upsertCashRegister(
                        reg.copy(
                            cashCollectionsTotal = reg.cashCollectionsTotal + cleanAmt,
                            expectedClosingCash = reg.expectedClosingCash + cleanAmt
                        )
                    )
                }
            }
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = businessId,
                    branchId = branchId,
                    employeeName = employeeName,
                    action = "CUSTOMER_PAYMENT",
                    entityType = "CUSTOMER",
                    entityId = updated.id,
                    details = "تحصيل $cleanAmt ج.م من ${updated.name}"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "customers", "CUSTOMER", updated.id,
                    mapOf("name" to updated.name, "paidAmount" to updated.paidAmount, "balanceDue" to updated.balanceDue)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun recordSupplierPayment(
        userId: String,
        businessId: String,
        branchId: String,
        supplier: SupplierEntity,
        amount: Double,
        method: PaymentMethod,
        employeeName: String,
        notes: String
    ) {
        val now = System.currentTimeMillis()
        val cleanAmt = amount.coerceAtLeast(0.0)
        if (cleanAmt <= 0.0) return
        db.withTransaction {
            val fresh = dao.getSupplier(supplier.id) ?: supplier
            val updated = fresh.copy(
                paidAmount = fresh.paidAmount + cleanAmt,
                balanceDue = max(0.0, fresh.balanceDue - cleanAmt),
                updatedAt = now
            )
            dao.upsertSupplier(updated)
            dao.upsertPayment(
                PaymentEntity(
                    id = newId("pay"),
                    businessId = businessId,
                    branchId = branchId,
                    partyType = "SUPPLIER",
                    partyId = updated.id,
                    partyName = updated.name,
                    amount = cleanAmt,
                    paymentMethod = method.name,
                    employeeName = employeeName,
                    notes = notes.ifBlank { "سداد مستحقات مورد" }
                )
            )
            if (method == PaymentMethod.CASH) {
                dao.getOpenCashRegister(businessId, branchId)?.let { reg ->
                    dao.upsertCashRegister(
                        reg.copy(
                            cashExpensesTotal = reg.cashExpensesTotal + cleanAmt,
                            expectedClosingCash = reg.expectedClosingCash - cleanAmt
                        )
                    )
                }
            }
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = businessId,
                    branchId = branchId,
                    employeeName = employeeName,
                    action = "SUPPLIER_PAYMENT",
                    entityType = "SUPPLIER",
                    entityId = updated.id,
                    details = "سداد $cleanAmt ج.م للمورد ${updated.name}"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "suppliers", "SUPPLIER", updated.id,
                    mapOf("name" to updated.name, "paidAmount" to updated.paidAmount, "balanceDue" to updated.balanceDue)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun recordExpense(
        userId: String,
        businessId: String,
        branchId: String,
        category: ExpenseCategory,
        title: String,
        amount: Double,
        method: PaymentMethod,
        employeeName: String,
        notes: String
    ) {
        val cleanAmt = amount.coerceAtLeast(0.0)
        if (cleanAmt <= 0.0 || title.isBlank()) return
        val expense = ExpenseEntity(
            id = newId("exp"),
            businessId = businessId,
            branchId = branchId,
            category = category.name,
            title = title.trim(),
            amount = cleanAmt,
            paymentMethod = method.name,
            employeeName = employeeName,
            notes = notes
        )
        db.withTransaction {
            dao.upsertExpense(expense)
            if (method == PaymentMethod.CASH) {
                dao.getOpenCashRegister(businessId, branchId)?.let { reg ->
                    dao.upsertCashRegister(
                        reg.copy(
                            cashExpensesTotal = reg.cashExpensesTotal + cleanAmt,
                            expectedClosingCash = reg.expectedClosingCash - cleanAmt
                        )
                    )
                }
            }
            dao.upsertAuditLog(
                AuditLogEntity(
                    id = newId("aud"),
                    businessId = businessId,
                    branchId = branchId,
                    employeeName = employeeName,
                    action = "ADD_EXPENSE",
                    entityType = "EXPENSE",
                    entityId = expense.id,
                    details = "${expense.title} — ${expense.amount} ج.م"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "expenses", "EXPENSE", expense.id,
                    mapOf("branchId" to branchId, "category" to expense.category, "title" to expense.title, "amount" to expense.amount, "paymentMethod" to expense.paymentMethod, "employeeName" to employeeName, "notes" to notes, "createdAt" to expense.createdAt)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun adjustOrTransferStock(
        userId: String,
        product: ProductEntity,
        movementType: StockMovementType,
        newOrDeltaQty: Double,
        isAbsoluteStocktake: Boolean,
        targetWarehouse: WarehouseEntity?,
        employeeName: String,
        reason: String
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val fresh = dao.getProduct(product.id) ?: product
            val prevQty = fresh.stockQty
            val nextQty = when {
                isAbsoluteStocktake -> max(0.0, newOrDeltaQty)
                movementType in listOf(StockMovementType.DAMAGED, StockMovementType.LOST, StockMovementType.TRANSFER_OUT) ->
                    max(0.0, prevQty - kotlin.math.abs(newOrDeltaQty))
                else -> max(0.0, prevQty + newOrDeltaQty)
            }
            val delta = nextQty - prevQty

            val updated = fresh.copy(
                stockQty = nextQty,
                updatedAt = now
            )
            dao.upsertProduct(updated)

            val mov = StockMovementEntity(
                id = newId("mov"),
                businessId = fresh.businessId,
                branchId = fresh.branchId,
                warehouseId = fresh.warehouseId,
                targetWarehouseId = targetWarehouse?.id ?: "",
                productId = fresh.id,
                productName = fresh.name,
                movementType = movementType.name,
                quantityDelta = delta,
                previousQty = prevQty,
                newQty = nextQty,
                employeeName = employeeName,
                reason = reason.ifBlank { movementType.arLabel }
            )
            dao.upsertStockMovement(mov)

            if (movementType == StockMovementType.TRANSFER_OUT && targetWarehouse != null) {
                dao.upsertNotification(
                    NotificationEntity(
                        id = newId("not"),
                        businessId = fresh.businessId,
                        branchId = targetWarehouse.branchId,
                        type = NotificationType.BRANCH_ACTIVITY.name,
                        title = "نقل مخزون: ${fresh.name}",
                        message = "تم نقل ${formatQty(kotlin.math.abs(delta))} إلى ${targetWarehouse.name}"
                    )
                )
            }

            if (nextQty <= updated.minStock) {
                createStockAlert(updated)
            }

            dao.upsertOutbox(
                outboxRecord(
                    fresh.businessId, "products", "PRODUCT", updated.id,
                    mapOf("branchId" to updated.branchId, "name" to updated.name, "stockQty" to updated.stockQty)
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    fresh.businessId, "stock_movements", "STOCK_MOVEMENT", mov.id,
                    mapOf("branchId" to mov.branchId, "productId" to mov.productId, "title" to mov.productName, "quantity" to mov.quantityDelta)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun openOrCloseShift(
        userId: String,
        businessId: String,
        branchId: String,
        employeeName: String,
        openingOrCountedCash: Double,
        isClosing: Boolean
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val openReg = dao.getOpenCashRegister(businessId, branchId)
            if (isClosing && openReg != null) {
                val closed = openReg.copy(
                    closedByEmployee = employeeName,
                    actualClosingCash = openingOrCountedCash,
                    variance = openingOrCountedCash - openReg.expectedClosingCash,
                    isOpen = false,
                    closedAt = now
                )
                dao.upsertCashRegister(closed)
                val audit = AuditLogEntity(
                    id = newId("aud"),
                    businessId = businessId,
                    branchId = branchId,
                    employeeName = employeeName,
                    action = "CLOSE_SHIFT",
                    entityType = "CASH_REGISTER",
                    entityId = closed.id,
                    details = "إغلاق الوردية — الفعلي: $openingOrCountedCash / المتوقع: ${closed.expectedClosingCash}"
                )
                dao.upsertAuditLog(audit)
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "cash_registers", "CASH_REGISTER", closed.id,
                        mapOf(
                            "branchId" to branchId,
                            "openedByEmployee" to closed.openedByEmployee,
                            "closedByEmployee" to closed.closedByEmployee,
                            "openingCash" to closed.openingCash,
                            "expectedClosingCash" to closed.expectedClosingCash,
                            "actualClosingCash" to closed.actualClosingCash,
                            "variance" to closed.variance,
                            "isOpen" to false
                        )
                    )
                )
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "audit_logs", "AUDIT_LOG", audit.id,
                        mapOf("branchId" to branchId, "title" to audit.action, "details" to audit.details)
                    )
                )
            } else if (!isClosing && openReg == null) {
                val opened = CashRegisterEntity(
                    id = newId("reg"),
                    businessId = businessId,
                    branchId = branchId,
                    openedByEmployee = employeeName,
                    openingCash = openingOrCountedCash,
                    expectedClosingCash = openingOrCountedCash
                )
                dao.upsertCashRegister(opened)
                dao.upsertOutbox(
                    outboxRecord(
                        businessId, "cash_registers", "CASH_REGISTER", opened.id,
                        mapOf(
                            "branchId" to branchId,
                            "openedByEmployee" to opened.openedByEmployee,
                            "openingCash" to opened.openingCash,
                            "expectedClosingCash" to opened.expectedClosingCash,
                            "isOpen" to true
                        )
                    )
                )
            }
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun saveEmployee(userId: String, employee: EmployeeEntity) {
        val clean = employee.copy(updatedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertEmployee(clean)
            dao.upsertOutbox(
                outboxRecord(
                    clean.businessId, "employees", "EMPLOYEE", clean.id,
                    mapOf("branchId" to clean.branchId, "name" to clean.name, "phone" to clean.phone, "roleCode" to clean.roleCode, "permissionsCsv" to clean.permissionsCsv, "isActive" to clean.isActive)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun saveBranchAndWarehouse(
        userId: String,
        businessId: String,
        branchName: String,
        address: String,
        phone: String,
        warehouseName: String
    ) {
        val branchId = newId("br")
        val warehouseId = newId("wh")
        db.withTransaction {
            val branch = BranchEntity(
                id = branchId,
                businessId = businessId,
                name = branchName.trim(),
                phone = phone.trim(),
                address = address.trim()
            )
            dao.upsertBranch(branch)
            val wh = WarehouseEntity(
                id = warehouseId,
                businessId = businessId,
                branchId = branchId,
                name = warehouseName.trim().ifBlank { "مخزن $branchName" },
                location = address.trim(),
                isDefault = true
            )
            dao.upsertWarehouse(wh)
            dao.upsertNotification(
                NotificationEntity(
                    id = newId("not"),
                    businessId = businessId,
                    branchId = branchId,
                    type = NotificationType.BRANCH_ACTIVITY.name,
                    title = "فرع جديد: ${branch.name}",
                    message = "تم إضافة الفرع والمخزن التابع له بنجاح"
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "branches", "BRANCH", branchId,
                    mapOf("branchId" to branchId, "name" to branch.name, "phone" to branch.phone, "address" to branch.address, "isMain" to false, "isActive" to true)
                )
            )
            dao.upsertOutbox(
                outboxRecord(
                    businessId, "warehouses", "WAREHOUSE", warehouseId,
                    mapOf("branchId" to branchId, "name" to wh.name, "location" to wh.location, "isDefault" to true)
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun updateBusinessSettings(userId: String, business: BusinessEntity) {
        val clean = business.copy(updatedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertBusiness(clean)
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun updateSubscriptionPlan(userId: String, tier: PlanTier) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val user = dao.getUser(userId) ?: return@withTransaction
            val durationDays = if (tier == PlanTier.YEARLY) 365L else 30L
            dao.upsertUser(
                user.copy(
                    planTier = tier.name,
                    subscriptionStatus = if (tier == PlanTier.TRIAL) SubscriptionStatus.TRIALING.name else SubscriptionStatus.ACTIVE.name,
                    maxBranches = tier.maxBranches,
                    maxEmployees = tier.maxEmployees,
                    renewsAt = now + durationDays * 86_400_000L,
                    updatedAt = now
                )
            )
        }
        syncCoordinator.triggerBackgroundSync(userId)
    }

    suspend fun markNotificationRead(id: String) = dao.markNotificationRead(id)
    suspend fun markAllNotificationsRead(businessId: String) = dao.markAllNotificationsRead(businessId)

    private suspend fun createStockAlert(product: ProductEntity) {
        val outOfStock = product.stockQty <= 0.0
        dao.upsertNotification(
            NotificationEntity(
                id = newId("not"),
                businessId = product.businessId,
                branchId = product.branchId,
                type = if (outOfStock) NotificationType.OUT_OF_STOCK.name else NotificationType.LOW_STOCK.name,
                title = if (outOfStock) "نفاد مخزون: ${product.name}" else "تنبيه انخفاض مخزون: ${product.name}",
                message = "الكمية الحالية ${formatQty(product.stockQty)} (الحد الأدنى ${formatQty(product.minStock)})",
                referenceId = product.id
            )
        )
    }

    fun generateEan13(): String = Companion.generateEan13()

    companion object {
        fun generateEan13(): String {
            val base = "622" + (100000000..999999999).random().toString()
            var sum = 0
            for (i in base.indices) {
                val digit = base[i] - '0'
                sum += if (i % 2 == 0) digit else digit * 3
            }
            val check = (10 - (sum % 10)) % 10
            return base + check.toString()
        }
    }
}
