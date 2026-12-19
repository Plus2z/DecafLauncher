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
}
