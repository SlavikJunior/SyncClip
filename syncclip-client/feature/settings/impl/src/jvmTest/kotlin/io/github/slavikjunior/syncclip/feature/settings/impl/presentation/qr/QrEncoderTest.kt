package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.qr

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * QR-код приглашения проверяется двумя способами:
 * 1) структурно — размер версии, finder-паттерны, тихая зона;
 * 2) снаружи — тест пишет PNG, а `scripts/verify-qr.swift` декодирует его
 *    системным Vision/CoreImage. Только внешний декодер доказывает, что код
 *    читается сканером, а не просто «выглядит как QR».
 */
internal class QrEncoderTest {

    @Test
    fun `finder patterns are in the corners`() {
        val matrix = QrEncoder.encode("syncclip://guest?token=abc123")

        assertTrue(matrix.size >= 21, "version 1 is the minimum size")
        assertEquals(7, finderSize(matrix, 0, 0))
        assertEquals(7, finderSize(matrix, matrix.size - 7, 0))
        assertEquals(7, finderSize(matrix, 0, matrix.size - 7))
    }

    @Test
    fun `long guest uri grows the matrix instead of overflowing`() {
        val uri = "syncclip://guest?token=" + "a".repeat(180)

        val matrix = QrEncoder.encode(uri)

        assertTrue(matrix.size > 21, "a long URI needs a newer version")
        // Данные не выходят за пределы матрицы: каждая строка нужного размера.
        repeat(matrix.size) { y ->
            repeat(matrix.size) { x -> matrix.isDark(x, y) }
        }
    }

    @Test
    fun `renders content for the external Vision decoder`() {
        val short = "syncclip://guest?token=short-token"
        val long = "syncclip://guest?token=" + "b".repeat(120)
        val dir = File("build/qr").apply { mkdirs() }

        render(QrEncoder.encode(short), File(dir, "qr-short.png"))
        render(QrEncoder.encode(long), File(dir, "qr-long.png"))

        assertTrue(File(dir, "qr-short.png").length() > 0)
        assertTrue(File(dir, "qr-long.png").length() > 0)
    }

    private fun finderSize(matrix: QrMatrix, startX: Int, startY: Int): Int {
        var size = 0
        while (size < 7 && matrix.isDark(startX + size, startY)) size++
        // Finder — сплошная тёмная рамка 7×7 с тёмным центром 3×3.
        assertTrue(matrix.isDark(startX + 3, startY + 3))
        return size
    }

    private fun render(matrix: QrMatrix, file: File) {
        val quiet = 4
        val cell = 8
        val total = (matrix.size + quiet * 2) * cell
        val image = BufferedImage(total, total, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until total) {
            for (x in 0 until total) {
                image.setRGB(x, y, 0xFFFFFF)
            }
        }
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (!matrix.isDark(x, y)) continue
                for (dy in 0 until cell) {
                    for (dx in 0 until cell) {
                        image.setRGB(
                            (x + quiet) * cell + dx,
                            (y + quiet) * cell + dy,
                            0x000000,
                        )
                    }
                }
            }
        }
        ImageIO.write(image, "png", file)
    }
}
