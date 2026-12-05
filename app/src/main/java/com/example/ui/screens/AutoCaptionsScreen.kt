package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionPositionOption
import com.example.model.CaptionTextShape
import com.example.model.RenderProgress
import com.example.model.SubtitleCue
import com.example.model.VideoProject
import com.example.model.VideoTemplate
import com.example.ui.components.CaptionStyleControlsSection
import com.example.ui.components.DraggableCaptionOverlay
import com.example.ui.components.formatDuration

@Composable
fun AutoCaptionsScreen(
    activeProject: VideoProject?,
    renderProgress: RenderProgress,
    initialTextShape: CaptionTextShape = CaptionTextShape.NORMAL,
    initialPosX: Float = 0.5f,
    initialPosY: Float = 0.84f,
    onSplitNarration: (String, Long) -> List<SubtitleCue>,
    onApplyAndRerender: (
        project: VideoProject,
        updatedTitle: String,
        updatedNarration: String,
        updatedCues: List<SubtitleCue>,
        font: CaptionFontOption,
        position: CaptionPositionOption,
        sizeSp: Int,
        colorHex: String,
        boxStyle: CaptionBoxStyleOption,
        textShape: CaptionTextShape,
        posX: Float,
        posY: Float,
    ) -> Unit,
    onGoToVideoTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = renderProgress is RenderProgress.Running

    if (activeProject == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.widthIn(max = 460.dp),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ClosedCaption,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = "Belum Ada Video untuk Diedit Teksnya",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Buat video sejarah terlebih dahulu di menu Video atau pilih proyek dari Galeri.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onGoToVideoTab,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text("Buka Studio Video")
                    }
                }
            }
        }
        return
    }

    var titleText by remember(activeProject.id) { mutableStateOf(activeProject.title) }
    var narrationText by remember(activeProject.id) { mutableStateOf(activeProject.narrationScript) }
    var selectedFont by remember(activeProject.id) {
        mutableStateOf(CaptionFontOption.fromId(activeProject.captionFont))
    }
    var selectedPosition by remember(activeProject.id) {
        mutableStateOf(CaptionPositionOption.fromId(activeProject.captionPosition))
    }
    var selectedBoxStyle by remember(activeProject.id) {
        mutableStateOf(CaptionBoxStyleOption.fromId(activeProject.captionBoxStyle))
    }
    var selectedTextShape by remember(activeProject.id) {
        mutableStateOf(initialTextShape)
    }
    var selectedSizeSp by remember(activeProject.id) {
        mutableIntStateOf(activeProject.captionSizeSp.toInt().coerceIn(8, 32))
    }
    var selectedColorHex by remember(activeProject.id) {
        mutableStateOf(activeProject.captionColorHex.ifBlank { "#FFF7E6" })
    }
    var dragPosX by remember(activeProject.id) {
        mutableFloatStateOf(initialPosX.coerceIn(0.08f, 0.92f))
    }
    var dragPosY by remember(activeProject.id) {
        mutableFloatStateOf(initialPosY.coerceIn(0.08f, 0.92f))
    }
    val cues = remember(activeProject.id) { mutableStateListOf<SubtitleCue>() }

    LaunchedEffect(activeProject.id, activeProject.subtitles) {
        cues.clear()
        if (activeProject.subtitles.isNotEmpty()) {
            cues.addAll(activeProject.subtitles)
        } else {
            cues.addAll(onSplitNarration(activeProject.narrationScript, activeProject.durationMs))
        }
    }

    val previewTemplate = VideoTemplate.fromId(activeProject.templateId)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 780.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    text = "Teks Otomatis & Subtitle",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Atur narasi, gaya huruf, posisi teks, dan sinkronisasi waktu sebelum merender ulang MP4.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Live Subtitle Preview Box
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "PRATINJAU GAYA TEKS (${previewTemplate.title})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(previewTemplate.primaryHex),
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.background,
                                    )
                                )
                            ),
                    ) {
                        val sampleLine = cues.firstOrNull()?.text ?: narrationText.take(75)
                        DraggableCaptionOverlay(
                            text = sampleLine,
                            fontOption = selectedFont,
                            textShape = selectedTextShape,
                            sizeSp = selectedSizeSp,
                            colorHex = selectedColorHex,
                            boxStyle = selectedBoxStyle,
                            posX = dragPosX,
                            posY = dragPosY,
                            isEditingHighlight = true,
                            onDragPosition = { nx, ny ->
                                dragPosX = nx
                                dragPosY = ny
                            },
                            onDragEnd = { nx, ny ->
                                dragPosX = nx
                                dragPosY = ny
                                selectedPosition = when {
                                    ny < 0.34f -> CaptionPositionOption.TOP
                                    ny > 0.66f -> CaptionPositionOption.BOTTOM
                                    else -> CaptionPositionOption.CENTER
                                }
                            },
                            onSizePreview = { selectedSizeSp = it },
                            onSizeCommit = { selectedSizeSp = it },
                        )
                    }
                    Text(
                        text = "Geser teks, cubit 2 jari, atau tarik sudut ↘ dengan jari untuk atur posisi & ukuran narasi.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Font, Shape, Color, Size, Box Style controls
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                CaptionStyleControlsSection(
                    selectedFont = selectedFont,
                    selectedTextShape = selectedTextShape,
                    selectedSizeSp = selectedSizeSp,
                    selectedColorHex = selectedColorHex,
                    selectedBoxStyle = selectedBoxStyle,
                    onFontChange = { selectedFont = it },
                    onTextShapeChange = { selectedTextShape = it },
                    onSizeChange = { selectedSizeSp = it },
                    onColorChange = { selectedColorHex = it },
                    onBoxStyleChange = { selectedBoxStyle = it },
                    onResetPosition = {
                        dragPosX = 0.5f
                        dragPosY = 0.84f
                        selectedPosition = CaptionPositionOption.BOTTOM
                    },
                    modifier = Modifier.padding(16.dp),
                )
            }

            // Narration & Synchronized Cue Editor
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Judul Video") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = narrationText,
                        onValueChange = { narrationText = it },
                        label = { Text("Naskah Narasi Lengkap") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedButton(
                        onClick = {
                            val generated = onSplitNarration(narrationText, activeProject.durationMs)
                            cues.clear()
                            cues.addAll(generated)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sinkronkan Ulang Segmen Waktu Otomatis")
                    }

                    Text(
                        text = "Segmen Subtitle (${cues.size} baris)",
                        style = MaterialTheme.typography.titleSmall,
                    )

                    cues.forEachIndexed { index, cue ->
                        OutlinedTextField(
                            value = cue.text,
                            onValueChange = { newText ->
                                cues[index] = cue.copy(text = newText)
                            },
                            label = {
                                Text(
                                    "${formatDuration(cue.startMs)} - ${formatDuration(cue.endMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Button(
                onClick = {
                    onApplyAndRerender(
                        activeProject,
                        titleText,
                        narrationText,
                        cues.toList(),
                        selectedFont,
                        selectedPosition,
                        selectedSizeSp,
                        selectedColorHex,
                        selectedBoxStyle,
                        selectedTextShape,
                        dragPosX,
                        dragPosY,
                    )
                },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("rerender_captions_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Merender Ulang MP4...")
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Terapkan & Render Ulang MP4",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
