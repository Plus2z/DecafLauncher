package dev.decaf.launcher.core.search

import android.os.Build
import androidx.annotation.RequiresApi
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

object PinyinAndT9Engine {

    data class PinyinToken(
        val text: String,
        val sourceStart: Int,
        val sourceEnd: Int,
        val isHan: Boolean,
    ) {
        val initial: Char?
            get() = text.firstOrNull()
    }

    data class PinyinConversionResult(
        val original: String,
        val originalLower: String,
        val tokens: List<PinyinToken>,
        val fullPinyin: String,
        val initials: String,
        val t9Full: String,
        val t9Initials: String,
    )

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    private val icuCharCache = ConcurrentHashMap<Char, String>()

    private val icuTransliterator: Any? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                IcuHelper.createTransliterator()
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private val LETTER_T9_LUT = CharArray(128) { idx ->
        val c = idx.toChar().lowercaseChar()
        when (c) {
            'a', 'b', 'c' -> '2'
            'd', 'e', 'f' -> '3'
            'g', 'h', 'i' -> '4'
            'j', 'k', 'l' -> '5'
            'm', 'n', 'o' -> '6'
            'p', 'q', 'r', 's' -> '7'
            't', 'u', 'v' -> '8'
            'w', 'x', 'y', 'z' -> '9'
            else -> '\u0000'
        }
    }

    private val CHAR_T9_LUT = CharArray(128) { idx ->
        val c = idx.toChar()
        if (c in '0'..'9') c else LETTER_T9_LUT[idx]
    }

    fun letterToT9Digit(ch: Char): Char? {
        val code = ch.code
        if (code < 128) {
            val mapped = LETTER_T9_LUT[code]
            return if (mapped == '\u0000') null else mapped
        }
        return null
    }

    fun charToT9Digit(ch: Char): Char? {
        val code = ch.code
        if (code < 128) {
            val mapped = CHAR_T9_LUT[code]
            return if (mapped == '\u0000') null else mapped
        }
        return null
    }

    fun t9KeyLetters(digit: Char): String = when (digit) {
        '2' -> "ABC"
        '3' -> "DEF"
        '4' -> "GHI"
        '5' -> "JKL"
        '6' -> "MNO"
        '7' -> "PQRS"
        '8' -> "TUV"
        '9' -> "WXYZ"
        else -> ""
    }

    fun toT9Digits(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (i in input.indices) {
            val code = input[i].code
            if (code < 128) {
                val digit = CHAR_T9_LUT[code]
                if (digit != '\u0000') sb.append(digit)
            }
        }
        return sb.toString()
    }

    fun isT9NumericQuery(query: String): Boolean {
        if (query.isEmpty()) return false
        for (i in query.indices) {
            val ch = query[i]
            if (ch < '0' || ch > '9') return false
        }
        return true
    }

    fun normalizeAscii(input: String): String {
        if (input.isEmpty()) return ""
        var pureAscii = true
        for (i in input.indices) {
            if (input[i].code >= 128) {
                pureAscii = false
                break
            }
        }
        if (pureAscii) {
            val sb = StringBuilder(input.length)
            for (i in input.indices) {
                var c = input[i]
                if (c in 'A'..'Z') c = (c.code + 32).toChar()
                if (c in 'a'..'z' || c in '0'..'9') {
                    sb.append(c)
                }
            }
            return sb.toString()
        }
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = DIACRITICS_REGEX.replace(decomposed, "")
        val sb = StringBuilder(stripped.length)
        for (i in stripped.indices) {
            val lower = stripped[i].lowercaseChar()
            if (lower in 'a'..'z' || lower in '0'..'9') {
                sb.append(lower)
            }
        }
        return sb.toString()
    }

    fun toPinyin(input: String): String = convert(input).fullPinyin

    fun toPinyinInitials(input: String): String = convert(input).initials

    fun convert(input: String): PinyinConversionResult {
        if (input.isEmpty()) {
            return PinyinConversionResult(
                original = "",
                originalLower = "",
                tokens = emptyList(),
                fullPinyin = "",
                initials = "",
                t9Full = "",
                t9Initials = "",
            )
        }

        val tokens = ArrayList<PinyinToken>(input.length)
        val n = input.length
        var i = 0

        while (i < n) {
            val ch = input[i]
            if (isHanChar(ch)) {
                val matchedPhrase = matchPolyphonePhrase(input, i)
                if (matchedPhrase != null) {
                    val (phrase, syllables) = matchedPhrase
                    for (k in syllables.indices) {
                        tokens.add(
                            PinyinToken(
                                text = syllables[k],
                                sourceStart = i + k,
                                sourceEnd = i + k + 1,
                                isHan = true,
                            ),
                        )
                    }
                    i += phrase.length
                } else {

                    var runEnd = i + 1
                    while (runEnd < n && isHanChar(input[runEnd]) && matchPolyphonePhrase(input, runEnd) == null) {
                        runEnd++
                    }
                    val runText = input.substring(i, runEnd)
                    val syllables = transliterateHanRun(runText)
                    for (k in syllables.indices) {
                        tokens.add(
                            PinyinToken(
                                text = syllables[k],
                                sourceStart = i + k,
                                sourceEnd = i + k + 1,
                                isHan = true,
                            ),
                        )
                    }
                    i = runEnd
                }
            } else if (isWordChar(ch)) {
                val wordStart = i
                i = advanceWordTokenEnd(input, i)
                val rawSlice = input.substring(wordStart, i)
                val normalized = normalizeAscii(rawSlice)
                if (normalized.isNotEmpty()) {
                    tokens.add(
                        PinyinToken(
                            text = normalized,
                            sourceStart = wordStart,
                            sourceEnd = i,
                            isHan = false,
                        ),
                    )
                }
            } else {
                i++
            }
        }

        val fullBuilder = StringBuilder(tokens.size * 4)
        val initialsBuilder = StringBuilder(tokens.size)
        val t9FullBuilder = StringBuilder(tokens.size * 4)
        val t9InitialsBuilder = StringBuilder(tokens.size)

        for (token in tokens) {
            val t9Token = toT9Digits(token.text)
            if (t9Token.isNotEmpty()) {
                fullBuilder.append(token.text)
                t9FullBuilder.append(t9Token)
                token.initial?.let { initCh ->
                    initialsBuilder.append(initCh)
                    charToT9Digit(initCh)?.let { t9InitialsBuilder.append(it) }
                }
            } else if (!token.isHan) {
                fullBuilder.append(token.text)
            }
        }

        return PinyinConversionResult(
            original = input,
            originalLower = input.lowercase(),
            tokens = tokens,
            fullPinyin = fullBuilder.toString(),
            initials = initialsBuilder.toString(),
            t9Full = t9FullBuilder.toString(),
            t9Initials = t9InitialsBuilder.toString(),
        )
    }

    private fun isHanChar(ch: Char): Boolean {
        return ch in '\u4E00'..'\u9FFF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch in '\uF900'..'\uFAFF'
    }

    private fun isWordChar(ch: Char): Boolean {
        return ch.isLetterOrDigit() && !isHanChar(ch)
    }

    private fun advanceWordTokenEnd(input: String, start: Int): Int {
        val n = input.length
        var idx = start
        val firstIsDigit = input[idx].isDigit()
        idx++
        while (idx < n) {
            val curr = input[idx]
            if (!isWordChar(curr)) break
            val currIsDigit = curr.isDigit()
            if (currIsDigit != firstIsDigit) break

            if (!firstIsDigit) {
                val prev = input[idx - 1]
                val nextIsLower = idx + 1 < n && input[idx + 1].isLowerCase()
                if (curr.isUpperCase() && (prev.isLowerCase() || (prev.isUpperCase() && nextIsLower))) {
                    break
                }
            }
            idx++
        }
        return idx
    }

    private fun matchPolyphonePhrase(input: String, index: Int): Pair<String, List<String>>? {
        if (input[index] !in POLYPHONE_FIRST_CHARS) return null
        val maxLen = min(MAX_PHRASE_LENGTH, input.length - index)
        for (len in maxLen downTo 2) {
            val sub = input.substring(index, index + len)
            val syllables = POLYPHONE_PHRASES[sub]
            if (syllables != null && syllables.size == len) {
                return sub to syllables
            }
        }
        return null
    }

    private fun transliterateHanRun(run: String): List<String> {
        val transliterator = icuTransliterator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && transliterator != null) {
            val raw = try {
                IcuHelper.transliterate(transliterator, run)
            } catch (_: Throwable) {
                ""
            }
            if (raw.isNotEmpty()) {
                val parts = raw.trim()
                    .split(WHITESPACE_REGEX)
                    .map { normalizeAscii(it) }
                    .filter { it.isNotEmpty() }
                if (parts.size == run.length) {
                    return parts
                }
            }
            return run.map { ch ->
                icuCharCache.getOrPut(ch) {
                    val single = try {
                        normalizeAscii(IcuHelper.transliterate(transliterator, ch.toString()))
                    } catch (_: Throwable) {
                        ""
                    }
                    single.ifEmpty { FALLBACK_HAN_PINYIN[ch] ?: ch.toString() }
                }
            }
        }

        return run.map { ch ->
            FALLBACK_HAN_PINYIN[ch] ?: ch.toString()
        }
    }

    private val WHITESPACE_REGEX = Regex("\\s+")

    @RequiresApi(Build.VERSION_CODES.Q)
    private object IcuHelper {
        fun createTransliterator(): android.icu.text.Transliterator =
            android.icu.text.Transliterator.getInstance("Han-Latin; Latin-ASCII")

        fun transliterate(transliterator: Any, text: String): String =
            (transliterator as android.icu.text.Transliterator).transliterate(text)
    }

    private val POLYPHONE_PHRASES: Map<String, List<String>> = mapOf(

        "银行" to listOf("yin", "hang"),
        "银行卡" to listOf("yin", "hang", "ka"),
        "行业" to listOf("hang", "ye"),
        "行动" to listOf("xing", "dong"),
        "步行" to listOf("bu", "xing"),
        "自行车" to listOf("zi", "xing", "che"),
        "重庆" to listOf("chong", "qing"),
        "重要" to listOf("zhong", "yao"),
        "重量" to listOf("zhong", "liang"),
        "重新" to listOf("chong", "xin"),
        "重复" to listOf("chong", "fu"),
        "音乐" to listOf("yin", "yue"),
        "乐器" to listOf("yue", "qi"),
        "乐谱" to listOf("yue", "pu"),
        "快乐" to listOf("kuai", "le"),
        "长城" to listOf("chang", "cheng"),
        "长度" to listOf("chang", "du"),
        "成长" to listOf("cheng", "zhang"),
        "长大" to listOf("zhang", "da"),
        "调整" to listOf("tiao", "zheng"),
        "空调" to listOf("kong", "tiao"),
        "调查" to listOf("diao", "cha"),
        "调度" to listOf("diao", "du"),
        "收藏" to listOf("shou", "cang"),
        "西藏" to listOf("xi", "zang"),
        "传输" to listOf("chuan", "shu"),
        "传奇" to listOf("chuan", "qi"),
        "自传" to listOf("zi", "zhuan"),
        "校园" to listOf("xiao", "yuan"),
        "校准" to listOf("jiao", "zhun"),
        "数字" to listOf("shu", "zi"),
        "数据" to listOf("shu", "ju"),
        "数学" to listOf("shu", "xue"),
        "便利" to listOf("bian", "li"),
        "便宜" to listOf("pian", "yi"),
        "出差" to listOf("chu", "chai"),
        "差异" to listOf("cha", "yi"),
        "订单" to listOf("ding", "dan"),
        "账单" to listOf("zhang", "dan"),
        "单于" to listOf("chan", "yu"),
        "解决" to listOf("jie", "jue"),
        "解压" to listOf("jie", "ya"),
        "省钱" to listOf("sheng", "qian"),
        "反省" to listOf("fan", "xing"),
        "参考" to listOf("can", "kao"),
        "人参" to listOf("ren", "shen"),
        "曾经" to listOf("ceng", "jing"),
        "着陆" to listOf("zhuo", "lu"),
        "朝阳" to listOf("chao", "yang"),
        "朝代" to listOf("chao", "dai"),
        "会计" to listOf("kuai", "ji"),
        "会议" to listOf("hui", "yi"),
        "下载" to listOf("xia", "zai"),
        "承载" to listOf("cheng", "zai"),
        "记载" to listOf("ji", "zai"),
        "支付宝" to listOf("zhi", "fu", "bao"),
        "微信" to listOf("wei", "xin"),
        "抖音" to listOf("dou", "yin"),
        "高德" to listOf("gao", "de"),
        "高德地图" to listOf("gao", "de", "di", "tu"),
        "淘宝" to listOf("tao", "bao"),
        "美团" to listOf("mei", "tuan"),
        "小红书" to listOf("xiao", "hong", "shu"),
        "哔哩哔哩" to listOf("bi", "li", "bi", "li"),
        "相机" to listOf("xiang", "ji"),
        "设置" to listOf("she", "zhi"),
        "浏览器" to listOf("liu", "lan", "qi"),
        "计算器" to listOf("ji", "suan", "qi"),
        "备忘录" to listOf("bei", "wang", "lu"),
        "应用商店" to listOf("ying", "yong", "shang", "dian"),
        "联系人" to listOf("lian", "xi", "ren"),
        "手电筒" to listOf("shou", "dian", "tong"),
        "指南针" to listOf("zhi", "nan", "zhen"),
        "倒计时" to listOf("dao", "ji", "shi"),
        "和平" to listOf("he", "ping"),
        "暖和" to listOf("nuan", "huo"),
        "绿地" to listOf("lv", "di"),
        "绿化" to listOf("lv", "hua"),
        "宿舍" to listOf("su", "she"),
        "星宿" to listOf("xing", "xiu"),
        "薄荷" to listOf("bo", "he"),
        "模型" to listOf("mo", "xing"),
        "模样" to listOf("mu", "yang"),
        "角色" to listOf("jue", "se"),
        "角落" to listOf("jiao", "luo"),
        "秘书" to listOf("mi", "shu"),
        "秘鲁" to listOf("bi", "lu"),
        "称呼" to listOf("cheng", "hu"),
        "对称" to listOf("dui", "chen"),
        "系统" to listOf("xi", "tong"),
        "联系" to listOf("lian", "xi"),
    )

    private val MAX_PHRASE_LENGTH: Int = POLYPHONE_PHRASES.keys.maxOf { it.length }
    private val POLYPHONE_FIRST_CHARS: Set<Char> = POLYPHONE_PHRASES.keys.mapTo(HashSet()) { it[0] }

    private val FALLBACK_HAN_PINYIN: Map<Char, String> = mapOf(

        '应' to "ying", '用' to "yong", '商' to "shang", '店' to "dian",
        '设' to "she", '置' to "zhi", '相' to "xiang", '机' to "ji",
        '册' to "ce", '照' to "zhao", '片' to "pian", '图' to "tu",
        '库' to "ku", '电' to "dian", '话' to "hua", '短' to "duan",
        '信' to "xin", '息' to "xi", '日' to "ri", '历' to "li",
        '时' to "shi", '钟' to "zhong", '闹' to "nao", '秒' to "miao",
        '表' to "biao", '计' to "ji", '算' to "suan", '器' to "qi",
        '浏' to "liu", '览' to "lan", '文' to "wen", '件' to "jian",
        '管' to "guan", '理' to "li", '天' to "tian", '气' to "qi",
        '地' to "di", '导' to "dao", '航' to "hang", '录' to "lu",
        '音' to "yin", '笔' to "bi", '记' to "ji", '备' to "bei",
        '忘' to "wang", '健' to "jian", '康' to "kang", '运' to "yun",
        '动' to "dong", '钱' to "qian", '包' to "bao", '卡' to "ka",
        '翻' to "fan", '译' to "yi", '阅' to "yue", '读' to "du",
        '视' to "shi", '频' to "pin", '新' to "xin", '闻' to "wen",
        '邮' to "you", '箱' to "xiang", '指' to "zhi", '南' to "nan",
        '针' to "zhen", '手' to "shou", '筒' to "tong", '联' to "lian",
        '系' to "xi", '人' to "ren", '下' to "xia", '载' to "zai",
        '搜' to "sou", '索' to "suo", '游' to "you", '戏' to "xi",
        '购' to "gou", '物' to "wu", '出' to "chu", '行' to "xing",
        '美' to "mei", '食' to "shi", '酒' to "jiu", '火' to "huo",
        '车' to "che", '票' to "piao", '快' to "kuai", '递' to "di",
        '证' to "zheng", '券' to "quan", '保' to "bao", '险' to "xian",
        '工' to "gong", '作' to "zuo", '学' to "xue", '习' to "xi",
        '扫' to "sao", '描' to "miao", '截' to "jie", '桌' to "zhuo",
        '面' to "mian", '主' to "zhu", '题' to "ti", '壁' to "bi",
        '纸' to "zhi", '安' to "an", '全' to "quan", '清' to "qing",
        '家' to "jia", '密' to "mi", '码' to "ma", '蓝' to "lan",
        '牙' to "ya", '无' to "wu", '线' to "xian", '网' to "wang",
        '络' to "luo", '热' to "re", '点' to "dian", '飞' to "fei",
        '亮' to "liang", '度' to "du", '量' to "liang", '振' to "zhen",
        '字' to "zi", '体' to "ti", '语' to "yu", '言' to "yan",
        '更' to "geng", '关' to "guan", '于' to "yu", '帮' to "bang",
        '助' to "zhu", '反' to "fan", '馈' to "kui", '账' to "zhang",
        '户' to "hu", '同' to "tong", '步' to "bu", '份' to "fen",
        '恢' to "hui", '复' to "fu", '隐' to "yin", '私' to "si",
        '权' to "quan", '限' to "xian", '定' to "ding", '位' to "wei",
        '存' to "cun", '储' to "chu", '池' to "chi", '流' to "liu",
        '费' to "fei", '公' to "gong", '交' to "jiao", '铁' to "tie",
        '打' to "da", '外' to "wai", '卖' to "mai", '影' to "ying",
        '演' to "yan", '直' to "zhi", '播' to "bo", '社' to "she",
        '区' to "qu", '论' to "lun", '坛' to "tan", '博' to "bo",
        '客' to "ke", '聊' to "liao", '通' to "tong", '会' to "hui",
        '议' to "yi", '档' to "dang", '格' to "ge", '示' to "shi",
        '云' to "yun", '盘' to "pan", '智' to "zhi", '能' to "neng",
        '居' to "ju", '遥' to "yao", '控' to "kong", '空' to "kong",
        '调' to "tiao", '耳' to "er", '载' to "zai", '路' to "lu",
        '况' to "kuang", '违' to "wei", '章' to "zhang", '加' to "jia",
        '油' to "you", '充' to "chong", '停' to "ting", '单' to "dan",
        '财' to "cai", '基' to "ji", '金' to "jin", '股' to "gu",
        '汇' to "hui", '款' to "kuan", '转' to "zhuan", '收' to "shou",
        '付' to "fu", '会' to "hui", '员' to "yuan", '优' to "you",
        '惠' to "hui", '折' to "zhe", '扣' to "kou", '拼' to "pin",
        '团' to "tuan", '二' to "er", '生' to "sheng", '鲜' to "xian",
        '买' to "mai", '菜' to "cai", '医' to "yi", '药' to "yao",
        '挂' to "gua", '号' to "hao", '问' to "wen", '诊' to "zhen",
        '跑' to "pao", '骑' to "qi", '身' to "shen", '睡' to "shui",
        '眠' to "mian", '冥' to "ming", '想' to "xiang", '词' to "ci",
        '典' to "dian", '背' to "bei", '课' to "ke", '程' to "cheng",
        '考' to "kao", '试' to "shi", '小' to "xiao", '说' to "shuo",
        '漫' to "man", '画' to "hua", '听' to "ting", '书' to "shu",
        '台' to "tai", '歌' to "ge", '剪' to "jian", '辑' to "ji",
        '修' to "xiu", '滤' to "lv", '镜' to "jing", '颜' to "yan",
        '锁' to "suo", '屏' to "ping", '组' to "zu", '率' to "lv",
        '尺' to "chi", '子' to "zi", '水' to "shui", '平' to "ping",
        '仪' to "yi", '放' to "fang", '大' to "da", '维' to "wei",
        '条' to "tiao", '形' to "xing", '打' to "da", '印' to "yin",
        '投' to "tou", '传' to "chuan", '输' to "shu", '互' to "hu",
        '克' to "ke", '隆' to "long", '换' to "huan", '远' to "yuan",
        '开' to "kai", '发' to "fa", '终' to "zhong", '端' to "duan",
        '测' to "ce", '性' to "xing", '监' to "jian", '日' to "ri",
        '志' to "zhi", '代' to "dai",

        '银' to "yin", '重' to "zhong", '庆' to "qing", '乐' to "le",
        '长' to "chang", '城' to "cheng", '宝' to "bao", '微' to "wei",
        '抖' to "dou", '高' to "gao", '德' to "de", '淘' to "tao",
        '红' to "hong", '哔' to "bi", '哩' to "li", '支' to "zhi",
        '招' to "zhao", '中' to "zhong", '国' to "guo", '北' to "bei",
        '京' to "jing", '上' to "shang", '海' to "hai", '广' to "guang",
        '州' to "zhou", '深' to "shen", '圳' to "zhen", '杭' to "hang",
        '成' to "cheng", '都' to "du", '武' to "wu", '汉' to "han",
        '西' to "xi", '南' to "nan", '东' to "dong", '天' to "tian",
        '津' to "jin", '苏' to "su", '宁' to "ning", '波' to "bo",
        '青' to "qing", '岛' to "dao", '大' to "da", '连' to "lian",
        '厦' to "xia", '门' to "men", '福' to "fu", '建' to "jian",
        '百' to "bai", '万' to "wan", '千' to "qian", '一' to "yi",
        '三' to "san", '四' to "si", '五' to "wu", '六' to "liu",
        '七' to "qi", '八' to "ba", '九' to "jiu", '十' to "shi",
        '零' to "ling", '星' to "xing", '期' to "qi", '年' to "nian",
        '月' to "yue", '早' to "zao", '晚' to "wan", '好' to "hao",
        '朋' to "peng", '友' to "you", '爱' to "ai", '心' to "xin",
        '光' to "guang", '明' to "ming", '白' to "bai", '黑' to "hei",
        '灰' to "hui", '绿' to "lv", '黄' to "huang", '紫' to "zi",
        '粉' to "fen", '橙' to "cheng", '棕' to "zong", '花' to "hua",
        '草' to "cao", '树' to "shu", '木' to "mu", '山' to "shan",
        '河' to "he", '湖' to "hu", '江' to "jiang", '风' to "feng",
        '雨' to "yu", '雪' to "xue", '阳' to "yang", '春' to "chun",
        '夏' to "xia", '秋' to "qiu", '冬' to "dong", '实' to "shi",
        '验' to "yan", '室' to "shi", '极' to "ji", '简' to "jian",
        '启' to "qi", '创' to "chuang", '意' to "yi", '清' to "qing",
        '爽' to "shuang", '便' to "bian", '捷' to "jie", '查' to "cha",
        '找' to "zhao", '看' to "kan", '着' to "zhe", '数' to "shu",
        '据' to "ju", '校' to "xiao", '准' to "zhun", '藏' to "cang",
        '业' to "ye", '差' to "cha", '省' to "sheng", '参' to "can",
        '曾' to "ceng", '朝' to "chao", '解' to "jie", '和' to "he",
        '倒' to "dao", '器' to "qi", '整' to "zheng", '个' to "ge",
        '我' to "wo", '你' to "ni", '他' to "ta", '她' to "ta",
        '它' to "ta", '们' to "men", '的' to "de", '是' to "shi",
        '在' to "zai", '有' to "you", '不' to "bu", '了' to "le",
        '最' to "zui", '近' to "jin", '常' to "chang", '部' to "bu",
        '边' to "bian", '里' to "li", '外' to "wai", '内' to "nei",
        '前' to "qian", '后' to "hou", '左' to "zuo", '右' to "you",
        '中' to "zhong", '间' to "jian", '总' to "zong", '共' to "gong",
    )
}
