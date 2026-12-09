package com.example.data.local

enum class StoreType(val arLabel: String, val enLabel: String, val defaultCategoriesAr: List<String>) {
    CLOTHING("ملابس وأحذية", "Clothing & Shoes", listOf("رجالي", "حريمي", "أطفال", "أحذية", "إكسسوارات")),
    GROCERY("بقالة وسوبر ماركت", "Grocery & Supermarket", listOf("مواد غذائية", "مشروبات", "ألبان وأجبان", "منظفات", "مخبوزات")),
    ELECTRONICS("إلكترونيات وموبايلات", "Electronics & Mobile", listOf("هواتف", "إكسسوارات موبايل", "شواحن وكابلات", "سماعات", "أجهزة")),
    HOME_GOODS("أدوات منزلية", "Home Appliances", listOf("أدوات مطبخ", "أجهزة كهربائية", "مفروشات", "تنظيم وتخزين")),
    COSMETICS("مستحضرات تجميل", "Cosmetics & Care", listOf("عناية بالبشرة", "عطور", "مكياج", "عناية بالشعر")),
    AUTO_PARTS("قطع غيار", "Auto Parts", listOf("زيوت وفلاتر", "فرامل", "كهرباء سيارات", "إطارات وبطاريات")),
    WHOLESALE("توزيع وتجارة جملة", "Wholesale & Distribution", listOf("كراتين جملة", "عروض تجارية", "توريدات")),
    GENERAL("نشاط تجاري عام", "General Retail", listOf("عام", "عروض مميزة", "أكثر مبيعاً"));

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class RoleType(val arLabel: String, val enLabel: String) {
    OWNER("المالك", "Owner"),
    MANAGER("المدير", "Manager"),
    CASHIER("الكاشير", "Cashier"),
    WAREHOUSE_KEEPER("مسؤول المخزن", "Warehouse Keeper"),
    ACCOUNTANT("المحاسب", "Accountant");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class PermissionKey(val arLabel: String, val enLabel: String) {
    EDIT_PRICES("تعديل الأسعار أثناء البيع", "Edit Prices at POS"),
    APPLY_DISCOUNT("تطبيق الخصومات", "Apply Discounts"),
    DELETE_INVOICE("حذف الفواتير", "Delete Invoices"),
    VIEW_PROFIT("الاطلاع على الأرباح والتكلفة", "View Profits & Cost"),
    MANAGE_INVENTORY("إدارة المنتجات والمخزون", "Manage Inventory"),
    VIEW_REPORTS("عرض التقارير المالية", "View Financial Reports"),
    MANAGE_EMPLOYEES("إدارة الموظفين والصلاحيات", "Manage Staff & Roles"),
    PROCESS_RETURN("تسجيل مرتجع مبيعات", "Process Sale Returns"),
    MANAGE_BRANCHES("إدارة الفروع والمخازن", "Manage Branches & Warehouses"),
    MANAGE_SUPPLIERS("إدارة الموردين والمشتريات", "Manage Suppliers & Purchases"),
    MANAGE_CUSTOMERS("إدارة العملاء والديون", "Manage Customers & Debt"),
    CLOSE_SHIFT("فتح وإغلاق الوردية", "Open & Close Shift");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

object RolePermissionsDefaults {
    fun permissionsFor(role: RoleType): Set<PermissionKey> = when (role) {
        RoleType.OWNER -> PermissionKey.entries.toSet()
        RoleType.MANAGER -> setOf(
            PermissionKey.EDIT_PRICES,
            PermissionKey.APPLY_DISCOUNT,
            PermissionKey.VIEW_PROFIT,
            PermissionKey.MANAGE_INVENTORY,
            PermissionKey.VIEW_REPORTS,
            PermissionKey.PROCESS_RETURN,
            PermissionKey.MANAGE_SUPPLIERS,
            PermissionKey.MANAGE_CUSTOMERS,
            PermissionKey.CLOSE_SHIFT
        )
        RoleType.CASHIER -> setOf(
            PermissionKey.APPLY_DISCOUNT,
            PermissionKey.MANAGE_CUSTOMERS,
            PermissionKey.CLOSE_SHIFT
        )
        RoleType.WAREHOUSE_KEEPER -> setOf(
            PermissionKey.MANAGE_INVENTORY,
            PermissionKey.MANAGE_SUPPLIERS
        )
        RoleType.ACCOUNTANT -> setOf(
            PermissionKey.VIEW_PROFIT,
            PermissionKey.VIEW_REPORTS,
            PermissionKey.MANAGE_CUSTOMERS,
            PermissionKey.MANAGE_SUPPLIERS,
            PermissionKey.CLOSE_SHIFT
        )
    }
}

enum class PaymentMethod(val arLabel: String, val enLabel: String) {
    CASH("نقدي", "Cash"),
    CARD("بطاقة بنكية", "Card"),
    E_WALLET("محفظة إلكترونية", "E-Wallet"),
    CREDIT("دفع آجل", "Credit (Due)"),
    PARTIAL("دفع جزئي", "Partial Payment");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class SaleStatus(val arLabel: String, val enLabel: String) {
    COMPLETED("مكتملة", "Completed"),
    HELD("معلقة", "Held"),
    RETURNED("مرتجع", "Returned"),
    PARTIAL_RETURN("مرتجع جزئي", "Partial Return");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class InvoiceType(val arLabel: String, val enLabel: String) {
    SALE("فاتورة بيع", "Sale Invoice"),
    PURCHASE("فاتورة شراء", "Purchase Bill"),
    RETURN("فاتورة مرتجع", "Return Receipt"),
    SIMPLIFIED("فاتورة مبسطة", "Simplified Receipt"),
    DETAILED("فاتورة ضريبية تفصيلية", "Detailed Invoice");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class StockMovementType(val arLabel: String, val enLabel: String) {
    SALE_OUT("صرف مبيعات", "Sale Out"),
    PURCHASE_IN("توريد مشتريات", "Purchase In"),
    RETURN_IN("مرتجع مبيعات", "Sale Return In"),
    PURCHASE_RETURN_OUT("مرتجع مشتريات", "Purchase Return Out"),
    ADJUSTMENT("تسوية مخزنية", "Adjustment"),
    DAMAGED("تالف", "Damaged"),
    LOST("مفقود", "Lost"),
    TRANSFER_OUT("نقل صادر", "Transfer Out"),
    TRANSFER_IN("نقل وارد", "Transfer In"),
    STOCKTAKE("جرد فعلي", "Stocktake");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class ExpenseCategory(val arLabel: String, val enLabel: String) {
    RENT("إيجار", "Rent"),
    UTILITIES("كهرباء ومياه وإنترنت", "Utilities"),
    SALARIES("رواتب ومكافآت", "Salaries"),
    TRANSPORT("نقل وشحن", "Transport"),
    MAINTENANCE("صيانة", "Maintenance"),
    SUPPLIES("مستلزمات تشغيل", "Supplies"),
    OTHER("مصروفات أخرى", "Other");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class PlanTier(
    val arLabel: String,
    val enLabel: String,
    val priceEgp: Double,
    val maxBranches: Int,
    val maxEmployees: Int
) {
    TRIAL("تجربة مجانية (14 يوم)", "14-Day Free Trial", 0.0, 2, 5),
    FREE("الباقة المجانية", "Free Starter", 0.0, 1, 2),
    MONTHLY("الباقة الشهرية الاحترافية", "Monthly Pro", 299.0, 5, 20),
    YEARLY("الباقة السنوية للمؤسسات", "Yearly Enterprise", 2890.0, 25, 100);

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class SubscriptionStatus(val arLabel: String, val enLabel: String) {
    TRIALING("فترة تجريبية", "Trialing"),
    ACTIVE("نشط", "Active"),
    EXPIRED("منتهي", "Expired"),
    SUSPENDED("موقوف", "Suspended");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class NotificationType(val arLabel: String, val enLabel: String) {
    LOW_STOCK("مخزون منخفض", "Low Stock"),
    OUT_OF_STOCK("نفاد منتج", "Out of Stock"),
    SALE_RECORDED("عملية بيع", "Sale Recorded"),
    PURCHASE_RECORDED("فاتورة شراء", "Purchase Recorded"),
    INVOICE_DUE("فاتورة مستحقة", "Invoice Due"),
    RETURN_RECORDED("عملية مرتجع", "Return Recorded"),
    BRANCH_ACTIVITY("نشاط فرع", "Branch Activity");

    fun label(isArabic: Boolean): String = if (isArabic) arLabel else enLabel
}

enum class DashboardPeriod(val daysCount: Int) {
    DAILY(1),
    WEEKLY(7),
    MONTHLY(30),
    YEARLY(365)
}
