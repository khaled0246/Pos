package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.data.local.*
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.PermissionRestrictedNotice
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.SlateTertiary
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0=P&L, 1=Cash Register, 2=Expenses & Treasury
    var showAddExpense by remember { mutableStateOf(false) }
    var shiftDialogMode by remember { mutableStateOf<Boolean?>(null) } // false=open, true=close

    val canViewReports = state.hasPermission(PermissionKey.VIEW_REPORTS)
    val canViewProfit = state.hasPermission(PermissionKey.VIEW_PROFIT)
    val canCloseShift = state.hasPermission(PermissionKey.CLOSE_SHIFT)

    val completedSales = remember(state.sales) {
        state.sales.filter { it.status == SaleStatus.COMPLETED.name }
    }
    val returnedSales = remember(state.sales) {
        state.sales.filter { it.status == SaleStatus.RETURNED.name }
    }

    val grossRevenue = completedSales.sumOf { it.totalAmount }
    val totalTaxCollected = completedSales.sumOf { it.taxAmount }
    val totalDiscounts = completedSales.sumOf { it.discountAmount }
    val totalCogs = completedSales.sumOf { it.totalCost }
    val grossTradingProfit = completedSales.sumOf { it.profitAmount }
    val totalExpenses = state.expenses.sumOf { it.amount }
    val actualNetProfit = grossTradingProfit - totalExpenses

    // Expected potential profit of inventory currently in warehouses
    val stockCostValue = remember(state.products) {
        state.products.sumOf { (it.stockQty.coerceAtLeast(0.0)) * it.purchasePrice }
    }
    val stockRetailValue = remember(state.products) {
        state.products.sumOf { (it.stockQty.coerceAtLeast(0.0)) * it.sellingPrice }
    }
    val expectedStockProfit = stockRetailValue - stockCostValue

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 2) {
                ExtendedFloatingActionButton(
                    onClick = { showAddExpense = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(strings.addExpense) },
                    modifier = Modifier.testTag("finance_add_expense_fab")
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(strings.accountingTitle, maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(strings.cashDrawerTitle, maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(strings.totalExpenses, maxLines = 1) }
                )
            }

            when (selectedTab) {
                0 -> {
                    if (!canViewReports) {
                        PermissionRestrictedNotice(strings.permissionDeniedMsg)
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    KpiMetricCard(
                                        title = strings.revenueLabel,
                                        value = formatEgp(grossRevenue, strings.isArabic),
                                        icon = Icons.Default.Payments,
                                        accentColor = EmeraldPrimary,
                                        subtitle = "${completedSales.size} ${strings.invoicesCount}",
                                        modifier = Modifier.weight(1f)
                                    )
                                    KpiMetricCard(
                                        title = strings.actualProfitLabel,
                                        value = if (canViewProfit) formatEgp(actualNetProfit, strings.isArabic) else "••••",
                                        icon = Icons.Default.Savings,
                                        accentColor = if (actualNetProfit >= 0) ProfitGreen else DangerRed,
                                        subtitle = if (canViewProfit) "${strings.totalExpenses}: ${formatEgp(totalExpenses, strings.isArabic)}" else null,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            item {
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (strings.isArabic) "ملخص قائمة الدخل (الأرباح الفعلية مقابل التكلفة)" else "Income Statement Breakdown",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        HorizontalDivider()
                                        FinanceRow(strings.revenueLabel, formatEgp(grossRevenue, strings.isArabic), EmeraldPrimary)
                                        FinanceRow(
                                            if (strings.isArabic) "إجمالي الخصومات الممنوحة" else "Discounts Given",
                                            formatEgp(totalDiscounts, strings.isArabic),
                                            WarningAmber
                                        )
                                        FinanceRow(
                                            if (strings.isArabic) "الضرائب المحصلة" else "VAT Collected",
                                            formatEgp(totalTaxCollected, strings.isArabic),
                                            SlateTertiary
                                        )
                                        FinanceRow(
                                            strings.cogsLabel,
                                            if (canViewProfit) formatEgp(totalCogs, strings.isArabic) else "••••",
                                            AmberSecondary
                                        )
                                        FinanceRow(
                                            if (strings.isArabic) "مجمل ربح المبيعات" else "Gross Trading Profit",
                                            if (canViewProfit) formatEgp(grossTradingProfit, strings.isArabic) else "••••",
                                            ProfitGreen
                                        )
                                        FinanceRow(strings.totalExpenses, "- ${formatEgp(totalExpenses, strings.isArabic)}", DangerRed)
                                        HorizontalDivider()
                                        FinanceRow(
                                            strings.actualProfitLabel,
                                            if (canViewProfit) formatEgp(actualNetProfit, strings.isArabic) else "••••",
                                            if (actualNetProfit >= 0) ProfitGreen else DangerRed,
                                            bold = true
                                        )
                                    }
                                }
                            }

                            item {
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = strings.expectedProfitLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (!canViewProfit) {
                                            Text(strings.permissionDeniedMsg, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            FinanceRow(
                                                if (strings.isArabic) "قيمة المخزون بسعر التكلفة" else "Stock Cost Valuation",
                                                formatEgp(stockCostValue, strings.isArabic),
                                                SlateTertiary
                                            )
                                            FinanceRow(
                                                if (strings.isArabic) "القيمة البيعية المتوقعة للمخزون" else "Expected Retail Valuation",
                                                formatEgp(stockRetailValue, strings.isArabic),
                                                EmeraldPrimary
                                            )
                                            FinanceRow(
                                                if (strings.isArabic) "صافي الربح المتوقع عند بيع المخزون" else "Projected Stock Margin",
                                                formatEgp(expectedStockProfit, strings.isArabic),
                                                ProfitGreen,
                                                bold = true
                                            )
                                        }
                                        HorizontalDivider()
                                        FinanceRow(
                                            if (strings.isArabic) "إجمالي المرتجعات (${returnedSales.size})" else "Sales Returns (${returnedSales.size})",
                                            formatEgp(returnedSales.sumOf { it.totalAmount }, strings.isArabic),
                                            DangerRed
                                        )
                                        FinanceRow(
                                            strings.customerReceivables,
                                            formatEgp(state.customers.sumOf { it.balanceDue }, strings.isArabic),
                                            AmberSecondary
                                        )
                                        FinanceRow(
                                            strings.supplierPayables,
                                            formatEgp(state.suppliers.sumOf { it.balanceDue }, strings.isArabic),
                                            DangerRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val activeShift = state.activeOpenRegister
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        item {
                            ElevatedCard(
                                colors = CardDefaults.elevatedCardColors(
                                    containerColor = if (activeShift != null)
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else
                                        MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = if (activeShift != null)
                                                    (if (strings.isArabic) "الوردية الحالية مفتوحة" else "Active Shift Open")
                                                else
                                                    (if (strings.isArabic) "لا توجد وردية مفتوحة" else "No Active Open Shift"),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (activeShift != null) {
                                                Text(
                                                    text = "${activeShift.openedByEmployee} • ${formatDateTime(activeShift.openedAt, strings.isArabic)}",
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                        if (canCloseShift) {
                                            Button(
                                                onClick = { shiftDialogMode = activeShift != null },
                                                modifier = Modifier.testTag("shift_action_btn")
                                            ) {
                                                Text(if (activeShift != null) strings.closeShift else strings.openShift)
                                            }
                                        }
                                    }

                                    if (activeShift != null) {
                                        HorizontalDivider()
                                        FinanceRow(if (strings.isArabic) "الرصيد الافتتاحي" else "Opening Cash", formatEgp(activeShift.openingCash, strings.isArabic), SlateTertiary)
                                        FinanceRow(if (strings.isArabic) "مبيعات نقدية" else "Cash Sales", formatEgp(activeShift.cashSalesTotal, strings.isArabic), ProfitGreen)
                                        FinanceRow(if (strings.isArabic) "مبيعات بطاقة" else "Card Sales", formatEgp(activeShift.cardSalesTotal, strings.isArabic), SlateTertiary)
                                        FinanceRow(if (strings.isArabic) "محفظة إلكترونية" else "E-Wallet Sales", formatEgp(activeShift.walletSalesTotal, strings.isArabic), EmeraldPrimary)
                                        FinanceRow(if (strings.isArabic) "تحصيلات ومستردات نقدية" else "Cash Collections & Refunds", formatEgp(activeShift.cashCollectionsTotal, strings.isArabic), ProfitGreen)
                                        FinanceRow(if (strings.isArabic) "مصروفات ومشتريات نقدية" else "Cash Expenses & Purchases", "- ${formatEgp(activeShift.cashExpensesTotal, strings.isArabic)}", DangerRed)
                                        FinanceRow(if (strings.isArabic) "مرتجعات مبيعات نقدية" else "Sales Cash Refunds", "- ${formatEgp(activeShift.cashRefundsTotal, strings.isArabic)}", DangerRed)
                                        HorizontalDivider()
                                        FinanceRow(
                                            if (strings.isArabic) "النقدية المتوقعة بالدرج" else "Expected Drawer Cash",
                                            formatEgp(activeShift.expectedClosingCash, strings.isArabic),
                                            EmeraldPrimary,
                                            bold = true
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = if (strings.isArabic) "سجل الورديات السابقة" else "Shift History",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val closedShifts = state.cashRegisters.filter { !it.isOpen }
                        if (closedShifts.isEmpty()) {
                            item {
                                EmptyStoreState(
                                    title = strings.noDataYet,
                                    subtitle = if (strings.isArabic) "ستظهر الورديات المغلقة هنا مع حساب العجز والزيادة" else "Closed shifts and variance logs appear here"
                                )
                            }
                        } else {
                            items(closedShifts, key = { it.id }) { shift ->
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${shift.openedByEmployee} → ${shift.closedByEmployee}",
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = if (shift.variance == 0.0)
                                                    (if (strings.isArabic) "مطابق" else "Balanced")
                                                else if (shift.variance > 0)
                                                    "+${formatEgp(shift.variance, strings.isArabic)}"
                                                else
                                                    formatEgp(shift.variance, strings.isArabic),
                                                color = if (shift.variance < 0) DangerRed else ProfitGreen,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = "${if (strings.isArabic) "المتوقع" else "Expected"}: ${formatEgp(shift.expectedClosingCash, strings.isArabic)} • ${if (strings.isArabic) "الفعلي" else "Counted"}: ${formatEgp(shift.actualClosingCash, strings.isArabic)}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        shift.closedAt?.let {
                                            Text(
                                                text = formatDateTime(it, strings.isArabic),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        item {
                            Text(
                                text = "${strings.totalExpenses} (${formatEgp(totalExpenses, strings.isArabic)})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (state.expenses.isEmpty()) {
                            item {
                                EmptyStoreState(
                                    title = strings.noDataYet,
                                    subtitle = strings.addExpense,
                                    actionLabel = strings.addExpense,
                                    onAction = { showAddExpense = true }
                                )
                            }
                        } else {
                            items(state.expenses, key = { it.id }) { exp ->
                                val cat = ExpenseCategory.entries.firstOrNull { it.name == exp.category } ?: ExpenseCategory.OTHER
                                val method = PaymentMethod.entries.firstOrNull { it.name == exp.paymentMethod } ?: PaymentMethod.CASH
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${exp.title} • ${cat.label(strings.isArabic)}", fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${method.label(strings.isArabic)} • ${formatDateTime(exp.createdAt, strings.isArabic)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "- ${formatEgp(exp.amount, strings.isArabic)}",
                                            color = DangerRed,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (state.payments.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (strings.isArabic) "حركة النقدية والمدفوعات (${state.payments.size})" else "Treasury Payments Ledger",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(state.payments.take(25), key = { it.id }) { pay ->
                                val method = PaymentMethod.entries.firstOrNull { it.name == pay.paymentMethod } ?: PaymentMethod.CASH
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${pay.partyName} (${pay.partyType})", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = "${method.label(strings.isArabic)} • ${formatDateTime(pay.createdAt, strings.isArabic)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = formatEgp(pay.amount, strings.isArabic),
                                            color = if (pay.amount < 0 || pay.partyType == "SUPPLIER") DangerRed else ProfitGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddExpense) {
        var category by remember { mutableStateOf(ExpenseCategory.OTHER) }
        var title by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var method by remember { mutableStateOf(PaymentMethod.CASH) }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddExpense = false },
            title = { Text(strings.addExpense) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(if (strings.isArabic) "بند المصروف" else "Expense Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text(if (strings.isArabic) "المبلغ (${strings.currencySuffix})" else "Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Text(strings.categoryLabel, style = MaterialTheme.typography.labelLarge)
                    ExpenseCategory.entries.forEach { cat ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = category == cat, onClick = { category = cat })
                            Text(cat.label(strings.isArabic))
                        }
                    }
                    Text(strings.paymentMethodLabel, style = MaterialTheme.typography.labelLarge)
                    listOf(PaymentMethod.CASH, PaymentMethod.CARD, PaymentMethod.E_WALLET).forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = method == m, onClick = { method = m })
                            Text(m.label(strings.isArabic))
                        }
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(if (strings.isArabic) "ملاحظات" else "Notes") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (title.isNotBlank() && amt > 0) {
                        viewModel.recordExpense(category, title.trim(), amt, method, notes.trim())
                        showAddExpense = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddExpense = false }) { Text(strings.cancel) } }
        )
    }

    shiftDialogMode?.let { isClosing ->
        var amountText by remember {
            mutableStateOf(
                if (isClosing) (state.activeOpenRegister?.expectedClosingCash?.toString() ?: "0") else "500"
            )
        }
        AlertDialog(
            onDismissRequest = { shiftDialogMode = null },
            title = { Text(if (isClosing) strings.closeShift else strings.openShift) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isClosing && state.activeOpenRegister != null) {
                        Text(
                            text = "${if (strings.isArabic) "الرصيد المتوقع بالدرج" else "Expected Drawer Cash"}: ${formatEgp(state.activeOpenRegister!!.expectedClosingCash, strings.isArabic)}",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = {
                            Text(
                                if (isClosing)
                                    (if (strings.isArabic) "الجرد الفعلي للنقدية بالدرج" else "Counted Closing Cash")
                                else
                                    (if (strings.isArabic) "عهدة افتتاح الدرج" else "Opening Cash Float")
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    viewModel.openOrCloseShift(amt, isClosing)
                    shiftDialogMode = null
                }) { Text(strings.confirm) }
            },
            dismissButton = { TextButton(onClick = { shiftDialogMode = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun FinanceRow(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
