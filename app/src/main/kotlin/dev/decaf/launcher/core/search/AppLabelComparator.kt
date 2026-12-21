package dev.decaf.launcher.core.search

import dev.decaf.launcher.core.data.apps.AppEntry
import java.text.Collator
import java.util.Locale

class AppLabelComparator(
    locale: Locale = Locale.getDefault(),
) : Comparator<AppEntry> {
    private val collator: Collator = Collator.getInstance(locale).apply {
        strength = Collator.PRIMARY
    }

    override fun compare(a: AppEntry, b: AppEntry): Int {
        return compareEntries(
            a = a,
            aKey = collationKeyForLabel(a.label),
            b = b,
            bKey = collationKeyForLabel(b.label),
            collator = collator,
        )
    }

    companion object {
        internal fun collationKeyForLabel(label: String): String {
            val pinyin = PinyinAndT9Engine.toPinyin(label)
            return pinyin.ifEmpty { label.lowercase(Locale.ROOT) }
        }

        internal fun compareEntries(
            a: AppEntry,
            aKey: String,
            b: AppEntry,
            bKey: String,
            collator: Collator,
        ): Int {
            val pinyinCmp = collator.compare(aKey, bKey)
            if (pinyinCmp != 0) return pinyinCmp
            val labelCollationCmp = collator.compare(a.label, b.label)
            if (labelCollationCmp != 0) return labelCollationCmp
            val labelRawCmp = a.label.compareTo(b.label)
            if (labelRawCmp != 0) return labelRawCmp
            val pkgCmp = a.key.packageName.compareTo(b.key.packageName)
            if (pkgCmp != 0) return pkgCmp
            val serialCmp = a.key.userSerial.compareTo(b.key.userSerial)
            if (serialCmp != 0) return serialCmp
            return a.key.className.compareTo(b.key.className)
        }
    }
}

private data class KeyedAppEntry(
    val entry: AppEntry,
    val collationKey: String,
)

fun sortAppsByPinyin(
    apps: Collection<AppEntry>,
    locale: Locale = Locale.getDefault(),
): List<AppEntry> {
    if (apps.size <= 1) return apps.toList()
    val collator = Collator.getInstance(locale).apply {
        strength = Collator.PRIMARY
    }
    return apps
        .map { entry ->
            KeyedAppEntry(
                entry = entry,
                collationKey = AppLabelComparator.collationKeyForLabel(entry.label),
            )
        }
        .sortedWith { a, b ->
            AppLabelComparator.compareEntries(
                a = a.entry,
                aKey = a.collationKey,
                b = b.entry,
                bKey = b.collationKey,
                collator = collator,
            )
        }
        .map { it.entry }
}
