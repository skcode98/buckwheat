package com.danilkinkin.buckwheat.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.RecurringAutoApplyMode
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.RecurringEndMode
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.history.SwipeActions
import com.danilkinkin.buckwheat.history.SwipeActionsConfig
import com.danilkinkin.buckwheat.util.parsePositiveMoney
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val RECURRING_PAYMENTS_SHEET = "recurringPayments"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun RecurringPaymentsSheet(
    viewModel: RecurringPaymentsViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    suggestedAmount: BigDecimal? = null,
    suggestedComment: String? = null,
    suggestedDay: Int? = null,
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val autoApplyMode by viewModel.autoApplyMode.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var showCreateForm by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf(suggestedAmount?.toPlainString() ?: "") }
    var commentText by remember { mutableStateOf(suggestedComment ?: "") }
    var dayText by remember { mutableStateOf(suggestedDay?.toString() ?: "") }
    var createCadence by remember { mutableStateOf<RecurringCadence>(RecurringCadence.Monthly) }
    var editingTemplate by remember { mutableStateOf<RecurringTemplate?>(null) }
    var editAmountText by remember { mutableStateOf("") }
    var editCommentText by remember { mutableStateOf("") }
    var editDayText by remember { mutableStateOf("") }
    var editEndMode by remember { mutableStateOf(RecurringEndMode.NEVER) }
    var editEndDateText by remember { mutableStateOf("") }
    var editRemainingCountText by remember { mutableStateOf("") }

    fun submitTemplate() {
        val amount = parsePositiveMoney(amountText)
        // Day-of-month only matters for monthly; other cadences anchor on today.
        val day = if (createCadence is RecurringCadence.Monthly) {
            dayText.toIntOrNull()
        } else {
            LocalDate.now().dayOfMonth
        }
        if (amount != null && day != null && day in 1..31 && commentText.isNotBlank()) {
            viewModel.addTemplate(amount, commentText, day, createCadence)
            amountText = ""
            commentText = ""
            dayText = ""
            createCadence = RecurringCadence.Monthly
            showCreateForm = false
        }
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.recurring_payments_title))

            Text(
                text = stringResource(R.string.swipe_edit_delete_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (templates.any { it.isEffectivelyActive }) {
                    item(key = "calendar") { SubscriptionCalendar(templates, currency) }
                }
                item(key = "reminders") { SubscriptionReminders() }
                // Auto-apply section
                item {
                    Surface(
                        shape = featureCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.recurring_auto_apply_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.recurring_auto_apply_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RecurringAutoApplyMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = autoApplyMode == mode,
                                        onClick = { viewModel.setAutoApplyMode(mode) },
                                        label = {
                                            Text(
                                                stringResource(
                                                    when (mode) {
                                                        RecurringAutoApplyMode.OFF ->
                                                            R.string.recurring_auto_apply_off
                                                        RecurringAutoApplyMode.ASK ->
                                                            R.string.recurring_auto_apply_ask
                                                        RecurringAutoApplyMode.SILENT ->
                                                            R.string.recurring_auto_apply_silent
                                                    }
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (suggestions.isNotEmpty()) {
                    item(key = "suggestions_header") {
                        Text(
                            text = stringResource(R.string.recurring_suggestions_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(suggestions, key = { "suggestion-" + it.comment }) { suggestion ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = featureCardShape,
                            colors = featureCardColors(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = suggestion.comment,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = numberFormat(context, suggestion.amount, currency),
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                                Text(
                                    text = listOf(
                                        cadenceLabel(suggestion.cadence),
                                        stringResource(R.string.recurring_suggestion_occurrences, suggestion.occurrences),
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (suggestion.monthlyCost.compareTo(suggestion.amount) != 0) {
                                    Text(
                                        stringResource(
                                            R.string.recurring_monthly_cost,
                                            numberFormat(context, suggestion.monthlyCost, currency),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                Text(
                                    nextChargeText(context, suggestion.nextDate, LocalDate.now()),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (suggestion.isOverdue) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary,
                                )
                                TextButton(
                                    modifier = Modifier.align(Alignment.End),
                                    onClick = {
                                        viewModel.addTemplate(
                                            amount = suggestion.amount,
                                            comment = suggestion.comment,
                                            dayOfMonth = suggestion.dayOfMonth
                                                ?: suggestion.nextDate.dayOfMonth,
                                            cadence = suggestion.cadence,
                                            anchorDate = suggestion.nextDate,
                                        )
                                    },
                                ) {
                                    Text(stringResource(R.string.recurring_suggestion_add))
                                }
                            }
                        }
                    }
                }

                // Recurring payment cards
                if (templates.isEmpty() && !showCreateForm) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_autorenew),
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.recurring_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }

                val today = LocalDate.now()
                val schedule = templates.groupBy { if (it.enabled) it.resolvedNextPaymentDate(today) else null }
                schedule.keys.sortedWith(nullsLast()).forEach { date ->
                    item(key = "due:$date") {
                        Text(
                            text = if (date == null) stringResource(R.string.timeline_paused) else
                                stringResource(R.string.timeline_due, date.format(
                                    java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM),
                                )),
                            modifier = Modifier.padding(vertical = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (date != null && date < today) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(schedule.getValue(date), key = { it.id }) { template ->
                        SwipeActions(
                            startActionsConfig = SwipeActionsConfig(
                                threshold = 0.4f,
                                background = MaterialTheme.colorScheme.tertiaryContainer,
                                backgroundActive = MaterialTheme.colorScheme.tertiary,
                                iconTint = MaterialTheme.colorScheme.onTertiary,
                                icon = painterResource(R.drawable.ic_edit),
                                stayDismissed = false,
                                onDismiss = {
                                    editingTemplate = template
                                    editAmountText = template.amount.toPlainString()
                                    editCommentText = template.comment
                                    editDayText = template.dayOfMonth.toString()
                                    editEndMode = template.endMode
                                    editEndDateText = template.endDate?.let { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(it) } ?: ""
                                    editRemainingCountText = template.remainingCount?.toString() ?: ""
                                },
                            ),
                            endActionsConfig = SwipeActionsConfig(
                                threshold = 0.4f,
                                background = MaterialTheme.colorScheme.errorContainer,
                                backgroundActive = MaterialTheme.colorScheme.error,
                                iconTint = MaterialTheme.colorScheme.onError,
                                icon = painterResource(R.drawable.ic_delete_forever),
                                stayDismissed = true,
                                onDismiss = { viewModel.deleteTemplate(template.id) },
                            ),
                            modifier = Modifier.animateItem(),
                        ) { state ->
                            RecurringPaymentCard(
                                template = template,
                                currency = currency,
                                onToggle = { viewModel.toggleEnabled(template) },
                                state = state,
                            )
                        }
                    }
                }

                // Create new payment
                item(key = "add_button") {
                    AnimatedVisibility(
                        visible = !showCreateForm,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Card(
                            onClick = { showCreateForm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = featureCardShape,
                            colors = featureCardColors(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 80.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.recurring_add_new),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "create_form") {
                    AnimatedVisibility(
                        visible = showCreateForm,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        CreatePaymentCard(
                            amountText = amountText,
                            commentText = commentText,
                            dayText = dayText,
                            cadence = createCadence,
                            onAmountChange = { amountText = it },
                            onCommentChange = { commentText = it },
                            onDayChange = { dayText = it.filter { c -> c.isDigit() }.take(2) },
                            onCadenceChange = { createCadence = it },
                            onSubmit = { submitTemplate() },
                            onCancel = {
                                showCreateForm = false
                                amountText = ""
                                commentText = ""
                                dayText = ""
                                createCadence = RecurringCadence.Monthly
                            },
                        )
                    }
                }
            }
        }
    }

    editingTemplate?.let { template ->
        ImeAwareAlertDialog(
            onDismissRequest = { editingTemplate = null },
            title = { Text(stringResource(R.string.history_actions_edit), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = editAmountText,
                            isError = editAmountText.isNotBlank() && parsePositiveMoney(editAmountText) == null,
                            onValueChange = { editAmountText = it },
                            modifier = Modifier.weight(1f),
                            label = { Text(stringResource(R.string.recurring_amount_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = editDayText,
                            isError = editDayText.isNotEmpty() && (editDayText.toIntOrNull() ?: 0) !in 1..31,
                            onValueChange = { editDayText = it.filter { c -> c.isDigit() }.take(2) },
                            modifier = Modifier.width(72.dp),
                            label = { Text(stringResource(R.string.recurring_day_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = editCommentText,
                        onValueChange = { editCommentText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.recurring_comment_hint)) },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.recurring_end_mode), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(RecurringEndMode.NEVER, RecurringEndMode.UNTIL_DATE, RecurringEndMode.AFTER_COUNT).forEach { mode ->
                            FilterChip(
                                selected = editEndMode == mode,
                                onClick = { editEndMode = mode },
                                label = {
                                    Text(
                                        when (mode) {
                                            RecurringEndMode.NEVER -> stringResource(R.string.recurring_end_never)
                                            RecurringEndMode.UNTIL_DATE -> stringResource(R.string.recurring_end_until)
                                            RecurringEndMode.AFTER_COUNT -> stringResource(R.string.recurring_end_after)
                                        }
                                    )
                                },
                            )
                        }
                    }
                    if (editEndMode == RecurringEndMode.UNTIL_DATE) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = editEndDateText,
                            onValueChange = { editEndDateText = it.filter { c -> c.isDigit() || c == '-' }.take(10) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.recurring_end_date_hint)) },
                            singleLine = true,
                        )
                    }
                    if (editEndMode == RecurringEndMode.AFTER_COUNT) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = editRemainingCountText,
                            onValueChange = { editRemainingCountText = it.filter { c -> c.isDigit() }.take(4) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.recurring_end_count_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val amount = parsePositiveMoney(editAmountText)
                        val day = editDayText.toIntOrNull()
                        val endDateLocal = if (editEndMode == RecurringEndMode.UNTIL_DATE) runCatching {
                            java.time.LocalDate.parse(editEndDateText.trim())
                        }.getOrNull() else null
                        val remainingCount = if (editEndMode == RecurringEndMode.AFTER_COUNT) editRemainingCountText.trim().toIntOrNull()?.takeIf { it > 0 } else null
                        val endValid = when (editEndMode) {
                            RecurringEndMode.NEVER -> true
                            RecurringEndMode.UNTIL_DATE -> endDateLocal != null
                            RecurringEndMode.AFTER_COUNT -> remainingCount != null
                        }
                        if (amount != null && amount > BigDecimal.ZERO &&
                            day != null && day in 1..31 &&
                            editCommentText.isNotBlank() && endValid
                        ) {
                            viewModel.updateTemplate(
                                template = template,
                                amount = amount,
                                comment = editCommentText,
                                dayOfMonth = day,
                                endMode = editEndMode,
                                endDate = endDateLocal,
                                remainingCount = remainingCount,
                            )
                            editingTemplate = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTemplate = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun RecurringPaymentCard(
    template: RecurringTemplate,
    currency: ExtendCurrency,
    onToggle: () -> Unit,
    state: SwipeToDismissBoxState,
) {
    val context = LocalContext.current
    val alpha = if (template.enabled) 1f else 0.5f
    val today = LocalDate.now()
    val cadence = template.cadenceSpec
    val nextDate = template.resolvedNextPaymentDate(today)
    val overdue = nextDate.isBefore(today)
    val monthlyCost = cadence.monthlyEquivalent(template.amount)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha),
        shape = swipeAnimatedCardShape(state),
        colors = featureCardColors(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Day badge
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = template.dayOfMonth.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            // Details
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = template.comment,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = numberFormat(context, template.amount, currency),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        cadenceLabel(cadence),
                        if (cadence !is RecurringCadence.Monthly) {
                            stringResource(
                                R.string.recurring_monthly_cost,
                                numberFormat(context, monthlyCost, currency),
                            )
                        } else {
                            null
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = nextChargeText(context, nextDate, today),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overdue) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (template.state == RecurringTemplateState.HIDDEN) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.recurring_state_hidden),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Toggle
            Switch(
                checked = template.enabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun CreatePaymentCard(
    amountText: String,
    commentText: String,
    dayText: String,
    cadence: RecurringCadence,
    onAmountChange: (String) -> Unit,
    onCommentChange: (String) -> Unit,
    onDayChange: (String) -> Unit,
    onCadenceChange: (RecurringCadence) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = amountText,
                    isError = amountText.isNotBlank() && parsePositiveMoney(amountText) == null,
                    onValueChange = onAmountChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.recurring_amount_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )
                if (cadence is RecurringCadence.Monthly) {
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = dayText,
                        isError = dayText.isNotEmpty() && (dayText.toIntOrNull() ?: 0) !in 1..31,
                        onValueChange = onDayChange,
                        modifier = Modifier.width(72.dp),
                        placeholder = { Text(stringResource(R.string.recurring_day_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            CadenceChipRow(cadence = cadence, onCadenceChange = onCadenceChange)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = commentText,
                onValueChange = onCommentChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.recurring_comment_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { onSubmit() }) {
                    Text(stringResource(R.string.apply))
                }
            }
        }
    }
}

private fun nextChargeText(
    context: android.content.Context,
    nextDate: LocalDate,
    today: LocalDate,
): String {
    val days = ChronoUnit.DAYS.between(today, nextDate)

    return when {
        days < 0 -> context.getString(R.string.recurring_next_charge_overdue, (-days).toInt())
        days == 0L -> context.getString(R.string.recurring_next_charge_today)
        days < 31 -> context.getString(R.string.recurring_next_charge_days, days.toInt())
        else -> context.getString(R.string.recurring_next_charge_months, (days / 30).toInt())
    }
}

@Composable
private fun cadenceLabel(cadence: RecurringCadence): String = when (cadence) {
    is RecurringCadence.Weekly -> stringResource(R.string.recurring_cadence_weekly)
    is RecurringCadence.Monthly -> stringResource(R.string.recurring_cadence_monthly)
    is RecurringCadence.Quarterly -> stringResource(R.string.recurring_cadence_quarterly)
    is RecurringCadence.SemiAnnual -> stringResource(R.string.recurring_cadence_semi_annual)
    is RecurringCadence.Annual -> stringResource(R.string.recurring_cadence_annual)
    is RecurringCadence.Custom -> stringResource(R.string.recurring_cadence_custom, cadence.days)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CadenceChipRow(
    cadence: RecurringCadence,
    onCadenceChange: (RecurringCadence) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RecurringCadence.standard.forEach { option ->
            FilterChip(
                selected = option == cadence,
                onClick = { onCadenceChange(option) },
                label = {
                    Text(
                        text = cadenceLabel(option),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Preview
@Composable
private fun PreviewRecurringPayments() {
    BuckwheatTheme {
        RecurringPaymentsSheet()
    }
}
