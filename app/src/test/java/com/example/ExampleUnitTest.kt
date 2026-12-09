package com.example

import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.data.local.*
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
    }

    @Test
    fun `egyptian currency and quantity formatting match market conventions`() {
        assertEquals("1,250 ج.م", formatEgp(1250.0, isArabic = true))
        assertEquals("1,250.50 EGP", formatEgp(1250.5, isArabic = false))
        assertEquals("5", formatQty(5.0))
        assertEquals("2.75", formatQty(2.75))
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
