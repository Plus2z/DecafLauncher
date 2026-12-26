package dev.decaf.launcher.core.backup

sealed interface JsonNode {
    data object Null : JsonNode
    data class Bool(val value: Boolean) : JsonNode
    data class Num(val raw: String) : JsonNode {
        fun asLong(default: Long = 0L): Long =
            raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong() ?: default

        fun asInt(default: Int = 0): Int =
            raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: default

        fun asFloat(default: Float = 0f): Float =
            raw.toFloatOrNull()?.takeIf { it.isFinite() } ?: default

        fun asDouble(default: Double = 0.0): Double =
            raw.toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
    }

    data class Str(val value: String) : JsonNode
    data class Arr(val items: List<JsonNode>) : JsonNode
    data class Obj(val fields: Map<String, JsonNode>) : JsonNode {
        fun obj(key: String): Obj? = fields[key] as? Obj
        fun arr(key: String): Arr? = fields[key] as? Arr
        fun str(key: String): String? = (fields[key] as? Str)?.value
        fun strOrNull(key: String): String? = when (val n = fields[key]) {
            is Str -> n.value
            else -> null
        }

        fun bool(key: String, default: Boolean): Boolean = (fields[key] as? Bool)?.value ?: default
        fun int(key: String, default: Int): Int = (fields[key] as? Num)?.asInt(default) ?: default
        fun long(key: String, default: Long): Long = (fields[key] as? Num)?.asLong(default) ?: default
        fun longOrNull(key: String): Long? = (fields[key] as? Num)?.raw?.toLongOrNull()
        fun intOrNull(key: String): Int? = (fields[key] as? Num)?.raw?.toIntOrNull()
        fun float(key: String, default: Float): Float = (fields[key] as? Num)?.asFloat(default) ?: default
        fun doubleOrNull(key: String): Double? = (fields[key] as? Num)?.raw?.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}

object LayoutBackupJson {

    fun parse(raw: String): JsonNode? {
        if (raw.isBlank()) return null
        return try {
            val parser = Parser(raw)
            val node = parser.parseValue()
            parser.skipWhitespace()
            if (!parser.isAtEnd) null else node
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun stringify(node: JsonNode, indentStep: Int = 2): String {
        val sb = StringBuilder(256)
        writeNode(sb, node, depth = 0, indentStep = indentStep)
        return sb.toString()
    }

    fun objOf(vararg entries: Pair<String, JsonNode>): JsonNode.Obj {
        val map = LinkedHashMap<String, JsonNode>(entries.size)
        for ((k, v) in entries) {
            map[k] = v
        }
        return JsonNode.Obj(map)
    }

    fun strOrNull(value: String?): JsonNode = if (value == null) JsonNode.Null else JsonNode.Str(value)
    fun intOrNull(value: Int?): JsonNode = if (value == null) JsonNode.Null else JsonNode.Num(value.toString())
    fun longOrNull(value: Long?): JsonNode = if (value == null) JsonNode.Null else JsonNode.Num(value.toString())
    fun doubleOrNull(value: Double?): JsonNode =
        if (value == null || !value.isFinite()) JsonNode.Null else JsonNode.Num(value.toString())

    fun num(value: Int): JsonNode.Num = JsonNode.Num(value.toString())
    fun num(value: Long): JsonNode.Num = JsonNode.Num(value.toString())
    fun num(value: Float): JsonNode.Num = JsonNode.Num(if (value.isFinite()) value.toString() else "0")
    fun bool(value: Boolean): JsonNode.Bool = JsonNode.Bool(value)
    fun str(value: String): JsonNode.Str = JsonNode.Str(value)

    private fun writeNode(
        sb: StringBuilder,
        node: JsonNode,
        depth: Int,
        indentStep: Int,
    ) {
        when (node) {
            JsonNode.Null -> sb.append("null")
            is JsonNode.Bool -> sb.append(if (node.value) "true" else "false")
            is JsonNode.Num -> sb.append(node.raw)
            is JsonNode.Str -> writeEscapedString(sb, node.value)
            is JsonNode.Arr -> {
                if (node.items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append("[\n")
                val childIndent = depth + 1
                node.items.forEachIndexed { idx, item ->
                    appendIndent(sb, childIndent, indentStep)
                    writeNode(sb, item, childIndent, indentStep)
                    if (idx < node.items.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                appendIndent(sb, depth, indentStep)
                sb.append(']')
            }
            is JsonNode.Obj -> {
                if (node.fields.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append("{\n")
                val childIndent = depth + 1
                val entries = node.fields.entries.toList()
                entries.forEachIndexed { idx, (k, v) ->
                    appendIndent(sb, childIndent, indentStep)
                    writeEscapedString(sb, k)
                    sb.append(": ")
                    writeNode(sb, v, childIndent, indentStep)
                    if (idx < entries.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                appendIndent(sb, depth, indentStep)
                sb.append('}')
            }
        }
    }

    private fun appendIndent(sb: StringBuilder, depth: Int, indentStep: Int) {
        repeat(depth * indentStep) { sb.append(' ') }
    }

    private fun writeEscapedString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var pos = 0

        val isAtEnd: Boolean
            get() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        fun parseValue(): JsonNode {
            skipWhitespace()
            if (isAtEnd) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonNode.Str(parseString())
                't' -> parseLiteral("true", JsonNode.Bool(true))
                'f' -> parseLiteral("false", JsonNode.Bool(false))
                'n' -> parseLiteral("null", JsonNode.Null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected token '${src[pos]}' at $pos")
            }
        }

        private fun parseLiteral(literal: String, result: JsonNode): JsonNode {
            if (!src.startsWith(literal, startIndex = pos)) {
                throw IllegalArgumentException("Expected '$literal' at $pos")
            }
            pos += literal.length
            return result
        }

        private fun parseObject(): JsonNode.Obj {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, JsonNode>()
            if (!isAtEnd && src[pos] == '}') {
                pos++
                return JsonNode.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (isAtEnd || src[pos] != '"') {
                    throw IllegalArgumentException("Expected object key string at $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (isAtEnd || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' after key at $pos")
                }
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (isAtEnd) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonNode.Obj(map)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): JsonNode.Arr {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<JsonNode>()
            if (!isAtEnd && src[pos] == ']') {
                pos++
                return JsonNode.Arr(list)
            }
            while (true) {
                list += parseValue()
                skipWhitespace()
                if (isAtEnd) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonNode.Arr(list)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape sequence")
                        val esc = src[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("Incomplete unicode escape at $pos")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode escape '\\u$hex'")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("Unescaped control char in string at $pos")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): JsonNode.Num {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length) throw IllegalArgumentException("Invalid number at $start")
            if (src[pos] == '0') {
                pos++
            } else if (src[pos] in '1'..'9') {
                while (pos < src.length && src[pos] in '0'..'9') pos++
            } else {
                throw IllegalArgumentException("Invalid number at $start")
            }
            if (pos < src.length && src[pos] == '.') {
                pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid fractional number at $start")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid exponent at $start")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            return JsonNode.Num(src.substring(start, pos))
        }
    }
}
