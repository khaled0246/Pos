package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatDateTime
import com.example.core.i18n.formatEgp
import com.example.core.preferences.ThemeMode
import com.example.data.cloud.CloudSubscriptionDto
import com.example.data.local.PlanTier
import com.example.data.local.SubscriptionStatus
import com.example.printing.BluetoothPrinterManager
import com.example.printing.PairedPrinterInfo
import com.example.ui.MainPosViewModel
import com.example.ui.SmartPosUiState
import com.example.ui.auth.performSignOut
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ProfitGreen
import java.util.concurrent.TimeUnit

@Composable
fun SubscriptionsAndAdminView(
    state: SmartPosUiState,
    viewModel: MainPosViewModel
) {
    val strings = LocalStrings.current
    val userAcc = state.userAccount
    val remainingTrialDays = remember(userAcc) {
        if (userAcc == null) 14L
        else TimeUnit.MILLISECONDS.toDays((userAcc.trialEndsAt - System.currentTimeMillis()).coerceAtLeast(0L))
    }
    var editAdminSub by remember { mutableStateOf<CloudSubscriptionDto?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            ElevatedCard(
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val currentTier = PlanTier.entries.firstOrNull { it.name == userAcc?.planTier } ?: PlanTier.TRIAL
                    val currentStatus = SubscriptionStatus.entries.firstOrNull { it.name == userAcc?.subscriptionStatus } ?: SubscriptionStatus.TRIALING
                    Text(
                        text = "${if (strings.isArabic) "باقتك الحالية" else "Current Plan"}: ${currentTier.label(strings.isArabic)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${if (strings.isArabic) "الحالة" else "Status"}: ${currentStatus.label(strings.isArabic)} • ${if (strings.isArabic) "فروع" else "Branches"}: ${userAcc?.maxBranches ?: 2} • ${if (strings.isArabic) "موظفون" else "Staff"}: ${userAcc?.maxEmployees ?: 5}"
                    )
                    if (currentTier == PlanTier.TRIAL) {
                        Text(
                            text = if (strings.isArabic) "المتبقي من التجربة المجانية: $remainingTrialDays يوم" else "Free trial days remaining: $remainingTrialDays",
                            color = AmberSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        items(PlanTier.entries) { tier ->
            val isCurrent = userAcc?.planTier == tier.name
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tier.label(strings.isArabic), fontWeight = FontWeight.Bold)
                        Text(
                            text = if (tier.priceEgp <= 0.0)
                                (if (strings.isArabic) "مجاناً" else "Free")
                            else
                                formatEgp(tier.priceEgp, strings.isArabic),
                            color = ProfitGreen,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${if (strings.isArabic) "حتى" else "Up to"} ${tier.maxBranches} ${if (strings.isArabic) "فروع" else "branches"} • ${tier.maxEmployees} ${if (strings.isArabic) "موظفين" else "staff"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isCurrent) {
                        AssistChip(onClick = {}, label = { Text(if (strings.isArabic) "مفعّلة" else "Active") })
                    } else {
                        Button(onClick = { viewModel.updateSubscriptionPlan(tier) }) {
                            Text(if (strings.isArabic) "اختيار الباقة" else "Select")
                        }
                    }
                }
            }
        }

        if (state.isSuperAdmin) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = EmeraldPrimary)
                    Text(
                        text = "${strings.superAdminTitle} (${state.adminSubscriptions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            items(state.adminSubscriptions, key = { it.userId }) { sub ->
                ElevatedCard(
                    onClick = { editAdminSub = sub },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${sub.businessName.ifBlank { "متجر" }} — ${sub.ownerEmail}", fontWeight = FontWeight.Bold)
                        Text(
                            text = "${sub.planTier} (${sub.status}) • ${if (strings.isArabic) "فروع" else "Branches"}: ${sub.maxBranches} • ${if (strings.isArabic) "موظفون" else "Staff"}: ${sub.maxEmployees}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }

    editAdminSub?.let { sub ->
        var tier by remember { mutableStateOf(PlanTier.entries.firstOrNull { it.name == sub.planTier } ?: PlanTier.TRIAL) }
        var status by remember { mutableStateOf(SubscriptionStatus.entries.firstOrNull { it.name == sub.status } ?: SubscriptionStatus.ACTIVE) }
        var maxBrText by remember { mutableStateOf(sub.maxBranches.toString()) }
        var maxEmpText by remember { mutableStateOf(sub.maxEmployees.toString()) }

        AlertDialog(
            onDismissRequest = { editAdminSub = null },
            title = { Text(sub.ownerEmail) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlanTier.entries.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = tier == t, onClick = {
                                tier = t
                                maxBrText = t.maxBranches.toString()
                                maxEmpText = t.maxEmployees.toString()
                            })
                            Text(t.label(strings.isArabic))
                        }
                    }
                    HorizontalDivider()
                    SubscriptionStatus.entries.forEach { st ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = status == st, onClick = { status = st })
                            Text(st.label(strings.isArabic))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = maxBrText, onValueChange = { maxBrText = it }, label = { Text("Max Branches") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = maxEmpText, onValueChange = { maxEmpText = it }, label = { Text("Max Staff") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.adminUpdateTenantSubscription(
                        sub.userId,
                        tier,
                        status,
                        maxBrText.toIntOrNull() ?: tier.maxBranches,
                        maxEmpText.toIntOrNull() ?: tier.maxEmployees
                    )
                    editAdminSub = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editAdminSub = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun StoreSettingsView(
    state: SmartPosUiState,
    viewModel: MainPosViewModel,
    onSignedOut: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val business = state.activeBusiness
    var storeName by remember(business) { mutableStateOf(business?.name ?: "") }
    var phone by remember(business) { mutableStateOf(business?.phone ?: "") }
    var address by remember(business) { mutableStateOf(business?.address ?: "") }
    var taxNumber by remember(business) { mutableStateOf(business?.taxNumber ?: "") }
    var taxEnabled by remember(business) { mutableStateOf(business?.taxEnabled ?: true) }
    var taxRateText by remember(business) { mutableStateOf((business?.taxRatePercent ?: 14.0).toString()) }
    var footer by remember(business) { mutableStateOf(business?.receiptFooter ?: "شكراً لتعاملكم معنا") }

    var pairedDevices by remember { mutableStateOf<List<PairedPrinterInfo>>(emptyList()) }
    var selectedPaperWidth by remember(state.prefs.paperWidthMm) { mutableIntStateOf(state.prefs.paperWidthMm) }
    var btStatusMsg by remember { mutableStateOf<String?>(null) }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pairedDevices = BluetoothPrinterManager.getPairedDevices(context)
            if (pairedDevices.isEmpty()) {
                btStatusMsg = if (strings.isArabic) "لا توجد طابعات بلوتوث مقترنة" else "No paired Bluetooth devices found"
            }
        } else {
            btStatusMsg = if (strings.isArabic) "يرجى السماح بصلاحية البلوتوث لاكتشاف الطابعات" else "Bluetooth permission denied"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Language & Theme
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${strings.languageLabel} & ${strings.themeLabel}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.languageLabel)
                    OutlinedButton(onClick = { viewModel.toggleLanguage() }) {
                        Text(if (strings.isArabic) "English (LTR)" else "العربية (RTL)")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.name) }
                        )
                    }
                }
            }
        }

        // Cloud Sync & Backup
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (strings.isArabic) "المزامنة السحابية والنسخ الاحتياطي" else "Cloud Sync & Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "${if (strings.isArabic) "عمليات بانتظار الرفع" else "Pending sync queue"}: ${state.pendingSyncCount}",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = { viewModel.syncNow() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CloudSync, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (strings.isArabic) "مزامنة واستعادة الآن" else "Sync & Pull Backup Now")
                }
            }
        }

        // Thermal & A4 Printer Config
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (strings.isArabic) "إعدادات الطابعة الحرارية (ESC/POS)" else "Bluetooth Thermal Printer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "${if (strings.isArabic) "الطابعة الحالية" else "Current"}: ${state.prefs.printerName.ifBlank { if (strings.isArabic) "غير محددة" else "None" }}",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedPaperWidth == 58,
                        onClick = {
                            selectedPaperWidth = 58
                            viewModel.savePrinterConfig(state.prefs.printerAddress, state.prefs.printerName, 58)
                        },
                        label = { Text("58mm") }
                    )
                    FilterChip(
                        selected = selectedPaperWidth == 80,
                        onClick = {
                            selectedPaperWidth = 80
                            viewModel.savePrinterConfig(state.prefs.printerAddress, state.prefs.printerName, 80)
                        },
                        label = { Text("80mm") }
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                        ) {
                            btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                            pairedDevices = BluetoothPrinterManager.getPairedDevices(context)
                            if (pairedDevices.isEmpty()) {
                                btStatusMsg = if (strings.isArabic) "لا توجد طابعات مقترنة بالهاتف" else "No paired printers"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.BluetoothSearching, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (strings.isArabic) "بحث عن الطابعات المقترنة" else "Load Paired Printers")
                }
                btStatusMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                pairedDevices.forEach { dev ->
                    TextButton(
                        onClick = { viewModel.savePrinterConfig(dev.address, dev.name, selectedPaperWidth) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${dev.name} (${dev.address})")
                    }
                }
            }
        }

        // Store Details & VAT
        if (business != null) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "بيانات المتجر والضريبة" else "Store Profile & VAT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = storeName, onValueChange = { storeName = it }, label = { Text(strings.storeName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(strings.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = taxNumber, onValueChange = { taxNumber = it }, label = { Text(strings.taxNumber) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.enableVat)
                        Switch(checked = taxEnabled, onCheckedChange = { taxEnabled = it })
                    }
                    if (taxEnabled) {
                        OutlinedTextField(
                            value = taxRateText,
                            onValueChange = { taxRateText = it },
                            label = { Text(strings.vatRate) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text(if (strings.isArabic) "تذييل الفاتورة" else "Receipt Footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            viewModel.updateBusinessSettings(
                                business.copy(
                                    name = storeName.trim().ifBlank { business.name },
                                    phone = phone.trim(),
                                    address = address.trim(),
                                    taxNumber = taxNumber.trim(),
                                    taxEnabled = taxEnabled,
                                    taxRatePercent = taxRateText.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 14.0,
                                    receiptFooter = footer.trim()
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(strings.save) }
                }
            }
        }

        // Sign out
        OutlinedButton(
            onClick = {
                performSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                    onSignOutComplete = onSignedOut
                )
            },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sign_out_button")
        ) {
            Icon(Icons.Default.Logout, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(strings.signOut)
        }
    }
}
