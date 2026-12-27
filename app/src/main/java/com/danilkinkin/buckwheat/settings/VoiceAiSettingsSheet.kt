package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.layout.heightIn
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.SheetHeading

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ai.AiBackendConfig
import com.danilkinkin.buckwheat.ai.AiRouterResult
import com.danilkinkin.buckwheat.ai.GOOGLE_RECEIPT_MODEL
import com.danilkinkin.buckwheat.ai.GOOGLE_RECEIPT_URL
import com.danilkinkin.buckwheat.ai.maskReceiptImages
import com.danilkinkin.buckwheat.ai.maskReceiptImagesStoreKey
import com.danilkinkin.buckwheat.ai.testAiConnection
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.categories.SpendCategoriesViewModel
import com.danilkinkin.buckwheat.di.geminiApiKeyStoreKey
import com.danilkinkin.buckwheat.di.voiceAiApiKeyStoreKey
import com.danilkinkin.buckwheat.di.voiceAiProviderUrlStoreKey
import com.danilkinkin.buckwheat.keyboard.isValidAiProviderUrl
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.colorGood
import com.danilkinkin.buckwheat.util.combineColors
import com.danilkinkin.buckwheat.util.isNetworkAvailable
import com.danilkinkin.buckwheat.util.SecurePreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

const val VOICE_AI_SETTINGS_SHEET = "voiceAiSettings"

@Composable
fun VoiceAiSettingsSheet(
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Never put credentials or a pasted URL containing credentials in saved instance state.
    var apiKey by remember { mutableStateOf("") }
    var providerUrl by remember { mutableStateOf("") }
    var geminiApiKey by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<AiRouterResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var geminiTestResult by remember { mutableStateOf<AiRouterResult?>(null) }
    var geminiTesting by remember { mutableStateOf(false) }

    var loaded by remember { mutableStateOf(false) }
    var unreadableKey by remember { mutableStateOf(false) }
    var unreadableGemini by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (loaded) return@LaunchedEffect
        val prefs = context.settingsDataStore.data.first()
        val (voice, gemini) = withContext(Dispatchers.IO) {
            SecurePreferences.decrypt(prefs[voiceAiApiKeyStoreKey]) to
                SecurePreferences.decrypt(prefs[geminiApiKeyStoreKey])
        }
        apiKey = voice
        providerUrl = prefs[voiceAiProviderUrlStoreKey].orEmpty()
        geminiApiKey = gemini
        unreadableKey = voice.isEmpty() && !prefs[voiceAiApiKeyStoreKey].isNullOrEmpty()
        unreadableGemini = gemini.isEmpty() && !prefs[geminiApiKeyStoreKey].isNullOrEmpty()
        loaded = true
    }

    fun runTest() {
        if (testing || !loaded) return
        val url = providerUrl.trim()
        val key = apiKey.trim()
        testing = true
        testResult = null
        coroutineScope.launch {
            val result = testAiConnection(
                AiBackendConfig(
                    url = url,
                    apiKey = key,
                    model = "",
                ),
                online = isNetworkAvailable(context),
            )
            if (url == providerUrl.trim() && key == apiKey.trim()) testResult = result
            testing = false
        }
    }

    // Same connection check for the Gemini key, against the exact endpoint and model the
    // receipt vision path uses, so a green dot here means receipt scanning can work.
    fun runGeminiTest() {
        if (geminiTesting || !loaded) return
        val key = geminiApiKey.trim()
        geminiTesting = true
        geminiTestResult = null
        coroutineScope.launch {
            val result = testAiConnection(
                AiBackendConfig(
                    url = GOOGLE_RECEIPT_URL,
                    apiKey = key,
                    model = GOOGLE_RECEIPT_MODEL,
                ),
                online = isNetworkAvailable(context),
            )
            if (key == geminiApiKey.trim()) geminiTestResult = result
            geminiTesting = false
        }
    }

    fun save() {
        if (!loaded || saving) return
        coroutineScope.launch {
            val url = providerUrl.trim()
            val key = apiKey.trim()
            val geminiKey = geminiApiKey.trim()
            if (url.isNotBlank() && !isValidAiProviderUrl(url)) {
                appViewModel.showSnackbar(
                    context.getString(R.string.voice_ai_invalid_url)
                )
                return@launch
            }
            saving = true
            try {
                val (voice, gemini) = withContext(Dispatchers.IO) {
                    SecurePreferences.encrypt(key) to SecurePreferences.encrypt(geminiKey)
                }
                if (voice == null || gemini == null) {
                    appViewModel.showSnackbar(context.getString(R.string.voice_ai_save_failed))
                    return@launch
                }
                context.settingsDataStore.edit { prefs ->
                    if (voice.isNotEmpty()) prefs[voiceAiApiKeyStoreKey] = voice
                    else if (!unreadableKey) prefs.remove(voiceAiApiKeyStoreKey)
                    if (url.isBlank()) prefs.remove(voiceAiProviderUrlStoreKey)
                    else prefs[voiceAiProviderUrlStoreKey] = url
                    if (gemini.isNotEmpty()) prefs[geminiApiKeyStoreKey] = gemini
                    else if (!unreadableGemini) prefs.remove(geminiApiKeyStoreKey)
                }
                if (voice.isNotEmpty()) unreadableKey = false
                if (gemini.isNotEmpty()) unreadableGemini = false
                appViewModel.showSnackbar(context.getString(R.string.voice_ai_saved))
            } catch (_: java.io.IOException) {
                appViewModel.showSnackbar(context.getString(R.string.voice_ai_save_failed))
            } finally {
                saving = false
            }
        }
    }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.ai_engine_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight)
            ) {
                ReceiptImageMaskingSetting()
                CategoryAutoAssignSetting()
                Text(
                    text = stringResource(R.string.ai_backend_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                )
                if (unreadableKey || unreadableGemini) {
                    Text(stringResource(R.string.voice_ai_unreadable_key), Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.error)
                }
                if (loaded) AiBackendCard(
                    apiKey = apiKey,
                    providerUrl = providerUrl,
                    geminiApiKey = geminiApiKey,
                    onApiKeyChange = { apiKey = it; testResult = null },
                    onProviderUrlChange = { providerUrl = it; testResult = null },
                    onGeminiApiKeyChange = { geminiApiKey = it; geminiTestResult = null },
                    isTesting = testing,
                    testResult = testResult,
                    onTest = { runTest() },
                    isGeminiTesting = geminiTesting,
                    geminiTestResult = geminiTestResult,
                    onGeminiTest = { runGeminiTest() },
                )
                PrimaryAction(
                    onClick = { save() },
                    enabled = loaded && !saving && (providerUrl.isBlank() || isValidAiProviderUrl(providerUrl.trim())),
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                ) {
                    Text(stringResource(R.string.save_api_key))
                }
                Text(
                    text = stringResource(R.string.voice_ai_fallback_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun AiBackendCard(
    apiKey: String,
    providerUrl: String,
    geminiApiKey: String,
    onApiKeyChange: (String) -> Unit,
    onProviderUrlChange: (String) -> Unit,
    onGeminiApiKeyChange: (String) -> Unit,
    isTesting: Boolean,
    testResult: AiRouterResult?,
    onTest: () -> Unit,
    isGeminiTesting: Boolean,
    geminiTestResult: AiRouterResult?,
    onGeminiTest: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_backend_connection),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = stringResource(R.string.ai_backend_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AiTestDot(
                    isTesting = isTesting,
                    testResult = testResult,
                    onTest = onTest,
                )
            }
            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = providerUrl,
                onValueChange = onProviderUrlChange,
                label = { Text(stringResource(R.string.voice_ai_provider_url)) },
                placeholder = { Text(stringResource(R.string.voice_ai_url_example)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                isError = providerUrl.isNotBlank() && !isValidAiProviderUrl(providerUrl),
                supportingText = {
                    if (providerUrl.isNotBlank() && !isValidAiProviderUrl(providerUrl)) {
                        Text(stringResource(R.string.voice_ai_invalid_url))
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(stringResource(R.string.voice_ai_api_key)) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
            AiTestResultText(testResult)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gemini_section_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = stringResource(R.string.gemini_api_key_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AiTestDot(
                    isTesting = isGeminiTesting,
                    testResult = geminiTestResult,
                    onTest = onGeminiTest,
                )
            }
            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = geminiApiKey,
                onValueChange = onGeminiApiKeyChange,
                label = { Text(stringResource(R.string.gemini_api_key_title)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
            AiTestResultText(geminiTestResult)
        }
    }
}

@Composable
private fun AiTestResultText(result: AiRouterResult?) {
    when (result) {
        is AiRouterResult.Success -> Text(
            text = stringResource(R.string.voice_ai_test_success, result.text),
            style = MaterialTheme.typography.bodySmall,
            color = colorGood,
            modifier = Modifier.padding(top = 8.dp),
        )
        is AiRouterResult.Failure -> Text(
            text = stringResource(R.string.voice_ai_test_failed, result.message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp),
        )
        AiRouterResult.NotConfigured -> Unit
        null -> Unit
    }
}

// The connection test as a tiny check-circle button: untested shows a plain check, during the test
// a small spinner, and after a run a solid 8dp dot — green when the backend answered, red when it
// failed. The underlying test never throws, so the dot just stays neutral if nothing is configured.
@Composable
private fun AiTestDot(
    isTesting: Boolean,
    testResult: AiRouterResult?,
    onTest: () -> Unit,
) {
    val dotColor = when (testResult) {
        is AiRouterResult.Success -> colorGood
        is AiRouterResult.Failure -> MaterialTheme.colorScheme.error
        else -> null
    }
    Box(
        modifier = Modifier
            .padding(start = 4.dp)
            .size(32.dp)
            .clip(CircleShape)
            .clickable(enabled = !isTesting, onClick = onTest),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isTesting -> CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
            )
            dotColor != null -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            else -> Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = stringResource(R.string.voice_ai_test_connection),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Cloud receipt AI gets the bounded full image when this is off; on keeps the
// price-row mask. Read by both screenshot import and bill scanning.
@Composable
private fun ReceiptImageMaskingSetting() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        enabled = maskReceiptImages(context.settingsDataStore.data.first())
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        coroutineScope.launch {
            context.settingsDataStore.edit { it[maskReceiptImagesStoreKey] = value }
        }
    }

    ButtonRow(
        icon = painterResource(R.drawable.ic_receipt),
        text = stringResource(R.string.receipt_ai_masking_title),
        description = stringResource(R.string.receipt_ai_masking_description),
        onClick = { setEnabled(!enabled) },
        endContent = {
            Switch(checked = enabled, onCheckedChange = { setEnabled(it) })
        },
    )
}

@Preview(name = "Default")
@Composable
private fun PreviewDefault() {
    BuckwheatTheme {
        VoiceAiSettingsSheet()
    }
}

// Manual trigger for the shared background categorization pass: offline keywords first, then AI
// for anything still uncategorized. Already-categorized spends are skipped (see CategoryAssigner).
// The pass runs on an application-scoped coroutine so it keeps going after this sheet closes.
@Composable
private fun CategoryAutoAssignSetting(
    spendCategoriesViewModel: SpendCategoriesViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isCategorizing by spendCategoriesViewModel.isCategorizing.collectAsStateWithLifecycle()
    val uncategorizedCount by spendCategoriesViewModel.uncategorizedCount.collectAsStateWithLifecycle()

    val iconTint = contentColorFor(
        combineColors(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.surfaceVariant,
            angle = 0.3F,
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .padding(end = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_label),
                    tint = iconTint,
                    contentDescription = null,
                )
            }
            Text(
                text = stringResource(R.string.category_auto_run_title),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            PrimaryAction(
                onClick = {
                    spendCategoriesViewModel.categorizeUncategorized()
                    coroutineScope.launch {
                        appViewModel.showSnackbar(context.getString(R.string.category_auto_started))
                    }
                },
                enabled = !isCategorizing,
            ) {
                Text(
                    text = if (isCategorizing) {
                        stringResource(R.string.category_auto_running)
                    } else {
                        stringResource(R.string.category_auto_run)
                    }
                )
            }
        }
        Text(
            text = stringResource(R.string.category_auto_run_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 56.dp, bottom = 8.dp),
        )
        when {
            isCategorizing -> {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            uncategorizedCount > 0 -> {
                Text(
                    text = stringResource(R.string.category_auto_pending, uncategorizedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 56.dp, bottom = 8.dp),
                )
            }
            else -> {
                Text(
                    text = stringResource(R.string.category_auto_all_done),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorGood,
                    modifier = Modifier.padding(start = 56.dp, bottom = 8.dp),
                )
            }
        }
    }
}
