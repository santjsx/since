package local.since

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Thumb-friendly concentric detent bottom sheet for GitHub Releases OTA updates.
 * - Asymmetric GPU enter/exit (300ms rise, 200ms dismiss)
 * - 1:1 finger-tracked vertical drag-to-dismiss with velocity handoff
 * - Smooth spring-driven AnimatedContent body swaps
 * - Strictly locked 52dp button footprint (CLS = 0.00)
 * - GPU-composited scaleX progress bar
 */
@Composable
fun OtaUpdateSheet(
    state: OtaState,
    updater: OtaUpdater
) {
    val release = state.release
    val isForced = release?.isForced == true
    val isTransferring = state.status == OtaStatus.DOWNLOADING || state.status == OtaStatus.VERIFYING
    val canDismiss = !isForced && !isTransferring
    val animEnabled = LocalAnimationsEnabled.current
    val view = LocalView.current
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 96.dp.toPx() } }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.sheetVisible) {
        if (state.sheetVisible) dragOffsetPx = 0f
    }

    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = if (animEnabled) SinceMotion.spatialSpring() else tween(0),
        label = "otaDragOffset"
    )

    BackHandler(enabled = state.sheetVisible) {
        if (canDismiss) updater.dismiss()
    }

    val sheetColor = extraColors.sheet

    Box(Modifier.fillMaxSize()) {
        // Animated scrim backdrop (fade 0 -> 0.42 on enter, faster exit)
        AnimatedVisibility(
            visible = state.sheetVisible,
            enter = fadeIn(tween(if (animEnabled) SinceMotion.SHEET_ENTER_MS else 0, easing = SinceMotion.EaseOut)),
            exit = fadeOut(tween(if (animEnabled) SinceMotion.SHEET_EXIT_MS else 0, easing = SinceMotion.EaseOut))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = canDismiss
                    ) { updater.dismiss() }
            )
        }

        // Animated concentric sheet with 1:1 finger-tracked swipe-to-dismiss
        AnimatedVisibility(
            visible = state.sheetVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                animationSpec = if (animEnabled) {
                    SinceMotion.spatialSpring()
                } else {
                    tween(0)
                },
                initialOffsetY = { it }
            ) + fadeIn(tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0)),
            exit = slideOutVertically(
                animationSpec = tween(
                    durationMillis = if (animEnabled) SinceMotion.SHEET_EXIT_MS else 0,
                    easing = SinceMotion.EaseOut
                ),
                targetOffsetY = { it }
            ) + fadeOut(tween(if (animEnabled) SinceMotion.EXIT_MS else 0))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .graphicsLayer {
                        translationY = animatedDragOffset.coerceAtLeast(0f)
                    }
                    .draggable(
                        enabled = canDismiss,
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            dragOffsetPx = (dragOffsetPx + delta).coerceAtLeast(0f)
                        },
                        onDragStopped = { velocity ->
                            if (dragOffsetPx > dismissThresholdPx || velocity > 900f) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                updater.dismiss()
                            } else {
                                dragOffsetPx = 0f
                            }
                        }
                    )
                    .clip(RoundedCornerShape(SinceSpace.sheetRadius))
                    .background(sheetColor)
                    .border(SinceSpace.hairline, extraColors.divider, RoundedCornerShape(SinceSpace.sheetRadius))
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Handle bar
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(extraColors.divider)
                )

                // Header row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val iconTint = when (state.status) {
                        OtaStatus.ERROR, OtaStatus.PERMISSION_REQUIRED -> colors.error
                        OtaStatus.UP_TO_DATE -> colors.primary
                        else -> colors.onSurface
                    }
                    val iconBg = when (state.status) {
                        OtaStatus.ERROR, OtaStatus.PERMISSION_REQUIRED -> extraColors.overdueWash
                        OtaStatus.UP_TO_DATE -> extraColors.accentWash
                        else -> extraColors.elevated
                    }
                    val icon = when (state.status) {
                        OtaStatus.ERROR -> Icons.Outlined.ErrorOutline
                        OtaStatus.UP_TO_DATE -> Icons.Outlined.CheckCircle
                        OtaStatus.PERMISSION_REQUIRED -> Icons.Outlined.Security
                        else -> Icons.Outlined.SystemUpdate
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = icon,
                            transitionSpec = {
                                if (animEnabled) {
                                    fadeIn(tween(SinceMotion.FEEDBACK_MS)) togetherWith fadeOut(tween(SinceMotion.EXIT_MS))
                                } else {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                }
                            },
                            label = "otaIconSwap"
                        ) { targetIcon ->
                            Icon(targetIcon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val title = when (state.status) {
                            OtaStatus.CHECKING -> "Checking for updates"
                            OtaStatus.UP_TO_DATE -> "You’re up to date"
                            OtaStatus.DOWNLOADING -> "Downloading update"
                            OtaStatus.VERIFYING -> "Verifying integrity"
                            OtaStatus.PERMISSION_REQUIRED -> "Allow app installs"
                            OtaStatus.READY_TO_INSTALL -> "Ready to install"
                            OtaStatus.ERROR -> "Update couldn’t finish"
                            else -> if (isForced) "Required update" else "Update available"
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (release != null && state.status != OtaStatus.UP_TO_DATE && state.status != OtaStatus.CHECKING) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} → v${release.version} · ${formatBytes(release.apkAsset.size)}",
                                style = SinceCodeStyle,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (state.status == OtaStatus.UP_TO_DATE) {
                            Text(
                                text = "Since v${BuildConfig.VERSION_NAME} is the latest release",
                                style = SinceCodeStyle,
                                color = muted
                            )
                        } else if (state.status == OtaStatus.CHECKING) {
                            Text(
                                text = "Connecting to GitHub Releases",
                                style = MaterialTheme.typography.bodyMedium,
                                color = muted
                            )
                        }
                    }
                }

                // Smoothly morphing body content
                AnimatedContent(
                    targetState = state.status,
                    transitionSpec = {
                        val enter = if (animEnabled) {
                            fadeIn(tween(SinceMotion.FEEDBACK_MS, easing = SinceMotion.EaseOut)) +
                                slideInVertically(tween(SinceMotion.FEEDBACK_MS, easing = SinceMotion.EaseOut)) { it / 10 }
                        } else fadeIn(tween(0))
                        val exit = if (animEnabled) fadeOut(tween(SinceMotion.EXIT_MS)) else fadeOut(tween(0))
                        (enter togetherWith exit).using(
                            SizeTransform(clip = true) { _, _ ->
                                if (animEnabled) SinceMotion.spatialSpring() else tween(0)
                            }
                        )
                    },
                    label = "otaBodyMorph"
                ) { currentStatus ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (currentStatus) {
                            OtaStatus.CHECKING -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(extraColors.divider)
                                ) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxSize(),
                                        color = colors.onSurface,
                                        trackColor = Color.Transparent
                                    )
                                }
                            }

                            OtaStatus.UPDATE_AVAILABLE, OtaStatus.READY_TO_INSTALL -> {
                                if (release != null && release.body.isNotBlank()) {
                                    val cleanedNotes = remember(release.body) { cleanReleaseMarkdown(release.body) }
                                    val notesScroll = rememberScrollState()
                                    val scrimAlpha by animateFloatAsState(
                                        targetValue = if (notesScroll.canScrollForward) 1f else 0f,
                                        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
                                        label = "notesScrim"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp, max = 180.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(extraColors.elevated)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .verticalScroll(notesScroll)
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (release.publishedAt.isNotBlank()) {
                                                    "Release notes (${release.publishedAt})"
                                                } else {
                                                    "Release notes"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurface
                                            )
                                            Text(
                                                text = cleanedNotes,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = muted
                                            )
                                        }
                                        // Multi-stop eased bottom fade scrim (shown only when more notes scroll below)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(24.dp)
                                                .graphicsLayer { alpha = scrimAlpha }
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.0f to extraColors.elevated.copy(alpha = 0f),
                                                        0.35f to extraColors.elevated.copy(alpha = 0.2f),
                                                        0.65f to extraColors.elevated.copy(alpha = 0.58f),
                                                        0.85f to extraColors.elevated.copy(alpha = 0.86f),
                                                        1.0f to extraColors.elevated
                                                    )
                                                )
                                        )
                                    }
                                }
                                if (isForced) {
                                    Text(
                                        text = "This security update is required to keep using Since.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.error
                                    )
                                }
                                if (currentStatus == OtaStatus.READY_TO_INSTALL) {
                                    Text(
                                        text = "File verified with SHA-256. Tap Install update if the Android installer did not open automatically.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = muted
                                    )
                                }
                            }

                            OtaStatus.DOWNLOADING, OtaStatus.VERIFYING -> {
                                val p = state.progress
                                val smoothFraction by animateFloatAsState(
                                    targetValue = (p.percent / 100f).coerceIn(0f, 1f),
                                    animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0, easing = SinceMotion.EaseOut),
                                    label = "otaProgress"
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(extraColors.divider)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = if (currentStatus == OtaStatus.VERIFYING) 1f else smoothFraction
                                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                                }
                                                .background(if (currentStatus == OtaStatus.VERIFYING) colors.primary else colors.onSurface)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (currentStatus == OtaStatus.VERIFYING) {
                                                "Checking SHA-256 signature"
                                            } else {
                                                "${formatBytes(p.bytesDownloaded)} / ${formatBytes(p.totalBytes)}"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = muted
                                        )
                                        Text(
                                            text = if (currentStatus == OtaStatus.VERIFYING) {
                                                "100%"
                                            } else {
                                                "${p.percent}% · ${formatSpeed(p.speedBytesPerSec)}"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurface,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (currentStatus == OtaStatus.DOWNLOADING && p.etaSeconds >= 0L) {
                                        Text(
                                            text = formatEta(p.etaSeconds),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = muted
                                        )
                                    }
                                }
                            }

                            OtaStatus.PERMISSION_REQUIRED -> {
                                Text(
                                    text = "Android needs permission to install updates from Since. Enable “Allow from this source” and press Back — installation will resume automatically.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = muted
                                )
                            }

                            OtaStatus.ERROR -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(extraColors.overdueWash)
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                ) {
                                    Text(
                                        text = state.errorMessage ?: "Something went wrong while checking for updates.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.error
                                    )
                                }
                            }

                            OtaStatus.UP_TO_DATE -> {
                                Text(
                                    text = "Your local history and activities remain untouched on this device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = muted
                                )
                            }

                            OtaStatus.IDLE -> Unit
                        }
                    }
                }

                // Locked 52dp primary CTA with crisp vertical state swap (CLS = 0.00)
                if (state.status != OtaStatus.CHECKING) {
                    val primaryLabel = when (state.status) {
                        OtaStatus.UPDATE_AVAILABLE -> "Update now"
                        OtaStatus.DOWNLOADING -> "Cancel download"
                        OtaStatus.VERIFYING -> "Verifying…"
                        OtaStatus.PERMISSION_REQUIRED -> "Open install settings"
                        OtaStatus.READY_TO_INSTALL -> "Install update"
                        OtaStatus.UP_TO_DATE -> "Done"
                        OtaStatus.ERROR -> if (state.canRetryDownload) "Retry download" else "Try again"
                        else -> "Close"
                    }
                    val primaryEnabled = state.status != OtaStatus.VERIFYING

                    Button(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            when (state.status) {
                                OtaStatus.UPDATE_AVAILABLE -> updater.startDownload()
                                OtaStatus.DOWNLOADING -> updater.cancelDownload()
                                OtaStatus.PERMISSION_REQUIRED -> updater.openInstallPermissionSettings()
                                OtaStatus.READY_TO_INSTALL -> updater.attemptInstall()
                                OtaStatus.UP_TO_DATE -> updater.dismiss()
                                OtaStatus.ERROR -> if (state.canRetryDownload) updater.startDownload() else updater.checkForUpdates(manual = true)
                                else -> updater.dismiss()
                            }
                        },
                        enabled = primaryEnabled,
                        shape = RoundedCornerShape(SinceSpace.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.status == OtaStatus.DOWNLOADING) extraColors.elevated else colors.onSurface,
                            contentColor = if (state.status == OtaStatus.DOWNLOADING) colors.onSurface else colors.background,
                            disabledContainerColor = extraColors.elevated,
                            disabledContentColor = muted
                        ),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        AnimatedContent(
                            targetState = primaryLabel,
                            transitionSpec = {
                                if (animEnabled) {
                                    (slideInVertically(tween(SinceMotion.FEEDBACK_MS, easing = SinceMotion.EaseOut)) { it / 2 } +
                                        fadeIn(tween(SinceMotion.FEEDBACK_MS))) togetherWith
                                        (slideOutVertically(tween(SinceMotion.EXIT_MS)) { -it / 2 } +
                                            fadeOut(tween(SinceMotion.EXIT_MS)))
                                } else {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                }
                            },
                            label = "otaBtnLabel"
                        ) { label ->
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (state.status == OtaStatus.UPDATE_AVAILABLE && !isForced) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { updater.snoozeLater() },
                            modifier = Modifier.heightIn(min = SinceSpace.minTouch)
                        ) {
                            Text("Later", color = muted, maxLines = 1, softWrap = false)
                        }
                        TextButton(
                            onClick = { updater.skipVersion() },
                            modifier = Modifier.heightIn(min = SinceSpace.minTouch)
                        ) {
                            Text("Skip this version", color = muted, maxLines = 1, softWrap = false)
                        }
                    }
                } else if (state.status == OtaStatus.ERROR && !isForced) {
                    TextButton(
                        onClick = { updater.dismiss() },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = SinceSpace.minTouch)
                    ) {
                        Text("Close", color = muted, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

private fun cleanReleaseMarkdown(raw: String): String {
    return raw
        .lineSequence()
        .filterNot { line ->
            val t = line.trim()
            t.startsWith("SHA256:", ignoreCase = true) ||
                t.startsWith("SHA-256:", ignoreCase = true) ||
                t.contains("[FORCE_UPDATE]", ignoreCase = true) ||
                t.startsWith("min_supported_version:", ignoreCase = true)
        }
        .map { line ->
            line.replace(Regex("^#{1,6}\\s+"), "")
                .replace(Regex("^[-*]\\s+"), "• ")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .trimEnd()
        }
        .joinToString("\n")
        .trim()
        .ifBlank { "Performance improvements and bug fixes." }
}
