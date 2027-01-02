package com.danilkinkin.buckwheat.editor

import com.danilkinkin.buckwheat.ui.LocalHomeLayout
import com.danilkinkin.buckwheat.settings.HomeCard
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.danilkinkin.buckwheat.analytics.VIEWER_HISTORY_SHEET
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.settings.KeyboardStartMode
import com.danilkinkin.buckwheat.settings.HomeSwipeConfig
import com.danilkinkin.buckwheat.settings.HomeSwipeDestination
import com.danilkinkin.buckwheat.settings.HomeSwipeDirection
import com.danilkinkin.buckwheat.settings.homeSwipeDestinationLabel
import com.danilkinkin.buckwheat.settings.homeSwipeDirectionLabel
import com.danilkinkin.buckwheat.data.PathState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.TransactionStatus
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.editor.account.AccountSelector
import com.danilkinkin.buckwheat.editor.category.CategorySelector
import com.danilkinkin.buckwheat.editor.dateTimeEdit.DateTimeEditPill
import com.danilkinkin.buckwheat.editor.tagging.TaggingToolbar
import com.danilkinkin.buckwheat.editor.toolbar.EditorToolbar
import com.danilkinkin.buckwheat.mood.MoodEditorSlider
import com.danilkinkin.buckwheat.mood.rememberMoodTrackingEnabled
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalFeedbackPreferences
import com.danilkinkin.buckwheat.util.getFloatDivider
import com.danilkinkin.buckwheat.util.maxFractionDigits

enum class AnimState { EDITING, COMMIT, IDLE, RESET }

@Composable
fun Editor(
    modifier: Modifier = Modifier,
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
    onOpenHistory: (() -> Unit)? = null,
) {
    val focusController = remember { FocusController() }
    val openHistoryLabel = stringResource(R.string.history_title)
    val currentComment by editorViewModel.currentComment.collectAsStateWithLifecycle("")
    val currentMood by editorViewModel.currentMoodScore.collectAsStateWithLifecycle()
    val currentStatus by editorViewModel.currentStatus.collectAsStateWithLifecycle()
    val moodEnabled = rememberMoodTrackingEnabled()
    val home = LocalHomeLayout.current
    val feedbackPreferences = LocalFeedbackPreferences.current
    val calculatorActive = home.isVisible(HomeCard.CALCULATOR) && (
        editorViewModel.calculatorModeOverride
            ?: (feedbackPreferences.keyboardStartMode == KeyboardStartMode.CALCULATOR)
        )
    val calculatorExpression = editorViewModel.calculatorExpression
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(ExtendCurrency.none())
    val maxFractionDigits = currency.maxFractionDigits()
    val decimalDivider = remember { getFloatDivider().first() }
    val context = LocalContext.current
    val swipeConfig by remember { SettingsRepository(context) }.getHomeSwipeConfig()
        .collectAsStateWithLifecycle(initialValue = HomeSwipeConfig.DEFAULT)

    val accessibilitySwipeActions = mutableListOf<Pair<String, HomeSwipeDestination>>()
    for (direction in HomeSwipeDirection.entries) {
        val destination = swipeConfig.destination(direction)
        if (destination != HomeSwipeDestination.NONE &&
            !(destination == HomeSwipeDestination.HISTORY && onOpenHistory != null)
        ) {
            accessibilitySwipeActions += (homeSwipeDirectionLabel(direction) + ": " +
                homeSwipeDestinationLabel(destination)) to destination
        }
    }

    fun openSwipeDestination(destination: HomeSwipeDestination) {
        when (destination) {
            HomeSwipeDestination.NONE -> Unit
            HomeSwipeDestination.HISTORY -> {
                if (onOpenHistory != null) onOpenHistory()
                else appViewModel.openSheet(PathState(VIEWER_HISTORY_SHEET))
            }
            else -> destination.sheet?.let { appViewModel.openSheet(PathState(it)) }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // Heights of the fixed rows above/below the amount region. They decide how
        // much room the amount needs so the layout stays identical when everything
        // fits (rows stay bottom-pinned, the amount absorbs the slack).
        var topRowsHeight by remember { mutableStateOf(0.dp) }
        var bottomRowsHeight by remember { mutableStateOf(0.dp) }
        // Guarantee the amount a usable band: when the fixed rows no longer fit
        // (short screen, large font scale) the region scrolls instead of the
        // weighted amount collapsing to zero height. Use the fill-space minimum
        // only after both row groups are measured; before that 0.dp measurements
        // would make availableForAmount == maxHeight and push bottom rows offscreen.
        val availableForAmount = maxHeight - topRowsHeight - bottomRowsHeight
        val rowsMeasured = topRowsHeight.value > 0f && bottomRowsHeight.value > 0f
        val amountHeight = if (rowsMeasured && availableForAmount.value.isFinite()) {
            maxOf(56.dp, availableForAmount)
        } else {
            56.dp
        }

        Column(
            Modifier
                .fillMaxHeight()
                .semantics {
                    // The History panel is otherwise reachable only by dragging the top
                    // sheet - expose it as an accessibility action (TalkBack/switch access).
                    val actions = mutableListOf<CustomAccessibilityAction>()
                    if (onOpenHistory != null) {
                        actions += CustomAccessibilityAction(openHistoryLabel) {
                            onOpenHistory()
                            true
                        }
                    }
                    accessibilitySwipeActions.forEach { (label, destination) ->
                        actions += CustomAccessibilityAction(label) {
                            openSwipeDestination(destination)
                            true
                        }
                    }
                    if (actions.isNotEmpty()) customActions = actions
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { if (!calculatorActive) focusController.focus() }
        ) {
            Column(
                Modifier.onSizeChanged { topRowsHeight = with(density) { it.height.toDp() } }
                    .statusBarsPadding(),
            ) {
                EditorToolbar()
                DateTimeEditPill()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val statusOptions = listOf<TransactionStatus?>(null) + TransactionStatus.entries
                    statusOptions.forEach { option ->
                        val label = when (option) {
                            null -> stringResource(R.string.transaction_status_counted)
                            TransactionStatus.PENDING -> stringResource(R.string.transaction_status_pending)
                            TransactionStatus.VOIDED -> stringResource(R.string.transaction_status_voided)
                            TransactionStatus.RECONCILED -> stringResource(R.string.transaction_status_reconciled)
                            TransactionStatus.UNRECONCILED -> stringResource(R.string.transaction_status_unreconciled)
                        }
                        FilterChip(
                            selected = currentStatus == option,
                            onClick = { editorViewModel.setStatus(option) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                // Keep the selected tag visible above the amount after the tag
                // editor closes, so it can be read on the main editor screen.
                if (currentComment.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(percent = 50),
                        ) {
                            Text(
                                text = currentComment,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = 280.dp)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // Scrollable fallback: when the content exceeds the region (measure
                // pass on a short screen) everything below stays reachable.
                Column(
                    Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    // Center the content itself: the scroll column supplies unbounded height.
                    Box(
                        Modifier.fillMaxWidth().height(amountHeight)
                            .pointerInput(appViewModel, swipeConfig) {
                                var drag = Offset.Zero
                                fun unlockTopSheet() {
                                    appViewModel.lockDraggable.value = false
                                    appViewModel.lockSwipeable.value = false
                                }
                                detectDragGestures(
                                    onDragStart = {
                                        drag = Offset.Zero
                                        // Keep the TopSheet History drag out of this gesture:
                                        // the configured destination owns the swipe.
                                        appViewModel.lockDraggable.value = true
                                        appViewModel.lockSwipeable.value = true
                                    },
                                    onDragEnd = {
                                        unlockTopSheet()
                                        val threshold = 64.dp.toPx()
                                        val direction = if (kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) {
                                            when {
                                                drag.x > threshold -> HomeSwipeDirection.RIGHT
                                                drag.x < -threshold -> HomeSwipeDirection.LEFT
                                                else -> null
                                            }
                                        } else {
                                            when {
                                                drag.y > threshold -> HomeSwipeDirection.DOWN
                                                drag.y < -threshold -> HomeSwipeDirection.UP
                                                else -> null
                                            }
                                        }
                                        if (direction != null) {
                                            openSwipeDestination(swipeConfig.destination(direction))
                                        }
                                    },
                                    onDragCancel = { unlockTopSheet() },
                                    onDrag = { change, amount ->
                                        drag += amount
                                        change.consume()
                                    },
                                )
                            },
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        if (com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) {
                            Text(
                                text = com.danilkinkin.buckwheat.util.AMOUNT_MASK,
                                style = MaterialTheme.typography.headlineLarge,
                            )
                        } else if (calculatorActive) {
                            CalculatorEditorDisplay(
                                expression = calculatorExpression,
                                maxFractionDigits = maxFractionDigits,
                                decimalDivider = decimalDivider,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else CurrentSpendEditor(
                            modifier = Modifier.fillMaxSize(),
                            focusController = focusController,
                        )
                        if (moodEnabled && !calculatorActive) {
                            MoodEditorSlider(
                                score = currentMood,
                                selected = editorViewModel.moodSelected,
                                onScoreChange = { editorViewModel.setEditorMood(it) },
                                onClear = { editorViewModel.clearEditorMood() },
                                modifier = Modifier
                                    .align(androidx.compose.ui.Alignment.CenterEnd)
                                    .padding(end = 6.dp),
                            )
                        }
                    }
                    Column(
                        Modifier.onSizeChanged { bottomRowsHeight = with(density) { it.height.toDp() } },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (home.isVisible(HomeCard.CATEGORY)) CategorySelector()
                            TaggingToolbar(
                                modifier = Modifier.weight(1f),
                                editorFocusController = focusController,
                            )
                        }
                        // Multi-account mode also allows choosing a method with one bank.
                        AccountSelector()
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Preview
@Composable
fun EditorPreview() {
    BuckwheatTheme {
        Editor()
    }
}
