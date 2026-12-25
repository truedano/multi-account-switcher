package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.ui.DownloadItemStatus
import com.yang.multiaccountswitcher.ui.DownloadRecord
import com.yang.multiaccountswitcher.web.DownloadHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadRecord>,
    onBack: () -> Unit,
    onOpenFile: (DownloadRecord) -> Unit,
    onOpenFolder: () -> Unit = {},
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasFinished = downloads.any { it.status != DownloadItemStatus.IN_PROGRESS }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.downloads_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenFolder) {
                        Text(stringResource(R.string.downloads_open_folder))
                    }
                    if (hasFinished) {
                        TextButton(onClick = onClearFinished) {
                            Text(stringResource(R.string.downloads_clear_finished))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.downloads_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.downloads_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = downloads, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.filename,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val statusText = when (item.status) {
                                        DownloadItemStatus.IN_PROGRESS -> {
                                            val fraction = item.progressFraction
                                            if (fraction != null) {
                                                val pct = (fraction * 100f).toInt().coerceIn(0, 100)
                                                "$pct% · ${DownloadHelper.formatDownloadSize(item.bytesDownloaded)} / ${DownloadHelper.formatDownloadSize(item.totalBytes)}"
                                            } else if (item.bytesDownloaded > 0L) {
                                                stringResource(
                                                    R.string.downloads_status_in_progress_size,
                                                    DownloadHelper.formatDownloadSize(item.bytesDownloaded),
                                                )
                                            } else {
                                                stringResource(R.string.downloads_status_in_progress)
                                            }
                                        }
                                        DownloadItemStatus.COMPLETED -> {
                                            val sizeLabel = item.bytesDownloaded.takeIf { it > 0L }
                                                ?.let { " · ${DownloadHelper.formatDownloadSize(it)}" }
                                                .orEmpty()
                                            stringResource(R.string.downloads_status_completed) + sizeLabel
                                        }
                                        DownloadItemStatus.FAILED -> {
                                            stringResource(
                                                R.string.downloads_status_failed,
                                                item.errorMessage ?: stringResource(R.string.download_error_unknown),
                                            )
                                        }
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.status == DownloadItemStatus.FAILED) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (item.status == DownloadItemStatus.COMPLETED && item.uri != null) {
                                    TextButton(onClick = { onOpenFile(item) }) {
                                        Text(stringResource(R.string.browser_download_open))
                                    }
                                }
                            }

                            if (item.status == DownloadItemStatus.IN_PROGRESS) {
                                val fraction = item.progressFraction
                                if (fraction != null) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
