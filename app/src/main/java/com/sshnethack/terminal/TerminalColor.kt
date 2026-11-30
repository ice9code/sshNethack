package com.sshnethack.terminal

/**
 * Lightweight terminal color supporting default fg/bg, ANSI 0..255 palette, and 24-bit RGB.
 * Tuned so dark blue (ANSI 4) and dark magenta/cyan remain clearly legible on dark mobile screens.
 */
data class TerminalColor(val type: Int, val value: Int) {

    fun toArgb(isForeground: Boolean, isBold: Boolean = false): Int {
        return when (type) {
            TYPE_DEFAULT -> if (isForeground) {
                if (isBold) 0xFFF8FAFC.toInt() else DEFAULT_FG_ARGB
            } else {
                DEFAULT_BG_ARGB
            }
            TYPE_ANSI -> {
                val idx = if (isForeground && isBold && value in 0..7) value + 8 else value
                ansi256ToArgb(idx.coerceIn(0, 255))
            }
            TYPE_RGB -> (0xFF000000.toInt() or (value and 0x00FFFFFF))
            else -> if (isForeground) DEFAULT_FG_ARGB else DEFAULT_BG_ARGB
        }
    }

    companion object {
        const val TYPE_DEFAULT = 0
        const val TYPE_ANSI = 1
        const val TYPE_RGB = 2

        const val DEFAULT_FG_ARGB: Int = 0xFFE6EDF3.toInt()
        const val DEFAULT_BG_ARGB: Int = 0xFF0D1117.toInt()

        val DEFAULT_FG = TerminalColor(TYPE_DEFAULT, 0)
        val DEFAULT_BG = TerminalColor(TYPE_DEFAULT, 1)

        fun ansi(index: Int): TerminalColor = TerminalColor(TYPE_ANSI, index.coerceIn(0, 255))

        fun rgb(r: Int, g: Int, b: Int): TerminalColor {
            val packed = ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
            return TerminalColor(TYPE_RGB, packed)
        }

        // NetHack-legible 16-color ANSI palette (color 4 blue brightened from #0000AA to #4C8DFF)
        private val ANSI_16 = intArrayOf(
            0xFF0D1117.toInt(), // 0 Black
            0xFFE05252.toInt(), // 1 Red
            0xFF3FB950.toInt(), // 2 Green
            0xFFD29922.toInt(), // 3 Brown / Yellow
            0xFF4C8DFF.toInt(), // 4 Blue (legible on dark bg for fountains/gems/monsters)
            0xFFBC8CFF.toInt(), // 5 Magenta
            0xFF39C5CF.toInt(), // 6 Cyan
            0xFFC9D1D9.toInt(), // 7 Light Gray
            0xFF6E7681.toInt(), // 8 Dark Gray / Bright Black
            0xFFFF7B72.toInt(), // 9 Bright Red
            0xFF56D364.toInt(), // 10 Bright Green
            0xFFF0B429.toInt(), // 11 Bright Yellow
            0xFF79C0FF.toInt(), // 12 Bright Blue
            0xFFD2A8FF.toInt(), // 13 Bright Magenta
            0xFF56D4DD.toInt(), // 14 Bright Cyan
            0xFFFFFFFF.toInt()  // 15 Bright White
        )

        private val CUBE_STEPS = intArrayOf(0x00, 0x5F, 0x87, 0xAF, 0xD7, 0xFF)

        fun ansi256ToArgb(index: Int): Int {
            if (index < 16) return ANSI_16[index]
            if (index in 16..231) {
                val c = index - 16
                val r = CUBE_STEPS[(c / 36) % 6]
                val g = CUBE_STEPS[(c / 6) % 6]
                val b = CUBE_STEPS[c % 6]
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            val gray = 8 + (index - 232) * 10
            val clamped = gray.coerceIn(0, 255)
            return (0xFF shl 24) or (clamped shl 16) or (clamped shl 8) or clamped
        }
    }
}
