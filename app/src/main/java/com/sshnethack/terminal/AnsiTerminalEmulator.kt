package com.sshnethack.terminal

/**
 * Pure-Kotlin VT100 / ANSI / xterm-256color terminal emulator with stateful UTF-8 decoding
 * across packet boundaries so split UTF-8 glyphs (e.g., NetHack UTF8graphics walls) never corrupt.
 */
class AnsiTerminalEmulator(
    cols: Int = 80,
    rows: Int = 24,
    private val onWriteBack: (ByteArray) -> Unit = {},
    private val onBell: () -> Unit = {}
) {
    val buffer = TerminalBuffer(cols, rows)

    // Stateful UTF-8 decoder across arbitrary read() byte chunks
    private var utf8CodePoint = 0
    private var utf8Remaining = 0
    private var utf8MinCodePoint = 0

    // Escape parser state
    private var state = STATE_GROUND
    private val csiBuilder = StringBuilder(32)
    private var escIntermediate: Char = '\u0000'
    private var lastGraphicCodePoint: Int = ' '.code

    @Synchronized
    fun resize(cols: Int, rows: Int) {
        buffer.resize(cols, rows)
    }

    @Synchronized
    fun reset() {
        utf8CodePoint = 0
        utf8Remaining = 0
        state = STATE_GROUND
        csiBuilder.setLength(0)
        buffer.reset()
    }

    @Synchronized
    fun snapshot(): TerminalSnapshot = buffer.snapshot()

    @Synchronized
    fun processBytes(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
        val end = (offset + length).coerceAtMost(bytes.size)
        for (i in offset until end) {
            val b = bytes[i].toInt() and 0xFF
            feedUnsignedByte(b)
        }
    }

    fun processText(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        processBytes(bytes)
    }

    private fun feedUnsignedByte(b: Int) {
        if (utf8Remaining > 0) {
            if ((b and 0xC0) == 0x80) {
                utf8CodePoint = (utf8CodePoint shl 6) or (b and 0x3F)
                utf8Remaining--
                if (utf8Remaining == 0) {
                    val cp = if (utf8CodePoint < utf8MinCodePoint || utf8CodePoint in 0xD800..0xDFFF || utf8CodePoint > 0x10FFFF) {
                        0xFFFD
                    } else {
                        utf8CodePoint
                    }
                    processCodePoint(cp)
                }
                return
            } else {
                // Malformed continuation: emit replacement and re-process starter byte
                utf8Remaining = 0
                processCodePoint(0xFFFD)
            }
        }

        when {
            b < 0x80 -> processCodePoint(b)
            (b and 0xE0) == 0xC0 -> {
                utf8CodePoint = b and 0x1F
                utf8Remaining = 1
                utf8MinCodePoint = 0x80
            }
            (b and 0xF0) == 0xE0 -> {
                utf8CodePoint = b and 0x0F
                utf8Remaining = 2
                utf8MinCodePoint = 0x800
            }
            (b and 0xF8) == 0xF0 -> {
                utf8CodePoint = b and 0x07
                utf8Remaining = 3
                utf8MinCodePoint = 0x10000
            }
            else -> processCodePoint(0xFFFD)
        }
    }

    private fun processCodePoint(cp: Int) {
        // C0 controls are executed even inside ESC/CSI sequences in standard VT100
        if (cp < 0x20 && state != STATE_OSC && state != STATE_DCS) {
            when (cp) {
                0x00 -> return
                0x07 -> {
                    onBell()
                    return
                }
                0x08 -> {
                    buffer.backspace()
                    return
                }
                0x09 -> {
                    buffer.tab()
                    return
                }
                0x0A, 0x0B, 0x0C -> {
                    buffer.lineFeed()
                    return
                }
                0x0D -> {
                    buffer.carriageReturn()
                    return
                }
                0x0E -> {
                    buffer.useG1 = true
                    return
                }
                0x0F -> {
                    buffer.useG1 = false
                    return
                }
                0x18, 0x1A -> {
                    // CAN / SUB cancel escape sequence
                    state = STATE_GROUND
                    csiBuilder.setLength(0)
                    return
                }
                0x1B -> {
                    state = STATE_ESC
                    csiBuilder.setLength(0)
                    escIntermediate = '\u0000'
                    return
                }
            }
        }

        when (state) {
            STATE_GROUND -> {
                if (cp >= 0x20 && cp != 0x7F) {
                    lastGraphicCodePoint = cp
                    buffer.putCodePoint(cp)
                }
            }

            STATE_ESC -> handleEsc(cp)
            STATE_ESC_INTERMEDIATE -> handleEscIntermediate(cp)
            STATE_CSI -> handleCsi(cp)

            STATE_OSC -> {
                if (cp == 0x07) {
                    state = STATE_GROUND
                } else if (cp == 0x1B) {
                    state = STATE_OSC_ESC
                }
            }

            STATE_OSC_ESC -> {
                state = STATE_GROUND
                if (cp != '\\'.code) {
                    // Treat ESC + cp as a fresh ESC sequence
                    state = STATE_ESC
                    handleEsc(cp)
                }
            }

            STATE_DCS -> {
                if (cp == 0x1B) {
                    state = STATE_DCS_ESC
                } else if (cp == 0x07) {
                    state = STATE_GROUND
                }
            }

            STATE_DCS_ESC -> {
                state = STATE_GROUND
                if (cp != '\\'.code) {
                    state = STATE_ESC
                    handleEsc(cp)
                }
            }
        }
    }

    private fun handleEsc(cp: Int) {
        val ch = cp.toChar()
        when (ch) {
            '[' -> {
                state = STATE_CSI
                csiBuilder.setLength(0)
            }
            ']' -> state = STATE_OSC
            'P', 'X', '^', '_' -> state = STATE_DCS
            '(', ')', '*', '+', '#' -> {
                escIntermediate = ch
                state = STATE_ESC_INTERMEDIATE
            }
            '7' -> {
                buffer.saveCursor()
                state = STATE_GROUND
            }
            '8' -> {
                buffer.restoreCursor()
                state = STATE_GROUND
            }
            'D' -> {
                buffer.lineFeed()
                state = STATE_GROUND
            }
            'E' -> {
                buffer.carriageReturn()
                buffer.lineFeed()
                state = STATE_GROUND
            }
            'M' -> {
                buffer.reverseIndex()
                state = STATE_GROUND
            }
            'c' -> {
                buffer.reset()
                state = STATE_GROUND
            }
            '=' -> {
                buffer.applicationKeypad = true
                state = STATE_GROUND
            }
            '>' -> {
                buffer.applicationKeypad = false
                state = STATE_GROUND
            }
            else -> state = STATE_GROUND
        }
    }

    private fun handleEscIntermediate(cp: Int) {
        val ch = cp.toChar()
        val charset = if (ch == '0') {
            TerminalBuffer.CHARSET_DEC_SPECIAL
        } else {
            TerminalBuffer.CHARSET_ASCII
        }
        when (escIntermediate) {
            '(' -> buffer.g0Charset = charset
            ')' -> buffer.g1Charset = charset
        }
        state = STATE_GROUND
    }

    private fun handleCsi(cp: Int) {
        if (cp in 0x40..0x7E) {
            val rawParams = csiBuilder.toString()
            state = STATE_GROUND
            csiBuilder.setLength(0)
            dispatchCsi(rawParams, cp.toChar())
        } else if (csiBuilder.length < 64) {
            csiBuilder.append(cp.toChar())
        } else {
            // Guard against runaway broken CSI
            state = STATE_GROUND
            csiBuilder.setLength(0)
        }
    }

    private fun dispatchCsi(raw: String, finalChar: Char) {
        var prefix = '\u0000'
        var body = raw
        if (body.isNotEmpty() && (body[0] == '?' || body[0] == '>' || body[0] == '!')) {
            prefix = body[0]
            body = body.substring(1)
        }
        // Strip trailing intermediate bytes like space in CSI Ps SP q
        val cleanBody = body.trimEnd { it in ' '..'/' }
        val params = parseCsiParams(cleanBody)

        if (prefix == '?') {
            handleDecPrivateCsi(params, finalChar)
            return
        }
        if (prefix == '>') {
            if (finalChar == 'c') {
                onWriteBack("\u001b[>0;10;0c".toByteArray(Charsets.US_ASCII))
            }
            return
        }

        val p0 = params.getOrElse(0) { 0 }
        val p1 = params.getOrElse(1) { 0 }

        when (finalChar) {
            'A' -> buffer.moveCursorRelative(-(p0.coerceAtLeast(1)), 0)
            'B', 'e' -> buffer.moveCursorRelative(p0.coerceAtLeast(1), 0)
            'C', 'a' -> buffer.moveCursorRelative(0, p0.coerceAtLeast(1))
            'D' -> buffer.moveCursorRelative(0, -(p0.coerceAtLeast(1)))
            'E' -> {
                buffer.carriageReturn()
                buffer.moveCursorRelative(p0.coerceAtLeast(1), 0)
            }
            'F' -> {
                buffer.carriageReturn()
                buffer.moveCursorRelative(-(p0.coerceAtLeast(1)), 0)
            }
            'G', '`' -> buffer.setCursorPosition(buffer.cursorRow, (p0.coerceAtLeast(1)) - 1)
            'd' -> buffer.setCursorPosition((p0.coerceAtLeast(1)) - 1, buffer.cursorCol)
            'H', 'f' -> {
                val r = (p0.coerceAtLeast(1)) - 1
                val c = (p1.coerceAtLeast(1)) - 1
                buffer.setCursorPosition(r, c)
            }
            'J' -> buffer.eraseInDisplay(p0)
            'K' -> buffer.eraseInLine(p0)
            'X' -> buffer.eraseCharacters(p0.coerceAtLeast(1))
            '@' -> buffer.insertBlankCharacters(p0.coerceAtLeast(1))
            'P' -> buffer.deleteCharacters(p0.coerceAtLeast(1))
            'L' -> buffer.insertLines(p0.coerceAtLeast(1))
            'M' -> buffer.deleteLines(p0.coerceAtLeast(1))
            'S' -> buffer.scrollUp(count = p0.coerceAtLeast(1))
            'T' -> buffer.scrollDown(count = p0.coerceAtLeast(1))
            'b' -> {
                val count = p0.coerceIn(1, 256)
                repeat(count) { buffer.putCodePoint(lastGraphicCodePoint) }
            }
            'r' -> {
                val top = if (p0 <= 0) 1 else p0
                val bottom = if (p1 <= 0) buffer.rows else p1
                buffer.setScrollRegion(top, bottom)
            }
            's' -> buffer.saveCursor()
            'u' -> buffer.restoreCursor()
            'm' -> handleSgr(if (params.isEmpty()) listOf(0) else params)
            'c' -> onWriteBack("\u001b[?1;2c".toByteArray(Charsets.US_ASCII))
            'n' -> {
                if (p0 == 5) {
                    onWriteBack("\u001b[0n".toByteArray(Charsets.US_ASCII))
                } else if (p0 == 6) {
                    val reply = "\u001b[${buffer.cursorRow + 1};${buffer.cursorCol + 1}R"
                    onWriteBack(reply.toByteArray(Charsets.US_ASCII))
                }
            }
        }
    }

    private fun handleDecPrivateCsi(params: List<Int>, finalChar: Char) {
        if (finalChar != 'h' && finalChar != 'l') return
        val enable = finalChar == 'h'
        for (mode in params) {
            when (mode) {
                1 -> buffer.applicationCursorKeys = enable
                6 -> {
                    buffer.originMode = enable
                    buffer.setCursorPosition(0, 0)
                }
                7 -> buffer.autoWrap = enable
                25 -> buffer.cursorVisible = enable
                47 -> buffer.switchAlternateScreen(enable, clearAlt = false)
                1047, 1049 -> buffer.switchAlternateScreen(enable, clearAlt = true)
            }
        }
    }

    private fun handleSgr(params: List<Int>) {
        var i = 0
        while (i < params.size) {
            when (val code = params[i]) {
                0 -> {
                    buffer.currentFg = TerminalColor.DEFAULT_FG
                    buffer.currentBg = TerminalColor.DEFAULT_BG
                    buffer.currentAttrs = 0
                }
                1 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_BOLD
                2 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_DIM
                3 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_ITALIC
                4 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_UNDERLINE
                5 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_BLINK
                7 -> buffer.currentAttrs = buffer.currentAttrs or TerminalCell.ATTR_INVERSE
                22 -> buffer.currentAttrs = buffer.currentAttrs and (TerminalCell.ATTR_BOLD or TerminalCell.ATTR_DIM).inv()
                23 -> buffer.currentAttrs = buffer.currentAttrs and TerminalCell.ATTR_ITALIC.inv()
                24 -> buffer.currentAttrs = buffer.currentAttrs and TerminalCell.ATTR_UNDERLINE.inv()
                25 -> buffer.currentAttrs = buffer.currentAttrs and TerminalCell.ATTR_BLINK.inv()
                27 -> buffer.currentAttrs = buffer.currentAttrs and TerminalCell.ATTR_INVERSE.inv()
                in 30..37 -> buffer.currentFg = TerminalColor.ansi(code - 30)
                39 -> buffer.currentFg = TerminalColor.DEFAULT_FG
                in 40..47 -> buffer.currentBg = TerminalColor.ansi(code - 40)
                49 -> buffer.currentBg = TerminalColor.DEFAULT_BG
                in 90..97 -> buffer.currentFg = TerminalColor.ansi(code - 90 + 8)
                in 100..107 -> buffer.currentBg = TerminalColor.ansi(code - 100 + 8)
                38, 48 -> {
                    val isFg = code == 38
                    val mode = params.getOrElse(i + 1) { -1 }
                    if (mode == 5 && i + 2 < params.size) {
                        val color = TerminalColor.ansi(params[i + 2])
                        if (isFg) buffer.currentFg = color else buffer.currentBg = color
                        i += 2
                    } else if (mode == 2 && i + 4 < params.size) {
                        val color = TerminalColor.rgb(params[i + 2], params[i + 3], params[i + 4])
                        if (isFg) buffer.currentFg = color else buffer.currentBg = color
                        i += 4
                    }
                }
            }
            i++
        }
    }

    private fun parseCsiParams(body: String): List<Int> {
        if (body.isEmpty()) return emptyList()
        // Support both ';' and ':' subparameters (some modern xterm SGR sequences use ':')
        val normalized = body.replace(':', ';')
        val parts = normalized.split(';')
        val result = ArrayList<Int>(parts.size)
        for (part in parts) {
            result.add(part.toIntOrNull() ?: 0)
        }
        return result
    }

    companion object {
        private const val STATE_GROUND = 0
        private const val STATE_ESC = 1
        private const val STATE_ESC_INTERMEDIATE = 2
        private const val STATE_CSI = 3
        private const val STATE_OSC = 4
        private const val STATE_OSC_ESC = 5
        private const val STATE_DCS = 6
        private const val STATE_DCS_ESC = 7
    }
}
