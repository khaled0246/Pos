package com.example

import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
import com.example.data.repository.PosRepository
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `rbac permission defaults enforce role boundaries`() {
        val owner = EmployeeEntity(
            id = "e1",
            businessId = "b1",
            branchId = "br1",
            name = "Owner",
            roleCode = RoleType.OWNER.name
        )
        PermissionKey.entries.forEach { key ->
            assertTrue("Owner must have $key", owner.hasPermission(key))
        }

        val cashier = EmployeeEntity(
            id = "e2",
            businessId = "b1",
            branchId = "br1",
            name = "Cashier",
            roleCode = RoleType.CASHIER.name,
            permissionsCsv = RolePermissionsDefaults.permissionsFor(RoleType.CASHIER).joinToString(",") { it.name }
        )
        assertTrue(cashier.hasPermission(PermissionKey.APPLY_DISCOUNT))
        assertTrue(cashier.hasPermission(PermissionKey.CLOSE_SHIFT))
        assertFalse(cashier.hasPermission(PermissionKey.DELETE_INVOICE))
        assertFalse(cashier.hasPermission(PermissionKey.VIEW_PROFIT))
        assertFalse(cashier.hasPermission(PermissionKey.EDIT_PRICES))

        val manager = EmployeeEntity(
            id = "e3",
            businessId = "b1",
            branchId = "br1",
            name = "Manager",
            roleCode = RoleType.MANAGER.name,
            permissionsCsv = RolePermissionsDefaults.permissionsFor(RoleType.MANAGER).joinToString(",") { it.name }
        )
        assertTrue(manager.hasPermission(PermissionKey.EDIT_PRICES))
        assertTrue(manager.hasPermission(PermissionKey.PROCESS_RETURN))
        assertFalse(manager.hasPermission(PermissionKey.DELETE_INVOICE))
        assertFalse(manager.hasPermission(PermissionKey.MANAGE_EMPLOYEES))

        val warehouse = EmployeeEntity(
            id = "e4",
            businessId = "b1",
            branchId = "br1",
            name = "Keeper",
            roleCode = RoleType.WAREHOUSE_KEEPER.name,
            permissionsCsv = RolePermissionsDefaults.permissionsFor(RoleType.WAREHOUSE_KEEPER).joinToString(",") { it.name }
        )
        assertTrue(warehouse.hasPermission(PermissionKey.MANAGE_INVENTORY))
        assertTrue(warehouse.hasPermission(PermissionKey.MANAGE_SUPPLIERS))
        assertFalse(warehouse.hasPermission(PermissionKey.VIEW_PROFIT))
        assertFalse(warehouse.hasPermission(PermissionKey.CLOSE_SHIFT))

        val accountant = EmployeeEntity(
            id = "e5",
            businessId = "b1",
            branchId = "br1",
            name = "Accountant",
            roleCode = RoleType.ACCOUNTANT.name,
            permissionsCsv = RolePermissionsDefaults.permissionsFor(RoleType.ACCOUNTANT).joinToString(",") { it.name }
        )
        assertTrue(accountant.hasPermission(PermissionKey.VIEW_REPORTS))
        assertTrue(accountant.hasPermission(PermissionKey.VIEW_PROFIT))
        assertFalse(accountant.hasPermission(PermissionKey.MANAGE_INVENTORY))
    }

    @Test
    fun `egyptian currency and quantity formatting match market conventions`() {
        assertEquals("1,250 ج.م", formatEgp(1250.0, isArabic = true))
        assertEquals("1,250.50 EGP", formatEgp(1250.5, isArabic = false))
        assertEquals("5", formatQty(5.0))
        assertEquals("0", formatQty(0.0))
        assertEquals("2.75", formatQty(2.75))
        assertEquals("1.5", formatQty(1.50))
        assertEquals("0.25", formatQty(0.25))
    }

    @Test
    fun `ean13 barcode generator produces valid Egyptian 622 barcodes with GS1 check digit`() {
        repeat(25) {
            val code = PosRepository.generateEan13()
            assertEquals("EAN-13 must have 13 digits: $code", 13, code.length)
            assertTrue("Egyptian GS1 prefix must be 622: $code", code.startsWith("622"))
            assertTrue("All characters must be digits: $code", code.all { it.isDigit() })

            val bodySum = (0 until 12).sumOf { idx ->
                val d = code[idx] - '0'
                if (idx % 2 == 0) d else d * 3
            }
            val expectedCheck = (10 - (bodySum % 10)) % 10
            assertEquals("Invalid GS1 check digit for $code", expectedCheck, code[12] - '0')
        }
    }

    @Test
    fun `variant display label formats size color and model`() {
        val v = ProductVariantEntity(
            id = "v1",
            businessId = "b1",
            productId = "p1",
            size = "XL",
            color = "كحلي",
            model = "2026",
            sku = "SKU-1",
            barcode = "6220001112223",
            purchasePrice = 100.0,
            sellingPrice = 180.0
        )
        assertEquals("XL • كحلي • 2026", v.displayLabel)
    }

    @Test
    fun `subscription tiers have valid quotas and pricing`() {
        assertEquals(2, PlanTier.TRIAL.maxBranches)
        assertEquals(5, PlanTier.TRIAL.maxEmployees)
        assertEquals(0.0, PlanTier.FREE.priceEgp, 0.01)
        assertTrue(PlanTier.MONTHLY.priceEgp > 0.0)
        assertTrue(PlanTier.YEARLY.maxBranches > PlanTier.MONTHLY.maxBranches)
    }
}
