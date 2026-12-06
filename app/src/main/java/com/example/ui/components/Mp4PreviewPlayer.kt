package com.example.ui.components

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun Mp4PreviewPlayer(
    mp4File: File,
    modifier: Modifier = Modifier,
    fallbackAspectRatio: Float = 16f / 9f,
    overlayContent: @Composable BoxScope.() -> Unit = {},
) {
    var mediaPlayer by remember(mp4File.absolutePath) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(mp4File.absolutePath) { mutableStateOf(false) }
    var isPlaying by remember(mp4File.absolutePath) { mutableStateOf(false) }
    var durationMs by remember(mp4File.absolutePath) { mutableIntStateOf(0) }
    var positionMs by remember(mp4File.absolutePath) { mutableIntStateOf(0) }
    var activeSurface by remember(mp4File.absolutePath) { mutableStateOf<Surface?>(null) }
    var videoAspectRatio by remember(mp4File.absolutePath, fallbackAspectRatio) {
        mutableStateOf(fallbackAspectRatio.coerceIn(0.45f, 2.2f))
    }

    // Poll playback position smoothly while playing
    LaunchedEffect(isPlaying, isPrepared, mediaPlayer) {
        while (isPlaying && isPrepared) {
            val mp = mediaPlayer
            if (mp != null) {
                runCatching {
                    positionMs = mp.currentPosition
                    if (!mp.isPlaying && positionMs >= (durationMs - 150).coerceAtLeast(0)) {
                        isPlaying = false
                    }
                }
            }
            delay(120L)
        }
    }

    DisposableEffect(mp4File.absolutePath) {
        onDispose {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
            mediaPlayer = null
            activeSurface?.release()
            activeSurface = null
        }
    }

    val isPortraitFrame = videoAspectRatio < 1f
    val frameModifier = if (isPortraitFrame) {
        Modifier
            .fillMaxWidth(0.62f)
            .aspectRatio(videoAspectRatio)
    } else {
        Modifier
            .fillMaxWidth()
            .aspectRatio(videoAspectRatio)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = frameModifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .clickable(enabled = isPrepared) {
                        val mp = mediaPlayer ?: return@clickable
                        if (isPlaying) {
                            mp.pause()
                            isPlaying = false
                        } else {
                            if (positionMs >= durationMs - 200) {
                                mp.seekTo(0)
                            }
                            mp.start()
                            isPlaying = true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    val surface = Surface(st)
                                    activeSurface = surface
                                    val mp = MediaPlayer().apply {
                                        setAudioAttributes(
                                            AudioAttributes.Builder()
                                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                                .build()
                                        )
                                        setDataSource(mp4File.absolutePath)
                                        setSurface(surface)
                                        setVolume(1.0f, 1.0f)
                                        setOnVideoSizeChangedListener { _, vw, vh ->
                                            if (vw > 0 && vh > 0) {
                                                videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.45f, 2.2f)
                                            }
                                        }
                                        setOnPreparedListener { preparedMp ->
                                            isPrepared = true
                                            durationMs = preparedMp.duration.coerceAtLeast(1000)
                                            val vw = preparedMp.videoWidth
                                            val vh = preparedMp.videoHeight
                                            if (vw > 0 && vh > 0) {
                                                videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.45f, 2.2f)
                                            }
                                            preparedMp.setVolume(1.0f, 1.0f)
                                            preparedMp.seekTo(120)
                                            positionMs = 120
                                        }
                                        setOnCompletionListener {
                                            isPlaying = false
                                            positionMs = durationMs
                                        }
                                        prepareAsync()
                                    }
                                    mediaPlayer = mp
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    runCatching {
                                        mediaPlayer?.stop()
                                        mediaPlayer?.release()
                                    }
                                    mediaPlayer = null
                                    activeSurface?.release()
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    update = { textureView ->
                        val currentPath = mp4File.absolutePath
                        if (textureView.tag != currentPath) {
                            textureView.tag = currentPath
                            val surface = activeSurface
                            if (surface != null) {
                                runCatching {
                                    mediaPlayer?.stop()
                                    mediaPlayer?.release()
                                }
                                isPrepared = false
                                isPlaying = false
                                positionMs = 0
                                val mp = MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                            .build()
                                    )
                                    setDataSource(currentPath)
                                    setSurface(surface)
                                    setVolume(1.0f, 1.0f)
                                    setOnVideoSizeChangedListener { _, vw, vh ->
                                        if (vw > 0 && vh > 0) {
                                            videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.45f, 2.2f)
                                        }
                                    }
                                    setOnPreparedListener { preparedMp ->
                                        isPrepared = true
                                        durationMs = preparedMp.duration.coerceAtLeast(1000)
                                        val vw = preparedMp.videoWidth
                                        val vh = preparedMp.videoHeight
                                        if (vw > 0 && vh > 0) {
                                            videoAspectRatio = (vw.toFloat() / vh.toFloat()).coerceIn(0.45f, 2.2f)
                                        }
                                        preparedMp.setVolume(1.0f, 1.0f)
                                        preparedMp.seekTo(120)
                                        positionMs = 120
                                    }
                                    setOnCompletionListener {
                                        isPlaying = false
                                        positionMs = durationMs
                                    }
                                    prepareAsync()
                                }
                                mediaPlayer = mp
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Center Play/Pause overlay button when paused
                if (!isPlaying) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                        modifier = Modifier
                            .size(56.dp)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (positionMs >= durationMs - 200 && durationMs > 0) {
                                    Icons.Filled.Replay
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = "Putar video MP4",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }

                overlayContent()
            }
        }

        // Player transport controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = {
                    val mp = mediaPlayer ?: return@IconButton
                    if (!isPrepared) return@IconButton
                    if (isPlaying) {
                        mp.pause()
                        isPlaying = false
                    } else {
                        if (positionMs >= durationMs - 200) {
                            mp.seekTo(0)
                        }
                        mp.start()
                        isPlaying = true
                    }
                },
                enabled = isPrepared,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("player_play_pause_button"),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Jeda video" else "Putar video",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Slider(
                value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                onValueChange = { frac ->
                    if (isPrepared && durationMs > 0) {
                        val target = (frac * durationMs).toInt()
                        positionMs = target
                        mediaPlayer?.seekTo(target)
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.weight(1f),
            )

            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "${formatDuration(positionMs.toLong())} / ${formatDuration(durationMs.toLong())}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format("%02d:%02d", min, sec)
}
