package local.since

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun Symbol(image: ImageVector, label: String, onClick: () -> Unit, tint: Color = colors.onSurface) {
    IconButton(onClick = onClick, modifier = Modifier.size(SinceSpace.minTouch)) {
        Icon(image, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
fun Heading(s: String, modifier: Modifier = Modifier) {
    Text(
        text = s,
        modifier = modifier,
        style = MaterialTheme.typography.displaySmall,
        color = colors.onSurface
    )
}

@Composable
fun Meta(s: String, color: Color = muted, modifier: Modifier = Modifier) {
    Text(
        text = s,
        modifier = modifier,
        color = color,
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier, horizontalPadding: Boolean = true) {
    HorizontalDivider(
        modifier = if (horizontalPadding) modifier.then(pad) else modifier,
        thickness = SinceSpace.hairline,
        color = extraColors.divider
    )
}

/**
 * Clean sentence-case section label (zero excessive ALL CAPS eyebrow noise).
 */
@Composable
fun SectionHeader(title: String, count: Int? = null, trailing: String? = null, color: Color = muted) {
    Row(
        modifier = pad
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = color,
                style = MaterialTheme.typography.labelMedium
            )
            if (count != null) {
                Text(
                    text = "$count",
                    color = color.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        if (!trailing.isNullOrEmpty()) {
            Text(
                text = trailing,
                color = muted,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * Tactile matte-ink primary CTA:
 * - Immediate press-down GPU scale (0.975) with snappy spring release
 * - Single-line guaranteed (never wraps awkwardly)
 * - Reserves forest green strictly for time/status accents
 */
@Composable
fun PrimaryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val animEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.975f else 1f,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "primaryScale"
    )

    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(SinceSpace.controlRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.onSurface,
            contentColor = colors.background,
            disabledContainerColor = extraColors.divider,
            disabledContentColor = muted
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.15).sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun QuietButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val animEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.975f else 1f,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "quietScale"
    )

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(SinceSpace.controlRadius),
        border = BorderStroke(SinceSpace.hairline, extraColors.divider),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface)
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = (-0.1).sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun Confirm(
    title: String,
    body: String,
    action: String,
    destructive: Boolean = false,
    cancel: () -> Unit,
    accept: () -> Unit
) {
    SinceDialog(
        title = title,
        body = body,
        action = action,
        destructive = destructive,
        cancel = cancel,
        accept = accept
    )
}

@Composable
fun Header(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            IconButton(
                onClick = back,
                modifier = Modifier
                    .size(SinceSpace.minTouch)
                    .semantics { contentDescription = "Back" }
            ) {
                val ink = colors.onSurface
                Canvas(
                    Modifier
                        .size(20.dp)
                        .graphicsLayer { scaleX = if (isRtl) -1f else 1f }
                ) {
                    val u = size.minDimension / 24f
                    val sw = 1.6f * u
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(14.5f * u, 5.5f * u)
                        lineTo(8f * u, 12f * u)
                        lineTo(14.5f * u, 18.5f * u)
                    }
                    drawPath(
                        path,
                        ink,
                        style = Stroke(sw, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            actions()
        }
        Hairline(horizontalPadding = false)
    }
}

/**
 * Tactile hairline check ring button with GPU-composited swelling ring halo & spring pulse.
 * Always returns to its hollow outline state — never a persistent checked box.
 */
@Composable
fun ElapsedRingButton(
    contentDescriptionText: String,
    isOverdue: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val animEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var pulsing by remember { mutableStateOf(false) }

    LaunchedEffect(pulsing) {
        if (pulsing) {
            delay(if (animEnabled) SinceMotion.FEEDBACK_MS.toLong() + 60L else 0L)
            pulsing = false
        }
    }

    val ringColor = if (isOverdue) colors.error else colors.primary
    val duration = if (animEnabled) SinceMotion.FEEDBACK_MS else 0
    val scale by animateFloatAsState(
        targetValue = if (pressed || pulsing) 0.90f else 1f,
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "ringScale"
    )
    val haloScale by animateFloatAsState(
        targetValue = if (pulsing) 1.42f else 1f,
        animationSpec = tween(if (animEnabled) 320 else 0, easing = SinceMotion.EaseOut),
        label = "haloScale"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (pulsing) 0.24f else 0f,
        animationSpec = tween(if (animEnabled) 300 else 0, easing = SinceMotion.EaseOut),
        label = "haloAlpha"
    )
    val fillColor by animateColorAsState(
        targetValue = when {
            pulsing -> ringColor
            pressed -> ringColor.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        animationSpec = tween(duration, easing = SinceMotion.EaseOut),
        label = "ringFill"
    )
    val iconColor by animateColorAsState(
        targetValue = if (pulsing) colors.onPrimary else ringColor,
        animationSpec = tween(duration, easing = SinceMotion.EaseOut),
        label = "ringIcon"
    )

    Box(
        modifier = Modifier
            .size(SinceSpace.minTouch)
            .semantics { this.contentDescription = contentDescriptionText }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null
            ) {
                pulsing = true
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        // Outward swelling confirmation ring (GPU transform + opacity only)
        Box(
            modifier = Modifier
                .size(38.dp)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = haloAlpha
                }
                .clip(CircleShape)
                .border(1.5.dp, ringColor, CircleShape)
        )
        Box(
            modifier = Modifier
                .size(38.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(fillColor)
                .border(
                    width = 1.25.dp,
                    color = if (enabled) ringColor.copy(alpha = 0.82f) else extraColors.divider,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            val checkStrokeColor = if (enabled) iconColor else muted
            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                // Optically balanced check path slightly nudged +0.3f right inside the circle
                val p1 = Offset(w * 0.19f, h * 0.54f)
                val p2 = Offset(w * 0.43f, h * 0.77f)
                val p3 = Offset(w * 0.85f, h * 0.28f)
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                }
                drawPath(
                    path = path,
                    color = checkStrokeColor,
                    style = Stroke(
                        width = if (pulsing) 2.dp.toPx() else 1.55.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/**
 * Zero-CLS typographic filter strip with a single GPU-composited sliding underline.
 * Equal-weight label slots prevent horizontal jitter when switching tabs.
 */
@Composable
fun SegmentedFilter(
    items: List<Pair<String, Int?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val animEnabled = LocalAnimationsEnabled.current
    val slideFraction by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "filterSlide"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(pad)
    ) {
        val tabWidth = maxWidth / items.size.coerceAtLeast(1)
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, (label, count) ->
                    val isSelected = selectedIndex == index
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) colors.onSurface else muted,
                        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
                        label = "tabColor"
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = SinceSpace.minTouch)
                            .semantics { selected = isSelected }
                            .clickable(role = Role.Tab, onClick = { onSelect(index) }),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            color = textColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (count != null && count > 0) {
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = count.toString(),
                                color = if (isSelected) colors.primary else muted,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            // Single sliding GPU-composited hairline rule
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(2.dp)
                    .graphicsLayer {
                        translationX = slideFraction * tabWidth.toPx()
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(28.dp)
                        .fillMaxHeight()
                        .background(colors.onSurface)
                )
            }
        }
    }
}

/**
 * Silky spring-driven sliding segmented bar — zero layout jump, 60–120 FPS GPU transform.
 */
@Composable
fun MinimalSegmentedBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val animEnabled = LocalAnimationsEnabled.current
    val slideFraction by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "segThumb"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(SinceSpace.controlRadius))
            .background(extraColors.elevated)
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / labels.size.coerceAtLeast(1)
        // Sliding solid ink thumb
        Box(
            modifier = Modifier
                .width(segWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = slideFraction * segWidth.toPx()
                }
                .clip(RoundedCornerShape(9.dp))
                .background(colors.onSurface)
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                val active = index == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (active) colors.background else muted,
                    animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
                    label = "segText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { selected = active }
                        .clickable(
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Cotton-paper underline input with drawn focus line (zero bulky boxed borders).
 */
@Composable
fun MinimalUnderlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    focusRequester: FocusRequester? = null,
    supportingStart: String = "",
    supportingEnd: String = ""
) {
    val animEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusProgress by animateFloatAsState(
        targetValue = if (focused || isError) 1f else 0f,
        animationSpec = tween(if (animEnabled) SinceMotion.REPOSITION_MS else 0, easing = SinceMotion.EaseOut),
        label = "focusLine"
    )
    val activeLineColor = if (isError) colors.error else colors.onSurface

    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SinceSpace.minTouch)
                .padding(vertical = 10.dp),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = muted,
                    fontSize = if (singleLine && minLines == 1) 20.sp else 16.sp,
                    letterSpacing = if (singleLine && minLines == 1) (-0.3).sp else 0.sp
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                keyboardOptions = keyboardOptions,
                interactionSource = interactionSource,
                textStyle = TextStyle(
                    color = colors.onSurface,
                    fontSize = if (singleLine && minLines == 1) 20.sp else 16.sp,
                    lineHeight = if (singleLine && minLines == 1) 26.sp else 23.sp,
                    letterSpacing = if (singleLine && minLines == 1) (-0.3).sp else 0.sp,
                    fontWeight = if (singleLine && minLines == 1) FontWeight.SemiBold else FontWeight.Normal,
                    fontFeatureSettings = "tnum"
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            )
        }
        // Base hairline + GPU-composited drawn focus underline (no height/layout shift)
        Box(Modifier.fillMaxWidth().height(1.5.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(SinceSpace.hairline)
                    .align(Alignment.BottomCenter)
                    .background(extraColors.divider)
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = focusProgress }
                    .background(activeLineColor)
            )
        }
        // Reserved supporting row slot prevents vertical jumps when errors appear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 22.dp)
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = supportingStart,
                color = if (isError) colors.error else muted,
                fontSize = 12.sp
            )
            Text(
                text = supportingEnd,
                color = if (isError) colors.error else muted,
                fontSize = 12.sp,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * Flat Swiss hairline bottom navigation bar with GPU-composited sliding active dot.
 */
@Composable
fun MinimalNavBar(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    val animEnabled = LocalAnimationsEnabled.current
    val slideFraction by animateFloatAsState(
        targetValue = selectedTab.toFloat(),
        animationSpec = if (animEnabled) SinceMotion.snappySpring() else tween(0),
        label = "navDotSlide"
    )
    val destinations = listOf(
        "Home" to 0,
        "History" to 1,
        "Settings" to 2
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .navigationBarsPadding()
    ) {
        Hairline(horizontalPadding = false)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            val itemWidth = maxWidth / destinations.size
            Row(Modifier.fillMaxSize()) {
                destinations.forEach { (label, index) ->
                    val isSelected = selectedTab == index
                    val tint by animateColorAsState(
                        targetValue = if (isSelected) colors.onSurface else muted,
                        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
                        label = "navTint"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { selected = isSelected }
                            .clickable(role = Role.Tab, onClick = { onSelectTab(index) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (index) {
                            0 -> SinceIcons.Home(tint = tint, active = isSelected)
                            1 -> SinceIcons.History(tint = tint, active = isSelected)
                            else -> SinceIcons.Settings(tint = tint, active = isSelected)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            // Single sliding GPU-composited active dot indicator
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .width(itemWidth)
                    .padding(bottom = 8.dp)
                    .graphicsLayer {
                        translationX = slideFraction * itemWidth.toPx()
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(3.5.dp)
                        .clip(CircleShape)
                        .background(colors.onSurface)
                )
            }
        }
    }
}

/**
 * Precision Vernier Caliper cadence ruler for the Swiss Poster Hero and Detail specimen view.
 * Renders calibrated vertical micro-ticks along a single horizontal rule showing exact progress
 * between [lastDate] and [dueDate] relative to [today] — zero fake charts or percentage badges.
 */
@Composable
fun CadenceRule(lastDate: LocalDate, dueDate: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val spanDays = ChronoUnit.DAYS.between(lastDate, dueDate).coerceAtLeast(1L)
    val elapsedDays = ChronoUnit.DAYS.between(lastDate, today)
    val isOverdue = today.isAfter(dueDate)
    val progress = (elapsedDays.toFloat() / spanDays.toFloat()).coerceIn(0f, 1f)
    val trackColor = extraColors.divider
    val fillColor = if (isOverdue) colors.error else colors.primary
    val bgColor = colors.background
    val endTickColor = if (isOverdue) colors.error else colors.onSurface.copy(alpha = 0.55f)
    val tickCount = minOf(spanDays.toInt(), 12).coerceAtLeast(4)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            val cy = size.height * 0.56f
            // Base vernier track
            drawLine(trackColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
            // Precision vernier micro-ticks along the track
            for (i in 0..tickCount) {
                val x = size.width * (i.toFloat() / tickCount.toFloat())
                val isMajor = i == 0 || i == tickCount || (tickCount % 2 == 0 && i == tickCount / 2)
                val tickHalf = if (isMajor) 5.dp.toPx() else 2.5.dp.toPx()
                val tickColor = when {
                    i == tickCount -> endTickColor
                    x <= size.width * progress -> fillColor.copy(alpha = if (isMajor) 0.9f else 0.55f)
                    else -> trackColor
                }
                drawLine(
                    color = tickColor,
                    start = Offset(x, cy - tickHalf),
                    end = Offset(x, cy + if (isMajor) tickHalf else 1.dp.toPx()),
                    strokeWidth = if (isMajor) 1.25.dp.toPx() else 0.9.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            // Active elapsed stroke
            drawLine(fillColor, Offset(0f, cy), Offset(size.width * progress, cy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            // Start anchor (hollow ring = last completion)
            drawCircle(bgColor, radius = 3.2.dp.toPx(), center = Offset(3.2.dp.toPx(), cy))
            drawCircle(fillColor, radius = 3.dp.toPx(), center = Offset(3.2.dp.toPx(), cy), style = Stroke(1.3.dp.toPx()))
            // Today cursor dot
            val dotX = (size.width * progress).coerceIn(3.5.dp.toPx(), size.width - 3.5.dp.toPx())
            drawCircle(bgColor, radius = 5.2.dp.toPx(), center = Offset(dotX, cy))
            drawCircle(fillColor, radius = 3.8.dp.toPx(), center = Offset(dotX, cy))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = lastDate.pretty(), style = MaterialTheme.typography.bodyMedium, color = muted)
            Text(
                text = dueDate.pretty(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isOverdue) colors.error else muted
            )
        }
    }
}

/**
 * Compact Vernier Caliper micro-ruler embedded cleanly inside repeating Home index rows.
 * Single-pass Canvas, zero extra layout overhead, pure spatial cadence awareness.
 */
@Composable
fun VernierMicroRule(
    lastDate: LocalDate,
    dueDate: LocalDate,
    today: LocalDate,
    modifier: Modifier = Modifier
) {
    val spanDays = ChronoUnit.DAYS.between(lastDate, dueDate).coerceAtLeast(1L)
    val elapsedDays = ChronoUnit.DAYS.between(lastDate, today)
    val isOverdue = today.isAfter(dueDate)
    val progress = (elapsedDays.toFloat() / spanDays.toFloat()).coerceIn(0f, 1f)
    val trackColor = extraColors.divider
    val fillColor = if (isOverdue) colors.error else colors.primary
    val overdueColor = colors.error
    val bgColor = colors.background

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
    ) {
        val cy = size.height / 2f
        val endX = size.width
        // Hairline rail
        drawLine(trackColor, Offset(0f, cy), Offset(endX, cy), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
        // Quarter-interval vernier ticks
        val steps = 4
        for (i in 0..steps) {
            val x = endX * (i.toFloat() / steps.toFloat())
            val isEnd = i == 0 || i == steps
            val half = if (isEnd) 3.4.dp.toPx() else 2.dp.toPx()
            val c = when {
                i == steps && isOverdue -> overdueColor
                x <= endX * progress -> fillColor.copy(alpha = if (isEnd) 0.9f else 0.55f)
                else -> trackColor
            }
            drawLine(c, Offset(x, cy - half), Offset(x, cy + half), strokeWidth = if (isEnd) 1.2.dp.toPx() else 0.9.dp.toPx(), cap = StrokeCap.Round)
        }
        // Active elapsed span
        drawLine(fillColor, Offset(0f, cy), Offset(endX * progress, cy), strokeWidth = 1.75.dp.toPx(), cap = StrokeCap.Round)
        // Cursor node
        val dotX = (endX * progress).coerceIn(2.8.dp.toPx(), endX - 2.8.dp.toPx())
        drawCircle(bgColor, radius = 3.8.dp.toPx(), center = Offset(dotX, cy))
        drawCircle(fillColor, radius = 2.6.dp.toPx(), center = Offset(dotX, cy))
    }
}

/**
 * Quiet static architectural dial glyph for the empty Home screen.
 */
@Composable
fun DialGlyph(modifier: Modifier = Modifier) {
    val ink = colors.onSurface
    val accentInk = colors.primary
    val subtle = extraColors.divider
    val dot = colors.error
    val bg = colors.background
    Canvas(modifier = modifier.size(124.dp)) {
        val radius = size.minDimension * 0.43f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(color = subtle, radius = radius, center = center, style = Stroke(1.dp.toPx()))
        drawArc(
            color = ink,
            startAngle = -90f,
            sweepAngle = 278f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
        for (i in 0 until 12) {
            val angleRad = Math.toRadians((i * 30 - 90).toDouble())
            val isCardinal = i % 3 == 0
            val outerR = radius - 6.dp.toPx()
            val innerR = outerR - if (isCardinal) 7.dp.toPx() else 3.dp.toPx()
            drawLine(
                color = if (isCardinal) ink.copy(alpha = 0.72f) else subtle,
                start = Offset(
                    center.x + (outerR * cos(angleRad)).toFloat(),
                    center.y + (outerR * sin(angleRad)).toFloat()
                ),
                end = Offset(
                    center.x + (innerR * cos(angleRad)).toFloat(),
                    center.y + (innerR * sin(angleRad)).toFloat()
                ),
                strokeWidth = if (isCardinal) 1.3.dp.toPx() else 0.9.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        val handAngle = Math.toRadians(-38.0)
        val handLen = radius * 0.56f
        drawLine(
            color = accentInk,
            start = center,
            end = Offset(
                center.x + (handLen * cos(handAngle)).toFloat(),
                center.y + (handLen * sin(handAngle)).toFloat()
            ),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = bg, radius = 3.6.dp.toPx(), center = center)
        drawCircle(color = ink, radius = 2.dp.toPx(), center = center)
        drawCircle(color = dot, radius = 2.8.dp.toPx(), center = Offset(center.x, center.y - radius))
    }
}

/**
 * Vertical hairline axis distinguishing the true latest completion (solid dot)
 * from older/backfilled history (hollow ring).
 */
@Composable
fun TimelineMarker(isLatest: Boolean, showLineAbove: Boolean, showLineBelow: Boolean, color: Color = colors.primary) {
    val lineColor = extraColors.divider
    val bg = colors.background
    Canvas(modifier = Modifier.width(14.dp).fillMaxHeight()) {
        val cx = size.width / 2f
        val cy = 22.dp.toPx()
        val lineW = 1.dp.toPx()
        if (showLineAbove) {
            drawLine(lineColor, Offset(cx, 0f), Offset(cx, cy - 5.dp.toPx()), strokeWidth = lineW)
        }
        if (showLineBelow) {
            drawLine(lineColor, Offset(cx, cy + 5.dp.toPx()), Offset(cx, size.height), strokeWidth = lineW)
        }
        if (isLatest) {
            drawCircle(color, radius = 3.6.dp.toPx(), center = Offset(cx, cy))
        } else {
            drawCircle(bg, radius = 3.3.dp.toPx(), center = Offset(cx, cy))
            drawCircle(
                color = lineColor,
                radius = 3.3.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }
    }
}

/**
 * Real-data cadence rhythm strip plotting actual calendar-day gaps between consecutive logs.
 * Draws a hairline dashed target rule when a repeat interval exists — zero invented data.
 */
@Composable
fun IntervalRhythmStrip(
    stats: IntervalStats,
    modifier: Modifier = Modifier
) {
    val trackColor = extraColors.divider
    val onTimeColor = colors.primary
    val overColor = colors.error
    val neutralInk = colors.onSurface.copy(alpha = 0.72f)
    val targetColor = muted.copy(alpha = 0.75f)
    val target = stats.targetDays
    val avgFormatted = remember(stats.averageDays) {
        if (stats.averageDays % 1.0 == 0.0) {
            quantity(stats.averageDays.toLong(), "day")
        } else {
            String.format(java.util.Locale.getDefault(), "%.1f days", stats.averageDays)
        }
    }
    val rangeText = if (stats.minDays == stats.maxDays) {
        quantity(stats.minDays, "day")
    } else {
        "${stats.minDays}–${stats.maxDays} days"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Actual cadence",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                Text(
                    text = avgFormatted,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (target != null) "Target ${quantity(target.toLong(), "day")}" else "Range",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface
                )
            }
        }

        val maxVal = maxOf(
            stats.maxDays.toFloat(),
            (target ?: 0).toFloat(),
            1f
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    contentDescription = "Actual gap rhythm across ${stats.gapsDays.size} intervals, averaging $avgFormatted, ranging $rangeText"
                }
        ) {
            val baseY = size.height - 2.dp.toPx()
            val usableH = size.height - 8.dp.toPx()
            val count = stats.gapsDays.size
            val slotW = size.width / maxOf(count, 1)
            val barW = minOf(slotW * 0.42f, 10.dp.toPx()).coerceAtLeast(3.dp.toPx())

            // Base hairline axis
            drawLine(trackColor, Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())

            // Optional dashed target cadence line
            if (target != null && target > 0) {
                val targetY = baseY - (target.toFloat() / maxVal) * usableH
                val dash = 4.dp.toPx()
                val gap = 4.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    val endX = minOf(x + dash, size.width)
                    drawLine(targetColor, Offset(x, targetY), Offset(endX, targetY), strokeWidth = 1.dp.toPx())
                    x += dash + gap
                }
            }

            // Proportional gap stems (right-aligned oldest -> newest)
            stats.gapsDays.forEachIndexed { idx, days ->
                val cx = slotW * idx + slotW / 2f
                val h = ((days.toFloat() / maxVal) * usableH).coerceAtLeast(if (days > 0) 4.dp.toPx() else 2.dp.toPx())
                val color = when {
                    target == null -> neutralInk
                    days > target -> overColor
                    else -> onTimeColor
                }
                drawLine(
                    color = color,
                    start = Offset(cx, baseY),
                    end = Offset(cx, baseY - h),
                    strokeWidth = barW,
                    cap = StrokeCap.Round
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (stats.gapsDays.size == 1) "Last gap" else "Older",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = muted
            )
            Text(
                text = "${stats.gapsDays.size} recorded ${if (stats.gapsDays.size == 1) "gap" else "gaps"}",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = muted
            )
            Text(
                text = "Latest",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = muted
            )
        }
    }
}
