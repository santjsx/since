package local.since

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Bespoke floating pill toast replacing stock Material 3 Snackbar.
 * Features:
 * - GPU-composited draining countdown hairline synchronized to exact dismiss/Undo duration
 * - Subtle status indicator dot (accent on confirmation, terracotta on error/warning)
 * - 1:1 finger-tracked swipe-down to dismiss
 * - Concentric action pill with full 48dp touch height
 */
@Composable
fun SinceToast(
    feedback: Feedback,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animEnabled = LocalAnimationsEnabled.current
    val isDark = extraColors.isDark
    val bgColor = colors.inverseSurface
    val fgColor = colors.inverseOnSurface
    val accentColor = colors.inversePrimary
    val isError = feedback.msg.startsWith("Couldn", true) ||
        feedback.msg.startsWith("Already", true) ||
        feedback.msg.startsWith("Export failed", true) ||
        feedback.msg.contains("invalid", true) ||
        feedback.msg.contains("expired", true)

    val borderStroke = if (isDark) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.14f)
    val trackColor = fgColor.copy(alpha = 0.14f)
    val barColor = if (isError) (if (isDark) SincePalette.LightOverdue else SincePalette.DarkOverdue) else accentColor

    // Smooth GPU countdown hairline drained over feedback.duration
    val progress = remember(feedback) { Animatable(1f) }
    LaunchedEffect(feedback) {
        progress.snapTo(1f)
        if (animEnabled) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = feedback.duration.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                    easing = LinearEasing
                )
            )
        }
    }

    var dragY by remember(feedback) { mutableFloatStateOf(0f) }
    val smoothDragY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "toastDrag"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .graphicsLayer { translationY = smoothDragY.coerceAtLeast(0f) }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    dragY = (dragY + delta).coerceAtLeast(0f)
                },
                onDragStopped = { velocity ->
                    if (dragY > 64f || velocity > 600f) onDismiss()
                    else dragY = 0f
                }
            )
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(SinceSpace.hairline, borderStroke, RoundedCornerShape(16.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(start = 16.dp, end = if (feedback.action.isEmpty()) 16.dp else 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(barColor)
                )
                Text(
                    text = feedback.msg,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal),
                    color = fgColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (feedback.action.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(fgColor.copy(alpha = 0.12f))
                            .clickable(onClick = onAction)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = feedback.action,
                            color = accentColor,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            // Precision draining countdown hairline (GPU scaleX only — zero layout shift)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(trackColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = progress.value
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .background(barColor)
                )
            }
        }
    }
}

/**
 * Precision 44×26dp tactile instrument toggle replacing chunky stock Material 3 Switch.
 */
@Composable
fun SinceToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val animEnabled = LocalAnimationsEnabled.current
    val view = LocalView.current
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "sinceToggle"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.onSurface else colors.background,
        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
        label = "sinceTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.background else muted,
        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
        label = "sinceThumb"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.onSurface else extraColors.divider,
        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
        label = "sinceToggleBorder"
    )

    Box(
        modifier = modifier
            .size(width = 48.dp, height = SinceSpace.minTouch)
            .clickable(
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        translationX = thumbProgress * 18.dp.toPx()
                    }
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Architectural hairline dialog replacing every stock Material 3 AlertDialog across the app.
 * Features unified concentric 22dp radius, GPU scale+fade arrival, and crisp split hairline footer.
 */
@Composable
fun SinceDialog(
    title: String,
    body: String,
    action: String,
    destructive: Boolean = false,
    cancelLabel: String? = "Cancel",
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
    cancel: () -> Unit,
    accept: () -> Unit
) {
    val view = LocalView.current
    val animEnabled = LocalAnimationsEnabled.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.96f,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "dialogScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0, easing = SinceMotion.EaseOut),
        label = "dialogAlpha"
    )

    Dialog(
        onDismissRequest = cancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .clip(RoundedCornerShape(22.dp))
                .background(extraColors.sheet)
                .border(SinceSpace.hairline, extraColors.divider, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted
                )
                if (extraContent != null) {
                    Spacer(Modifier.height(2.dp))
                    extraContent()
                }
            }
            Hairline(horizontalPadding = false)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cancelLabel != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(role = Role.Button, onClick = cancel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cancelLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = muted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        Modifier
                            .width(SinceSpace.hairline)
                            .fillMaxHeight()
                            .background(extraColors.divider)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Button) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            accept()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = action,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (destructive) colors.error else colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
