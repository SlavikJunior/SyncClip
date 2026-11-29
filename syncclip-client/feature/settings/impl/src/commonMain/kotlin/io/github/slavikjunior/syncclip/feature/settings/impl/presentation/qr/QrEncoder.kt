package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.qr

/**
 * Минимальный QR-генератор (US-025): byte mode, коррекция M, версии 1–10.
 *
 * Своя реализация вместо библиотеки: по правилам проекта новая зависимость
 * требует отдельного согласования, а приглашению гостя достаточно одного
 * короткого ASCII-URI (≤ 213 байт). Матрица возвращается как есть — рендер
 * делает Compose, поэтому код не зависит от UI и тестируется отдельно.
 */
internal object QrEncoder {

    private const val EC_LEVEL_M_BITS = 0b00

    /** Ёмкость данных (кодовых слов) для версий 1–10 при уровне M. */
    private val dataCodewords = intArrayOf(0, 16, 28, 44, 64, 86, 108, 124, 154, 182, 216)

    /** Структура блоков: (число блоков, кодовых слов в блоке) × 2 группы + ECC. */
    private val blocks: Map<Int, BlockSpec> = mapOf(
        1 to BlockSpec(1, 16, 0, 0, 10),
        2 to BlockSpec(1, 28, 0, 0, 16),
        3 to BlockSpec(1, 44, 0, 0, 26),
        4 to BlockSpec(2, 32, 0, 0, 18),
        5 to BlockSpec(2, 43, 0, 0, 24),
        6 to BlockSpec(4, 27, 0, 0, 16),
        7 to BlockSpec(4, 31, 0, 0, 18),
        8 to BlockSpec(2, 38, 2, 39, 22),
        9 to BlockSpec(3, 36, 2, 37, 22),
        10 to BlockSpec(4, 43, 1, 44, 26),
    )

    private val alignmentCenters: Map<Int, IntArray> = mapOf(
        2 to intArrayOf(6, 18),
        3 to intArrayOf(6, 22),
        4 to intArrayOf(6, 26),
        5 to intArrayOf(6, 30),
        6 to intArrayOf(6, 34),
        7 to intArrayOf(6, 22, 38),
        8 to intArrayOf(6, 24, 42),
        9 to intArrayOf(6, 26, 46),
        10 to intArrayOf(6, 28, 50),
    )

    /** Кодирует [payload] (ASCII/UTF-8) и возвращает квадратную матрицу. */
    fun encode(payload: String): QrMatrix {
        val bytes = payload.encodeToByteArray()
        val version = chooseVersion(bytes.size)
        val spec = requireNotNull(blocks[version])
        val capacityBits = dataCodewords[version] * 8
        val countBits = if (version <= 9) 8 else 16

        val bits = BitBuffer()
        bits.append(0b0100, 4)
        bits.append(bytes.size, countBits)
        bytes.forEach { byte -> bits.append(byte.toInt() and 0xFF, 8) }
        // Терминатор: до 4 нулей, затем выравнивание по байту.
        bits.append(0, minOf(4, capacityBits - bits.size))
        while (bits.size % 8 != 0) bits.append(0, 1)
        var pad = 0
        while (bits.size < capacityBits) {
            bits.append(if (pad % 2 == 0) 0xEC else 0x11, 8)
            pad++
        }

        val data = bits.toByteArray()
        val dataBlocks = splitBlocks(data, spec)
        val ecBlocks = dataBlocks.map { rsRemainder(it, spec.ecPerBlock) }
        val interleaved = interleave(dataBlocks, ecBlocks, spec)

        val matrix = MatrixBuilder(size = 17 + version * 4)
        matrix.drawFunctionPatterns(version)
        matrix.placeData(interleaved)
        matrix.drawFormatInfo(mask = 0)
        if (version >= 7) matrix.drawVersionInfo(version)
        return matrix.finish()
    }

    private fun chooseVersion(byteCount: Int): Int {
        for (version in 1..10) {
            val countBits = if (version <= 9) 8 else 16
            val required = 4 + countBits + byteCount * 8
            if (required <= dataCodewords[version] * 8) return version
        }
        error("Guest invite is too long for a QR code: $byteCount bytes")
    }

    private fun splitBlocks(data: ByteArray, spec: BlockSpec): List<ByteArray> {
        val result = ArrayList<ByteArray>(spec.group1Blocks + spec.group2Blocks)
        var offset = 0
        repeat(spec.group1Blocks) {
            result += data.copyOfRange(offset, offset + spec.group1Data)
            offset += spec.group1Data
        }
        repeat(spec.group2Blocks) {
            result += data.copyOfRange(offset, offset + spec.group2Data)
            offset += spec.group2Data
        }
        return result
    }

    private fun interleave(
        dataBlocks: List<ByteArray>,
        ecBlocks: List<ByteArray>,
        spec: BlockSpec,
    ): ByteArray {
        val out = ArrayList<Byte>(spec.totalCodewords)
        val maxData = dataBlocks.maxOf { it.size }
        for (index in 0 until maxData) {
            dataBlocks.forEach { block ->
                if (index < block.size) out += block[index]
            }
        }
        for (index in 0 until spec.ecPerBlock) {
            ecBlocks.forEach { block -> out += block[index] }
        }
        return out.toByteArray()
    }

    // ---- Reed–Solomon над GF(256), примитивный полином 0x11D ----

    private val exp = IntArray(512)
    private val log = IntArray(256)

    init {
        var value = 1
        for (index in 0 until 255) {
            exp[index] = value
            log[value] = index
            value = value shl 1
            if (value and 0x100 != 0) value = value xor 0x11D
        }
        for (index in 255 until 512) exp[index] = exp[index - 255]
    }

    private fun multiply(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return exp[log[a] + log[b]]
    }

    private fun generator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (index in 0 until degree) {
            val next = IntArray(poly.size + 1)
            for (position in poly.indices) {
                next[position] = next[position] xor poly[position]
                next[position + 1] = next[position + 1] xor multiply(poly[position], exp[index])
            }
            poly = next
        }
        return poly
    }

    private fun rsRemainder(data: ByteArray, degree: Int): ByteArray {
        val gen = generator(degree)
        val remainder = IntArray(degree)
        for (byte in data) {
            val factor = (byte.toInt() and 0xFF) xor remainder[0]
            for (index in 0 until degree - 1) remainder[index] = remainder[index + 1]
            remainder[degree - 1] = 0
            for (index in 0 until degree) {
                remainder[index] = remainder[index] xor multiply(gen[index + 1], factor)
            }
        }
        return ByteArray(degree) { index -> remainder[index].toByte() }
    }

    private class BlockSpec(
        val group1Blocks: Int,
        val group1Data: Int,
        val group2Blocks: Int,
        val group2Data: Int,
        val ecPerBlock: Int,
    ) {
        val totalCodewords: Int
            get() = (group1Blocks * group1Data) + (group2Blocks * group2Data) +
                ((group1Blocks + group2Blocks) * ecPerBlock)
    }

    private class BitBuffer {
        private val bits = ArrayList<Boolean>(512)

        val size: Int get() = bits.size

        fun append(value: Int, length: Int) {
            for (shift in length - 1 downTo 0) {
                bits += (value ushr shift) and 1 == 1
            }
        }

        fun toByteArray(): ByteArray {
            require(bits.size % 8 == 0)
            val bytes = ByteArray(bits.size / 8)
            bits.forEachIndexed { index, bit ->
                if (bit) {
                    bytes[index / 8] = (bytes[index / 8].toInt() or (0x80 ushr (index % 8))).toByte()
                }
            }
            return bytes
        }
    }

    private class MatrixBuilder(val size: Int) {
        private val modules = Array(size) { BooleanArray(size) }
        private val reserved = Array(size) { BooleanArray(size) }

        fun drawFunctionPatterns(version: Int) {
            for (index in 0 until size) {
                setFunction(6, index, index % 2 == 0)
                setFunction(index, 6, index % 2 == 0)
            }
            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)
            alignmentCenters[version]?.let { centers -> drawAlignment(centers) }
            // Резерв под format info (две копии) и version info (с 7-й версии).
            for (index in 0 until 9) {
                reserve(8, index)
                reserve(index, 8)
            }
            for (index in 0 until 8) {
                reserve(size - 1 - index, 8)
                reserve(8, size - 1 - index)
            }
            if (version >= 7) {
                for (index in 0 until 18) {
                    val a = size - 11 + index % 3
                    val b = index / 3
                    reserve(a, b)
                    reserve(b, a)
                }
            }
        }

        fun placeData(codewords: ByteArray) {
            var bitIndex = 0
            var upward = true
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5 // столбец тайминга пропускается
                for (step in 0 until size) {
                    val y = if (upward) size - 1 - step else step
                    for (column in 0..1) {
                        val x = right - column
                        if (reserved[y][x]) continue
                        val bit = if (bitIndex < codewords.size * 8) {
                            (codewords[bitIndex / 8].toInt() ushr (7 - bitIndex % 8)) and 1
                        } else {
                            0
                        }
                        // Маска 0: (x + y) % 2 == 0.
                        val masked = bit xor (if ((x + y) % 2 == 0) 1 else 0)
                        modules[y][x] = masked == 1
                        bitIndex++
                    }
                }
                upward = !upward
                right -= 2
            }
        }

        fun drawFormatInfo(mask: Int) {
            val data = (EC_LEVEL_M_BITS shl 3) or mask
            var value = data shl 10
            val generator = 0x537
            for (bit in 14 downTo 10) {
                if (value and (1 shl bit) != 0) value = value xor (generator shl (bit - 10))
            }
            val format = ((data shl 10) or value) xor 0x5412

            for (index in 0..5) setFunction(8, index, bit(format, index))
            setFunction(8, 7, bit(format, 6))
            setFunction(8, 8, bit(format, 7))
            setFunction(7, 8, bit(format, 8))
            for (index in 9..14) setFunction(14 - index, 8, bit(format, index))

            for (index in 0..7) setFunction(size - 1 - index, 8, bit(format, index))
            for (index in 8..14) setFunction(8, size - 15 + index, bit(format, index))
            // Тёмный модуль — всегда тёмный.
            setFunction(8, size - 8, true)
        }

        fun drawVersionInfo(version: Int) {
            var value = version shl 12
            val generator = 0x1F25
            for (bit in 17 downTo 12) {
                if (value and (1 shl bit) != 0) value = value xor (generator shl (bit - 12))
            }
            val bits = (version shl 12) or value
            for (index in 0 until 18) {
                val dark = (bits ushr index) and 1 == 1
                val a = size - 11 + index % 3
                val b = index / 3
                setFunction(a, b, dark)
                setFunction(b, a, dark)
            }
        }

        fun finish(): QrMatrix = QrMatrix(size = size, modules = modules)

        private fun drawFinder(centerX: Int, centerY: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val x = centerX + dx
                    val y = centerY + dy
                    if (x !in 0 until size || y !in 0 until size) continue
                    val distance = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunction(x, y, distance != 2 && distance != 4)
                }
            }
        }

        private fun drawAlignment(centers: IntArray) {
            centers.forEach { centerY ->
                centers.forEach { centerX ->
                    // Углы с finder-паттернами пропускаются.
                    val nearFinder = (centerX <= 7 && centerY <= 7) ||
                        (centerX >= size - 8 && centerY <= 7) ||
                        (centerX <= 7 && centerY >= size - 8)
                    if (nearFinder) return@forEach
                    for (dy in -2..2) {
                        for (dx in -2..2) {
                            val distance = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                            setFunction(centerX + dx, centerY + dy, distance != 1)
                        }
                    }
                }
            }
        }

        private fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x !in 0 until size || y !in 0 until size) return
            modules[y][x] = dark
            reserved[y][x] = true
        }

        private fun reserve(x: Int, y: Int) {
            if (x !in 0 until size || y !in 0 until size) return
            reserved[y][x] = true
        }

        private fun bit(value: Int, index: Int): Boolean = (value ushr index) and 1 == 1
    }
}

/** Готовая матрица QR-кода: `true` — тёмный модуль. */
internal class QrMatrix(
    val size: Int,
    private val modules: Array<BooleanArray>,
) {
    fun isDark(x: Int, y: Int): Boolean = modules[y][x]
}
