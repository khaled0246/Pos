package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.FirestoreSyncRepository
import com.example.data.cloud.NetworkMonitor
import com.example.data.local.*
import com.example.data.repository.CartLineInput
import com.example.data.repository.PosRepository
import com.example.data.repository.PosSyncCoordinator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: SmartPosDatabase
    private lateinit var repo: PosRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setProjectId("test-project")
                    .setApplicationId("1:123456:android:abcdef")
                    .setApiKey("test-api-key")
                    .build()
            )
        } else {
            FirebaseApp.getInstance()
        }
        db = Room.inMemoryDatabaseBuilder(context, SmartPosDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val cloudRepo = FirestoreSyncRepository(
            db = FirebaseFirestore.getInstance(app, context.getString(R.string.firestore_database_id)),
            auth = FirebaseAuth.getInstance(app)
        )
        val syncCoordinator = PosSyncCoordinator(db, cloudRepo, NetworkMonitor(context))
        repo = PosRepository(db, syncCoordinator)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name matches Smart POS`() {
        assertEquals("Smart POS", context.getString(R.string.app_name))
    }

    @Test
    fun `store setup sale COGS profit return and RBAC flow`() = runBlocking {
        val (bizId, branchId, empId) = repo.createBusinessSetup(
            userId = "user_1",
            ownerName = "خالد جودة",
            ownerEmail = "khaledgodaacc@gmail.com",
            storeName = "متجر النور للملابس",
            storeType = StoreType.CLOTHING,
            branchName = "فرع مدينة نصر",
            phone = "01012345678",
            address = "القاهرة",
            taxNumber = "123-456-789",
            taxEnabled = false,
            taxRatePercent = 14.0
        )

        val biz = repo.observeBusiness(bizId).first()!!
        val branch = repo.observeBranches(bizId).first().first()
        val wh = repo.observeWarehouses(bizId).first().first()
        val ownerEmp = repo.observeEmployees(bizId).first().first { it.id == empId }

        assertTrue(ownerEmp.hasPermission(PermissionKey.DELETE_INVOICE))
        assertTrue(ownerEmp.hasPermission(PermissionKey.VIEW_PROFIT))

        val cashierEmp = EmployeeEntity(
            id = "emp_cashier",
            businessId = bizId,
            branchId = branchId,
            name = "أحمد الكاشير",
            roleCode = RoleType.CASHIER.name,
            permissionsCsv = RolePermissionsDefaults.permissionsFor(RoleType.CASHIER).joinToString(",") { it.name }
        )
        assertFalse(cashierEmp.hasPermission(PermissionKey.DELETE_INVOICE))
        assertFalse(cashierEmp.hasPermission(PermissionKey.VIEW_PROFIT))
        assertTrue(cashierEmp.hasPermission(PermissionKey.APPLY_DISCOUNT))

        // Open register with 1000 EGP
        repo.openOrCloseShift("user_1", bizId, branch.id, ownerEmp.name, 1000.0, isClosing = false)

        // Create product + clothing variant
        val prod = ProductEntity(
            id = "prod_shirt",
            businessId = bizId,
            branchId = branch.id,
            warehouseId = wh.id,
            name = "تيشيرت قطن مصري",
            sku = "SH-01",
            barcode = "6221234567890",
            purchasePrice = 150.0,
            sellingPrice = 250.0,
            stockQty = 10.0,
            minStock = 2.0,
            hasVariants = true
        )
        val variantL = ProductVariantEntity(
            id = "var_l",
            businessId = bizId,
            productId = prod.id,
            size = "L",
            color = "أسود",
            sku = "SH-01-L",
            barcode = "6221234567891",
            purchasePrice = 150.0,
            sellingPrice = 250.0,
            stockQty = 10.0
        )
        repo.saveProduct("user_1", prod, listOf(variantL), ownerEmp.name)

        // Barcode lookup hits exact variant
        val found = repo.findProductByCode(bizId, "6221234567891")
        assertNotNull(found)
        assertEquals("var_l", found!!.second?.id)

        val customer = CustomerEntity(id = "cust_1", businessId = bizId, name = "محمود علي", phone = "01111111111")
        repo.saveCustomer("user_1", customer)

        // Partial sale: qty 2 @ 250 = 500 EGP, COGS = 300 EGP, Profit = 200 EGP, Paid = 300, Remaining = 200
        val sale = repo.commitSale(
            userId = "user_1",
            business = biz,
            branchId = branch.id,
            warehouseId = wh.id,
            employee = ownerEmp,
            customer = customer,
            lines = listOf(CartLineInput(prod, variantL, quantity = 2.0, unitPrice = 250.0)),
            discountAmount = 0.0,
            applyTax = false,
            paymentMethod = PaymentMethod.PARTIAL,
            paidInput = 300.0,
            invoiceType = InvoiceType.SIMPLIFIED,
            notes = "",
            heldSaleId = null,
            isHoldOnly = false
        )

        assertEquals(500.0, sale.totalAmount, 0.01)
        assertEquals(300.0, sale.totalCost, 0.01)
        assertEquals(200.0, sale.profitAmount, 0.01)
        assertEquals(300.0, sale.paidAmount, 0.01)
        assertEquals(200.0, sale.remainingAmount, 0.01)

        // Verify stock reduced to 8 & customer balance due is 200
        assertEquals(8.0, repo.observeProducts(bizId).first().first().stockQty, 0.01)
        assertEquals(8.0, repo.observeVariants(bizId).first().first().stockQty, 0.01)
        assertEquals(200.0, repo.observeCustomers(bizId).first().first().balanceDue, 0.01)
        assertEquals(1300.0, repo.observeCashRegisters(bizId).first().first().expectedClosingCash, 0.01)

        // Return sale -> stock restored to 10, customer debt cleared, cash register adjusted back to 1000
        repo.processSaleReturn("user_1", sale, ownerEmp.name)
        assertEquals(10.0, repo.observeProducts(bizId).first().first().stockQty, 0.01)
        assertEquals(10.0, repo.observeVariants(bizId).first().first().stockQty, 0.01)
        assertEquals(0.0, repo.observeCustomers(bizId).first().first().balanceDue, 0.01)
        assertEquals(1000.0, repo.observeCashRegisters(bizId).first().first().expectedClosingCash, 0.01)
    }
}
