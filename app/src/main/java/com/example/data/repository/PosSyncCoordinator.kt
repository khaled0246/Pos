package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.cloud.FirestoreSyncRepository
import com.example.data.cloud.NetworkMonitor
import com.example.data.local.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

data class CartLineInput(
    val product: ProductEntity,
    val variant: ProductVariantEntity?,
    val quantity: Double,
    val unitPrice: Double
)

data class PurchaseLineInput(
    val product: ProductEntity,
    val variant: ProductVariantEntity?,
    val quantity: Double,
    val unitCost: Double
)

sealed interface SyncBannerState {
    data object Idle : SyncBannerState
    data object Syncing : SyncBannerState
    data class Synced(val timestamp: Long) : SyncBannerState
    data class Error(val message: String) : SyncBannerState
}

class PosSyncCoordinator(
    private val db: SmartPosDatabase,
    private val cloud: FirestoreSyncRepository,
    private val networkMonitor: NetworkMonitor
) {
    private val dao = db.posDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _syncState = MutableStateFlow<SyncBannerState>(SyncBannerState.Idle)
    val syncState: StateFlow<SyncBannerState> = _syncState.asStateFlow()

    val isOnlineFlow: Flow<Boolean> = networkMonitor.isOnlineFlow

    fun triggerBackgroundSync(userId: String) {
        if (userId.isBlank() || !cloud.isSignedIn() || !networkMonitor.isCurrentlyOnline()) return
        scope.launch {
            syncPending(userId)
        }
    }

    suspend fun syncPending(userId: String): Result<Int> {
        if (userId.isBlank() || !cloud.isSignedIn()) return Result.success(0)
        if (!networkMonitor.isCurrentlyOnline()) {
            return Result.failure(IllegalStateException("Offline"))
        }
        _syncState.value = SyncBannerState.Syncing
        return try {
            val userBusinesses = dao.observeBusinesses(userId).first()
            dao.getUser(userId)?.let { u ->
                var latestBizName = "Smart POS"
                userBusinesses.forEach { biz ->
                    latestBizName = biz.name
                    cloud.upsertBusiness(biz)
                }
                cloud.upsertUserProfile(u, userBusinesses.firstOrNull()?.id ?: "")
                cloud.upsertSubscription(u, latestBizName)
            }

            val pending = dao.getPendingOutbox()
            var syncedCount = 0
            for (item in pending) {
                val res = cloud.pushOutboxItem(item)
                if (res.isSuccess) {
                    dao.deleteOutboxItem(item.id)
                    syncedCount++
                } else {
                    dao.updateOutboxItem(
                        item.copy(
                            status = "FAILED",
                            retryCount = item.retryCount + 1,
                            lastError = res.exceptionOrNull()?.message ?: "Sync failed"
                        )
                    )
                }
            }
            _syncState.value = SyncBannerState.Synced(System.currentTimeMillis())
            Result.success(syncedCount)
        } catch (e: Exception) {
            _syncState.value = SyncBannerState.Error(e.message ?: "Sync error")
            Result.failure(e)
        }
    }

    suspend fun pullFromCloud(userId: String): Result<String?> {
        if (userId.isBlank() || !cloud.isSignedIn()) return Result.success(null)
        val bizRes = cloud.fetchBusinesses(userId)
        val businesses = bizRes.getOrElse { return Result.failure(it) }
        var firstBusinessId: String? = null

        val subRes = cloud.fetchMySubscription(userId).getOrNull()
        val existingUser = dao.getUser(userId)
        if (subRes != null) {
            val mergedUser = (existingUser ?: UserEntity(
                id = userId,
                fullName = subRes.ownerEmail.substringBefore("@"),
                email = subRes.ownerEmail
            )).copy(
                planTier = subRes.planTier,
                subscriptionStatus = subRes.status,
                maxBranches = subRes.maxBranches.toInt(),
                maxEmployees = subRes.maxEmployees.toInt(),
                trialEndsAt = if (subRes.trialEndsAtMillis > 0) subRes.trialEndsAtMillis else (existingUser?.trialEndsAt ?: System.currentTimeMillis() + 14L * 86_400_000L),
                renewsAt = subRes.renewsAtMillis
            )
            dao.upsertUser(mergedUser)
        }

        if (businesses.isEmpty()) return Result.success(null)

        db.withTransaction {
            for (dto in businesses) {
                if (firstBusinessId == null) firstBusinessId = dto.businessId
                dao.upsertBusiness(
                    BusinessEntity(
                        id = dto.businessId,
                        ownerUserId = dto.userId,
                        name = dto.name,
                        storeType = dto.storeType,
                        phone = dto.phone,
                        address = dto.address,
                        taxNumber = dto.taxNumber,
                        currencyCode = dto.currencyCode,
                        taxEnabled = dto.taxEnabled,
                        taxRatePercent = dto.taxRatePercent,
                        receiptFooter = dto.receiptFooter,
                        updatedAt = dto.updatedAtEpoch
                    )
                )
            }
        }

        // Pull core operational collections for multi-device continuity
        pullSyncCollection(userId, "branches") { doc ->
            val p = doc.payload
            dao.upsertBranch(
                BranchEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    name = p["name"]?.toString() ?: doc.title,
                    phone = p["phone"]?.toString() ?: "",
                    address = p["address"]?.toString() ?: "",
                    isMain = p["isMain"] as? Boolean ?: false,
                    isActive = p["isActive"] as? Boolean ?: true,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "warehouses") { doc ->
            val p = doc.payload
            dao.upsertWarehouse(
                WarehouseEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    name = p["name"]?.toString() ?: doc.title,
                    location = p["location"]?.toString() ?: "",
                    isDefault = p["isDefault"] as? Boolean ?: false,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "employees") { doc ->
            val p = doc.payload
            dao.upsertEmployee(
                EmployeeEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    name = p["name"]?.toString() ?: doc.title,
                    phone = p["phone"]?.toString() ?: "",
                    roleCode = p["roleCode"]?.toString() ?: RoleType.CASHIER.name,
                    permissionsCsv = p["permissionsCsv"]?.toString() ?: "",
                    pinCode = p["pinCode"]?.toString() ?: "",
                    isActive = p["isActive"] as? Boolean ?: true,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "categories") { doc ->
            val p = doc.payload
            dao.upsertCategory(
                CategoryEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    name = p["name"]?.toString() ?: doc.title,
                    colorHex = p["colorHex"]?.toString() ?: "#0A534C",
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "products") { doc ->
            val p = doc.payload
            dao.upsertProduct(
                ProductEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    warehouseId = p["warehouseId"]?.toString() ?: "",
                    categoryId = p["categoryId"]?.toString() ?: "",
                    categoryName = p["categoryName"]?.toString() ?: "",
                    supplierId = p["supplierId"]?.toString() ?: "",
                    name = p["name"]?.toString() ?: doc.title,
                    description = p["description"]?.toString() ?: "",
                    sku = p["sku"]?.toString() ?: doc.entityId,
                    barcode = p["barcode"]?.toString() ?: doc.entityId,
                    brand = p["brand"]?.toString() ?: "",
                    unit = p["unit"]?.toString() ?: "قطعة",
                    purchasePrice = (p["purchasePrice"] as? Number)?.toDouble() ?: 0.0,
                    sellingPrice = (p["sellingPrice"] as? Number)?.toDouble() ?: doc.amount,
                    wholesalePrice = (p["wholesalePrice"] as? Number)?.toDouble() ?: doc.amount,
                    stockQty = (p["stockQty"] as? Number)?.toDouble() ?: doc.quantity,
                    minStock = (p["minStock"] as? Number)?.toDouble() ?: 5.0,
                    hasVariants = p["hasVariants"] as? Boolean ?: false,
                    isDeleted = doc.deleted,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "customers") { doc ->
            val p = doc.payload
            dao.upsertCustomer(
                CustomerEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    name = p["name"]?.toString() ?: doc.title,
                    phone = p["phone"]?.toString() ?: "",
                    address = p["address"]?.toString() ?: "",
                    notes = p["notes"]?.toString() ?: "",
                    totalPurchases = (p["totalPurchases"] as? Number)?.toDouble() ?: 0.0,
                    paidAmount = (p["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                    balanceDue = (p["balanceDue"] as? Number)?.toDouble() ?: 0.0,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "suppliers") { doc ->
            val p = doc.payload
            dao.upsertSupplier(
                SupplierEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    name = p["name"]?.toString() ?: doc.title,
                    phone = p["phone"]?.toString() ?: "",
                    address = p["address"]?.toString() ?: "",
                    notes = p["notes"]?.toString() ?: "",
                    totalPurchases = (p["totalPurchases"] as? Number)?.toDouble() ?: 0.0,
                    paidAmount = (p["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                    balanceDue = (p["balanceDue"] as? Number)?.toDouble() ?: 0.0,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "sales") { doc ->
            val p = doc.payload
            dao.upsertSale(
                SaleEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    warehouseId = p["warehouseId"]?.toString() ?: "",
                    invoiceNumber = p["invoiceNumber"]?.toString() ?: doc.title,
                    customerId = p["customerId"]?.toString() ?: "",
                    customerName = p["customerName"]?.toString() ?: "",
                    employeeId = p["employeeId"]?.toString() ?: "",
                    employeeName = p["employeeName"]?.toString() ?: "",
                    subtotal = (p["subtotal"] as? Number)?.toDouble() ?: doc.amount,
                    discountAmount = (p["discountAmount"] as? Number)?.toDouble() ?: 0.0,
                    taxAmount = (p["taxAmount"] as? Number)?.toDouble() ?: 0.0,
                    totalAmount = (p["totalAmount"] as? Number)?.toDouble() ?: doc.amount,
                    totalCost = (p["totalCost"] as? Number)?.toDouble() ?: 0.0,
                    profitAmount = (p["profitAmount"] as? Number)?.toDouble() ?: 0.0,
                    paidAmount = (p["paidAmount"] as? Number)?.toDouble() ?: doc.amount,
                    remainingAmount = (p["remainingAmount"] as? Number)?.toDouble() ?: 0.0,
                    paymentMethod = p["paymentMethod"]?.toString() ?: PaymentMethod.CASH.name,
                    status = doc.status.ifBlank { SaleStatus.COMPLETED.name },
                    invoiceType = p["invoiceType"]?.toString() ?: InvoiceType.SIMPLIFIED.name,
                    itemsSummary = p["itemsSummary"]?.toString() ?: "",
                    createdAt = (p["createdAt"] as? Number)?.toLong() ?: doc.updatedAtEpoch,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "product_variants") { doc ->
            val p = doc.payload
            dao.upsertVariant(
                ProductVariantEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    productId = p["productId"]?.toString() ?: "",
                    size = p["size"]?.toString() ?: "",
                    color = p["color"]?.toString() ?: "",
                    model = p["model"]?.toString() ?: "",
                    sku = p["sku"]?.toString() ?: doc.entityId,
                    barcode = p["barcode"]?.toString() ?: doc.entityId,
                    purchasePrice = (p["purchasePrice"] as? Number)?.toDouble() ?: 0.0,
                    sellingPrice = (p["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
                    stockQty = (p["stockQty"] as? Number)?.toDouble() ?: doc.quantity,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "purchases") { doc ->
            val p = doc.payload
            dao.upsertPurchase(
                PurchaseEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    warehouseId = p["warehouseId"]?.toString() ?: "",
                    invoiceNumber = p["invoiceNumber"]?.toString() ?: doc.title,
                    supplierId = p["supplierId"]?.toString() ?: "",
                    supplierName = p["supplierName"]?.toString() ?: "",
                    employeeName = p["employeeName"]?.toString() ?: "",
                    totalAmount = (p["totalAmount"] as? Number)?.toDouble() ?: doc.amount,
                    paidAmount = (p["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                    remainingAmount = (p["remainingAmount"] as? Number)?.toDouble() ?: 0.0,
                    isReturn = p["isReturn"] as? Boolean ?: false,
                    notes = p["notes"]?.toString() ?: "",
                    itemsSummary = p["itemsSummary"]?.toString() ?: "",
                    createdAt = (p["createdAt"] as? Number)?.toLong() ?: doc.updatedAtEpoch,
                    updatedAt = doc.updatedAtEpoch
                )
            )
        }
        pullSyncCollection(userId, "expenses") { doc ->
            val p = doc.payload
            dao.upsertExpense(
                ExpenseEntity(
                    id = doc.entityId,
                    businessId = doc.businessId,
                    branchId = doc.branchId,
                    category = p["category"]?.toString() ?: ExpenseCategory.OTHER.name,
                    title = p["title"]?.toString() ?: doc.title,
                    amount = (p["amount"] as? Number)?.toDouble() ?: doc.amount,
                    paymentMethod = p["paymentMethod"]?.toString() ?: PaymentMethod.CASH.name,
                    employeeName = p["employeeName"]?.toString() ?: "",
                    notes = p["notes"]?.toString() ?: "",
                    createdAt = (p["createdAt"] as? Number)?.toLong() ?: doc.updatedAtEpoch
                )
            )
        }

        _syncState.value = SyncBannerState.Synced(System.currentTimeMillis())
        return Result.success(firstBusinessId)
    }

    private suspend fun pullSyncCollection(
        userId: String,
        collectionName: String,
        onItem: suspend (com.example.data.cloud.CloudSyncDocDto) -> Unit
    ) {
        val docs = cloud.fetchSyncCollection(userId, collectionName).getOrNull() ?: return
        db.withTransaction {
            for (doc in docs) {
                onItem(doc)
            }
        }
    }

    companion object {
        fun newId(prefix: String): String =
            "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        fun outboxRecord(
            businessId: String,
            collectionName: String,
            entityType: String,
            entityId: String,
            fields: Map<String, Any?>
        ): SyncOutboxEntity {
            val json = JSONObject()
            fields.forEach { (k, v) ->
                if (v != null) json.put(k, v)
            }
            return SyncOutboxEntity(
                id = "${collectionName}_$entityId",
                businessId = businessId,
                collectionName = collectionName,
                entityType = entityType,
                entityId = entityId,
                payloadJson = json.toString(),
                updatedAtEpoch = System.currentTimeMillis()
            )
        }
    }
}
