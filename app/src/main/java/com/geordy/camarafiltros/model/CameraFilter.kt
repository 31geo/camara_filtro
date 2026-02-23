package com.geordy.camarafiltros.model

import android.graphics.Bitmap
import android.graphics.ColorMatrix

/**
 * Enum que define los filtros de cámara disponibles.
 * Cada filtro incluye:
 * - displayName: nombre para mostrar en la UI
 * - getColorMatrix(): ColorMatrix para filtrado visual en tiempo real (GPU)
 * - applyToBitmap(): procesamiento de píxeles a nivel de imagen (CPU)
 */
enum class CameraFilter(val displayName: String) {
    NORMAL("Normal"),
    GRAYSCALE("Blanco y Negro"),
    SEPIA("Sepia"),
    INVERTED("Inversión"),
    EMOJI("Emoji 😎");

    /**
     * Indica si este filtro es de tipo overlay (se dibuja sobre la imagen, no modifica píxeles).
     */
    val isOverlayFilter: Boolean get() = this == EMOJI

    /**
     * Retorna el ColorMatrix correspondiente al filtro.
     * Se usa para aplicar el filtro visualmente sobre el PreviewView
     * mediante la capa de hardware del View (procesamiento GPU).
     */
    fun getColorMatrix(): ColorMatrix {
        return when (this) {
            NORMAL -> ColorMatrix() // Matriz identidad, sin cambios
            GRAYSCALE -> ColorMatrix().apply {
                setSaturation(0f) // Elimina toda la saturación → blanco y negro
            }
            SEPIA -> ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            INVERTED -> ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            EMOJI -> ColorMatrix() // Sin modificación de color, el emoji se dibuja como overlay
        }
    }

    /**
     * Aplica el filtro directamente sobre los píxeles de un Bitmap.
     * Demuestra el procesamiento a nivel de píxel utilizado en ImageAnalysis.
     *
     * Para cada píxel se extraen los componentes R, G, B y se aplica
     * la transformación correspondiente al filtro seleccionado.
     *
     * @param source Bitmap original capturado desde ImageAnalysis
     * @return Nuevo Bitmap con el filtro aplicado (o el mismo si es NORMAL)
     */
    fun applyToBitmap(source: Bitmap): Bitmap {
        if (this == NORMAL || this == EMOJI) return source

        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        when (this) {
            GRAYSCALE -> {
                for (i in pixels.indices) {
                    val pixel = pixels[i]
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    // Fórmula de luminancia estándar (ITU-R BT.601)
                    val gray = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                    pixels[i] = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
                }
            }
            SEPIA -> {
                for (i in pixels.indices) {
                    val pixel = pixels[i]
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    // Transformación sepia aplicada a cada canal RGB
                    val newR = minOf(255, (0.393 * r + 0.769 * g + 0.189 * b).toInt())
                    val newG = minOf(255, (0.349 * r + 0.686 * g + 0.168 * b).toInt())
                    val newB = minOf(255, (0.272 * r + 0.534 * g + 0.131 * b).toInt())
                    pixels[i] = (0xFF shl 24) or (newR shl 16) or (newG shl 8) or newB
                }
            }
            INVERTED -> {
                for (i in pixels.indices) {
                    val pixel = pixels[i]
                    val a = (pixel shr 24) and 0xFF
                    // Inversión de cada canal: 255 - valor original
                    val r = 255 - ((pixel shr 16) and 0xFF)
                    val g = 255 - ((pixel shr 8) and 0xFF)
                    val b = 255 - (pixel and 0xFF)
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            else -> { /* NORMAL: sin procesamiento */ }
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, width, 0, 0, width, height)
        return result
    }
}
