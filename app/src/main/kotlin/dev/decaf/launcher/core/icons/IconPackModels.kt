package dev.decaf.launcher.core.icons

import androidx.compose.runtime.Immutable

@Immutable
data class IconPackInfo(
    val packageName: String,
    val label: String,
)

@Immutable
data class AppFilterEntry(
    val normalizedComponent: String,
    val packageName: String,
    val className: String,
    val drawableName: String,
)

@Immutable
data class AppFilterMap(
    val componentToDrawable: Map<String, String> = emptyMap(),
    val iconBackNames: List<String> = emptyList(),
    val iconMaskName: String? = null,
    val iconUponName: String? = null,
    val scaleFactor: Float = 1.0f,
) {

    fun resolveDrawableName(packageName: String, className: String): String? {
        val normalized = normalizeComponent(packageName, className) ?: return null
        return componentToDrawable[normalized]
    }

    fun resolveDrawableName(component: String): String? {
        val normalized = normalizeComponentString(component) ?: return null
        return componentToDrawable[normalized]
    }

    companion object {
        val EMPTY = AppFilterMap()

        fun normalizeComponent(packageName: String, className: String): String? {
            val pkg = packageName.trim()
            val rawCls = className.trim()
            if (pkg.isEmpty() || rawCls.isEmpty() || rawCls == ".") return null
            val fullCls = if (rawCls.startsWith(".")) "$pkg$rawCls" else rawCls
            return "$pkg/$fullCls"
        }

        fun normalizeComponentString(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val unwrapped = if (trimmed.startsWith("ComponentInfo{") && trimmed.endsWith("}")) {
                trimmed.substring("ComponentInfo{".length, trimmed.length - 1).trim()
            } else {
                trimmed
            }
            val slashIdx = unwrapped.indexOf('/')
            if (slashIdx <= 0 || slashIdx >= unwrapped.length - 1) return null
            val pkg = unwrapped.substring(0, slashIdx)
            val cls = unwrapped.substring(slashIdx + 1)
            return normalizeComponent(pkg, cls)
        }
    }
}
