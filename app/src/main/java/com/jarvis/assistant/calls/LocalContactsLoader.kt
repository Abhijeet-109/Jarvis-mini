package com.jarvis.assistant.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Loads contacts strictly on-device from [ContactsContract] when READ_CONTACTS is granted.
 * HARD PRIVACY RULE: contact names and numbers must NEVER leave the device or reach logs/n8n/Cartesia.
 */
class LocalContactsLoader(context: Context) {
    private val appContext = context.applicationContext

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    fun loadAll(): List<LocalContact> {
        if (!hasPermission()) return emptyList()
        val result = mutableListOf<LocalContact>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
        )
        runCatching {
            appContext.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val starIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.STARRED)
                val seen = HashSet<String>()
                while (cursor.moveToNext()) {
                    val id = cursor.getString(idIdx).orEmpty()
                    val name = cursor.getString(nameIdx).orEmpty().trim()
                    val num = cursor.getString(numIdx).orEmpty().trim()
                    if (name.isBlank() || num.isBlank()) continue
                    val key = "$name|$num"
                    if (!seen.add(key)) continue
                    result.add(
                        LocalContact(
                            id = id,
                            displayName = name,
                            phoneNumber = num,
                            isFavorite = cursor.getInt(starIdx) == 1,
                        ),
                    )
                }
            }
        }
        return result
    }
}
