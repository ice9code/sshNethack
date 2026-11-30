package com.sshnethack.nethack

import com.sshnethack.ssh.MovementMode
import com.sshnethack.terminal.TerminalSnapshot

enum class BucStatus {
    BLESSED,
    UNCURSED,
    CURSED,
    UNKNOWN
}

data class MenuItemEntry(
    val selector: Char,
    val selected: Boolean,
    val text: String,
    val buc: BucStatus
)

data class ParsedMenu(
    val title: String?,
    val items: List<MenuItemEntry>,
    val lines: List<MenuLine>,
    val footerPrompt: String?,
    val isMultiPage: Boolean,
    val startCol: Int
)

sealed interface MenuLine {
    data class Header(val text: String) : MenuLine
    data class Item(val entry: MenuItemEntry) : MenuLine
}

data class NetHackStatus(
    val titleAndName: String = "",
    val st: String? = null,
    val dx: String? = null,
    val co: String? = null,
    val inStat: String? = null,
    val wi: String? = null,
    val ch: String? = null,
    val alignment: String? = null,
    val gold: Int? = null,
    val dlvl: String? = null,
    val hp: Int? = null,
    val maxHp: Int? = null,
    val pw: Int? = null,
    val maxPw: Int? = null,
    val ac: Int? = null,
    val xpLevel: Int? = null,
    val xpText: String? = null,
    val turn: Int? = null,
    val score: Int? = null,
    val alerts: List<String> = emptyList(),
    val rawStatus1: String = "",
    val rawStatus2: String = ""
) {
    val hasVitals: Boolean
        get() = hp != null || dlvl != null || ac != null || st != null
}

data class MessageEntry(
    val id: Long,
    val turn: Int?,
    val text: String
)

data class DungeonContext(
    val onStairsUp: Boolean = false,
    val onStairsDown: Boolean = false,
    val onContainer: Boolean = false,
    val onItems: Boolean = false,
    val onCorpse: Boolean = false,
    val onAltar: Boolean = false,
    val onFountain: Boolean = false,
    val nearClosedDoor: Boolean = false,
    val nearOpenDoor: Boolean = false,
    val nearTrap: Boolean = false,
    val hasQuiveredAmmo: Boolean = false,
    val isHungry: Boolean = false,
    val isLowHp: Boolean = false
)

data class NetHackParsedState(
    val topMessage: String = "",
    val hasMorePrompt: Boolean = false,
    val promptChoices: List<Char> = emptyList(),
    val status: NetHackStatus = NetHackStatus(),
    val activeMenu: ParsedMenu? = null,
    val messageHistory: List<MessageEntry> = emptyList(),
    val rawScreenLines: List<String> = emptyList(),
    val playerRow: Int? = null,
    val playerCol: Int? = null,
    val detectedNumberPadMode: MovementMode? = null,
    val dungeonContext: DungeonContext = DungeonContext()
)

/**
 * Stateful screen analyzer for NetHack (tty & curses on nethack@alt.org).
 * Extracts:
 * 1. Top message banner, `--More--` indicators, `[ynq]` choice prompts, and turn-tagged history.
 * 2. Bottom 2-line vital status (HP, Pw, AC, Dlvl, Turn, Hunger/Poison/Stun alerts).
 * 3. Both full-screen and right-aligned column overlay menus/inventories (stripping dungeon map columns on the left)
 *    with BUC (blessed/uncursed/cursed) classification and tappable item selectors.
 */
class NetHackScreenParser(
    private val maxHistory: Int = 200
) {
    private val history = ArrayDeque<MessageEntry>(maxHistory)
    private var nextMessageId = 1L
    private var lastRecordedMessage: String = ""
    private var lastKnownPlayerRow: Int? = null
    private var lastKnownPlayerCol: Int? = null
    private var lastKnownDlvl: String? = null
    private var rememberedMapGlyphs: HashMap<Long, Int> = HashMap()
    private var standingUnderGlyph: Int = 0
    private var hasQuiveredAmmo: Boolean = false

    @Synchronized
    fun reset() {
        history.clear()
        lastRecordedMessage = ""
        lastKnownPlayerRow = null
        lastKnownPlayerCol = null
        lastKnownDlvl = null
        rememberedMapGlyphs.clear()
        standingUnderGlyph = 0
        hasQuiveredAmmo = false
    }

    @Synchronized
    fun parse(snapshot: TerminalSnapshot): NetHackParsedState {
        val rawLines = (0 until snapshot.rows).map { snapshot.getTrimmedRowText(it) }
        val fullWidthLines = (0 until snapshot.rows).map { snapshot.getRowText(it) }

        val status = parseStatusLines(rawLines)
        val menu = extractMenuOverlay(fullWidthLines, snapshot.cols)

        // Check for --More-- anywhere on top rows or menu footer
        val row0 = rawLines.getOrElse(0) { "" }
        val row1 = rawLines.getOrElse(1) { "" }
        val topHasMore = row0.contains("--More--") || row1.contains("--More--")
        val anyMore = topHasMore || (menu?.footerPrompt?.contains("--More--") == true)

        // If a full-width menu starts at row 0 col 0, row 0 is a menu header rather than a gameplay message
        val isFullWidthTopMenu = menu != null && menu.startCol == 0 && menu.lines.isNotEmpty()
        val cleanTopMessage = if (isFullWidthTopMenu) {
            ""
        } else {
            extractTopMessage(row0, row1)
        }

        if (cleanTopMessage.isNotBlank() && cleanTopMessage != lastRecordedMessage) {
            lastRecordedMessage = cleanTopMessage
            if (history.lastOrNull()?.text != cleanTopMessage) {
                if (history.size >= maxHistory) {
                    history.removeFirst()
                }
                history.addLast(
                    MessageEntry(
                        id = nextMessageId++,
                        turn = status.turn,
                        text = cleanTopMessage
                    )
                )
            }
        }

        val promptChoices = if (isFullWidthTopMenu) emptyList() else extractPromptChoices(cleanTopMessage)
        val detectedNumPad = detectNumberPadOption(rawLines)

        // Reset remembered map tiles when changing dungeon levels so glyphs from a previous floor don't leak
        if (status.dlvl != null && status.dlvl != lastKnownDlvl) {
            if (lastKnownDlvl != null) {
                rememberedMapGlyphs.clear()
                standingUnderGlyph = 0
            }
            lastKnownDlvl = status.dlvl
        }

        // Track stable player '@' coordinates inside the dungeon map (rows 1..rows-3).
        // Never overwrite player coordinates when cursor jumps to Row 0 for message/--More-- output
        // or to bottom rows for status bar redraws!
        if (status.hasVitals && menu == null) {
            val mapEndRow = (snapshot.rows - 3).coerceAtLeast(1)
            val prevRow = lastKnownPlayerRow
            val prevCol = lastKnownPlayerCol

            val cursorInMap = snapshot.cursorRow in 1..mapEndRow && snapshot.cursorCol in 0 until snapshot.cols
            if (cursorInMap && !anyMore) {
                lastKnownPlayerRow = snapshot.cursorRow
                lastKnownPlayerCol = snapshot.cursorCol
            } else {
                // Fallback: locate '@' directly in dungeon rows so initial screen or --More-- still centers on '@'
                val found = findPlayerGlyph(snapshot, 1, mapEndRow)
                if (found != null) {
                    lastKnownPlayerRow = found.first
                    lastKnownPlayerCol = found.second
                }
            }

            val curRow = lastKnownPlayerRow
            val curCol = lastKnownPlayerCol
            if (curRow != null && curCol != null) {
                // If '@' moved to a new tile, remember the dungeon glyph that was on that tile before '@' stepped on it!
                if (curRow != prevRow || curCol != prevCol) {
                    standingUnderGlyph = rememberedMapGlyphs[tileKey(curRow, curCol)] ?: 0
                }
                // Update remembered non-'@' map glyphs across dungeon rows
                for (r in 1..mapEndRow) {
                    val rowCells = snapshot.cells[r]
                    for (c in 0 until snapshot.cols) {
                        val cp = rowCells[c].codePoint
                        if (cp != '@'.code && (r != curRow || c != curCol)) {
                            rememberedMapGlyphs[tileKey(r, c)] = cp
                        }
                    }
                }
            }
        }

        val dungeonContext = buildDungeonContext(
            snapshot = snapshot,
            cleanTopMessage = cleanTopMessage,
            status = status,
            menu = menu,
            playerRow = lastKnownPlayerRow,
            playerCol = lastKnownPlayerCol
        )

        return NetHackParsedState(
            topMessage = cleanTopMessage,
            hasMorePrompt = anyMore,
            promptChoices = promptChoices,
            status = status,
            activeMenu = menu,
            messageHistory = history.toList(),
            rawScreenLines = rawLines,
            playerRow = lastKnownPlayerRow,
            playerCol = lastKnownPlayerCol,
            detectedNumberPadMode = detectedNumPad,
            dungeonContext = dungeonContext
        )
    }

    private fun tileKey(row: Int, col: Int): Long = (row.toLong() shl 16) or (col.toLong() and 0xFFFFL)

    private fun buildDungeonContext(
        snapshot: TerminalSnapshot,
        cleanTopMessage: String,
        status: NetHackStatus,
        menu: ParsedMenu?,
        playerRow: Int?,
        playerCol: Int?
    ): DungeonContext {
        val msgLower = cleanTopMessage.lowercase()
        val menuTextLower = menu?.lines?.joinToString(" ") {
            when (it) {
                is MenuLine.Header -> it.text
                is MenuLine.Item -> it.entry.text
            }
        }?.lowercase() ?: ""

        // Track Quiver (`Q`) state from gameplay messages and inventory screen
        when {
            msgLower.contains("nothing in your quiver") ||
                msgLower.contains("no ammo") ||
                msgLower.contains("quiver is empty") ||
                msgLower.contains("you have no weapons to ready") -> {
                hasQuiveredAmmo = false
            }
            msgLower.contains("in your quiver") ||
                msgLower.contains("in quiver") ||
                msgLower.contains("ready to fire") ||
                msgLower.contains("now ready") ||
                menuTextLower.contains("(in quiver)") -> {
                hasQuiveredAmmo = true
            }
        }

        val underChar = standingUnderGlyph.toChar()

        val onStairsUp = underChar == '<' ||
            msgLower.contains("staircase up") ||
            msgLower.contains("ladder up")
        val onStairsDown = underChar == '>' ||
            msgLower.contains("staircase down") ||
            msgLower.contains("ladder down")
        val onAltar = underChar == '_' || msgLower.contains(" altar")
        val onFountain = underChar == '{' || msgLower.contains("fountain") || msgLower.contains("sink")
        val onContainer = msgLower.contains("chest") ||
            msgLower.contains("large box") ||
            msgLower.contains("ice box") ||
            msgLower.contains("bag of") ||
            msgLower.contains("a sack") ||
            msgLower.contains("oilskin sack")
        val onCorpse = msgLower.contains("corpse")
        val onItems = msgLower.contains("you see here") ||
            msgLower.contains("things that are here") ||
            msgLower.contains("several objects here") ||
            msgLower.contains("many objects here") ||
            underChar in ITEM_FLOOR_GLYPHS

        var nearClosedDoor = false
        var nearOpenDoor = false
        var nearTrap = false
        if (playerRow != null && playerCol != null && menu == null) {
            val mapEndRow = (snapshot.rows - 3).coerceAtLeast(1)
            for (dr in -1..1) {
                for (dc in -1..1) {
                    if (dr == 0 && dc == 0) continue
                    val nr = playerRow + dr
                    val nc = playerCol + dc
                    if (nr in 1..mapEndRow && nc in 0 until snapshot.cols) {
                        when (snapshot.cells[nr][nc].codePoint.toChar()) {
                            '+' -> nearClosedDoor = true
                            '^' -> nearTrap = true
                        }
                    }
                }
            }
            if (msgLower.contains("open door")) nearOpenDoor = true
        }

        val isHungry = status.alerts.any {
            it.equals("Hungry", true) || it.equals("Weak", true) || it.equals("Fainting", true)
        }
        val isLowHp = status.hp != null && status.maxHp != null &&
            status.maxHp > 0 && (status.hp.toFloat() / status.maxHp.toFloat()) <= 0.35f

        return DungeonContext(
            onStairsUp = onStairsUp,
            onStairsDown = onStairsDown,
            onContainer = onContainer,
            onItems = onItems,
            onCorpse = onCorpse,
            onAltar = onAltar,
            onFountain = onFountain,
            nearClosedDoor = nearClosedDoor,
            nearOpenDoor = nearOpenDoor,
            nearTrap = nearTrap,
            hasQuiveredAmmo = hasQuiveredAmmo,
            isHungry = isHungry,
            isLowHp = isLowHp
        )
    }

    private fun findPlayerGlyph(snapshot: TerminalSnapshot, startRow: Int, endRow: Int): Pair<Int, Int>? {
        val atCode = '@'.code
        for (r in startRow..endRow) {
            val rowCells = snapshot.cells[r]
            for (c in 0 until snapshot.cols) {
                if (rowCells[c].codePoint == atCode) {
                    return r to c
                }
            }
        }
        return null
    }

    private fun extractTopMessage(row0: String, row1: String): String {
        if (row0.isBlank()) return ""
        val cleaned0 = row0.replace("--More--", "").trim()
        // If row 1 specifically carries a wrapped --More-- continuation (not a dungeon map wall)
        val includeRow1 = row1.contains("--More--") && !looksLikeDungeonMapLine(row1)
        val combined = if (includeRow1) {
            val cleaned1 = row1.replace("--More--", "").trim()
            if (cleaned1.isNotEmpty()) "$cleaned0 $cleaned1".trim() else cleaned0
        } else {
            cleaned0
        }
        return combined
    }

    private fun extractPromptChoices(text: String): List<Char> {
        val bracketMatch = BRACKET_CHOICES_REGEX.find(text) ?: return emptyList()
        val rawInner = bracketMatch.groupValues[1]
        // Strip English conjunction "or" in item prompts like "[a-ce or ?*]" or "[dg or ?*]"
        val cleaned = PROMPT_OR_REGEX.replace(rawInner, " ")
        val choices = LinkedHashSet<Char>()
        val tokens = cleaned.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        for (token in tokens) {
            var i = 0
            while (i < token.length) {
                val ch = token[i]
                if (i + 2 < token.length && token[i + 1] == '-' && ch.isLetter() && token[i + 2].isLetter()) {
                    val endCh = token[i + 2]
                    if (endCh >= ch && (endCh - ch) <= 4) {
                        var c = ch
                        while (c <= endCh) {
                            choices.add(c)
                            c++
                        }
                    }
                    i += 3
                    continue
                }
                when {
                    ch.isLetter() || ch == '*' || ch == '?' || ch == '$' -> choices.add(ch)
                    ch == '-' && token.length == 1 -> choices.add('-')
                }
                i++
            }
        }
        return choices.toList()
    }

    private fun parseStatusLines(rawLines: List<String>): NetHackStatus {
        if (rawLines.size < 2) return NetHackStatus()
        // Scan bottom 4 rows to support both classic tty (rows 22..23) and curses/3-line status layouts
        val startRow = (rawLines.size - 4).coerceAtLeast(0)
        val bottomLines = rawLines.subList(startRow, rawLines.size)
        val combined = bottomLines.joinToString("  ")

        val hpMatch = HP_REGEX.find(combined)
        val pwMatch = PW_REGEX.find(combined)
        val acMatch = AC_REGEX.find(combined)
        val dlvlMatch = DLVL_REGEX.find(combined)
        val xpMatch = XP_REGEX.find(combined)
        val turnMatch = TURN_REGEX.find(combined)
        val goldMatch = GOLD_REGEX.find(combined)
        val scoreMatch = SCORE_REGEX.find(combined)

        val stMatch = ST_REGEX.find(combined)
        val dxMatch = DX_REGEX.find(combined)
        val coMatch = CO_REGEX.find(combined)
        val inMatch = IN_REGEX.find(combined)
        val wiMatch = WI_REGEX.find(combined)
        val chMatch = CH_REGEX.find(combined)
        val alignMatch = ALIGN_REGEX.find(combined)

        val alerts = DANGER_CONDITIONS.filter { cond ->
            Regex("\\b${Regex.escape(cond)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(combined)
        }

        val r22 = rawLines.getOrElse(rawLines.size - 2) { "" }
        val r23 = rawLines.getOrElse(rawLines.size - 1) { "" }
        val statLine = bottomLines.firstOrNull { it.contains("St:") } ?: r22
        val titlePart = statLine.substringBefore("St:").trim()

        return NetHackStatus(
            titleAndName = titlePart,
            st = stMatch?.groupValues?.get(1),
            dx = dxMatch?.groupValues?.get(1),
            co = coMatch?.groupValues?.get(1),
            inStat = inMatch?.groupValues?.get(1),
            wi = wiMatch?.groupValues?.get(1),
            ch = chMatch?.groupValues?.get(1),
            alignment = alignMatch?.groupValues?.get(1),
            gold = goldMatch?.groupValues?.get(1)?.toIntOrNull(),
            dlvl = dlvlMatch?.groupValues?.get(1)?.trim(),
            hp = hpMatch?.groupValues?.get(1)?.toIntOrNull(),
            maxHp = hpMatch?.groupValues?.get(2)?.toIntOrNull(),
            pw = pwMatch?.groupValues?.get(1)?.toIntOrNull(),
            maxPw = pwMatch?.groupValues?.get(2)?.toIntOrNull(),
            ac = acMatch?.groupValues?.get(1)?.toIntOrNull(),
            xpLevel = xpMatch?.groupValues?.get(1)?.toIntOrNull(),
            xpText = xpMatch?.groupValues?.get(0)?.substringAfter(':'),
            turn = turnMatch?.groupValues?.get(1)?.toIntOrNull(),
            score = scoreMatch?.groupValues?.get(1)?.toIntOrNull(),
            alerts = alerts,
            rawStatus1 = r22,
            rawStatus2 = r23
        )
    }

    /**
     * Detects both full-screen menus and NetHack's right-column overlays (e.g. cols 36..79 while
     * cols 0..35 still display dungeon walls `---`, `|...@.|`).
     */
    private fun extractMenuOverlay(fullLines: List<String>, cols: Int): ParsedMenu? {
        if (fullLines.isEmpty()) return null
        // Exclude bottom 2 status lines when NetHack status bar is visible on rows 22..23
        val hasBottomStatus = fullLines.size >= 24 &&
            HP_REGEX.containsMatchIn(fullLines[fullLines.size - 1] + " " + fullLines[fullLines.size - 2])
        val maxMenuRow = if (hasBottomStatus) fullLines.size - 3 else fullLines.size - 1

        // Step 1: Locate candidate item rows or menu footer `(end)` / `(x of y)` across rows 0..maxMenuRow
        data class ItemMatch(val row: Int, val itemStartCol: Int, val selector: Char, val selected: Boolean, val desc: String)

        val itemMatches = ArrayList<ItemMatch>()
        var footerRow = -1
        var footerCol = -1
        var footerText: String? = null

        for (r in 0..maxMenuRow) {
            val line = fullLines[r]
            // Look for rightmost menu item pattern on this line (in right-aligned overlays, map might be on the left)
            val itemMatch = findMenuItemInLine(line)
            if (itemMatch != null) {
                itemMatches.add(ItemMatch(r, itemMatch.first, itemMatch.second, itemMatch.third.first, itemMatch.third.second))
            }

            val fMatch = MENU_FOOTER_REGEX.findAll(line).lastOrNull()
            if (fMatch != null) {
                // Ensure preceding char (if any) is whitespace so it's a real menu footer
                val col = fMatch.range.first
                if (col == 0 || line[col - 1] == ' ') {
                    footerRow = r
                    footerCol = col
                    footerText = fMatch.value.trim()
                }
            }
        }

        // To qualify as a NetHack menu/inventory overlay, require either:
        // - An explicit NetHack pager footer `(end)` / `(x of y)` with >= 1 item or >= 2 text lines, OR
        // - At least 2 aligned selectable `x - item` rows (e.g. dgamelaunch menu or prompt list)
        if (footerRow < 0 && itemMatches.size < 2) {
            return null
        }

        // Determine consistent left boundary column `startCol` of the overlay window.
        // When NetHack renders a menu footer like `(end)` or `(1 of 2)`, its column marks the exact
        // left edge of the menu overlay window; otherwise use the dominant right-aligned item cluster.
        val rawStartCol = if (footerCol >= 0) {
            val itemColsNearFooter = itemMatches
                .map { m ->
                    if (m.itemStartCol > 0 && fullLines[m.row][m.itemStartCol - 1] == ' ') {
                        m.itemStartCol - 1
                    } else {
                        m.itemStartCol
                    }
                }
                .filter { kotlin.math.abs(it - footerCol) <= 6 }
            (itemColsNearFooter + footerCol).minOrNull() ?: footerCol
        } else {
            val alignedItemCols = itemMatches.map { m ->
                if (m.itemStartCol > 0 && fullLines[m.row][m.itemStartCol - 1] == ' ') {
                    m.itemStartCol - 1
                } else {
                    m.itemStartCol
                }
            }.sorted()
            // Pick median column so a stray glyph on the dungeon map at col 0 cannot pull startCol to 0
            alignedItemCols[alignedItemCols.size / 2]
        }.coerceIn(0, (cols - 10).coerceAtLeast(0))

        // Snap near-left-edge columns (0..4) to 0 for full-screen menus
        val startCol = if (rawStartCol <= 4) 0 else rawStartCol

        val lastRow = when {
            footerRow >= 0 -> footerRow
            itemMatches.isNotEmpty() -> itemMatches.maxOf { it.row }
            else -> return null
        }

        val firstRow = when {
            startCol > 0 -> {
                // Walk upward from first item/footer while the right pane has a clean blank separator column on the left
                val anchorRow = itemMatches.minOfOrNull { it.row } ?: footerRow
                var top = anchorRow
                while (top > 0) {
                    val prev = fullLines[top - 1]
                    val slice = if (startCol < prev.length) prev.substring(startCol).trim() else ""
                    val hasCleanLeftGap = prev.getOrNull(startCol - 1) == ' '
                    if (slice.isNotEmpty() && hasCleanLeftGap && !looksLikeDungeonMapLine(slice)) {
                        top--
                    } else {
                        break
                    }
                }
                top
            }
            else -> 0
        }

        val menuLines = ArrayList<MenuLine>()
        val items = ArrayList<MenuItemEntry>()
        var title: String? = null

        for (r in firstRow..lastRow) {
            val line = fullLines[r]
            if (startCol >= line.length) continue
            // If right-pane overlay, skip rows where map bled across without separator unless it's a matched item/footer
            val sliced = line.substring(startCol).trimEnd()
            val trimmed = sliced.trim()
            if (trimmed.isEmpty()) continue
            if (r == footerRow && trimmed == footerText) continue

            val parsedItem = ITEM_SLICE_REGEX.matchEntire(trimmed)
            if (parsedItem != null) {
                val selector = parsedItem.groupValues[1][0]
                val marker = parsedItem.groupValues[2].ifEmpty { parsedItem.groupValues[3] }[0]
                val desc = parsedItem.groupValues[4].trim()
                if (!looksLikeDungeonMapLine(desc)) {
                    val entry = MenuItemEntry(
                        selector = selector,
                        selected = marker == '+',
                        text = desc,
                        buc = classifyBuc(desc)
                    )
                    items.add(entry)
                    menuLines.add(MenuLine.Item(entry))
                }
            } else if (!looksLikeDungeonMapLine(trimmed)) {
                val cleanHeader = trimmed.replace("--More--", "").trim()
                if (cleanHeader.isNotEmpty()) {
                    if (title == null && items.isEmpty()) {
                        title = cleanHeader
                    }
                    menuLines.add(MenuLine.Header(cleanHeader))
                }
            }
        }

        if (items.isEmpty() && menuLines.size < 2) return null

        val isMultiPage = footerText != null && (
            footerText.contains(" of ") || footerText.contains("--More--")
        )

        return ParsedMenu(
            title = title,
            items = items,
            lines = menuLines,
            footerPrompt = footerText,
            isMultiPage = isMultiPage,
            startCol = startCol
        )
    }

    /**
     * Finds a NetHack or dgamelaunch selectable item (`a - a blessed +1 mace` or `l) Login`) on `line`,
     * returning `(colIndexOfSelector, selectorChar, Pair(isSelected, itemDescription))`.
     */
    private fun findMenuItemInLine(line: String): Triple<Int, Char, Pair<Boolean, String>>? {
        // Match rightmost valid NetHack item pattern (preceded by start-of-line or >=2 spaces for right-column overlays)
        val matches = RIGHT_OVERLAY_ITEM_REGEX.findAll(line).toList()
        val chosen = matches.lastOrNull() ?: return null
        val selectorStr = chosen.groupValues[2]
        val desc = chosen.groupValues[3].trim()
        if (looksLikeDungeonMapLine(desc)) return null
        val fullMatchText = chosen.value
        val isPlusSelected = fullMatchText.contains(" + ")
        val selectorCol = chosen.groups[2]!!.range.first
        return Triple(selectorCol, selectorStr[0], isPlusSelected to desc)
    }

    companion object {
        // Supports both classic `HP:14(18)` and curses `HP:14/18`
        private val HP_REGEX = Regex("""\bHP:(\d+)[(/](\d+)\)?""")
        private val PW_REGEX = Regex("""\bPw:(\d+)[(/](\d+)\)?""")
        private val AC_REGEX = Regex("""\bAC:(-?\d+)""")
        private val DLVL_REGEX = Regex("""\b(Dlvl:\s*\d+|Home\s*\d+|Astral Plane|Endgame)\b""")
        private val XP_REGEX = Regex("""\b(?:Xp|Exp):(\d+(?:/\d+)?)""")
        private val TURN_REGEX = Regex("""\b(?:T|Turn):(\d+)""")
        private val GOLD_REGEX = Regex("""(?:\$|Au):(\d+)""")
        private val SCORE_REGEX = Regex("""\b(?:S|Score):(\d+)""")

        private val ST_REGEX = Regex("""\bSt:(\d+(?:/(?:\d+|\*\*))?)""")
        private val DX_REGEX = Regex("""\bDx:(\d+)""")
        private val CO_REGEX = Regex("""\bCo:(\d+)""")
        private val IN_REGEX = Regex("""\bIn:(\d+)""")
        private val WI_REGEX = Regex("""\bWi:(\d+)""")
        private val CH_REGEX = Regex("""\bCh:(\d+)""")
        private val ALIGN_REGEX = Regex("""\b(Lawful|Neutral|Chaotic)\b""")

        private val BRACKET_CHOICES_REGEX = Regex("""\[([a-zA-Z0-9$*?\-\s/]+)]""")
        private val PROMPT_OR_REGEX = Regex("""\bor\b""", RegexOption.IGNORE_CASE)
        private val MENU_FOOTER_REGEX = Regex("""\((?:end|\d+\s+of\s+\d+)\)|--More--""")

        // Matches start-of-line or >=2 spaces (right-pane gap) followed by `a - item`, `a + item`, or `l) Login`
        private val RIGHT_OVERLAY_ITEM_REGEX = Regex("""(^|\s{2,})([a-zA-Z0-9$#*])(?:\s+[-+]\s+|\)\s{1,3})(\S.*)$""")
        private val ITEM_SLICE_REGEX = Regex("""^([a-zA-Z0-9$#*])\s*(?:([-+])\s+|(\))\s{1,3})(\S.*)$""")

        private val DANGER_CONDITIONS = listOf(
            "FoodPois", "Ill", "Strangled", "Slimed", "Stoned",
            "Fainting", "Fainted", "Weak", "Hungry",
            "Stun", "Conf", "Blind", "Hallu",
            "Overloaded", "Overtaxed", "Stressed", "Strained", "Burdened"
        )

        private val BLESSED_REGEX = Regex("""\bblessed\b""", RegexOption.IGNORE_CASE)
        private val UNCURSED_REGEX = Regex("""\buncursed\b""", RegexOption.IGNORE_CASE)
        private val CURSED_REGEX = Regex("""\bcursed\b""", RegexOption.IGNORE_CASE)
        private val ITEM_FLOOR_GLYPHS = setOf(')', '[', '!', '?', '/', '=', '"', '%', '*', '$', '(')
        private val NUMBER_PAD_LINE_REGEX = Regex(
            """\bnumber_pad\b\s*(?:\[([^\]]+)\]|[:=]\s*(\S+)|\s+(on|off|true|false|[0-4])\b)""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Parses `number_pad` setting from NetHack's `O` (Options) menu across 3.4/3.6/3.7 formats:
         * e.g. `number_pad [off]`, `number_pad [1: normal]`, `number_pad:1`, `number_pad:off`.
         */
        fun detectNumberPadOption(lines: List<String>): MovementMode? {
            for (line in lines) {
                if (!line.contains("number_pad", ignoreCase = true)) continue
                val match = NUMBER_PAD_LINE_REGEX.find(line) ?: continue
                val rawVal = (match.groupValues[1].ifEmpty { match.groupValues[2].ifEmpty { match.groupValues[3] } })
                    .trim()
                    .lowercase()
                return when {
                    rawVal.startsWith("off") || rawVal.startsWith("false") || rawVal.startsWith("0") || rawVal.startsWith("none") ->
                        MovementMode.VI_KEYS
                    rawVal.startsWith("on") || rawVal.startsWith("true") || rawVal.firstOrNull() in '1'..'4' ->
                        MovementMode.NUMPAD
                    else -> null
                }
            }
            return null
        }

        fun classifyBuc(itemDescription: String): BucStatus = when {
            BLESSED_REGEX.containsMatchIn(itemDescription) -> BucStatus.BLESSED
            UNCURSED_REGEX.containsMatchIn(itemDescription) -> BucStatus.UNCURSED
            CURSED_REGEX.containsMatchIn(itemDescription) -> BucStatus.CURSED
            else -> BucStatus.UNKNOWN
        }

        private fun looksLikeDungeonMapLine(text: String): Boolean {
            if (text.length < 4) return false
            var mapGlyphs = 0
            var letters = 0
            for (ch in text) {
                when (ch) {
                    '-', '|', '.', '#', '─', '│', '┌', '┐', '└', '┘', '▒', '·' -> mapGlyphs++
                    in 'a'..'z', in 'A'..'Z' -> letters++
                }
            }
            return mapGlyphs >= 5 && mapGlyphs > letters * 2
        }
    }
}
