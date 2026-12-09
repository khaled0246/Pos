package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// 1. Users
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val email: String,
    val languageCode: String = "ar",
    val planTier: String = PlanTier.TRIAL.name,
    val subscriptionStatus: String = SubscriptionStatus.TRIALING.name,
    val maxBranches: Int = PlanTier.TRIAL.maxBranches,
    val maxEmployees: Int = PlanTier.TRIAL.maxEmployees,
    val trialEndsAt: Long = System.currentTimeMillis() + 14L * 86_400_000L,
    val renewsAt: Long = System.currentTimeMillis() + 14L * 86_400_000L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 2. Businesses
@Entity(tableName = "businesses", indices = [Index("ownerUserId")])
data class BusinessEntity(
    @PrimaryKey val id: String,
    val ownerUserId: String,
    val name: String,
    val storeType: String = StoreType.GENERAL.name,
    val phone: String = "",
    val address: String = "",
    val taxNumber: String = "",
    val logoUri: String = "",
    val currencyCode: String = "EGP",
    val taxEnabled: Boolean = true,
    val taxRatePercent: Double = 14.0,
    val receiptFooter: String = "شكراً لتعاملكم معنا",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 3. Branches
@Entity(tableName = "branches", indices = [Index("businessId")])
data class BranchEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val isMain: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 4. Warehouses
@Entity(tableName = "warehouses", indices = [Index("businessId"), Index("branchId")])
data class WarehouseEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val name: String,
    val location: String = "",
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 5. Roles
@Entity(tableName = "roles", indices = [Index("businessId")])
data class RoleEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val code: String,
    val nameAr: String,
    val nameEn: String
)

// 6. Permissions
@Entity(tableName = "permissions", indices = [Index("businessId"), Index("roleId")])
data class PermissionEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val roleId: String,
    val permissionKey: String,
    val granted: Boolean = true
)

// 7. Employees
@Entity(tableName = "employees", indices = [Index("businessId"), Index("branchId")])
data class EmployeeEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val name: String,
    val phone: String = "",
    val roleCode: String = RoleType.CASHIER.name,
    val permissionsCsv: String = "",
    val pinCode: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun hasPermission(key: PermissionKey): Boolean {
        if (roleCode == RoleType.OWNER.name) return true
        return permissionsCsv.split(",").any { it.trim() == key.name }
    }
}

// 8. Categories
@Entity(tableName = "categories", indices = [Index("businessId")])
data class CategoryEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val colorHex: String = "#0A534C",
    val updatedAt: Long = System.currentTimeMillis()
)

// 9. Products
@Entity(
    tableName = "products",
    indices = [Index("businessId"), Index("barcode"), Index("sku")]
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val warehouseId: String,
    val categoryId: String = "",
    val categoryName: String = "",
    val supplierId: String = "",
    val name: String,
    val description: String = "",
    val imageUri: String = "",
    val sku: String,
    val barcode: String,
    val brand: String = "",
    val unit: String = "قطعة",
    val purchasePrice: Double,
    val sellingPrice: Double,
    val wholesalePrice: Double = sellingPrice,
    val stockQty: Double = 0.0,
    val minStock: Double = 5.0,
    val hasVariants: Boolean = false,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 10. ProductVariants
@Entity(
    tableName = "product_variants",
    indices = [Index("businessId"), Index("productId"), Index("barcode")]
)
data class ProductVariantEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val productId: String,
    val size: String = "",
    val color: String = "",
    val model: String = "",
    val sku: String,
    val barcode: String,
    val purchasePrice: Double,
    val sellingPrice: Double,
    val stockQty: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayLabel: String
        get() = listOf(size, color, model).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { sku }
}

// 11. Customers
@Entity(tableName = "customers", indices = [Index("businessId")])
data class CustomerEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val totalPurchases: Double = 0.0,
    val paidAmount: Double = 0.0,
    val balanceDue: Double = 0.0,
    val lastVisitAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 12. Suppliers
@Entity(tableName = "suppliers", indices = [Index("businessId")])
data class SupplierEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val totalPurchases: Double = 0.0,
    val paidAmount: Double = 0.0,
    val balanceDue: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 13. Sales
@Entity(tableName = "sales", indices = [Index("businessId"), Index("branchId"), Index("customerId")])
data class SaleEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val warehouseId: String,
    val invoiceNumber: String,
    val customerId: String = "",
    val customerName: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val subtotal: Double,
    val discountAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val totalAmount: Double,
    val totalCost: Double = 0.0,
    val profitAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val status: String = SaleStatus.COMPLETED.name,
    val invoiceType: String = InvoiceType.SIMPLIFIED.name,
    val dueDateMillis: Long? = null,
    val notes: String = "",
    val itemsSummary: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 14. SaleItems
@Entity(tableName = "sale_items", indices = [Index("saleId"), Index("productId")])
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val saleId: String,
    val productId: String,
    val variantId: String = "",
    val productName: String,
    val variantLabel: String = "",
    val sku: String = "",
    val quantity: Double,
    val unitPrice: Double,
    val unitCost: Double,
    val lineTotal: Double,
    val lineCost: Double
)

// 15. Purchases
@Entity(tableName = "purchases", indices = [Index("businessId"), Index("supplierId")])
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val warehouseId: String,
    val invoiceNumber: String,
    val supplierId: String,
    val supplierName: String,
    val employeeId: String = "",
    val employeeName: String = "",
    val totalAmount: Double,
    val paidAmount: Double,
    val remainingAmount: Double,
    val isReturn: Boolean = false,
    val notes: String = "",
    val itemsSummary: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// 16. PurchaseItems
@Entity(tableName = "purchase_items", indices = [Index("purchaseId"), Index("productId")])
data class PurchaseItemEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val purchaseId: String,
    val productId: String,
    val variantId: String = "",
    val productName: String,
    val quantity: Double,
    val unitCost: Double,
    val lineTotal: Double
)

// 17. Invoices
@Entity(tableName = "invoices", indices = [Index("businessId"), Index("referenceId")])
data class InvoiceEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val invoiceNumber: String,
    val invoiceType: String,
    val referenceId: String,
    val partyName: String,
    val partyPhone: String = "",
    val totalAmount: Double,
    val paidAmount: Double,
    val remainingAmount: Double,
    val employeeName: String = "",
    val itemsSummary: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// 18. Payments
@Entity(tableName = "payments", indices = [Index("businessId"), Index("partyId")])
data class PaymentEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val partyType: String, // CUSTOMER, SUPPLIER, SALE, PURCHASE
    val partyId: String,
    val partyName: String,
    val referenceId: String = "",
    val amount: Double,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val employeeName: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// 19. Expenses
@Entity(tableName = "expenses", indices = [Index("businessId"), Index("branchId")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val category: String,
    val title: String,
    val amount: Double,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val employeeName: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// 20. StockMovements
@Entity(tableName = "stock_movements", indices = [Index("businessId"), Index("productId")])
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val warehouseId: String,
    val targetWarehouseId: String = "",
    val productId: String,
    val variantId: String = "",
    val productName: String,
    val movementType: String,
    val quantityDelta: Double,
    val previousQty: Double,
    val newQty: Double,
    val referenceId: String = "",
    val employeeName: String = "",
    val reason: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// 21. CashRegisters
@Entity(tableName = "cash_registers", indices = [Index("businessId"), Index("branchId")])
data class CashRegisterEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val openedByEmployee: String,
    val closedByEmployee: String = "",
    val openingCash: Double,
    val cashSalesTotal: Double = 0.0,
    val cardSalesTotal: Double = 0.0,
    val walletSalesTotal: Double = 0.0,
    val cashCollectionsTotal: Double = 0.0,
    val cashExpensesTotal: Double = 0.0,
    val cashRefundsTotal: Double = 0.0,
    val expectedClosingCash: Double = openingCash,
    val actualClosingCash: Double = 0.0,
    val variance: Double = 0.0,
    val isOpen: Boolean = true,
    val openedAt: Long = System.currentTimeMillis(),
    val closedAt: Long? = null
)

// 22. Notifications
@Entity(tableName = "notifications", indices = [Index("businessId")])
data class NotificationEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String = "",
    val type: String,
    val title: String,
    val message: String,
    val referenceId: String = "",
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

// 23. AuditLogs
@Entity(tableName = "audit_logs", indices = [Index("businessId")])
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String = "",
    val employeeId: String = "",
    val employeeName: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val details: String,
    val createdAt: Long = System.currentTimeMillis()
)

// 24. Offline-first Cloud Sync Outbox Queue
@Entity(tableName = "sync_outbox", indices = [Index("businessId"), Index("status")])
data class SyncOutboxEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val collectionName: String,
    val entityType: String,
    val entityId: String,
    val payloadJson: String,
    val status: String = "PENDING", // PENDING, FAILED
    val retryCount: Int = 0,
    val lastError: String = "",
    val updatedAtEpoch: Long = System.currentTimeMillis()
)
