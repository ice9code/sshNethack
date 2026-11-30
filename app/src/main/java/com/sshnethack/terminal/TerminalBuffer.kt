package com.sshnethack.terminal

/**
 * Mutable primary + alternate screen buffer with scroll regions, VT100 delayed wrap,
 * saved cursor states, and lock-free snapshot creation.
 */
class TerminalBuffer(
    cols: Int = 80,
    rows: Int = 24
) {
    var cols: Int = cols.coerceAtLeast(20)
        private set
    var rows: Int = rows.coerceAtLeast(10)
        private set

    private var primaryGrid: Array<Array<TerminalCell>> = createGrid(this.cols, this.rows)
    private var altGrid: Array<Array<TerminalCell>> = createGrid(this.cols, this.rows)

    var usingAlternate: Boolean = false
        private set

    private val activeGrid: Array<Array<TerminalCell>>
        get() = if (usingAlternate) altGrid else primaryGrid

    var cursorRow: Int = 0
        private set
    var cursorCol: Int = 0
        private set
    var cursorVisible: Boolean = true
    var wrapPending: Boolean = false

    var scrollTop: Int = 0
        private set
    var scrollBottom: Int = this.rows - 1
        private set

    var currentFg: TerminalColor = TerminalColor.DEFAULT_FG
    var currentBg: TerminalColor = TerminalColor.DEFAULT_BG
    var currentAttrs: Int = 0

    var g0Charset: Int = CHARSET_ASCII
    var g1Charset: Int = CHARSET_ASCII
    var useG1: Boolean = false

    var originMode: Boolean = false
    var autoWrap: Boolean = true
    var applicationCursorKeys: Boolean = false
    var applicationKeypad: Boolean = false

    private data class SavedCursor(
        val row: Int = 0,
        val col: Int = 0,
        val fg: TerminalColor = TerminalColor.DEFAULT_FG,
        val bg: TerminalColor = TerminalColor.DEFAULT_BG,
        val attrs: Int = 0,
        val g0: Int = CHARSET_ASCII,
        val g1: Int = CHARSET_ASCII,
        val useG1: Boolean = false,
        val originMode: Boolean = false,
        val wrapPending: Boolean = false
    )

    private var savedPrimary = SavedCursor()
    private var savedAlt = SavedCursor()

    private var versionCounter: Long = 1L

    private fun blankCell(): TerminalCell = TerminalCell(
        codePoint = ' '.code,
        fg = TerminalColor.DEFAULT_FG,
        bg = currentBg,
        attrs = 0
    )

    fun reset() {
        primaryGrid = createGrid(cols, rows)
        altGrid = createGrid(cols, rows)
        usingAlternate = false
        cursorRow = 0
        cursorCol = 0
        cursorVisible = true
        wrapPending = false
        scrollTop = 0
        scrollBottom = rows - 1
        currentFg = TerminalColor.DEFAULT_FG
        currentBg = TerminalColor.DEFAULT_BG
        currentAttrs = 0
        g0Charset = CHARSET_ASCII
        g1Charset = CHARSET_ASCII
        useG1 = false
        originMode = false
        autoWrap = true
        applicationCursorKeys = false
        applicationKeypad = false
        savedPrimary = SavedCursor()
        savedAlt = SavedCursor()
        versionCounter++
    }

    fun resize(newCols: Int, newRows: Int) {
        val c = newCols.coerceAtLeast(20)
        val r = newRows.coerceAtLeast(10)
        if (c == cols && r == rows) return
        val newPrimary = createGrid(c, r)
        val newAlt = createGrid(c, r)
        val copyRows = minOf(rows, r)
        val copyCols = minOf(cols, c)
        for (y in 0 until copyRows) {
            for (x in 0 until copyCols) {
                newPrimary[y][x] = primaryGrid[y][x]
                newAlt[y][x] = altGrid[y][x]
            }
        }
        cols = c
        rows = r
        primaryGrid = newPrimary
        altGrid = newAlt
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        wrapPending = false
        versionCounter++
    }

    fun saveCursor() {
        val state = SavedCursor(
            row = cursorRow,
            col = cursorCol,
            fg = currentFg,
            bg = currentBg,
            attrs = currentAttrs,
            g0 = g0Charset,
            g1 = g1Charset,
            useG1 = useG1,
            originMode = originMode,
            wrapPending = wrapPending
        )
        if (usingAlternate) savedAlt = state else savedPrimary = state
    }

    fun restoreCursor() {
        val state = if (usingAlternate) savedAlt else savedPrimary
        cursorRow = state.row.coerceIn(0, rows - 1)
        cursorCol = state.col.coerceIn(0, cols - 1)
        currentFg = state.fg
        currentBg = state.bg
        currentAttrs = state.attrs
        g0Charset = state.g0
        g1Charset = state.g1
        useG1 = state.useG1
        originMode = state.originMode
        wrapPending = state.wrapPending
    }

    fun switchAlternateScreen(enable: Boolean, clearAlt: Boolean = true) {
        if (enable == usingAlternate) return
        if (enable) {
            saveCursor()
            usingAlternate = true
            if (clearAlt) {
                altGrid = createGrid(cols, rows)
            }
            scrollTop = 0
            scrollBottom = rows - 1
            cursorRow = 0
            cursorCol = 0
            wrapPending = false
        } else {
            usingAlternate = false
            scrollTop = 0
            scrollBottom = rows - 1
            restoreCursor()
        }
        versionCounter++
    }

    fun setScrollRegion(top1Based: Int, bottom1Based: Int) {
        val t = (top1Based - 1).coerceIn(0, rows - 1)
        val b = (bottom1Based - 1).coerceIn(0, rows - 1)
        if (t < b) {
            scrollTop = t
            scrollBottom = b
        } else {
            scrollTop = 0
            scrollBottom = rows - 1
        }
        setCursorPosition(0, 0)
    }

    fun setCursorPosition(row0Based: Int, col0Based: Int) {
        val minRow = if (originMode) scrollTop else 0
        val maxRow = if (originMode) scrollBottom else rows - 1
        val targetRow = (if (originMode) scrollTop + row0Based else row0Based).coerceIn(minRow, maxRow)
        cursorRow = targetRow
        cursorCol = col0Based.coerceIn(0, cols - 1)
        wrapPending = false
    }

    fun moveCursorRelative(dRow: Int, dCol: Int) {
        val minRow = if (cursorRow in scrollTop..scrollBottom) scrollTop else 0
        val maxRow = if (cursorRow in scrollTop..scrollBottom) scrollBottom else rows - 1
        val targetRow = if (dRow != 0) {
            (cursorRow + dRow).coerceIn(minRow, maxRow)
        } else {
            cursorRow
        }
        cursorRow = targetRow
        cursorCol = (cursorCol + dCol).coerceIn(0, cols - 1)
        wrapPending = false
    }

    fun carriageReturn() {
        cursorCol = 0
        wrapPending = false
    }

    fun backspace() {
        if (wrapPending) {
            wrapPending = false
        } else if (cursorCol > 0) {
            cursorCol--
        }
    }

    fun tab() {
        wrapPending = false
        val nextStop = ((cursorCol / 8) + 1) * 8
        cursorCol = nextStop.coerceAtMost(cols - 1)
    }

    fun lineFeed() {
        wrapPending = false
        if (cursorRow == scrollBottom) {
            scrollUp(scrollTop, scrollBottom, 1)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
        versionCounter++
    }

    fun reverseIndex() {
        wrapPending = false
        if (cursorRow == scrollTop) {
            scrollDown(scrollTop, scrollBottom, 1)
        } else if (cursorRow > 0) {
            cursorRow--
        }
        versionCounter++
    }

    fun scrollUp(top: Int = scrollTop, bottom: Int = scrollBottom, count: Int = 1) {
        val grid = activeGrid
        val n = count.coerceIn(1, bottom - top + 1)
        for (r in top..(bottom - n)) {
            grid[r] = grid[r + n]
        }
        for (r in (bottom - n + 1)..bottom) {
            val blank = blankCell()
            grid[r] = Array(cols) { blank }
        }
        versionCounter++
    }

    fun scrollDown(top: Int = scrollTop, bottom: Int = scrollBottom, count: Int = 1) {
        val grid = activeGrid
        val n = count.coerceIn(1, bottom - top + 1)
        for (r in bottom downTo (top + n)) {
            grid[r] = grid[r - n]
        }
        for (r in top until (top + n)) {
            val blank = blankCell()
            grid[r] = Array(cols) { blank }
        }
        versionCounter++
    }

    fun putCodePoint(rawCodePoint: Int) {
        val activeCharset = if (useG1) g1Charset else g0Charset
        val mapped = if (activeCharset == CHARSET_DEC_SPECIAL) {
            mapDecSpecialGraphics(rawCodePoint)
        } else {
            rawCodePoint
        }

        if (wrapPending && autoWrap) {
            cursorCol = 0
            lineFeed()
        }

        val grid = activeGrid
        grid[cursorRow][cursorCol] = TerminalCell(
            codePoint = mapped,
            fg = currentFg,
            bg = currentBg,
            attrs = currentAttrs
        )

        if (cursorCol >= cols - 1) {
            if (autoWrap) {
                wrapPending = true
            }
        } else {
            cursorCol++
        }
        versionCounter++
    }

    fun eraseInDisplay(mode: Int) {
        wrapPending = false
        val grid = activeGrid
        val blank = blankCell()
        when (mode) {
            0 -> {
                for (c in cursorCol until cols) grid[cursorRow][c] = blank
                for (r in (cursorRow + 1) until rows) {
                    grid[r] = Array(cols) { blank }
                }
            }
            1 -> {
                for (r in 0 until cursorRow) {
                    grid[r] = Array(cols) { blank }
                }
                for (c in 0..cursorCol) grid[cursorRow][c] = blank
            }
            2, 3 -> {
                for (r in 0 until rows) {
                    grid[r] = Array(cols) { blank }
                }
            }
        }
        versionCounter++
    }

    fun eraseInLine(mode: Int) {
        wrapPending = false
        val row = activeGrid[cursorRow]
        val blank = blankCell()
        when (mode) {
            0 -> for (c in cursorCol until cols) row[c] = blank
            1 -> for (c in 0..cursorCol) row[c] = blank
            2 -> for (c in 0 until cols) row[c] = blank
        }
        versionCounter++
    }

    fun eraseCharacters(count: Int) {
        wrapPending = false
        val row = activeGrid[cursorRow]
        val blank = blankCell()
        val end = (cursorCol + count.coerceAtLeast(1)).coerceAtMost(cols)
        for (c in cursorCol until end) {
            row[c] = blank
        }
        versionCounter++
    }

    fun insertBlankCharacters(count: Int) {
        wrapPending = false
        val row = activeGrid[cursorRow]
        val n = count.coerceIn(1, cols - cursorCol)
        for (c in (cols - 1) downTo (cursorCol + n)) {
            row[c] = row[c - n]
        }
        val blank = blankCell()
        for (c in cursorCol until (cursorCol + n)) {
            row[c] = blank
        }
        versionCounter++
    }

    fun deleteCharacters(count: Int) {
        wrapPending = false
        val row = activeGrid[cursorRow]
        val n = count.coerceIn(1, cols - cursorCol)
        for (c in cursorCol until (cols - n)) {
            row[c] = row[c + n]
        }
        val blank = blankCell()
        for (c in (cols - n) until cols) {
            row[c] = blank
        }
        versionCounter++
    }

    fun insertLines(count: Int) {
        if (cursorRow !in scrollTop..scrollBottom) return
        wrapPending = false
        scrollDown(cursorRow, scrollBottom, count.coerceAtLeast(1))
    }

    fun deleteLines(count: Int) {
        if (cursorRow !in scrollTop..scrollBottom) return
        wrapPending = false
        scrollUp(cursorRow, scrollBottom, count.coerceAtLeast(1))
    }

    fun snapshot(): TerminalSnapshot {
        val grid = activeGrid
        val copy = ArrayList<List<TerminalCell>>(rows)
        for (r in 0 until rows) {
            copy.add(grid[r].toList())
        }
        return TerminalSnapshot(
            version = versionCounter,
            cols = cols,
            rows = rows,
            cells = copy,
            cursorRow = cursorRow,
            cursorCol = cursorCol,
            cursorVisible = cursorVisible,
            applicationCursorKeys = applicationCursorKeys
        )
    }

    companion object {
        const val CHARSET_ASCII = 0
        const val CHARSET_DEC_SPECIAL = 1

        private fun createGrid(cols: Int, rows: Int): Array<Array<TerminalCell>> {
            return Array(rows) { Array(cols) { TerminalCell.EMPTY } }
        }

        /**
         * VT100 DEC Special Graphics character set (ESC ( 0) used by NetHack DECgraphics.
         */
        fun mapDecSpecialGraphics(cp: Int): Int = when (cp.toChar()) {
            '`' -> '◆'.code
            'a' -> '▒'.code
            'f' -> '°'.code
            'g' -> '±'.code
            'j' -> '┘'.code
            'k' -> '┐'.code
            'l' -> '┌'.code
            'm' -> '└'.code
            'n' -> '┼'.code
            'o' -> '⎺'.code
            'p' -> '⎻'.code
            'q' -> '─'.code
            'r' -> '⎼'.code
            's' -> '⎽'.code
            't' -> '├'.code
            'u' -> '┤'.code
            'v' -> '┴'.code
            'w' -> '┬'.code
            'x' -> '│'.code
            'y' -> '≤'.code
            'z' -> '≥'.code
            '{' -> 'π'.code
            '|' -> '≠'.code
            '}' -> '£'.code
            '~' -> '·'.code
            else -> cp
        }
    }
}
