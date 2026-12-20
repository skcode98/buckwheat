package com.danilkinkin.buckwheat.history

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.emptyStateIconGradient
import com.danilkinkin.buckwheat.ui.BuckwheatTheme

@Composable
fun NoSpends(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        EmptyState(
            modifier = Modifier.padding(horizontal = 32.dp),
            icon = painterResource(R.drawable.ic_analytics),
            iconBackground = emptyStateIconGradient(),
            headline = stringResource(R.string.history_empty_headline),
            description = stringResource(R.string.history_empty_desc),
        )
    }
}

@Preview
@Composable
private fun PreviewDefault() {
    BuckwheatTheme {
        NoSpends()
    }
}
