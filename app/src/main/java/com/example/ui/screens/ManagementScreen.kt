package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.data.local.*
import com.example.data.repository.PosSyncCoordinator.Companion.newId
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.components.EmptyStoreState
import com.example.ui.components.PermissionRestrictedNotice
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.SlateTertiary

enum class MoreSubRoute {
    HUB,
    PURCHASES,
    INVOICES,
    CUSTOMERS,
    SUPPLIERS,
    EMPLOYEES,
    BRANCHES,
    NOTIFICATIONS,
    SUBSCRIPTIONS,
    SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagementScreen(
    state: SmartPosUiState,
    viewModel: MainPosViewModel,
    activeSubRoute: MoreSubRoute,
    onSubRouteChange: (MoreSubRoute) -> Unit,
    onNavigateToInventory: () -> Unit = {},
    onSignedOut: () -> Unit
) {
    val strings = LocalStrings.current
    var purchaseSupplierId by remember { mutableStateOf<String?>(null) }
    var purchaseReturnMode by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSubRoute != MoreSubRoute.HUB) {
        onSubRouteChange(MoreSubRoute.HUB)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (activeSubRoute != MoreSubRoute.HUB) {
            val title = when (activeSubRoute) {
                MoreSubRoute.PURCHASES -> strings.purchasesTitle
                MoreSubRoute.INVOICES -> strings.invoicesTitle
                MoreSubRoute.CUSTOMERS -> strings.customersTitle
                MoreSubRoute.SUPPLIERS -> strings.suppliersTitle
                MoreSubRoute.EMPLOYEES -> strings.employeesTitle
                MoreSubRoute.BRANCHES -> strings.branchesTitle
                MoreSubRoute.NOTIFICATIONS -> strings.notificationsTitle
                MoreSubRoute.SUBSCRIPTIONS -> strings.subscriptionTitle
                MoreSubRoute.SETTINGS -> strings.settingsTitle
                MoreSubRoute.HUB -> strings.navMore
            }
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { onSubRouteChange(MoreSubRoute.HUB) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }

        when (activeSubRoute) {
            MoreSubRoute.HUB -> ManagementHub(
                state = state,
                onSelect = { route ->
                    if (route == MoreSubRoute.PURCHASES) {
                        purchaseSupplierId = null
                        purchaseReturnMode = false
                    }
                    onSubRouteChange(route)
                }
            )
            MoreSubRoute.PURCHASES -> PurchasesScreen(
                state = state,
                viewModel = viewModel,
                initialSupplierId = purchaseSupplierId,
                initialIsReturn = purchaseReturnMode,
                onNavigateToInventory = onNavigateToInventory
            )
            MoreSubRoute.INVOICES -> InvoicesScreen(state, viewModel)
            MoreSubRoute.CUSTOMERS -> PeopleScreen(state, viewModel, initialTab = 0)
            MoreSubRoute.SUPPLIERS -> PeopleScreen(
                state = state,
                viewModel = viewModel,
                initialTab = 1,
                onOpenPurchaseForSupplier = { supId, isRet ->
                    purchaseSupplierId = supId
                    purchaseReturnMode = isRet
                    onSubRouteChange(MoreSubRoute.PURCHASES)
                }
            )
            MoreSubRoute.EMPLOYEES -> EmployeesAndAuditView(state, viewModel)
            MoreSubRoute.BRANCHES -> BranchesPerformanceView(state, viewModel)
            MoreSubRoute.NOTIFICATIONS -> NotificationsCenterView(state, viewModel)
            MoreSubRoute.SUBSCRIPTIONS -> SubscriptionsAndAdminView(state, viewModel)
            MoreSubRoute.SETTINGS -> StoreSettingsView(state, viewModel, onSignedOut)
        }
    }
}

@Composable
private fun ManagementHub(
    state: SmartPosUiState,
    onSelect: (MoreSubRoute) -> Unit
) {
    val strings = LocalStrings.current
    val items = listOf(
        Triple(MoreSubRoute.PURCHASES, Icons.Default.AddShoppingCart, strings.purchasesTitle to "${state.purchases.size}"),
        Triple(MoreSubRoute.INVOICES, Icons.AutoMirrored.Filled.ReceiptLong, strings.invoicesTitle to "${state.invoices.size}"),
        Triple(MoreSubRoute.CUSTOMERS, Icons.Default.People, strings.customersTitle to "${state.customers.size}"),
        Triple(MoreSubRoute.SUPPLIERS, Icons.Default.LocalShipping, strings.suppliersTitle to "${state.suppliers.size}"),
        Triple(MoreSubRoute.EMPLOYEES, Icons.Default.Badge, strings.employeesTitle to "${state.employees.size}"),
        Triple(MoreSubRoute.BRANCHES, Icons.Default.Store, strings.branchesTitle to "${state.branches.size}"),
        Triple(MoreSubRoute.NOTIFICATIONS, Icons.Default.Notifications, strings.notificationsTitle to "${state.unreadNotificationsCount}"),
        Triple(MoreSubRoute.SUBSCRIPTIONS, Icons.Default.WorkspacePremium, strings.subscriptionTitle to (state.userAccount?.planTier ?: "TRIAL")),
        Triple(MoreSubRoute.SETTINGS, Icons.Default.Settings, strings.settingsTitle to (state.activeBusiness?.currencyCode ?: "EGP"))
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("management_hub"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            ElevatedCard(
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.activeBusiness?.name ?: strings.appName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${state.activeEmployee?.name ?: state.userDisplayName} • ${state.userEmail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    if (state.isSuperAdmin) {
                        AssistChip(
                            onClick = { onSelect(MoreSubRoute.SUBSCRIPTIONS) },
                            label = { Text("Super Admin") },
                            leadingIcon = { Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        items(items) { (route, icon, titleBadge) ->
            HubNavCard(
                title = titleBadge.first,
                badge = titleBadge.second,
                icon = icon,
                onClick = { onSelect(route) },
                testTag = "hub_${route.name.lowercase()}"
            )
        }
    }
}

@Composable
private fun HubNavCard(
    title: String,
    badge: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Icon(
                        icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmployeesAndAuditView(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    var tab by remember { mutableIntStateOf(0) } // 0=Staff, 1=Audit Logs
    var editEmployee by remember { mutableStateOf<EmployeeEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(strings.employeesTitle) })
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = { Text(if (strings.isArabic) "سجل النشاط" else "Audit Logs") }
            )
        }

        if (tab == 0) {
            if (state.hasPermission(PermissionKey.MANAGE_EMPLOYEES)) {
                Button(
                    onClick = {
                        editEmployee = null
                        showAddDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (strings.isArabic) "إضافة موظف جديد" else "Add Staff Member")
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(state.employees, key = { it.id }) { emp ->
                    val roleObj = RoleType.entries.firstOrNull { it.name == emp.roleCode } ?: RoleType.CASHIER
                    val isCurrent = state.activeEmployee?.id == emp.id
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${emp.name} (${roleObj.label(strings.isArabic)})", fontWeight = FontWeight.Bold)
                                    if (emp.phone.isNotBlank()) Text(emp.phone, style = MaterialTheme.typography.bodySmall)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (!isCurrent) {
                                        FilledTonalButton(onClick = { viewModel.selectEmployee(emp.id) }) {
                                            Text(if (strings.isArabic) "تبديل الجلسة" else "Switch User")
                                        }
                                    } else {
                                        AssistChip(onClick = {}, label = { Text(if (strings.isArabic) "الحساب النشط" else "Active") })
                                    }
                                    if (state.hasPermission(PermissionKey.MANAGE_EMPLOYEES)) {
                                        IconButton(onClick = {
                                            editEmployee = emp
                                            showAddDialog = true
                                        }) { Icon(Icons.Default.Edit, contentDescription = null) }
                                    }
                                }
                            }
                            Text(
                                text = emp.permissionsCsv.split(",").filter { it.isNotBlank() }.joinToString(" • ") { keyName ->
                                    PermissionKey.entries.firstOrNull { it.name == keyName.trim() }?.label(strings.isArabic) ?: keyName
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            if (state.auditLogs.isEmpty()) {
                EmptyStoreState(title = strings.noDataYet, subtitle = if (strings.isArabic) "سجل العمليات والرقابة" else "Security & Operations Audit")
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(state.auditLogs, key = { it.id }) { log ->
                        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${log.employeeName} — ${log.action}", fontWeight = FontWeight.Bold)
                                    Text(log.entityType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(log.details, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = formatDateTime(log.createdAt, strings.isArabic),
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

    if (showAddDialog) {
        val existing = editEmployee
        val bizId = state.activeBusiness?.id ?: ""
        val branchId = state.activeBranch?.id ?: ""
        var name by remember { mutableStateOf(existing?.name ?: "") }
        var phone by remember { mutableStateOf(existing?.phone ?: "") }
        var role by remember {
            mutableStateOf(RoleType.entries.firstOrNull { it.name == existing?.roleCode } ?: RoleType.CASHIER)
        }
        var selectedPerms by remember {
            mutableStateOf(
                if (existing != null) {
                    existing.permissionsCsv.split(",").mapNotNull { k ->
                        PermissionKey.entries.firstOrNull { it.name == k.trim() }
                    }.toSet()
                } else {
                    RolePermissionsDefaults.permissionsFor(RoleType.CASHIER)
                }
            )
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (existing == null) (if (strings.isArabic) "موظف جديد" else "New Employee") else existing.name) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(if (strings.isArabic) "الاسم" else "Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    Text(if (strings.isArabic) "الدور الوظيفي:" else "Role:", fontWeight = FontWeight.Bold)
                    RoleType.entries.forEach { rt ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = role == rt,
                                onClick = {
                                    role = rt
                                    selectedPerms = RolePermissionsDefaults.permissionsFor(rt)
                                }
                            )
                            Text(rt.label(strings.isArabic))
                        }
                    }
                    HorizontalDivider()
                    Text(if (strings.isArabic) "الصلاحيات التفصيلية:" else "Granular Permissions:", fontWeight = FontWeight.Bold)
                    PermissionKey.entries.forEach { key ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = key in selectedPerms,
                                onCheckedChange = { checked ->
                                    selectedPerms = if (checked) selectedPerms + key else selectedPerms - key
                                }
                            )
                            Text(key.label(strings.isArabic), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        val csv = selectedPerms.joinToString(",") { it.name }
                        viewModel.saveEmployee(
                            (existing ?: EmployeeEntity(
                                id = newId("emp"),
                                businessId = bizId,
                                branchId = branchId,
                                name = name.trim()
                            )).copy(
                                name = name.trim(),
                                phone = phone.trim(),
                                roleCode = role.name,
                                permissionsCsv = csv
                            )
                        )
                        showAddDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun BranchesPerformanceView(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    var showAddBranch by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.hasPermission(PermissionKey.MANAGE_BRANCHES)) {
            Button(onClick = { showAddBranch = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AddBusiness, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (strings.isArabic) "إضافة فرع ومخزن جديد" else "Add Branch & Warehouse")
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(state.branches, key = { it.id }) { branch ->
                val branchSales = state.sales.filter { it.branchId == branch.id && it.status == SaleStatus.COMPLETED.name }
                val branchExpenses = state.expenses.filter { it.branchId == branch.id }
                val rev = branchSales.sumOf { it.totalAmount }
                val prof = branchSales.sumOf { it.profitAmount } - branchExpenses.sumOf { it.amount }
                val branchWarehouses = state.warehouses.filter { it.branchId == branch.id }
                val isSelected = state.activeBranch?.id == branch.id

                ElevatedCard(
                    onClick = { viewModel.selectBranch(branch.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(branch.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (branch.address.isNotBlank()) Text(branch.address, style = MaterialTheme.typography.bodySmall)
                            }
                            if (isSelected) {
                                AssistChip(onClick = {}, label = { Text(if (strings.isArabic) "الفرع النشط" else "Active") })
                            }
                        }
                        Text(
                            text = "${if (strings.isArabic) "المخازن" else "Warehouses"}: ${branchWarehouses.joinToString { it.name }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${strings.todaySales}: ${formatEgp(rev, strings.isArabic)}", color = EmeraldPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${strings.netProfit}: ${formatEgp(prof, strings.isArabic)}", color = ProfitGreen, fontWeight = FontWeight.SemiBold)
                            Text("${branchSales.size} ${strings.invoicesCount}", color = SlateTertiary)
                        }
                    }
                }
            }
        }
    }

    if (showAddBranch) {
        var bName by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var wName by remember { mutableStateOf(if (strings.isArabic) "مخزن الفرع" else "Branch Warehouse") }
        AlertDialog(
            onDismissRequest = { showAddBranch = false },
            title = { Text(if (strings.isArabic) "فرع جديد" else "New Branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bName, onValueChange = { bName = it }, label = { Text(strings.branchName) }, singleLine = true)
                    OutlinedTextField(value = wName, onValueChange = { wName = it }, label = { Text(if (strings.isArabic) "اسم المخزن" else "Warehouse Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (bName.isNotBlank()) {
                        viewModel.addBranch(bName.trim(), address.trim(), phone.trim(), wName.trim())
                        showAddBranch = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddBranch = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun NotificationsCenterView(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.unreadNotificationsCount > 0) {
            OutlinedButton(onClick = { viewModel.markAllNotificationsRead() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.DoneAll, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (strings.isArabic) "تحديد الكل كمقروء (${state.unreadNotificationsCount})" else "Mark All Read")
            }
        }
        if (state.notifications.isEmpty()) {
            EmptyStoreState(title = strings.noDataYet, subtitle = strings.notificationsTitle)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.notifications, key = { it.id }) { notif ->
                    val typeObj = NotificationType.entries.firstOrNull { it.name == notif.type } ?: NotificationType.SALE_RECORDED
                    ElevatedCard(
                        onClick = { viewModel.markNotificationRead(notif.id) },
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = if (notif.isRead)
                                MaterialTheme.colorScheme.surface
                            else
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(notif.title, fontWeight = FontWeight.Bold)
                                Text(typeObj.label(strings.isArabic), style = MaterialTheme.typography.labelSmall, color = AmberSecondary)
                            }
                            Text(notif.message, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = formatDateTime(notif.createdAt, strings.isArabic),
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
