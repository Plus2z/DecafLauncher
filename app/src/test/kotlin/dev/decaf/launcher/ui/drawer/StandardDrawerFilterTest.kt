package dev.decaf.launcher.ui.drawer

import android.os.UserHandle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.search.sortAppsByPinyin
import org.junit.Assert.assertEquals
import org.junit.Test
import sun.misc.Unsafe
import java.util.Locale

class StandardDrawerFilterTest {

    private fun testUserHandle(): UserHandle {
        val field = Unsafe::class.java.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null) as Unsafe
        return unsafe.allocateInstance(UserHandle::class.java) as UserHandle
    }

    private fun appEntry(
        pkg: String,
        label: String,
        userSerial: Long = 0L,
        isWork: Boolean = userSerial != 0L,
    ): AppEntry {
        return AppEntry(
            key = ComponentKey(pkg, "$pkg.MainActivity", userSerial),
            label = label,
            userHandle = testUserHandle(),
            isWorkOrManagedProfile = isWork,
        )
    }

    @Test
    fun `drawer search matches Chinese apps by Pinyin initials and full Pinyin via SearchIndexEngine`() {
        val engine = SearchIndexEngine()
        val rawApps = listOf(
            appEntry("com.eg.android.AlipayGphone", "支付宝"),
            appEntry("com.tencent.mm", "微信"),
            appEntry("com.autonavi.minimap", "高德地图"),
            appEntry("com.taobao.taobao", "淘宝"),
        )
        val sortedApps = sortAppsByPinyin(rawApps, Locale.CHINA)
        val appsMap = sortedApps.associateBy { it.key }
        val indexEntries = engine.buildIndex(sortedApps)

        val wxResults = filterStandardDrawerApps(
            allApps = sortedApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = false,
            selectedTab = DrawerProfileTab.PERSONAL,
            searchQuery = "wx",
            searchIndexEngine = engine,
        )
        assertEquals(listOf("微信"), wxResults.map { it.label })

        val zfbResults = filterStandardDrawerApps(
            allApps = sortedApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = false,
            selectedTab = DrawerProfileTab.PERSONAL,
            searchQuery = "zfb",
            searchIndexEngine = engine,
        )
        assertEquals(listOf("支付宝"), zfbResults.map { it.label })

        val fullPinyinResults = filterStandardDrawerApps(
            allApps = sortedApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = false,
            selectedTab = DrawerProfileTab.PERSONAL,
            searchQuery = "gaode",
            searchIndexEngine = engine,
        )
        assertEquals(listOf("高德地图"), fullPinyinResults.map { it.label })
    }

    @Test
    fun `drawer search isolates personal and work profile tabs`() {
        val engine = SearchIndexEngine()
        val personalWeChat = appEntry("com.tencent.mm", "微信", userSerial = 0L, isWork = false)
        val workWeChat = appEntry("com.tencent.mm", "微信", userSerial = 10L, isWork = true)
        val workAlipay = appEntry("com.eg.android.AlipayGphone", "支付宝", userSerial = 10L, isWork = true)
        val sortedApps = sortAppsByPinyin(listOf(personalWeChat, workWeChat, workAlipay), Locale.CHINA)
        val appsMap = sortedApps.associateBy { it.key }
        val indexEntries = engine.buildIndex(sortedApps)

        val personalHits = filterStandardDrawerApps(
            allApps = sortedApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = true,
            selectedTab = DrawerProfileTab.PERSONAL,
            searchQuery = "wx",
            searchIndexEngine = engine,
        )
        assertEquals(listOf(0L), personalHits.map { it.key.userSerial })

        val workHits = filterStandardDrawerApps(
            allApps = sortedApps,
            indexEntries = indexEntries,
            appsMap = appsMap,
            hasWorkProfileApps = true,
            selectedTab = DrawerProfileTab.WORK,
            searchQuery = "wx",
            searchIndexEngine = engine,
        )
        assertEquals(listOf(10L), workHits.map { it.key.userSerial })
    }
}
