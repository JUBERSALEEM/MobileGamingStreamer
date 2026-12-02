package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Platform brand colours. Kept separate from the plate palette because a brand mark has to stay
 * recognisable on every one of the six plates.
 */
object PlatformBrand {
    val YouTube = Color(0xFFFF0033)
    val Twitch = Color(0xFF9146FF)
    val TikTok = Color(0xFF010101)
    val Kick = Color(0xFF53FC18)
    val Facebook = Color(0xFF1877F2)
    val Instagram = Color(0xFFE1306C)
    val FacebookGaming = Color(0xFF0866FF)
    val Rumble = Color(0xFF85C742)
    val Trovo = Color(0xFF12BE6D)
    val X = Color(0xFF0F1419)
    val LinkedIn = Color(0xFF0A66C2)
    val Dailymotion = Color(0xFF00AAFF)
    val Custom = Color(0xFF0EA5E9)
}

/**
 * A real platform brand mark, drawn geometrically.
 *
 * The previous destination rows showed letter tiles ("YT", "TW", "K"), which read as placeholders
 * rather than as the platform. These are actual glyph shapes drawn with Canvas primitives, so they
 * stay crisp at any size and need no bundled image assets.
 *
 * Unknown / user-added RTMP destinations fall back to a signal-tower mark.
 */
@Composable
fun PlatformMark(
    platformId: String,
    size: Dp = 22.dp,
    tint: Color? = null,
    onDarkBackground: Boolean = false
) {
    val brand = tint ?: when (platformId.lowercase()) {
        "youtube" -> PlatformBrand.YouTube
        "twitch" -> PlatformBrand.Twitch
        "tiktok" -> if (onDarkBackground) Color.White else PlatformBrand.TikTok
        "kick" -> PlatformBrand.Kick
        "facebook" -> PlatformBrand.Facebook
        "instagram" -> PlatformBrand.Instagram
        "facebook_gaming", "facebookgaming" -> PlatformBrand.FacebookGaming
        "youtube_rtmp" -> PlatformBrand.YouTube
        "rumble" -> PlatformBrand.Rumble
        "trovo" -> PlatformBrand.Trovo
        "x", "twitter" -> if (onDarkBackground) Color.White else PlatformBrand.X
        "linkedin" -> PlatformBrand.LinkedIn
        "dailymotion" -> PlatformBrand.Dailymotion
        else -> PlatformBrand.Custom
    }

    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val ink = if (onDarkBackground && platformId.lowercase() == "tiktok") Color.White else brand

        when (platformId.lowercase()) {
            "youtube" -> {
                // Rounded superellipse body + play triangle.
                drawRoundRect(
                    color = ink,
                    size = Size(w, h * 0.72f),
                    topLeft = Offset(0f, h * 0.14f),
                    cornerRadius = CornerRadius(h * 0.22f, h * 0.22f)
                )
                val tri = Path().apply {
                    moveTo(w * 0.40f, h * 0.34f)
                    lineTo(w * 0.66f, h * 0.50f)
                    lineTo(w * 0.40f, h * 0.66f)
                    close()
                }
                drawPath(tri, Color.White)
            }

            "twitch" -> {
                // Speech-bubble outline with the notch, plus two chat bars.
                val body = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w * 0.78f, 0f)
                    lineTo(w, h * 0.22f)
                    lineTo(w, h * 0.72f)
                    lineTo(w * 0.70f, h * 0.72f)
                    lineTo(w * 0.70f, h)
                    lineTo(w * 0.48f, h * 0.72f)
                    lineTo(0f, h * 0.72f)
                    close()
                }
                drawPath(body, ink)
                drawRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.28f, h * 0.20f),
                    size = Size(w * 0.10f, h * 0.32f)
                )
                drawRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.54f, h * 0.20f),
                    size = Size(w * 0.10f, h * 0.32f)
                )
            }

            "tiktok" -> {
                // Note stem with the offset quaver head and the cyan/red split shadow.
                drawCircle(
                    color = Color(0xFF25F4EE),
                    radius = w * 0.19f,
                    center = Offset(w * 0.30f, h * 0.76f)
                )
                drawCircle(
                    color = Color(0xFFFE2C55),
                    radius = w * 0.19f,
                    center = Offset(w * 0.36f, h * 0.70f)
                )
                drawCircle(
                    color = if (onDarkBackground) Color.White else Color.Black,
                    radius = w * 0.17f,
                    center = Offset(w * 0.33f, h * 0.73f)
                )
                drawRect(
                    color = if (onDarkBackground) Color.White else Color.Black,
                    topLeft = Offset(w * 0.47f, h * 0.16f),
                    size = Size(w * 0.13f, h * 0.62f)
                )
                drawRoundRect(
                    color = if (onDarkBackground) Color.White else Color.Black,
                    topLeft = Offset(w * 0.47f, h * 0.10f),
                    size = Size(w * 0.34f, h * 0.16f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
            }

            "kick" -> {
                // Blocky K: vertical stem + two diagonals.
                drawRoundRect(
                    color = ink,
                    topLeft = Offset(w * 0.12f, h * 0.10f),
                    size = Size(w * 0.20f, h * 0.80f),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
                )
                val upper = Path().apply {
                    moveTo(w * 0.38f, h * 0.46f)
                    lineTo(w * 0.66f, h * 0.10f)
                    lineTo(w * 0.90f, h * 0.10f)
                    lineTo(w * 0.56f, h * 0.52f)
                    close()
                }
                val lower = Path().apply {
                    moveTo(w * 0.38f, h * 0.54f)
                    lineTo(w * 0.58f, h * 0.50f)
                    lineTo(w * 0.90f, h * 0.90f)
                    lineTo(w * 0.64f, h * 0.90f)
                    close()
                }
                drawPath(upper, ink)
                drawPath(lower, ink)
            }

            "facebook" -> {
                drawCircle(color = ink, radius = w / 2f, center = Offset(w / 2f, h / 2f))
                val f = Path().apply {
                    moveTo(w * 0.56f, h * 0.82f)
                    lineTo(w * 0.56f, h * 0.50f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.44f, h * 0.38f)
                    lineTo(w * 0.56f, h * 0.38f)
                    lineTo(w * 0.56f, h * 0.30f)
                    quadraticBezierTo(w * 0.56f, h * 0.18f, w * 0.70f, h * 0.18f)
                    lineTo(w * 0.78f, h * 0.18f)
                    lineTo(w * 0.78f, h * 0.30f)
                    lineTo(w * 0.72f, h * 0.30f)
                    quadraticBezierTo(w * 0.68f, h * 0.30f, w * 0.68f, h * 0.34f)
                    lineTo(w * 0.68f, h * 0.38f)
                    lineTo(w * 0.80f, h * 0.38f)
                    lineTo(w * 0.78f, h * 0.50f)
                    lineTo(w * 0.68f, h * 0.50f)
                    lineTo(w * 0.68f, h * 0.82f)
                    close()
                }
                drawPath(f, Color.White)
            }

            "instagram" -> {
                // Rounded square outline, lens circle, and the flash dot.
                drawRoundRect(
                    color = ink,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w * 0.30f, w * 0.30f),
                    style = Stroke(width = w * 0.11f)
                )
                drawCircle(
                    color = ink,
                    radius = w * 0.22f,
                    center = Offset(w / 2f, h / 2f),
                    style = Stroke(width = w * 0.10f)
                )
                drawCircle(
                    color = ink,
                    radius = w * 0.055f,
                    center = Offset(w * 0.76f, h * 0.24f)
                )
            }

            "rumble" -> {
                // Green disc with a forward chevron: Rumble's play-forward mark.
                drawCircle(color = ink, radius = w / 2f, center = Offset(w / 2f, h / 2f))
                val chevron = Path().apply {
                    moveTo(w * 0.34f, h * 0.26f)
                    lineTo(w * 0.62f, h * 0.50f)
                    lineTo(w * 0.34f, h * 0.74f)
                    lineTo(w * 0.34f, h * 0.60f)
                    lineTo(w * 0.46f, h * 0.50f)
                    lineTo(w * 0.34f, h * 0.40f)
                    close()
                }
                drawPath(chevron, Color.White)
            }

            "trovo" -> {
                // Hexagon outline with a filled triangle: Trovo's badge.
                val hex = Path().apply {
                    moveTo(w * 0.50f, h * 0.04f)
                    lineTo(w * 0.92f, h * 0.27f)
                    lineTo(w * 0.92f, h * 0.73f)
                    lineTo(w * 0.50f, h * 0.96f)
                    lineTo(w * 0.08f, h * 0.73f)
                    lineTo(w * 0.08f, h * 0.27f)
                    close()
                }
                drawPath(hex, ink, style = Stroke(width = w * 0.11f))
                val tri = Path().apply {
                    moveTo(w * 0.42f, h * 0.35f)
                    lineTo(w * 0.66f, h * 0.50f)
                    lineTo(w * 0.42f, h * 0.65f)
                    close()
                }
                drawPath(tri, ink)
            }

            "x", "twitter" -> {
                // Two crossing strokes: the X mark.
                drawLine(
                    color = ink,
                    start = Offset(w * 0.12f, h * 0.08f),
                    end = Offset(w * 0.88f, h * 0.92f),
                    strokeWidth = w * 0.16f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = ink,
                    start = Offset(w * 0.88f, h * 0.08f),
                    end = Offset(w * 0.12f, h * 0.92f),
                    strokeWidth = w * 0.16f,
                    cap = StrokeCap.Round
                )
            }

            "linkedin" -> {
                // Rounded square with the "in" bar and dot.
                drawRoundRect(
                    color = ink,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w * 0.18f, w * 0.18f)
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.24f, h * 0.42f),
                    size = Size(w * 0.12f, h * 0.36f),
                    cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
                )
                drawCircle(color = Color.White, radius = w * 0.075f, center = Offset(w * 0.30f, h * 0.29f))
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.44f, h * 0.42f),
                    size = Size(w * 0.12f, h * 0.36f),
                    cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
                )
                drawCircle(
                    color = Color.White,
                    radius = w * 0.16f,
                    center = Offset(w * 0.68f, h * 0.62f)
                )
                drawRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.60f, h * 0.60f),
                    size = Size(w * 0.24f, h * 0.18f)
                )
            }

            "dailymotion" -> {
                // Blue disc with a white 'd' (stem + bowl).
                drawCircle(color = ink, radius = w / 2f, center = Offset(w / 2f, h / 2f))
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.60f, h * 0.18f),
                    size = Size(w * 0.13f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
                drawCircle(color = Color.White, radius = w * 0.19f, center = Offset(w * 0.42f, h * 0.60f))
                drawCircle(color = ink, radius = w * 0.08f, center = Offset(w * 0.42f, h * 0.60f))
            }

            else -> {
                // Custom RTMP: broadcast tower.
                drawCircle(color = ink, radius = w * 0.10f, center = Offset(w / 2f, h * 0.72f))
                drawArc(
                    color = ink,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.34f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = Stroke(width = w * 0.10f)
                )
                drawArc(
                    color = ink,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.02f, h * 0.18f),
                    size = Size(w * 0.96f, h * 0.96f),
                    style = Stroke(width = w * 0.09f)
                )
            }
        }
    }
}

/**
 * Platform mark inside a circular well, sized for a pill row.
 */
@Composable
fun PlatformMarkTile(
    platformId: String,
    size: Dp = 38.dp,
    background: Color,
    onDarkBackground: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        PlatformMark(
            platformId = platformId,
            size = size * 0.46f,
            onDarkBackground = onDarkBackground
        )
    }
}

/**
 * Plain letter fallback, kept only for text-only affordances (never for a platform row).
 */
@Composable
fun LetterMark(text: String, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 11.compactSp,
            fontWeight = FontWeight.ExtraBold,
            color = tint
        )
    }
}

/**
 * Resolves the platform id used for a brand mark.
 *
 * User-added destinations are stored with an id like `custom_3`, so those resolve to the generic
 * broadcast-tower mark; the preset ids resolve to their own brand.
 */
fun platformMarkId(destinationId: String): String = destinationId.lowercase()
