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
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Gamepad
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

private data class QuickMacro(
    val label: String,
    val accent: Color = TextPrimary,
    val onClick: () -> Unit
)

/**
 * Clean bottom toolbar for pure Terminal Mode (SSH login, dgamelaunch, raw terminal interaction).
 * Provides standard keyboard access plus essential terminal keys (`Esc`, `Ctrl`, `Tab`) without any game UI.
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
 * Streamlined NetHack Game Pad (shown ONLY once actual gameplay has started):
 * - Prioritizes the most frequently used NetHack gameplay commands right up front.
 * - Omits low-value terminal keys (Space, Enter, Esc, Ctrl, Tab) from the main pad.
 * - Surfaces contextual `[ynq]` / `--More--` responses only when NetHack actively prompts.
 */
@Composable
fun QuickActionBar(
    parsed: NetHackParsedState,
    runArmed: Boolean,
    showDpad: Boolean,
    movementMode: MovementMode,
    onDirection: (Direction8) -> Unit,
    onOpenInventory: () -> Unit,
    onSendChar: (Char) -> Unit,
    onSendCtrl: (Char) -> Unit,
    onSendMeta: (Char) -> Unit,
    onSendRaw: (String) -> Unit,
    onToggleRun: () -> Unit,
    onToggleDpad: () -> Unit,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Contextual Prompt Strip (appears ONLY when NetHack asks [ynq] or --More--)
            if (parsed.promptChoices.isNotEmpty() || parsed.hasMorePrompt) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    parsed.promptChoices.forEach { choice ->
                        KeyChip(
                            label = choice.toString(),
                            accent = AccentGreen,
                            active = true,
                            onClick = { onSendChar(choice) }
                        )
                    }
                }
            }

            // Collapsible 8-Way D-Pad + 9 Most Frequent NetHack Commands Grid
            if (showDpad) {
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
                            DpadKey(labels[0], runArmed) { onDirection(Direction8.NW) }
                            DpadKey(labels[1], runArmed) { onDirection(Direction8.N) }
                            DpadKey(labels[2], runArmed) { onDirection(Direction8.NE) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DpadKey(labels[3], runArmed) { onDirection(Direction8.W) }
                            DpadKey(labels[4], false, isCenter = true) { onDirection(Direction8.WAIT) }
                            DpadKey(labels[5], runArmed) { onDirection(Direction8.E) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DpadKey(labels[6], runArmed) { onDirection(Direction8.SW) }
                            DpadKey(labels[7], runArmed) { onDirection(Direction8.S) }
                            DpadKey(labels[8], runArmed) { onDirection(Direction8.SE) }
                        }
                    }

                    // 3x3 Most Frequently Used NetHack Commands
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ActionGridButton("i 가방", Modifier.weight(1f), AccentGreen) { onOpenInventory() }
                            ActionGridButton(", 줍기", Modifier.weight(1f), AccentAmber) { onSendChar(',') }
                            ActionGridButton("s 탐색", Modifier.weight(1f), AccentBlue) { onSendChar('s') }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ActionGridButton("o 열기", Modifier.weight(1f), TextPrimary) { onSendChar('o') }
                            ActionGridButton("c 닫기", Modifier.weight(1f), TextPrimary) { onSendChar('c') }
                            ActionGridButton("차기", Modifier.weight(1f), AccentRed) { onSendCtrl('d') }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ActionGridButton("e 먹기", Modifier.weight(1f), TextPrimary) { onSendChar('e') }
                            ActionGridButton("q 마시기", Modifier.weight(1f), TextPrimary) { onSendChar('q') }
                            ActionGridButton("r 읽기", Modifier.weight(1f), TextPrimary) { onSendChar('r') }
                        }
                    }
                }
            }

            // Frequently-Used NetHack Command Strip (most used commands FIRST!)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                val primaryMacros = if (!showDpad) {
                    listOf(
                        QuickMacro("i 가방", AccentGreen) { onOpenInventory() },
                        QuickMacro(", 줍기", AccentAmber) { onSendChar(',') },
                        QuickMacro("s 탐색", AccentBlue) { onSendChar('s') },
                        QuickMacro("o 열기") { onSendChar('o') },
                        QuickMacro("c 닫기") { onSendChar('c') },
                        QuickMacro("차기", AccentRed) { onSendCtrl('d') },
                        QuickMacro("e 먹기") { onSendChar('e') },
                        QuickMacro("q 마시기") { onSendChar('q') },
                        QuickMacro("r 읽기") { onSendChar('r') }
                    )
                } else {
                    emptyList()
                }

                primaryMacros.forEach { macro ->
                    KeyChip(label = macro.label, accent = macro.accent, onClick = macro.onClick)
                }

                KeyChip(
                    label = "Run",
                    accent = AccentAmber,
                    active = runArmed,
                    onClick = onToggleRun
                )

                val secondaryMacros = listOf(
                    QuickMacro("S 저장", AccentBlue) { onSendChar('S') },
                    QuickMacro("< 위계단", AccentPurple) { onSendChar('<') },
                    QuickMacro("> 아래계단", AccentPurple) { onSendChar('>') },
                    QuickMacro(": 발밑") { onSendChar(':') },
                    QuickMacro("; 둘러보기") { onSendChar(';') },
                    QuickMacro("w 무기") { onSendChar('w') },
                    QuickMacro("W 입기") { onSendChar('W') },
                    QuickMacro("T 벗기") { onSendChar('T') },
                    QuickMacro("d 버리기") { onSendChar('d') },
                    QuickMacro("a 사용") { onSendChar('a') },
                    QuickMacro("z 지팡이") { onSendChar('z') },
                    QuickMacro("t 던지기") { onSendChar('t') },
                    QuickMacro("f 발사") { onSendChar('f') },
                    QuickMacro("Z 주문") { onSendChar('Z') },
                    QuickMacro("기도", AccentBlue) { onSendMeta('p') },
                    QuickMacro("상자열기") { onSendMeta('l') },
                    QuickMacro("담그기") { onSendMeta('d') },
                    QuickMacro("함정해제") { onSendMeta('u') },
                    QuickMacro("이전로그") { onSendCtrl('p') },
                    QuickMacro("Elbereth", AccentGreen) { onSendRaw("E-Elbereth\r") },
                    QuickMacro("# 확장명령") { onSendChar('#') },
                    QuickMacro("? 도움말") { onSendChar('?') }
                )

                secondaryMacros.forEach { macro ->
                    KeyChip(label = macro.label, accent = macro.accent, onClick = macro.onClick)
                }

                // Utility toggles placed at the end so gameplay commands come first
                IconToggleChip(
                    icon = Icons.Default.Gamepad,
                    label = "D-Pad",
                    active = showDpad,
                    accent = AccentGreen,
                    onClick = onToggleDpad
                )
                IconToggleChip(
                    icon = Icons.Default.Keyboard,
                    label = "키보드",
                    active = false,
                    accent = AccentBlue,
                    onClick = onShowSoftKeyboard
                )
                IconToggleChip(
                    icon = Icons.Default.EditNote,
                    label = "문장/#",
                    active = false,
                    accent = AccentAmber,
                    onClick = onToggleLineInput
                )
            }
        }
    }
}

@Composable
private fun DpadKey(
    label: String,
    runHighlight: Boolean,
    isCenter: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = when {
            runHighlight -> AccentAmber.copy(alpha = 0.2f)
            isCenter -> SurfaceDark
            else -> SurfaceElevated
        },
        border = BorderStroke(
            1.dp,
            if (runHighlight) AccentAmber else BorderSubtle
        ),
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
                color = if (runHighlight) AccentAmber else TextPrimary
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
            containerColor = if (active) tint.copy(alpha = 0.28f) else SurfaceElevated,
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
                color = if (active) accent else accent,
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
