package dev.decaf.launcher.core.search

import dev.decaf.launcher.core.data.apps.ComponentKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexEngineTest {

    private fun key(id: String) = ComponentKey("pkg.$id", "pkg.$id.MainActivity", 0L)

    @Test
    fun `ITU E161 letter to T9 digit mapping covers full alphabet`() {
        val expected = mapOf(
            '2' to "abc",
            '3' to "def",
            '4' to "ghi",
            '5' to "jkl",
            '6' to "mno",
            '7' to "pqrs",
            '8' to "tuv",
            '9' to "wxyz",
        )
        for ((digit, letters) in expected) {
            for (ch in letters) {
                assertEquals(digit, PinyinAndT9Engine.letterToT9Digit(ch))
                assertEquals(digit, PinyinAndT9Engine.letterToT9Digit(ch.uppercaseChar()))
            }
        }
        assertEquals("22233344455566677778889999", PinyinAndT9Engine.toT9Digits("abcdefghijklmnopqrstuvwxyz"))
        assertEquals("12306", PinyinAndT9Engine.toT9Digits("12306"))
        assertNull(PinyinAndT9Engine.letterToT9Digit('1'))
        assertNull(PinyinAndT9Engine.letterToT9Digit(' '))
    }

    @Test
    fun `polyphone overrides and common Chinese app conversions resolve accurately`() {
        val bank = PinyinAndT9Engine.convert("银行")
        assertEquals("yinhang", bank.fullPinyin)
        assertEquals("yh", bank.initials)
        assertEquals("9464264", bank.t9Full)
        assertEquals("94", bank.t9Initials)

        assertEquals("chongqing", PinyinAndT9Engine.toPinyin("重庆"))
        assertEquals("cq", PinyinAndT9Engine.toPinyinInitials("重庆"))

        assertEquals("yinyue", PinyinAndT9Engine.toPinyin("音乐"))
        assertEquals("yy", PinyinAndT9Engine.toPinyinInitials("音乐"))

        assertEquals("changcheng", PinyinAndT9Engine.toPinyin("长城"))
        assertEquals("cc", PinyinAndT9Engine.toPinyinInitials("长城"))

        assertEquals("zhifubao", PinyinAndT9Engine.toPinyin("支付宝"))
        assertEquals("zfb", PinyinAndT9Engine.toPinyinInitials("支付宝"))

        assertEquals("weixin", PinyinAndT9Engine.toPinyin("微信"))
        assertEquals("douyin", PinyinAndT9Engine.toPinyin("抖音"))
        assertEquals("gaode", PinyinAndT9Engine.toPinyin("高德"))
        assertEquals("taobao", PinyinAndT9Engine.toPinyin("淘宝"))
        assertEquals("meituan", PinyinAndT9Engine.toPinyin("美团"))
        assertEquals("xiaohongshu", PinyinAndT9Engine.toPinyin("小红书"))
        assertEquals("bilibili", PinyinAndT9Engine.toPinyin("哔哩哔哩"))
        assertEquals("blbl", PinyinAndT9Engine.toPinyinInitials("哔哩哔哩"))

        val mixed = PinyinAndT9Engine.convert("WeChat 微信")
        assertEquals("wechatweixin", mixed.fullPinyin)
        assertEquals("wcwx", mixed.initials)
    }

    @Test
    fun `text search enforces prefix over initials over substring ranking`() {
        val engine = SearchIndexEngine()
        val entries = listOf(
            engine.indexEntry(key("sub"), "Cab"),
            engine.indexEntry(key("init"), "App Beta"),
            engine.indexEntry(key("pref"), "Abc"),
        )

        val results = engine.search("ab", entries, SearchQueryMode.TEXT)
        assertEquals(listOf("Abc", "App Beta", "Cab"), results.map { it.label })
        assertEquals(MatchRank.PREFIX, results[0].rank)
        assertEquals(MatchRank.INITIALS, results[1].rank)
        assertEquals(MatchRank.SUBSTRING, results[2].rank)
    }

    @Test
    fun `T9 numeric search enforces prefix over initials over substring ranking`() {
        val engine = SearchIndexEngine()

        val entries = listOf(
            engine.indexEntry(key("sub"), "My Helper"),
            engine.indexEntry(key("init"), "Yoda Helper"),
            engine.indexEntry(key("pref"), "银行"),
        )

        val results = engine.search("94", entries, SearchQueryMode.T9)
        assertEquals(listOf("银行", "Yoda Helper", "My Helper"), results.map { it.label })
        assertEquals(MatchRank.PREFIX, results[0].rank)
        assertEquals(MatchRank.INITIALS, results[1].rank)
        assertEquals(MatchRank.SUBSTRING, results[2].rank)
    }

    @Test
    fun `highlight ranges align accurately across original, pinyin, initials, and T9 queries`() {
        val engine = SearchIndexEngine()
        val entries = listOf(
            engine.indexEntry(key("bank"), "银行家"),
            engine.indexEntry(key("gc"), "Google Chrome"),
            engine.indexEntry(key("wx"), "WeChat 微信"),
            engine.indexEntry(key("amap"), "高德地图"),
        )

        val pinyinPrefix = engine.search("yinh", entries, SearchQueryMode.TEXT)
            .first { it.label == "银行家" }
        assertEquals(MatchRank.PREFIX, pinyinPrefix.rank)
        assertEquals(listOf(0..1), pinyinPrefix.highlightRanges)

        val pinyinInitials = engine.search("yh", entries, SearchQueryMode.TEXT)
            .first { it.label == "银行家" }
        assertEquals(MatchRank.INITIALS, pinyinInitials.rank)
        assertEquals(listOf(0..1), pinyinInitials.highlightRanges)

        val latinInitials = engine.search("gc", entries, SearchQueryMode.TEXT)
            .first { it.label == "Google Chrome" }
        assertEquals(MatchRank.INITIALS, latinInitials.rank)
        assertEquals(listOf(0..0, 7..7), latinInitials.highlightRanges)

        val t9Word = engine.search("247", entries, SearchQueryMode.T9)
            .first { it.label == "Google Chrome" }
        assertEquals(MatchRank.SUBSTRING, t9Word.rank)
        assertEquals(listOf(7..9), t9Word.highlightRanges)

        val t9ChineseInit = engine.search("4338", entries, SearchQueryMode.T9)
            .first { it.label == "高德地图" }
        assertEquals(MatchRank.INITIALS, t9ChineseInit.rank)
        assertEquals(listOf(0..3), t9ChineseInit.highlightRanges)

        val hanSub = engine.search("微信", entries, SearchQueryMode.TEXT)
            .first { it.label == "WeChat 微信" }
        assertEquals(MatchRank.SUBSTRING, hanSub.rank)
        assertEquals(listOf(7..8), hanSub.highlightRanges)
    }

    @Test
    fun `recent app history and keyboard mode persistence maintain order and deduplication`() {
        val store = InMemorySearchPersistenceStore()
        val engine = SearchIndexEngine(persistenceStore = store, maxRecentHistory = 3)

        val k1 = key("one")
        val k2 = key("two")
        val k3 = key("three")
        val k4 = key("four")

        engine.recordRecentApp(k1)
        engine.recordRecentApp(k2)
        engine.recordRecentApp(k3)
        engine.recordRecentApp(k2)
        assertEquals(listOf(k2, k3, k1), engine.recentAppKeys.value)

        engine.recordRecentApp(k4)
        assertEquals(listOf(k4, k2, k3), engine.recentAppKeys.value)

        engine.pruneUninstalledRecentApps(setOf(k4, k3))
        assertEquals(listOf(k4, k3), engine.recentAppKeys.value)

        engine.setPreferredKeyboardMode(SearchKeyboardMode.FULL_KEYBOARD)
        assertEquals(SearchKeyboardMode.FULL_KEYBOARD, store.loadKeyboardMode())

        val parsed = SharedPreferencesSearchPersistenceStore.parseStorageKey(k2.storageKey)
        assertEquals(k2, parsed)
        assertTrue(store.loadRecentKeys() == listOf(k4, k3))
    }

    @Test
    fun `recently launched app outranks non-recent peer within same rank and subScore while preserving tier precedence`() {
        val engine = SearchIndexEngine()
        val keyAlpha = key("alpha")
        val keyAlmanac = key("almanac")
        val keyAppLab = key("applab")
        val keyMalware = key("malware")

        val entries = listOf(
            engine.indexEntry(keyAlpha, "Alpha"),
            engine.indexEntry(keyAlmanac, "Almanac"),
            engine.indexEntry(keyAppLab, "App Lab"),
            engine.indexEntry(keyMalware, "Malware"),
        )

        val beforeRecency = engine.search("al", entries, SearchQueryMode.TEXT)
        assertEquals(listOf("Alpha", "Almanac", "App Lab", "Malware"), beforeRecency.map { it.label })

        engine.recordRecentApp(keyAlmanac)
        engine.recordRecentApp(keyAppLab)
        engine.recordRecentApp(keyMalware)

        val afterRecency = engine.search("al", entries, SearchQueryMode.TEXT)
        assertEquals(listOf("Almanac", "Alpha", "App Lab", "Malware"), afterRecency.map { it.label })
        assertEquals(MatchRank.PREFIX, afterRecency[0].rank)
        assertEquals(MatchRank.PREFIX, afterRecency[1].rank)
        assertEquals(MatchRank.INITIALS, afterRecency[2].rank)
        assertEquals(MatchRank.SUBSTRING, afterRecency[3].rank)

        engine.recordRecentApp(keyAlpha)
        val reordered = engine.search("al", entries, SearchQueryMode.TEXT)
        assertEquals(listOf("Alpha", "Almanac", "App Lab", "Malware"), reordered.map { it.label })

        val t9KeyWechat = key("wechat")
        val t9KeyWeibo = key("weibo")
        val t9Entries = listOf(
            engine.indexEntry(t9KeyWeibo, "微博"),
            engine.indexEntry(t9KeyWechat, "微信"),
        )
        assertEquals(listOf("微博", "微信"), engine.search("9", t9Entries, SearchQueryMode.T9).map { it.label })

        engine.recordRecentApp(t9KeyWechat)
        assertEquals(listOf("微信", "微博"), engine.search("9", t9Entries, SearchQueryMode.T9).map { it.label })

        engine.clearRecentApps()
        assertEquals(listOf("微博", "微信"), engine.search("9", t9Entries, SearchQueryMode.T9).map { it.label })
    }

    @Test
    fun `tied Chinese labels sort in Pinyin order matching AppLabelComparator`() {
        val engine = SearchIndexEngine()
        val wechat = engine.indexEntry(key("wechat"), "微信")
        val weibo = engine.indexEntry(key("weibo"), "微博")
        val meituan = engine.indexEntry(key("meituan"), "美团")
        val taobao = engine.indexEntry(key("taobao"), "淘宝")

        assertEquals(AppLabelComparator.collationKeyForLabel("微信"), wechat.collationKey)
        assertEquals(AppLabelComparator.collationKeyForLabel("微博"), weibo.collationKey)

        val textTied = engine.search("w", listOf(wechat, weibo), SearchQueryMode.TEXT)
        assertEquals(listOf("微博", "微信"), textTied.map { it.label })

        val hanPrefixTied = engine.search("微", listOf(wechat, weibo), SearchQueryMode.TEXT)
        assertEquals(listOf("微博", "微信"), hanPrefixTied.map { it.label })

        val t9Tied = engine.search("9", listOf(wechat, weibo), SearchQueryMode.T9)
        assertEquals(listOf("微博", "微信"), t9Tied.map { it.label })

        val entries = listOf(taobao, wechat, meituan, weibo)
        val sortedBySearchEngine = engine.search("a", listOf(
            engine.indexEntry(key("c1"), "淘宝A"),
            engine.indexEntry(key("c2"), "美团A"),
        ), SearchQueryMode.TEXT)
        assertEquals(listOf("美团A", "淘宝A"), sortedBySearchEngine.map { it.label })
        assertTrue(entries.all { it.collationKey.isNotEmpty() })
    }
}
