package com.renpy.rpaextractor

/** Unpickler minimal (protokol 0-5) khusus untuk index RPA: dict, list, tuple, int, str, bytes. */
class MiniUnpickler(private val d: ByteArray) {
    private var p = 0
    private val stack = ArrayList<Any?>()
    private val marks = ArrayList<Int>()
    private val memo = HashMap<Int, Any?>()

    private fun u8() = d[p++].toInt() and 0xff
    private fun u16() = u8() or (u8() shl 8)
    private fun i32(): Int = u8() or (u8() shl 8) or (u8() shl 16) or (u8() shl 24)
    private fun bytes(n: Int): ByteArray { val r = d.copyOfRange(p, p + n); p += n; return r }
    private fun line(): String {
        val s = p
        while (d[p] != '\n'.code.toByte()) p++
        val r = String(d, s, p - s, Charsets.ISO_8859_1); p++
        return r
    }
    private fun pop(): Any? = stack.removeAt(stack.size - 1)
    private fun popMark(): List<Any?> {
        val m = marks.removeAt(marks.size - 1)
        val items = ArrayList(stack.subList(m, stack.size))
        while (stack.size > m) stack.removeAt(stack.size - 1)
        return items
    }
    private fun longLE(b: ByteArray): Long {
        var r = 0L
        for (i in b.indices.reversed()) r = (r shl 8) or (b[i].toLong() and 0xff)
        if (b.isNotEmpty() && b.size < 8 && (b.last().toInt() and 0x80) != 0) r -= (1L shl (8 * b.size))
        return r
    }
    private fun unquote(s: String): ByteArray {
        val t = s.trim().let { if (it.length >= 2) it.substring(1, it.length - 1) else it }
        val o = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) {
                when (val n = t[i + 1]) {
                    'x' -> { o.write(t.substring(i + 2, i + 4).toInt(16)); i += 4; continue }
                    'n' -> o.write(10); 'r' -> o.write(13); 't' -> o.write(9)
                    else -> o.write(n.code)
                }
                i += 2
            } else { o.write(c.code); i++ }
        }
        return o.toByteArray()
    }

    fun load(): Any? {
        while (true) {
            when (val op = u8()) {
                0x80 -> p++                                   // PROTO
                0x95 -> p += 8                                // FRAME
                '.'.code -> return pop()                      // STOP
                '}'.code -> stack.add(LinkedHashMap<Any?, Any?>())
                ']'.code -> stack.add(ArrayList<Any?>())
                ')'.code -> stack.add(ArrayList<Any?>())
                '('.code -> marks.add(stack.size)
                't'.code -> stack.add(popMark())
                0x85 -> stack.add(arrayListOf(pop()))
                0x86 -> { val b = pop(); val a = pop(); stack.add(arrayListOf(a, b)) }
                0x87 -> { val c = pop(); val b = pop(); val a = pop(); stack.add(arrayListOf(a, b, c)) }
                'u'.code -> {
                    val items = popMark()
                    @Suppress("UNCHECKED_CAST") val m = stack.last() as MutableMap<Any?, Any?>
                    for (i in 0 until items.size - 1 step 2) m[items[i]] = items[i + 1]
                }
                's'.code -> {
                    val v = pop(); val k = pop()
                    @Suppress("UNCHECKED_CAST") (stack.last() as MutableMap<Any?, Any?>)[k] = v
                }
                'a'.code -> { val v = pop(); @Suppress("UNCHECKED_CAST") (stack.last() as MutableList<Any?>).add(v) }
                'e'.code -> { val items = popMark(); @Suppress("UNCHECKED_CAST") (stack.last() as MutableList<Any?>).addAll(items) }
                'd'.code -> {
                    val items = popMark(); val m = LinkedHashMap<Any?, Any?>()
                    for (i in 0 until items.size - 1 step 2) m[items[i]] = items[i + 1]
                    stack.add(m)
                }
                'l'.code -> stack.add(ArrayList(popMark()))
                'q'.code -> memo[u8()] = stack.last()
                'r'.code -> memo[i32()] = stack.last()
                0x94 -> memo[memo.size] = stack.last()
                'h'.code -> stack.add(memo[u8()])
                'j'.code -> stack.add(memo[i32()])
                'p'.code -> memo[line().trim().toInt()] = stack.last()
                'g'.code -> stack.add(memo[line().trim().toInt()])
                'J'.code -> stack.add(i32().toLong())
                'K'.code -> stack.add(u8().toLong())
                'M'.code -> stack.add(u16().toLong())
                0x8a -> stack.add(longLE(bytes(u8())))
                0x8b -> stack.add(longLE(bytes(i32())))
                'I'.code -> stack.add(line().trim().toLong())
                'L'.code -> stack.add(line().trim().trimEnd('L').toLong())
                'X'.code -> stack.add(String(bytes(i32()), Charsets.UTF_8))
                0x8c -> stack.add(String(bytes(u8()), Charsets.UTF_8))
                'T'.code -> stack.add(bytes(i32()))
                'U'.code -> stack.add(bytes(u8()))
                'B'.code -> stack.add(bytes(i32()))
                'C'.code -> stack.add(bytes(u8()))
                'S'.code -> stack.add(unquote(line()))
                'V'.code -> stack.add(String(unquote(line()), Charsets.UTF_8))
                'N'.code -> stack.add(null)
                0x88 -> stack.add(true)
                0x89 -> stack.add(false)
                '0'.code -> pop()
                '1'.code -> popMark()
                '2'.code -> stack.add(stack.last())
                else -> error("Opcode pickle tidak didukung: 0x${op.toString(16)}")
            }
        }
    }
}
