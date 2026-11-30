package com.sshnethack.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sshnethack.nethack.Direction8
import com.sshnethack.nethack.NetHackParsedState
import com.sshnethack.ssh.MovementMode

private data class DynamicAction(
    val id: String,
    val label: String,
    val accent: Color,
    val highlighted: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Clean bottom toolbar for pure Terminal Mode (SSH login, dgamelaunch, raw terminal interaction).
 */
@Composable
fun TerminalModeBar(
    ctrlArmed: Boolean,
    onToggleCtrl: () -> Unit,
    onEscape: () -> Unit,
    onTab: () -> Unit,
    onShowSoftKeyboard: () -> Unit,
    onToggleLineInput: () -> Unit
) {
    Surface(
        color = SurfaceDark,
        border = BorderStroke(0.5.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconToggleChip(
                icon = Icons.Default.Keyboard,
                label = "키보드",
                active = true,
                accent = AccentBlue,
                onClick = onShowSoftKeyboard
            )
            IconToggleChip(
                icon = Icons.Default.EditNote,
                label = "문장 입력",
                active = false,
                accent = AccentAmber,
                onClick = onToggleLineInput
            )
            KeyChip(
                label = "Ctrl",
                accent = AccentBlue,
                active = ctrlArmed,
                onClick = onToggleCtrl
            )
            KeyChip(label = "Esc", accent = AccentRed, onClick = onEscape)
            KeyChip(label = "Tab", onClick = onTab)
        }
    }
}

/**
 * Zero-scroll, Context-Aware NetHack Quick Board:
 * - Row 1 (Dynamic Context Row): Automatically adapts to `@`'s surroundings & quiver state
 *   (e.g., `<` -> `▲ 윗층`, `>` -> `▼ 아래층`, Chest/Box -> `상자 열기`, Quivered -> `f 발사`,
 *    Items -> `, 줍기`, Closed Door `+` -> `o 문열기`, Trap `^` -> `함정해제`, Hungry -> `e 먹기`).
 * - Row 2 (Fixed Dungeon Core Row): Non-scrolling dungeon-view actions (`i 가방`, `s 탐색`, `차기`, `기타 명령`).
 * - Optional Collapsible 8-Way D-Pad sits cleanly beside the core dungeon buttons.
 */
@Composable
fun QuickActionBar(
    parsed: NetHackParsedState,
    movementMode: MovementMode,
    onDirection: (Direction8) -> Unit,
    onOpenInventory: () -> Unit,
    onOpenMoreCommands: () -> Unit,
    onShowSoftKeyboard: () -> Unit,
    onSendChar: (Char) -> Unit,
    onSendCtrl: (Char) -> Unit,
    onSendMeta: (Char) -> Unit,
    onSendRaw: (String) -> Unit
) {
    val ctx = parsed.dungeonContext

    // Build up to 4 dynamic context actions (no horizontal scrolling!)
    val dynamicActions = buildList {
        if (ctx.onStairsUp) {
            add(DynamicAction("up", "▲ 윗층", AccentPurple, highlighted = true) { onSendChar('<') })
        }
        if (ctx.onStairsDown) {
            add(DynamicAction("down", "▼ 아래층", AccentPurple, highlighted = true) { onSendChar('>') })
        }
        if (ctx.onContainer) {
            add(DynamicAction("loot", "상자 열기", AccentAmber, highlighted = true) { onSendRaw("#loot\r") })
        }
        if (ctx.hasQuiveredAmmo) {
            add(DynamicAction("fire", "f 발사", AccentAmber, highlighted = true) { onSendChar('f') })
        }
        if (ctx.onItems) {
            add(DynamicAction("pickup", ", 줍기", AccentGreen, highlighted = true) { onSendChar(',') })
        }
        if (ctx.onAltar) {
            add(DynamicAction("pray", "기도", AccentBlue, highlighted = true) { onSendRaw("#pray\r") })
        }
        if (ctx.onFountain) {
            add(DynamicAction("drink", "마시기", AccentBlue, highlighted = true) { onSendChar('q') })
        }
        if (ctx.nearTrap) {
            add(DynamicAction("untrap", "함정해제", AccentRed, highlighted = true) { onSendRaw("#untrap\r") })
        }
        if (ctx.nearClosedDoor) {
            add(DynamicAction("open", "o 문열기", AccentBlue, highlighted = true) { onSendChar('o') })
        }
        if (ctx.onCorpse || ctx.isHungry) {
            add(DynamicAction("eat", "e 먹기", AccentGreen, highlighted = true) { onSendChar('e') })
        }
        if (ctx.isLowHp && none { it.id == "pray" }) {
            add(DynamicAction("pray_hp", "긴급 기도", AccentRed, highlighted = true) { onSendRaw("#pray\r") })
        }

        // Fill remaining slots up to 4 with essential dungeon-view actions so layout stays stable
        val fallbacks = listOf(
            DynamicAction("open", "o 문열기", TextPrimary) { onSendChar('o') },
            DynamicAction("pickup", ", 줍기", AccentAmber) { onSendChar(',') },
            DynamicAction("close", "c 문닫기", TextPrimary) { onSendChar('c') },
            DynamicAction("throw", "t 던지기", TextPrimary) { onSendChar('t') },
            DynamicAction("farlook", "; 보기", TextPrimary) { onSendChar(';') }
        )
        for (fb in fallbacks) {
            if (size >= 4) break
            if (none { it.id == fb.id }) {
                add(fb)
            }
        }
    }.take(4)

    Surface(
        color = SurfaceDark,
        border = BorderStroke(0.5.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Contextual Prompt Strip (appears ONLY when NetHack asks [ynq], [a-ce or ?*], or --More--)
            if (parsed.promptChoices.isNotEmpty() || parsed.hasMorePrompt) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "응답:",
                        fontSize = 11.sp,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    if (parsed.hasMorePrompt) {
                        KeyChip(
                            label = "계속 (--More--)",
                            accent = AccentAmber,
                            active = true,
                            onClick = { onSendChar(' ') }
                        )
                    }
                    // Prioritize `?` (list) and `*` (all) so they are always immediately visible
                    val orderedChoices = buildList {
                        if ('?' in parsed.promptChoices) add('?')
                        if ('*' in parsed.promptChoices) add('*')
                        parsed.promptChoices.forEach { ch ->
                            if (ch != '?' && ch != '*') add(ch)
                        }
                    }
                    orderedChoices.take(8).forEach { choice ->
                        val (chipLabel, chipAccent) = when (choice) {
                            '?' -> "? 목록" to AccentBlue
                            '*' -> "* 전체" to AccentPurple
                            '-' -> "- 맨손" to AccentAmber
                            else -> choice.toString() to AccentGreen
                        }
                        KeyChip(
                            label = chipLabel,
                            accent = chipAccent,
                            active = true,
                            onClick = { onSendChar(choice) }
                        )
                    }
                    if (parsed.promptChoices.isNotEmpty()) {
                        KeyChip(
                            label = "Esc",
                            accent = AccentRed,
                            active = false,
                            onClick = { onSendRaw("\u001b") }
                        )
                    }
                }
            }

            // Row 1: Dynamic Context-Aware Dungeon Bar (4 equal-width buttons, zero scroll!)
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                dynamicActions.forEach { act ->
                    ActionGridButton(
                        label = act.label,
                        modifier = Modifier.weight(1f),
                        tint = act.accent,
                        active = act.highlighted,
                        onClick = act.onClick
                    )
                }
            }

            // D-Pad + Fixed Dungeon-View Core Actions (zero horizontal scroll!)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val labels = if (movementMode == MovementMode.VI_KEYS) {
                    arrayOf("↖ y", "↑ k", "↗ u", "← h", "· .", "→ l", "↙ b", "↓ j", "↘ n")
                } else {
                    arrayOf("↖ 7", "↑ 8", "↗ 9", "← 4", "· .", "→ 6", "↙ 1", "↓ 2", "↘ 3")
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DpadKey(labels[0]) { onDirection(Direction8.NW) }
                        DpadKey(labels[1]) { onDirection(Direction8.N) }
                        DpadKey(labels[2]) { onDirection(Direction8.NE) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DpadKey(labels[3]) { onDirection(Direction8.W) }
                        DpadKey(labels[4], isCenter = true) { onDirection(Direction8.WAIT) }
                        DpadKey(labels[5]) { onDirection(Direction8.E) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DpadKey(labels[6]) { onDirection(Direction8.SW) }
                        DpadKey(labels[7]) { onDirection(Direction8.S) }
                        DpadKey(labels[8]) { onDirection(Direction8.SE) }
                    }
                }

                // 2x3 Fixed Dungeon Core Cluster + Prominent "기타 명령"
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ActionGridButton("i 가방", Modifier.weight(1f), AccentGreen) { onOpenInventory() }
                        ActionGridButton("s 탐색", Modifier.weight(1f), AccentBlue) { onSendChar('s') }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ActionGridButton("차기", Modifier.weight(1f), AccentRed) { onSendCtrl('d') }
                        ActionGridButton("키보드", Modifier.weight(1f), AccentAmber) { onShowSoftKeyboard() }
                    }
                    Button(
                        onClick = onOpenMoreCommands,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentBlue.copy(alpha = 0.22f),
                            contentColor = AccentBlue
                        ),
                        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("기타 명령", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DpadKey(
    label: String,
    isCenter: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isCenter) SurfaceDark else SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier
            .width(50.dp)
            .height(34.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun ActionGridButton(
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) tint.copy(alpha = 0.24f) else SurfaceElevated,
            contentColor = tint
        ),
        border = BorderStroke(1.dp, if (active) tint else BorderSubtle),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        shape = RoundedCornerShape(7.dp),
        modifier = modifier.height(34.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun KeyChip(
    label: String,
    accent: Color = TextPrimary,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) accent.copy(alpha = 0.24f) else SurfaceElevated,
        border = BorderStroke(1.dp, if (active) accent else BorderSubtle),
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier.height(32.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp)
        ) {
            Text(
                text = label,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun IconToggleChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) accent.copy(alpha = 0.2f) else SurfaceElevated,
        border = BorderStroke(1.dp, if (active) accent else BorderSubtle),
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier.height(32.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else TextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                color = if (active) accent else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
