package com.sshnethack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sshnethack.nethack.BucStatus
import com.sshnethack.nethack.FullScreenTab
import com.sshnethack.nethack.MenuLine
import com.sshnethack.nethack.NetHackParsedState
import com.sshnethack.nethack.ParsedMenu

/**
 * Full-Screen Reader Modal tailored for narrow mobile phone screens:
 * 1. Messages Tab: Large, wrapped current message + live `--More--` stepping + turn-stamped history.
 * 2. Inventory/Menu Tab: Strips map columns on the left, highlights BUC status (`blessed`/`cursed`),
 *    and turns every `a - item` row into a full-width tappable card with optional count prefix.
 * 3. Raw 24-Line Tab: Full-screen readable view of all 24 terminal rows (wrap or 80-col scroll).
 */
@Composable
fun FullScreenReaderOverlay(
    activeTab: FullScreenTab,
    parsed: NetHackParsedState,
    onSwitchTab: (FullScreenTab) -> Unit,
    onDismiss: () -> Unit,
    onSendChar: (Char) -> Unit,
    onSendCtrl: (Char) -> Unit,
    onSendRaw: (String) -> Unit,
    onSelectMenuItem: (Char, Int?) -> Unit,
    onEscape: () -> Unit,
    onEnter: () -> Unit
) {
    if (activeTab == FullScreenTab.NONE) return

    BackHandler(onBack = onDismiss)

    // Render directly inside the main edge-to-edge Window so statusBarsPadding() and
    // navigationBarsPadding() reliably prevent bottom buttons from being clipped under nav bar.
    Surface(
        color = TerminalBg,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
                // Top Header & Tab Switcher
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp)
                ) {
                    Text(
                        text = "풀스크린 리더",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "닫기", tint = TextPrimary)
                    }
                }

                val tabIndex = when (activeTab) {
                    FullScreenTab.MESSAGES -> 0
                    FullScreenTab.INVENTORY -> 1
                    FullScreenTab.RAW_SCREEN -> 2
                    FullScreenTab.NONE -> 0
                }
                val menuBadge = parsed.activeMenu?.items?.size?.takeIf { it > 0 }?.let { " ($it)" } ?: ""

                TabRow(
                    selectedTabIndex = tabIndex,
                    containerColor = SurfaceDark,
                    contentColor = AccentBlue
                ) {
                    Tab(
                        selected = tabIndex == 0,
                        onClick = { onSwitchTab(FullScreenTab.MESSAGES) },
                        text = { Text("메시지 로그", fontSize = 13.sp) }
                    )
                    Tab(
                        selected = tabIndex == 1,
                        onClick = { onSwitchTab(FullScreenTab.INVENTORY) },
                        text = { Text("인벤토리/메뉴$menuBadge", fontSize = 13.sp) }
                    )
                    Tab(
                        selected = tabIndex == 2,
                        onClick = { onSwitchTab(FullScreenTab.RAW_SCREEN) },
                        text = { Text("전체 화면(24행)", fontSize = 13.sp) }
                    )
                }

                when (activeTab) {
                    FullScreenTab.MESSAGES -> FullScreenMessagesPane(
                        parsed = parsed,
                        onSendChar = onSendChar,
                        onSendCtrl = onSendCtrl,
                        onDismiss = onDismiss
                    )
                    FullScreenTab.INVENTORY -> FullScreenInventoryPane(
                        menu = parsed.activeMenu,
                        hasMore = parsed.hasMorePrompt,
                        onSelectMenuItem = onSelectMenuItem,
                        onSendChar = onSendChar,
                        onSendRaw = onSendRaw,
                        onEnter = onEnter,
                        onEscapeAndClose = {
                            onEscape()
                            onDismiss()
                        }
                    )
                    FullScreenTab.RAW_SCREEN -> FullScreenRawTextPane(
                        lines = parsed.rawScreenLines,
                        hasMore = parsed.hasMorePrompt,
                        onSendChar = onSendChar,
                        onDismiss = onDismiss
                    )
                    FullScreenTab.NONE -> Unit
                }
            }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullScreenMessagesPane(
    parsed: NetHackParsedState,
    onSendChar: (Char) -> Unit,
    onSendCtrl: (Char) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Current Live Top Message Card
        Surface(
            color = SurfaceDark,
            border = BorderStroke(
                1.dp,
                if (parsed.hasMorePrompt) AccentAmber else AccentBlue.copy(alpha = 0.6f)
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "현재 메시지",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (parsed.hasMorePrompt) AccentAmber else AccentBlue
                )
                Text(
                    text = parsed.topMessage.ifBlank { "(현재 상단 메시지가 비어 있습니다)" },
                    fontSize = 18.sp,
                    lineHeight = 25.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )

                if (parsed.hasMorePrompt) {
                    Button(
                        onClick = { onSendChar(' ') },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentAmber,
                            contentColor = TerminalBg
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            text = "다음 메시지 넘기기 (--More-- / Space)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }

                if (parsed.promptChoices.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        parsed.promptChoices.forEach { ch ->
                            Button(
                                onClick = { onSendChar(ch) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentGreen,
                                    contentColor = TerminalBg
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("선택: $ch", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "최근 메시지 기록 (${parsed.messageHistory.size})",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
            OutlinedButton(
                onClick = { onSendCtrl('p') },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Text("서버 이전 메시지 (Ctrl+P)", fontSize = 12.sp)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val reversed = parsed.messageHistory.asReversed()
            if (reversed.isEmpty()) {
                item {
                    Text(
                        text = "아직 수집된 메시지가 없습니다. 게임을 진행하면 상단 메시지가 자동으로 기록됩니다.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
            } else {
                items(reversed, key = { it.id }) { entry ->
                    Surface(
                        color = SurfaceDark,
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (entry.turn != null) {
                                Surface(
                                    color = SurfaceElevated,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.padding(end = 10.dp, top = 2.dp)
                                ) {
                                    Text(
                                        text = "T:${entry.turn}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = AccentPurple,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = entry.text,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            Text("던전 화면으로 돌아가기")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullScreenInventoryPane(
    menu: ParsedMenu?,
    hasMore: Boolean,
    onSelectMenuItem: (Char, Int?) -> Unit,
    onSendChar: (Char) -> Unit,
    onSendRaw: (String) -> Unit,
    onEnter: () -> Unit,
    onEscapeAndClose: () -> Unit
) {
    var selectedCountPrefix by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (menu == null) {
            // Empty state with 1-tap NetHack inventory/menu launchers
            Surface(
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "현재 열려 있는 인벤토리/선택 메뉴가 없습니다",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "아래 버튼을 누르면 NetHack 서버에 명령을 보내고 이 풀스크린 화면에서 바로 큰 글씨로 확인·선택할 수 있습니다.",
                        fontSize = 14.sp,
                        color = TextSecondary
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSendChar('i') },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = TerminalBg)
                        ) {
                            Text("i 인벤토리 열기", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { onSendChar(',') }) {
                            Text(", 바닥 아이템 줍기")
                        }
                        OutlinedButton(onClick = { onSendChar('d') }) {
                            Text("d 아이템 버리기")
                        }
                        OutlinedButton(onClick = { onSendChar('\\') }) {
                            Text("\\ 식별된 아이템 목록")
                        }
                        OutlinedButton(onClick = { onSendRaw("#enhance\r") }) {
                            Text("#enhance 스킬 창")
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        } else {
            // Quantity Stepper Row for partial stack drop/pickup
            if (menu.items.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text("수량:", fontSize = 12.sp, color = TextSecondary)
                    listOf(null to "전체/기본", 1 to "1개", 2 to "2개", 5 to "5개", 10 to "10개").forEach { (cnt, label) ->
                        FilterChip(
                            selected = selectedCountPrefix == cnt,
                            onClick = { selectedCountPrefix = cnt },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(menu.lines) { line ->
                    when (line) {
                        is MenuLine.Header -> {
                            Text(
                                text = line.text,
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                            )
                            HorizontalDivider(color = BorderSubtle)
                        }

                        is MenuLine.Item -> {
                            val item = line.entry
                            val (bucColor, bucLabel) = when (item.buc) {
                                BucStatus.BLESSED -> AccentGreen to "BLESSED"
                                BucStatus.CURSED -> AccentRed to "CURSED"
                                BucStatus.UNCURSED -> AccentBlue to "UNCURSED"
                                BucStatus.UNKNOWN -> BorderSubtle to null
                            }

                            Surface(
                                onClick = {
                                    onSelectMenuItem(item.selector, selectedCountPrefix)
                                    selectedCountPrefix = null
                                },
                                color = if (item.selected) AccentGreen.copy(alpha = 0.16f) else SurfaceDark,
                                border = BorderStroke(
                                    1.dp,
                                    if (item.selected) AccentGreen else bucColor.copy(alpha = 0.65f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                                ) {
                                    // Selector Keycap Badge
                                    Surface(
                                        color = if (item.selected) AccentGreen else SurfaceElevated,
                                        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.6f)),
                                        shape = RoundedCornerShape(7.dp)
                                    ) {
                                        Text(
                                            text = if (item.selected) "${item.selector} ✓" else "${item.selector}",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = if (item.selected) TerminalBg else AccentBlue,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }

                                    Spacer(Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.text,
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (bucLabel != null) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = bucLabel,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = bucColor
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (menu.footerPrompt != null) {
                Text(
                    text = "페이지 상태: ${menu.footerPrompt}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = AccentAmber
                )
            }
        }

        // Clean, narrow-screen-friendly bottom action bar (always fully visible above navigation bar)
        if (menu != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (menu.isMultiPage || hasMore) {
                    Button(
                        onClick = { onSendChar(' ') },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentAmber,
                            contentColor = TerminalBg
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "다음 페이지",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                } else {
                    Button(
                        onClick = onEnter,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentBlue,
                            contentColor = TerminalBg
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = "확인",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                }

                OutlinedButton(
                    onClick = onEscapeAndClose,
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text("닫기", color = AccentRed, fontSize = 13.sp, maxLines = 1)
                }
            }
        } else {
            OutlinedButton(
                onClick = onEscapeAndClose,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Text("던전 화면으로 돌아가기", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun FullScreenRawTextPane(
    lines: List<String>,
    hasMore: Boolean,
    onSendChar: (Char) -> Unit,
    onDismiss: () -> Unit
) {
    var wrapLines by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "터미널 24행 전체 텍스트 뷰",
                fontSize = 13.sp,
                color = TextSecondary
            )
            FilterChip(
                selected = wrapLines,
                onClick = { wrapLines = !wrapLines },
                label = { Text(if (wrapLines) "자동 줄바꿈 켜짐" else "80열 가로 스크롤", fontSize = 12.sp) }
            )
        }

        Surface(
            color = SurfaceDark,
            border = BorderStroke(1.dp, BorderSubtle),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val fullText = lines.joinToString("\n")
            val verticalScroll = rememberScrollState()
            val horizontalScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    .then(if (!wrapLines) Modifier.horizontalScroll(horizontalScroll) else Modifier)
                    .padding(12.dp)
            ) {
                Text(
                    text = fullText.ifBlank { "(빈 화면)" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = TextPrimary,
                    softWrap = wrapLines
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (hasMore) {
                Button(
                    onClick = { onSendChar(' ') },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentAmber,
                        contentColor = TerminalBg
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text("다음 (--More--)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text("닫기", fontSize = 13.sp)
            }
        }
    }
}
