package com.sshnethack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class PaletteCommand(
    val keyHint: String,
    val label: String,
    val accent: Color = TextPrimary,
    val action: () -> Unit
)

/**
 * Full-screen categorized command palette ("기타 명령") for item-targeted & non-spatial NetHack actions
 * (equipping armor/weapons, eating/quaffing/reading, quivering, extended `#` commands, save, options).
 * Eliminates horizontal scrolling on the bottom quick board.
 */
@Composable
fun MoreCommandsOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSendChar: (Char) -> Unit,
    onSendCtrl: (Char) -> Unit,
    onSendMeta: (Char) -> Unit,
    onSendRaw: (String) -> Unit,
    onShowSoftKeyboard: () -> Unit,
    onToggleLineInput: () -> Unit
) {
    if (!visible) return

    BackHandler(onBack = onDismiss)

    fun runAndClose(block: () -> Unit) {
        onDismiss()
        block()
    }

    Surface(
        color = TerminalBg,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 4.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "기타 명령",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "장비 교체 · 아이템 사용 · 특수 명령 · 시스템",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "닫기", tint = TextPrimary)
                }
            }

            HorizontalDivider(color = BorderSubtle)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CommandCategorySection(
                    title = "장비 & 인벤토리 관리",
                    commands = listOf(
                        PaletteCommand("w", "무기 들기", AccentBlue) { runAndClose { onSendChar('w') } },
                        PaletteCommand("x", "보조무기 교체", AccentBlue) { runAndClose { onSendChar('x') } },
                        PaletteCommand("Q", "화살/투척 준비", AccentAmber) { runAndClose { onSendChar('Q') } },
                        PaletteCommand("W", "갑옷 입기", AccentGreen) { runAndClose { onSendChar('W') } },
                        PaletteCommand("T", "갑옷 벗기", TextPrimary) { runAndClose { onSendChar('T') } },
                        PaletteCommand("P", "반지/목걸이 착용", AccentPurple) { runAndClose { onSendChar('P') } },
                        PaletteCommand("R", "반지/목걸이 해제", TextPrimary) { runAndClose { onSendChar('R') } },
                        PaletteCommand("d", "아이템 버리기", AccentRed) { runAndClose { onSendChar('d') } },
                        PaletteCommand("D", "여러 개 버리기", AccentRed) { runAndClose { onSendChar('D') } }
                    )
                )

                CommandCategorySection(
                    title = "소비 & 전투 도구",
                    commands = listOf(
                        PaletteCommand("e", "먹기", AccentGreen) { runAndClose { onSendChar('e') } },
                        PaletteCommand("q", "물약 마시기", AccentBlue) { runAndClose { onSendChar('q') } },
                        PaletteCommand("r", "두루마리 읽기", AccentAmber) { runAndClose { onSendChar('r') } },
                        PaletteCommand("a", "도구 사용", TextPrimary) { runAndClose { onSendChar('a') } },
                        PaletteCommand("z", "지팡이 사용", AccentPurple) { runAndClose { onSendChar('z') } },
                        PaletteCommand("Z", "주문 시전", AccentPurple) { runAndClose { onSendChar('Z') } },
                        PaletteCommand("t", "던지기", AccentAmber) { runAndClose { onSendChar('t') } },
                        PaletteCommand("f", "발사 (Quiver)", AccentAmber) { runAndClose { onSendChar('f') } },
                        PaletteCommand("c", "문 닫기", TextPrimary) { runAndClose { onSendChar('c') } }
                    )
                )

                CommandCategorySection(
                    title = "던전 특수 & 확장 명령",
                    commands = listOf(
                        PaletteCommand("#pray", "기도하기", AccentBlue) { runAndClose { onSendRaw("#pray\r") } },
                        PaletteCommand("#loot", "상자 열기", AccentAmber) { runAndClose { onSendRaw("#loot\r") } },
                        PaletteCommand("#dip", "담그기", AccentBlue) { runAndClose { onSendRaw("#dip\r") } },
                        PaletteCommand("#untrap", "함정 해제", AccentRed) { runAndClose { onSendRaw("#untrap\r") } },
                        PaletteCommand("#force", "자물쇠 부수기", AccentRed) { runAndClose { onSendRaw("#force\r") } },
                        PaletteCommand("#enhance", "무기/마법 스킬", AccentGreen) { runAndClose { onSendRaw("#enhance\r") } },
                        PaletteCommand("Elbereth", "Elbereth 새기기", AccentGreen) { runAndClose { onSendRaw("E-Elbereth\r") } },
                        PaletteCommand("\\", "식별 목록", TextPrimary) { runAndClose { onSendChar('\\') } },
                        PaletteCommand("^X", "캐릭터 상세", TextPrimary) { runAndClose { onSendCtrl('x') } },
                        PaletteCommand(":", "발밑 확인", TextPrimary) { runAndClose { onSendChar(':') } },
                        PaletteCommand(";", "멀리 살펴보기", TextPrimary) { runAndClose { onSendChar(';') } },
                        PaletteCommand("#", "확장명령 입력", AccentAmber) { runAndClose { onSendChar('#') } }
                    )
                )

                CommandCategorySection(
                    title = "시스템 & 입력",
                    commands = listOf(
                        PaletteCommand("S", "게임 저장", AccentBlue) { runAndClose { onSendChar('S') } },
                        PaletteCommand("O", "NetHack 옵션", TextPrimary) { runAndClose { onSendChar('O') } },
                        PaletteCommand("?", "도움말", TextPrimary) { runAndClose { onSendChar('?') } },
                        PaletteCommand("Kbd", "키보드 열기", AccentBlue) { runAndClose { onShowSoftKeyboard() } },
                        PaletteCommand("Line", "문장/# 입력창", AccentAmber) { runAndClose { onToggleLineInput() } }
                    )
                )
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(44.dp)
            ) {
                Text("던전 화면으로 돌아가기", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun CommandCategorySection(
    title: String,
    commands: List<PaletteCommand>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = AccentAmber
        )

        commands.chunked(3).forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowItems.forEach { cmd ->
                    Button(
                        onClick = cmd.action,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceDark,
                            contentColor = cmd.accent
                        ),
                        border = BorderStroke(1.dp, cmd.accent.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 66.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                        ) {
                            Text(
                                text = cmd.keyHint,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                color = cmd.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = cmd.label,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
