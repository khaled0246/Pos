package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PosDao {

    // Users
    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    fun observeUser(userId: String): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUser(userId: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    // Businesses
    @Query("SELECT * FROM businesses WHERE ownerUserId = :ownerUserId ORDER BY createdAt ASC")
    fun observeBusinesses(ownerUserId: String): Flow<List<BusinessEntity>>

    @Query("SELECT * FROM businesses WHERE id = :businessId LIMIT 1")
    fun observeBusiness(businessId: String): Flow<BusinessEntity?>

    @Query("SELECT * FROM businesses WHERE id = :businessId LIMIT 1")
    suspend fun getBusiness(businessId: String): BusinessEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBusiness(business: BusinessEntity)

    // Branches & Warehouses
    @Query("SELECT * FROM branches WHERE businessId = :businessId ORDER BY isMain DESC, createdAt ASC")
    fun observeBranches(businessId: String): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches WHERE id = :branchId LIMIT 1")
    suspend fun getBranch(branchId: String): BranchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBranch(branch: BranchEntity)

    @Query("SELECT * FROM warehouses WHERE businessId = :businessId ORDER BY isDefault DESC, createdAt ASC")
    fun observeWarehouses(businessId: String): Flow<List<WarehouseEntity>>

    @Query("SELECT * FROM warehouses WHERE id = :warehouseId LIMIT 1")
    suspend fun getWarehouse(warehouseId: String): WarehouseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWarehouse(warehouse: WarehouseEntity)

    // Roles, Permissions & Employees
    @Query("SELECT * FROM roles WHERE businessId = :businessId")
    fun observeRoles(businessId: String): Flow<List<RoleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoles(roles: List<RoleEntity>)

    @Query("SELECT * FROM permissions WHERE businessId = :businessId")
    fun observePermissions(businessId: String): Flow<List<PermissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPermissions(permissions: List<PermissionEntity>)

    @Query("SELECT * FROM employees WHERE businessId = :businessId ORDER BY createdAt ASC")
    fun observeEmployees(businessId: String): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE id = :employeeId LIMIT 1")
    suspend fun getEmployee(employeeId: String): EmployeeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployee(employee: EmployeeEntity)

    // Categories
    @Query("SELECT * FROM categories WHERE businessId = :businessId ORDER BY name ASC")
    fun observeCategories(businessId: String): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    // Products & Variants
    @Query("SELECT * FROM products WHERE businessId = :businessId AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeProducts(businessId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :productId LIMIT 1")
    suspend fun getProduct(productId: String): ProductEntity?

    @Query("SELECT * FROM products WHERE businessId = :businessId AND isDeleted = 0 AND (barcode = :code OR sku = :code) LIMIT 1")
    suspend fun findProductByCode(businessId: String, code: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity)

    @Query("SELECT * FROM product_variants WHERE businessId = :businessId ORDER BY sku ASC")
    fun observeVariants(businessId: String): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants WHERE productId = :productId")
    suspend fun getVariantsForProduct(productId: String): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE id = :variantId LIMIT 1")
    suspend fun getVariant(variantId: String): ProductVariantEntity?

    @Query("SELECT * FROM product_variants WHERE businessId = :businessId AND (barcode = :code OR sku = :code) LIMIT 1")
    suspend fun findVariantByCode(businessId: String, code: String): ProductVariantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariant(variant: ProductVariantEntity)

    @Query("DELETE FROM product_variants WHERE id = :variantId")
    suspend fun deleteVariant(variantId: String)

    // Customers & Suppliers
    @Query("SELECT * FROM customers WHERE businessId = :businessId ORDER BY updatedAt DESC")
    fun observeCustomers(businessId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun getCustomer(customerId: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity)

    @Query("SELECT * FROM suppliers WHERE businessId = :businessId ORDER BY updatedAt DESC")
    fun observeSuppliers(businessId: String): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE id = :supplierId LIMIT 1")
    suspend fun getSupplier(supplierId: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupplier(supplier: SupplierEntity)

    // Sales & SaleItems
    @Query("SELECT * FROM sales WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeSales(businessId: String): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    suspend fun getSale(saleId: String): SaleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSale(sale: SaleEntity)

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getSaleItems(saleId: String): List<SaleItemEntity>

    @Query("SELECT * FROM sale_items WHERE businessId = :businessId")
    fun observeAllSaleItems(businessId: String): Flow<List<SaleItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSaleItems(items: List<SaleItemEntity>)

    @Query("DELETE FROM sale_items WHERE saleId = :saleId")
    suspend fun deleteSaleItemsForSale(saleId: String)

    @Query("DELETE FROM sales WHERE id = :saleId")
    suspend fun deleteSaleById(saleId: String)

    // Purchases & PurchaseItems
    @Query("SELECT * FROM purchases WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observePurchases(businessId: String): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchases WHERE id = :purchaseId LIMIT 1")
    suspend fun getPurchase(purchaseId: String): PurchaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchase(purchase: PurchaseEntity)

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getPurchaseItems(purchaseId: String): List<PurchaseItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchaseItems(items: List<PurchaseItemEntity>)

    // Invoices & Payments
    @Query("SELECT * FROM invoices WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeInvoices(businessId: String): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices WHERE referenceId = :referenceId LIMIT 1")
    suspend fun getInvoiceByReference(referenceId: String): InvoiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoice(invoice: InvoiceEntity)

    @Query("DELETE FROM invoices WHERE id = :invoiceId")
    suspend fun deleteInvoiceById(invoiceId: String)

    @Query("SELECT * FROM payments WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observePayments(businessId: String): Flow<List<PaymentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayment(payment: PaymentEntity)

    // Expenses
    @Query("SELECT * FROM expenses WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeExpenses(businessId: String): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpenseById(expenseId: String)

    // Stock Movements
    @Query("SELECT * FROM stock_movements WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeStockMovements(businessId: String): Flow<List<StockMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStockMovement(movement: StockMovementEntity)

    // Cash Registers
    @Query("SELECT * FROM cash_registers WHERE businessId = :businessId ORDER BY openedAt DESC")
    fun observeCashRegisters(businessId: String): Flow<List<CashRegisterEntity>>

    @Query("SELECT * FROM cash_registers WHERE businessId = :businessId AND branchId = :branchId AND isOpen = 1 ORDER BY openedAt DESC LIMIT 1")
    suspend fun getOpenCashRegister(businessId: String, branchId: String): CashRegisterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCashRegister(register: CashRegisterEntity)

    // Notifications & Audit Logs
    @Query("SELECT * FROM notifications WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeNotifications(businessId: String): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotification(notification: NotificationEntity)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :notificationId")
    suspend fun markNotificationRead(notificationId: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE businessId = :businessId")
    suspend fun markAllNotificationsRead(businessId: String)

    @Query("SELECT * FROM audit_logs WHERE businessId = :businessId ORDER BY createdAt DESC")
    fun observeAuditLogs(businessId: String): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLog(log: AuditLogEntity)

    // Sync Outbox
    @Query("SELECT * FROM sync_outbox WHERE businessId = :businessId ORDER BY updatedAtEpoch ASC")
    fun observeOutbox(businessId: String): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox ORDER BY updatedAtEpoch ASC")
    suspend fun getPendingOutbox(): List<SyncOutboxEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(item: SyncOutboxEntity)

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun deleteOutboxItem(id: String)

    @Update
    suspend fun updateOutboxItem(item: SyncOutboxEntity)
}
