package com.danilkinkin.buckwheat.editor.toolbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditMode
import com.danilkinkin.buckwheat.editor.EditStage
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill.RestBudgetPill
import com.danilkinkin.buckwheat.settings.SETTINGS_SHEET
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.wealth.WealthActivity
import com.danilkinkin.buckwheat.wealth.rememberWealthEnabled
import kotlinx.coroutines.launch

@Composable
fun EditorToolbar(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val spacing = LocalAppearance.current.spacing
    val reduceMotion = LocalReduceMotion.current
    val coroutineScope = rememberCoroutineScope()
    val isDebug = appViewModel.isDebug.collectAsStateWithLifecycle(false)
    val mode by editorViewModel.mode.collectAsStateWithLifecycle(EditMode.ADD)
    val wealthEnabled = rememberWealthEnabled()

    val spendsCountScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        editorViewModel.stage.collect {
            if (it === EditStage.COMMITTING_SPENT) {
                coroutineScope.launch {
                    spendsCountScale.animateTo(
                        1.05f,
                        animationSpec = tween(
                            durationMillis = motionDuration(reduceMotion, 20),
                            easing = LinearEasing
                        )
                    )
                    spendsCountScale.animateTo(
                        1f,
                        animationSpec = tween(
                            durationMillis = motionDuration(reduceMotion, 120),
                            easing = LinearEasing,
                        )
                    )
                }
            }
        }
    }

    Row(
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.gutter, end = spacing.gutter, top = 8.dp),
    ) {
        if (isDebug.value) {
            FilledTonalIconButton(
                onClick = { appViewModel.openSheet(PathState(DEBUG_MENU_SHEET)) },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_developer_mode),
                    contentDescription = stringResource(R.string.debug_menu_title),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (mode == EditMode.EDIT) {
            CancelEditSpent()
        } else {
            RestBudgetPill()
        }
        if (wealthEnabled) {
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalIconButton(
                onClick = {
                    context.startActivity(Intent(context, WealthActivity::class.java))
                },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_balance_wallet),
                    contentDescription = stringResource(R.string.wealth_title),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalIconButton(
            onClick = {
                appViewModel.openSheet(PathState(SETTINGS_SHEET))
            },
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.settings_title),
            )
        }
    }
}
