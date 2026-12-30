package com.danilkinkin.buckwheat.island

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.notifications.NotificationRoute
import com.danilkinkin.buckwheat.notifications.iconRes
import com.danilkinkin.buckwheat.ui.DynamicIslandLocation
import com.danilkinkin.buckwheat.ui.DynamicIslandShape
import com.danilkinkin.buckwheat.ui.DynamicIslandSize
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.util.Calendar
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val ISLAND_DURATION_MS = 4000L

enum class DynamicIslandTone {
    NEUTRAL,
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

data class DynamicIslandEvent(
    val sequence: Long,
    val title: String = "",
    val text: String = "",
    val tone: DynamicIslandTone = DynamicIslandTone.INFO,
    @DrawableRes val iconRes: Int = R.drawable.ic_notifications,
    val actionSheet: String? = null,
    val autoDismissMs: Long? = ISLAND_DURATION_MS,
    val dismiss: Boolean = false,
)

// In-process event bus for the top island. replay = 0 means events fired while the
// home screen is not composed (background workers) are dropped instead of popping
// up stale when the user returns.
object DynamicIslandController {
    private val sequence = AtomicLong(0L)
    private val _events = MutableSharedFlow<DynamicIslandEvent>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = _events.asSharedFlow()

    fun publish(
        title: String,
        text: String = "",
        tone: DynamicIslandTone = DynamicIslandTone.INFO,
        @DrawableRes iconRes: Int = R.drawable.ic_notifications,
        actionSheet: String? = null,
        autoDismissMs: Long? = ISLAND_DURATION_MS,
    ): DynamicIslandEvent {
        val event = DynamicIslandEvent(
            sequence = sequence.incrementAndGet(),
            title = title,
            text = text,
            tone = tone,
            iconRes = iconRes,
            actionSheet = actionSheet,
            autoDismissMs = autoDismissMs,
        )
        _events.tryEmit(event)
        return event
    }

    fun publish(
        context: Context,
        payload: NotificationRoute.Payload,
        tone: DynamicIslandTone,
        autoDismissMs: Long? = ISLAND_DURATION_MS,
    ) {
        publish(
            title = payload.title,
            text = payload.text,
            tone = tone,
            iconRes = payload.kind.iconRes(),
            actionSheet = payload.actionSheet,
            autoDismissMs = autoDismissMs,
        )
    }

    fun dismiss() {
        _events.tryEmit(
            DynamicIslandEvent(
                sequence = sequence.incrementAndGet(),
                dismiss = true,
            )
        )
    }
}

@Composable
fun DynamicIsland(
    spendsViewModel: SpendsViewModel,
    appViewModel: AppViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appearance = LocalAppearance.current
    var activeEvent by remember { mutableStateOf<DynamicIslandEvent?>(null) }
    var idleVisible by remember { mutableStateOf(true) }

    LaunchedEffect(appearance.showDynamicIsland) {
        if (!appearance.showDynamicIsland) {
            activeEvent = null
            idleVisible = false
            return@LaunchedEffect
        }
        idleVisible = true
        DynamicIslandController.events.collect { event ->
            idleVisible = false
            activeEvent = if (event.dismiss) null else event
        }
    }

    LaunchedEffect(appearance.showDynamicIsland) {
        if (!appearance.showDynamicIsland) return@LaunchedEffect
        delay(ISLAND_DURATION_MS)
        idleVisible = false
    }

    LaunchedEffect(activeEvent?.sequence) {
        val event = activeEvent ?: return@LaunchedEffect
        val dismissAfter = event.autoDismissMs ?: ISLAND_DURATION_MS
        delay(dismissAfter)
        if (activeEvent?.sequence == event.sequence) activeEvent = null
    }

    if (!appearance.showDynamicIsland) return

    val profileName by remember(context) { SettingsRepository(context) }.getProfileName()
        .collectAsStateWithLifecycle(initialValue = "")
    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val dailyBudget by spendsViewModel.dailyBudget.collectAsStateWithLifecycle()
    val spentToday by spendsViewModel.spentFromDailyBudget.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greetingRes = when (hour) {
        in 5..11 -> R.string.greeting_morning
        in 12..16 -> R.string.greeting_afternoon
        in 17..21 -> R.string.greeting_evening
        else -> R.string.greeting_night
    }
    val greeting = stringResource(greetingRes)
    val greetingText = if (profileName.isBlank()) {
        greeting
    } else {
        stringResource(R.string.greeting_with_name, greeting, profileName)
    }

    val budgetSummary = when {
        dailyBudget > BigDecimal.ZERO -> {
            val remaining = dailyBudget - spentToday
            val budgetText = numberFormat(context, budget, currency)
            if (remaining.signum() >= 0) {
                context.getString(
                    R.string.island_budget_left_today,
                    numberFormat(context, remaining, currency),
                    budgetText,
                )
            } else {
                context.getString(
                    R.string.island_budget_over_today,
                    numberFormat(context, remaining.abs(), currency),
                    budgetText,
                )
            }
        }

        budget > BigDecimal.ZERO -> context.getString(
            R.string.island_budget_total,
            numberFormat(context, budget, currency),
        )

        else -> null
    }

    val idleTitle: String?
    val idleText: String
    if (appearance.showHomeGreeting) {
        idleTitle = greetingText
        idleText = budgetSummary.orEmpty()
    } else {
        idleTitle = budgetSummary
        idleText = ""
    }

    val event = activeEvent
    val showIdle = event == null && idleVisible
    val title = event?.title ?: idleTitle.takeIf { showIdle }
    val text = event?.text ?: idleText.takeIf { showIdle }.orEmpty()
    if (title == null) return

    val tone = event?.tone ?: DynamicIslandTone.NEUTRAL
    val toneColor = when (tone) {
        DynamicIslandTone.NEUTRAL -> Color.White
        DynamicIslandTone.INFO -> Color(0xFF8AB4F8)
        DynamicIslandTone.SUCCESS -> Color(0xFF81C995)
        DynamicIslandTone.WARNING -> Color(0xFFFDD663)
        DynamicIslandTone.ERROR -> Color(0xFFF28B82)
    }
    val iconRes = event?.iconRes ?: if (appearance.showHomeGreeting) {
        if (hour in 5..21) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
    } else {
        R.drawable.ic_balance_wallet
    }
    val actionSheet = event?.actionSheet
    val clickModifier = if (actionSheet != null) {
        Modifier.clickable {
            activeEvent = null
            appViewModel.openSheet(PathState(actionSheet))
        }
    } else {
        Modifier
    }

    val maxWidth = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 280.dp
        DynamicIslandSize.DEFAULT -> 340.dp
        DynamicIslandSize.LARGE -> 420.dp
    }
    val iconBoxSize = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 24.dp
        DynamicIslandSize.DEFAULT -> 30.dp
        DynamicIslandSize.LARGE -> 36.dp
    }
    val iconSize = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 14.dp
        DynamicIslandSize.DEFAULT -> 17.dp
        DynamicIslandSize.LARGE -> 20.dp
    }
    val horizontalPadding = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 12.dp
        DynamicIslandSize.DEFAULT -> 14.dp
        DynamicIslandSize.LARGE -> 16.dp
    }
    val verticalPadding = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 5.dp
        DynamicIslandSize.DEFAULT -> 7.dp
        DynamicIslandSize.LARGE -> 9.dp
    }
    val iconGap = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> 8.dp
        DynamicIslandSize.DEFAULT -> 10.dp
        DynamicIslandSize.LARGE -> 12.dp
    }
    val titleStyle = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> MaterialTheme.typography.bodySmall
        DynamicIslandSize.DEFAULT -> MaterialTheme.typography.bodyMedium
        DynamicIslandSize.LARGE -> MaterialTheme.typography.bodyLarge
    }.copy(fontWeight = FontWeight.SemiBold)
    val bodyStyle = when (appearance.dynamicIslandSize) {
        DynamicIslandSize.SMALL -> MaterialTheme.typography.labelSmall
        DynamicIslandSize.DEFAULT -> MaterialTheme.typography.bodySmall
        DynamicIslandSize.LARGE -> MaterialTheme.typography.bodyMedium
    }
    val shape = when (appearance.dynamicIslandShape) {
        DynamicIslandShape.PILL -> RoundedCornerShape(percent = 50)
        DynamicIslandShape.ROUNDED -> RoundedCornerShape(18.dp)
        DynamicIslandShape.SQUARE -> RoundedCornerShape(6.dp)
    }
    val alignment = when (appearance.dynamicIslandLocation) {
        DynamicIslandLocation.TOP_START -> Alignment.TopStart
        DynamicIslandLocation.TOP_CENTER -> Alignment.TopCenter
        DynamicIslandLocation.TOP_END -> Alignment.TopEnd
    }
    val textMaxWidth = maxWidth - horizontalPadding * 2 - iconBoxSize - iconGap

    Box(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(top = 4.dp, start = 12.dp, end = 12.dp),
        contentAlignment = alignment,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .animateContentSize()
                .then(clickModifier),
            shape = shape,
            color = Color(0xFF0A0A0C),
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
            ) {
                Box(
                    modifier = Modifier
                        .size(iconBoxSize)
                        .clip(CircleShape)
                        .background(toneColor.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = toneColor,
                        modifier = Modifier.size(iconSize),
                    )
                }
                Spacer(Modifier.width(iconGap))
                Column(Modifier.widthIn(max = textMaxWidth)) {
                    Text(
                        text = title,
                        style = titleStyle,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (text.isNotBlank()) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = text,
                            style = bodyStyle,
                            color = Color.White.copy(alpha = 0.74f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
