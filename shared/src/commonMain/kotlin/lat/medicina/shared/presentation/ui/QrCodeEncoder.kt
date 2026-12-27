@file:Suppress("TooManyFunctions")

package lat.medicina.shared.presentation.ui

private const val GF_MODULUS = 0x11D
private const val GF_SIZE = 256
private const val BYTE_MASK = 0xFF
private const val BITS_PER_BYTE = 8
private const val SHORT_COUNT_BITS = 8
private const val LONG_COUNT_BITS = 16
private const val LONG_COUNT_MIN_VERSION = 10
private const val MODE_BYTE = 0b0100
private const val MODE_BITS = 4
private const val TERMINATOR_MAX_BITS = 4
private const val PAD_BYTE_EVEN = 0xEC
private const val PAD_BYTE_ODD = 0x11
private const val FINDER_SIZE = 7
private const val FINDER_INNER_MIN = 2
private const val FINDER_INNER_MAX = 4
private const val FINDER_LAST = 6
private const val TIMING_LINE = 6
private const val ALIGN_RADIUS = 2
private const val FORMAT_BITS = 15
private const val FORMAT_MASK = 0x5412
private const val FORMAT_POLY = 0x537
private const val FORMAT_EC_L = 0b01
private const val FORMAT_MASK_ID = 0
private const val FORMAT_SECOND_START = 7
private const val FORMAT_SECOND_OFFSET = 8
private const val VERSION_INFO_MIN = 7
private const val VERSION_INFO_BITS = 18
private const val VERSION_INFO_POLY = 0x1F25
private const val VERSION_INFO_WIDTH = 3
private const val VERSION_INFO_OFFSET = 11
private const val DARK_MODULE_COL = 8
private const val SIZE_BASE = 17
private const val SIZE_STEP = 4
private const val MSB_SHIFT = 7
private const val FORMAT_SHIFT = 10
private const val FORMAT_DATA_SHIFT = 3
private const val VERSION_SHIFT = 12
private const val BIT_OFFSET_ONE = 1
private const val BIT_OFFSET_SEVEN = 7
private const val BIT_OFFSET_EIGHT = 8
private const val BIT_OFFSET_NINE = 9

private data class QrVersionSpec(
    val version: Int,
    val totalDataBytes: Int,
    val ecBytesPerBlock: Int,
    val g1Blocks: Int,
    val g1DataBytes: Int,
    val g2Blocks: Int,
    val g2DataBytes: Int,
    val alignments: IntArray,
)

@Suppress("MagicNumber")
private val QR_SPECS_L = listOf(
    QrVersionSpec(1, 19, 7, 1, 19, 0, 0, intArrayOf()),
    QrVersionSpec(2, 34, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
    QrVersionSpec(3, 55, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
    QrVersionSpec(4, 80, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
    QrVersionSpec(5, 108, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
    QrVersionSpec(6, 136, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
    QrVersionSpec(7, 156, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
    QrVersionSpec(8, 194, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
    QrVersionSpec(9, 232, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
    QrVersionSpec(10, 274, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50)),
)

/**
 * Pure-Kotlin ISO/IEC 18004 Byte-mode QR Code encoder (Versions 1-10, EC Level L).
 * Produces camera-scannable matrices across Wasm, Android, iOS, and JVM with zero external deps.
 */
object QrCodeEncoder {

    fun encode(text: String): Array<BooleanArray> {
        val payload = text.encodeToByteArray()
        val spec = selectVersion(payload.size)
        val dataBytes = buildDataCodewords(payload, spec)
        val codewords = interleaveWithEc(dataBytes, spec)
        val size = SIZE_BASE + spec.version * SIZE_STEP
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        placeFunctionPatterns(modules, isFunction, spec)
        placeDataBits(modules, isFunction, codewords)
        applyMaskZero(modules, isFunction)
        placeFormatBits(modules, isFunction)
        if (spec.version >= VERSION_INFO_MIN) {
            placeVersionBits(modules, isFunction, spec.version)
        }
        return modules
    }
}

private fun selectVersion(byteLength: Int): QrVersionSpec =
    QR_SPECS_L.firstOrNull { spec ->
        val countBits = if (spec.version >= LONG_COUNT_MIN_VERSION) LONG_COUNT_BITS else SHORT_COUNT_BITS
        val capacityBytes = (spec.totalDataBytes * BITS_PER_BYTE - MODE_BITS - countBits) / BITS_PER_BYTE
        byteLength <= capacityBytes
    } ?: QR_SPECS_L.last()

private fun buildDataCodewords(payload: ByteArray, spec: QrVersionSpec): ByteArray {
    val countBits = if (spec.version >= LONG_COUNT_MIN_VERSION) LONG_COUNT_BITS else SHORT_COUNT_BITS
    val maxDataBytes = (spec.totalDataBytes * BITS_PER_BYTE - MODE_BITS - countBits) / BITS_PER_BYTE
    val trimmed = if (payload.size <= maxDataBytes) payload else payload.copyOf(maxDataBytes)
    val bits = mutableListOf<Boolean>()
    appendBits(bits, MODE_BYTE, MODE_BITS)
    appendBits(bits, trimmed.size, countBits)
    for (b in trimmed) {
        appendBits(bits, b.toInt() and BYTE_MASK, BITS_PER_BYTE)
    }
    val totalBits = spec.totalDataBytes * BITS_PER_BYTE
    val terminatorLen = minOf(TERMINATOR_MAX_BITS, totalBits - bits.size)
    repeat(terminatorLen) { bits.add(false) }
    while (bits.size % BITS_PER_BYTE != 0) {
        bits.add(false)
    }
    val out = ByteArray(spec.totalDataBytes)
    val byteCount = bits.size / BITS_PER_BYTE
    for (i in 0 until byteCount) {
        var value = 0
        for (bit in 0 until BITS_PER_BYTE) {
            value = (value shl 1) or if (bits[i * BITS_PER_BYTE + bit]) 1 else 0
        }
        out[i] = value.toByte()
    }
    var padIdx = 0
    for (i in byteCount until spec.totalDataBytes) {
        out[i] = (if (padIdx % 2 == 0) PAD_BYTE_EVEN else PAD_BYTE_ODD).toByte()
        padIdx++
    }
    return out
}

private fun interleaveWithEc(data: ByteArray, spec: QrVersionSpec): ByteArray {
    val dataBlocks = mutableListOf<ByteArray>()
    val ecBlocks = mutableListOf<ByteArray>()
    val generator = reedSolomonGenerator(spec.ecBytesPerBlock)
    var offset = 0
    repeat(spec.g1Blocks) {
        val block = data.copyOfRange(offset, offset + spec.g1DataBytes)
        offset += spec.g1DataBytes
        dataBlocks.add(block)
        ecBlocks.add(reedSolomonRemainder(block, generator))
    }
    repeat(spec.g2Blocks) {
        val block = data.copyOfRange(offset, offset + spec.g2DataBytes)
        offset += spec.g2DataBytes
        dataBlocks.add(block)
        ecBlocks.add(reedSolomonRemainder(block, generator))
    }
    val result = mutableListOf<Byte>()
    val maxDataLen = maxOf(spec.g1DataBytes, spec.g2DataBytes)
    for (i in 0 until maxDataLen) {
        for (block in dataBlocks) {
            if (i < block.size) result.add(block[i])
        }
    }
    for (i in 0 until spec.ecBytesPerBlock) {
        for (ec in ecBlocks) {
            result.add(ec[i])
        }
    }
    return result.toByteArray()
}

private fun placeFunctionPatterns(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    spec: QrVersionSpec,
) {
    val size = modules.size
    stampFinder(modules, isFunction, 0, 0)
    stampFinder(modules, isFunction, 0, size - FINDER_SIZE)
    stampFinder(modules, isFunction, size - FINDER_SIZE, 0)
    // Keep the timing lines between the finder patterns and their white separators.
    val timingStart = FINDER_SIZE + 1
    for (i in timingStart until (size - timingStart)) {
        setFunction(modules, isFunction, TIMING_LINE, i, i % 2 == 0)
        setFunction(modules, isFunction, i, TIMING_LINE, i % 2 == 0)
    }
    placeAlignments(modules, isFunction, spec.alignments)
    setFunction(modules, isFunction, size - DARK_MODULE_COL, DARK_MODULE_COL, true)
    reserveFormatAndVersionAreas(isFunction, spec.version)
}

private fun stampFinder(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    top: Int,
    left: Int,
) {
    val size = modules.size
    for (dr in -1..FINDER_SIZE) {
        for (dc in -1..FINDER_SIZE) {
            val r = top + dr
            val c = left + dc
            if (r in 0 until size && c in 0 until size) {
                val dark = dr in 0..FINDER_LAST && dc in 0..FINDER_LAST &&
                    (dr == 0 || dr == FINDER_LAST || dc == 0 || dc == FINDER_LAST ||
                        (dr in FINDER_INNER_MIN..FINDER_INNER_MAX && dc in FINDER_INNER_MIN..FINDER_INNER_MAX))
                setFunction(modules, isFunction, r, c, dark)
            }
        }
    }
}

private fun placeAlignments(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    centers: IntArray,
) {
    for (rCenter in centers) {
        for (cCenter in centers) {
            if (!isFunction[rCenter][cCenter]) {
                stampAlignmentBox(modules, isFunction, rCenter, cCenter)
            }
        }
    }
}

private fun stampAlignmentBox(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    rCenter: Int,
    cCenter: Int,
) {
    for (dr in -ALIGN_RADIUS..ALIGN_RADIUS) {
        for (dc in -ALIGN_RADIUS..ALIGN_RADIUS) {
            val dist = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
            setFunction(modules, isFunction, rCenter + dr, cCenter + dc, dist != 1)
        }
    }
}

private fun reserveFormatAndVersionAreas(isFunction: Array<BooleanArray>, version: Int) {
    val size = isFunction.size
    for (i in 0..DARK_MODULE_COL) {
        isFunction[DARK_MODULE_COL][i] = true
        isFunction[i][DARK_MODULE_COL] = true
    }
    for (i in size - DARK_MODULE_COL until size) {
        isFunction[DARK_MODULE_COL][i] = true
        isFunction[i][DARK_MODULE_COL] = true
    }
    if (version >= VERSION_INFO_MIN) {
        for (i in 0 until FINDER_LAST) {
            for (j in 0 until VERSION_INFO_WIDTH) {
                isFunction[i][size - VERSION_INFO_OFFSET + j] = true
                isFunction[size - VERSION_INFO_OFFSET + j][i] = true
            }
        }
    }
}

private class QrGrid(
    val modules: Array<BooleanArray>,
    val isFunction: Array<BooleanArray>,
)

private fun placeDataBits(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    codewords: ByteArray,
) {
    val grid = QrGrid(modules, isFunction)
    val size = modules.size
    var bitIdx = 0
    var right = size - 1
    var upward = true
    while (right >= 1) {
        if (right == TIMING_LINE) right--
        for (step in 0 until size) {
            val row = if (upward) size - 1 - step else step
            bitIdx = placeColumnPair(grid, codewords, row, right, bitIdx)
        }
        upward = !upward
        right -= 2
    }
}

private fun placeColumnPair(
    grid: QrGrid,
    codewords: ByteArray,
    row: Int,
    right: Int,
    startBitIdx: Int,
): Int {
    var bitIdx = startBitIdx
    val totalBits = codewords.size * BITS_PER_BYTE
    for (dx in 0..1) {
        val col = right - dx
        if (!grid.isFunction[row][col]) {
            val bitVal = if (bitIdx < totalBits) {
                val byteVal = codewords[bitIdx / BITS_PER_BYTE].toInt()
                ((byteVal ushr (MSB_SHIFT - (bitIdx % BITS_PER_BYTE))) and 1) == 1
            } else {
                false
            }
            grid.modules[row][col] = bitVal
            bitIdx++
        }
    }
    return bitIdx
}

private fun applyMaskZero(modules: Array<BooleanArray>, isFunction: Array<BooleanArray>) {
    val size = modules.size
    for (r in 0 until size) {
        for (c in 0 until size) {
            if (!isFunction[r][c] && (r + c) % 2 == 0) {
                modules[r][c] = !modules[r][c]
            }
        }
    }
}

private fun placeFormatBits(modules: Array<BooleanArray>, isFunction: Array<BooleanArray>) {
    val size = modules.size
    val data = (FORMAT_EC_L shl FORMAT_DATA_SHIFT) or FORMAT_MASK_ID
    var rem = data shl FORMAT_SHIFT
    for (i in FORMAT_BITS - 1 downTo FORMAT_SHIFT) {
        if (((rem ushr i) and 1) != 0) rem = rem xor (FORMAT_POLY shl (i - FORMAT_SHIFT))
    }
    val bits = ((data shl FORMAT_SHIFT) or rem) xor FORMAT_MASK

    for (i in 0 until FINDER_LAST) {
        val dark = ((bits ushr (FORMAT_BITS - 1 - i)) and 1) == 1
        setFunction(modules, isFunction, DARK_MODULE_COL, i, dark)
    }
    setFunction(modules, isFunction, DARK_MODULE_COL, FORMAT_SECOND_START, ((bits ushr BIT_OFFSET_EIGHT) and 1) == 1)
    setFunction(modules, isFunction, DARK_MODULE_COL, DARK_MODULE_COL, ((bits ushr BIT_OFFSET_SEVEN) and 1) == 1)
    setFunction(modules, isFunction, FORMAT_SECOND_START, DARK_MODULE_COL, ((bits ushr FINDER_LAST) and 1) == 1)
    for (i in BIT_OFFSET_NINE until FORMAT_BITS) {
        val dark = ((bits ushr (FORMAT_BITS - 1 - i)) and 1) == 1
        setFunction(modules, isFunction, FORMAT_BITS - 1 - i, DARK_MODULE_COL, dark)
    }
    for (i in 0 until FORMAT_SECOND_START) {
        val dark = ((bits ushr (FORMAT_BITS - 1 - i)) and 1) == 1
        setFunction(modules, isFunction, size - 1 - i, DARK_MODULE_COL, dark)
    }
    for (i in FORMAT_SECOND_START until FORMAT_BITS) {
        val col = size - FORMAT_SECOND_OFFSET + (i - FORMAT_SECOND_START)
        val dark = ((bits ushr (FORMAT_BITS - 1 - i)) and 1) == 1
        setFunction(modules, isFunction, DARK_MODULE_COL, col, dark)
    }
}

private fun placeVersionBits(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    version: Int,
) {
    val size = modules.size
    var rem = version shl VERSION_SHIFT
    for (i in VERSION_INFO_BITS - 1 downTo VERSION_SHIFT) {
        if (((rem ushr i) and 1) != 0) rem = rem xor (VERSION_INFO_POLY shl (i - VERSION_SHIFT))
    }
    val bits = (version shl VERSION_SHIFT) or rem
    for (i in 0 until VERSION_INFO_BITS) {
        val dark = ((bits ushr i) and 1) == 1
        val a = size - VERSION_INFO_OFFSET + (i % VERSION_INFO_WIDTH)
        val b = i / VERSION_INFO_WIDTH
        setFunction(modules, isFunction, a, b, dark)
        setFunction(modules, isFunction, b, a, dark)
    }
}

private fun setFunction(
    modules: Array<BooleanArray>,
    isFunction: Array<BooleanArray>,
    row: Int,
    col: Int,
    dark: Boolean,
) {
    modules[row][col] = dark
    isFunction[row][col] = true
}

private fun appendBits(target: MutableList<Boolean>, value: Int, bitCount: Int) {
    for (i in bitCount - BIT_OFFSET_ONE downTo 0) {
        target.add(((value ushr i) and 1) == 1)
    }
}

private fun reedSolomonGenerator(degree: Int): ByteArray {
    val result = ByteArray(degree)
    result[degree - 1] = 1
    var root = 1
    repeat(degree) {
        for (j in 0 until degree) {
            result[j] = gfMultiply(result[j].toInt() and BYTE_MASK, root).toByte()
            if (j + 1 < degree) {
                val next = result[j + 1].toInt() and BYTE_MASK
                result[j] = ((result[j].toInt() and BYTE_MASK) xor next).toByte()
            }
        }
        root = gfMultiply(root, 2)
    }
    return result
}

private fun reedSolomonRemainder(data: ByteArray, generator: ByteArray): ByteArray {
    val result = ByteArray(generator.size)
    for (b in data) {
        val factor = (b.toInt() and BYTE_MASK) xor (result[0].toInt() and BYTE_MASK)
        for (i in 0 until result.size - 1) {
            result[i] = result[i + 1]
        }
        result[result.size - 1] = 0
        for (i in generator.indices) {
            val prod = gfMultiply(generator[i].toInt() and BYTE_MASK, factor)
            result[i] = ((result[i].toInt() and BYTE_MASK) xor prod).toByte()
        }
    }
    return result
}

private fun gfMultiply(x: Int, y: Int): Int {
    var z = 0
    for (i in MSB_SHIFT downTo 0) {
        z = (z shl 1) xor ((z ushr MSB_SHIFT) * GF_MODULUS)
        z = z xor (((y ushr i) and 1) * x)
    }
    return z and (GF_SIZE - 1)
}
