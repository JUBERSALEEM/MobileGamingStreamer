package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L2 minimal JSON reader (no org.json, no desugaring risk, JVM-safe
 * for unit tests): objects, arrays, strings (all escapes incl.
 * `\uXXXX` + surrogate pairs), numbers (kept raw, parsed on demand),
 * true/false/null. Strict: malformed input, trailing garbage, or
 * nesting past [MAX_DEPTH] yields null — providers treat null as a
 * transport failure and retry/back off, never crash.
 */
object JsonLite {
    const val MAX_DEPTH = 32

    sealed interface Value {
        data class Obj(val fields: Map<String, Value>) : Value
        data class Arr(val items: List<Value>) : Value
        data class Str(val text: String) : Value
        data class Num(val raw: String) : Value {
            fun asLong(): Long? = raw.toLongOrNull()
            fun asInt(): Int? = raw.toLongOrNull()?.let {
                if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else null
            }
        }

        data object True : Value
        data object False : Value
        data object Null : Value
    }

    fun parse(text: String): Value? {
        try {
            val reader = Reader(text)
            reader.skipWs()
            val value = reader.readValue(0) ?: return null
            reader.skipWs()
            if (!reader.atEnd()) return null
            return value
        } catch (_: Exception) {
            return null
        }
    }

    /** Field lookup, any value type (null for missing/non-object). */
    fun Value.obj(key: String): Value? = (this as? Value.Obj)?.fields?.get(key)

    fun Value.str(key: String): String? = ((this as? Value.Obj)?.fields?.get(key) as? Value.Str)?.text

    fun Value.num(key: String): Value.Num? = (this as? Value.Obj)?.fields?.get(key) as? Value.Num

    fun Value.arr(key: String): List<Value>? =
        ((this as? Value.Obj)?.fields?.get(key) as? Value.Arr)?.items

    fun Value.bool(key: String): Boolean? = when ((this as? Value.Obj)?.fields?.get(key)) {
        is Value.True -> true
        is Value.False -> false
        else -> null
    }

    private class Reader(val text: String) {
        var pos: Int = 0

        fun atEnd(): Boolean = pos >= text.length

        fun skipWs() {
            while (pos < text.length) {
                when (text[pos]) {
                    ' ', '\t', '\n', '\r' -> pos += 1
                    else -> return
                }
            }
        }

        fun readValue(depth: Int): Value? {
            if (depth > MAX_DEPTH || atEnd()) return null
            return when (text[pos]) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> readString()?.let { Value.Str(it) }
                't' -> readLiteral("true", Value.True)
                'f' -> readLiteral("false", Value.False)
                'n' -> readLiteral("null", Value.Null)
                '-', in '0'..'9' -> readNumber()?.let { Value.Num(it) }
                else -> null
            }
        }

        private fun readObject(depth: Int): Value.Obj? {
            pos += 1 // {
            val fields = mutableMapOf<String, Value>()
            skipWs()
            if (!atEnd() && text[pos] == '}') {
                pos += 1
                return Value.Obj(fields)
            }
            while (true) {
                skipWs()
                if (atEnd() || text[pos] != '"') return null
                val key = readString() ?: return null
                skipWs()
                if (atEnd() || text[pos] != ':') return null
                pos += 1
                skipWs()
                val value = readValue(depth + 1) ?: return null
                fields[key] = value
                skipWs()
                if (atEnd()) return null
                when (text[pos]) {
                    ',' -> pos += 1
                    '}' -> {
                        pos += 1
                        return Value.Obj(fields)
                    }
                    else -> return null
                }
            }
        }

        private fun readArray(depth: Int): Value.Arr? {
            pos += 1 // [
            val items = mutableListOf<Value>()
            skipWs()
            if (!atEnd() && text[pos] == ']') {
                pos += 1
                return Value.Arr(items)
            }
            while (true) {
                skipWs()
                items.add(readValue(depth + 1) ?: return null)
                skipWs()
                if (atEnd()) return null
                when (text[pos]) {
                    ',' -> pos += 1
                    ']' -> {
                        pos += 1
                        return Value.Arr(items)
                    }
                    else -> return null
                }
            }
        }

        private fun readString(): String? {
            pos += 1 // opening quote
            val out = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos]
                when (ch) {
                    '"' -> {
                        pos += 1
                        return out.toString()
                    }
                    '\\' -> {
                        if (pos + 1 >= text.length) return null
                        when (val esc = text[pos + 1]) {
                            '"', '\\', '/' -> {
                                out.append(esc)
                                pos += 2
                            }
                            'b' -> {
                                out.append('\b')
                                pos += 2
                            }
                            'f' -> {
                                out.append('\u000C')
                                pos += 2
                            }
                            'n' -> {
                                out.append('\n')
                                pos += 2
                            }
                            'r' -> {
                                out.append('\r')
                                pos += 2
                            }
                            't' -> {
                                out.append('\t')
                                pos += 2
                            }
                            'u' -> {
                                if (pos + 5 >= text.length) return null
                                val hex = text.substring(pos + 2, pos + 6)
                                val unit = hex.toIntOrNull(16) ?: return null
                                pos += 6
                                // Surrogate pair: combine, else emit raw.
                                if (unit in 0xD800..0xDBFF && pos + 5 < text.length &&
                                    text[pos] == '\\' && text[pos + 1] == 'u'
                                ) {
                                    val low = text.substring(pos + 2, pos + 6).toIntOrNull(16)
                                    if (low != null && low in 0xDC00..0xDFFF) {
                                        val code = 0x10000 + ((unit - 0xD800) shl 10) + (low - 0xDC00)
                                        out.append(Character.toChars(code))
                                        pos += 6
                                    } else {
                                        out.append(unit.toChar())
                                    }
                                } else {
                                    out.append(unit.toChar())
                                }
                            }
                            else -> return null
                        }
                    }
                    else -> {
                        // Raw control chars are illegal in JSON strings.
                        if (ch < ' ') return null
                        out.append(ch)
                        pos += 1
                    }
                }
            }
            return null // Unterminated.
        }

        private fun readLiteral(word: String, value: Value): Value? {
            if (text.startsWith(word, pos)) {
                pos += word.length
                return value
            }
            return null
        }

        private fun readNumber(): String? {
            val start = pos
            if (!atEnd() && text[pos] == '-') pos += 1
            if (atEnd()) return null
            if (text[pos] == '0') {
                pos += 1
            } else if (text[pos] in '1'..'9') {
                while (!atEnd() && text[pos] in '0'..'9') pos += 1
            } else {
                return null
            }
            if (!atEnd() && text[pos] == '.') {
                pos += 1
                if (atEnd() || text[pos] !in '0'..'9') return null
                while (!atEnd() && text[pos] in '0'..'9') pos += 1
            }
            if (!atEnd() && (text[pos] == 'e' || text[pos] == 'E')) {
                pos += 1
                if (!atEnd() && (text[pos] == '+' || text[pos] == '-')) pos += 1
                if (atEnd() || text[pos] !in '0'..'9') return null
                while (!atEnd() && text[pos] in '0'..'9') pos += 1
            }
            return text.substring(start, pos)
        }
    }
}
