package com.sshnethack.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiTerminalEmulatorTest {

    @Test
    fun `split UTF8 multi-byte box drawing glyph across packets decodes cleanly`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        // '─' (U+2500) is 3 bytes in UTF-8: E2 94 80
        emu.processBytes(byteArrayOf(0xE2.toByte()))
        emu.processBytes(byteArrayOf(0x94.toByte(), 0x80.toByte()))

        val snap = emu.snapshot()
        assertEquals('─'.code, snap.cells[0][0].codePoint)
        assertEquals(1, snap.cursorCol)
    }

    @Test
    fun `DEC Special Graphics ACS box drawing and DECSC DECRC restore charset`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        // Switch G0 to DEC Special Graphics, draw top-left corner + horizontal wall: lqqk -> ┌──┐
        emu.processText("\u001b(0lqqk\u001b7\u001b(Bhello\u001b8x")

        val snap = emu.snapshot()
        assertEquals("┌──┐│ello", snap.getTrimmedRowText(0))
    }

    @Test
    fun `VT100 delayed wrap on column 80 does not prematurely scroll dungeon screen`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("TopMessage")
        // Move to bottom-right row 24 col 80 (1-based) and write 1 character
        emu.processText("\u001b[24;80HZ")

        val snap = emu.snapshot()
        assertEquals("TopMessage", snap.getTrimmedRowText(0))
        assertEquals('Z'.code, snap.cells[23][79].codePoint)
    }

    @Test
    fun `DECSTBM scroll region and reverse index ESC M work for ncurses`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[1;1HFixedHeader")
        emu.processText("\u001b[2;4r") // scroll region rows 2..4 (1-based)
        emu.processText("\u001b[2;1HLineA\r\nLineB\r\nLineC")
        // Move to top of scroll region (row 2) and send Reverse Index (ESC M)
        emu.processText("\u001b[2;1H\u001bMInsertedTop")

        val snap = emu.snapshot()
        assertEquals("FixedHeader", snap.getTrimmedRowText(0))
        assertEquals("InsertedTop", snap.getTrimmedRowText(1))
        assertEquals("LineA", snap.getTrimmedRowText(2))
        assertEquals("LineB", snap.getTrimmedRowText(3))
    }

    @Test
    fun `SGR 16-color 256-color RGB and alternate screen buffer 1049 work`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[1;34m@\u001b[38;5;208md\u001b[38;2;10;20;30mD\u001b[0m")

        val primary = emu.snapshot()
        assertTrue(primary.cells[0][0].isBold)
        assertEquals(TerminalColor.ansi(4), primary.cells[0][0].fg)
        assertEquals(TerminalColor.ansi(208), primary.cells[0][1].fg)
        assertEquals(TerminalColor.rgb(10, 20, 30), primary.cells[0][2].fg)

        // Enter alternate screen ?1049h and verify clear, then exit ?1049l and verify primary restored
        emu.processText("\u001b[?1049hAltMenu\u001b[?25l")
        val alt = emu.snapshot()
        assertEquals("AltMenu", alt.getTrimmedRowText(0))
        assertFalse(alt.cursorVisible)

        emu.processText("\u001b[?25h\u001b[?1049l")
        val restored = emu.snapshot()
        assertEquals("@dD", restored.getTrimmedRowText(0))
        assertTrue(restored.cursorVisible)
    }

    @Test
    fun `DA1 and DSR cursor position report write back valid terminal replies`() {
        val replies = mutableListOf<String>()
        val emu = AnsiTerminalEmulator(
            cols = 80,
            rows = 24,
            onWriteBack = { bytes -> replies.add(String(bytes, Charsets.US_ASCII)) }
        )
        emu.processText("\u001b[5;12H\u001b[c\u001b[6n")

        assertEquals(listOf("\u001b[?1;2c", "\u001b[5;12R"), replies)
    }
}
