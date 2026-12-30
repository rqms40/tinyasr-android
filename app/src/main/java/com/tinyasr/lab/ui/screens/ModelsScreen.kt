package com.tinyasr.lab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tinyasr.lab.engine.ModelCatalog
import com.tinyasr.lab.engine.ModelPack
import com.tinyasr.lab.ui.MainUiState
import com.tinyasr.lab.ui.components.formatBytes
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsScreen(
    state: MainUiState,
    onSearchChange: (String) -> Unit,
    onDownloadPack: (ModelPack) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeletePack: (ModelPack) -> Unit,
    onActivatePack: (ModelPack) -> Unit,
    modifier: Modifier = Modifier
) {
    val models = state.models
    val filteredPacks = remember(models.searchQuery, models.installedPackIds) {
        val q = models.searchQuery.trim()
        val list = if (q.isEmpty()) {
            ModelCatalog.packs
        } else {
            ModelCatalog.packs.filter { pack ->
                pack.displayName.contains(q, ignoreCase = true) ||
                    pack.id.contains(q, ignoreCase = true) ||
                    pack.languages.any { code ->
                        code.contains(q, ignoreCase = true) ||
                            ModelCatalog.languageName(code).contains(q, ignoreCase = true)
                    }
            }
        }
        list.sortedWith(
            compareByDescending<ModelPack> { it.id == models.loadedPackId }
                .thenByDescending { it.id in models.installedPackIds }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Offline Engine & Models",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${models.installedPackIds.size} of ${ModelCatalog.packs.size} packs installed • ${formatBytes(models.totalStorageBytes)} on disk",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EngineBadge("TinyASR v${state.engineVersion}")
                        EngineBadge("Silero VAD")
                        EngineBadge("TinyLID 78L")
                        EngineBadge("TinyPAR")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = models.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search 75 languages (e.g. Spanish, Arabic, ja)…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (models.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filteredPacks, key = { it.id }) { pack ->
            val installed = pack.id in models.installedPackIds
            val active = pack.id == models.loadedPackId
            val progress = models.downloadingProgress[pack.id]

            ModelPackCard(
                pack = pack,
                isInstalled = installed,
                isActive = active,
                downloadProgress = progress,
                onDownload = { onDownloadPack(pack) },
                onCancel = { onCancelDownload(pack.id) },
                onDelete = { onDeletePack(pack) },
                onActivate = { onActivatePack(pack) }
            )
        }
    }
}

@Composable
private fun EngineBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelPackCard(
    pack: ModelPack,
    isInstalled: Boolean,
    isActive: Boolean,
    downloadProgress: Float?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onActivate: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = if (isActive) 2.dp else 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pack.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (isInstalled) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Installed",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    val meta = buildString {
                        append(String.format(Locale.US, "%.1f MiB INT4", pack.downloadSizeMiB))
                        if (pack.hasEouHead) append(" • EOU head")
                        if (pack.bundled) append(" • Bundled offline")
                        if (isActive) append(" • Loaded in RAM")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                pack.languages.take(8).forEach { code ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                if (pack.languages.size > 8) {
                    Text(
                        text = "+${pack.languages.size - 8} dialects",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }

            if (downloadProgress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { downloadProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (downloadProgress >= 0.91f) "Decompressing INT4 pack…"
                            else "Downloading from Hugging Face (${(downloadProgress * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                }
            } else if (isInstalled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onActivate,
                        enabled = !isActive,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isActive) "Active Pack" else "Use Pack")
                    }
                    if (!pack.bundled) {
                        OutlinedButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete pack", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onDownload,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(String.format(Locale.US, "Download (%.1f MiB)", pack.downloadSizeMiB))
                }
            }
        }
    }
}
