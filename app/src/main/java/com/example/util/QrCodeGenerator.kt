package com.example.util

/**
 * Pure-Kotlin standard QR Code (Byte mode, ECC Level L, Versions 1..6) encoder.
 * Produces a scannable boolean matrix with zero external dependencies for S!pad & Smart TV QR codes.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val eccCodewords: Int,
        val alignmentCenters: IntArray
    )

    // Standard ISO/IEC 18004 Level-L single-block specs (Versions 1..5 cover up to 106 bytes)
    private val specs = listOf(
        VersionSpec(1, 21, 19, 7, intArrayOf()),
        VersionSpec(2, 25, 34, 10, intArrayOf(6, 18)),
        VersionSpec(3, 29, 55, 15, intArrayOf(6, 22)),
        VersionSpec(4, 33, 80, 20, intArrayOf(6, 26)),
        VersionSpec(5, 37, 108, 26, intArrayOf(6, 30))
    )

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = specs.firstOrNull { bytes.size + 2 <= it.dataCodewords } ?: specs.last()
        val payloadBytes = if (bytes.size > spec.dataCodewords - 2) {
            bytes.copyOf(spec.dataCodewords - 2)
        } else {
            bytes
        }

        val dataBits = mutableListOf<Int>()
        // Byte mode indicator (0100)
        appendBits(dataBits, 0b0100, 4)
        // Character count (8 bits for V1..V9)
        appendBits(dataBits, payloadBytes.size, 8)
        for (b in payloadBytes) {
            appendBits(dataBits, b.toInt() and 0xFF, 8)
        }

        val capacityBits = spec.dataCodewords * 8
        val terminatorLen = minOf(4, capacityBits - dataBits.size)
        appendBits(dataBits, 0, terminatorLen)
        while (dataBits.size % 8 != 0) dataBits.add(0)

        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (dataBits.size < capacityBits) {
            appendBits(dataBits, padBytes[padIdx % 2], 8)
            padIdx++
        }

        val dataCw = IntArray(spec.dataCodewords) { i ->
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or dataBits[i * 8 + b]
            }
            v
        }

        val eccCw = reedSolomonRemainder(dataCw, spec.eccCodewords)
        val allCodewords = dataCw + eccCw

        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val isFunction = Array(n) { BooleanArray(n) }

        placeFinderPattern(modules, isFunction, 0, 0)
        placeFinderPattern(modules, isFunction, n - 7, 0)
        placeFinderPattern(modules, isFunction, 0, n - 7)

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            setFunction(modules, isFunction, i, 6, dark)
            setFunction(modules, isFunction, 6, i, dark)
        }

        // Alignment patterns
        for (cy in spec.alignmentCenters) {
            for (cx in spec.alignmentCenters) {
                if ((cx <= 8 && cy <= 8) || (cx >= n - 9 && cy <= 8) || (cx <= 8 && cy >= n - 9)) {
                    continue
                }
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunction(modules, isFunction, cx + dx, cy + dy, dist != 1)
                    }
                }
            }
        }

        // Reserve format info areas & dark module
        reserveFormatAreas(modules, isFunction, n)
        setFunction(modules, isFunction, 8, n - 8, true)

        // Place data + ECC bits in standard upward/downward zigzag
        val allBits = IntArray(allCodewords.size * 8)
        for (i in allCodewords.indices) {
            for (b in 0 until 8) {
                allBits[i * 8 + b] = (allCodewords[i] ushr (7 - b)) and 1
            }
        }

        var bitIndex = 0
        var col = n - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing column
            for (step in 0 until n) {
                val row = if (upward) n - 1 - step else step
                for (dx in 0..1) {
                    val x = col - dx
                    if (!isFunction[row][x]) {
                        val bit = if (bitIndex < allBits.size) allBits[bitIndex++] == 1 else false
                        // Mask pattern 0: (row + col) % 2 == 0
                        val masked = if ((row + x) % 2 == 0) !bit else bit
                        modules[row][x] = masked
                    }
                }
            }
            col -= 2
            upward = !upward
        }

        // Write Format Info for Level L (01) + Mask 0 (000) -> 15-bit BCH + XOR 0x5412 = 0x77C4
        writeFormatBits(modules, n, 0x77C4)
        return modules
    }

    private fun placeFinderPattern(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        left: Int,
        top: Int
    ) {
        val n = modules.size
        for (dy in -1..7) {
            for (dx in -1..7) {
                val x = left + dx
                val y = top + dy
                if (x in 0 until n && y in 0 until n) {
                    val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                    val dark = (dx in 0..6 && dy in 0..6) && (dist == 0 || dist == 1 || dist == 3)
                    setFunction(modules, isFunction, x, y, dark)
                }
            }
        }
    }

    private fun reserveFormatAreas(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        n: Int
    ) {
        for (i in 0..8) {
            if (i != 6) {
                setFunction(modules, isFunction, 8, i, false)
                setFunction(modules, isFunction, i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFunction(modules, isFunction, n - 1 - i, 8, false)
            setFunction(modules, isFunction, 8, n - 1 - i, false)
        }
    }

    private fun writeFormatBits(modules: Array<BooleanArray>, n: Int, formatBits: Int) {
        fun bit(i: Int) = ((formatBits ushr i) and 1) == 1

        // Copy 1 around top-left finder
        for (i in 0..5) modules[8][i] = bit(14 - i)
        modules[8][7] = bit(8)
        modules[8][8] = bit(7)
        modules[7][8] = bit(6)
        for (i in 0..5) modules[5 - i][8] = bit(5 - i)

        // Copy 2 along bottom-left & top-right
        for (i in 0..6) modules[n - 1 - i][8] = bit(14 - i)
        for (i in 0..7) modules[8][n - 8 + i] = bit(7 - i)
    }

    private fun setFunction(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        x: Int,
        y: Int,
        dark: Boolean
    ) {
        modules[y][x] = dark
        isFunction[y][x] = true
    }

    private fun appendBits(list: MutableList<Int>, value: Int, bitCount: Int) {
        for (i in bitCount - 1 downTo 0) {
            list.add((value ushr i) and 1)
        }
    }

    private fun reedSolomonRemainder(data: IntArray, degree: Int): IntArray {
        val gen = IntArray(degree)
        gen[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                gen[j] = gfMul(gen[j], root)
                if (j + 1 < degree) gen[j] = gen[j] xor gen[j + 1]
            }
            root = gfMul(root, 0x02)
        }

        val rem = IntArray(degree)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, degree - 1)
            rem[degree - 1] = 0
            for (j in 0 until degree) {
                rem[j] = rem[j] xor gfMul(gen[j], factor)
            }
        }
        return rem
    }

    private fun gfMul(x: Int, y: Int): Int {
        var a = x
        var b = y
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((b ushr i) and 1) * a)
        }
        return z
    }
}
