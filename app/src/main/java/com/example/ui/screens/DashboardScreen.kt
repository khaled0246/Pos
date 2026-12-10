package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.i18n.formatQty
import com.example.core.i18n.formatShortDate
import com.example.data.local.*
import com.example.ui.SmartPosUiState
import com.example.ui.components.ChartPoint
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SalesProfitBarChart
import com.example.ui.components.SyncStatusChip
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.SlateTertiary
import com.example.ui.theme.WarningAmber
import java.util.Calendar

@Composable
fun DashboardScreen(
    state: SmartPosUiState,
    onSelectBranch: (String) -> Unit,
    onSyncNow: () -> Unit,
    onOpenNotifications: () -> Unit,
    onNavigateToPos: () -> Unit,
    onNavigateToPurchases: () -> Unit,
    onNavigateToInventory: () -> Unit,
    onNavigateToCustomers: () -> Unit,
    onNavigateToSuppliers: () -> Unit,
    onNavigateToInvoices: () -> Unit
) {
    val strings = LocalStrings.current
    var selectedPeriod by remember { mutableStateOf(DashboardPeriod.DAILY) }
    var filterBranchId by remember { mutableStateOf<String?>(null) } // null = all branches

    val now = System.currentTimeMillis()
    val periodStart = remember(selectedPeriod, now) {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        when (selectedPeriod) {
            DashboardPeriod.DAILY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
            }
            DashboardPeriod.WEEKLY -> now - 7L * 86_400_000L
            DashboardPeriod.MONTHLY -> now - 30L * 86_400_000L
            DashboardPeriod.YEARLY -> now - 365L * 86_400_000L
        }
    }

    val filteredSales = remember(state.sales, periodStart, filterBranchId) {
        state.sales.filter { sale ->
            sale.status == SaleStatus.COMPLETED.name &&
                sale.createdAt >= periodStart &&
                (filterBranchId == null || sale.branchId == filterBranchId)
        }
    }
    val filteredExpenses = remember(state.expenses, periodStart, filterBranchId) {
        state.expenses.filter { exp ->
            exp.createdAt >= periodStart &&
                (filterBranchId == null || exp.branchId == filterBranchId)
        }
    }

    val grossSales = filteredSales.sumOf { it.totalAmount }
    val grossProfitFromSales = filteredSales.sumOf { it.profitAmount }
    val totalExpenses = filteredExpenses.sumOf { it.amount }
    val actualNetProfit = grossProfitFromSales - totalExpenses
    val canViewProfit = state.hasPermission(PermissionKey.VIEW_PROFIT)

    val lowStockProducts = remember(state.products) {
        state.products.filter { it.stockQty <= it.minStock }
    }
    val customerReceivables = remember(state.customers) {
        state.customers.sumOf { it.balanceDue }
    }
    val supplierPayables = remember(state.suppliers) {
        state.suppliers.sumOf { it.balanceDue }
    }

    // Build chart points
    val chartPoints = remember(filteredSales, filteredExpenses, selectedPeriod) {
        buildChartPoints(filteredSales, filteredExpenses, selectedPeriod, strings.isArabic)
    }

    // Top selling products
    val topProducts = remember(filteredSales, state.saleItems) {
        val validSaleIds = filteredSales.map { it.id }.toSet()
        state.saleItems
            .filter { it.saleId in validSaleIds }
            .groupBy { it.productName }
            .map { (name, list) ->
                Triple(name, list.sumOf { it.quantity }, list.sumOf { it.lineTotal })
            }
            .sortedByDescending { it.second }
            .take(5)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.activeBusiness?.name ?: strings.appName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${state.activeBranch?.name ?: ""} • ${state.activeEmployee?.name ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SyncStatusChip(
                        isOnline = state.isOnline,
                        pendingCount = state.pendingSyncCount,
                        syncState = state.syncState,
                        onSyncClick = onSyncNow
                    )
                    BadgedBox(
                        badge = {
                            if (state.unreadNotificationsCount > 0) {
                                Badge { Text(state.unreadNotificationsCount.toString()) }
                            }
                        }
                    ) {
                        FilledTonalIconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.testTag("dashboard_notifications_btn")
                        ) {
                            Icon(Icons.Default.Notifications, contentDescription = strings.notificationsTitle)
                        }
                    }
                }
            }
        }

        // Period + Branch filters
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val periodLabels = listOf(
                        DashboardPeriod.DAILY to strings.periodDaily,
                        DashboardPeriod.WEEKLY to strings.periodWeekly,
                        DashboardPeriod.MONTHLY to strings.periodMonthly,
                        DashboardPeriod.YEARLY to strings.periodYearly
                    )
                    items(periodLabels) { (period, label) ->
                        FilterChip(
                            selected = selectedPeriod == period,
                            onClick = { selectedPeriod = period },
                            label = { Text(label) }
                        )
                    }
                }

                if (state.branches.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = filterBranchId == null,
                                onClick = { filterBranchId = null },
                                label = { Text(strings.allBranches) }
                            )
                        }
                        items(state.branches) { branch ->
                            FilterChip(
                                selected = filterBranchId == branch.id,
                                onClick = {
                                    filterBranchId = branch.id
                                    onSelectBranch(branch.id)
                                },
                                label = { Text(branch.name) }
                            )
                        }
                    }
                }
            }
        }

        // Quick Action Row -> POS Cashier + Purchases
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ElevatedCard(
                    onClick = onNavigateToPos,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_quick_pos_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (strings.isArabic) "كاشير البيع" else "Fast Cashier",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = if (strings.isArabic) "إصدار فاتورة بيع" else "New sale",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                        }
                        Icon(
                            Icons.Default.PointOfSale,
                            contentDescription = strings.navPos,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                ElevatedCard(
                    onClick = onNavigateToPurchases,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_quick_purchases_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (strings.isArabic) "المشتريات" else "Purchases",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (strings.isArabic) "شراء من الموردين" else "Buy stock",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Icon(
                            Icons.Default.AddShoppingCart,
                            contentDescription = strings.purchasesTitle,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // KPI Grid (8 core metrics)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        title = strings.todaySales,
                        value = formatEgp(grossSales, strings.isArabic),
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToInvoices
                    )
                    KpiMetricCard(
                        title = strings.netProfit,
                        value = if (canViewProfit) formatEgp(actualNetProfit, strings.isArabic) else "••••",
                        icon = Icons.Default.Savings,
                        accentColor = ProfitGreen,
                        subtitle = if (canViewProfit) "${strings.cogsLabel}: ${formatEgp(filteredSales.sumOf { it.totalCost }, strings.isArabic)}" else null,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        title = strings.invoicesCount,
                        value = filteredSales.size.toString(),
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        accentColor = SlateTertiary,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToInvoices
                    )
                    KpiMetricCard(
                        title = strings.productsCount,
                        value = state.products.size.toString(),
                        icon = Icons.Default.Inventory2,
                        accentColor = EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToInventory
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        title = strings.lowStockCount,
                        value = lowStockProducts.size.toString(),
                        icon = Icons.Default.WarningAmber,
                        accentColor = if (lowStockProducts.isNotEmpty()) DangerRed else ProfitGreen,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToInventory
                    )
                    KpiMetricCard(
                        title = strings.totalExpenses,
                        value = formatEgp(totalExpenses, strings.isArabic),
                        icon = Icons.Default.MoneyOff,
                        accentColor = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        title = strings.customerReceivables,
                        value = formatEgp(customerReceivables, strings.isArabic),
                        icon = Icons.Default.People,
                        accentColor = AmberSecondary,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToCustomers
                    )
                    KpiMetricCard(
                        title = strings.supplierPayables,
                        value = formatEgp(supplierPayables, strings.isArabic),
                        icon = Icons.Default.LocalShipping,
                        accentColor = DangerRed,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToSuppliers
                    )
                }
            }
        }

        // Sales & Profit Chart
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.salesAndProfitChart,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    SalesProfitBarChart(points = chartPoints)
                }
            }
        }

        // Top Selling Products
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.topSellingProducts,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (topProducts.isEmpty()) {
                        Text(
                            text = strings.noDataYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        topProducts.forEachIndexed { idx, (name, qty, rev) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. $name",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${formatQty(qty)} × • ${formatEgp(rev, strings.isArabic)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (idx < topProducts.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }

        // Recent Transactions
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.recentTransactions,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = onNavigateToInvoices) {
                            Text(strings.invoicesTitle)
                        }
                    }

                    val recentSales = state.sales.take(6)
                    if (recentSales.isEmpty()) {
                        Text(
                            text = strings.noDataYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        recentSales.forEachIndexed { index, sale ->
                            val statusObj = SaleStatus.entries.firstOrNull { it.name == sale.status } ?: SaleStatus.COMPLETED
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${sale.invoiceNumber} • ${sale.customerName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${formatDateTime(sale.createdAt, strings.isArabic)} • ${statusObj.label(strings.isArabic)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = formatEgp(sale.totalAmount, strings.isArabic),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sale.status == SaleStatus.RETURNED.name) DangerRed else ProfitGreen
                                )
                            }
                            if (index < recentSales.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun buildChartPoints(
    sales: List<SaleEntity>,
    expenses: List<ExpenseEntity>,
    period: DashboardPeriod,
    isArabic: Boolean
): List<ChartPoint> {
    if (sales.isEmpty() && expenses.isEmpty()) return emptyList()
    val now = System.currentTimeMillis()
    val buckets = when (period) {
        DashboardPeriod.DAILY -> 4 // 6-hour windows today
        DashboardPeriod.WEEKLY -> 7
        DashboardPeriod.MONTHLY -> 6
        DashboardPeriod.YEARLY -> 6
    }
    val spanMillis = when (period) {
        DashboardPeriod.DAILY -> 24L * 3600_000L
        DashboardPeriod.WEEKLY -> 7L * 86_400_000L
        DashboardPeriod.MONTHLY -> 30L * 86_400_000L
        DashboardPeriod.YEARLY -> 365L * 86_400_000L
    }
    val step = spanMillis / buckets
    val start = now - spanMillis

    return (0 until buckets).map { idx ->
        val bStart = start + idx * step
        val bEnd = bStart + step
        val bSales = sales.filter { it.createdAt in bStart..bEnd }
        val bExp = expenses.filter { it.createdAt in bStart..bEnd }.sumOf { it.amount }
        val rev = bSales.sumOf { it.totalAmount }
        val prof = bSales.sumOf { it.profitAmount } - bExp
        val label = when (period) {
            DashboardPeriod.DAILY -> if (isArabic) "${idx * 6}س" else "${idx * 6}h"
            else -> formatShortDate(bEnd)
        }
        ChartPoint(label = label, sales = rev, profit = prof)
    }
}
