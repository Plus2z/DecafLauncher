package dev.decaf.launcher.core.search

import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.feed.ContactEntry

sealed interface ImeSearchAction {
    data class LaunchApp(val app: AppEntry) : ImeSearchAction
    data class OpenContact(val contact: ContactEntry) : ImeSearchAction
    data class OnlineWebSearch(val query: String) : ImeSearchAction
    data object None : ImeSearchAction
}

fun normalizePhoneNumber(phoneNumber: String): String {
    if (phoneNumber.isEmpty()) return ""
    val sb = StringBuilder(phoneNumber.length)
    for (ch in phoneNumber) {
        if (ch in '0'..'9') {
            sb.append(ch)
        }
    }
    return sb.toString()
}

fun normalizePhoneQuery(query: String): String {
    if (query.isEmpty()) return ""
    val sb = StringBuilder(query.length)
    for (ch in query) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (
            ch != ' ' &&
            ch != '-' &&
            ch != '(' &&
            ch != ')' &&
            ch != '+' &&
            ch != '.' &&
            ch != '\u00A0'
        ) {
            return ""
        }
    }
    return sb.toString()
}

fun matchesContactPhone(phoneNumber: String?, query: String): Boolean {
    if (phoneNumber.isNullOrBlank()) return false
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return false
    if (phoneNumber.contains(trimmed, ignoreCase = true)) return true
    val normalizedQuery = normalizePhoneQuery(trimmed)
    if (normalizedQuery.isEmpty()) return false
    val normalizedPhone = normalizePhoneNumber(phoneNumber)
    return normalizedPhone.isNotEmpty() && normalizedPhone.contains(normalizedQuery)
}

fun sanitizeQueryForKeyboardMode(
    query: String,
    targetMode: SearchKeyboardMode,
): String {
    if (targetMode == SearchKeyboardMode.T9 && query.isNotEmpty() && !PinyinAndT9Engine.isT9NumericQuery(query)) {
        return ""
    }
    return query
}

fun resolveImeSearchAction(
    query: String,
    searchResults: List<SearchMatchResult>,
    contactResults: List<SearchMatchResult>,
    appsMap: Map<ComponentKey, AppEntry>,
    contactsById: Map<String, ContactEntry>,
): ImeSearchAction {
    val firstAppHit = searchResults.firstOrNull()
    val targetApp = firstAppHit?.let { it.app ?: appsMap[it.key] }
    if (targetApp != null) {
        return ImeSearchAction.LaunchApp(targetApp)
    }
    val targetContact = contactResults.firstOrNull()?.let { contactsById[it.key.className] }
    if (targetContact != null) {
        return ImeSearchAction.OpenContact(targetContact)
    }
    if (query.isNotBlank()) {
        return ImeSearchAction.OnlineWebSearch(query)
    }
    return ImeSearchAction.None
}
