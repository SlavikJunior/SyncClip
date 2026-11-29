package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.qr.QrMatrix

/** Тихая зона вокруг QR: без неё сканеры не находят границы кода. */
private const val QUIET_ZONE_MODULES = 4

/**
 * Рендер QR-матрицы (US-025).
 *
 * canvas рисует квадраты без сглаживания: модули остаются резкими при любом
 * размере, а белая тихая зона входит в композицию.
 */
@Composable
internal fun QrCodeImage(
    matrix: QrMatrix,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
) {
    val totalModules = matrix.size + QUIET_ZONE_MODULES * 2
    Canvas(
        modifier = modifier
            .size(size)
            .background(Color.White)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val cell = this.size.minDimension / totalModules
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (!matrix.isDark(x, y)) continue
                drawRect(
                    color = Color.Black,
                    topLeft = Offset(
                        x = (x + QUIET_ZONE_MODULES) * cell,
                        y = (y + QUIET_ZONE_MODULES) * cell,
                    ),
                    size = Size(cell, cell),
                )
            }
        }
    }
}
