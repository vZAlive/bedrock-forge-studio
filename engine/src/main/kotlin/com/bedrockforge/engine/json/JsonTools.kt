package com.bedrockforge.engine.json

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSyntaxException

data class JsonLocation(val line: Int, val column: Int, val message: String)

/**
 * Strict RFC-8259 JSON syntax checker that reports line and column of failures.
 * Gson's lenient parser accepts trailing commas, comments and unquoted keys;
 * Minecraft rejects those, so validation must be strict.
 */
object StrictJson {
    fun check(input: String): JsonLocation? {
        val p = Parser(input)
        return try {
            p.skipWs()
            p.value()
            p.skipWs()
            if (p.pos < input.length) p.error("Unexpected trailing content")
            null
        } catch (e: ParseFailure) {
            JsonLocation(e.line, e.column, e.message ?: "Invalid JSON")
        }
    }

    fun parseOrNull(input: String): JsonElement? {
        if (check(input) != null) return null
        return try {
            JsonParser.parseString(input)
        } catch (_: JsonSyntaxException) {
            null
        }
    }

    private class ParseFailure(line: Int, column: Int, message: String) : Exception(message) {
        val line = line
        val column = column
    }

    private class Parser(private val s: String) {
        var pos = 0
        private var line = 1
        private var col = 1

        private fun advance(): Char {
            val c = s[pos++]
            if (c == '\n') { line++; col = 1 } else col++
            return c
        }

        fun error(message: String): Nothing = throw ParseFailure(line, col, message)

        fun skipWs() {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t' || s[pos] == '\r' || s[pos] == '\n')) advance()
        }

        private fun expect(c: Char) {
            if (pos >= s.length || s[pos] != c) error("Expected '$c'")
            advance()
        }

        fun value() {
            if (pos >= s.length) error("Unexpected end of JSON")
            when (s[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                '-', in '0'..'9' -> number()
                else -> error("Unexpected character '${s[pos]}'")
            }
        }

        private fun literal(word: String) {
            for (c in word) {
                if (pos >= s.length || s[pos] != c) error("Invalid literal, expected '$word'")
                advance()
            }
        }

        private fun number() {
            val start = pos
            if (pos < s.length && s[pos] == '-') advance()
            if (pos >= s.length) error("Incomplete number")
            if (s[pos] == '0') {
                advance()
                if (pos < s.length && s[pos].isDigit()) error("Leading zeros are not allowed in JSON numbers")
            } else if (s[pos] in '1'..'9') {
                while (pos < s.length && s[pos].isDigit()) advance()
            } else error("Invalid number")
            if (pos < s.length && s[pos] == '.') {
                advance()
                if (pos >= s.length || !s[pos].isDigit()) error("Expected digit after decimal point")
                while (pos < s.length && s[pos].isDigit()) advance()
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                advance()
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) advance()
                if (pos >= s.length || !s[pos].isDigit()) error("Expected digit in exponent")
                while (pos < s.length && s[pos].isDigit()) advance()
            }
            if (pos == start) error("Invalid number")
        }

        private fun str() {
            expect('"')
            while (pos < s.length) {
                val c = advance()
                when {
                    c == '"' -> return
                    c == '\\' -> {
                        if (pos >= s.length) error("Unterminated escape sequence")
                        when (advance()) {
                            '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> {}
                            'u' -> {
                                repeat(4) {
                                    if (pos >= s.length || s[pos] !in ('0'..'9') + ('a'..'f') + ('A'..'F')) error("Invalid unicode escape")
                                    advance()
                                }
                            }
                            else -> error("Invalid escape sequence")
                        }
                    }
                    c.code < 0x20 -> error("Unescaped control character in string")
                }
            }
            error("Unterminated string")
        }

        private fun obj() {
            expect('{')
            skipWs()
            if (pos < s.length && s[pos] == '}') { advance(); return }
            while (true) {
                skipWs()
                if (pos >= s.length || s[pos] != '"') error("Expected object key in quotes")
                str()
                skipWs()
                expect(':')
                skipWs()
                value()
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    advance()
                    skipWs()
                    if (pos < s.length && s[pos] == '}') error("Trailing comma in object")
                    continue
                }
                expect('}')
                return
            }
        }

        private fun arr() {
            expect('[')
            skipWs()
            if (pos < s.length && s[pos] == ']') { advance(); return }
            while (true) {
                skipWs()
                value()
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    advance()
                    skipWs()
                    if (pos < s.length && s[pos] == ']') error("Trailing comma in array")
                    continue
                }
                expect(']')
                return
            }
        }
    }
}

object JsonHelpers {
    fun string(obj: JsonObject?, key: String): String? =
        obj?.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    fun number(obj: JsonObject?, key: String): Double? =
        obj?.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble

    fun bool(obj: JsonObject?, key: String): Boolean? =
        obj?.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

    fun obj(obj: JsonObject?, key: String): JsonObject? =
        obj?.get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    fun array(obj: JsonObject?, key: String): JsonArray? =
        obj?.get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    fun versionArray(element: JsonElement?): List<Int>? {
        if (element == null || !element.isJsonArray) return null
        val arr = element.asJsonArray
        if (arr.size() != 3) return null
        return arr.mapNotNull {
            if (it.isJsonPrimitive && it.asJsonPrimitive.isNumber) it.asInt else return null
        }.takeIf { it.size == 3 }
    }

    fun versionString(element: JsonElement?): List<Int>? {
        if (element == null || !element.isJsonPrimitive || !element.asJsonPrimitive.isString) return null
        return MinecraftVersionParser.parse(element.asString)
    }

    fun formatVersion(element: JsonElement?): Int? {
        if (element == null || !element.isJsonPrimitive) return null
        val p = element.asJsonPrimitive
        return if (p.isNumber) p.asInt else p.asString.toIntOrNull()
    }
}

object MinecraftVersionParser {
    fun parse(text: String): List<Int>? {
        val parts = text.trim().split(".")
        if (parts.size != 3) return null
        return parts.map { it.toIntOrNull() ?: return null }.takeIf { it.all { n -> n >= 0 } }
    }
}

fun JsonObject.getStringOrDefault(key: String, default: String): String =
    JsonHelpers.string(this, key) ?: default

fun JsonElement.asVersionList(): List<Int>? =
    JsonHelpers.versionArray(this) ?: JsonHelpers.versionString(this)
