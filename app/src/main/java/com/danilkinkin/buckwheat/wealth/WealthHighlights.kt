package com.danilkinkin.buckwheat.wealth

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun BalanceText(value: Long, large: Boolean = false) {
    AnimatedContent(value, label = "Balance") { amount ->
        val label = money(amount)
        val type = MaterialTheme.typography
        Text(label, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, style = when {
            !large -> type.titleMedium
            label.length > 8 -> type.titleLarge
            else -> type.headlineLarge
        })
    }
}

@Composable
internal fun InvestmentMix(holdings: List<Entry>) {
    val ranked = holdings.filter { it.balance > 0 }.sortedByDescending { it.balance }
    if (ranked.isEmpty()) return
    val total = ranked.sumOf { it.balance }
    val slices = ranked.take(3).map {
        listOf(it.name, it.owner).filter(String::isNotBlank).joinToString(" · ") to it.balance
    }.toMutableList()
    if (ranked.size > 3) slices.add(stringResource(R.string.wealth_others) to ranked.drop(3).sumOf { it.balance })
    val scheme = MaterialTheme.colorScheme
    val palette = listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.outline)
    val percent = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }
    val compactTotal = money(total).length <= 8 && LocalDensity.current.fontScale <= 1.1f
    Panel(stringResource(R.string.wealth_mix)) {
        if (!compactTotal) Figure(R.string.wealth_value, total)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(168.dp).padding(12.dp)) {
                var start = -90f
                slices.forEachIndexed { i, (_, value) ->
                    val angle = 360f * (value.toDouble() / total).toFloat()
                    val gap = if (slices.size == 1) 0f else minOf(2f, angle / 5)
                    drawArc(palette[i], start + gap / 2, angle - gap, false, style = Stroke(20.dp.toPx()))
                    start += angle
                }
            }
            if (compactTotal) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.wealth_value), style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant)
                    BalanceText(total)
                }
            } else Icon(painterResource(R.drawable.ic_analytics), null, Modifier.size(36.dp), tint = scheme.primary)
        }
        slices.forEachIndexed { i, (name, value) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.size(12.dp).background(palette[i], CircleShape))
                Text(name, Modifier.weight(1f))
                Text(percent.format(value.toDouble() / total), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

internal fun Group.icon() = when (this) {
    Group.INCOME -> R.drawable.ic_money
    Group.HOME -> R.drawable.ic_home
    Group.PERSONAL -> R.drawable.ic_person
    Group.SAVING -> R.drawable.ic_balance_wallet
    Group.INVEST -> R.drawable.ic_analytics
    Group.INSURANCE -> R.drawable.ic_wealth_insurance
    Group.LOAN -> R.drawable.ic_payment_card
    Group.ACCOUNT -> R.drawable.ic_payment_bank
    Group.GOAL -> R.drawable.ic_star
    Group.TRANSFER -> R.drawable.ic_wealth_transfer
}

@Composable
internal fun FinancialCalendar(month: YearMonth, dates: List<CalendarEvent>, groups: Array<String>,
    event: @Composable (CalendarEvent) -> Unit) {
    if (dates.isEmpty()) return
    val byDay = dates.groupBy { it.date.dayOfMonth }
    var selected by rememberSaveable(month) { mutableIntStateOf(0) }
    val locale = Locale.getDefault()
    val first = WeekFields.of(locale).firstDayOfWeek
    val offset = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
    val scheme = MaterialTheme.colorScheme
    fun color(group: Group) = when (group) {
        Group.INCOME -> scheme.primary
        Group.INVEST, Group.SAVING -> scheme.tertiary
        Group.LOAN -> scheme.error
        else -> scheme.onSurfaceVariant
    }
    Row(Modifier.fillMaxWidth()) {
        repeat(7) { i ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { column ->
                val day = week * 7 + column - offset + 1
                val events = byDay[day].orEmpty()
                val active = selected == day && events.isNotEmpty()
                val description = if (events.isEmpty()) "" else stringResource(R.string.wealth_event_day,
                    month.atDay(day).format(DateTimeFormatter.ofPattern("d MMM")), events.size) +
                    " · " + events.joinToString { groups[it.row.group.ordinal] }
                val action = if (events.isEmpty()) Modifier else Modifier
                    .semantics { contentDescription = description; this.selected = active }
                    .clickable { selected = if (active) 0 else day }
                Box(Modifier.weight(1f).heightIn(min = 48.dp).then(action), contentAlignment = Alignment.Center) {
                    if (day in 1..month.lengthOfMonth()) Column(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp).heightIn(min = 40.dp)
                            .background(when {
                                active -> scheme.primary
                                events.isNotEmpty() -> scheme.surfaceContainerHigh
                                else -> Color.Transparent
                            }, MaterialTheme.shapes.medium),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        Text(day.toString(), color = when {
                            active -> scheme.onPrimary
                            events.isEmpty() -> scheme.onSurfaceVariant
                            else -> scheme.primary
                        },
                            style = if (events.isEmpty()) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall)
                        Row(Modifier.height(7.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.Bottom) {
                            events.map { color(it.row.group) }.distinct().forEach {
                                Spacer(Modifier.size(5.dp).background(if (active) scheme.onPrimary else it, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
    HorizontalDivider()
    if (selected in byDay) TextButton({ selected = 0 }) { Text(stringResource(R.string.wealth_all_days)) }
    (byDay[selected] ?: dates).forEach { event(it) }
}

// Settlement decrements months. Include this month only while its installment is pending.
internal val Entry.payoffMonth: YearMonth?
    get() = if (group != Group.LOAN || statementDay != 0 || months <= 0 || balance <= 0) null
        else month.plusMonths(months.toLong() - if (unpaid > 0) 1 else 0)

@Composable
internal fun DebtTimeline(loans: List<Entry>) {
    val active = loans.filter { it.balance > 0 && it.statementDay == 0 }
        .sortedWith(compareBy({ it.payoffMonth == null }, { it.payoffMonth }))
    if (active.isEmpty()) return
    val longest = active.maxOf { it.months }.coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    Panel(stringResource(R.string.wealth_schedule)) {
        active.forEach { loan ->
            Text(loan.name, style = MaterialTheme.typography.titleSmall)
            val end = loan.payoffMonth
            if (end == null) Text(stringResource(R.string.wealth_term_missing))
            else {
                Canvas(Modifier.fillMaxWidth().height(18.dp).padding(horizontal = 6.dp)) {
                    val start = Offset(0f, center.y)
                    val finish = Offset(size.width * loan.months / longest, center.y)
                    drawLine(colors.surfaceVariant, start, Offset(size.width, center.y), 5.dp.toPx(), StrokeCap.Round)
                    drawLine(colors.primary, start, finish, 5.dp.toPx(), StrokeCap.Round)
                    if (longest <= 24) repeat(loan.months) { i ->
                        drawCircle(colors.onPrimary, 1.5.dp.toPx(), Offset(size.width * i / longest, center.y))
                    }
                    drawCircle(colors.tertiary, 6.dp.toPx(), finish)
                }
                Text(stringResource(R.string.wealth_term, loan.months))
                Text(stringResource(R.string.wealth_payoff, end.format(DateTimeFormatter.ofPattern("MMM yyyy"))),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun MonthlyStory(rows: List<Entry>) {
    if (rows.isEmpty()) {
        Hint(R.string.wealth_no_data)
        return
    }
    val totals = Totals(rows)
    val worth = totals.worth.takeIf { rows.any { it.group in setOf(Group.ACCOUNT, Group.INVEST, Group.LOAN) } }
    val slides = listOf(R.string.wealth_received to totals.income,
        R.string.wealth_spent_short to totals.income - totals.left - totals.saved,
        R.string.wealth_rate to totals.saved, R.string.wealth_worth to worth)
    val icons = listOf(R.drawable.ic_money, R.drawable.ic_bill_analytics, R.drawable.ic_star, R.drawable.ic_payment_bank)
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val position = stringResource(R.string.wealth_slide, pager.currentPage + 1, slides.size)
    HorizontalPager(pager, Modifier.fillMaxWidth().semantics { contentDescription = position }, pageSpacing = 12.dp) { index ->
        val (title, amount) = slides[index]
        Surface(shape = MaterialTheme.shapes.extraLarge,
            color = if (index % 2 == 0) scheme.primaryContainer else scheme.tertiaryContainer) {
            Column(Modifier.fillMaxWidth().heightIn(min = 280.dp).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                val rate = totals.rate
                when {
                    index == 0 -> WalletArt()
                    index == 2 && rate != null -> SavingsRing(rate)
                    else -> StoryBadge(icons[index])
                }
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (amount == null) Text(stringResource(R.string.wealth_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    BalanceText(amount, large = true)
                    if (index == 1) Meter(amount, totals.income)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.wealth_prev_slide))
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(slides.size) { page ->
                val current = page == pager.currentPage
                Spacer(Modifier.size(if (current) 24.dp else 8.dp, 8.dp)
                    .background(if (current) scheme.primary else scheme.outlineVariant, CircleShape))
            }
        }
        IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < slides.lastIndex) {
            Icon(painterResource(R.drawable.ic_arrow_forward), stringResource(R.string.wealth_next_slide))
        }
    }
}

@Composable
private fun StoryBadge(icon: Int) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(132.dp, 88.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val unit = size.height / 88
            drawCircle(scheme.surface, 42 * unit)
            drawCircle(scheme.primary, 10 * unit, center + Offset(36 * unit, -25 * unit))
            drawCircle(scheme.tertiary, 6 * unit, center + Offset(-41 * unit, 20 * unit))
            drawCircle(scheme.secondary, 3 * unit, center + Offset(-54 * unit, 6 * unit))
        }
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = scheme.primary)
    }
}

@Composable
internal fun GoalArt(name: String) {
    val colors = MaterialTheme.colorScheme
    val goal = name.lowercase()
    Canvas(Modifier.fillMaxWidth().height(80.dp)) {
        val unit = size.height / 80
        fun p(x: Int, y: Int) = Offset(center.x + x * unit, y * unit)
        fun line(x: Int, y: Int, a: Int, b: Int, width: Int, color: Color = colors.primary) =
            drawLine(color, p(x, y), p(a, b), width * unit, StrokeCap.Round)
        fun dot(x: Int, y: Int, r: Int, color: Color) = drawCircle(color, r * unit, p(x, y))
        dot(0, 40, 39, colors.primaryContainer)
        dot(31, 20, 12, colors.tertiary)
        line(-54, 66, 54, 66, 4, colors.outline)
        when {
            listOf("house", "home", "flat", "apartment").any(goal::contains) -> {
                drawRect(colors.primary, p(-24, 32), Size(48 * unit, 32 * unit))
                line(-32, 36, 0, 12, 8)
                line(0, 12, 32, 36, 8)
                line(0, 26, 0, 36, 18)
                line(0, 50, 0, 61, 11, colors.onPrimary)
            }
            listOf("car", "vehicle", "auto").any(goal::contains) -> {
                line(-28, 42, -14, 23, 7)
                line(-14, 23, 12, 23, 7)
                line(12, 23, 26, 42, 7)
                drawRoundRect(colors.primary, p(-41, 37), Size(82 * unit, 20 * unit), CornerRadius(8 * unit))
                for (x in listOf(-24, 24)) {
                    dot(x, 56, 10, colors.onSurface)
                    dot(x, 56, 4, colors.surface)
                }
            }
            listOf("travel", "trip", "holiday", "vacation", "flight").any(goal::contains) -> {
                line(-36, 54, 40, 19, 10)
                line(-33, 52, -45, 39, 7)
                line(9, 34, -22, 16, 8)
                line(9, 34, 0, 61, 8)
            }
            goal.contains("retire") || goal.contains("pension") -> {
                line(-24, 62, -16, 24, 6)
                for (x in listOf(-42, -32, 0, 10)) line(-16, 24, x, if (x == 0 || x == -32) 12 else 34, 7)
                line(3, 44, 30, 60, 6, colors.tertiary)
                line(30, 60, 46, 46, 6, colors.tertiary)
            }
            else -> {
                dot(0, 39, 28, colors.primary)
                dot(0, 39, 20, colors.onPrimary)
                dot(0, 39, 11, colors.primary)
                line(0, 39, 32, 12, 4, colors.tertiary)
            }
        }
    }
}
