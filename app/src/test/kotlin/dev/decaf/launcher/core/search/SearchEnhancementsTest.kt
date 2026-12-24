package dev.decaf.launcher.core.search

import android.os.UserHandle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.feed.ContactEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe
import java.util.Locale

class SearchEnhancementsTest {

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
    fun `T9 query with zero digit matches numeric app names`() {
        val engine = SearchIndexEngine()
        val trainApp = appEntry("com.railway.12306", "铁路12306")
        val zeroApp = appEntry("com.example.zero", "007助手")
        val entries = engine.buildIndex(listOf(trainApp, zeroApp))

        assertTrue(PinyinAndT9Engine.isT9NumericQuery("0"))
        assertTrue(PinyinAndT9Engine.isT9NumericQuery("12306"))

        val zeroHits = engine.search("0", entries, SearchQueryMode.T9)
        assertEquals(listOf("007助手", "铁路12306"), zeroHits.map { it.label })

        val trainHits = engine.search("12306", entries, SearchQueryMode.T9)
        assertEquals(listOf("铁路12306"), trainHits.map { it.label })
    }

    @Test
    fun `contact phone matching normalizes spaces hyphens parentheses and country prefix`() {
        assertTrue(matchesContactPhone("138-0013-8000", "13800138000"))
        assertTrue(matchesContactPhone("+86 138 0013 8000", "13800138000"))
        assertTrue(matchesContactPhone("+86 (138) 0013-8000", "+86 138"))
        assertTrue(matchesContactPhone("138-0013-8000", "138 0013"))
        assertTrue(matchesContactPhone("010.8888.9999", "01088889999"))
        assertFalse(matchesContactPhone("138-0013-8000", "abc"))
        assertFalse(matchesContactPhone("138-0013-8000", "   "))
        assertFalse(matchesContactPhone("138-0013-8000", "---"))
        assertFalse(matchesContactPhone(null, "13800138000"))
    }

    @Test
    fun `IME search action prioritizes apps then contacts then online web search`() {
        val wechat = appEntry("com.tencent.mm", "微信")
        val appsMap = mapOf(wechat.key to wechat)
        val contact = ContactEntry(
            id = 42L,
            displayName = "张三",
            phoneNumber = "138-0013-8000",
            lookupUri = "content://com.android.contacts/contacts/lookup/42",
        )
        val contactsById = mapOf("42" to contact)
        val appHit = SearchMatchResult(
            key = wechat.key,
            label = wechat.label,
            rank = MatchRank.PREFIX,
            highlightRanges = emptyList(),
            app = wechat,
        )
        val contactHit = SearchMatchResult(
            key = ComponentKey("contact", "42", 0L),
            label = contact.displayName,
            rank = MatchRank.SUBSTRING,
            highlightRanges = emptyList(),
        )

        val appAction = resolveImeSearchAction(
            query = "13800138000",
            searchResults = listOf(appHit),
            contactResults = listOf(contactHit),
            appsMap = appsMap,
            contactsById = contactsById,
        )
        assertEquals(ImeSearchAction.LaunchApp(wechat), appAction)

        val contactAction = resolveImeSearchAction(
            query = "13800138000",
            searchResults = emptyList(),
            contactResults = listOf(contactHit),
            appsMap = appsMap,
            contactsById = contactsById,
        )
        assertEquals(ImeSearchAction.OpenContact(contact), contactAction)

        val webAction = resolveImeSearchAction(
            query = "weather",
            searchResults = emptyList(),
            contactResults = emptyList(),
            appsMap = appsMap,
            contactsById = contactsById,
        )
        assertEquals(ImeSearchAction.OnlineWebSearch("weather"), webAction)

        val noneAction = resolveImeSearchAction(
            query = "   ",
            searchResults = emptyList(),
            contactResults = emptyList(),
            appsMap = appsMap,
            contactsById = contactsById,
        )
        assertEquals(ImeSearchAction.None, noneAction)
    }

    @Test
    fun `switching to T9 clears incompatible non numeric query and keeps digits`() {
        assertEquals("", sanitizeQueryForKeyboardMode("wx", SearchKeyboardMode.T9))
        assertEquals("", sanitizeQueryForKeyboardMode("微信", SearchKeyboardMode.T9))
        assertEquals("", sanitizeQueryForKeyboardMode("138-0013", SearchKeyboardMode.T9))
        assertEquals("13800138000", sanitizeQueryForKeyboardMode("13800138000", SearchKeyboardMode.T9))
        assertEquals("94", sanitizeQueryForKeyboardMode("94", SearchKeyboardMode.FULL_KEYBOARD))
        assertEquals("wx", sanitizeQueryForKeyboardMode("wx", SearchKeyboardMode.FULL_KEYBOARD))
    }

    @Test
    fun `sortAppsByPinyin orders Chinese and English labels by Pinyin with deterministic tie breakers`() {
        val apps = listOf(
            appEntry("com.eg.android.AlipayGphone", "支付宝"),
            appEntry("com.tencent.mm", "微信", userSerial = 10L),
            appEntry("com.autonavi.minimap", "高德地图"),
            appEntry("com.taobao.taobao", "淘宝"),
            appEntry("com.ss.android.ugc.aweme", "抖音"),
            appEntry("tv.danmaku.bili", "哔哩哔哩"),
            appEntry("com.android.chrome", "Chrome"),
            appEntry("com.tencent.mm", "微信", userSerial = 0L),
            appEntry("com.example.notes.b", "Notes"),
            appEntry("com.example.notes.a", "Notes"),
        )

        val sorted = sortAppsByPinyin(apps, Locale.CHINA)

        assertEquals(
            listOf(
                "哔哩哔哩:tv.danmaku.bili:0",
                "Chrome:com.android.chrome:0",
                "抖音:com.ss.android.ugc.aweme:0",
                "高德地图:com.autonavi.minimap:0",
                "Notes:com.example.notes.a:0",
                "Notes:com.example.notes.b:0",
                "淘宝:com.taobao.taobao:0",
                "微信:com.tencent.mm:0",
                "微信:com.tencent.mm:10",
                "支付宝:com.eg.android.AlipayGphone:0",
            ),
            sorted.map { "${it.label}:${it.key.packageName}:${it.key.userSerial}" },
        )

        val engine = SearchIndexEngine()
        val indexed = engine.buildIndex(apps)
        assertEquals(
            sorted.map { "${it.label}:${it.key.packageName}:${it.key.userSerial}" },
            indexed.map { "${it.label}:${it.key.packageName}:${it.key.userSerial}" },
        )
    }
}
