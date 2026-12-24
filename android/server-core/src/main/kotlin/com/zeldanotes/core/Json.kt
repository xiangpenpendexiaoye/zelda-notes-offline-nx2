package com.zeldanotes.core

/** Small deterministic JSON writer shared by the Android app and the JVM harness. */
object Json {
    fun jval(v: Any?): Any? = when (v) {
        null, is Boolean, is String, is Long, is Int, is Double, is Float -> v
        is ByteArray -> if (v.size <= 48) hex(v) else "<${v.size} bytes>"
        is Map<*, *> -> {
            val m = LinkedHashMap<String, Any?>()
            for ((k, x) in v) m[k.toString()] = jval(x)
            m
        }
        is Iterable<*> -> v.map { jval(it) }
        is Array<*> -> v.map { jval(it) }
        is Short -> v.toLong()
        else -> v.toString()
    }

    fun stringify(v: Any?): String {
        val sb = StringBuilder()
        write(sb, jval(v))
        return sb.toString()
    }

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (v) "true" else "false")
            is String -> quote(sb, v)
            is Int -> sb.append(v)
            is Long -> sb.append(v)
            is Short -> sb.append(v)
            is Float -> number(sb, v.toDouble())
            is Double -> number(sb, v)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) sb.append(',')
                    first = false
                    quote(sb, k.toString())
                    sb.append(':')
                    write(sb, x)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (x in v) {
                    if (!first) sb.append(',')
                    first = false
                    write(sb, x)
                }
                sb.append(']')
            }
            is Array<*> -> write(sb, v.toList())
            else -> quote(sb, v.toString())
        }
    }

    private fun number(sb: StringBuilder, d: Double) {
        if (!d.isFinite()) {
            sb.append("null")
        } else if (d == Math.rint(d) && Math.abs(d) < 9.0e15) {
            sb.append(d.toLong())
        } else {
            sb.append(d)
        }
    }

    fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    fun hex(b: ByteArray): String {
        val chars = "0123456789abcdef"
        val out = CharArray(b.size * 2)
        for (i in b.indices) {
            val v = b[i].toInt() and 0xff
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0f]
        }
        return String(out)
    }

    fun unhex(s: String): ByteArray? = try {
        if (s.length % 2 != 0) null else {
            val out = ByteArray(s.length / 2)
            for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            out
        }
    } catch (_: Exception) {
        null
    }
}

fun nowSec(): Double = System.currentTimeMillis() / 1000.0
