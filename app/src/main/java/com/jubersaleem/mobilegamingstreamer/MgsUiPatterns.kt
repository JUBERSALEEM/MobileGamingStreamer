package com.jubersaleem.mobilegamingstreamer

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.jubersaleem.mobilegamingstreamer.sceneengine.CompactUiMetrics
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import kotlin.math.roundToInt

/**
 * Global, user-controlled motion and shared ARCSTREAM-style UI primitives.
 *
 * These are UI-only: no capture clock, encoder, audio or network state is read
 * or changed by any composable in this file. Motion preferences live in app
 * private SharedPreferences and are applied to sheets, popups, cards, switches
 * and page transitions through [LocalMgsMotion].
 */

/** Pattern shown in Settings → Motion, applied to every global transition. */
enum class MgsMotionPattern(val label: String, val detail: String) {
    CALM("Calm", "Short travel · gentle fade"),
    SPRING("Spring", "Overshoot · weighty spring"),
    DEPTH("Depth", "Scale + rise · dimensional"),
    SLIDE("Slide", "Left / right page travel"),
    RISE("Rise", "Up / down page travel"),
    FADE("Fade", "Cross-fade only · no travel")
}

data class MgsMotionConfig(
    val enabled: Boolean = true,
    val pattern: MgsMotionPattern = MgsMotionPattern.CALM,
    val speed: Float = 1f
) {
    /** Global speed multiplier; disabled motion resolves to zero duration. */
    fun duration(baseMs: Int): Int =
        if (!enabled) 0 else (baseMs / speed.coerceIn(0.5f, 2f)).roundToInt().coerceAtLeast(1)
}

val LocalMgsMotion = compositionLocalOf { MgsMotionConfig() }
val LocalMgsMotionUpdater = compositionLocalOf<(MgsMotionConfig) -> Unit> { {} }

@Composable
internal fun mgsMotion(): MgsMotionConfig = LocalMgsMotion.current

@Composable
internal fun rememberMgsMotion(): MgsMotionConfig {
    val context = LocalContext.current
    var config by remember(context) { mutableStateOf(MgsMotionPrefs.load(context)) }
    return config
}

@Composable
internal fun rememberMgsMotionUpdater(): (MgsMotionConfig) -> Unit = LocalMgsMotionUpdater.current

/** Persisted motion preference, resolved once from app-private storage. */
object MgsMotionPrefs {
    private const val NAME = "mgs_motion_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PATTERN = "pattern"
    private const val KEY_SPEED = "speed"
    const val FILE_NAME = NAME

    fun load(context: Context): MgsMotionConfig = try {
        val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val patternName = prefs.getString(KEY_PATTERN, MgsMotionPattern.CALM.name)
        val pattern = MgsMotionPattern.entries.firstOrNull { it.name == patternName }
            ?: MgsMotionPattern.CALM
        val speed = prefs.getFloat(KEY_SPEED, 1f).coerceIn(0.75f, 1.5f)
        MgsMotionConfig(prefs.getBoolean(KEY_ENABLED, true), pattern, speed)
    } catch (_: Exception) {
        MgsMotionConfig()
    }

    fun save(context: Context, config: MgsMotionConfig) {
        try {
            context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, config.enabled)
                .putString(KEY_PATTERN, config.pattern.name)
                .putFloat(KEY_SPEED, config.speed.coerceIn(0.75f, 1.5f))
                .apply()
        } catch (_: Exception) {
            // Motion preference is cosmetic; storage failure must never break UI.
        }
    }
}

/** Entrance progress for any transient surface (sheet, popup, reader). */
@Composable
private fun rememberMgsEntered(config: MgsMotionConfig): Boolean {
    var entered by remember { mutableStateOf(!config.enabled) }
    LaunchedEffect(config.enabled) { entered = true }
    return entered
}

/** Pattern-aware entrance transform shared by bottom sheets and popup lists. */
internal fun Modifier.mgsSurfaceEntrance(
    entered: Boolean,
    config: MgsMotionConfig,
    direction: Int = 0
): Modifier = composed {
    val duration = config.duration(240)
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (config.enabled && config.pattern == MgsMotionPattern.SPRING) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            tween(duration, easing = FastOutSlowInEasing)
        },
        label = "mgsSurfaceEntrance"
    )
    graphicsLayer {
        val remaining = 1f - progress
        alpha = progress
        when (config.pattern) {
            MgsMotionPattern.CALM -> translationY = remaining * 28.dp.toPx()
            MgsMotionPattern.SPRING -> {
                scaleX = 0.94f + 0.06f * progress
                scaleY = 0.94f + 0.06f * progress
                translationY = remaining * 20.dp.toPx()
            }
            MgsMotionPattern.DEPTH -> {
                scaleX = 0.9f + 0.1f * progress
                scaleY = 0.9f + 0.1f * progress
                translationY = remaining * 40.dp.toPx()
            }
            MgsMotionPattern.SLIDE -> translationX = remaining * (if (direction < 0) -1f else 1f) * 48.dp.toPx()
            MgsMotionPattern.RISE -> translationY = remaining * (if (direction < 0) -1f else 1f) * 52.dp.toPx()
            MgsMotionPattern.FADE -> Unit
        }
    }
}

/** Animated expand/collapse transition for card switches and contents lists. */
@Composable
internal fun mgsExpandTransition(config: MgsMotionConfig): Pair<
    androidx.compose.animation.EnterTransition,
    androidx.compose.animation.ExitTransition
> {
    val ms = config.duration(200)
    val enter = fadeIn(tween(ms, easing = FastOutSlowInEasing)) +
        expandVertically(animationSpec = tween(ms, easing = FastOutSlowInEasing))
    val exit = fadeOut(tween(ms, easing = FastOutSlowInEasing)) +
        shrinkVertically(animationSpec = tween(ms, easing = FastOutSlowInEasing))
    return enter to exit
}

/** Compact white badge pill used beside settings rows and section counts. */
@Composable
fun MgsBadge(
    label: String,
    modifier: Modifier = Modifier,
    pigment: ClayPigment = ClayPigment.Lavender
) {
    val p = LocalMgsPalette.current
    val badgePalette = p.forPigment(pigment)
    CompositionLocalProvider(LocalMgsPalette provides badgePalette) {
        Box(
            modifier
                .heightIn(min = 22.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    if (p.isDark) badgePalette.elevated.copy(alpha = .9f)
                    else Color.White.copy(alpha = .92f)
                )
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label.uppercase(),
                color = badgePalette.text,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = .6.sp,
                maxLines = 1
            )
        }
    }
}

/** Live green ON pill shown by animated card switches. */
@Composable
fun MgsOnPill(on: Boolean, modifier: Modifier = Modifier) {
    val p = LocalMgsPalette.current
    val fill = if (on) p.success else p.inset
    val ink = if (on) (if (p.isDark) Color(0xFF062018) else Color(0xFF08301F))
        else p.muted
    Box(
        modifier
            .heightIn(min = 22.dp)
            .clip(RoundedCornerShape(50))
            .background(fill)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (on) "ON" else "OFF",
            color = ink,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = .6.sp
        )
    }
}

/** Circular 48dp three-dot overflow trigger with animated press feedback. */
@Composable
fun MgsOverflowButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = false
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) .94f else 1f,
        animationSpec = tween(CompactUiMetrics.PRESS_MS),
        label = "mgsOverflowPress"
    )
    Box(
        modifier
            .size(44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .86f))
            .border(1.dp, p.clayEdge.copy(alpha = .5f), CircleShape)
            .clickable(
                interactionSource = source,
                indication = null,
                onClickLabel = contentDescription,
                role = Role.Button
            ) { haptics.click(); onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.MoreVert,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = p.primaryInk
        )
    }
}

/** One action card inside the top-right overflow list popup. */
data class MgsMenuEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val pigment: ClayPigment = ClayPigment.Lavender,
    val badge: String? = null,
    val checked: Boolean? = null,
    val onClick: () -> Unit
)

/** Global top-right three-dot list popup: eyebrow + sculpted action pills. */
@Composable
fun MgsOverflowMenu(
    entries: List<MgsMenuEntry>,
    title: String = "ACTIONS",
    contentDescription: String = "App actions",
    modifier: Modifier = Modifier,
    direction: Int = 1
) {
    val p = LocalMgsPalette.current
    val motion = mgsMotion()
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        MgsOverflowButton(contentDescription, { open = !open }, expanded = open)
        if (open) {
            val entered = rememberMgsEntered(motion)
            Popup(
                onDismissRequest = { open = false },
                alignment = Alignment.TopEnd,
                properties = PopupProperties(focusable = true, usePlatformDefaultWidth = false)
            ) {
                Column(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(min = 250.dp, max = 320.dp)
                        .mgsSurfaceEntrance(entered, motion, direction)
                        .dismissOnLongDownSwipe { open = false }
                        .then(
                            Modifier.clayMaterial(
                                p,
                                RoundedCornerShape(28.dp),
                                if (p.isDark) p.elevated else mixColor(ClayPigment.Lavender.stops(p)[0], Color.White, .35f),
                                rank = ClayRank.Card,
                                lift = true,
                                pigment = ClayPigment.Lavender
                            )
                        )
                        .clip(RoundedCornerShape(28.dp))
                        .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .9f), RoundedCornerShape(28.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text(
                        title.uppercase(),
                        color = p.accentDeep,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    entries.forEach { entry ->
                        MgsMenuActionCard(entry) {
                            open = false
                            entry.onClick()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MgsMenuActionCard(entry: MgsMenuEntry, onClick: () -> Unit) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val cardPalette = p.forPigment(entry.pigment)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(CompactUiMetrics.PRESS_MS),
        label = "mgsMenuActionPress"
    )
    val shape = RoundedCornerShape(26.dp)
    CompositionLocalProvider(LocalMgsPalette provides cardPalette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clip(shape)
                .clayMaterial(
                    p, shape, entry.pigment.stops(p)[1],
                    rank = ClayRank.Control,
                    pigment = entry.pigment,
                    state = MgsSurfaceState(pressed = press)
                )
                .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .85f), shape)
                .clickable(
                    interactionSource = source,
                    indication = null,
                    onClickLabel = entry.title,
                    role = Role.Button
                ) { haptics.click(); onClick() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(entry.pigment.badgeFill(p))
                    .border(1.dp, entry.pigment.badgeInk(p).copy(alpha = .3f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    entry.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = entry.pigment.badgeInk(p)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(entry.title, color = cardPalette.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (entry.subtitle != null) {
                    Text(entry.subtitle, color = cardPalette.muted, fontSize = 10.sp, lineHeight = 14.sp)
                }
            }
            if (entry.checked != null) {
                MgsOnPill(entry.checked)
            } else if (entry.badge != null) {
                MgsBadge(entry.badge, pigment = entry.pigment)
            }
        }
    }
}

/**
 * ARCSTREAM-style bottom sheet with grabber, version pill, close button and
 * sticky "Done · or swipe down" action. Used by About, Legal and the section
 * reader so all document surfaces share one open/close style.
 */
@Composable
fun MgsSheet(
    onDismiss: () -> Unit,
    eyebrow: String,
    title: String,
    subtitle: String? = null,
    versionBadge: String? = null,
    doneLabel: String = "Done · or swipe down",
    pigment: ClayPigment = ClayPigment.Lavender,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    val motion = mgsMotion()
    val entered = rememberMgsEntered(motion)
    val sheetPalette = p.forPigment(pigment)
    val sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight().background(Color(0x66000000))) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() },
                        indication = null, onClick = onDismiss)
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(.94f)
                    .mgsSurfaceEntrance(entered, motion)
                    .dismissOnLongDownSwipe(onDismiss)
                    .clip(sheetShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                if (p.isDark) mixColor(p.surface, p.primary, .14f) else mixColor(pigment.stops(p)[0], Color.White, .55f),
                                if (p.isDark) p.surface else mixColor(pigment.stops(p)[0], Color.White, .25f)
                            )
                        )
                    )
                    .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .9f), sheetShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() },
                        indication = null, onClick = {})
            ) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (p.isDark) p.clayEdge else Color.White.copy(alpha = .8f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            eyebrow.uppercase(),
                            color = sheetPalette.accentDeep,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            title,
                            color = sheetPalette.text,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = 29.sp
                        )
                        if (subtitle != null) {
                            Text(
                                subtitle,
                                color = sheetPalette.muted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                    if (versionBadge != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .92f))
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                Modifier.size(6.dp).clip(CircleShape)
                                    .background(p.success)
                            )
                            Text(
                                versionBadge,
                                color = sheetPalette.text,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Box(
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .9f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Close",
                                role = Role.Button,
                                onClick = onDismiss
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, "Close", tint = sheetPalette.text, modifier = Modifier.size(19.dp))
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.compactSpace),
                    content = content
                )
                Box(
                    Modifier.fillMaxWidth()
                        .background(
                            if (p.isDark) p.surface.copy(alpha = .96f)
                            else mixColor(pigment.stops(p)[0], Color.White, .55f).copy(alpha = .96f)
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(p.primary, mixColor(p.primary, p.accent, .45f))
                                )
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = doneLabel,
                                role = Role.Button,
                                onClick = onDismiss
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = p.onPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            doneLabel,
                            color = p.onPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/** Animated card switch used for legal section open/close and disclosure rows. */
@Composable
fun MgsCardSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Expand section",
    enabled: Boolean = true
) {
    val p = LocalMgsPalette.current
    val motion = mgsMotion()
    val haptics = rememberStudioHaptics()
    val ms = motion.duration(180)
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = tween(ms, easing = FastOutSlowInEasing),
        label = "mgsCardSwitchThumb"
    )
    Box(
        modifier
            .size(width = 42.dp, height = 26.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) p.success else p.inset)
            .toggleable(
                value = checked,
                role = Role.Switch,
                enabled = enabled,
                onValueChange = { haptics.selection(); onCheckedChange(it) }
            )
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier.offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (p.isDark) p.elevated else Color.White)
        )
    }
}

/**
 * Numbered section card with an animated switch for inline open/close and a
 * READ action for the paged reader sheet. Shared by Terms and Privacy.
 */
@Composable
fun MgsAccordionCard(
    number: Int,
    title: String,
    body: String,
    expanded: Boolean,
    onExpandChange: (Boolean) -> Unit,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
    pigment: ClayPigment = ClayPigment.forCard(number - 1),
    bulletLines: Boolean = false
) {
    val p = LocalMgsPalette.current
    val motion = mgsMotion()
    val cardPalette = p.forPigment(pigment)
    val shape = RoundedCornerShape(28.dp)
    val (enter, exit) = mgsExpandTransition(motion)
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(motion.duration(180), easing = FastOutSlowInEasing),
        label = "mgsAccordionChevron"
    )
    CompositionLocalProvider(LocalMgsPalette provides cardPalette) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(shape)
                .clayMaterial(p, shape, pigment.stops(p)[1], rank = ClayRank.Card, pigment = pigment)
                .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .9f), shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        number.toString(),
                        color = cardPalette.primaryInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                Text(
                    title,
                    color = cardPalette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                MgsCardSwitch(
                    checked = expanded,
                    onCheckedChange = onExpandChange,
                    contentDescription = "Open section $number: $title"
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Read section $number: $title",
                            role = Role.Button,
                            onClick = onRead
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "READ",
                        color = cardPalette.primaryInk,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = .8.sp
                    )
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp).rotate(chevron),
                        tint = cardPalette.primaryInk
                    )
                }
            }
            AnimatedVisibility(visible = expanded, enter = enter, exit = exit) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier.size(width = 3.dp, height = 16.dp)
                            .clip(RoundedCornerShape(50))
                            .background(pigment.dot(p))
                    )
                    val lines = if (bulletLines) body.lineSequence()
                        .map { it.trim().removePrefix("•").trim() }
                        .filter { it.isNotBlank() }.toList() else listOf(body)
                    lines.forEach { line ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (bulletLines) {
                                Box(
                                    Modifier.padding(top = 7.dp).size(5.dp)
                                        .clip(CircleShape).background(cardPalette.primaryInk)
                                )
                            }
                            Text(
                                line,
                                color = cardPalette.text,
                                fontSize = 12.sp,
                                lineHeight = 18.compactLineSp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Pill row with a global animated switch (used by Motion & privacy settings). */
@Composable
fun MgsSwitchPillRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    pigment: ClayPigment = ClayPigment.Mint
) {
    val p = LocalMgsPalette.current
    val palette = p.forPigment(pigment)
    val shape = RoundedCornerShape(50)
    CompositionLocalProvider(LocalMgsPalette provides palette) {
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .clip(shape)
                .clayMaterial(p, shape, pigment.stops(p)[1], rank = ClayRank.Control, pigment = pigment)
                .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .9f), shape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (icon != null) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape)
                        .background(pigment.badgeFill(p))
                        .border(1.dp, pigment.badgeInk(p).copy(alpha = .32f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = pigment.badgeInk(p), modifier = Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = palette.muted, fontSize = 10.5.sp)
            }
            MgsOnPill(checked)
            MgsCardSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                contentDescription = title
            )
        }
    }
}

/** White inset informational row inside an About or legal sheet. */
@Composable
fun MgsInsetInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    icon: ImageVector? = null,
    pigment: ClayPigment = ClayPigment.Lavender,
    alignCenter: Boolean = true
) {
    val p = LocalMgsPalette.current
    val palette = p.forPigment(pigment)
    val shape = RoundedCornerShape(24.dp)
    CompositionLocalProvider(LocalMgsPalette provides palette) {
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(shape)
                .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .94f))
                .border(1.dp, if (p.isDark) p.clayEdge else Color.White, shape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = palette.primaryInk, modifier = Modifier.size(18.dp))
            }
            Column(
                Modifier.weight(1f),
                horizontalAlignment = if (alignCenter) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    label.uppercase(),
                    color = palette.muted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = .8.sp
                )
                Text(
                    value,
                    color = palette.text,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = if (alignCenter) TextAlign.Center else TextAlign.Start
                )
                if (caption != null) {
                    Text(caption, color = palette.muted, fontSize = 9.5.sp)
                }
            }
        }
    }
}
