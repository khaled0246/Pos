package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.posDataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_pos_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class UserPrefsState(
    val languageCode: String = "ar",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val activeBusinessId: String = "",
    val activeBranchId: String = "",
    val activeEmployeeId: String = "",
    val printerAddress: String = "",
    val printerName: String = "",
    val paperWidthMm: Int = 80,
    val guestUserId: String = "",
    val guestDisplayName: String = ""
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACTIVE_BUSINESS_ID = stringPreferencesKey("active_business_id")
        val ACTIVE_BRANCH_ID = stringPreferencesKey("active_branch_id")
        val ACTIVE_EMPLOYEE_ID = stringPreferencesKey("active_employee_id")
        val PRINTER_ADDRESS = stringPreferencesKey("printer_address")
        val PRINTER_NAME = stringPreferencesKey("printer_name")
        val PAPER_WIDTH_MM = intPreferencesKey("paper_width_mm")
        val GUEST_USER_ID = stringPreferencesKey("guest_user_id")
        val GUEST_DISPLAY_NAME = stringPreferencesKey("guest_display_name")
    }

    val prefsFlow: Flow<UserPrefsState> = context.posDataStore.data.map { prefs ->
        UserPrefsState(
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "ar",
            themeMode = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM,
            activeBusinessId = prefs[Keys.ACTIVE_BUSINESS_ID] ?: "",
            activeBranchId = prefs[Keys.ACTIVE_BRANCH_ID] ?: "",
            activeEmployeeId = prefs[Keys.ACTIVE_EMPLOYEE_ID] ?: "",
            printerAddress = prefs[Keys.PRINTER_ADDRESS] ?: "",
            printerName = prefs[Keys.PRINTER_NAME] ?: "",
            paperWidthMm = prefs[Keys.PAPER_WIDTH_MM] ?: 80,
            guestUserId = prefs[Keys.GUEST_USER_ID] ?: "",
            guestDisplayName = prefs[Keys.GUEST_DISPLAY_NAME] ?: ""
        )
    }

    suspend fun setLanguage(code: String) {
        context.posDataStore.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.posDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun startGuestSession(isArabic: Boolean) {
        val shortCode = (1000..9999).random()
        val guestId = "guest_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val guestName = if (isArabic) "زائر #$shortCode" else "Guest #$shortCode"
        context.posDataStore.edit {
            it[Keys.GUEST_USER_ID] = guestId
            it[Keys.GUEST_DISPLAY_NAME] = guestName
        }
    }

    suspend fun clearGuestSession() {
        context.posDataStore.edit {
            it.remove(Keys.GUEST_USER_ID)
            it.remove(Keys.GUEST_DISPLAY_NAME)
        }
    }

    suspend fun setActiveContext(businessId: String, branchId: String, employeeId: String) {
        context.posDataStore.edit {
            it[Keys.ACTIVE_BUSINESS_ID] = businessId
            it[Keys.ACTIVE_BRANCH_ID] = branchId
            it[Keys.ACTIVE_EMPLOYEE_ID] = employeeId
        }
    }

    suspend fun setActiveBranch(branchId: String) {
        context.posDataStore.edit { it[Keys.ACTIVE_BRANCH_ID] = branchId }
    }

    suspend fun setActiveEmployee(employeeId: String) {
        context.posDataStore.edit { it[Keys.ACTIVE_EMPLOYEE_ID] = employeeId }
    }

    suspend fun setPrinterConfig(address: String, name: String, widthMm: Int) {
        context.posDataStore.edit {
            it[Keys.PRINTER_ADDRESS] = address
            it[Keys.PRINTER_NAME] = name
            it[Keys.PAPER_WIDTH_MM] = widthMm
        }
    }
}
