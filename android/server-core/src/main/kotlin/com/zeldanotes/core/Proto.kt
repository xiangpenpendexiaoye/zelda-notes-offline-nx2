package com.zeldanotes.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/**
 * Hand-rolled protobuf wire helpers. The game has no descriptors, so the original
 * server reads and writes protobuf messages directly. This is a faithful Kotlin port.
 */
object Proto {
    data class Field(val number: Int, val wireType: Int, val varint: Long? = null, val bytes: ByteArray? = null)

    fun varint(value: Long): ByteArray {
        var x = value
        val out = ByteArrayOutputStream(10)
        while (true) {
            val b = (x and 0x7fL).toInt()
            x = x ushr 7
            if (x != 0L) out.write(b or 0x80) else {
                out.write(b)
                break
            }
        }
        return out.toByteArray()
    }

    fun fInt(field: Int, value: Long): ByteArray = concat(varint((field shl 3).toLong()), varint(value))

    fun fBytes(field: Int, data: ByteArray): ByteArray =
        concat(varint(((field shl 3) or 2).toLong()), varint(data.size.toLong()), data)

    fun fBytes(field: Int, data: String): ByteArray = fBytes(field, data.toByteArray(Charsets.UTF_8))

    fun readVarint(b: ByteArray, start: Int): Pair<Long, Int> {
        var i = start
        var shift = 0
        var v = 0L
        while (true) {
            if (i >= b.size) throw IllegalArgumentException("truncated varint")
            val c = b[i].toInt() and 0xff
            i++
            v = v or ((c and 0x7f).toLong() shl shift)
            if ((c and 0x80) == 0) return v to i
            shift += 7
            if (shift > 63) throw IllegalArgumentException("varint too long")
        }
    }

    fun fields(b: ByteArray): List<Field> {
        val out = ArrayList<Field>()
        var i = 0
        while (i < b.size) {
            val keyPair = readVarint(b, i)
            val key = keyPair.first
            i = keyPair.second
            val number = (key ushr 3).toInt()
            val wireType = (key and 7L).toInt()
            when (wireType) {
                0 -> {
                    val p = readVarint(b, i)
                    i = p.second
                    out.add(Field(number, wireType, p.first, null))
                }
                1 -> {
                    if (i + 8 > b.size) throw IllegalArgumentException("truncated fixed64")
                    out.add(Field(number, wireType, null, b.copyOfRange(i, i + 8)))
                    i += 8
                }
                5 -> {
                    if (i + 4 > b.size) throw IllegalArgumentException("truncated fixed32")
                    out.add(Field(number, wireType, null, b.copyOfRange(i, i + 4)))
                    i += 4
                }
                2 -> {
                    val lenPair = readVarint(b, i)
                    i = lenPair.second
                    val n = lenPair.first.toInt()
                    if (n < 0 || i + n > b.size) throw IllegalArgumentException("truncated field")
                    out.add(Field(number, wireType, null, b.copyOfRange(i, i + n)))
                    i += n
                }
                else -> throw IllegalArgumentException("wire type $wireType")
            }
        }
        return out
    }

    fun find(b: ByteArray, field: Int): Field? = fields(b).firstOrNull { it.number == field }

    fun getVarint(b: ByteArray, field: Int, default: Long = 0L): Long = find(b, field)?.varint ?: default

    fun getVarintOrNull(b: ByteArray, field: Int): Long? = find(b, field)?.varint

    fun getBytes(b: ByteArray, field: Int, default: ByteArray = ByteArray(0)): ByteArray =
        find(b, field)?.bytes ?: default

    fun getAll(b: ByteArray, field: Int): List<Field> = fields(b).filter { it.number == field }

    fun getAllBytes(b: ByteArray, field: Int): List<ByteArray> =
        fields(b).filter { it.number == field }.mapNotNull { it.bytes }

    fun text(b: ByteArray, field: Int): String {
        val f = find(b, field) ?: return ""
        return f.bytes?.toString(Charsets.UTF_8) ?: ""
    }

    fun timestamp(t: Double = nowSec()): ByteArray {
        val sec = floor(t).toLong()
        val nanos = floor((t - sec.toDouble()) * 1_000_000_000.0).toLong()
        return concat(fInt(1, sec), fInt(2, nanos))
    }

    /** NPLN's Value tagged union: 1 int32, 2 bool, 3 int64, 4 float, 5 double, 6 Timestamp,
     *  7 string, 8 bytes, 9 ListValue, 10 MapValue. */
    fun value(v: Any?): ByteArray = when (v) {
        is Boolean -> fInt(2, if (v) 1L else 0L)
        is ByteArray -> fBytes(8, v)
        is String -> fBytes(7, v)
        is Int -> fInt(3, v.toLong())
        is Long -> fInt(3, v)
        is Float -> concat(varint((5 shl 3 or 1).toLong()), leDouble(v.toDouble()))
        is Double -> concat(varint((5 shl 3 or 1).toLong()), leDouble(v))
        is List<*> -> fBytes(9, concat(*v.map { fBytes(1, value(it)) }.toTypedArray()))
        is Map<*, *> -> fBytes(10, mapValue(v.entries.associate { it.key.toString() to it.value }))
        is Array<*> -> fBytes(9, concat(*v.map { fBytes(1, value(it)) }.toTypedArray()))
        null -> fBytes(7, "")
        else -> fBytes(7, v.toString())
    }

    fun mapValue(d: Map<String, Any?>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((k, v) in d) {
            out.write(fBytes(1, concat(fBytes(1, k), fBytes(2, value(v)))))
        }
        return out.toByteArray()
    }

    fun readValue(b: ByteArray): Any? {
        for (f in fields(b)) {
            when (f.number) {
                1, 3 -> return f.varint ?: 0L
                2 -> return (f.varint ?: 0L) != 0L
                4 -> return round3(ByteBuffer.wrap(f.bytes!!).order(ByteOrder.LITTLE_ENDIAN).float.toDouble())
                5 -> return round3(ByteBuffer.wrap(f.bytes!!).order(ByteOrder.LITTLE_ENDIAN).double)
                6 -> return linkedMapOf<String, Any?>("seconds" to getVarint(f.bytes!!, 1, 0L))
                7 -> return f.bytes!!.toString(Charsets.UTF_8)
                8 -> return f.bytes!!
                9 -> return getAll(f.bytes!!, 1).map { readValue(it.bytes ?: ByteArray(0)) }
                10 -> return readMap(f.bytes!!)
            }
        }
        return null
    }

    fun readMap(b: ByteArray): LinkedHashMap<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (e in getAll(b, 1)) {
            val eb = e.bytes ?: continue
            out[text(eb, 1)] = readValue(getBytes(eb, 2))
        }
        return out
    }

    private fun round3(v: Double): Double {
        if (!v.isFinite()) return v
        return Math.round(v * 1000.0) / 1000.0
    }

    private fun leDouble(v: Double): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(v).array()

    fun concat(vararg parts: ByteArray): ByteArray {
        var total = 0
        for (p in parts) total += p.size
        val out = ByteArray(total)
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, pos, p.size)
            pos += p.size
        }
        return out
    }
}
