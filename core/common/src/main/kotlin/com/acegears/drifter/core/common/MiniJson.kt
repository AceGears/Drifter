package com.acegears.drifter.core.common

class MiniJsonException(message: String) : Exception(message)

/**
 * A small JSON reader and writer for Drifter's own files (projects, export requests). Values
 * are plain Kotlin: `Map<String, Any?>`, `List<Any?>`, `String`, `Long` for whole numbers,
 * `Double` for the rest, `Boolean` and `null`. It exists so the pure modules need no library.
 */
object MiniJson {
    private const val MAX_DEPTH = 64

    fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    /** Parses one JSON value. Anything after it other than white space is an error. */
    fun parse(text: String): Any? {
        val reader = Reader(text)
        val value = reader.value(0)
        reader.skipSpace()
        if (!reader.atEnd()) throw MiniJsonException("Unexpected text after the value at ${reader.position}")
        return value
    }

    private fun append(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is Boolean -> out.append(value)
            is Int, is Long -> out.append(value)
            is Number -> {
                val number = value.toDouble()
                if (number.isNaN() || number.isInfinite()) throw MiniJsonException("Not a JSON number: $number")
                out.append(number)
            }
            is String -> appendString(out, value)
            is Map<*, *> -> {
                out.append('{')
                var first = true
                for ((key, item) in value) {
                    if (!first) out.append(',')
                    first = false
                    appendString(out, key.toString())
                    out.append(':')
                    append(out, item)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                for (item in value) {
                    if (!first) out.append(',')
                    first = false
                    append(out, item)
                }
                out.append(']')
            }
            else -> throw MiniJsonException("Cannot write ${value::class.java.name}")
        }
    }

    private fun appendString(out: StringBuilder, text: String) {
        out.append('"')
        for (char in text) {
            when {
                char == '"' -> out.append("\\\"")
                char == '\\' -> out.append("\\\\")
                char == '\n' -> out.append("\\n")
                char == '\r' -> out.append("\\r")
                char == '\t' -> out.append("\\t")
                char < ' ' -> out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> out.append(char)
            }
        }
        out.append('"')
    }

    private class Reader(private val text: String) {
        var position = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipSpace() {
            while (position < text.length && text[position] in " \t\n\r") position++
        }

        fun value(depth: Int): Any? {
            if (depth > MAX_DEPTH) fail("Nested too deeply")
            skipSpace()
            if (atEnd()) fail("Unexpected end")
            return when (val char = text[position]) {
                '{' -> obj(depth)
                '[' -> array(depth)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (char == '-' || char.isDigit()) number() else fail("Unexpected '$char'")
            }
        }

        private fun obj(depth: Int): Map<String, Any?> {
            position++
            val result = LinkedHashMap<String, Any?>()
            skipSpace()
            if (peek() == '}') {
                position++
                return result
            }
            while (true) {
                skipSpace()
                if (peek() != '"') fail("Expected a name")
                val key = string()
                skipSpace()
                if (peek() != ':') fail("Expected ':'")
                position++
                result[key] = value(depth + 1)
                skipSpace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return result
                    }
                    else -> fail("Expected ',' or '}'")
                }
            }
        }

        private fun array(depth: Int): List<Any?> {
            position++
            val result = ArrayList<Any?>()
            skipSpace()
            if (peek() == ']') {
                position++
                return result
            }
            while (true) {
                result += value(depth + 1)
                skipSpace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return result
                    }
                    else -> fail("Expected ',' or ']'")
                }
            }
        }

        private fun string(): String {
            position++
            val out = StringBuilder()
            while (true) {
                if (atEnd()) fail("Unfinished string")
                val char = text[position++]
                when {
                    char == '"' -> return out.toString()
                    char == '\\' -> {
                        if (atEnd()) fail("Unfinished escape")
                        when (val escaped = text[position++]) {
                            '"', '\\', '/' -> out.append(escaped)
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'u' -> {
                                if (position + 4 > text.length) fail("Unfinished \\u escape")
                                val code = text.substring(position, position + 4).toIntOrNull(16) ?: fail("Bad \\u escape")
                                out.append(code.toChar())
                                position += 4
                            }
                            else -> fail("Unknown escape '\\$escaped'")
                        }
                    }
                    else -> out.append(char)
                }
            }
        }

        private fun number(): Any {
            val start = position
            if (peek() == '-') position++
            while (position < text.length && (text[position].isDigit() || text[position] in ".eE+-")) position++
            val token = text.substring(start, position)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: fail("Bad number '$token'")
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, position)) fail("Unexpected text")
            position += word.length
            return value
        }

        private fun peek(): Char = if (atEnd()) '\u0000' else text[position]

        private fun fail(message: String): Nothing = throw MiniJsonException("$message at $position")
    }
}
