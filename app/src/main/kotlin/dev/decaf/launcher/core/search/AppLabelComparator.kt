package dev.decaf.launcher.core.search

import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import java.text.CollationKey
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
        private val primaryCollatorByThread = ThreadLocal<Pair<Locale, Collator>>()

        internal fun primaryCollator(locale: Locale = Locale.getDefault()): Collator {
            val cached = primaryCollatorByThread.get()
            if (cached != null && cached.first == locale) {
                return cached.second
            }
            val created = Collator.getInstance(locale).apply {
                strength = Collator.PRIMARY
            }
            primaryCollatorByThread.set(locale to created)
            return created
        }

        internal fun collationKeyForLabel(
            label: String,
            fullPinyin: String = PinyinAndT9Engine.toPinyin(label),
        ): String {
            return fullPinyin.ifEmpty { label.lowercase(Locale.ROOT) }
        }

        internal fun comparePrecomputedCollation(
            aLabel: String,
            aPinyinKey: CollationKey,
            aLabelKey: CollationKey,
            aComponentKey: ComponentKey,
            bLabel: String,
            bPinyinKey: CollationKey,
            bLabelKey: CollationKey,
            bComponentKey: ComponentKey,
        ): Int {
            val pinyinCmp = aPinyinKey.compareTo(bPinyinKey)
            if (pinyinCmp != 0) return pinyinCmp
            val labelCollationCmp = aLabelKey.compareTo(bLabelKey)
            if (labelCollationCmp != 0) return labelCollationCmp
            val labelRawCmp = aLabel.compareTo(bLabel)
            if (labelRawCmp != 0) return labelRawCmp
            val pkgCmp = aComponentKey.packageName.compareTo(bComponentKey.packageName)
            if (pkgCmp != 0) return pkgCmp
            val serialCmp = aComponentKey.userSerial.compareTo(bComponentKey.userSerial)
            if (serialCmp != 0) return serialCmp
            return aComponentKey.className.compareTo(bComponentKey.className)
        }

        internal fun compareLabels(
            aLabel: String,
            aKey: String,
            aComponentKey: ComponentKey,
            bLabel: String,
            bKey: String,
            bComponentKey: ComponentKey,
            collator: Collator,
        ): Int {
            val pinyinCmp = collator.compare(aKey, bKey)
            if (pinyinCmp != 0) return pinyinCmp
            val labelCollationCmp = collator.compare(aLabel, bLabel)
            if (labelCollationCmp != 0) return labelCollationCmp
            val labelRawCmp = aLabel.compareTo(bLabel)
            if (labelRawCmp != 0) return labelRawCmp
            val pkgCmp = aComponentKey.packageName.compareTo(bComponentKey.packageName)
            if (pkgCmp != 0) return pkgCmp
            val serialCmp = aComponentKey.userSerial.compareTo(bComponentKey.userSerial)
            if (serialCmp != 0) return serialCmp
            return aComponentKey.className.compareTo(bComponentKey.className)
        }

        internal fun compareEntries(
            a: AppEntry,
            aKey: String,
            b: AppEntry,
            bKey: String,
            collator: Collator,
        ): Int {
            return compareLabels(
                aLabel = a.label,
                aKey = aKey,
                aComponentKey = a.key,
                bLabel = b.label,
                bKey = bKey,
                bComponentKey = b.key,
                collator = collator,
            )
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
