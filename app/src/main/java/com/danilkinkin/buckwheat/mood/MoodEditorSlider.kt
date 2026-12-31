package com.danilkinkin.buckwheat.mood

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.MoodKind
import kotlin.math.roundToInt

/**
 * Vertical 1..5 mood picker shown on the right edge of the editor amount area. The
 * caller owns the value; null state is represented by the neutral center position and
 * `selected=false` (slightly softer thumb), keeping automatic tagging untouched until
 * the user actually drags or taps the track.
 */
@Composable
fun MoodEditorSlider(
    score: Int?,
    selected: Boolean,
    onScoreChange: (Int) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = score != null || selected
    val displayScore = (score ?: MoodKind.NORMAL.score).coerceIn(1, 5)
    val kind = MoodKind.fromScore(displayScore) ?: MoodKind.NORMAL
    val density = LocalDensity.current
    val trackHeight = 128.dp
    val thumbSize = 36.dp
    val travelPx = with(density) { (trackHeight - thumbSize).toPx() }
    var boxHeightPx by remember { mutableFloatStateOf(1f) }
    val latestOnChange by rememberUpdatedState(onScoreChange)

    fun updateFromY(y: Float) {
        if (boxHeightPx <= 0f) return
        val fraction = (y / boxHeightPx).coerceIn(0f, 1f)
        val scoreValue = 5 - (fraction * 4f).roundToInt()
        latestOnChange(scoreValue.coerceIn(1, 5))
    }

    val moodLabel = stringResource(
        when (kind) {
            MoodKind.ANGRY -> R.string.mood_kind_angry
            MoodKind.STRESSED -> R.string.mood_kind_stressed
            MoodKind.SAD -> R.string.mood_kind_sad
            MoodKind.NORMAL -> R.string.mood_kind_normal
            MoodKind.HAPPY -> R.string.mood_kind_happy
        }
    )
    val sliderDescription = stringResource(R.string.mood_editor_slider_description, moodLabel)
    val clearDescription = stringResource(R.string.mood_editor_clear)
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Column(
        modifier = modifier.width(56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (active) moodLabel else stringResource(R.string.mood_editor_title),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(trackHeight)
                .onSizeChanged { boxHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .semantics { contentDescription = sliderDescription }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> updateFromY(offset.y) },
                        onDrag = { change, _ ->
                            change.consume()
                            updateFromY(change.position.y)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(10.dp)
                    .height((trackHeight * ((displayScore - 1) / 4f)).coerceAtLeast(10.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent.copy(alpha = if (active) 0.55f else 0.28f)),
            )
            val fraction = (5 - displayScore) / 4f
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset {
                        IntOffset(x = 0, y = (fraction * travelPx).roundToInt())
                    }
                    .size(thumbSize),
                shape = CircleShape,
                color = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                tonalElevation = if (active) 2.dp else 0.dp,
                shadowElevation = if (active) 3.dp else 1.dp,
                border = BorderStroke(
                    1.dp,
                    if (active) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = MoodPalette.emoji(kind), fontSize = 18.sp)
                }
            }
        }
        if (score != null) {
            Spacer(Modifier.height(4.dp))
            Surface(
                onClick = onClear,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.semantics { contentDescription = clearDescription },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
