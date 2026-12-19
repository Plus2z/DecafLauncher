package dev.decaf.launcher.core.feed

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactEntry(
    val id: Long,
    val displayName: String,
    val lookupUri: String,
    val phoneNumber: String?,
)

object ContactsHelper {

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    fun loadFavoriteContacts(
        context: Context,
        limit: Int = 10,
    ): List<ContactEntry> {
        if (limit <= 0 || !hasContactsPermission(context)) {
            return emptyList()
        }

        val resolver = context.contentResolver
        val result = ArrayList<ContactEntry>(limit)

        runCatching {
            val projection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.HAS_PHONE_NUMBER,
            )
            val sortOrder =
                "${ContactsContract.Contacts.STARRED} DESC, " +
                    "${ContactsContract.Contacts.TIMES_CONTACTED} DESC, " +
                    "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"

            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                projection,
                "${ContactsContract.Contacts.IN_VISIBLE_GROUP} = 1",
                null,
                sortOrder,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
                val hasPhoneIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)

                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                    val lookupKey = cursor.getString(lookupIdx).orEmpty()
                    if (displayName.isEmpty()) continue

                    val lookupUri = ContactsContract.Contacts.getLookupUri(id, lookupKey)
                        ?.toString()
                        .orEmpty()
                    val hasPhone = cursor.getInt(hasPhoneIdx) > 0
                    val phoneNumber = if (hasPhone) queryPrimaryPhone(context, id) else null

                    result += ContactEntry(
                        id = id,
                        displayName = displayName,
                        lookupUri = lookupUri,
                        phoneNumber = phoneNumber,
                    )
                }
            }
        }

        return result
    }

    fun openContactOrDial(context: Context, contact: ContactEntry): Boolean {
        val number = contact.phoneNumber?.trim()
        if (!number.isNullOrEmpty()) {
            val dialOk = runCatching {
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.fromParts("tel", number, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (dialOk) return true
        }

        if (contact.lookupUri.isNotBlank()) {
            return runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(contact.lookupUri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
        return false
    }

    private fun queryPrimaryPhone(context: Context, contactId: Long): String? =
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
                "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }
        }.getOrNull()
}
