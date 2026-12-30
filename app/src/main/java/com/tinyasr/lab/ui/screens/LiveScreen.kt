package com.tinyasr.lab.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tinyasr.lab.engine.ModelCatalog
import com.tinyasr.lab.ui.MainUiState
import com.tinyasr.lab.ui.components.LiveWaveformBar
import com.tinyasr.lab.ui.components.MorphingRecordButton
import com.tinyasr.lab.ui.components.WordTimestampFlow
import com.tinyasr.lab.ui.components.copyToClipboard
import com.tinyasr.lab.ui.components.formatDuration
import com.tinyasr.lab.ui.components.shareText
import java.util.Locale

@Composable
fun LiveScreen(
    state: MainUiState,
    onToggleRecording: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleTimestamps: () -> Unit,
    onClear: () -> Unit,
    onCopiedMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val live = state.live
    val scrollState = rememberScrollState()

    LaunchedEffect(live.committedWords.size, live.partialOpen.size, live.partialTail.size) {
        if (live.isRecording) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Control chips strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = onOpenLanguagePicker,
                enabled = !live.isRecording,
                label = {
                    val label = if (live.autoDetectLanguage) {
                        "Auto (TinyLID)"
                    } else {
                        ModelCatalog.languageName(live.selectedLangCode)
                    }
                    Text(label, maxLines = 1)
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (live.autoDetectLanguage) Icons.Rounded.AutoAwesome else Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            FilterChip(
                selected = live.showTimestamps,
                onClick = onToggleTimestamps,
                label = { Text("Timings") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            if (state.settings.contextBiasing.isActive) {
                AssistChip(
                    onClick = onOpenSettings,
                    label = { Text("Biasing") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        labelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                )
            }
        }

        // Live telemetry / EOU / TinyLID pill bar
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val statusLine = when {
                        live.isFinalizing -> "Running full-context second pass…"
                        live.lidDetectedNote != null -> live.lidDetectedNote
                        live.isRecording -> "Streaming offline • Beam ${state.settings.beamWidth} • ${state.activeThreads}T"
                        else -> "Offline • INT4 Zipformer (${live.selectedPackId})"
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (live.isRecording) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (live.avgPushMs > 0f || live.lastEouProb != null) {
                        val metrics = buildString {
                            if (live.avgPushMs > 0f) {
                                append(String.format(Locale.US, "Chunk %.1f ms", live.avgPushMs))
                            }
                            live.lastEouProb?.let { p ->
                                if (isNotEmpty()) append("  •  ")
                                append("EOU ${(p * 100).toInt()}%")
                            }
                            if (state.settings.enableParagraphing) {
                                if (isNotEmpty()) append("  •  ")
                                append("TinyPAR")
                            }
                        }
                        Text(
                            text = metrics,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = formatDuration(live.elapsedSec),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (live.isRecording) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(visible = live.isFinalizing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        // Main Transcript Canvas (Google Recorder aesthetic)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 1.dp
        ) {
            if (!live.hasAnyText && !live.isRecording) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Ready to transcribe offline",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap the microphone below for real-time streaming speech recognition, automatic punctuation, pause re-decoding, and end-of-turn detection.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(PaddingValues(20.dp)),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (live.showTimestamps && live.committedWords.isNotEmpty()) {
                        WordTimestampFlow(words = live.committedWords)
                        if (live.formattedPartial.isNotEmpty()) {
                            Text(
                                text = live.formattedPartial,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontStyle = FontStyle.Italic
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        val committed = live.formattedCommitted
                        val partial = live.formattedPartial
                        val annotated = buildAnnotatedString {
                            if (committed.isNotEmpty()) {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                                    append(committed)
                                }
                            }
                            if (partial.isNotEmpty()) {
                                if (committed.isNotEmpty() && !committed.endsWith("\n")) {
                                    append(" ")
                                }
                                withStyle(
                                    SpanStyle(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                        fontStyle = FontStyle.Italic
                                    )
                                ) {
                                    append(partial)
                                }
                            }
                        }
                        if (annotated.isNotEmpty()) {
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 19.sp,
                                    lineHeight = 29.sp
                                )
                            )
                        } else {
                            Text(
                                text = "Listening…",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 19.sp,
                                    fontStyle = FontStyle.Italic
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Bottom Recorder Dock
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiveWaveformBar(
                    amplitudes = live.waveform,
                    isActive = live.isRecording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = onClear,
                        enabled = !live.isRecording && live.hasAnyText
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear transcript")
                    }

                    MorphingRecordButton(
                        isRecording = live.isRecording,
                        enabled = !state.isInitializing && !live.isFinalizing,
                        onClick = onToggleRecording
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(
                            onClick = {
                                val text = buildString {
                                    append(live.formattedCommitted)
                                    if (live.formattedPartial.isNotEmpty()) {
                                        if (isNotEmpty()) append(' ')
                                        append(live.formattedPartial)
                                    }
                                }
                                copyToClipboard(context, "TinyASR Transcript", text)
                                onCopiedMessage("Transcript copied")
                            },
                            enabled = live.hasAnyText
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy transcript")
                        }
                        FilledTonalIconButton(
                            onClick = {
                                shareText(context, "TinyASR Transcript", live.formattedCommitted)
                            },
                            enabled = live.formattedCommitted.isNotBlank()
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share transcript")
                        }
                    }
                }
            }
        }
    }
}
