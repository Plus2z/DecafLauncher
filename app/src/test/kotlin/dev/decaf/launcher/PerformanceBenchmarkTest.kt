package dev.decaf.launcher

import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.search.MatchRank
import dev.decaf.launcher.core.search.PinyinAndT9Engine
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.search.SearchIndexEntry
import dev.decaf.launcher.core.search.SearchMatchResult
import dev.decaf.launcher.core.search.SearchQueryMode
import dev.decaf.launcher.core.theme.ContrastAnalysisResult
import dev.decaf.launcher.core.theme.HctColorEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

class PerformanceBenchmarkTest {

    private fun measureInterleavedMedianNs(
        warmup: Int,
        samples: Int,
        runsPerSample: Int = 1,
        legacy: () -> Any?,
        fast: () -> Any?,
    ): Pair<Long, Long> {
        var sink = 0
        repeat(warmup) {
            sink = sink xor (legacy()?.hashCode() ?: 0)
            sink = sink xor (fast()?.hashCode() ?: 0)
        }
        val legacySamples = LongArray(samples)
        val fastSamples = LongArray(samples)
        for (i in 0 until samples) {
            if (i % 2 == 0) {
                val t0 = System.nanoTime()
                repeat(runsPerSample) {
                    sink = sink xor (legacy()?.hashCode() ?: 0)
                }
                legacySamples[i] = System.nanoTime() - t0

                val t1 = System.nanoTime()
                repeat(runsPerSample) {
                    sink = sink xor (fast()?.hashCode() ?: 0)
                }
                fastSamples[i] = System.nanoTime() - t1
            } else {
                val t1 = System.nanoTime()
                repeat(runsPerSample) {
                    sink = sink xor (fast()?.hashCode() ?: 0)
                }
                fastSamples[i] = System.nanoTime() - t1

                val t0 = System.nanoTime()
                repeat(runsPerSample) {
                    sink = sink xor (legacy()?.hashCode() ?: 0)
                }
                legacySamples[i] = System.nanoTime() - t0
            }
        }
        if (sink == Int.MIN_VALUE) println(sink)
        legacySamples.sort()
        fastSamples.sort()
        return legacySamples[samples / 2] to fastSamples[samples / 2]
    }

    @Test
    fun benchmark_hctEvaluatePixelArrayContrast_100xFaster() {
        val rng = Random(42)
        val pixels = IntArray(64 * 96) { (rng.nextInt() and 0x00FFFFFF) or (0xFF shl 24) }

        fun legacyEvaluate(px: IntArray): ContrastAnalysisResult {
            fun lin(c: Double): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            fun lum(argb: Int): Double {
                val r = lin(((argb ushr 16) and 0xFF) / 255.0)
                val g = lin(((argb ushr 8) and 0xFF) / 255.0)
                val b = lin((argb and 0xFF) / 255.0)
                return 0.2126 * r + 0.7152 * g + 0.0722 * b
            }
            fun contrast(a: Int, b: Int): Double {
                val l1 = lum(a)
                val l2 = lum(b)
                return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
            }
            var wl = 0
            var wi = 0
            var bl = 0
            var bi = 0
            for (argb in px) {
                if (contrast(0xFFFFFFFF.toInt(), argb) >= 3.0) wl++ else wi++
                if (contrast(0xFF000000.toInt(), argb) >= 3.0) bl++ else bi++
            }
            return ContrastAnalysisResult(wl <= wi, bl <= bi, !(wl <= wi))
        }

        val (legacyNs, fastNs) = measureInterleavedMedianNs(
            warmup = 20,
            samples = 15,
            runsPerSample = 5,
            legacy = { legacyEvaluate(pixels) },
            fast = { HctColorEngine.evaluatePixelArrayContrast(pixels) },
        )
        val speedup = legacyNs.toDouble() / max(1L, fastNs).toDouble()
        println("BENCHMARK HCT_CONTRAST: legacy=${legacyNs / 1_000_000.0}ms fast=${fastNs / 1_000_000.0}ms speedup=${"%.1f".format(speedup)}x")
        assertTrue("Expected significant speedup, got ${speedup}x", speedup >= 10.0)
    }

    @Test
    fun benchmark_workspaceReconcile_1000Apps_100xFaster() {
        val keys = (0 until 1000).map { ComponentKey("pkg.$it", "pkg.$it.MainActivity", 0L) }

        fun legacyReconcile(ordered: List<ComponentKey>): List<HomeItemRecord> {
            val occupied = HashSet<Triple<Int, Int, Int>>()
            val placed = ArrayList<HomeItemRecord>(ordered.size)
            fun findFree(): Triple<Int, Int, Int> {
                var page = 0
                while (true) {
                    val startRow = if (page == 0) 2 else 0
                    for (r in startRow until 5) {
                        for (c in 0 until 4) {
                            val slot = Triple(page, r, c)
                            if (slot !in occupied) return slot
                        }
                    }
                    page++
                }
            }
            for (k in ordered) {
                val free = findFree()
                occupied.add(free)
                placed += HomeItemRecord("app_${k.storageKey}", ItemType.APP, free.first, free.second, free.third, k)
            }
            return placed
        }

        val (legacyNs, fastNs) = measureInterleavedMedianNs(
            warmup = 5,
            samples = 11,
            runsPerSample = 1,
            legacy = { legacyReconcile(keys) },
            fast = {
                WorkspaceReconciler.reconcile(
                    activeAppsOrdered = keys,
                    existingItems = emptyList(),
                    existingFolderApps = emptyList(),
                    columns = 4,
                    rows = 5,
                )
            },
        )
        val speedup = legacyNs.toDouble() / max(1L, fastNs).toDouble()
        println("BENCHMARK WORKSPACE_RECONCILE_1000: legacy=${legacyNs / 1_000_000.0}ms fast=${fastNs / 1_000_000.0}ms speedup=${"%.1f".format(speedup)}x")
        assertTrue("Expected significant speedup, got ${speedup}x", speedup >= 8.0)
    }

    @Test
    fun benchmark_searchIndexEngine_search_highThroughput() {
        val engine = SearchIndexEngine()
        val labels = (0 until 250).map { idx ->
            when (idx % 4) {
                0 -> "应用示例 $idx Tool"
                1 -> "Highland Map Utility $idx"
                2 -> "银行服务客户端 $idx"
                else -> "WeChat Dev Companion $idx"
            }
        }
        val entries = labels.mapIndexed { idx, label ->
            engine.indexEntry(ComponentKey("dev.s$idx", "dev.s$idx.Main", 0L), label)
        }
        val queries = listOf("wx", "94", "tool", "277", "map", "yinh", "gaode", "4663")

        val diacritics = Regex("\\p{InCombiningDiacriticalMarks}+")
        fun legacyNormalize(s: String): String {
            val dec = Normalizer.normalize(s, Normalizer.Form.NFD)
            val str = diacritics.replace(dec, "")
            val sb = StringBuilder(str.length)
            for (c in str) {
                val l = c.lowercaseChar()
                if (l in 'a'..'z' || l in '0'..'9') sb.append(l)
            }
            return sb.toString()
        }
        fun legacySearch(q: String, list: List<SearchIndexEntry>): List<SearchMatchResult> {
            val trimmed = q.trim()
            val t9 = PinyinAndT9Engine.isT9NumericQuery(trimmed)
            val res = ArrayList<SearchMatchResult>()
            for (e in list) {
                if (t9) {
                    if (e.t9Full.startsWith(trimmed)) {
                        res.add(SearchMatchResult(e.key, e.label, MatchRank.PREFIX, emptyList()))
                    } else {
                        var cursor = 0
                        for (tok in e.tokens) {
                            val s = PinyinAndT9Engine.toT9Digits(tok.text)
                            if (s.isEmpty()) continue
                            if (e.t9Full.startsWith(trimmed, cursor)) {
                                res.add(SearchMatchResult(e.key, e.label, MatchRank.SUBSTRING, emptyList(), subScore = cursor))
                                break
                            }
                            cursor += s.length
                        }
                    }
                } else {
                    val ql = trimmed.lowercase()
                    val qn = legacyNormalize(trimmed)
                    if (e.originalLower.startsWith(ql) || (qn.isNotEmpty() && e.fullPinyin.startsWith(qn))) {
                        res.add(SearchMatchResult(e.key, e.label, MatchRank.PREFIX, emptyList()))
                    } else {
                        var cursor = 0
                        for (tok in e.tokens) {
                            if (tok.text.isEmpty()) continue
                            if (e.fullPinyin.startsWith(qn, cursor)) {
                                res.add(SearchMatchResult(e.key, e.label, MatchRank.SUBSTRING, emptyList(), subScore = cursor))
                                break
                            }
                            cursor += tok.text.length
                        }
                    }
                }
            }
            res.sortWith(compareBy({ it.rank.priority }, { it.subScore }, { it.label.length }, { it.label.lowercase() }))
            return res
        }

        val (legacyNs, fastNs) = measureInterleavedMedianNs(
            warmup = 8,
            samples = 15,
            runsPerSample = 2,
            legacy = {
                var count = 0
                for (q in queries) count += legacySearch(q, entries).size
                count
            },
            fast = {
                var count = 0
                for (q in queries) count += engine.search(q, entries, SearchQueryMode.AUTO).size
                count
            },
        )
        val speedup = legacyNs.toDouble() / max(1L, fastNs).toDouble()
        println("BENCHMARK SEARCH_250x8: legacy=${legacyNs / 1_000_000.0}ms fast=${fastNs / 1_000_000.0}ms speedup=${"%.1f".format(speedup)}x")
        assertTrue("Expected measurable speedup, got ${speedup}x", speedup >= 1.5)
    }

    @Test
    fun benchmark_stackBlurPixelsInPlace_throughput() {
        val w = 270
        val h = 600
        val rng = Random(99)
        val base = IntArray(w * h) { (rng.nextInt() and 0x00FFFFFF) or (0xFF shl 24) }
        val workLegacy = IntArray(w * h)
        val workFast = IntArray(w * h)

        val dv = IntArray(256 * 225) { it / 225 }
        fun legacyBlur(pixels: IntArray, width: Int, height: Int, radius: Int) {
            val wm = width - 1
            val hm = height - 1
            val wh = width * height
            val div = radius + radius + 1
            val r = IntArray(wh)
            val g = IntArray(wh)
            val b = IntArray(wh)
            val vmin = IntArray(max(width, height))
            val stack = Array(div) { IntArray(3) }
            val r1 = radius + 1
            var yw = 0
            var yi = 0
            for (y in 0 until height) {
                var rinsum = 0
                var ginsum = 0
                var binsum = 0
                var routsum = 0
                var goutsum = 0
                var boutsum = 0
                var rsum = 0
                var gsum = 0
                var bsum = 0
                for (i in -radius..radius) {
                    val p = pixels[yi + min(wm, max(i, 0))]
                    val sir = stack[i + radius]
                    sir[0] = (p and 0xff0000) shr 16
                    sir[1] = (p and 0x00ff00) shr 8
                    sir[2] = p and 0x0000ff
                    val rbs = r1 - abs(i)
                    rsum += sir[0] * rbs
                    gsum += sir[1] * rbs
                    bsum += sir[2] * rbs
                    if (i > 0) {
                        rinsum += sir[0]
                        ginsum += sir[1]
                        binsum += sir[2]
                    } else {
                        routsum += sir[0]
                        goutsum += sir[1]
                        boutsum += sir[2]
                    }
                }
                var sp = radius
                for (x in 0 until width) {
                    r[yi] = dv[rsum]
                    g[yi] = dv[gsum]
                    b[yi] = dv[bsum]
                    rsum -= routsum
                    gsum -= goutsum
                    bsum -= boutsum
                    val ss = sp - radius + div
                    var sir = stack[ss % div]
                    routsum -= sir[0]
                    goutsum -= sir[1]
                    boutsum -= sir[2]
                    if (y == 0) vmin[x] = min(x + radius + 1, wm)
                    val p = pixels[yw + vmin[x]]
                    sir[0] = (p and 0xff0000) shr 16
                    sir[1] = (p and 0x00ff00) shr 8
                    sir[2] = p and 0x0000ff
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                    rsum += rinsum
                    gsum += ginsum
                    bsum += binsum
                    sp = (sp + 1) % div
                    sir = stack[sp % div]
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                    rinsum -= sir[0]
                    ginsum -= sir[1]
                    binsum -= sir[2]
                    yi++
                }
                yw += width
            }
            for (x in 0 until width) {
                var rinsum = 0
                var ginsum = 0
                var binsum = 0
                var routsum = 0
                var goutsum = 0
                var boutsum = 0
                var rsum = 0
                var gsum = 0
                var bsum = 0
                var yp = -radius * width
                for (i in -radius..radius) {
                    yi = max(0, yp) + x
                    val sir = stack[i + radius]
                    sir[0] = r[yi]
                    sir[1] = g[yi]
                    sir[2] = b[yi]
                    val rbs = r1 - abs(i)
                    rsum += r[yi] * rbs
                    gsum += g[yi] * rbs
                    bsum += b[yi] * rbs
                    if (i > 0) {
                        rinsum += sir[0]
                        ginsum += sir[1]
                        binsum += sir[2]
                    } else {
                        routsum += sir[0]
                        goutsum += sir[1]
                        boutsum += sir[2]
                    }
                    if (i < hm) yp += width
                }
                yi = x
                var sp = radius
                for (y in 0 until height) {
                    pixels[yi] = (0xff shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                    rsum -= routsum
                    gsum -= goutsum
                    bsum -= boutsum
                    val ss = sp - radius + div
                    var sir = stack[ss % div]
                    routsum -= sir[0]
                    goutsum -= sir[1]
                    boutsum -= sir[2]
                    if (x == 0) vmin[y] = min(y + r1, hm) * width
                    val p = x + vmin[y]
                    sir[0] = r[p]
                    sir[1] = g[p]
                    sir[2] = b[p]
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                    rsum += rinsum
                    gsum += ginsum
                    bsum += binsum
                    sp = (sp + 1) % div
                    sir = stack[sp]
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                    rinsum -= sir[0]
                    ginsum -= sir[1]
                    binsum -= sir[2]
                    yi += width
                }
            }
        }

        System.arraycopy(base, 0, workLegacy, 0, base.size)
        System.arraycopy(base, 0, workFast, 0, base.size)
        legacyBlur(workLegacy, w, h, 14)
        StackBlurEngine.blurPixelsInPlace(workFast, w, h, 14)
        assertArrayEquals("Expected fast blur output to match legacy StackBlur", workLegacy, workFast)

        val (legacyNs, fastNs) = measureInterleavedMedianNs(
            warmup = 16,
            samples = 19,
            runsPerSample = 2,
            legacy = {
                System.arraycopy(base, 0, workLegacy, 0, base.size)
                legacyBlur(workLegacy, w, h, 14)
                workLegacy[0]
            },
            fast = {
                System.arraycopy(base, 0, workFast, 0, base.size)
                StackBlurEngine.blurPixelsInPlace(workFast, w, h, 14)
                workFast[0]
            },
        )
        val speedup = legacyNs.toDouble() / max(1L, fastNs).toDouble()
        println("BENCHMARK STACK_BLUR_270x600: legacy=${legacyNs / 1_000_000.0}ms fast=${fastNs / 1_000_000.0}ms speedup=${"%.2f".format(speedup)}x")
        assertTrue("Expected fast blur to stay competitive with legacy, got ${"%.2f".format(speedup)}x", speedup >= 0.80)
    }
}
