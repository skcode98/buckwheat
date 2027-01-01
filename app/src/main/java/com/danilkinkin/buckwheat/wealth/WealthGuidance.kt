package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow

@Composable
internal fun GuidedSetup(rows: List<Entry>, month: String, add: (Group) -> Unit, done: () -> Unit) {
    val bank = rows.firstOrNull { it.group == Group.ACCOUNT }
    Panel(month) {
        LinearProgressIndicator(progress = { if (bank == null) 0f else if (rows.any { it.group == Group.INVEST }) 1f else .5f },
            modifier = Modifier.fillMaxWidth())
        Text(stringResource(if (bank == null) R.string.wealth_opening_tip else R.string.wealth_holdings_tip))
        if (bank == null) {
            Button({ add(Group.ACCOUNT) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.wealth_opening)) }
        } else {
            Figure(R.string.wealth_recorded_cash, bank.balance)
            Figure(R.string.wealth_value, rows.filter { it.group == Group.INVEST }.sumOf { it.balance })
            OutlinedButton({ add(Group.INVEST) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.wealth_holding)) }
            Button(done, Modifier.fillMaxWidth()) { Text(stringResource(R.string.wealth_finish)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionSheet(rows: List<Entry>, dismiss: () -> Unit, pay: (Entry) -> Unit, add: (Group?) -> Unit) {
    var choosing by remember { mutableStateOf<Group?>(null) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val pending = rows.filter { it.group == choosing && it.unpaid > 0 }
            Text(
                stringResource(if (choosing == null) R.string.wealth_add else R.string.wealth_mark),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            )
            Text(
                stringResource(if (choosing == null) R.string.wealth_add else R.string.wealth_payments),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (choosing == null) {
                QuickActions { category ->
                    if (category in listOf(Group.LOAN, Group.INVEST) && rows.any { it.group == category && it.unpaid > 0 })
                        choosing = category
                    else add(category)
                }
            } else {
                Surface(shape = com.danilkinkin.buckwheat.ui.featureCardShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column {
                        pending.forEachIndexed { index, row ->
                            TextRow(Modifier.clickable { pay(row) }, text = row.name, iconInset = false,
                                description = row.owner.ifBlank { null }, endCaption = money(row.unpaid))
                            if (index != pending.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
                TextButton({ add(choosing) }) { Text(stringResource(R.string.wealth_add)) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun QuickActions(select: (Group?) -> Unit) {
    val choices = listOf(
        Group.INCOME to R.string.wealth_quick_income,
        Group.PERSONAL to R.string.wealth_quick_expense,
        Group.TRANSFER to R.string.wealth_quick_transfer,
        Group.INVEST to R.string.wealth_quick_invest,
        Group.LOAN to R.string.wealth_quick_emi
    )
    ActionGrid(choices.map { it.second to it.first.icon() } + (R.string.wealth_all_categories to R.drawable.ic_add)) {
        select(choices.getOrNull(it)?.first)
    }
}

@Composable
internal fun PaydayCards(rows: List<Entry>, automatic: Boolean, busy: Boolean, toggle: (Boolean) -> Unit, open: (Page) -> Unit) {
    val plan = PaydayPlan(rows)
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? android.app.Activity
    var experimentalEnabled by rememberSaveable { mutableStateOf(com.danilkinkin.buckwheat.notifications.loadExperimentalEnabled(context)) }
    val initial = remember { com.danilkinkin.buckwheat.notifications.loadReminderPrefs(context) }
    var reminderEnabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var leadDays by rememberSaveable { mutableIntStateOf(initial.leadDays) }
    var reminderHour by rememberSaveable { mutableIntStateOf(initial.hour) }
    var notifyPayments by rememberSaveable { mutableStateOf(initial.notifyPayments) }
    var notifyMonthClose by rememberSaveable { mutableStateOf(initial.notifyMonthClose) }
    var permissionGranted by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    fun saveAndSchedule(enabled: Boolean = reminderEnabled) {
        val prefs = com.danilkinkin.buckwheat.notifications.ReminderPrefs(
            enabled = enabled,
            leadDays = leadDays,
            hour = reminderHour,
            notifyPayments = notifyPayments,
            notifyMonthClose = notifyMonthClose,
        )
        com.danilkinkin.buckwheat.notifications.saveReminderPrefs(context, prefs)
        com.danilkinkin.buckwheat.notifications.scheduleWealthReminder(context, enabled && experimentalEnabled, reminderHour)
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) {
            reminderEnabled = true
            saveAndSchedule(true)
        }
    }
    fun openNotificationSettings() {
        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:" + context.packageName))
        }
        context.startActivity(intent)
    }

    Panel(stringResource(R.string.wealth_payday)) {
        val salary = plan.salary
        if (salary == null) Text(stringResource(R.string.wealth_salary_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            Text(stringResource(R.string.wealth_pay_date, salary.name, salary.due.toString()))
            Figure(R.string.wealth_before_salary, plan.beforeSalary)
            Figure(R.string.wealth_after_salary, Totals(rows).plannedLeft)
            TextButton({ open(Page.DUES) }) { Text(stringResource(R.string.wealth_payments)) }
        }
    }
    Panel(stringResource(R.string.wealth_cushion)) {
        Meter(plan.reserves, plan.threeMonths)
        Figure(R.string.wealth_target, plan.threeMonths)
        Figure(R.string.wealth_reserve, plan.reserves)
        Figure(R.string.wealth_shortfall, (plan.threeMonths - plan.reserves).coerceAtLeast(0L))
        HelpNote(R.string.wealth_cushion_help)
        TextButton({ open(Page.TOOLS) }) { Text(stringResource(R.string.wealth_tools)) }
    }
    Panel(stringResource(R.string.wealth_automatic)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wealth_all_household), Modifier.weight(1f))
            Switch(automatic, toggle, enabled = !busy)
        }
        Text(stringResource(R.string.wealth_automatic_help))
    }
    Panel(stringResource(R.string.wealth_experimental_features)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wealth_experimental_features), Modifier.weight(1f))
            Switch(experimentalEnabled, {
                experimentalEnabled = it
                com.danilkinkin.buckwheat.notifications.saveExperimentalEnabled(context, it)
                if (!it) com.danilkinkin.buckwheat.notifications.scheduleWealthReminder(context, false, reminderHour)
                else saveAndSchedule(reminderEnabled)
            })
        }
        Text(stringResource(R.string.wealth_experimental_features_help))
        if (experimentalEnabled) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wealth_reminder_enabled), Modifier.weight(1f))
                Switch(reminderEnabled, { checked ->
                    if (checked && !permissionGranted && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        reminderEnabled = checked
                        saveAndSchedule(checked)
                    }
                })
            }
            Text(stringResource(R.string.wealth_reminder_permission_rationale))
            if (!permissionGranted && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                Text(stringResource(R.string.wealth_reminder_no_notifications), color = MaterialTheme.colorScheme.error)
                TextButton({ openNotificationSettings() }) { Text(stringResource(R.string.wealth_reminder_open_settings)) }
            }
            Text(stringResource(R.string.wealth_reminder_lead_days))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.danilkinkin.buckwheat.notifications.LEAD_DAYS.forEach { option ->
                    FilterChip(selected = leadDays == option, onClick = {
                        leadDays = option
                        saveAndSchedule()
                    }, label = { Text(stringResource(R.string.wealth_reminder_days, option)) })
                }
            }
            Text(stringResource(R.string.wealth_reminder_time))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.danilkinkin.buckwheat.notifications.REMINDER_HOURS.forEach { hour ->
                    FilterChip(selected = reminderHour == hour, onClick = {
                        reminderHour = hour
                        saveAndSchedule()
                    }, label = { Text(stringResource(R.string.wealth_reminder_hour, hour)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wealth_reminder_payment_due), Modifier.weight(1f))
                Switch(notifyPayments, { notifyPayments = it; saveAndSchedule() })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wealth_reminder_month_close), Modifier.weight(1f))
                Switch(notifyMonthClose, { notifyMonthClose = it; saveAndSchedule() })
            }
        }
    }
}
