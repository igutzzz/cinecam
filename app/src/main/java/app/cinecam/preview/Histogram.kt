package app.cinecam.preview

/** 64-bin Rec.709 luma histogram of RGBA8 pixels (glReadPixels output). */
object Histogram {
    fun bin(rgba: ByteArray): IntArray {
        val bins = IntArray(64)
        for (i in rgba.indices step 4) {
            val r = rgba[i].toInt() and 255
            val g = rgba[i + 1].toInt() and 255
            val b = rgba[i + 2].toInt() and 255
            val y = (0.2126 * r + 0.7152 * g + 0.0722 * b).toInt().coerceIn(0, 255)
            bins[y / 4]++
        }
        return bins
    }
}
