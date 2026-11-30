package com.sshnethack.terminal

data class TerminalCell(
    val codePoint: Int = ' '.code,
    val fg: TerminalColor = TerminalColor.DEFAULT_FG,
    val bg: TerminalColor = TerminalColor.DEFAULT_BG,
    val attrs: Int = 0
) {
    val isBold: Boolean get() = (attrs and ATTR_BOLD) != 0
    val isDim: Boolean get() = (attrs and ATTR_DIM) != 0
    val isItalic: Boolean get() = (attrs and ATTR_ITALIC) != 0
    val isUnderline: Boolean get() = (attrs and ATTR_UNDERLINE) != 0
    val isInverse: Boolean get() = (attrs and ATTR_INVERSE) != 0

    fun charString(): String {
        if (codePoint <= 0x20) return " "
        return String(Character.toChars(codePoint))
    }

    fun resolvedFgArgb(): Int {
        val raw = if (isInverse) {
            bg.toArgb(isForeground = false, isBold = false)
        } else {
            fg.toArgb(isForeground = true, isBold = isBold)
        }
        return if (isDim) dimArgb(raw) else raw
    }

    fun resolvedBgArgb(): Int {
        return if (isInverse) {
            fg.toArgb(isForeground = true, isBold = isBold)
        } else {
            bg.toArgb(isForeground = false, isBold = false)
        }
    }

    companion object {
        const val ATTR_BOLD = 1 shl 0
        const val ATTR_DIM = 1 shl 1
        const val ATTR_ITALIC = 1 shl 2
        const val ATTR_UNDERLINE = 1 shl 3
        const val ATTR_INVERSE = 1 shl 4
        const val ATTR_BLINK = 1 shl 5

        val EMPTY = TerminalCell()

        private fun dimArgb(argb: Int): Int {
            val r = (((argb ushr 16) and 0xFF) * 2) / 3
            val g = (((argb ushr 8) and 0xFF) * 2) / 3
            val b = ((argb and 0xFF) * 2) / 3
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}

data class TerminalSnapshot(
    val version: Long,
    val cols: Int,
    val rows: Int,
    val cells: List<List<TerminalCell>>,
    val cursorRow: Int,
    val cursorCol: Int,
    val cursorVisible: Boolean,
    val applicationCursorKeys: Boolean
) {
    fun getRowText(row: Int): String {
        if (row !in 0 until rows) return ""
        val rowCells = cells[row]
        val sb = StringBuilder(cols)
        for (cell in rowCells) {
            if (cell.codePoint <= 0x20) {
                sb.append(' ')
            } else {
                sb.appendCodePoint(cell.codePoint)
            }
        }
        return sb.toString()
    }

    fun getTrimmedRowText(row: Int): String = getRowText(row).trimEnd()

    companion object {
        fun empty(cols: Int = 80, rows: Int = 24): TerminalSnapshot {
            val grid = List(rows) { List(cols) { TerminalCell.EMPTY } }
            return TerminalSnapshot(
                version = 0L,
                cols = cols,
                rows = rows,
                cells = grid,
                cursorRow = 0,
                cursorCol = 0,
                cursorVisible = true,
                applicationCursorKeys = false
            )
        }
    }
}
