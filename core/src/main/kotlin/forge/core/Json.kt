package forge.core

class JsonException(message: String, val line: Int, val column: Int) :
    Exception("$message (line $line, column $column)")

/**
 * Small JSON reader/writer. Objects are LinkedHashMap, arrays are MutableList.
 * Bedrock accepts // and block comments, so the reader does too.
 */
object Json {
    private const val MAX_DEPTH = 64

    fun parse(text: String): Any? {
        val r = Reader(text.removePrefix("\uFEFF"))
        val v = r.value(0)
        r.skip()
        if (!r.end()) r.fail("Unexpected content after JSON value")
        return v
    }

    fun parseObject(text: String): LinkedHashMap<String, Any?> =
        asObject(parse(text)) ?: throw JsonException("Top level must be an object", 1, 1)

    @Suppress("UNCHECKED_CAST")
    fun asObject(v: Any?): LinkedHashMap<String, Any?>? = v as? LinkedHashMap<String, Any?>

    @Suppress("UNCHECKED_CAST")
    fun asList(v: Any?): MutableList<Any?>? = v as? MutableList<Any?>

    fun write(v: Any?): String = StringBuilder().also { write(it, v, 0) }.toString()

    private fun write(out: StringBuilder, v: Any?, indent: Int) {
        val pad = "  ".repeat(indent + 1)
        val close = "  ".repeat(indent)
        when (v) {
            null -> out.append("null")
            is String -> quote(out, v)
            is Boolean, is Int, is Long -> out.append(v.toString())
            is Double -> {
                require(!v.isNaN() && !v.isInfinite()) { "JSON cannot hold $v" }
                out.append(v.toString())
            }
            is Map<*, *> -> if (v.isEmpty()) out.append("{}") else {
                out.append("{\n")
                v.entries.forEachIndexed { i, e ->
                    if (i > 0) out.append(",\n")
                    out.append(pad)
                    quote(out, e.key as String)
                    out.append(": ")
                    write(out, e.value, indent + 1)
                }
                out.append('\n').append(close).append('}')
            }
            is List<*> -> if (v.isEmpty()) out.append("[]") else {
                out.append("[\n")
                v.forEachIndexed { i, e ->
                    if (i > 0) out.append(",\n")
                    out.append(pad)
                    write(out, e, indent + 1)
                }
                out.append('\n').append(close).append(']')
            }
            else -> error("Unsupported JSON type ${v::class}")
        }
    }

    private fun quote(out: StringBuilder, s: String) {
        out.append('"')
        for (c in s) when (c) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
        }
        out.append('"')
    }

    private class Reader(val s: String) {
        var i = 0
        fun end() = i >= s.length

        fun fail(message: String): Nothing {
            val before = s.substring(0, minOf(i, s.length))
            throw JsonException(message, before.count { it == '\n' } + 1, before.length - before.lastIndexOf('\n'))
        }

        fun skip() {
            while (!end()) {
                if (s[i] in " \t\r\n") i++
                else if (s.startsWith("//", i)) {
                    while (!end() && s[i] != '\n') i++
                } else if (s.startsWith("/*", i)) {
                    val e = s.indexOf("*/", i + 2)
                    if (e < 0) fail("Unclosed comment")
                    i = e + 2
                } else return
            }
        }

        fun value(depth: Int): Any? {
            if (depth > MAX_DEPTH) fail("JSON nested too deeply")
            skip()
            if (end()) fail("Unexpected end of file")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> string()
                else -> literal()
            }
        }

        fun obj(depth: Int): LinkedHashMap<String, Any?> {
            i++
            val map = LinkedHashMap<String, Any?>()
            skip()
            if (!end() && s[i] == '}') { i++; return map }
            while (true) {
                skip()
                if (end() || s[i] != '"') fail("Expected a property name")
                val key = string()
                skip()
                expect(':')
                if (map.containsKey(key)) fail("Duplicate key \"$key\"")
                map[key] = value(depth + 1)
                skip()
                if (!end() && s[i] == ',') { i++; continue }
                expect('}')
                return map
            }
        }

        fun arr(depth: Int): MutableList<Any?> {
            i++
            val list = mutableListOf<Any?>()
            skip()
            if (!end() && s[i] == ']') { i++; return list }
            while (true) {
                list.add(value(depth + 1))
                skip()
                if (!end() && s[i] == ',') { i++; continue }
                expect(']')
                return list
            }
        }

        fun expect(c: Char) {
            if (end() || s[i] != c) fail("Expected '$c'")
            i++
        }

        fun string(): String {
            i++
            val b = StringBuilder()
            while (true) {
                if (end()) fail("Unclosed string")
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c < ' ') fail("Control character in string")
                if (c != '\\') { b.append(c); continue }
                if (end()) fail("Unclosed string")
                when (val e = s[i++]) {
                    '"', '\\', '/' -> b.append(e)
                    'n' -> b.append('\n')
                    't' -> b.append('\t')
                    'r' -> b.append('\r')
                    'b' -> b.append('\b')
                    'f' -> b.append('\u000C')
                    'u' -> {
                        if (i + 4 > s.length) fail("Bad unicode escape")
                        val code = s.substring(i, i + 4).toIntOrNull(16) ?: fail("Bad unicode escape")
                        b.append(code.toChar())
                        i += 4
                    }
                    else -> fail("Bad escape \\$e")
                }
            }
        }

        fun literal(): Any? {
            val start = i
            while (!end() && s[i] !in ",]} \t\r\n/") i++
            val t = s.substring(start, i)
            when (t) {
                "true" -> return true
                "false" -> return false
                "null" -> return null
            }
            if (NUMBER.matches(t)) {
                if (t.none { it in ".eE" }) t.toLongOrNull()?.let { return it }
                return t.toDouble()
            }
            i = start
            fail("Invalid value")
        }
    }

    private val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
}
