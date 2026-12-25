package com.danilkinkin.buckwheat.settings

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.edit
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.di.aiIntelligenceEnabledStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.launch

// Master switch for every AI-powered feature (voice-AI parsing and AI spend categorization).
// Off disables both network calls — the offline keyword parser/classifier stands in.
// Rendered with the shared ButtonRow so it lines up with every other settings row.
@Composable
fun AiIntelligenceSetting() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(true) }

    // Observe the store instead of reading once: a toggle racing the first read
    // must not be overwritten by the stale stored value.
    LaunchedEffect(Unit) {
        context.settingsDataStore.data.collect { prefs ->
            enabled = prefs[aiIntelligenceEnabledStoreKey] ?: true
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        coroutineScope.launch {
            context.settingsDataStore.edit { it[aiIntelligenceEnabledStoreKey] = value }
        }
    }

    ButtonRow(
        icon = painterResource(R.drawable.ic_mic),
        text = stringResource(R.string.ai_intelligence_title),
        description = stringResource(R.string.ai_intelligence_description),
        onClick = { setEnabled(!enabled) },
        endContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { setEnabled(it) },
            )
        },
    )
}