package com.danilkinkin.buckwheat.base

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R

/**
 * Built-in profile pictures. Index 0 is the initials avatar; every later index is an emoji
 * glyph, so the chooser needs no image assets, storage or a photo permission.
 */
val profileAvatarGlyphs: List<String?> = listOf(
    null, "🌾", "🍞", "☕", "🛒", "🏠", "🌱", "🌙", "⭐",
)

/** Swatches offered for the avatar background. 0 keeps the Material theme colour. */
val profileBackgroundColors: List<Int> = listOf(
    0,
    0xFFCC4C08.toInt(), // buckwheat
    0xFFE0A458.toInt(), // wheat
    0xFF8A9A5B.toInt(), // moss
    0xFF2E7D6B.toInt(), // teal
    0xFF3F6BA8.toInt(), // denim
    0xFF7E5A9E.toInt(), // plum
    0xFFB0566C.toInt(), // berry
    0xFF8D6E63.toInt(), // cocoa
    0xFF546E7A.toInt(), // slate
    0xFF2B2B2B.toInt(), // charcoal
    0xFFE9DCC9.toInt(), // sand
)

/** Readable ink for an arbitrary avatar background that is not part of the Material scheme. */
internal fun profileInk(color: Color): Color =
    if (color.luminance() > 0.45f) Color(0xFF241C16) else Color(0xFFFFF7F0)

@Composable
fun ProfileAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    initialsStyle: TextStyle = MaterialTheme.typography.headlineSmall,
    avatarId: Int = 0,
    backgroundColor: Int = 0,
) {
    val trimmed = name.trim()
    val initials = remember(trimmed) {
        if (trimmed.isBlank()) "" else {
            trimmed.split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
        }
    }
    val glyph = profileAvatarGlyphs.getOrNull(avatarId)
    val fill = if (backgroundColor != 0) Color(backgroundColor) else MaterialTheme.colorScheme.primaryContainer
    val ink = if (backgroundColor != 0) profileInk(fill) else MaterialTheme.colorScheme.onPrimaryContainer
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(fill),
            contentAlignment = Alignment.Center,
        ) {
            when {
                glyph != null -> Text(
                    text = glyph,
                    color = ink,
                    style = initialsStyle.copy(
                        fontSize = with(LocalDensity.current) { (size * 0.46f).toSp() },
                    ),
                )
                trimmed.isBlank() -> Icon(
                    painter = painterResource(R.drawable.ic_person),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(size * 0.48f),
                )
                else -> Text(text = initials, style = initialsStyle, color = ink)
            }
        }
    }
}
