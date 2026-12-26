package com.danilkinkin.buckwheat.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.history.History
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.overrideName
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toDate
import java.time.LocalDate

const val VIEWER_HISTORY_SHEET = "viewerHistory"
const val CATEGORY_HISTORY_SHEET = "categoryHistory"

@Composable
fun ViewerHistory(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    showAllPeriods: Boolean = false,
    budgetOnly: Boolean = false,
    onClose: () -> Unit = {},
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val overrides = LocalCategoryOverrides.current

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { onClose() },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.cancel),
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = when {
                        onlyCategoryKey != null -> when (onlyCategoryKey) {
                            is CategoryKey.BuiltIn ->
                                "${overrides.emoji(onlyCategoryKey.overrideName(), onlyCategoryKey.category.emoji)} ${stringResource(onlyCategoryKey.category.labelRes)}"
                            is CategoryKey.Custom -> onlyCategoryKey.name
                        }
                        onlyDay != null -> prettyDate(
                            onlyDay.toDate(),
                            showTime = false,
                            forceShowDate = true,
                        )
                        else -> stringResource(R.string.history_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
            }
            History(
                readOnly = true,
                onlyDay = onlyDay,
                onlyCategoryKey = onlyCategoryKey,
                showAllPeriods = showAllPeriods,
                budgetOnly = budgetOnly,
            )
        }
    }
}
