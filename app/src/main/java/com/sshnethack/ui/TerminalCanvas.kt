package com.sshnethack.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sshnethack.nethack.Direction8
import com.sshnethack.terminal.TerminalColor
import com.sshnethack.terminal.TerminalSnapshot
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Crisp fixed-cell monospace terminal renderer with:
 * - Exact per-cell fixed-width column alignment (zero horizontal jitter/wobble across color changes)
 * - Native vector rendering for box-drawing dungeon walls (`─│┌┐└┘├┤┬┴┼`)
 * - Optional cropping of Row 0 (message) and Bottom 2 Rows (status) during gameplay so only the
 *   21-row dungeon map fills the screen, with 1-tap toggle to show all 24 rows
 * - Smooth two-finger pinch-to-zoom (1.0x .. 4.0x) around pinch centroid
 * - Single-tap to step 1 tile (0ms latency) and Double-tap in the same direction to Run (`HJKL`/`g+dir`)
 */
@Composable
fun TerminalCanvas(
    snapshot: TerminalSnapshot,
    playerRow: Int?,
    playerCol: Int?,
    zoomScale: Float,
    autoFollowCursor: Boolean,
    tapToMove: Boolean,
    hasMorePrompt: Boolean,
    isInGame: Boolean,
    cropHudRows: Boolean,
    onZoomChange: (Float) -> Unit,
    onMoveDirection: (Direction8) -> Unit,
    onRunDirection: (Direction8) -> Unit,
    onAdvanceMore: () -> Unit,
    onTapInLobby: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val tapSlopPx = with(density) { 14.dp.toPx() }

    val normalTypeface = remember { Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL) }
    val boldTypeface = remember { Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = normalTypeface
            textAlign = Paint.Align.CENTER
            isLinearText = true
        }
    }

    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var tapFeedbackPos by remember { mutableStateOf<Offset?>(null) }
    var tapFeedbackIsRun by remember { mutableStateOf(false) }

    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapDir by remember { mutableStateOf<Direction8?>(null) }

    LaunchedEffect(tapFeedbackPos) {
        if (tapFeedbackPos != null) {
            delay(180L)
            tapFeedbackPos = null
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(TerminalBg)
            .clipToBounds()
    ) {
        val viewWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewHeight = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val cols = snapshot.cols.coerceAtLeast(1)
        val totalRows = snapshot.rows.coerceAtLeast(1)
        val visibleStartRow = if (cropHudRows && totalRows >= 24) 1 else 0
        val visibleEndRow = if (cropHudRows && totalRows >= 24) (totalRows - 2) else totalRows
        val visibleRows = (visibleEndRow - visibleStartRow).coerceAtLeast(1)

        // Authentic monospace cell aspect ratio (width / height ≈ 0.60)
        val fitCellWByWidth = viewWidth / cols
        val fitCellHByWidth = fitCellWByWidth / 0.60f
        val (baseCellW, baseCellH) = if (fitCellHByWidth * visibleRows <= viewHeight) {
            fitCellWByWidth to fitCellHByWidth
        } else {
            val h = viewHeight / visibleRows
            (h * 0.60f) to h
        }

        // Stable player coordinates (never jumps to Row 0 when messages/--More-- print!)
        val stablePlayerRow = playerRow ?: snapshot.cursorRow
        val stablePlayerCol = playerCol ?: snapshot.cursorCol

        // Keep live references via rememberUpdatedState so pointerInput(Unit) NEVER cancels mid-pinch!
        val latestZoom by rememberUpdatedState(zoomScale)
        val latestBaseCellW by rememberUpdatedState(baseCellW)
        val latestBaseCellH by rememberUpdatedState(baseCellH)
        val latestCols by rememberUpdatedState(cols)
        val latestVisibleStartRow by rememberUpdatedState(visibleStartRow)
        val latestVisibleRows by rememberUpdatedState(visibleRows)
        val latestViewW by rememberUpdatedState(viewWidth)
        val latestViewH by rememberUpdatedState(viewHeight)
        val latestPlayerCol by rememberUpdatedState(stablePlayerCol)
        val latestPlayerRow by rememberUpdatedState(stablePlayerRow)
        val latestTapToMove by rememberUpdatedState(tapToMove)
        val latestHasMore by rememberUpdatedState(hasMorePrompt)
        val latestIsInGame by rememberUpdatedState(isInGame)
        val latestCropHudRows by rememberUpdatedState(cropHudRows)
        val latestAutoFollow by rememberUpdatedState(autoFollowCursor)
        val latestOnZoomChange by rememberUpdatedState(onZoomChange)
        val latestOnMoveDirection by rememberUpdatedState(onMoveDirection)
        val latestOnRunDirection by rememberUpdatedState(onRunDirection)
        val latestOnAdvanceMore by rememberUpdatedState(onAdvanceMore)
        val latestOnTapInLobby by rememberUpdatedState(onTapInLobby)

        // Allow centering ANY tile (including edge rooms) at screen center when zoomed in & in-game
        fun clampPanXFor(x: Float, scale: Float, bCellW: Float, cCount: Int, vW: Float, allowCenterEdge: Boolean): Float {
            val totalW = bCellW * scale * cCount
            if (totalW <= vW && !allowCenterEdge) {
                return (vW - totalW) / 2f
            }
            return if (allowCenterEdge) {
                x.coerceIn(vW / 2f - totalW, vW / 2f)
            } else {
                x.coerceIn(vW - totalW, 0f)
            }
        }

        fun clampPanYFor(y: Float, scale: Float, bCellH: Float, rCount: Int, vH: Float, allowCenterEdge: Boolean): Float {
            val totalH = bCellH * scale * rCount
            if (totalH <= vH && !allowCenterEdge) {
                return (vH - totalH) / 2f
            }
            return if (allowCenterEdge) {
                y.coerceIn(vH / 2f - totalH, vH / 2f)
            } else {
                y.coerceIn(vH - totalH, 0f)
            }
        }

        val scaledCellW = baseCellW * zoomScale
        val scaledCellH = baseCellH * zoomScale
        val allowCenterEdge = isInGame && cropHudRows && zoomScale > 1.02f

        // Center strictly on stable player '@' (triggers ONLY when player actually moves or zoom/mode changes;
        // completely unaffected by message/--More-- printing on Row 0!)
        LaunchedEffect(
            stablePlayerRow,
            stablePlayerCol,
            visibleStartRow,
            visibleRows,
            zoomScale,
            autoFollowCursor,
            isInGame,
            cropHudRows,
            viewWidth,
            viewHeight
        ) {
            if (!isInGame || !cropHudRows || zoomScale <= 1.02f) {
                panX = clampPanXFor(0f, zoomScale, baseCellW, cols, viewWidth, allowCenterEdge = false)
                panY = clampPanYFor(0f, zoomScale, baseCellH, visibleRows, viewHeight, allowCenterEdge = false)
            } else if (autoFollowCursor) {
                val displayPlayerRow = (stablePlayerRow - visibleStartRow).coerceIn(0, visibleRows - 1)
                val targetCenterX = (stablePlayerCol + 0.5f) * scaledCellW
                val targetCenterY = (displayPlayerRow + 0.5f) * scaledCellH
                panX = viewWidth / 2f - targetCenterX
                panY = viewHeight / 2f - targetCenterY
            } else {
                panX = clampPanXFor(panX, zoomScale, baseCellW, cols, viewWidth, allowCenterEdge = true)
                panY = clampPanYFor(panY, zoomScale, baseCellH, visibleRows, viewHeight, allowCenterEdge = true)
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var lastSinglePos = startPos
                        var multiTouchSeen = false
                        var maxDisplacement = 0f

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }

                            if (pressed.size >= 2) {
                                multiTouchSeen = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)

                                val oldScale = latestZoom
                                val newScale = (oldScale * zoomChange).coerceIn(1.0f, 4.0f)

                                if (newScale != oldScale) {
                                    val edgeCenter = latestIsInGame && latestCropHudRows && newScale > 1.02f
                                    if (latestAutoFollow && edgeCenter) {
                                        val nextCellW = latestBaseCellW * newScale
                                        val nextCellH = latestBaseCellH * newScale
                                        val dispRow = (latestPlayerRow - latestVisibleStartRow).coerceIn(0, latestVisibleRows - 1)
                                        panX = latestViewW / 2f - (latestPlayerCol + 0.5f) * nextCellW
                                        panY = latestViewH / 2f - (dispRow + 0.5f) * nextCellH
                                    } else {
                                        val scaleRatio = newScale / oldScale
                                        val curX = clampPanXFor(panX, oldScale, latestBaseCellW, latestCols, latestViewW, edgeCenter)
                                        val curY = clampPanYFor(panY, oldScale, latestBaseCellH, latestVisibleRows, latestViewH, edgeCenter)
                                        val nextX = centroid.x - (centroid.x - curX) * scaleRatio + panChange.x
                                        val nextY = centroid.y - (centroid.y - curY) * scaleRatio + panChange.y
                                        panX = clampPanXFor(nextX, newScale, latestBaseCellW, latestCols, latestViewW, edgeCenter)
                                        panY = clampPanYFor(nextY, newScale, latestBaseCellH, latestVisibleRows, latestViewH, edgeCenter)
                                    }
                                    latestOnZoomChange(newScale)
                                } else if (panChange != Offset.Zero) {
                                    val edgeCenter = latestIsInGame && latestCropHudRows && oldScale > 1.02f
                                    panX = clampPanXFor(panX + panChange.x, oldScale, latestBaseCellW, latestCols, latestViewW, edgeCenter)
                                    panY = clampPanYFor(panY + panChange.y, oldScale, latestBaseCellH, latestVisibleRows, latestViewH, edgeCenter)
                                }

                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pressed.size == 1 && !multiTouchSeen) {
                                val current = pressed[0].position
                                val dist = hypot(current.x - startPos.x, current.y - startPos.y)
                                if (dist > maxDisplacement) maxDisplacement = dist

                                if (latestZoom > 1.02f && maxDisplacement > tapSlopPx) {
                                    val delta = current - lastSinglePos
                                    val edgeCenter = latestIsInGame && latestCropHudRows
                                    panX = clampPanXFor(panX + delta.x, latestZoom, latestBaseCellW, latestCols, latestViewW, edgeCenter)
                                    panY = clampPanYFor(panY + delta.y, latestZoom, latestBaseCellH, latestVisibleRows, latestViewH, edgeCenter)
                                    if (pressed[0].positionChanged()) pressed[0].consume()
                                }
                                lastSinglePos = current
                            }
                        } while (event.changes.any { it.pressed })

                        // Handle clean single-finger tap / double-tap
                        if (!multiTouchSeen && maxDisplacement <= tapSlopPx) {
                            if (!latestIsInGame) {
                                latestOnTapInLobby()
                            } else if (latestHasMore) {
                                tapFeedbackIsRun = false
                                tapFeedbackPos = startPos
                                latestOnAdvanceMore()
                            } else if (latestTapToMove) {
                                val curScale = latestZoom
                                val cW = latestBaseCellW * curScale
                                val cH = latestBaseCellH * curScale
                                val edgeCenter = latestCropHudRows && curScale > 1.02f
                                val curOriginX = clampPanXFor(panX, curScale, latestBaseCellW, latestCols, latestViewW, edgeCenter)
                                val curOriginY = clampPanYFor(panY, curScale, latestBaseCellH, latestVisibleRows, latestViewH, edgeCenter)
                                val displayPlayerRow = latestPlayerRow - latestVisibleStartRow
                                val playerCenterX = curOriginX + (latestPlayerCol + 0.5f) * cW
                                val playerCenterY = curOriginY + (displayPlayerRow + 0.5f) * cH
                                val dx = startPos.x - playerCenterX
                                val dy = startPos.y - playerCenterY
                                val distFromPlayer = hypot(dx, dy)
                                val waitRadius = max(cW, cH) * 0.70f

                                val dir = if (distFromPlayer <= waitRadius) {
                                    Direction8.WAIT
                                } else {
                                    vectorToDirection8(dx, dy)
                                }

                                val now = System.currentTimeMillis()
                                val isDoubleTapRun = dir != Direction8.WAIT &&
                                    dir == lastTapDir &&
                                    (now - lastTapTimeMs) <= DOUBLE_TAP_WINDOW_MS

                                if (isDoubleTapRun) {
                                    lastTapTimeMs = 0L
                                    lastTapDir = null
                                    tapFeedbackIsRun = true
                                    tapFeedbackPos = startPos
                                    latestOnRunDirection(dir)
                                } else {
                                    lastTapTimeMs = now
                                    lastTapDir = dir
                                    tapFeedbackIsRun = false
                                    tapFeedbackPos = startPos
                                    latestOnMoveDirection(dir)
                                }
                            }
                        }
                    }
                }
        ) {
            val originX = clampPanXFor(panX, zoomScale, baseCellW, cols, viewWidth, allowCenterEdge)
            val originY = clampPanYFor(panY, zoomScale, baseCellH, visibleRows, viewHeight, allowCenterEdge)

            textPaint.typeface = normalTypeface
            textPaint.textSize = scaledCellH * 0.84f
            val measuredW = textPaint.measureText("W").coerceAtLeast(1f)
            if (measuredW > scaledCellW * 0.96f) {
                textPaint.textSize *= ((scaledCellW * 0.96f) / measuredW)
            }
            val fm = textPaint.fontMetrics
            val baselineOffset = (scaledCellH - (fm.descent - fm.ascent)) / 2f - fm.ascent
            val lineStroke = (scaledCellW * 0.14f).coerceIn(1.2f, 3.5f)

            // 1. Draw non-default background spans for visible rows
            for (r in visibleStartRow until visibleEndRow) {
                val drawIdx = r - visibleStartRow
                val rowTop = originY + drawIdx * scaledCellH
                if (rowTop + scaledCellH < 0f || rowTop > size.height) continue
                val rowCells = snapshot.cells[r]
                var c = 0
                while (c < cols) {
                    val bgArgb = rowCells[c].resolvedBgArgb()
                    if (bgArgb == TerminalColor.DEFAULT_BG_ARGB) {
                        c++
                        continue
                    }
                    var runEnd = c + 1
                    while (runEnd < cols && rowCells[runEnd].resolvedBgArgb() == bgArgb) {
                        runEnd++
                    }
                    val left = originX + c * scaledCellW
                    val width = (runEnd - c) * scaledCellW
                    drawRect(
                        color = Color(bgArgb),
                        topLeft = Offset(left, rowTop),
                        size = Size(width + 0.5f, scaledCellH + 0.5f)
                    )
                    c = runEnd
                }
            }

            // 2. Draw every visible glyph strictly centered in its fixed grid cell
            var lastBold = false
            var lastUnderline = false
            textPaint.typeface = normalTypeface
            textPaint.isUnderlineText = false

            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas

                for (r in visibleStartRow until visibleEndRow) {
                    val drawIdx = r - visibleStartRow
                    val rowTop = originY + drawIdx * scaledCellH
                    if (rowTop + scaledCellH < 0f || rowTop > size.height) continue
                    val baselineY = rowTop + baselineOffset
                    val rowCells = snapshot.cells[r]

                    for (c in 0 until cols) {
                        val cell = rowCells[c]
                        val cp = cell.codePoint
                        if (cp <= 0x20 && !cell.isUnderline) continue

                        val cellLeft = originX + c * scaledCellW
                        if (cellLeft + scaledCellW < 0f || cellLeft > size.width) continue

                        val fgArgb = cell.resolvedFgArgb()

                        if (drawBoxDrawingGlyphIfApplicable(cp, cellLeft, rowTop, scaledCellW, scaledCellH, Color(fgArgb), lineStroke)) {
                            continue
                        }

                        if (cell.isBold != lastBold) {
                            lastBold = cell.isBold
                            textPaint.typeface = if (lastBold) boldTypeface else normalTypeface
                        }
                        if (cell.isUnderline != lastUnderline) {
                            lastUnderline = cell.isUnderline
                            textPaint.isUnderlineText = lastUnderline
                        }
                        textPaint.color = fgArgb

                        val centerX = cellLeft + scaledCellW * 0.5f
                        native.drawText(cell.charString(), centerX, baselineY, textPaint)
                    }
                }
            }

            // 3. Draw Terminal Cursor (placed on '@' by NetHack during player turns)
            if (snapshot.cursorVisible &&
                snapshot.cursorRow in visibleStartRow until visibleEndRow &&
                snapshot.cursorCol in 0 until cols
            ) {
                val cx = originX + snapshot.cursorCol * scaledCellW
                val cy = originY + (snapshot.cursorRow - visibleStartRow) * scaledCellH
                drawRect(
                    color = AccentAmber.copy(alpha = 0.30f),
                    topLeft = Offset(cx, cy),
                    size = Size(scaledCellW, scaledCellH)
                )
            }

            // 4. Visual tap / double-tap-run feedback
            tapFeedbackPos?.let { pos ->
                val radius = max(scaledCellW, scaledCellH) * 0.85f
                if (tapFeedbackIsRun) {
                    drawCircle(
                        color = AccentAmber.copy(alpha = 0.32f),
                        radius = radius * 1.15f,
                        center = pos
                    )
                    drawCircle(
                        color = AccentAmber,
                        radius = radius * 1.35f,
                        center = pos,
                        style = Stroke(width = 3f)
                    )
                } else {
                    drawCircle(
                        color = AccentGreen.copy(alpha = 0.35f),
                        radius = radius,
                        center = pos
                    )
                }
            }
        }
    }
}

private const val DOUBLE_TAP_WINDOW_MS = 340L

private fun DrawScope.drawBoxDrawingGlyphIfApplicable(
    cp: Int,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    color: Color,
    stroke: Float
): Boolean {
    val cx = left + w * 0.5f
    val cy = top + h * 0.5f
    val right = left + w
    val bottom = top + h

    val (up, down, l, r) = when (cp) {
        '─'.code -> listOf(false, false, true, true)
        '│'.code -> listOf(true, true, false, false)
        '┌'.code -> listOf(false, true, false, true)
        '┐'.code -> listOf(false, true, true, false)
        '└'.code -> listOf(true, false, false, true)
        '┘'.code -> listOf(true, false, true, false)
        '├'.code -> listOf(true, true, false, true)
        '┤'.code -> listOf(true, true, true, false)
        '┬'.code -> listOf(false, true, true, true)
        '┴'.code -> listOf(true, false, true, true)
        '┼'.code -> listOf(true, true, true, true)
        else -> return false
    }

    if (up) drawLine(color, Offset(cx, top), Offset(cx, cy), strokeWidth = stroke)
    if (down) drawLine(color, Offset(cx, cy), Offset(cx, bottom), strokeWidth = stroke)
    if (l) drawLine(color, Offset(left, cy), Offset(cx, cy), strokeWidth = stroke)
    if (r) drawLine(color, Offset(cx, cy), Offset(right, cy), strokeWidth = stroke)
    return true
}

private fun vectorToDirection8(dx: Float, dy: Float): Direction8 {
    val deg = atan2(dy, dx) * (180f / PI.toFloat())
    return when {
        deg >= -22.5f && deg < 22.5f -> Direction8.E
        deg >= 22.5f && deg < 67.5f -> Direction8.SE
        deg >= 67.5f && deg < 112.5f -> Direction8.S
        deg >= 112.5f && deg < 157.5f -> Direction8.SW
        deg >= -67.5f && deg < -22.5f -> Direction8.NE
        deg >= -112.5f && deg < -67.5f -> Direction8.N
        deg >= -157.5f && deg < -112.5f -> Direction8.NW
        else -> Direction8.W
    }
}
