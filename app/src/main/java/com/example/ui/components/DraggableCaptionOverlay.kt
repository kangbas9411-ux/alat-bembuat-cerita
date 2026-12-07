package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionTextShape
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.JakartaSansFont
import com.example.ui.theme.JetBrainsMonoFont
import java.util.Locale
import kotlin.math.roundToInt

val STUDIO_CAPTION_COLOR_PALETTE: List<Pair<String, String>> = listOf(
    "#000000" to "Hitam",
    "#263238" to "Abu Gelap",
    "#FFF7E6" to "Gading",
    "#FFFFFF" to "Putih",
    "#FFD54F" to "Emas",
    "#FF8A65" to "Senja",
    "#FF5252" to "Merah",
    "#FF6B8B" to "Coral",
    "#BA68C8" to "Ungu",
    "#4FC3F7" to "Biru",
    "#81C784" to "Hijau",
)

fun computePinchedCaptionSizeSp(startSp: Int, scaleFactor: Float): Int =
    (startSp.coerceIn(8, 32) * scaleFactor.coerceIn(0.25f, 4f)).roundToInt().coerceIn(8, 32)

fun computeCornerDragCaptionSizeSp(startSp: Int, diagonalDeltaPx: Float, pixelsPerSp: Float): Int {
    val safeStep = pixelsPerSp.coerceAtLeast(4f)
    return (startSp.coerceIn(8, 32) + (diagonalDeltaPx / safeStep)).roundToInt().coerceIn(8, 32)
}

@Composable
fun DraggableCaptionOverlay(
    text: String,
    fontOption: CaptionFontOption,
    textShape: CaptionTextShape,
    sizeSp: Int,
    colorHex: String,
    boxStyle: CaptionBoxStyleOption,
    posX: Float,
    posY: Float,
    isEditingHighlight: Boolean,
    onDragPosition: (Float, Float) -> Unit,
    onDragEnd: (Float, Float) -> Unit,
    onSizePreview: (Int) -> Unit = {},
    onSizeCommit: (Int) -> Unit = {},
    showCornerHandle: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val fontFamily = when (fontOption) {
        CaptionFontOption.CINZEL -> CinzelDisplayFont
        CaptionFontOption.JAKARTA -> JakartaSansFont
        CaptionFontOption.MONO -> JetBrainsMonoFont
    }
    val parsedColor = remember(colorHex) {
        runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
            .getOrDefault(Color(0xFFFFF7E6))
    }
    val displayText = if (textShape == CaptionTextShape.UPPERCASE) {
        text.uppercase(Locale.getDefault())
    } else {
        text
    }
    val fontWeight = when (textShape) {
        CaptionTextShape.BOLD, CaptionTextShape.UPPERCASE -> FontWeight.ExtraBold
        else -> FontWeight.SemiBold
    }
    val fontStyle = if (textShape == CaptionTextShape.ITALIC) FontStyle.Italic else FontStyle.Normal
    val clampedSp = sizeSp.coerceIn(8, 32)
    val scaledSp = (clampedSp * 0.85f).coerceIn(7f, 28f).sp

    var textBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var isResizing by remember { mutableStateOf(false) }
    var isPinching by remember { mutableStateOf(false) }
    var isTappedSelected by remember { mutableStateOf(false) }

    val latestX by rememberUpdatedState(posX.coerceIn(0.02f, 0.98f))
    val latestY by rememberUpdatedState(posY.coerceIn(0.02f, 0.98f))
    val latestSizeSp by rememberUpdatedState(clampedSp)
    val latestBoxSize by rememberUpdatedState(textBoxSize)
    val latestOnDrag by rememberUpdatedState(onDragPosition)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnSizePreview by rememberUpdatedState(onSizePreview)
    val latestOnSizeCommit by rememberUpdatedState(onSizeCommit)

    val pixelsPerSp = with(density) { 5.dp.toPx() }.coerceAtLeast(5f)
    val dragSlopPx = with(density) { 2.5.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var startSpan = 0f
                    var pinchStartSp = latestSizeSp
                    var latestEmittedSp = latestSizeSp
                    var pinchingActive = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val span = (pressed[0].position - pressed[1].position).getDistance()
                            if (!pinchingActive && span > 12f) {
                                startSpan = span
                                pinchStartSp = latestSizeSp
                                latestEmittedSp = pinchStartSp
                                pinchingActive = true
                                isPinching = true
                            } else if (pinchingActive && startSpan > 12f && span > 8f) {
                                val nextSp = computePinchedCaptionSizeSp(pinchStartSp, span / startSpan)
                                latestEmittedSp = nextSp
                                latestOnSizePreview(nextSp)
                            }
                            pressed.forEach { it.consume() }
                        } else if (pinchingActive) {
                            break
                        }
                    } while (event.changes.any { it.pressed })

                    if (pinchingActive) {
                        isPinching = false
                        latestOnSizeCommit(latestEmittedSp)
                    }
                }
            }
    ) {
        val containerW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val containerH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val edgePad = with(density) { 2.dp.toPx() }.roundToInt()

        val maxOffsetX = (containerW.roundToInt() - textBoxSize.width - edgePad).coerceAtLeast(edgePad)
        val maxOffsetY = (containerH.roundToInt() - textBoxSize.height - edgePad).coerceAtLeast(edgePad)

        val offsetX = ((latestX * containerW) - textBoxSize.width / 2f)
            .roundToInt()
            .coerceIn(edgePad, maxOffsetX)
        val offsetY = ((latestY * containerH) - textBoxSize.height / 2f)
            .roundToInt()
            .coerceIn(edgePad, maxOffsetY)

        val isBoxless = boxStyle == CaptionBoxStyleOption.MINIMAL_SHADOW
        val bgColor = when (boxStyle) {
            CaptionBoxStyleOption.MINIMAL_SHADOW -> Color.Transparent
            CaptionBoxStyleOption.HIGHLIGHT_GOLD -> Color(0xCC5C4200)
            CaptionBoxStyleOption.PILL_DARK -> Color(0xC4120E0B)
        }
        val showGuideFrame = isDragging || isResizing || isPinching || isEditingHighlight || isTappedSelected
        val activeBorder = when {
            isDragging || isResizing || isPinching -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            isEditingHighlight || isTappedSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
            boxStyle == CaptionBoxStyleOption.HIGHLIGHT_GOLD -> BorderStroke(1.dp, Color(0xFFE8B84E))
            else -> null
        }

        val isDarkText = parsedColor.luminance() < 0.25f
        val outlineColor = if (isDarkText) Color(0xE6F6ECE0) else Color(0xDF0D0906)
        val baseTextStyle = TextStyle(
            fontFamily = fontFamily,
            fontSize = scaledSp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textAlign = TextAlign.Center,
            lineHeight = (scaledSp.value * 1.24f).sp,
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX, offsetY) }
                .onSizeChanged { textBoxSize = it }
                .widthIn(min = 64.dp, max = maxWidth * 0.94f)
                .clip(RoundedCornerShape(10.dp))
                .background(bgColor)
                .then(if (activeBorder != null) Modifier.border(activeBorder, RoundedCornerShape(10.dp)) else Modifier)
                .pointerInput(containerW, containerH) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var movedBeyondSlop = false
                        var pinchStarted = false
                        var pinchStartSpan = 0f
                        var pinchStartSp = latestSizeSp
                        var latestEmittedSp = latestSizeSp

                        val boxHalfW = latestBoxSize.width / 2f
                        val boxHalfH = latestBoxSize.height / 2f
                        val minFracX = ((edgePad + boxHalfW) / containerW).coerceIn(0.02f, 0.5f)
                        val maxFracX = (1f - minFracX).coerceIn(0.5f, 0.98f)
                        val minFracY = ((edgePad + boxHalfH) / containerH).coerceIn(0.02f, 0.5f)
                        val maxFracY = (1f - minFracY).coerceIn(0.5f, 0.98f)

                        var curX = latestX.coerceIn(minFracX, maxFracX)
                        var curY = latestY.coerceIn(minFracY, maxFracY)

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                val span = (pressed[0].position - pressed[1].position).getDistance()
                                if (!pinchStarted && span > 12f) {
                                    pinchStarted = true
                                    isDragging = false
                                    isPinching = true
                                    pinchStartSpan = span
                                    pinchStartSp = latestSizeSp
                                    latestEmittedSp = pinchStartSp
                                } else if (pinchStarted && pinchStartSpan > 12f && span > 8f) {
                                    val nextSp = computePinchedCaptionSizeSp(pinchStartSp, span / pinchStartSpan)
                                    latestEmittedSp = nextSp
                                    latestOnSizePreview(nextSp)
                                }
                                pressed.forEach { it.consume() }
                            } else if (!pinchStarted && pressed.size == 1) {
                                val change = pressed[0]
                                val delta = change.position - change.previousPosition
                                val totalDist = (change.position - downPos).getDistance()
                                if (!movedBeyondSlop && totalDist > dragSlopPx) {
                                    movedBeyondSlop = true
                                    isDragging = true
                                    isTappedSelected = true
                                }
                                if (movedBeyondSlop) {
                                    change.consume()
                                    curX = (curX + delta.x / containerW).coerceIn(minFracX, maxFracX)
                                    curY = (curY + delta.y / containerH).coerceIn(minFracY, maxFracY)
                                    latestOnDrag(curX, curY)
                                }
                            } else if (pinchStarted && pressed.size < 2) {
                                break
                            }
                        } while (event.changes.any { it.pressed })

                        when {
                            pinchStarted -> {
                                isPinching = false
                                latestOnSizeCommit(latestEmittedSp)
                            }
                            movedBeyondSlop -> {
                                isDragging = false
                                latestOnDragEnd(curX, curY)
                            }
                            else -> {
                                isTappedSelected = !isTappedSelected
                            }
                        }
                    }
                }
                .padding(
                    start = if (isBoxless) 12.dp else 14.dp,
                    end = if (isBoxless) 12.dp else 14.dp,
                    top = 6.dp,
                    bottom = if (showCornerHandle) 14.dp else 6.dp,
                )
                .testTag("draggable_narration_caption"),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (showGuideFrame) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenWith,
                            contentDescription = "Geser lokasi teks narasi",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = if (isResizing || isPinching) {
                                "Ukuran ${latestSizeSp}sp"
                            } else {
                                "Geser / Cubit (${latestSizeSp}sp)"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    if (isBoxless) {
                        Text(
                            text = displayText,
                            style = baseTextStyle.copy(
                                color = outlineColor,
                                drawStyle = Stroke(width = 5f, join = StrokeJoin.Round),
                            ),
                        )
                    }
                    Text(
                        text = displayText,
                        style = baseTextStyle.copy(
                            color = parsedColor,
                            shadow = if (isBoxless) {
                                Shadow(
                                    color = if (isDarkText) Color(0x88FFFFFF) else Color(0xD9000000),
                                    blurRadius = 7f,
                                )
                            } else {
                                null
                            },
                        ),
                    )
                }
            }

            if (showCornerHandle) {
                Box(
                    contentAlignment = Alignment.BottomEnd,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(36.dp)
                        .pointerInput(pixelsPerSp) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                val resizeStartSp = latestSizeSp
                                var latestEmittedSp = resizeStartSp
                                var accumDiagPx = 0f
                                var started = false
                                do {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.pressed } ?: break
                                    val delta = change.position - change.previousPosition
                                    if (!started && (kotlin.math.abs(delta.x) + kotlin.math.abs(delta.y)) > 1.5f) {
                                        started = true
                                        isResizing = true
                                    }
                                    if (started) {
                                        change.consume()
                                        accumDiagPx += (delta.x + delta.y) * 0.72f
                                        val nextSp = computeCornerDragCaptionSizeSp(
                                            startSp = resizeStartSp,
                                            diagonalDeltaPx = accumDiagPx,
                                            pixelsPerSp = pixelsPerSp,
                                        )
                                        latestEmittedSp = nextSp
                                        latestOnSizePreview(nextSp)
                                    }
                                } while (event.changes.any { it.pressed })

                                isResizing = false
                                if (started) {
                                    latestOnSizeCommit(latestEmittedSp)
                                }
                            }
                        }
                        .testTag("caption_resize_handle"),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isResizing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surface),
                        modifier = Modifier.size(20.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = "Tarik sudut dengan jari untuk kecilkan atau besarkan teks",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CaptionStyleControlsSection(
    selectedFont: CaptionFontOption,
    selectedTextShape: CaptionTextShape,
    selectedSizeSp: Int,
    selectedColorHex: String,
    selectedBoxStyle: CaptionBoxStyleOption,
    onFontChange: (CaptionFontOption) -> Unit,
    onTextShapeChange: (CaptionTextShape) -> Unit,
    onSizeChange: (Int) -> Unit,
    onColorChange: (String) -> Unit,
    onBoxStyleChange: (CaptionBoxStyleOption) -> Unit,
    onResetPosition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Warna Teks Narasi",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
                onClick = onResetPosition,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("reset_caption_position_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Reset Posisi",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            STUDIO_CAPTION_COLOR_PALETTE.forEach { (hex, label) ->
                val color = Color(android.graphics.Color.parseColor(hex))
                val isSelected = selectedColorHex.equals(hex, ignoreCase = true)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onColorChange(hex) }
                        .padding(4.dp)
                        .testTag("caption_color_${label.lowercase()}"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            )
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        Text(
            text = "Bentuk Huruf (Font)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaptionFontOption.entries.forEach { fontOpt ->
                FilterChip(
                    selected = selectedFont == fontOpt,
                    onClick = { onFontChange(fontOpt) },
                    label = {
                        Text(
                            text = fontOpt.label,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("caption_font_${fontOpt.name.lowercase()}"),
                )
            }
        }

        Text(
            text = "Gaya Bentuk Teks",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaptionTextShape.entries.forEach { shapeOpt ->
                FilterChip(
                    selected = selectedTextShape == shapeOpt,
                    onClick = { onTextShapeChange(shapeOpt) },
                    label = {
                        Text(
                            text = shapeOpt.label,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("caption_shape_${shapeOpt.name.lowercase()}"),
                )
            }
        }

        Text(
            text = "Besar Kecil Teks (${selectedSizeSp}sp • Cubit/Tarik Sudut)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = { onSizeChange((selectedSizeSp - 1).coerceIn(8, 32)) },
                enabled = selectedSizeSp > 8,
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("caption_size_decrease"),
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Perkecil teks")
            }

            Slider(
                value = selectedSizeSp.coerceIn(8, 32).toFloat(),
                onValueChange = { onSizeChange(it.roundToInt().coerceIn(8, 32)) },
                valueRange = 8f..32f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("caption_size_slider"),
            )

            FilledTonalButton(
                onClick = { onSizeChange((selectedSizeSp + 1).coerceIn(8, 32)) },
                enabled = selectedSizeSp < 32,
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("caption_size_increase"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Perbesar teks")
            }
        }

        Text(
            text = "Latar Belakang Teks",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaptionBoxStyleOption.entries.forEach { boxOpt ->
                FilterChip(
                    selected = selectedBoxStyle == boxOpt,
                    onClick = { onBoxStyleChange(boxOpt) },
                    label = {
                        Text(
                            text = boxOpt.label,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("caption_box_${boxOpt.name.lowercase()}"),
                )
            }
        }
    }
}
