package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        BusinessEntity::class,
        BranchEntity::class,
        WarehouseEntity::class,
        RoleEntity::class,
        PermissionEntity::class,
        EmployeeEntity::class,
        CategoryEntity::class,
        ProductEntity::class,
        ProductVariantEntity::class,
        CustomerEntity::class,
        SupplierEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PurchaseEntity::class,
        PurchaseItemEntity::class,
        InvoiceEntity::class,
        PaymentEntity::class,
        ExpenseEntity::class,
        StockMovementEntity::class,
        CashRegisterEntity::class,
        NotificationEntity::class,
        AuditLogEntity::class,
        SyncOutboxEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SmartPosDatabase : RoomDatabase() {
    abstract fun posDao(): PosDao

    companion object {
        @Volatile
        private var INSTANCE: SmartPosDatabase? = null

        fun getInstance(context: Context): SmartPosDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmartPosDatabase::class.java,
                    "smart_pos_database.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
