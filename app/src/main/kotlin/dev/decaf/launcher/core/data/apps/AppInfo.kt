package dev.decaf.launcher.core.data.apps

import android.content.ComponentName
import android.os.UserHandle
import androidx.compose.runtime.Immutable

@Immutable
data class ComponentKey(
    val packageName: String,
    val className: String,
    val userSerial: Long,
) {
    val storageKey: String get() = "$userSerial/$packageName/$className"

    fun toComponentName(): ComponentName = ComponentName(packageName, className)
}

@Immutable
data class AppEntry(
    val key: ComponentKey,
    val label: String,
    val userHandle: UserHandle,
    val isWorkOrManagedProfile: Boolean,
)

@Immutable
data class AppShortcutItem(
    val id: String,
    val shortLabel: String,
    val longLabel: String,
    val packageName: String,
    val userHandle: UserHandle,
)
