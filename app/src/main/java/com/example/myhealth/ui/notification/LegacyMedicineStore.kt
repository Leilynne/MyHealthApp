package com.example.myhealth.ui.notification

import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

interface LegacyMedicineStore {
    data class Item(val slot: MedicationTimeSlot, val name: String, val description: String?)
    val changes: Flow<Unit>
    fun read(owner: String): List<Item>
    fun remove(item: Item, owner: String): Boolean
}

/** Existing local entries are retained and bound once, never silently adopted by a later account. */
class PreferencesLegacyMedicineStore(
    private val preferences: SharedPreferences,
    private val currentSession: () -> String?,
) : LegacyMedicineStore {
    override fun read(owner: String): List<LegacyMedicineStore.Item> = synchronized(preferences) {
        if (owner != currentSession()) return emptyList()
        val rows = MedicationTimeSlot.values().mapNotNull { slot ->
            val name = preferences.getString(slot.legacyKey + "_medicine_name", null)
            name?.takeIf { it.isNotBlank() }?.let {
                LegacyMedicineStore.Item(slot, it, preferences.getString(slot.legacyKey + "_medicine_description", null))
            }
        }
        if (rows.isNotEmpty() && !preferences.contains(OWNER)) preferences.edit().putString(OWNER, owner).apply()
        if (preferences.getString(OWNER, null) == owner && currentSession() == owner) rows else emptyList()
    }
    override fun remove(item: LegacyMedicineStore.Item, owner: String): Boolean = synchronized(preferences) {
        if (owner != currentSession() || read(owner).none { it == item }) return false
        preferences.edit().remove(item.slot.legacyKey + "_medicine_name")
            .remove(item.slot.legacyKey + "_medicine_description").apply()
        true
    }
    override val changes: Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == OWNER || key.endsWith("_medicine_name") || key.endsWith("_medicine_description")) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    companion object { const val OWNER = "medication_legacy_owner" }
}
