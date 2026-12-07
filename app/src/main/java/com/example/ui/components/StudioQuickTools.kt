package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.BatchOutputMode
import com.example.model.CaptionBoxStyleOption
import com.example.model.CaptionFontOption
import com.example.model.CaptionTextShape
import com.example.model.CustomVoiceEntry
import com.example.model.ImportedSceneMedia
import com.example.model.LocalApiConfig
import com.example.model.NarrationMusicMood
import com.example.model.NarrationVoiceOption
import com.example.model.VideoAspectRatio
import com.example.model.VideoProject
import com.example.model.VideoTemplate
import java.io.File
import kotlin.math.roundToInt

enum class StudioQuickTool(val label: String, val icon: ImageVector) {
    VOICE("Suara", Icons.Filled.RecordVoiceOver),
    RATIO("Ukuran", Icons.Filled.AspectRatio),
    MUSIC("Musik", Icons.Filled.MusicNote),
    COUNT("Jumlah", Icons.Filled.FormatListNumbered),
    OUTPUT("Output", Icons.Filled.VideoLibrary),
    TEXT("Teks", Icons.Filled.TextFields),
    GALLERY("Galeri", Icons.Filled.PhotoLibrary),
    TEMPLATE("Gaya", Icons.Filled.Palette),
}

enum class VoiceGenderFilter(val label: String) {
    ALL("Semua"),
    CUSTOM("Kirimanku"),
    MALE("Laki-laki"),
    FEMALE("Perempuan"),
}

@Composable
fun StudioQuickIconToolbar(
    activeTool: StudioQuickTool?,
    safeVideoCount: Int,
    selectedBatchMode: BatchOutputMode,
    importedMediaCount: Int,
    captionColorHex: String,
    hasCustomVoiceSelected: Boolean,
    selectedAspectRatio: VideoAspectRatio = VideoAspectRatio.LANDSCAPE_16_9,
    selectedMusicMood: NarrationMusicMood = NarrationMusicMood.AUTO_CERITA,
    disabledTools: Set<String> = emptySet(),
    onToolToggle: (StudioQuickTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("studio_icon_toolbar"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioQuickTool.entries.filterNot { it.name in disabledTools }.forEach { tool ->
            val isSelected = activeTool == tool
            val badgeText = when (tool) {
                StudioQuickTool.VOICE -> if (hasCustomVoiceSelected) "Kustom" else null
                StudioQuickTool.RATIO -> selectedAspectRatio.id
                StudioQuickTool.MUSIC -> when (selectedMusicMood) {
                    NarrationMusicMood.NONE -> "Off"
                    NarrationMusicMood.AUTO_CERITA -> "Auto"
                    NarrationMusicMood.HAPPY -> "Senang"
                    NarrationMusicMood.SAD -> "Sedih"
                    NarrationMusicMood.EPIC -> "Epik"
                    NarrationMusicMood.CALM -> "Tenang"
                    NarrationMusicMood.TENSE -> "Tegang"
                }
                StudioQuickTool.COUNT -> "$safeVideoCount"
                StudioQuickTool.OUTPUT -> if (selectedBatchMode == BatchOutputMode.SEPARATE_FIVE) "Terpisah" else "Komplit"
                StudioQuickTool.TEXT -> null
                StudioQuickTool.GALLERY -> if (importedMediaCount > 0) "$importedMediaCount" else null
                StudioQuickTool.TEMPLATE -> null
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                },
                modifier = Modifier
                    .width(56.dp)
                    .height(50.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onToolToggle(tool) }
                    .testTag("quick_tool_${tool.name.lowercase()}"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = tool.label,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tool.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    if (tool == StudioQuickTool.TEXT) {
                        val dotColor = runCatching {
                            Color(android.graphics.Color.parseColor(captionColorHex))
                        }.getOrDefault(Color(0xFFFFF7E6))
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                    } else if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickVoicePanel(
    selectedVoice: NarrationVoiceOption,
    selectedCustomVoice: CustomVoiceEntry?,
    customVoices: List<CustomVoiceEntry>,
    voiceGenderFilter: VoiceGenderFilter,
    isGenerating: Boolean,
    onFilterChange: (VoiceGenderFilter) -> Unit,
    onPickCustomVoiceClick: () -> Unit,
    onVoiceSelect: (NarrationVoiceOption) -> Unit,
    onPreviewVoice: (NarrationVoiceOption) -> Unit,
    onSelectCustomVoice: (CustomVoiceEntry) -> Unit,
    onPreviewCustomVoice: (CustomVoiceEntry) -> Unit,
    onRemoveCustomVoice: (String) -> Unit,
    onTestVoiceNarration: () -> Unit = {
        if (selectedCustomVoice != null) onPreviewCustomVoice(selectedCustomVoice)
        else onPreviewVoice(selectedVoice)
    },
) {
    val maleCount = NarrationVoiceOption.entries.count { it.preferMale }
    val femaleCount = NarrationVoiceOption.entries.count { !it.preferMale }
    val filteredVoices = when (voiceGenderFilter) {
        VoiceGenderFilter.ALL -> NarrationVoiceOption.entries
        VoiceGenderFilter.CUSTOM -> emptyList()
        VoiceGenderFilter.MALE -> NarrationVoiceOption.entries.filter { it.preferMale }
        VoiceGenderFilter.FEMALE -> NarrationVoiceOption.entries.filter { !it.preferMale }
    }
    val showCustomVoices = voiceGenderFilter == VoiceGenderFilter.ALL || voiceGenderFilter == VoiceGenderFilter.CUSTOM

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Pilihan Suara (${NarrationVoiceOption.entries.size + customVoices.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onPickCustomVoiceClick,
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("import_custom_voice_button"),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Kirim Suara", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                TextButton(
                    onClick = onTestVoiceNarration,
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("preview_voice_button"),
                ) {
                    Icon(Icons.Filled.VolumeUp, contentDescription = "Tes pembacaan narasi", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Tes Baca", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                VoiceGenderFilter.ALL to "Semua (${NarrationVoiceOption.entries.size + customVoices.size})",
                VoiceGenderFilter.CUSTOM to "Kirimanku (${customVoices.size})",
                VoiceGenderFilter.MALE to "Laki-laki ($maleCount)",
                VoiceGenderFilter.FEMALE to "Perempuan ($femaleCount)",
            ).forEach { (filterOpt, filterLabel) ->
                FilterChip(
                    selected = voiceGenderFilter == filterOpt,
                    onClick = { onFilterChange(filterOpt) },
                    label = { Text(filterLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("voice_filter_${filterOpt.name.lowercase()}"),
                )
            }
        }

        if (voiceGenderFilter == VoiceGenderFilter.CUSTOM && customVoices.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Belum ada suara kiriman. Kirim audio (MP3/WAV/M4A) untuk membacakan narasi cerita.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(onClick = onPickCustomVoiceClick, enabled = !isGenerating) {
                        Text("Pilih Audio")
                    }
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp),
            modifier = Modifier.testTag("voice_selector_row"),
        ) {
            if (showCustomVoices) {
                items(customVoices, key = { "custom_${it.id}" }) { entry ->
                    val isCustomSelected = selectedCustomVoice?.id == entry.id
                    Card(
                        onClick = { if (!isGenerating) onSelectCustomVoice(entry) },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCustomSelected) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .width(188.dp)
                            .testTag("custom_voice_card_${entry.id}"),
                    ) {
                        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = if (isCustomSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = entry.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row {
                                    IconButton(onClick = { if (!isGenerating) onPreviewCustomVoice(entry) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = "Putar ${entry.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                    }
                                    IconButton(onClick = { if (!isGenerating) onRemoveCustomVoice(entry.id) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus ${entry.label}", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                            val genderTag = if (entry.preferMale) "Laki-laki" else "Perempuan"
                            Text(
                                text = "${entry.medianF0Hz.roundToInt()} Hz • $genderTag • ${formatDuration(entry.durationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            items(filteredVoices, key = { it.id }) { voice ->
                val isVoiceSelected = selectedCustomVoice == null && voice == selectedVoice
                Card(
                    onClick = { if (!isGenerating) onVoiceSelect(voice) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isVoiceSelected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .width(176.dp)
                        .testTag("voice_card_${voice.id}"),
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = if (isVoiceSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = voice.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { if (!isGenerating) onPreviewVoice(voice) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Putar contoh ${voice.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            text = voice.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = voice.genderLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${voice.speechRate}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickCountPanel(
    safeVideoCount: Int,
    countFieldText: String,
    isGenerating: Boolean,
    isAssisting: Boolean,
    onCountFieldChange: (String) -> Unit,
    onTargetVideoCountChange: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("target_video_count_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Jumlah Video yang Digenerate",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Tanpa Batas",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = {
                    val next = (safeVideoCount - 1).coerceAtLeast(1)
                    onCountFieldChange(next.toString())
                    onTargetVideoCountChange(next)
                },
                enabled = !isGenerating && safeVideoCount > 1,
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("decrease_video_count_button"),
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Kurangi jumlah video")
            }

            OutlinedTextField(
                value = countFieldText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(4)
                    onCountFieldChange(digits)
                    digits.toIntOrNull()?.let { parsed ->
                        if (parsed >= 1) {
                            onTargetVideoCountChange(parsed)
                        }
                    }
                },
                enabled = !isGenerating && !isAssisting,
                singleLine = true,
                label = { Text("Nominal Video") },
                placeholder = { Text("5") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("target_video_count_input"),
            )

            FilledTonalButton(
                onClick = {
                    val next = (safeVideoCount + 1).coerceAtLeast(1)
                    onCountFieldChange(next.toString())
                    onTargetVideoCountChange(next)
                },
                enabled = !isGenerating,
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("increase_video_count_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Tambah jumlah video")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(3, 5, 8, 10, 15, 20, 30, 50).forEach { preset ->
                FilterChip(
                    selected = safeVideoCount == preset,
                    onClick = {
                        if (!isGenerating) {
                            onCountFieldChange(preset.toString())
                            onTargetVideoCountChange(preset)
                        }
                    },
                    label = {
                        Text("$preset Video", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("preset_video_count_$preset"),
                )
            }
        }
    }
}

@Composable
fun StudioQuickOutputModePanel(
    safeVideoCount: Int,
    selectedBatchMode: BatchOutputMode,
    isGenerating: Boolean,
    onBatchModeSelect: (BatchOutputMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Mode Output Video ($safeVideoCount Bagian)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("batch_mode_selector_row"),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BatchOutputMode.selectableModes.forEach { mode ->
                val isSelected = mode == selectedBatchMode
                val icon = if (mode == BatchOutputMode.SEPARATE_FIVE) Icons.Filled.CallSplit else Icons.Filled.MergeType
                Card(
                    onClick = { if (!isGenerating) onBatchModeSelect(mode) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("batch_mode_card_${mode.id}"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = mode.labelForCount(safeVideoCount),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = mode.subtitleForCount(safeVideoCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickAspectRatioPanel(
    selectedAspectRatio: VideoAspectRatio,
    isGenerating: Boolean,
    onAspectRatioSelect: (VideoAspectRatio) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Ukuran Rasio Video",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("aspect_ratio_selector_row"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VideoAspectRatio.entries.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { ratio ->
                        val isSelected = ratio == selectedAspectRatio
                        val (frameW, frameH) = when (ratio) {
                            VideoAspectRatio.PORTRAIT_9_16 -> 13.dp to 23.dp
                            VideoAspectRatio.FACEBOOK_4_5 -> 17.dp to 21.dp
                            VideoAspectRatio.SQUARE_1_1 -> 20.dp to 20.dp
                            VideoAspectRatio.LANDSCAPE_16_9 -> 26.dp to 15.dp
                        }
                        Card(
                            onClick = { if (!isGenerating) onAspectRatioSelect(ratio) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("aspect_ratio_card_${ratio.id.replace(":", "_")}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(8.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(frameW)
                                            .height(frameH)
                                            .border(
                                                width = 2.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                shape = RoundedCornerShape(3.dp),
                                            )
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = ratio.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = ratio.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickMusicPanel(
    selectedMusicMood: NarrationMusicMood,
    musicVolume: Float,
    isGenerating: Boolean,
    onMusicMoodSelect: (NarrationMusicMood) -> Unit,
    onPreviewMusicMood: (NarrationMusicMood) -> Unit,
    onMusicVolumeChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Musik Latar Narasi",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = selectedMusicMood.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp),
            modifier = Modifier.testTag("music_mood_selector_row"),
        ) {
            items(NarrationMusicMood.entries, key = { it.id }) { mood ->
                val isSelected = mood == selectedMusicMood
                Card(
                    onClick = { if (!isGenerating) onMusicMoodSelect(mood) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .width(170.dp)
                        .testTag("music_mood_card_${mood.id.lowercase()}"),
                ) {
                    Column(
                        modifier = Modifier.padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (mood == NarrationMusicMood.NONE) {
                                        Icons.Filled.MusicOff
                                    } else {
                                        Icons.Filled.MusicNote
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = mood.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (mood != NarrationMusicMood.NONE) {
                                IconButton(
                                    onClick = { if (!isGenerating) onPreviewMusicMood(mood) },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("preview_music_${mood.id.lowercase()}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VolumeUp,
                                        contentDescription = "Tes ${mood.label}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = mood.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (selectedMusicMood != NarrationMusicMood.NONE) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Volume Musik Latar",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${(musicVolume * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Slider(
                    value = musicVolume.coerceIn(0.05f, 0.70f),
                    onValueChange = onMusicVolumeChange,
                    valueRange = 0.05f..0.70f,
                    enabled = !isGenerating,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("music_volume_slider"),
                )
            }
        }
    }
}

@Composable
fun StudioQuickGalleryPanel(
    importedMedia: List<ImportedSceneMedia>,
    autoSplitCollage: Boolean,
    animateImagesAsGif: Boolean = true,
    isGenerating: Boolean,
    isProcessingMedia: Boolean,
    onToggleAutoSplitCollage: (Boolean) -> Unit,
    onToggleAnimateImagesAsGif: (Boolean) -> Unit = {},
    onPickGalleryClick: () -> Unit,
    onSendPromptToGemini: () -> Unit,
    onMatchMediaToStory: () -> Unit,
    onRemoveImportedMedia: (String) -> Unit,
    onClearImportedMedia: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Foto Kolase & Galeri Cerita",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (importedMedia.isNotEmpty()) {
                TextButton(
                    onClick = onClearImportedMedia,
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Reset (${importedMedia.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Column {
                        Text("Potong Kolase Otomatis", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("Belah otomatis foto kolase & cocokkan cerita", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = autoSplitCollage,
                    onCheckedChange = { if (!isGenerating && !isProcessingMedia) onToggleAutoSplitCollage(it) },
                    enabled = !isGenerating && !isProcessingMedia,
                    modifier = Modifier.testTag("auto_split_collage_switch"),
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Gif, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Column {
                        Text("Versi GIF Sesuai Cerita", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("Foto upload bergerak + efek sedih/ceria & ekspor .GIF", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = animateImagesAsGif,
                    onCheckedChange = { if (!isGenerating && !isProcessingMedia) onToggleAnimateImagesAsGif(it) },
                    enabled = !isGenerating && !isProcessingMedia,
                    modifier = Modifier.testTag("animate_images_gif_switch"),
                )
            }
        }

        if (isProcessingMedia) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onPickGalleryClick,
                enabled = !isGenerating && !isProcessingMedia,
                contentPadding = PaddingValues(horizontal = 10.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("pick_media_button"),
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Pilih Galeri", style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
            }

            FilledTonalButton(
                onClick = onSendPromptToGemini,
                enabled = !isGenerating && !isProcessingMedia,
                contentPadding = PaddingValues(horizontal = 10.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.05f)
                    .height(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("gemini_prompt_send_button"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Prompt ke Gemini", style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
            }
        }

        if (importedMedia.size >= 2) {
            FilledTonalButton(
                onClick = onMatchMediaToStory,
                enabled = !isGenerating && !isProcessingMedia,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("match_media_to_story_button"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Cocokkan ${importedMedia.size} Gambar ke Alur Cerita",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (importedMedia.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(importedMedia, key = { _, m -> m.id }) { idx, media ->
                    val matchedIdx = media.matchedSceneIndex
                    val badgeLabel = if (matchedIdx != null) "Cocok Bag. ${matchedIdx + 1}" else media.displayName.ifBlank { "Panel ${idx + 1}" }
                    Box(
                        modifier = Modifier
                            .width(124.dp)
                            .height(80.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    ) {
                        AsyncImage(
                            model = File(media.localPath),
                            contentDescription = media.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(listOf(Color(0x22120E0B), Color(0xBB120E0B))))
                        )
                        Surface(
                            color = if (matchedIdx != null) MaterialTheme.colorScheme.primary else Color(0xCC16100B),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(5.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            ) {
                                if (media.isVideo) {
                                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                }
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (matchedIdx != null) MaterialTheme.colorScheme.onPrimary else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            onClick = { if (!isGenerating) onRemoveImportedMedia(media.id) },
                            color = Color(0xCC16100B),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, contentDescription = "Hapus media ${idx + 1}", tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickTemplatePanel(
    selectedTemplate: VideoTemplate,
    isGenerating: Boolean,
    disabledTemplateIds: Set<String> = emptySet(),
    onTemplateSelect: (VideoTemplate) -> Unit,
) {
    val visibleTemplates = VideoTemplate.entries.filterNot { it.id in disabledTemplateIds }
        .ifEmpty { VideoTemplate.entries }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Template Gaya Video",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 4.dp)) {
            items(visibleTemplates) { template ->
                val isSelected = template == selectedTemplate
                Card(
                    onClick = { if (!isGenerating) onTemplateSelect(template) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .width(160.dp)
                        .testTag("template_card_${template.id}"),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(template.accentHex))
                            )
                            Text(
                                text = template.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = template.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioQuickTextPanel(
    localConfig: LocalApiConfig,
    activeProject: VideoProject?,
    isGenerating: Boolean,
    captionSizeSp: Int = localConfig.captionSizeSp,
    onFontChange: (CaptionFontOption) -> Unit,
    onTextShapeChange: (CaptionTextShape) -> Unit,
    onSizeChange: (Int) -> Unit,
    onColorChange: (String) -> Unit,
    onBoxStyleChange: (CaptionBoxStyleOption) -> Unit,
    onResetPosition: () -> Unit,
    onApplyStyleToActiveVideo: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Geser teks, cubit 2 jari, atau tarik sudut ↘ di Pertinjauan dengan jari Anda, lalu atur warna, bentuk & ukurannya:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        CaptionStyleControlsSection(
            selectedFont = localConfig.captionFont,
            selectedTextShape = localConfig.captionTextShape,
            selectedSizeSp = captionSizeSp,
            selectedColorHex = localConfig.captionColorHex,
            selectedBoxStyle = localConfig.captionBoxStyle,
            onFontChange = onFontChange,
            onTextShapeChange = onTextShapeChange,
            onSizeChange = onSizeChange,
            onColorChange = onColorChange,
            onBoxStyleChange = onBoxStyleChange,
            onResetPosition = onResetPosition,
        )
        if (activeProject != null && onApplyStyleToActiveVideo != null) {
            Button(
                onClick = onApplyStyleToActiveVideo,
                enabled = !isGenerating,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("apply_caption_style_to_video_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Terapkan Gaya Teks ke Video Aktif",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
