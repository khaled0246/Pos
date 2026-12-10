package com.example.ui.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.data.local.StoreType

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StoreOnboardingScreen(
    ownerEmail: String,
    defaultOwnerName: String,
    isSubmitting: Boolean,
    onSignOut: () -> Unit = {},
    onCreateStore: (
        storeName: String,
        storeType: StoreType,
        branchName: String,
        phone: String,
        address: String,
        taxNumber: String,
        taxEnabled: Boolean,
        taxRate: Double
    ) -> Unit
) {
    val strings = LocalStrings.current
    val isGuest = ownerEmail.endsWith("@local.guest")
    var storeName by remember(defaultOwnerName, isGuest) {
        mutableStateOf(
            if (isGuest) {
                if (strings.isArabic) "متجر ${defaultOwnerName.ifBlank { "تجريبي" }}"
                else "Demo ${defaultOwnerName.ifBlank { "Store" }}"
            } else ""
        )
    }
    var selectedType by remember { mutableStateOf(StoreType.GROCERY) }
    var branchName by remember { mutableStateOf(if (strings.isArabic) "الفرع الرئيسي" else "Main Branch") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var taxNumber by remember { mutableStateOf("") }
    var taxEnabled by remember { mutableStateOf(true) }
    var taxRateText by remember { mutableStateOf("14") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(strings.setupStoreTitle, fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = strings.signOut)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 580.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.Storefront,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                        Column {
                            Text(
                                text = strings.setupStoreSubtitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "$defaultOwnerName ($ownerEmail)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it; validationError = null },
                    label = { Text(strings.storeName) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_store_name")
                )

                Text(
                    text = strings.storeType,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StoreType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.label(strings.isArabic)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = branchName,
                    onValueChange = { branchName = it },
                    label = { Text(strings.branchName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(strings.phone) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = taxNumber,
                        onValueChange = { taxNumber = it },
                        label = { Text(strings.taxNumber) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(strings.address) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.enableVat, style = MaterialTheme.typography.titleSmall)
                            if (taxEnabled) {
                                OutlinedTextField(
                                    value = taxRateText,
                                    onValueChange = { taxRateText = it },
                                    label = { Text(strings.vatRate) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .width(140.dp)
                                        .padding(top = 6.dp)
                                )
                            }
                        }
                        Switch(checked = taxEnabled, onCheckedChange = { taxEnabled = it })
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Button(
                    onClick = {
                        if (storeName.trim().isEmpty()) {
                            validationError = if (strings.isArabic) "يرجى إدخال اسم المحل" else "Please enter store name"
                            return@Button
                        }
                        val rate = taxRateText.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 14.0
                        onCreateStore(
                            storeName.trim(),
                            selectedType,
                            branchName.trim(),
                            phone.trim(),
                            address.trim(),
                            taxNumber.trim(),
                            taxEnabled,
                            rate
                        )
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("create_store_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(strings.createStoreBtn, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
