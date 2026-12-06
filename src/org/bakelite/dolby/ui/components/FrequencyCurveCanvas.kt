/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bakelite.dolby.R
import org.bakelite.dolby.domain.models.BandGain
import org.bakelite.dolby.ui.theme.DolbyCorners
import org.bakelite.dolby.ui.theme.DolbyType
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive cubic-spline frequency response curve for the Graphic Equalizer.
 * Supports dragging points directly on the curve (with live dB badge & haptic feedback)
 * while remaining paired with accessible band controls below for WCAG 2.5.7 compliance.
 */
@Composable
fun InteractiveFrequencyCurve(
    bandGains: List<BandGain>,
    enabled: Boolean,
    onBandGainChange: (index: Int, newGain: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var activeBandIndex by remember { mutableIntStateOf(-1) }
    var lastHapticDb by remember { mutableIntStateOf(Int.MIN_VALUE) }

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val accentColor = if (enabled) primary else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DolbyCorners.GroupOuter),
        color = surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (activeBandIndex in bandGains.indices) {
                        val b = bandGains[activeBandIndex]
                        "${b.formattedFrequencyFull()} · ${formatGainDb(b.gain)}"
                    } else {
                        stringResource(R.string.eq_curve_hint)
                    },
                    style = if (activeBandIndex in bandGains.indices) {
                        DolbyType.LabelMediumTabular
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                    color = if (activeBandIndex in bandGains.indices) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Y-axis dB scale
                Column(
                    modifier = Modifier
                        .width(34.dp)
                        .height(176.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text("+15", style = DolbyType.LabelSmallTabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("0", style = DolbyType.LabelSmallTabular, color = MaterialTheme.colorScheme.onSurface)
                    Text("−15", style = DolbyType.LabelSmallTabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(196.dp)
                        .padding(start = 8.dp),
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bandGains.size, enabled) {
                                if (!enabled || bandGains.isEmpty()) return@pointerInput
                                val padX = 12.dp.toPx()
                                val padY = 12.dp.toPx()

                                fun updateAt(offset: Offset) {
                                    val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                                    val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                                    val normalizedX = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                                    val idx = (normalizedX * (bandGains.size - 1))
                                        .roundToInt()
                                        .coerceIn(0, bandGains.lastIndex)
                                    val normalizedY = ((offset.y - padY) / usableH).coerceIn(0f, 1f)
                                    val gain = ((0.5f - normalizedY) * 300f)
                                        .roundToInt()
                                        .coerceIn(-150, 150)

                                    activeBandIndex = idx
                                    val wholeDb = gain / 10
                                    if (wholeDb != lastHapticDb && abs(wholeDb - lastHapticDb) >= 1) {
                                        lastHapticDb = wholeDb
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onBandGainChange(idx, gain)
                                }

                                detectTapGestures(
                                    onTap = { pos ->
                                        updateAt(pos)
                                        activeBandIndex = -1
                                    },
                                )
                            }
                            .pointerInput(bandGains.size, enabled) {
                                if (!enabled || bandGains.isEmpty()) return@pointerInput
                                val padX = 12.dp.toPx()
                                val padY = 12.dp.toPx()

                                fun updateAt(offset: Offset) {
                                    val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                                    val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                                    val normalizedX = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                                    val idx = (normalizedX * (bandGains.size - 1))
                                        .roundToInt()
                                        .coerceIn(0, bandGains.lastIndex)
                                    val normalizedY = ((offset.y - padY) / usableH).coerceIn(0f, 1f)
                                    val gain = ((0.5f - normalizedY) * 300f)
                                        .roundToInt()
                                        .coerceIn(-150, 150)

                                    activeBandIndex = idx
                                    val wholeDb = gain / 10
                                    if (wholeDb != lastHapticDb) {
                                        lastHapticDb = wholeDb
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onBandGainChange(idx, gain)
                                }

                                detectDragGestures(
                                    onDragStart = { start -> updateAt(start) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        updateAt(change.position)
                                    },
                                    onDragEnd = {
                                        activeBandIndex = -1
                                        lastHapticDb = Int.MIN_VALUE
                                    },
                                    onDragCancel = {
                                        activeBandIndex = -1
                                        lastHapticDb = Int.MIN_VALUE
                                    },
                                )
                            },
                    ) {
                        if (bandGains.isEmpty()) return@Canvas

                        val padX = 12.dp.toPx()
                        val padY = 12.dp.toPx()
                        val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                        val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                        val zeroY = padY + usableH / 2f

                        // Horizontal reference grid (+15, +7.5, 0, -7.5, -15)
                        val dashed = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                            val y = padY + usableH * frac
                            val isZero = frac == 0.5f
                            drawLine(
                                color = if (isZero) {
                                    outlineVariant.copy(alpha = 0.85f)
                                } else {
                                    outlineVariant.copy(alpha = 0.35f)
                                },
                                start = Offset(padX, y),
                                end = Offset(size.width - padX, y),
                                strokeWidth = if (isZero) 1.5.dp.toPx() else 1.dp.toPx(),
                                pathEffect = if (isZero) null else dashed,
                            )
                        }

                        val points = bandGains.mapIndexed { idx, bg ->
                            val x = if (bandGains.size == 1) {
                                padX + usableW / 2f
                            } else {
                                padX + usableW * (idx.toFloat() / (bandGains.size - 1))
                            }
                            val y = padY + usableH * (0.5f - (bg.gain / 300f))
                            Offset(x, y)
                        }

                        val strokePath = Path().apply {
                            moveTo(points.first().x, points.first().y)
                            for (i in 0 until points.lastIndex) {
                                val p0 = points[i]
                                val p1 = points[i + 1]
                                val midX = (p0.x + p1.x) / 2f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                        }

                        val fillPath = Path().apply {
                            addPath(strokePath)
                            lineTo(points.last().x, zeroY)
                            lineTo(points.first().x, zeroY)
                            close()
                        }

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.24f),
                                    accentColor.copy(alpha = 0.04f),
                                ),
                                startY = padY,
                                endY = size.height - padY,
                            ),
                        )

                        drawPath(
                            path = strokePath,
                            color = accentColor,
                            style = Stroke(
                                width = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )

                        // Draw control nodes
                        val showAllNodes = points.size <= 15
                        points.forEachIndexed { idx, pt ->
                            val isActive = idx == activeBandIndex
                            if (showAllNodes || isActive || idx % 2 == 0) {
                                val radius = if (isActive) 7.dp.toPx() else 4.dp.toPx()
                                if (isActive) {
                                    drawCircle(
                                        color = accentColor.copy(alpha = 0.22f),
                                        radius = 14.dp.toPx(),
                                        center = pt,
                                    )
                                }
                                drawCircle(color = accentColor, radius = radius, center = pt)
                                drawCircle(color = onPrimary, radius = radius * 0.45f, center = pt)
                            }
                        }
                    }
                }
            }

            // Compact X-axis frequency endpoints
            if (bandGains.size >= 3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = bandGains.first().formattedFrequencyFull(),
                        style = DolbyType.LabelSmallTabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = bandGains[bandGains.size / 2].formattedFrequencyFull(),
                        style = DolbyType.LabelSmallTabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = bandGains.last().formattedFrequencyFull(),
                        style = DolbyType.LabelSmallTabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Compact sparkline preview of the current EQ curve for the Atmos home screen row.
 */
@Composable
fun MiniFrequencySparkline(
    bandGains: List<BandGain>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val lineColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    val zeroColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)

    Canvas(modifier = modifier.size(width = 64.dp, height = 28.dp)) {
        val midY = size.height / 2f
        drawLine(
            color = zeroColor,
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.dp.toPx(),
        )
        if (bandGains.size < 2) return@Canvas

        val padY = 4.dp.toPx()
        val usableH = (size.height - padY * 2).coerceAtLeast(1f)
        val pts = bandGains.mapIndexed { idx, bg ->
            val x = size.width * (idx.toFloat() / (bandGains.size - 1))
            val y = padY + usableH * (0.5f - (bg.gain / 300f))
            Offset(x, y)
        }
        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 0 until pts.lastIndex) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
