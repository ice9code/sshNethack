package com.sshnethack.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sshnethack.ssh.ConnectionState
import com.sshnethack.ssh.HostKeyPrompt
import com.sshnethack.ssh.MovementMode
import com.sshnethack.ssh.SshConfig
import com.sshnethack.ssh.UserPreferences
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectScreen(
    profiles: List<SshConfig>,
    selectedProfileId: String,
    connectionState: ConnectionState,
    hostKeyPrompt: HostKeyPrompt?,
    preferences: UserPreferences,
    onSelectProfile: (String) -> Unit,
    onConnect: (SshConfig) -> Unit,
    onCancelConnect: () -> Unit,
    onSaveProfile: (SshConfig) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onRespondHostKey: (Boolean) -> Unit,
    onUpdatePreferences: ((UserPreferences) -> UserPreferences) -> Unit
) {
    var editingProfile by remember { mutableStateOf<SshConfig?>(null) }
    val selectedProfile = profiles.find { it.id == selectedProfileId } ?: SshConfig.NAO_DEFAULT
    val isConnecting = connectionState is ConnectionState.Connecting

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = TerminalBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // App Title Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "@",
                        color = AccentAmber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Column {
                    Text(
                        text = "sshNethack",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "SSH NetHack Client for Android (nethack@alt.org)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Hero Quick-Connect Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedProfile.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "ssh ${selectedProfile.displayTarget}  •  ${selectedProfile.cols}×${selectedProfile.rows} (${selectedProfile.termType})",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = AccentGreen
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            tint = AccentGreen
                        )
                    }

                    Text(
                        text = "NAO 공식 서버는 별도 SSH 비밀번호 없이 접속 후 dgamelaunch 메뉴에서 계정 로그인/회원가입을 진행합니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    if (connectionState is ConnectionState.Error) {
                        Surface(
                            color = AccentRed.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = connectionState.message,
                                color = ColorSafeRed,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (isConnecting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = AccentGreen
                            )
                            Text(
                                text = "${(connectionState as ConnectionState.Connecting).target} 접속 중...",
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = onCancelConnect) {
                                Text("취소")
                            }
                        }
                    } else {
                        Button(
                            onClick = { onConnect(selectedProfile) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentGreen,
                                contentColor = TerminalBg
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${selectedProfile.displayTarget} 접속하기",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }

            // Server Profiles Section
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "서버 프로필",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        TextButton(
                            onClick = {
                                editingProfile = SshConfig(
                                    id = UUID.randomUUID().toString(),
                                    name = "Custom NetHack Server",
                                    host = "alt.org",
                                    port = 22,
                                    username = "nethack"
                                )
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("서버 추가")
                        }
                    }

                    profiles.forEach { profile ->
                        val isSelected = profile.id == selectedProfile.id
                        Surface(
                            onClick = { onSelectProfile(profile.id) },
                            color = if (isSelected) SurfaceElevated else TerminalBg.copy(alpha = 0.5f),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) AccentBlue else BorderSubtle
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "${profile.displayTarget} (${profile.cols}×${profile.rows})",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                                if (profile.id != SshConfig.NAO_DEFAULT.id) {
                                    IconButton(onClick = { editingProfile = profile }) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "편집",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "삭제",
                                            tint = AccentRed.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Mobile UX Preferences Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "모바일 조작 및 화면 설정",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )

                    Text(
                        text = "방향키 전송 방식 (서버 OPTIONS=number_pad 설정에 맞춤)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = preferences.movementMode == MovementMode.VI_KEYS,
                            onClick = {
                                onUpdatePreferences { it.copy(movementMode = MovementMode.VI_KEYS) }
                            },
                            label = { Text("vi 키 (h j k l y u b n)") }
                        )
                        FilterChip(
                            selected = preferences.movementMode == MovementMode.NUMPAD,
                            onClick = {
                                onUpdatePreferences { it.copy(movementMode = MovementMode.NUMPAD) }
                            },
                            label = { Text("숫자패드 (1-9)") }
                        )
                    }

                    HorizontalDivider(color = BorderSubtle)

                    PreferenceSwitchRow(
                        title = "줌인 시 '@' 커서 자동 추적",
                        subtitle = "화면을 확대했을 때 플레이어 위치가 화면 중앙에 오도록 자동 이동",
                        checked = preferences.autoFollowCursor,
                        onCheckedChange = { checked ->
                            onUpdatePreferences { it.copy(autoFollowCursor = checked) }
                        }
                    )

                    PreferenceSwitchRow(
                        title = "인벤토리/메뉴 감지 시 풀스크린 자동 열기",
                        subtitle = "NetHack 메뉴(i, ,, d 등)가 뜨면 좁은 화면용 풀스크린 뷰를 즉시 표시",
                        checked = preferences.autoPopupMenus,
                        onCheckedChange = { checked ->
                            onUpdatePreferences { it.copy(autoPopupMenus = checked) }
                        }
                    )

                    PreferenceSwitchRow(
                        title = "터미널 터치 이동 (Tap-to-Move)",
                        subtitle = "'@' 주변 원하는 방향을 터치해 8방향 이동 ('@' 터치 시 1턴 대기)",
                        checked = preferences.tapToMove,
                        onCheckedChange = { checked ->
                            onUpdatePreferences { it.copy(tapToMove = checked) }
                        }
                    )
                }
            }
        }
    }

    if (editingProfile != null) {
        ProfileEditorDialog(
            initial = editingProfile!!,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                onSaveProfile(updated)
                editingProfile = null
            }
        )
    }

    if (hostKeyPrompt != null) {
        HostKeyDialog(
            prompt = hostKeyPrompt,
            onAccept = { onRespondHostKey(true) },
            onReject = { onRespondHostKey(false) }
        )
    }
}

private val ColorSafeRed = androidx.compose.ui.graphics.Color(0xFFFF8E88)

@Composable
private fun PreferenceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun HostKeyDialog(
    prompt: HostKeyPrompt,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onReject,
        icon = {
            Icon(
                Icons.Default.Security,
                contentDescription = null,
                tint = if (prompt.isMismatch) AccentRed else AccentAmber
            )
        },
        title = {
            Text(
                text = if (prompt.isMismatch) "경고: SSH 호스트 키 변경됨!" else "SSH 서버 호스트 키 확인",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (prompt.isMismatch) {
                        "이전에 저장된 서버 지문과 다릅니다! 중간자 공격(MITM)이거나 서버 키가 교체되었을 수 있습니다."
                    } else {
                        "처음 접속하는 SSH 서버입니다. 아래 SHA-256 공개키 지문을 신뢰하고 저장할까요?"
                    },
                    fontSize = 13.sp
                )
                Surface(
                    color = TerminalBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Host: ${prompt.hostPortKey}", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Text("Type: ${prompt.keyType}", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = prompt.sha256Fingerprint,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = AccentAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (prompt.isMismatch) AccentRed else AccentGreen,
                    contentColor = TerminalBg
                )
            ) {
                Text("신뢰 및 접속")
            }
        },
        dismissButton = {
            TextButton(onClick = onReject) {
                Text("거부")
            }
        }
    )
}

@Composable
private fun ProfileEditorDialog(
    initial: SshConfig,
    onDismiss: () -> Unit,
    onSave: (SshConfig) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var host by remember { mutableStateOf(initial.host) }
    var portText by remember { mutableStateOf(initial.port.toString()) }
    var username by remember { mutableStateOf(initial.username) }
    var password by remember { mutableStateOf(initial.password) }
    var privateKey by remember { mutableStateOf(initial.privateKeyPem) }
    var colsText by remember { mutableStateOf(initial.cols.toString()) }
    var rowsText by remember { mutableStateOf(initial.rows.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SSH 서버 프로필 설정") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("프로필 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("호스트") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit) },
                        label = { Text("포트") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.width(88.dp)
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("SSH 사용자 (예: nethack)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("SSH 비밀번호 / 키 암호 (선택)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = colsText,
                        onValueChange = { colsText = it.filter(Char::isDigit) },
                        label = { Text("열 (Cols ≥ 80)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rowsText,
                        onValueChange = { rowsText = it.filter(Char::isDigit) },
                        label = { Text("행 (Rows ≥ 24)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = privateKey,
                    onValueChange = { privateKey = it },
                    label = { Text("PEM 개인키 (선택)") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanHost = host.trim().ifEmpty { "alt.org" }
                    val cleanUser = username.trim().ifEmpty { "nethack" }
                    onSave(
                        initial.copy(
                            name = name.trim().ifEmpty { "$cleanUser@$cleanHost" },
                            host = cleanHost,
                            port = (portText.toIntOrNull() ?: 22).coerceIn(1, 65535),
                            username = cleanUser,
                            password = password,
                            privateKeyPem = privateKey.trim(),
                            cols = (colsText.toIntOrNull() ?: 80).coerceIn(80, 200),
                            rows = (rowsText.toIntOrNull() ?: 24).coerceIn(24, 80)
                        )
                    )
                }
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    )
}
