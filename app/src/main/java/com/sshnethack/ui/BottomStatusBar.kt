package com.sshnethack.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sshnethack.nethack.NetHackStatus

/**
 * Always-visible character status panel placed right below the dungeon canvas.
 * Keeps HP, Pw, AC, Dlvl, Gold, Xp, Turn, St/Dx/Co/In/Wi/Ch, Alignment, and danger alerts
 * readable at a glance even when the dungeon map is zoomed in.
 */
@Composable
fun BottomStatusBar(
    status: NetHackStatus,
    modifier: Modifier = Modifier
) {
    if (!status.hasVitals) return

    Surface(
        color = SurfaceDark,
        border = BorderStroke(0.5.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Row 1: HP bar + Pw + AC + Dlvl + Gold + Xp + Turn
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                if (status.hp != null && status.maxHp != null) {
                    val ratio = if (status.maxHp > 0) {
                        (status.hp.toFloat() / status.maxHp.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val hpColor = when {
                        ratio <= 0.30f -> AccentRed
                        ratio <= 0.65f -> AccentAmber
                        else -> AccentGreen
                    }
                    HpGaugePill(hp = status.hp, maxHp = status.maxHp, ratio = ratio, color = hpColor)
                }

                if (status.pw != null && status.maxPw != null) {
                    StatusBadge("Pw", "${status.pw}/${status.maxPw}", AccentBlue)
                }
                if (status.ac != null) {
                    StatusBadge("AC", "${status.ac}", TextPrimary)
                }
                if (status.dlvl != null) {
                    StatusBadge(null, status.dlvl, AccentPurple)
                }
                if (status.gold != null) {
                    StatusBadge("$", "${status.gold}", AccentAmber)
                }
                if (status.xpText != null) {
                    StatusBadge("Xp", status.xpText, AccentGreen)
                }
                if (status.turn != null) {
                    StatusBadge("T", "${status.turn}", TextSecondary)
                }
            }

            // Row 2: Attributes (St/Dx/Co/In/Wi/Ch) + Alignment + Danger Alerts
            val hasAttributes = status.st != null || status.alignment != null || status.alerts.isNotEmpty()
            if (hasAttributes) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    status.alerts.forEach { alert ->
                        Surface(
                            color = AccentRed.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, AccentRed),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = alert.uppercase(),
                                color = AccentRed,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }

                    val stats = buildList {
                        status.st?.let { add("St:$it") }
                        status.dx?.let { add("Dx:$it") }
                        status.co?.let { add("Co:$it") }
                        status.inStat?.let { add("In:$it") }
                        status.wi?.let { add("Wi:$it") }
                        status.ch?.let { add("Ch:$it") }
                    }
                    if (stats.isNotEmpty()) {
                        Text(
                            text = stats.joinToString(" "),
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (status.alignment != null) {
                        val alignColor = when (status.alignment) {
                            "Lawful" -> AccentBlue
                            "Chaotic" -> AccentRed
                            else -> TextSecondary
                        }
                        Text(
                            text = status.alignment,
                            color = alignColor,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HpGaugePill(
    hp: Int,
    maxHp: Int,
    ratio: Float,
    color: Color
) {
    Surface(
        color = SurfaceElevated,
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = "HP $hp/$maxHp",
                color = color,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(TerminalBg)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .fillMaxHeight()
                        .background(color)
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(
    label: String?,
    value: String,
    color: Color
) {
    Surface(
        color = SurfaceElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (label != null) {
                Text(
                    text = "$label ",
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
            Text(
                text = value,
                color = color,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}
