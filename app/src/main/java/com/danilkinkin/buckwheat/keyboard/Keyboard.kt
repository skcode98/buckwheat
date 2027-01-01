package com.danilkinkin.buckwheat.keyboard

import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.ui.palette
import com.danilkinkin.buckwheat.ui.ControlStyle
import androidx.compose.material3.ButtonDefaults
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.settings.RevealAmounts
import com.danilkinkin.buckwheat.settings.SEARCH_HISTORY_SHEET
import com.danilkinkin.buckwheat.ui.LocalHomeLayout
import com.danilkinkin.buckwheat.settings.HomeCard
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHAT_SHEET
import com.danilkinkin.buckwheat.base.AnimatedNumber
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.editor.EditMode
import com.danilkinkin.buckwheat.editor.EditStage
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.settings.KeyboardStartMode
import com.danilkinkin.buckwheat.tools.KeypadLayout
import com.danilkinkin.buckwheat.tools.rememberToolsExtras
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.KeyboardKeyShape
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalFeedbackPreferences
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.util.AppFeedback
import com.danilkinkin.buckwheat.util.getFloatDivider
import com.danilkinkin.buckwheat.util.join
import com.danilkinkin.buckwheat.util.maxFractionDigits
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.parseAmountToBigDecimal
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.tryConvertStringToNumber
import java.math.BigDecimal
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

val BUTTON_GAP = 8.dp

// Compact shortcut buttons keep the utility row tight under the keyboard handle.
private val UTILITY_BUTTON_SIZE = 40.dp
private val UTILITY_ICON_SIZE = 24.dp

enum class KeyboardAction {
    PUT_NUMBER,
    SET_DOT,
    REMOVE_LAST,
    PUT_OPERATOR,
    CLEAR_EXPRESSION,
    COMMIT_EXPRESSION,
}

private data class VoicePending(
    val amount: BigDecimal,
    val amountString: String,
    val comment: String,
    val date: Date,
)

@Composable
fun Keyboard(
    modifier: Modifier = Modifier,
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
) {
    if (NumberDisplayConfig.maskAmounts) {
        Column(modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(stringResource(R.string.amounts_hidden), style = MaterialTheme.typography.titleMedium)
            RevealAmounts()
            androidx.compose.material3.TextButton(
                onClick = { appViewModel.openSheet(PathState(SEARCH_HISTORY_SHEET)) },
            ) { Text(stringResource(R.string.search_history_title)) }
        }
        return
    }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val feedbackPreferences = LocalFeedbackPreferences.current
    val (toolsExtras, _) = rememberToolsExtras()
    val splitNotes = com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes.current
    val reduceMotion = LocalReduceMotion.current
    val appearance = LocalAppearance.current
    // Key height only trims the vertical inset inside a cell: row weights, column
    // widths and the overall keyboard height stay untouched (320dp safe).
    val keyShape = when (appearance.keyShape) {
        KeyboardKeyShape.ROUNDED -> null
        KeyboardKeyShape.SQUARE -> RoundedCornerShape(2.dp)
        KeyboardKeyShape.PILL -> RoundedCornerShape(percent = 50)
    }
    val utilityShape = if (appearance.keyShape == KeyboardKeyShape.SQUARE) {
        RoundedCornerShape(2.dp)
    } else {
        CircleShape
    }
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember(context) { SettingsRepository(context) }
    val mode by editorViewModel.mode.collectAsStateWithLifecycle()
    val currentRawSpent by editorViewModel.rawSpentValue.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(ExtendCurrency.none())
    val maxFractionDigits = currency.maxFractionDigits()

    // A rule with a BLOCK action refused the save; the repository never wrote the
    // row, so just explain it and let the user adjust the entry.
    val ruleBlockedBy by spendsViewModel.ruleBlockedBy.collectAsStateWithLifecycle()
    LaunchedEffect(ruleBlockedBy) {
        ruleBlockedBy?.let { ruleName ->
            DynamicIslandController.publish(
                title = context.getString(R.string.rules_blocked_message, ruleName),
                tone = DynamicIslandTone.ERROR,
                iconRes = R.drawable.ic_priority_high,
            )
            spendsViewModel.consumeRuleBlocked()
        }
    }
    var debugProgress by remember { mutableStateOf(0) }

    // Optional calculator mode: the default keypad stays untouched, the toggle only
    // swaps digit input to a local expression that is evaluated live and committed
    // through the normal rawSpentValue path on "=". The initial mode comes from the
    // "start in calculator mode" setting; an explicit toggle/commit overrides it for
    // this keyboard session (null = follow the setting).
    var calculatorModeOverride by remember { mutableStateOf<Boolean?>(null) }
    val home = LocalHomeLayout.current
    val calculatorMode = home.isVisible(HomeCard.CALCULATOR) && (calculatorModeOverride
        ?: (feedbackPreferences.keyboardStartMode == KeyboardStartMode.CALCULATOR))
    var expression by remember { mutableStateOf("") }
    val preferredGap = appearance.keyHeight.verticalGap(BUTTON_GAP)
    val keyVerticalGap = if (calculatorMode) minOf(preferredGap, 3.dp) else preferredGap

    // One feedback point for keypad presses: sound follows the effective sound switch
    // (a short custom click played through AppFeedback), haptics the effective haptics
    // switch (the platform haptics already honour the Android system setting through
    // LocalHapticFeedback).
    fun keyFeedback(type: HapticFeedbackType) {
        if (feedbackPreferences.isKeyboardHapticsActive && toolsExtras.haptics) {
            haptic.performHapticFeedback(type)
        }
        AppFeedback.playKeyClick()
    }

    var isListening by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    // Last AI failure reason (null when the AI parser succeeded or no key is configured).
    // Shown in the confirmation dialog and in the top island when the offline parser also fails.
    var voiceAiError by remember { mutableStateOf<String?>(null) }
    // Monotonic session id: each time a recognition session starts it is bumped, so a
    // result (or AI response) that arrives after the user started a newer session can be
    // detected as stale and discarded instead of committing a second transaction.
    var voiceSession by remember { mutableStateOf(0L) }
    // Voice records are not committed automatically anymore: the parsed records are
    // parked here and a preview dialog lets the user confirm, modify, or skip them.
    // The list normally has one element; batch transcripts ("tea 20, lunch 150") may
    // yield several.
    var voicePending by remember { mutableStateOf<List<VoicePending>?>(null) }

    val commitVoiceRecords: (List<VoicePending>) -> Unit = { records ->
        if (mode == EditMode.EDIT) {
            // Voice input while editing must replace the edited transaction
            // (mirroring the Apply button), not append a new spend and leave
            // the original behind. Only the first parsed record is applied.
            val edited = editorViewModel.editedTransaction
            if (edited != null) {
                val first = records.first()
                spendsViewModel.editSpent(
                    edited,
                    edited.copy(
                        value = first.amount,
                        date = first.date,
                        comment = first.comment.trim(),
                        category = editorViewModel.currentCategory.value,
                        paymentMethod = editorViewModel.currentPaymentMethod.value,
                        accountId = editorViewModel.currentAccountId.value,
                        moodScore = editorViewModel.moodScoreForSave(),
                        moodSource = editorViewModel.moodSourceForSave(),
                    ),
                    learnMerchant = editorViewModel.rememberMerchant.value,
                ) { result ->
                    if (!result.blocked && !result.saveFailed) {
                        val amountText = numberFormat(context, first.amount, currency)
                        val comment = first.comment.trim()
                        DynamicIslandController.publish(
                            title = context.getString(R.string.island_voice_replaced_title),
                            text = if (comment.isBlank()) {
                                context.getString(R.string.island_voice_replaced_text, amountText)
                            } else {
                                context.getString(R.string.island_voice_replaced_comment, amountText, comment)
                            },
                            tone = DynamicIslandTone.SUCCESS,
                            iconRes = R.drawable.ic_mic,
                        )
                        editorViewModel.resetEditingSpent()
                    }
                }
            }
        } else {
            records.forEach { record ->
                spendsViewModel.addSpent(
                    Transaction(
                        type = TransactionType.SPENT,
                        value = record.amount,
                        date = record.date,
                        comment = record.comment,
                        category = editorViewModel.currentCategory.value,
                        paymentMethod = editorViewModel.currentPaymentMethod.value,
                        accountId = editorViewModel.currentAccountId.value,
                        moodScore = editorViewModel.moodScoreForSave(),
                        moodSource = editorViewModel.moodSourceForSave(),
                    ),
                    learnMerchant = editorViewModel.rememberMerchant.value,
                ) { result ->
                    if (!result.blocked && !result.saveFailed) {
                        val amountText = numberFormat(context, record.amount, currency)
                        val comment = record.comment.trim()
                        DynamicIslandController.publish(
                            title = context.getString(R.string.voice_widget_result_title),
                            text = if (comment.isBlank()) {
                                context.getString(R.string.voice_widget_added, amountText)
                            } else {
                                context.getString(R.string.voice_widget_added_comment, amountText, comment)
                            },
                            tone = DynamicIslandTone.SUCCESS,
                            iconRes = R.drawable.ic_mic,
                        )
                    }
                    if (!result.blocked && !result.saveFailed && !result.attachmentFailed) {
                        appViewModel.activateTutorial(TUTORS.OPEN_HISTORY)
                        editorViewModel.resetEditingSpent()
                    }
                }
            }
        }
    }

    val skipVoiceRecord: () -> Unit = {
        // Discard the voice result without touching the database. When the user was
        // already editing a transaction, restore its original values instead of
        // leaving the voice-parsed amount in the editor.
        val edited = editorViewModel.editedTransaction
        if (mode == EditMode.EDIT && edited != null) {
            editorViewModel.startEditingSpent(edited, splitNotes)
        } else {
            editorViewModel.resetEditingSpent()
        }
    }

    val recognitionAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context)
    }

    val strVoiceInput = stringResource(R.string.voice_input)
    val strCalculator = stringResource(R.string.editor_key_calculator)
    val strResult = stringResource(R.string.editor_calc_result)

    val activeRecognizer = remember { object { var recognizer: SpeechRecognizer? = null } }

    fun stopActiveRecognizer() {
        activeRecognizer.recognizer?.destroy()
        activeRecognizer.recognizer = null
    }

    DisposableEffect(Unit) {
        onDispose { stopActiveRecognizer() }
    }

    fun startVoiceSession() {
        voiceAiError = null
        if (isListening || isProcessing) return
        if (!recognitionAvailable) {
            DynamicIslandController.publish(
                title = context.getString(R.string.voice_unavailable),
                tone = DynamicIslandTone.ERROR,
                iconRes = R.drawable.ic_mic,
            )
            return
        }

        stopActiveRecognizer()

        val session = voiceSession + 1
        voiceSession = session
        isListening = true

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        activeRecognizer.recognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                if (session != voiceSession) return
                isListening = false
                stopActiveRecognizer()
                if (isProcessing) return
                val matches = results?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION
                )
                if (matches.isNullOrEmpty()) {
                    DynamicIslandController.publish(
                        title = context.getString(R.string.voice_no_speech),
                        tone = DynamicIslandTone.ERROR,
                        iconRes = R.drawable.ic_mic,
                    )
                    return
                }
                val text = matches[0]
                isProcessing = true
                DynamicIslandController.publish(
                    title = context.getString(R.string.voice_processing),
                    tone = DynamicIslandTone.INFO,
                    iconRes = R.drawable.ic_mic,
                )
                coroutineScope.launch {
                    try {
                        var parsed: List<VoiceInputResult> = emptyList()
                        var aiError: String? = null
                        when (val ai = parseVoiceInputWithAi(context, text)) {
                            is VoiceAiResult.Success -> parsed = ai.results
                            is VoiceAiResult.Failure -> {
                                // Never log the transcript: it is user speech content.
                                Log.w("VoiceAI", "In-app AI parse failed")
                                aiError = context.getString(R.string.voice_ai_error_prefix) +
                                    ai.message
                                parsed = parseVoiceInputs(text)
                            }
                            VoiceAiResult.NotConfigured -> parsed = parseVoiceInputs(text)
                        }
                        // Discard the result if the user started a newer recognition session
                        // while the AI call was still in flight.
                        if (session != voiceSession) return@launch

                        val records = parsed.mapNotNull { result ->
                            val amount = result.amount.let(::parseAmountToBigDecimal)
                            if (amount == null || amount.signum() == 0) null
                            else VoicePending(
                                amount = amount,
                                amountString = amount.stripTrailingZeros().toPlainString(),
                                comment = result.comment,
                                date = result.date,
                            )
                        }
                        if (records.isEmpty()) {
                            // Prefer surfacing the AI failure over a generic "couldn't
                            // understand" so the user can diagnose the AI path.
                            DynamicIslandController.publish(
                                title = context.getString(R.string.voice_couldnt_understand),
                                text = aiError.orEmpty(),
                                tone = DynamicIslandTone.ERROR,
                                iconRes = R.drawable.ic_mic,
                            )
                            return@launch
                        }

                        // Pre-fill the editor with the first record so the "Modify" action
                        // (and a single-record commit) has something to work with.
                        val first = records.first()

                        voiceAiError = aiError
                        DynamicIslandController.publish(
                            title = context.getString(R.string.island_voice_ready_title),
                            text = if (records.size > 1) {
                                context.getString(R.string.island_voice_ready_many, records.size)
                            } else {
                                context.getString(R.string.island_voice_ready_text)
                            },
                            tone = DynamicIslandTone.SUCCESS,
                            iconRes = R.drawable.ic_mic,
                        )
                        editorViewModel.rawSpentValue.value = first.amountString
                        editorViewModel.currentComment.value = first.comment
                        editorViewModel.currentDate = first.date

                        if (editorViewModel.stage.value === EditStage.IDLE) {
                            editorViewModel.startCreatingSpent()
                        }
                        editorViewModel.modifyEditingSpent(first.amount)

                        voicePending = records
                    } catch (e: Exception) {
                        Log.d("VoiceAI", "Failed to commit voice input", e)
                        if (session == voiceSession) {
                            DynamicIslandController.publish(
                                title = context.getString(R.string.voice_couldnt_understand),
                                tone = DynamicIslandTone.ERROR,
                                iconRes = R.drawable.ic_mic,
                            )
                        }
                    } finally {
                        if (session == voiceSession) {
                            isProcessing = false
                        }
                    }
                }
            }

            override fun onError(error: Int) {
                if (session != voiceSession) return
                isListening = false
                stopActiveRecognizer()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> DynamicIslandController.publish(
                        title = context.getString(R.string.voice_no_speech),
                        tone = DynamicIslandTone.ERROR,
                        iconRes = R.drawable.ic_mic,
                    )

                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DynamicIslandController.publish(
                        title = context.getString(R.string.voice_permission_denied),
                        tone = DynamicIslandTone.ERROR,
                        iconRes = R.drawable.ic_mic,
                    )

                    else -> DynamicIslandController.publish(
                        title = context.getString(R.string.voice_recognition_failed),
                        text = context.getString(R.string.island_voice_error_code, error),
                        tone = DynamicIslandTone.ERROR,
                        iconRes = R.drawable.ic_mic,
                    )
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
        )
        DynamicIslandController.publish(
            title = context.getString(R.string.voice_listening),
            text = context.getString(R.string.island_voice_listening_hint),
            tone = DynamicIslandTone.INFO,
            iconRes = R.drawable.ic_mic,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceSession()
        } else {
            DynamicIslandController.publish(
                title = context.getString(R.string.voice_permission_denied),
                tone = DynamicIslandTone.ERROR,
                iconRes = R.drawable.ic_mic,
            )
        }
    }

    val dispatch = rememberAppKeyboardDispatcher { action, value ->
        var isMutate = true
        var newValue = editorViewModel.rawSpentValue.value ?: ""

        when (action) {
            KeyboardAction.PUT_NUMBER -> {
                newValue += value.orEmpty()
            }

            KeyboardAction.SET_DOT -> {
                // The dot key is a no-op once the amount already has a divider.
                if (newValue.contains(".")) {
                    isMutate = false
                } else {
                    newValue += "."
                }
            }

            KeyboardAction.REMOVE_LAST -> {
                newValue = newValue.dropLast(1)

                if (newValue == "") {
                    if (mode === EditMode.ADD) {
                        editorViewModel.resetEditingSpent()

                        isMutate = false
                    }
                }
            }

            else -> isMutate = false
        }

        if (isMutate) {
            editorViewModel.rawSpentValue.value =
                tryConvertStringToNumber(newValue, maxFractionDigits).join(third = false)

            if (editorViewModel.stage.value === EditStage.IDLE) editorViewModel.startCreatingSpent()
            editorViewModel.modifyEditingSpent(editorViewModel.rawSpentValue.value?.toBigDecimal() ?: BigDecimal.ZERO)
        } else if (newValue == "") {
            editorViewModel.rawSpentValue.value = newValue
        }
    }

    val decimalDivider = remember { getFloatDivider().first() }
    val expressionResult = remember(expression, maxFractionDigits, decimalDivider) {
        if (expression.isEmpty()) {
            null
        } else {
            AmountExpression.evaluate(expression, maxFractionDigits, decimalDivider)
        }
    }

    fun appendExpression(token: String) {
        if (expression.length + token.length > AmountExpression.MAX_LENGTH) return
        expression += token
    }

    fun appendExpressionDot() {
        val currentNumber = expression.takeLastWhile { it.isDigit() || it == '.' }
        if (currentNumber.contains('.')) return
        appendExpression(if (currentNumber.isEmpty()) "0." else ".")
    }

    fun commitExpression() {
        val result = AmountExpression.evaluate(expression, maxFractionDigits, decimalDivider)
        if (result !is AmountExpressionResult.Success) return

        val value = result.value
        editorViewModel.rawSpentValue.value =
            tryConvertStringToNumber(value.toPlainString(), maxFractionDigits).join(third = false)
        if (editorViewModel.stage.value === EditStage.IDLE) editorViewModel.startCreatingSpent()
        editorViewModel.modifyEditingSpent(value)

        calculatorModeOverride = false
        expression = ""
    }

    fun onKey(action: KeyboardAction, value: String? = null) {
        if (!calculatorMode) {
            dispatch(action, value)
            return
        }

        when (action) {
            KeyboardAction.PUT_NUMBER,
            KeyboardAction.PUT_OPERATOR -> appendExpression(value.orEmpty())

            KeyboardAction.SET_DOT -> appendExpressionDot()

            KeyboardAction.REMOVE_LAST -> expression = expression.dropLast(1)

            KeyboardAction.CLEAR_EXPRESSION -> expression = ""

            KeyboardAction.COMMIT_EXPRESSION -> commitExpression()
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 14.dp)
    ) {
        val compactHome = com.danilkinkin.buckwheat.ui.LocalCompactHome.current
        val iconStyle = LocalAppearance.current.iconStyle
        val utility = iconStyle.palette(icon = true)
        val utilityFill = utility.fill
        val utilityInk = utility.ink
        // Styles that declare no stroke (Material, Tonal) render as filled
        // containers without the legacy outline, matching the Appearance tiles.
        val utilityStroke = utility.stroke ?: Color.Transparent
        val subtleStroke = utility.stroke?.copy(alpha = 0.55f) ?: Color.Transparent
        val shortcuts = home.visibleInOrder().filter {
            it in listOf(HomeCard.VOICE, HomeCard.SEARCH, HomeCard.ASSISTANT, HomeCard.CALCULATOR, HomeCard.BILL)
        }
        val shortcutGap = if (compactHome) 2.dp else 6.dp
        // Keep a stable gap below the handle/toolbar and above 7-8-9, even in compact mode.
        val topControlGap = maxOf(BUTTON_GAP, keyVerticalGap)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = topControlGap)) {
            val assistantSpace = maxWidth - (UTILITY_BUTTON_SIZE + shortcutGap) * (shortcuts.size - 1)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(shortcutGap, Alignment.CenterHorizontally),
            ) {
                shortcuts.forEach { shortcut ->
                    when (shortcut) {
                        HomeCard.VOICE -> Box(
                            modifier = Modifier
                                .size(UTILITY_BUTTON_SIZE)
                                .clip(utilityShape)
                                .border(
                                    1.dp,
                                    subtleStroke,
                                    utilityShape,
                                )
                                .background(
                                    if (isListening) MaterialTheme.colorScheme.primaryContainer
                                    else utilityFill
                                )
                                .clickable {
                                    voiceAiError = null
                                    // Guard against double-starting the recognizer: a tap while already
                                    // listening (or while a result is still being committed) would call
                                    // startListening() again and crash the recognition session.
                                    if (isListening || isProcessing) return@clickable
                                    if (
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO,
                                        ) == PackageManager.PERMISSION_GRANTED
                                    ) {
                                        startVoiceSession()
                                    } else {
                                        permissionLauncher.launch(
                                            Manifest.permission.RECORD_AUDIO
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_mic),
                                contentDescription = strVoiceInput,
                                tint = if (isListening) MaterialTheme.colorScheme.onPrimaryContainer
                                else utilityInk,
                                modifier = Modifier.size(UTILITY_ICON_SIZE),
                            )
                        }
                        HomeCard.SEARCH -> Box(
                            modifier = Modifier
                                .size(UTILITY_BUTTON_SIZE)
                                .clip(utilityShape)
                                .border(1.dp, utilityStroke, utilityShape)
                                .background(utilityFill)
                                .clickable { appViewModel.openSheet(PathState(SEARCH_HISTORY_SHEET)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_search),
                                contentDescription = stringResource(R.string.search_history_title),
                                tint = utilityInk,
                                modifier = Modifier.size(UTILITY_ICON_SIZE),
                            )
                        }
                        HomeCard.ASSISTANT -> {
                            val labelWidth = rememberTextMeasurer().measure(
                                stringResource(R.string.local_ai_chat_title),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            ).size.width
                            // Two 14dp insets, a 20dp icon, an 8dp gap and 2dp for rounding.
                            val required = with(LocalDensity.current) { labelWidth.toDp() } + 58.dp
                            AssistantShortcut(compact = compactHome || required > assistantSpace) {
                                appViewModel.openSheet(PathState(AGENT_CHAT_SHEET))
                            }
                        }
                        HomeCard.CALCULATOR -> Box(
                            modifier = Modifier
                                .size(UTILITY_BUTTON_SIZE)
                                .clip(utilityShape)
                                .border(
                                    1.dp,
                                    subtleStroke,
                                    utilityShape,
                                )
                                .background(
                                    if (calculatorMode) MaterialTheme.colorScheme.primaryContainer
                                    else utilityFill
                                )
                                .semantics {
                                    contentDescription = strCalculator
                                }
                                .clickable {
                                    calculatorModeOverride = !calculatorMode
                                    expression = ""
                                    keyFeedback(HapticFeedbackType.TextHandleMove)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "=",
                                style = MaterialTheme.typography.titleLarge,
                                color = if (calculatorMode) MaterialTheme.colorScheme.onPrimaryContainer
                                else utilityInk,
                            )
                        }
                        HomeCard.BILL -> {
                            val amountsHidden = NumberDisplayConfig.maskAmounts
                            Box(
                                modifier = Modifier
                                    .size(UTILITY_BUTTON_SIZE)
                                    .clip(utilityShape)
                                    .border(
                                        1.dp,
                                        subtleStroke,
                                        utilityShape,
                                    )
                                    .background(
                                        if (amountsHidden) MaterialTheme.colorScheme.primaryContainer
                                        else utilityFill
                                    )
                                    .clickable {
                                        val next = !amountsHidden
                                        coroutineScope.launch {
                                            settingsRepository.switchBlurRecentsAmounts(next)
                                        }
                                        keyFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_money),
                                    contentDescription = if (amountsHidden) {
                                        stringResource(R.string.privacy_reveal)
                                    } else {
                                        stringResource(R.string.blur_amounts_title)
                                    },
                                    tint = if (amountsHidden) MaterialTheme.colorScheme.onPrimaryContainer
                                    else utilityInk,
                                    modifier = Modifier.size(UTILITY_ICON_SIZE),
                                )
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
        Spacer(Modifier.height(if (compactHome) BUTTON_GAP else topControlGap))
        if (calculatorMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = expression.ifEmpty { "0" },
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1F),
                )
                when (val result = expressionResult) {
                    is AmountExpressionResult.Success -> {
                        Text(
                            text = "=",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                        Box(
                            modifier = Modifier.semantics {
                                contentDescription = strResult
                            }
                        ) {
                            AnimatedNumber(
                                value = result.value.stripTrailingZeros().toPlainString(),
                                style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            )
                        }
                    }

                    is AmountExpressionResult.Failure -> Text(
                        text = stringResource(result.reason.messageRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )

                    null -> Unit
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .weight(1F)
            ) {
                val operators = listOf("(", ")", "%", "C", "/", "*", "-", "+", "=")
                operators.forEach { operator ->
                    KeyboardButton(
                        modifier = Modifier
                            .weight(1F)
                            .padding(2.dp),
                        type = when (operator) {
                            "=" -> KeyboardButtonType.PRIMARY
                            "C" -> KeyboardButtonType.SECONDARY
                            else -> KeyboardButtonType.TERTIARY
                        },
                        shape = keyShape,
                        text = operator,
                        contentDescription = when (operator) {
                            "=" -> stringResource(R.string.editor_key_equals)
                            "C" -> stringResource(R.string.editor_key_clear)
                            else -> null
                        },
                        onClick = {
                            when (operator) {
                                "=" -> onKey(KeyboardAction.COMMIT_EXPRESSION)
                                "C" -> onKey(KeyboardAction.CLEAR_EXPRESSION)
                                else -> onKey(KeyboardAction.PUT_OPERATOR, operator)
                            }
                            keyFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    )
                }
            }
        }
        val topDigits = if (toolsExtras.keypadLayout == KeypadLayout.LAYOUT_789) 7..9 else 1..3
        val middleDigitRows = if (toolsExtras.keypadLayout == KeypadLayout.LAYOUT_789) {
            listOf(4..6, 1..3)
        } else {
            listOf(4..6, 7..9)
        }
        Row(
            Modifier
                .fillMaxSize()
                .weight(1F)
        ) {
            for (i in topDigits) {
                KeyboardButton(
                    modifier = Modifier
                        .weight(1F)
                        .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                    type = KeyboardButtonType.DEFAULT,
                    shape = keyShape,
                    text = i.toString(),
                    onClick = {
                        onKey(KeyboardAction.PUT_NUMBER, i.toString())
                        debugProgress = 0
                        keyFeedback(HapticFeedbackType.TextHandleMove)
                    }
                )
            }
            KeyboardButton(
                modifier = Modifier
                    .weight(1F)
                    .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                type = KeyboardButtonType.SECONDARY,
                shape = keyShape,
                icon = painterResource(R.drawable.ic_backspace),
                contentDescription = stringResource(R.string.editor_key_backspace),
                onClick = {
                    onKey(KeyboardAction.REMOVE_LAST, null)
                    debugProgress = 0
                    keyFeedback(HapticFeedbackType.TextHandleMove)
                },
                onLongClick = {
                    debugProgress = 0
                    if (calculatorMode) {
                        expression = ""
                    } else if (mode === EditMode.ADD) {
                        editorViewModel.resetEditingSpent()
                    } else {
                        editorViewModel.rawSpentValue.value =
                            tryConvertStringToNumber("0", maxFractionDigits).join(third = false)

                        if (editorViewModel.stage.value === EditStage.IDLE) editorViewModel.startCreatingSpent()
                        editorViewModel.modifyEditingSpent(editorViewModel.rawSpentValue.value?.toBigDecimal() ?: BigDecimal.ZERO)
                    }
                    keyFeedback(HapticFeedbackType.LongPress)
                },
            )
        }
        Row(
            Modifier
                .fillMaxSize()
                .weight(3F)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .weight(3F)
            ) {
                for (digits in middleDigitRows) {
                    Row(
                        Modifier
                            .fillMaxSize()
                            .weight(1F)
                    ) {
                        for (i in digits) {
                            KeyboardButton(
                                modifier = Modifier
                                    .weight(1F)
                                    .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                                type = KeyboardButtonType.DEFAULT,
                                shape = keyShape,
                                text = i.toString(),
                                onClick = {
                                    onKey(KeyboardAction.PUT_NUMBER, i.toString())
                                    debugProgress = 0
                                    keyFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            )
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxSize()
                        .weight(1F)
                ) {
                    if (toolsExtras.extraZeroButton) {
                        KeyboardButton(
                            modifier = Modifier
                                .weight(1F)
                                .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                            type = KeyboardButtonType.DEFAULT,
                            shape = keyShape,
                            text = "0",
                            onClick = {
                                onKey(KeyboardAction.PUT_NUMBER, "0")
                                debugProgress += 1
                                keyFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        )
                        KeyboardButton(
                            modifier = Modifier
                                .weight(1F)
                                .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                            type = KeyboardButtonType.DEFAULT,
                            shape = keyShape,
                            text = "00",
                            onClick = {
                                onKey(KeyboardAction.PUT_NUMBER, "00")
                                debugProgress += 2
                                keyFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        )
                    } else {
                        KeyboardButton(
                            modifier = Modifier
                                .weight(2F)
                                .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                            type = KeyboardButtonType.DEFAULT,
                            shape = keyShape,
                            text = "0",
                            onClick = {
                                onKey(KeyboardAction.PUT_NUMBER, "0")
                                debugProgress += 1
                                keyFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        )
                    }
                    KeyboardButton(
                        modifier = Modifier
                            .weight(1F)
                            .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                        type = KeyboardButtonType.DEFAULT,
                        shape = keyShape,
                        text = getFloatDivider(),
                        onClick = {
                            onKey(KeyboardAction.SET_DOT, null)
                            debugProgress = if (debugProgress == 8) -1 else 0
                            keyFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    )
                }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .weight(1F)
            ) {
                val fixedSpent = tryConvertStringToNumber(currentRawSpent, maxFractionDigits).join(third = false)

                AnimatedContent(
                    label = "Delete or Apply",
                    targetState = (fixedSpent == "0" || fixedSpent == "0." || fixedSpent == "0.0") && mode === EditMode.EDIT,
                    transitionSpec = {
                        if (targetState && !initialState) {
                            fadeIn(
                                tween(durationMillis = motionDuration(reduceMotion, 250))
                            ) togetherWith fadeOut(
                                tween(durationMillis = motionDuration(reduceMotion, 250))
                            )
                        } else {
                            fadeIn(
                                tween(durationMillis = motionDuration(reduceMotion, 250))
                            ) togetherWith fadeOut(
                                tween(durationMillis = motionDuration(reduceMotion, 250))
                            )
                        }.using(
                            SizeTransform(clip = false)
                        )
                    }
                ) { targetIsDelete ->
                    if (targetIsDelete) {
                        KeyboardButton(
                            modifier = Modifier
                                .weight(1F)
                                .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                            type = KeyboardButtonType.DELETE,
                            shape = keyShape,
                            icon = painterResource(R.drawable.ic_delete_forever),
                            contentDescription = stringResource(R.string.history_actions_delete),
                            onClick = {
                                editorViewModel.editedTransaction?.let {
                                    spendsViewModel.removeSpent(it) { removed ->
                                        // Keep the editor open when the delete failed.
                                        if (removed) editorViewModel.resetEditingSpent()
                                    }
                                }
                                keyFeedback(HapticFeedbackType.LongPress)
                            }
                        )
                    } else {
                        KeyboardButton(
                            modifier = Modifier
                                .weight(1F)
                                .padding(horizontal = BUTTON_GAP, vertical = keyVerticalGap),
                            type = KeyboardButtonType.PRIMARY,
                            shape = keyShape,
                            icon = painterResource(R.drawable.ic_apply),
                            contentDescription = stringResource(R.string.editor_key_apply),
                            onClick = {
                                if (debugProgress == -1) {
                                    editorViewModel.resetEditingSpent()

                                    val currentDebug = appViewModel.isDebug.value ?: false
                                    appViewModel.setIsDebug(!currentDebug)

                                    coroutineScope.launch {
                                        appViewModel.showSnackbar(
                                            "Debug ${
                                                if (currentDebug) {
                                                    "ON"
                                                } else {
                                                    "OFF"
                                                }
                                            }"
                                        )
                                    }

                                    return@KeyboardButton
                                }

                                debugProgress = 0

                                if (editorViewModel.canCommitEditingSpent()) {
                                         // Synchronous guard: a second tap sees COMMITTING_SPENT
                                         // and does nothing instead of inserting a duplicate.
                                         editorViewModel.commitStarted()
                                         val text = editorViewModel.spendText(splitNotes)
                                         if (mode == EditMode.EDIT) {
                                             val edited = editorViewModel.editedTransaction ?: return@KeyboardButton
                                             val newVersionOfSpent =
                                                 edited.copy(
                                                     value = editorViewModel.currentSpent,
                                                     date = editorViewModel.currentDate,
                                                     comment = text.tag,
                                                     note = text.note,
                                                     category = editorViewModel.currentCategory.value,
                                                     paymentMethod = editorViewModel.currentPaymentMethod.value,
                                                     accountId = editorViewModel.currentAccountId.value,
                                                     moodScore = editorViewModel.moodScoreForSave(),
                                                     moodSource = editorViewModel.moodSourceForSave(),
                                                 )

                                             spendsViewModel.editSpent(
                                                 edited,
                                                 newVersionOfSpent,
                                                 learnMerchant = editorViewModel.rememberMerchant.value,
                                             ) { result ->
                                                 if (!result.blocked && !result.saveFailed) editorViewModel.resetEditingSpent()
                                                 else editorViewModel.commitFinished()
                                             }
                                         } else {
                                            spendsViewModel.addSpent(
                                                Transaction(
                                                    type = TransactionType.SPENT,
                                                    value = editorViewModel.currentSpent,
                                                    date = editorViewModel.currentDate,
                                                    comment = text.tag,
                                                    note = text.note,
                                                    category = editorViewModel.currentCategory.value,
                                                    paymentMethod = editorViewModel.currentPaymentMethod.value,
                                                    accountId = editorViewModel.currentAccountId.value,
                                                    moodScore = editorViewModel.moodScoreForSave(),
                                                    moodSource = editorViewModel.moodSourceForSave(),
                                                ),
                                                learnMerchant = editorViewModel.rememberMerchant.value,
                                            ) { result ->
                                                if (!result.blocked && !result.saveFailed && !result.attachmentFailed) {
                                                    appViewModel.activateTutorial(TUTORS.OPEN_HISTORY)
                                                    editorViewModel.resetEditingSpent()
                                                } else {
                                                    editorViewModel.commitFinished()
                                                }
                                            }
                                        }
                                    }
                                keyFeedback(HapticFeedbackType.LongPress)
                            }
                        )
                    }
                }
            }
        }
    }

    voicePending?.let { records ->
        val isBatch = records.size > 1
        val isEditBatch = isBatch && mode == EditMode.EDIT
        var selectedVoiceIndex by remember(records) { mutableStateOf(0) }
        AlertDialog(
            onDismissRequest = {
                voicePending = null
                skipVoiceRecord()
            },
            title = {
                Text(
                    stringResource(
                        when {
                            isEditBatch -> R.string.voice_confirm_edit_batch_title
                            isBatch -> R.string.voice_confirm_batch_title
                            else -> R.string.voice_confirm_title
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (isEditBatch) {
                        Text(
                            text = stringResource(R.string.voice_confirm_edit_batch_explainer),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (isBatch) {
                        records.forEachIndexed { index, record ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isEditBatch) {
                                            Modifier.clickable { selectedVoiceIndex = index }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isEditBatch) {
                                    RadioButton(
                                        selected = selectedVoiceIndex == index,
                                        onClick = { selectedVoiceIndex = index },
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = record.amountString,
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        text = buildString {
                                            if (record.comment.isNotEmpty()) {
                                                append(record.comment)
                                                append(" · ")
                                            }
                                            append(
                                                prettyDate(
                                                    record.date,
                                                    forceShowDate = true,
                                                    forceHideDate = false,
                                                )
                                            )
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        val pending = records.first()
                        Text(
                            text = pending.amountString,
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        if (pending.comment.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = pending.comment,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.voice_confirm_date_label) +
                                ": " + prettyDate(pending.date, forceShowDate = true),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    voiceAiError?.let { error ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                PrimaryAction(
                    onClick = {
                        voicePending = null
                        val selected = if (isEditBatch) {
                            listOf(records[selectedVoiceIndex.coerceIn(records.indices)])
                        } else {
                            records
                        }
                        commitVoiceRecords(selected)
                    }
                ) {
                    Text(
                        stringResource(
                            when {
                                isEditBatch -> R.string.voice_confirm_replace_selected
                                isBatch -> R.string.voice_confirm_add_all
                                else -> R.string.voice_confirm_confirm
                            }
                        )
                    )
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            voicePending = null
                            skipVoiceRecord()
                        }
                    ) {
                        Text(stringResource(R.string.voice_confirm_skip))
                    }
                    TextButton(
                        onClick = { voicePending = null }
                    ) {
                        Text(stringResource(R.string.voice_confirm_modify))
                    }
                }
            },
        )
    }
}

@Composable
internal fun AssistantShortcut(compact: Boolean = false, onClick: () -> Unit) {
    val label = stringResource(R.string.local_ai_chat_title)
    val icon = painterResource(R.drawable.ic_comment)
    val style = LocalAppearance.current.buttonStyle
    val palette = style.palette()
    FilledTonalButton(
        onClick = onClick,
        colors = if (style == ControlStyle.MATERIAL) ButtonDefaults.filledTonalButtonColors()
            else ButtonDefaults.filledTonalButtonColors(containerColor = palette.fill, contentColor = palette.ink),
        border = palette.stroke?.let { androidx.compose.foundation.BorderStroke(1.dp, it) },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = if (compact) label else null, modifier = Modifier.size(20.dp))
        if (compact) return@FilledTonalButton
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun AmountExpressionError.messageRes(): Int = when (this) {
    AmountExpressionError.EMPTY,
    AmountExpressionError.INVALID -> R.string.editor_calc_error_invalid

    AmountExpressionError.DIVISION_BY_ZERO -> R.string.editor_calc_error_division_by_zero
    AmountExpressionError.NEGATIVE -> R.string.editor_calc_error_negative
    AmountExpressionError.TOO_LARGE -> R.string.editor_calc_error_too_large
    AmountExpressionError.TOO_LONG -> R.string.editor_calc_error_too_long
    AmountExpressionError.TOO_DEEP -> R.string.editor_calc_error_too_deep
}

@Preview
@Composable
fun KeyboardPreview() {
    BuckwheatTheme {
        Keyboard()
    }
}
