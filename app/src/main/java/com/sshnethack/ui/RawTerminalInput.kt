package com.sshnethack.ui

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sshnethack.nethack.Direction8

/**
 * Custom Android View using `BaseInputConnection(this, false)` in non-composing visible-password mode
 * so single-letter NetHack commands dispatch immediately without Korean/predictive IME composition lag.
 */
@Composable
fun RawKeyboardCaptureView(
    keyboardRequestToken: Int,
    hideKeyboardToken: Int,
    onChar: (Char) -> Unit,
    onCtrlChar: (Char) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onEscape: () -> Unit,
    onTab: () -> Unit,
    onArrow: (Direction8) -> Unit
) {
    AndroidView(
        modifier = Modifier.size(1.dp),
        factory = { ctx ->
            DirectTerminalInputView(ctx).apply {
                isFocusable = true
                isFocusableInTouchMode = true
            }
        },
        update = { view ->
            view.onChar = onChar
            view.onCtrlChar = onCtrlChar
            view.onBackspace = onBackspace
            view.onEnter = onEnter
            view.onEscape = onEscape
            view.onTab = onTab
            view.onArrow = onArrow

            if (keyboardRequestToken > view.lastShowToken) {
                view.lastShowToken = keyboardRequestToken
                view.post {
                    view.requestFocus()
                    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            if (hideKeyboardToken > view.lastHideToken) {
                view.lastHideToken = hideKeyboardToken
                view.post {
                    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(view.windowToken, 0)
                    view.clearFocus()
                }
            }
        }
    )
}

private class DirectTerminalInputView(context: Context) : View(context) {
    var lastShowToken: Int = 0
    var lastHideToken: Int = 0
    var onChar: (Char) -> Unit = {}
    var onCtrlChar: (Char) -> Unit = {}
    var onBackspace: () -> Unit = {}
    var onEnter: () -> Unit = {}
    var onEscape: () -> Unit = {}
    var onTab: () -> Unit = {}
    var onArrow: (Direction8) -> Unit = {}

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_ACTION_NONE

        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (!text.isNullOrEmpty()) {
                    for (ch in text) {
                        when (ch) {
                            '\n', '\r' -> onEnter()
                            else -> onChar(ch)
                        }
                    }
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (beforeLength > 0) {
                    repeat(beforeLength) { onBackspace() }
                    return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (handleKeyDown(event)) return true
                }
                return super.sendKeyEvent(event)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (handleKeyDown(event)) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun handleKeyDown(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (event.isCtrlPressed && code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) {
            val ch = ('a'.code + (code - KeyEvent.KEYCODE_A)).toChar()
            onCtrlChar(ch)
            return true
        }
        return when (code) {
            KeyEvent.KEYCODE_DEL -> {
                onBackspace()
                true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                onEnter()
                true
            }
            KeyEvent.KEYCODE_ESCAPE -> {
                onEscape()
                true
            }
            KeyEvent.KEYCODE_TAB -> {
                onTab()
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                onArrow(Direction8.N)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                onArrow(Direction8.S)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                onArrow(Direction8.W)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                onArrow(Direction8.E)
                true
            }
            else -> {
                val unicode = event.unicodeChar
                if (unicode != 0 && !Character.isISOControl(unicode)) {
                    onChar(unicode.toChar())
                    true
                } else {
                    false
                }
            }
        }
    }
}

/**
 * Multi-character text input bar for NAO login/password, `#` extended commands, engraving (`Elbereth`), or naming.
 */
@Composable
fun LineInputBar(
    onSendLine: (String, appendEnter: Boolean) -> Unit,
    onClose: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Surface(
        color = SurfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = {
                    Text("명령어/로그인 입력 (예: #pray, Elbereth)", fontSize = 12.sp)
                },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = TextPrimary
                ),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        onSendLine(text, true)
                        text = ""
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )

            Button(
                onClick = {
                    onSendLine(text, true)
                    text = ""
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentGreen,
                    contentColor = TerminalBg
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(44.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "전송", modifier = Modifier.size(16.dp))
            }

            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, contentDescription = "닫기", tint = TextSecondary)
            }
        }
    }
}
