package com.sshnethack.nethack

import com.sshnethack.terminal.AnsiTerminalEmulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetHackScreenParserTest {

    @Test
    fun `parses top message with More prompt and vital status alerts`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[1;1HThe kitten hits the goblin! --More--")
        emu.processText("\u001b[10;20H-----")
        emu.processText("\u001b[11;20H|..@|")
        emu.processText("\u001b[23;1H Hero the Evoker          St:12 Dx:14 Co:14 In:16 Wi:12 Ch:10  Neutral")
        emu.processText("\u001b[24;1H Dlvl:3  $:42  HP:8(18) Pw:11(11) AC:6  Xp:3/45 T:219  Hungry FoodPois")

        val parser = NetHackScreenParser()
        val parsed = parser.parse(emu.snapshot())

        assertTrue(parsed.hasMorePrompt)
        assertEquals("The kitten hits the goblin!", parsed.topMessage)
        assertEquals(1, parsed.messageHistory.size)
        assertEquals(219, parsed.messageHistory.first().turn)

        assertEquals("Hero the Evoker", parsed.status.titleAndName)
        assertEquals("12", parsed.status.st)
        assertEquals("14", parsed.status.dx)
        assertEquals("14", parsed.status.co)
        assertEquals("16", parsed.status.inStat)
        assertEquals("12", parsed.status.wi)
        assertEquals("10", parsed.status.ch)
        assertEquals("Neutral", parsed.status.alignment)
        assertEquals(42, parsed.status.gold)
        assertEquals("Dlvl:3", parsed.status.dlvl)
        assertEquals(8, parsed.status.hp)
        assertEquals(18, parsed.status.maxHp)
        assertEquals(11, parsed.status.pw)
        assertEquals(6, parsed.status.ac)
        assertEquals("3/45", parsed.status.xpText)
        assertEquals(219, parsed.status.turn)
        assertTrue(parsed.status.alerts.contains("Hungry"))
        assertTrue(parsed.status.alerts.contains("FoodPois"))
        assertNull(parsed.activeMenu)
    }

    @Test
    fun `parses curses slash HP format and 18 percentile strength`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[22;1HConan the Barbarian  St:18/05 Dx:13 Co:17 In:8 Wi:9 Ch:10  Chaotic")
        emu.processText("\u001b[23;1HDlvl:2  Au:350  HP:22/25 Pw:3/3 AC:5  Exp:4/120 T:510  Burdened")

        val parser = NetHackScreenParser()
        val parsed = parser.parse(emu.snapshot())

        assertEquals("18/05", parsed.status.st)
        assertEquals("Chaotic", parsed.status.alignment)
        assertEquals(350, parsed.status.gold)
        assertEquals(22, parsed.status.hp)
        assertEquals(25, parsed.status.maxHp)
        assertEquals(3, parsed.status.pw)
        assertEquals(3, parsed.status.maxPw)
        assertTrue(parsed.status.alerts.contains("Burdened"))
    }

    @Test
    fun `extracts right-column NetHack inventory overlay stripping dungeon map on left`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        // Left side cols 1..25 has dungeon rooms (even a 'd)' monster+weapon glyph!);
        // right side cols 34..80 has NetHack tty inventory fitting within 80 columns
        emu.processText("\u001b[1;34HWeapons")
        emu.processText("\u001b[2;10H---------\u001b[2;35Ha - a blessed +1 long sword (weapon in hand)")
        emu.processText("\u001b[3;1Hd)       |...@...|\u001b[3;34HArmor")
        emu.processText("\u001b[4;10H|.......|\u001b[4;35Hb - a cursed +0 orcish helm (being worn)")
        emu.processText("\u001b[5;10H---------\u001b[5;35Hc + 2 uncursed potions of healing")
        emu.processText("\u001b[6;34H(end)")
        emu.processText("\u001b[23;1H Valkyrie St:18/50 Dx:14 Co:16 In:10 Wi:12 Ch:10 Lawful")
        emu.processText("\u001b[24;1H Dlvl:5 $:120 HP:42(45) Pw:12(12) AC:2 Xp:6/410 T:1205")

        val parser = NetHackScreenParser()
        val parsed = parser.parse(emu.snapshot())

        val menu = parsed.activeMenu
        assertNotNull(menu)
        menu!!
        assertEquals("Weapons", menu.title)
        assertEquals(3, menu.items.size)
        assertEquals("(end)", menu.footerPrompt)

        assertEquals('a', menu.items[0].selector)
        assertEquals(BucStatus.BLESSED, menu.items[0].buc)
        assertTrue(menu.items[0].text.contains("blessed +1 long sword"))

        assertEquals('b', menu.items[1].selector)
        assertEquals(BucStatus.CURSED, menu.items[1].buc)

        assertEquals('c', menu.items[2].selector)
        assertTrue(menu.items[2].selected)
        assertEquals(BucStatus.UNCURSED, menu.items[2].buc)
    }

    @Test
    fun `extracts bracketed ynq prompt choices`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[1;1HReally attack the peaceful watchman? [yn]")

        val parser = NetHackScreenParser()
        val parsed = parser.parse(emu.snapshot())

        assertEquals(listOf('y', 'n'), parsed.promptChoices)
    }

    @Test
    fun `extracts item prompt choices including question mark and asterisk without bogus or letters`() {
        val parser = NetHackScreenParser()

        val emu1 = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu1.processText("\u001b[1;1HWhat do you want to eat? [a-ce or ?*]")
        assertEquals(listOf('a', 'b', 'c', 'e', '?', '*'), parser.parse(emu1.snapshot()).promptChoices)

        val emu2 = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu2.processText("\u001b[1;1HWhat do you want to drop? [a-zA-Z$ or ?*]")
        assertEquals(listOf('$', '?', '*'), parser.parse(emu2.snapshot()).promptChoices)

        val emu3 = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu3.processText("\u001b[1;1HWhat do you want to wield? [- dg or ?*]")
        assertEquals(listOf('-', 'd', 'g', '?', '*'), parser.parse(emu3.snapshot()).promptChoices)
    }

    @Test
    fun `detects number_pad option from O menu lines`() {
        assertEquals(
            com.sshnethack.ssh.MovementMode.VI_KEYS,
            NetHackScreenParser.detectNumberPadOption(listOf(" k - number_pad                      [off]"))
        )
        assertEquals(
            com.sshnethack.ssh.MovementMode.NUMPAD,
            NetHackScreenParser.detectNumberPadOption(listOf(" k - number_pad                      [1: normal]"))
        )
        assertEquals(
            com.sshnethack.ssh.MovementMode.NUMPAD,
            NetHackScreenParser.detectNumberPadOption(listOf("number_pad:1"))
        )
        assertEquals(
            com.sshnethack.ssh.MovementMode.VI_KEYS,
            NetHackScreenParser.detectNumberPadOption(listOf("number_pad:off"))
        )
    }

    @Test
    fun `keeps stable player coordinates when cursor jumps to Row 0 for More message`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[11;24H@")
        emu.processText("\u001b[23;1H Hero  St:12 Dx:14 Co:14 In:16 Wi:12 Ch:10  Neutral")
        emu.processText("\u001b[24;1H Dlvl:1  $:0  HP:14(14) Pw:4(4) AC:6  Xp:1/0 T:1")
        // Cursor sits on '@' at row 10, col 23 (0-based)
        emu.processText("\u001b[11;24H")

        val parser = NetHackScreenParser()
        val state1 = parser.parse(emu.snapshot())
        assertEquals(10, state1.playerRow)
        assertEquals(23, state1.playerCol)

        // Now a message prints on Row 0 with --More--, leaving cursor at Row 0!
        emu.processText("\u001b[1;1HYou hear a distant howling. --More--")
        val state2 = parser.parse(emu.snapshot())
        assertEquals(10, state2.playerRow)
        assertEquals(23, state2.playerCol)
    }

    @Test
    fun `detects dynamic dungeon context for stairs, container, closed door, and quiver`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[10;20H<+\u001b[11;20H@")
        emu.processText("\u001b[23;1H Hero  St:12 Dx:14 Co:14 In:16 Wi:12 Ch:10  Neutral")
        emu.processText("\u001b[24;1H Dlvl:1  $:0  HP:14(14) Pw:4(4) AC:6  Xp:1/0 T:1")
        emu.processText("\u001b[11;20H")

        val parser = NetHackScreenParser()
        val s1 = parser.parse(emu.snapshot())
        assertTrue(s1.dungeonContext.nearClosedDoor)

        // Step up onto '<' (stairs up) while a chest message is also shown and ammo is quivered
        emu.processText("\u001b[1;1HYou see here a large box. You now have 12 arrows in your quiver.")
        emu.processText("\u001b[10;20H@\u001b[11;20H.\u001b[10;20H")
        val s2 = parser.parse(emu.snapshot())
        assertTrue(s2.dungeonContext.onStairsUp)
        assertTrue(s2.dungeonContext.onContainer)
        assertTrue(s2.dungeonContext.hasQuiveredAmmo)
    }

    @Test
    fun `clears remembered floor glyphs when changing dungeon level`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[10;20H<\u001b[11;20H@")
        emu.processText("\u001b[23;1H Hero  St:12 Dx:14 Co:14 In:16 Wi:12 Ch:10  Neutral")
        emu.processText("\u001b[24;1H Dlvl:1  $:0  HP:14(14) Pw:4(4) AC:6  Xp:1/0 T:1")
        emu.processText("\u001b[11;20H")

        val parser = NetHackScreenParser()
        parser.parse(emu.snapshot())

        // Descend to Dlvl:2 and land at row 10, col 20 where Dlvl:1 previously had '<'
        emu.processText("\u001b[2J\u001b[10;20H@")
        emu.processText("\u001b[23;1H Hero  St:12 Dx:14 Co:14 In:16 Wi:12 Ch:10  Neutral")
        emu.processText("\u001b[24;1H Dlvl:2  $:0  HP:14(14) Pw:4(4) AC:6  Xp:1/0 T:2")
        emu.processText("\u001b[10;20H")

        val s2 = parser.parse(emu.snapshot())
        assertFalse(s2.dungeonContext.onStairsUp)
    }

    @Test
    fun `does not parse bracketed option values on full-width menu as prompt choices`() {
        val emu = AnsiTerminalEmulator(cols = 80, rows = 24)
        emu.processText("\u001b[1;1Ha - autodig                         [off]")
        emu.processText("\u001b[2;1Hb - autopickup                      [on]")
        emu.processText("\u001b[3;1H(1 of 3)")

        val parser = NetHackScreenParser()
        val parsed = parser.parse(emu.snapshot())

        assertNotNull(parsed.activeMenu)
        assertTrue(parsed.promptChoices.isEmpty())
    }
}
