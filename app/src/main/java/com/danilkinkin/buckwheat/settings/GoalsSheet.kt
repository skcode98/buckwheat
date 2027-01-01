package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.util.parsePositiveMoney

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu as ExposedDropdownMenuExt
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.tools.LoanPolarity
import com.danilkinkin.buckwheat.tools.GoalLoanTotals
import com.danilkinkin.buckwheat.tools.goalProgress
import com.danilkinkin.buckwheat.tools.loanOutstanding
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.history.SwipeActions
import com.danilkinkin.buckwheat.history.SwipeActionsConfig
import com.danilkinkin.buckwheat.ui.colorSuccess
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.DAY
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.time.Month
import java.time.format.TextStyle
import java.util.*

const val GOALS_SHEET = "goals"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun GoalsSheet(
    currency: ExtendCurrency = ExtendCurrency.none(),
    viewModel: GoalsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val linkedByGoal by viewModel.linkedByGoal.collectAsStateWithLifecycle()
    val loanPolarities by viewModel.loanPolarities.collectAsStateWithLifecycle()
    val loanStatsByGoal by viewModel.loanStatsByGoal.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.goalCompletedEvents.collect {
            appViewModel.confettiController.spawn(
                count = 80 to 120,
                ejectAngle = 120,
                ejectForceCoefficient = 6f,
                lifetime = 2000L to 5000L,
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.allocationErrors.collect { message ->
            appViewModel.showSnackbar(message)
        }
    }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var showCreateForm by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("") }
    var deadlineMillis by remember { mutableStateOf<Long?>(null) }
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var createLoanPolarity by remember { mutableStateOf(LoanPolarity.NONE) }
    var showAllocateDialog by remember { mutableStateOf<Long?>(null) }
    var showLoanPaymentDialog by remember { mutableStateOf<Long?>(null) }
    var loanPaymentAmount by remember { mutableStateOf("") }
    var editingGoalId by remember { mutableStateOf<Long?>(null) }
    var editNameText by remember { mutableStateOf("") }
    var editTargetText by remember { mutableStateOf("") }
    var editDeadlineMillis by remember { mutableStateOf<Long?>(null) }
    var editLoanPolarity by remember { mutableStateOf(LoanPolarity.NONE) }
    var showEditDatePickerDialog by remember { mutableStateOf(false) }
    var allocateAmount by remember { mutableStateOf("") }

    fun createGoal() {
        val target = parsePositiveMoney(targetText)
        if (target != null && nameText.isNotBlank()) {
            val deadline = deadlineMillis?.let { Date(it) }
            viewModel.addGoal(nameText, target, deadline, createLoanPolarity)
            nameText = ""
            targetText = ""
            deadlineMillis = null
            createLoanPolarity = LoanPolarity.NONE
            showCreateForm = false
        }
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.goals_title))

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
                contentPadding = PaddingValues(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (goals.isEmpty() && !showCreateForm) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_balance_wallet),
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.goals_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                items(goals, key = { it.id }) { goal ->
                    SwipeActions(
                        startActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.tertiaryContainer,
                            backgroundActive = MaterialTheme.colorScheme.tertiary,
                            iconTint = MaterialTheme.colorScheme.onTertiary,
                            icon = painterResource(R.drawable.ic_edit),
                            stayDismissed = false,
                            onDismiss = {
                                editingGoalId = goal.id
                                editNameText = goal.name
                                editTargetText = goal.targetAmount.toPlainString()
                                editDeadlineMillis = goal.deadline?.time
                                editLoanPolarity = loanPolarities[goal.id] ?: LoanPolarity.NONE
                            },
                        ),
                        endActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.errorContainer,
                            backgroundActive = MaterialTheme.colorScheme.error,
                            iconTint = MaterialTheme.colorScheme.onError,
                            icon = painterResource(R.drawable.ic_delete_forever),
                            stayDismissed = true,
                            onDismiss = { viewModel.deleteGoal(goal.id) },
                        ),
                        modifier = Modifier.animateItem(),
                    ) { state ->
                        GoalCard(
                            goal = goal,
                            linked = linkedByGoal[goal.id] ?: BigDecimal.ZERO,
                            loanPolarity = loanPolarities[goal.id] ?: LoanPolarity.NONE,
                            loanStats = loanStatsByGoal[goal.id],
                            currency = currency,
                            onAllocate = { showAllocateDialog = goal.id },
                            onRecordLoanPayment = { showLoanPaymentDialog = goal.id },
                            onAutoAllocate = {
                                viewModel.autoAllocateLeftoverToGoal(goal.id)
                            },
                            state = state,
                        )
                    }
                }

                item(key = "create_form") {
                    AnimatedVisibility(
                        visible = showCreateForm,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        CreateGoalCard(
                            nameText = nameText,
                            onNameChange = { nameText = it },
                            targetText = targetText,
                            onTargetChange = { targetText = it },
                            deadlineText = deadlineMillis?.let { dateFormat.format(Date(it)) }
                                ?: stringResource(R.string.goal_deadline_hint),
                            hasDeadline = deadlineMillis != null,
                            onDeadlineClick = { showDatePickerDialog = true },
                            onClearDeadline = { deadlineMillis = null },
                            loanPolarity = createLoanPolarity,
                            onLoanPolarityChange = { createLoanPolarity = it },
                            onConfirm = { createGoal() },
                            onCancel = {
                                showCreateForm = false
                                nameText = ""
                                targetText = ""
                                deadlineMillis = null
                                createLoanPolarity = LoanPolarity.NONE
                            },
                        )
                    }
                }

                item(key = "add_button") {
                    AnimatedVisibility(
                        visible = !showCreateForm,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        AddCardButton(
                            title = stringResource(R.string.goals_add_button),
                            onClick = { showCreateForm = true },
                        )
                    }
                }
            }
        }
    }

    if (showAllocateDialog != null) {
        ImeAwareAlertDialog(
            onDismissRequest = {
                showAllocateDialog = null
                allocateAmount = ""
            },
            title = { Text(stringResource(R.string.goal_allocate_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.goal_allocate_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = allocateAmount,
                        isError = allocateAmount.isNotBlank() && parsePositiveMoney(allocateAmount) == null,
                        onValueChange = { allocateAmount = it },
                        placeholder = { Text(stringResource(R.string.goal_allocate_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                val amount = parsePositiveMoney(allocateAmount)
                TextButton(
                    onClick = {
                        val goalId = showAllocateDialog
                        if (amount != null && goalId != null) {
                            viewModel.allocateToGoal(goalId, amount)
                            showAllocateDialog = null
                            allocateAmount = ""
                        }
                    },
                    enabled = amount != null && showAllocateDialog != null,
                ) {
                    Text(stringResource(R.string.goal_allocate))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAllocateDialog = null
                        allocateAmount = ""
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showLoanPaymentDialog != null) {
        ImeAwareAlertDialog(
            onDismissRequest = {
                showLoanPaymentDialog = null
                loanPaymentAmount = ""
            },
            title = { Text(stringResource(R.string.tools_goal_loan_payment_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.tools_goal_loan_payment_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = loanPaymentAmount,
                        isError = loanPaymentAmount.isNotBlank() &&
                            parsePositiveMoney(loanPaymentAmount) == null,
                        onValueChange = { loanPaymentAmount = it },
                        placeholder = { Text(stringResource(R.string.goal_allocate_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                val amount = parsePositiveMoney(loanPaymentAmount)
                TextButton(
                    onClick = {
                        val goalId = showLoanPaymentDialog
                        if (amount != null && goalId != null) {
                            viewModel.recordLoanPayment(goalId, amount)
                            showLoanPaymentDialog = null
                            loanPaymentAmount = ""
                        }
                    },
                    enabled = amount != null && showLoanPaymentDialog != null,
                ) {
                    Text(stringResource(R.string.tools_goal_loan_payment))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showLoanPaymentDialog = null
                        loanPaymentAmount = ""
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showDatePickerDialog) {
        val initCal = deadlineMillis?.let {
            Calendar.getInstance().apply { timeInMillis = it }
        } ?: Calendar.getInstance()
        val initMonth = initCal.get(Calendar.MONTH)
        val initYear = initCal.get(Calendar.YEAR)

        var selectedMonth by remember { mutableIntStateOf(initMonth) }
        var selectedYear by remember { mutableIntStateOf(initYear) }
        var monthExpanded by remember { mutableStateOf(false) }
        var yearExpanded by remember { mutableStateOf(false) }

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val monthNames = Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.getDefault()) }
        val years = (currentYear..currentYear + 10).toList()

        AlertDialog(
            onDismissRequest = { showDatePickerDialog = false },
            title = { Text(stringResource(R.string.change_date), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExposedDropdownMenuBox(
                        expanded = monthExpanded,
                        onExpandedChange = { monthExpanded = it },
                    ) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = monthNames[selectedMonth],
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.goal_deadline_hint)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = monthExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenuExt(
                            expanded = monthExpanded,
                            onDismissRequest = { monthExpanded = false },
                        ) {
                            monthNames.forEachIndexed { index, name ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        selectedMonth = index
                                        monthExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(
                        expanded = yearExpanded,
                        onExpandedChange = { yearExpanded = it },
                    ) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = selectedYear.toString(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.year)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = yearExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenuExt(
                            expanded = yearExpanded,
                            onDismissRequest = { yearExpanded = false },
                        ) {
                            years.forEach { year ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(year.toString()) },
                                    onClick = {
                                        selectedYear = year
                                        yearExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cal = Calendar.getInstance().apply {
                        set(selectedYear, selectedMonth, 1, 23, 59, 59)
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                        set(Calendar.MILLISECOND, 999)
                    }
                    deadlineMillis = cal.timeInMillis
                    showDatePickerDialog = false
                }) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePickerDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (editingGoalId != null) {
        ImeAwareAlertDialog(
            onDismissRequest = {
                editingGoalId = null
                editNameText = ""
                editTargetText = ""
                editDeadlineMillis = null
            },
            title = { Text(stringResource(R.string.history_actions_edit), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = editNameText,
                        onValueChange = { editNameText = it },
                        label = { Text(stringResource(R.string.goal_name_hint)) },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = editTargetText,
                        isError = editTargetText.isNotBlank() && parsePositiveMoney(editTargetText) == null,
                        onValueChange = { editTargetText = it },
                        label = { Text(stringResource(R.string.goal_target_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = editDeadlineMillis?.let { dateFormat.format(Date(it)) }
                                ?: stringResource(R.string.goal_deadline_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showEditDatePickerDialog = true }
                                .padding(vertical = 8.dp),
                        )
                        if (editDeadlineMillis != null) {
                            IconButton(onClick = { editDeadlineMillis = null }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.cancel),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LoanPolaritySelector(
                        value = editLoanPolarity,
                        onChange = { editLoanPolarity = it },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = parsePositiveMoney(editTargetText)
                        val goalId = editingGoalId
                        if (target != null && goalId != null && editNameText.isNotBlank()) {
                            viewModel.updateGoal(
                                goalId,
                                editNameText,
                                target,
                                editDeadlineMillis?.let { Date(it) },
                            )
                            viewModel.setGoalLoan(goalId, editLoanPolarity)
                            editingGoalId = null
                            editNameText = ""
                            editTargetText = ""
                            editDeadlineMillis = null
                            editLoanPolarity = LoanPolarity.NONE
                        }
                    },
                ) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        editingGoalId = null
                        editNameText = ""
                        editTargetText = ""
                        editDeadlineMillis = null
                        editLoanPolarity = LoanPolarity.NONE
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showEditDatePickerDialog && editingGoalId != null) {
        val initCal = editDeadlineMillis?.let {
            Calendar.getInstance().apply { timeInMillis = it }
        } ?: Calendar.getInstance()
        val initMonth = initCal.get(Calendar.MONTH)
        val initYear = initCal.get(Calendar.YEAR)

        var selectedMonth by remember { mutableIntStateOf(initMonth) }
        var selectedYear by remember { mutableIntStateOf(initYear) }
        var monthExpanded by remember { mutableStateOf(false) }
        var yearExpanded by remember { mutableStateOf(false) }

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val monthNames = Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.getDefault()) }
        val years = (currentYear..currentYear + 10).toList()

        AlertDialog(
            onDismissRequest = { showEditDatePickerDialog = false },
            title = { Text(stringResource(R.string.change_date), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ExposedDropdownMenuBox(
                        expanded = monthExpanded,
                        onExpandedChange = { monthExpanded = it },
                    ) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = monthNames[selectedMonth],
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.goal_deadline_hint)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = monthExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenuExt(
                            expanded = monthExpanded,
                            onDismissRequest = { monthExpanded = false },
                        ) {
                            monthNames.forEachIndexed { index, name ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        selectedMonth = index
                                        monthExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(
                        expanded = yearExpanded,
                        onExpandedChange = { yearExpanded = it },
                    ) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.large,
                            value = selectedYear.toString(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.year)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = yearExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenuExt(
                            expanded = yearExpanded,
                            onDismissRequest = { yearExpanded = false },
                        ) {
                            years.forEach { year ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(year.toString()) },
                                    onClick = {
                                        selectedYear = year
                                        yearExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cal = Calendar.getInstance().apply {
                        set(selectedYear, selectedMonth, 1, 23, 59, 59)
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                        set(Calendar.MILLISECOND, 999)
                    }
                    editDeadlineMillis = cal.timeInMillis
                    showEditDatePickerDialog = false
                }) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDatePickerDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun GoalCard(
    goal: SavingsGoal,
    linked: BigDecimal,
    loanPolarity: LoanPolarity,
    loanStats: GoalLoanTotals?,
    currency: ExtendCurrency,
    onAllocate: () -> Unit,
    onRecordLoanPayment: () -> Unit,
    onAutoAllocate: () -> Unit,
    state: SwipeToDismissBoxState,
) {
    val context = LocalContext.current
    val loanPaidBack = if (loanPolarity != LoanPolarity.NONE) {
        loanStats?.paidBack ?: goal.currentAmount
    } else {
        goal.currentAmount
    }
    val progressState = goalProgress(goal.targetAmount, loanPaidBack, BigDecimal.ZERO)
    val progress = progressState.fraction
    val progressPercent = (progress * 100f).toInt().coerceIn(0, 100)

    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    val ringColor = when {
        goal.completed -> colorSuccess
        progress >= 1f -> colorSuccess
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = swipeAnimatedCardShape(state),
        colors = featureCardColors(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GoalRing(
                progress = progress,
                percent = progressPercent,
                color = ringColor,
                modifier = Modifier.size(with(LocalDensity.current) {
                    (14.sp.toDp() * 3.2f + 20.dp).coerceAtLeast(64.dp)
                }),
            )

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = goal.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (loanPolarity != LoanPolarity.NONE) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (loanPolarity == LoanPolarity.LENT) R.string.tools_goal_loan_lent
                                else R.string.tools_goal_loan_borrowed,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (goal.completed) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.goal_completed),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorSuccess,
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = stringResource(
                        R.string.goal_progress,
                        numberFormat(context, loanPaidBack, currency).trim(),
                        numberFormat(context, goal.targetAmount, currency).trim(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )

                if (loanPolarity == LoanPolarity.NONE && linked > BigDecimal.ZERO) {
                    Text(
                        text = stringResource(
                            R.string.tools_goal_linked,
                            numberFormat(context, linked, currency).trim(),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (loanPolarity != LoanPolarity.NONE) {
                    val outstanding = loanStats?.outstanding
                        ?: loanOutstanding(goal.targetAmount, loanPaidBack)
                    if (outstanding > BigDecimal.ZERO) {
                        Text(
                            text = stringResource(
                                R.string.tools_goal_loan_outstanding,
                                numberFormat(context, outstanding, currency).trim(),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                val remaining = progressState.remaining
                if (!goal.completed && remaining > BigDecimal.ZERO) {
                    Text(
                        stringResource(R.string.goal_left_amount, numberFormat(context, remaining, currency, exact = true)),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                goal.deadline?.let { deadline ->
                    val now = System.currentTimeMillis()
                    val deadlineTime = deadline.time
                    val daysRemaining = ((deadlineTime - now) / DAY).toInt()
                    val deadlineColor = if (daysRemaining < 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val deadlineLabel = if (daysRemaining < 0) {
                        stringResource(R.string.goal_overdue, -daysRemaining)
                    } else {
                        stringResource(R.string.goal_days_remaining, daysRemaining)
                    }

                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(R.string.goal_deadline_format, dateFormat.format(deadline))} · $deadlineLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = deadlineColor,
                    )
                    if (!goal.completed && remaining > BigDecimal.ZERO && deadlineTime > now) {
                        val zone = java.time.ZoneId.systemDefault()
                        val start = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                        val end = deadline.toInstant().atZone(zone).toLocalDate()
                        val months = java.time.temporal.ChronoUnit.MONTHS.between(start, end)
                        val payments = (months + if (start.plusMonths(months) < end) 1 else 0).coerceAtLeast(1)
                        val perMonth = remaining.divide(BigDecimal.valueOf(payments), 2, RoundingMode.UP)
                        Text(
                            stringResource(R.string.goal_monthly_plan, numberFormat(context, perMonth, currency, exact = true)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (!goal.completed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (loanPolarity == LoanPolarity.NONE) {
                            OutlinedButton(
                                onClick = onAllocate,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.goal_allocate),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            TextButton(
                                onClick = onAutoAllocate,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.goal_allocate_leftover),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onRecordLoanPayment,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.tools_goal_loan_payment),
                                    style = MaterialTheme.typography.labelMedium,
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
private fun GoalRing(
    progress: Float,
    percent: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val strokeWidth = 6.dp
    val sweepAngle = progress * 360f

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val diameter = size.minDimension - stroke
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val arcSize = Size(diameter, diameter)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (sweepAngle > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            text = stringResource(R.string.category_battery_percent, percent),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CreateGoalCard(
    nameText: String,
    onNameChange: (String) -> Unit,
    targetText: String,
    onTargetChange: (String) -> Unit,
    deadlineText: String,
    hasDeadline: Boolean,
    onDeadlineClick: () -> Unit,
    onClearDeadline: () -> Unit,
    loanPolarity: LoanPolarity,
    onLoanPolarityChange: (LoanPolarity) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = nameText,
                    onValueChange = onNameChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.goal_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = targetText,
                    isError = targetText.isNotBlank() && parsePositiveMoney(targetText) == null,
                    onValueChange = onTargetChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.goal_target_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onConfirm() }),
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = deadlineText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasDeadline) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onDeadlineClick),
                )
                if (hasDeadline) {
                    IconButton(
                        onClick = onClearDeadline,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            LoanPolaritySelector(
                value = loanPolarity,
                onChange = onLoanPolarityChange,
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(Modifier.width(8.dp))
                PrimaryAction(onClick = onConfirm) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.goals_create_button))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoanPolaritySelector(
    value: LoanPolarity,
    onChange: (LoanPolarity) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = value == LoanPolarity.NONE,
            onClick = { onChange(LoanPolarity.NONE) },
            label = { Text(stringResource(R.string.tools_goal_loan_none), maxLines = 1) },
        )
        FilterChip(
            selected = value == LoanPolarity.LENT,
            onClick = { onChange(LoanPolarity.LENT) },
            label = { Text(stringResource(R.string.tools_goal_loan_lent), maxLines = 1) },
        )
        FilterChip(
            selected = value == LoanPolarity.BORROWED,
            onClick = { onChange(LoanPolarity.BORROWED) },
            label = { Text(stringResource(R.string.tools_goal_loan_borrowed), maxLines = 1) },
        )
    }
}

@Composable
private fun AddCardButton(
    title: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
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
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
