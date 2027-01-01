package com.example.taipeibus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.platform.formatOneDecimal
import com.example.taipeibus.update.AppUpdateState
import com.example.taipeibus.update.AppUpdateStatus
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.attribution_dialog_close
import taipeibus.composeapp.generated.resources.update_action_cancel
import taipeibus.composeapp.generated.resources.update_action_install
import taipeibus.composeapp.generated.resources.update_action_later
import taipeibus.composeapp.generated.resources.update_action_now
import taipeibus.composeapp.generated.resources.update_action_open_github
import taipeibus.composeapp.generated.resources.update_action_open_settings
import taipeibus.composeapp.generated.resources.update_action_retry
import taipeibus.composeapp.generated.resources.update_dialog_current_version_format
import taipeibus.composeapp.generated.resources.update_dialog_notes_empty
import taipeibus.composeapp.generated.resources.update_dialog_notes_label
import taipeibus.composeapp.generated.resources.update_dialog_title
import taipeibus.composeapp.generated.resources.update_downloading_progress_format
import taipeibus.composeapp.generated.resources.update_downloading_title
import taipeibus.composeapp.generated.resources.update_error_title
import taipeibus.composeapp.generated.resources.update_permission_body
import taipeibus.composeapp.generated.resources.update_permission_title
import taipeibus.composeapp.generated.resources.update_ready_body
import taipeibus.composeapp.generated.resources.update_ready_title

@Composable
fun AppUpdateDialog(
    updateState: AppUpdateState,
    currentVersionName: String,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val status = updateState.status
    if (!updateState.showDialog) return

    PlatformBackHandler(onBack = onDismiss)
    WebFullscreenOverlayGuard(active = true)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
            ) {
                when (status) {
                    is AppUpdateStatus.UpdateAvailable -> {
                        val info = status.info
                        val sizeText = formatApkSizeMb(info.apkSizeBytes)
                        val emptyNotes = stringResource(Res.string.update_dialog_notes_empty)
                        val headingColor = MaterialTheme.colorScheme.primary
                        val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
                        val formattedNotes = remember(info.releaseNotes, headingColor, codeBg) {
                            formatReleaseNotesForDisplay(
                                rawMarkdown = info.releaseNotes,
                                headingColor = headingColor,
                                codeBackground = codeBg,
                            )
                        }
                        Text(
                            text = stringResource(Res.string.update_dialog_title, info.tagName),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                Res.string.update_dialog_current_version_format,
                                currentVersionName,
                                sizeText,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(Res.string.update_dialog_notes_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                        ) {
                            if (formattedNotes.isEmpty()) {
                                Text(
                                    text = emptyNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp),
                                )
                            } else {
                                Text(
                                    text = formattedNotes,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                )
                            }
                        }
                        if (info.htmlUrl.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = { onOpenReleasePage(info.htmlUrl) },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.update_action_open_github),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp,
                                androidx.compose.ui.Alignment.End
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(onClick = onDismiss) {
                                Text(
                                    text = stringResource(Res.string.update_action_later),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Button(onClick = onStartDownload) {
                                Text(
                                    text = stringResource(Res.string.update_action_now),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    is AppUpdateStatus.Downloading -> {
                        val info = status.info
                        val total = status.totalBytes.coerceAtLeast(info.apkSizeBytes)
                        val fraction = if (total > 0L) {
                            (status.bytesDownloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val pct = (fraction * 100f).toInt()
                        Text(
                            text = stringResource(
                                Res.string.update_downloading_title,
                                info.tagName
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        if (total > 0L) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                Res.string.update_downloading_progress_format,
                                formatApkSizeMb(status.bytesDownloaded),
                                formatApkSizeMb(total),
                                pct,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(onClick = onCancelDownload) {
                                Text(
                                    text = stringResource(Res.string.update_action_cancel),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    is AppUpdateStatus.NeedsInstallPermission -> {
                        Text(
                            text = stringResource(Res.string.update_permission_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(Res.string.update_permission_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp,
                                androidx.compose.ui.Alignment.End
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(onClick = onDismiss) {
                                Text(
                                    text = stringResource(Res.string.update_action_later),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Button(onClick = onOpenInstallPermissionSettings) {
                                Text(
                                    text = stringResource(Res.string.update_action_open_settings),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    is AppUpdateStatus.ReadyToInstall -> {
                        Text(
                            text = stringResource(Res.string.update_ready_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(Res.string.update_ready_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp,
                                androidx.compose.ui.Alignment.End
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(onClick = onDismiss) {
                                Text(
                                    text = stringResource(Res.string.attribution_dialog_close),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Button(onClick = onRetryInstall) {
                                Text(
                                    text = stringResource(Res.string.update_action_install),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    is AppUpdateStatus.Error -> {
                        Text(
                            text = stringResource(Res.string.update_error_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val githubUrl = status.info?.htmlUrl?.takeIf { it.isNotBlank() }
                        if (githubUrl != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = { onOpenReleasePage(githubUrl) },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.update_action_open_github),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp,
                                androidx.compose.ui.Alignment.End
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(onClick = onDismiss) {
                                Text(
                                    text = stringResource(Res.string.attribution_dialog_close),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            if (status.info != null) {
                                Button(onClick = onStartDownload) {
                                    Text(
                                        text = stringResource(Res.string.update_action_retry),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }

                    AppUpdateStatus.Idle,
                    AppUpdateStatus.Checking,
                    is AppUpdateStatus.UpToDate,
                        -> {
                        onDismiss()
                    }
                }
            }
        }
    }
}

private val HEADING_REGEX = Regex("""^#{1,6}\s+(.*)$""")
private val ALERT_MARKER_REGEX = Regex("""^>\s*\[![A-Za-z]+]\s*$""")
private val BULLET_REGEX = Regex("""^(\s*)[-*]\s+(.*)$""")
private val INLINE_TOKEN_REGEX = Regex("""\*\*([^*]+)\*\*|`([^`]+)`""")

private fun formatReleaseNotesForDisplay(
    rawMarkdown: String,
    headingColor: Color,
    codeBackground: Color,
): AnnotatedString {
    val normalized = rawMarkdown.replace("\r\n", "\n").trim()
    if (normalized.isEmpty()) return AnnotatedString("")

    val rawLines = normalized.split('\n')
    val outputLines = ArrayList<String>(rawLines.size)
    var lastWasBlank = false
    for (line in rawLines) {
        if (ALERT_MARKER_REGEX.matches(line.trim())) continue
        val cleaned = if (line.trimStart().startsWith("> ")) {
            line.trimStart().removePrefix("> ")
        } else {
            line
        }
        val isBlank = cleaned.isBlank()
        if (isBlank && (lastWasBlank || outputLines.isEmpty())) continue
        outputLines.add(cleaned)
        lastWasBlank = isBlank
    }
    while (outputLines.isNotEmpty() && outputLines.last().isBlank()) {
        outputLines.removeAt(outputLines.lastIndex)
    }

    return buildAnnotatedString {
        outputLines.forEachIndexed { idx, line ->
            if (idx > 0) append('\n')
            val headingMatch = HEADING_REGEX.matchEntire(line.trim())
            if (headingMatch != null) {
                val start = length
                appendInlineMarkdown(headingMatch.groupValues[1].trim(), codeBackground)
                addStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = headingColor,
                    ),
                    start = start,
                    end = length,
                )
            } else {
                val bulletMatch = BULLET_REGEX.matchEntire(line)
                if (bulletMatch != null) {
                    append(bulletMatch.groupValues[1])
                    append("• ")
                    appendInlineMarkdown(bulletMatch.groupValues[2], codeBackground)
                } else {
                    appendInlineMarkdown(line, codeBackground)
                }
            }
        }
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    codeBackground: Color,
) {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val boldContent = match.groups[1]?.value
        val codeContent = match.groups[2]?.value
        if (boldContent != null) {
            val start = length
            append(boldContent)
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
        } else if (codeContent != null) {
            val start = length
            append(codeContent)
            addStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    background = codeBackground,
                ),
                start,
                length,
            )
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

private fun formatApkSizeMb(bytes: Long): String {
    if (bytes <= 0L) return "—"
    return "${formatOneDecimal(bytes / (1024.0 * 1024.0))} MB"
}
