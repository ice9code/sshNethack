package com.sshnethack.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sshnethack.nethack.AppDisplayMode
import com.sshnethack.nethack.FullScreenTab
import com.sshnethack.nethack.NetHackParsedState

/**
 * Top bar with a 1-tap Mode Switch (`게임` <-> `터미널`):
 * - In Terminal Mode: clean minimal header (mode toggle + server label + disconnect only).
 * - In Game Mode: adds mobile-native Message Banner (`--More--`, Full-Screen Messages) and `Inv` / camera tools.
 */
@Composable
fun PinnedHudBar(
    displayMode: AppDisplayMode,
    isInDungeon: Boolean,
    serverLabel: String,
    parsed: NetHackParsedState,
    zoomScale: Float,
    autoFollowCursor: Boolean,
    onSelectMode: (AppDisplayMode) -> Unit,
    onOpenTab: (FullScreenTab) -> Unit,
    onAdvanceMore: () -> Unit,
    onToggleAutoFollow: () -> Unit,
    onToggleZoomPreset: () -> Unit,
    onDisconnect: () -> Unit
) {
    Surface(
        color = SurfaceDark,
        border = BorderStroke(0.5.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Row 1: Mode Switcher (`게임` | `터미널`) + mode-appropriate toolbar icons
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                ModeSwitchPill(
                    displayMode = displayMode,
                    onSelectMode = onSelectMode
                )

                Spacer(Modifier.width(8.dp))

                if (displayMode == AppDisplayMode.TERMINAL || !isInDungeon) {
                    Text(
                        text = if (displayMode == AppDisplayMode.GAME) "로그인 / 캐릭터 선택 ($serverLabel)" else serverLabel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = parsed.status.titleAndName.ifBlank { serverLabel },
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    // Full-screen Inventory / Menu button (Game Mode only)
                    Surface(
                        onClick = { onOpenTab(FullScreenTab.INVENTORY) },
                        color = if (parsed.activeMenu != null) AccentGreen.copy(alpha = 0.22f) else SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (parsed.activeMenu != null) AccentGreen else BorderSubtle
                        ),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.List,
                                contentDescription = "인벤토리 풀스크린",
                                tint = if (parsed.activeMenu != null) AccentGreen else TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "Inv",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (parsed.activeMenu != null) AccentGreen else TextPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleAutoFollow,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = "'@' 자동 중앙 추적",
                            tint = if (autoFollowCursor) AccentGreen else TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleZoomPreset,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FitScreen,
                            contentDescription = "화면 배율 전환 (${String.format("%.1fx", zoomScale)})",
                            tint = if (zoomScale > 1.05f) AccentAmber else TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "접속 종료",
                        tint = AccentRed.copy(alpha = 0.85f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Row 2 (Game Mode in dungeon ONLY): Fixed 2-line height so dungeon canvas never shifts
            if (displayMode == AppDisplayMode.GAME && isInDungeon) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clickable { onOpenTab(FullScreenTab.MESSAGES) }
                        .padding(start = 10.dp, end = 8.dp, bottom = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Forum,
                        contentDescription = "메시지 전체보기",
                        tint = if (parsed.hasMorePrompt) AccentAmber else AccentBlue,
                        modifier = Modifier
                            .align(Alignment.Top)
                            .padding(top = 1.dp)
                            .size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = parsed.topMessage.ifBlank {
                            if (parsed.messageHistory.isNotEmpty()) {
                                parsed.messageHistory.last().text
                            } else {
                                "메시지 로그 (터치하여 풀스크린으로 보기)"
                            }
                        },
                        color = if (parsed.topMessage.isNotBlank()) TextPrimary else TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .align(Alignment.Top)
                    )

                    if (parsed.hasMorePrompt) {
                        Spacer(Modifier.width(6.dp))
                        Button(
                            onClick = onAdvanceMore,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentAmber,
                                contentColor = TerminalBg
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                text = "--More--",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    val menu = parsed.activeMenu
                    if (menu != null) {
                        Spacer(Modifier.width(6.dp))
                        Button(
                            onClick = { onOpenTab(FullScreenTab.INVENTORY) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = TerminalBg
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                text = if (menu.items.isNotEmpty()) "메뉴(${menu.items.size})" else "전체보기",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSwitchPill(
    displayMode: AppDisplayMode,
    onSelectMode: (AppDisplayMode) -> Unit
) {
    Surface(
        color = TerminalBg,
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(2.dp)
        ) {
            val isGame = displayMode == AppDisplayMode.GAME
            Surface(
                onClick = { onSelectMode(AppDisplayMode.GAME) },
                color = if (isGame) AccentGreen.copy(alpha = 0.24f) else TerminalBg,
                shape = RoundedCornerShape(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Gamepad,
                        contentDescription = null,
                        tint = if (isGame) AccentGreen else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "게임",
                        fontSize = 11.sp,
                        fontWeight = if (isGame) FontWeight.Bold else FontWeight.Medium,
                        color = if (isGame) AccentGreen else TextSecondary
                    )
                }
            }

            Surface(
                onClick = { onSelectMode(AppDisplayMode.TERMINAL) },
                color = if (!isGame) AccentBlue.copy(alpha = 0.24f) else TerminalBg,
                shape = RoundedCornerShape(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = null,
                        tint = if (!isGame) AccentBlue else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "터미널",
                        fontSize = 11.sp,
                        fontWeight = if (!isGame) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isGame) AccentBlue else TextSecondary
                    )
                }
            }
        }
    }
}
