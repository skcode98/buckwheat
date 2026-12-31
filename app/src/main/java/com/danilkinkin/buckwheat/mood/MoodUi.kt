package com.danilkinkin.buckwheat.mood

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.entities.MoodKind
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.ui.featureCardShape
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import javax.inject.Inject

const val MOOD_ANALYTICS_SHEET = "moodAnalytics"

private enum class MoodRange { DAY, WEEK, MONTH, BUDGET }

@HiltViewModel
class MoodAnalyticsViewModel @Inject constructor(
    private val repository: SpendsRepository,
) : ViewModel() {
    val transactions: StateFlow<List<Transaction>> = repository.getAllSpends()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val periodStart: StateFlow<Date> = repository.getStartPeriodDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Date())
    val periodFinish: StateFlow<Date?> = repository.getFinishPeriodDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun clearMoodHistory() {
        viewModelScope.launch {
            repository.clearMoodHistory()
        }
    }
}

private fun moodLabel(kind: MoodKind): Int = when (kind) {
    MoodKind.ANGRY -> R.string.mood_kind_angry
    MoodKind.STRESSED -> R.string.mood_kind_stressed
    MoodKind.SAD -> R.string.mood_kind_sad
    MoodKind.NORMAL -> R.string.mood_kind_normal
    MoodKind.HAPPY -> R.string.mood_kind_happy
}

@Composable
private fun MoodFace(kind: MoodKind, sizeDp: Int = 44) {
    Surface(
        shape = CircleShape,
        color = MoodPalette.color(kind).copy(alpha = 0.18f),
        modifier = Modifier.size(sizeDp.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = MoodPalette.emoji(kind), fontSize = (sizeDp * 0.48f).sp)
        }
    }
}

@Composable
private fun MoodDonut(summary: MoodSummary) {
    Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(96.dp)) {
            val stroke = 13.dp.toPx()
            val inset = stroke / 2
            var start = -90f
            MoodKind.entries.forEach { kind ->
                val sweep = (summary.percentages[kind] ?: 0) / 100f * 360f
                if (sweep > 0f) {
                    drawArc(
                        color = MoodPalette.color(kind),
                        startAngle = start + 1.2f,
                        sweepAngle = (sweep - 2.4f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    start += sweep
                }
            }
        }
        Text(
            text = MoodPalette.emoji(summary.dominantMood ?: MoodKind.NORMAL),
            fontSize = 26.sp,
        )
    }
}

@Composable
private fun MoodBars(summary: MoodSummary, showCounts: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        MoodKind.entries.forEach { kind ->
            val percent = summary.percentages[kind] ?: 0
            val color = MoodPalette.color(kind)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = MoodPalette.emoji(kind), fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(moodLabel(kind)),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.width(66.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(4.dp),
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
                            .height(8.dp)
                            .background(color = color, shape = RoundedCornerShape(4.dp))
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (showCounts) "$percent%" else "$percent%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = color,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun MoodEmptyState() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MoodPalette.color(MoodKind.NORMAL).copy(alpha = 0.15f),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { Text("🙂", fontSize = 22.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = stringResource(R.string.mood_empty_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.mood_empty_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MoodCardHeader(kind: MoodKind?, sampleSize: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.mood_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = stringResource(R.string.mood_card_subtitle, sampleSize),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (kind != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MoodPalette.color(kind).copy(alpha = 0.16f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(MoodPalette.emoji(kind), fontSize = 14.sp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(moodLabel(kind)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MoodPalette.color(kind),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

// Compact analytics card. Graphical ring + emoji distribution; the whole card opens details.
@Composable
fun MoodWidgetCard(
    spends: List<Transaction>,
    startDate: Date,
    endDate: Date,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = remember(spends, startDate.time, endDate.time) {
        MoodEngine.analyze(spends, startDate.time, endDate.time)
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = featureCardShape,
    ) {
        Column(Modifier.padding(16.dp)) {
            MoodCardHeader(summary.dominantMood, summary.sampleSize)
            Spacer(Modifier.height(12.dp))
            if (summary.sampleSize == 0) {
                MoodEmptyState()
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodDonut(summary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        MoodBars(summary)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.mood_card_disclaimer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_right),
                    contentDescription = stringResource(R.string.mood_open_details),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

// Single card embedded in the Monthly report sheet. Reuses the same visual language as the
// analytics widget so the two surfaces never disagree.
@Composable
fun MonthlyMoodCard(
    spends: List<Transaction>,
    startDate: Date,
    endDate: Date,
    modifier: Modifier = Modifier,
) {
    val summary = remember(spends, startDate.time, endDate.time) {
        MoodEngine.analyze(spends, startDate.time, endDate.time)
    }
    Card(modifier = modifier.fillMaxWidth(), shape = featureCardShape) {
        Column(Modifier.padding(16.dp)) {
            MoodCardHeader(summary.dominantMood, summary.sampleSize)
            Spacer(Modifier.height(12.dp))
            if (summary.sampleSize == 0) {
                MoodEmptyState()
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodDonut(summary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) { MoodBars(summary) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.mood_card_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun situationLabel(situation: MoodSituation): Int = when (situation) {
    MoodSituation.ROUTINE -> R.string.mood_situation_routine
    MoodSituation.OUTING -> R.string.mood_situation_outing
    MoodSituation.ERRAND_FIX -> R.string.mood_situation_errand
    MoodSituation.IMPULSE_COMFORT -> R.string.mood_situation_comfort
    MoodSituation.SOCIAL -> R.string.mood_situation_social
}

@Composable
private fun MoodCalendar(summary: MoodSummary, month: LocalDate) {
    val daysByDate = remember(summary) { summary.days.associateBy { it.date } }
    val first = month.withDayOfMonth(1)
    val daysInMonth = month.lengthOfMonth()
    val leading = first.dayOfWeek.value - 1
    val cells = leading + daysInMonth
    val weeks = (cells + 6) / 7
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                Text(
                    text = first.dayOfWeek.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { weekday ->
                    val dayNumber = week * 7 + weekday - leading + 1
                    val date = if (dayNumber in 1..daysInMonth) first.withDayOfMonth(dayNumber) else null
                    val day = date?.let { daysByDate[it] }
                    val color = day?.let { MoodPalette.color(it.mood) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .background(
                                color = color?.copy(alpha = 0.20f) ?: Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date != null) {
                            if (day != null) {
                                Text(text = MoodPalette.emoji(day.mood), fontSize = 15.sp)
                            } else {
                                Text(
                                    text = dayNumber.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodClusters(summary: MoodSummary) {
    val context = LocalContext.current
    if (summary.clusters.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        summary.clusters.take(4).forEach { cluster ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MoodPalette.color(cluster.dominantMood).copy(alpha = 0.10f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MoodFace(cluster.dominantMood, 36)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(situationLabel(cluster.situation)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(
                                R.string.mood_cluster_meta,
                                cluster.transactionUids.size,
                                formatTime(context, cluster.start),
                                formatTime(context, cluster.end),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.mood_cluster_score,
                            cluster.averageScore.coerceIn(1.0, 5.0),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MoodPalette.color(cluster.dominantMood),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun formatTime(context: Context, date: Date): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        .format(LocalDateTime.ofInstant(Instant.ofEpochMilli(date.time), ZoneId.systemDefault()))
}

@Composable
fun MoodAnalyticsSheet(
    onBack: () -> Unit,
    viewModel: MoodAnalyticsViewModel = hiltViewModel(),
) {
    val scrollState = LocalBottomSheetScrollState.current
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val periodStart by viewModel.periodStart.collectAsStateWithLifecycle()
    val periodFinish by viewModel.periodFinish.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var rangeName by rememberSaveable { mutableStateOf(MoodRange.MONTH.name) }
    val range = MoodRange.valueOf(rangeName)
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    var calendarMonthText by rememberSaveable {
        mutableStateOf(today.withDayOfMonth(1).toString())
    }
    val calendarMonth = remember(calendarMonthText) { LocalDate.parse(calendarMonthText) }

    fun startOfDay(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun endOfDay(date: LocalDate): Long =
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    val monthStart = startOfDay(calendarMonth)
    val monthEnd = endOfDay(calendarMonth.withDayOfMonth(calendarMonth.lengthOfMonth()))
    val rangeStart: Long = when (range) {
        MoodRange.DAY -> startOfDay(today)
        MoodRange.WEEK -> startOfDay(today.minusDays(6))
        MoodRange.MONTH -> monthStart
        MoodRange.BUDGET -> periodStart.time.coerceAtMost(
            Instant.ofEpochMilli(periodStart.time).atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant().toEpochMilli()
        )
    }
    val rangeEnd: Long = when (range) {
        MoodRange.DAY -> endOfDay(today)
        MoodRange.WEEK -> endOfDay(today)
        MoodRange.MONTH -> monthEnd
        MoodRange.BUDGET -> periodFinish?.time ?: endOfDay(today)
    }
    val summary = remember(transactions, rangeStart, rangeEnd) {
        MoodEngine.analyze(transactions, rangeStart, rangeEnd)
    }
    val monthSummary = remember(transactions, monthStart, monthEnd) {
        MoodEngine.analyze(transactions, monthStart, monthEnd)
    }
    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = scrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.mood_details_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = navigationBarHeight),
            ) {
                Text(
                    text = stringResource(R.string.mood_details_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MoodRange.entries.forEach { item ->
                        val label = when (item) {
                            MoodRange.DAY -> R.string.mood_range_day
                            MoodRange.WEEK -> R.string.mood_range_week
                            MoodRange.MONTH -> R.string.mood_range_month
                            MoodRange.BUDGET -> R.string.mood_range_budget
                        }
                        FilterChip(
                            selected = range == item,
                            onClick = { rangeName = item.name },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(shape = featureCardShape, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        if (summary.sampleSize == 0) {
                            MoodEmptyState()
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MoodDonut(summary)
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            moodLabel(summary.dominantMood ?: MoodKind.NORMAL)
                                        ),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MoodPalette.color(summary.dominantMood ?: MoodKind.NORMAL),
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.mood_average_score,
                                            summary.averageScore,
                                            summary.sampleSize,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.mood_manual_auto_split,
                                            summary.manualCount,
                                            summary.autoCount,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            MoodBars(summary)
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.mood_calendar_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Card(shape = featureCardShape, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    calendarMonthText = calendarMonth.minusMonths(1)
                                        .withDayOfMonth(1).toString()
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = stringResource(R.string.mood_calendar_previous),
                                )
                            }
                            Text(
                                text = calendarMonth.format(
                                    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    calendarMonthText = calendarMonth.plusMonths(1)
                                        .withDayOfMonth(1).toString()
                                },
                                enabled = calendarMonth.isBefore(today.withDayOfMonth(1)),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_forward),
                                    contentDescription = stringResource(R.string.mood_calendar_next),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        MoodCalendar(monthSummary, calendarMonth)
                    }
                }
                if (summary.clusters.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.mood_patterns_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    MoodClusters(summary)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showClearDialog = true }) {
                    Text(stringResource(R.string.mood_clear_history))
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.mood_details_disclaimer),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.mood_clear_title)) },
            text = { Text(stringResource(R.string.mood_clear_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        setMoodTrackingEnabled(context, false)
                        MoodAiScheduler.cancel(context)
                        viewModel.clearMoodHistory()
                        showClearDialog = false
                    },
                ) {
                    Text(stringResource(R.string.mood_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.mood_clear_cancel))
                }
            },
        )
    }
}
