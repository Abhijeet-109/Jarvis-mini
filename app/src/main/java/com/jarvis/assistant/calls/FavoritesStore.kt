package com.jarvis.assistant.calls

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local persistent store for Favourite Contact aliases (e.g., "Mom" -> exact phone number).
 * Excluded from Android cloud backup; never transmitted over network or logged.
 */
class FavoritesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<FavoriteAlias> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        FavoriteAlias(
                            alias = o.getString("alias"),
                            contactId = o.optString("contactId"),
                            normalizedNumber = o.getString("number"),
                            label = o.optString("label", o.getString("alias")),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsert(alias: String, label: String, phoneNumber: String) {
        val cleanAlias = alias.trim()
        val cleanNum = phoneNumber.trim()
        if (cleanAlias.isEmpty() || cleanNum.isEmpty()) return
        val current = loadAll().toMutableList()
        current.removeAll { it.alias.equals(cleanAlias, ignoreCase = true) }
        current.add(
            FavoriteAlias(
                alias = cleanAlias,
                contactId = "fav-${System.currentTimeMillis()}",
                normalizedNumber = FavoritesMatcher.normalizeNumber(cleanNum).ifBlank { cleanNum },
                label = label.trim().ifBlank { cleanAlias },
            ),
        )
        saveAll(current)
    }

    fun remove(alias: String) {
        val updated = loadAll().filterNot { it.alias.equals(alias, ignoreCase = true) }
        saveAll(updated)
    }

    private fun saveAll(items: List<FavoriteAlias>) {
        val arr = JSONArray()
        for (it in items) {
            arr.put(
                JSONObject()
                    .put("alias", it.alias)
                    .put("contactId", it.contactId)
                    .put("number", it.normalizedNumber)
                    .put("label", it.label),
            )
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_favorite_aliases"
        const val KEY_ITEMS = "favorites_json"
    }
}
