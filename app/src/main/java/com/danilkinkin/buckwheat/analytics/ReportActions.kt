package com.danilkinkin.buckwheat.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.util.NumberDisplayConfig

@Composable
internal fun ReportActions(
    onPdf: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    spreadsheet: (() -> Unit)?,
    spreadsheetLabel: String,
    pdfEnabled: Boolean = true,
) {
    if (NumberDisplayConfig.maskAmounts) {
        com.danilkinkin.buckwheat.settings.RevealAmounts()
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryAction(
                onClick = onPdf,
                enabled = pdfEnabled,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) { Text(stringResource(R.string.report_pdf)) }
            OutlinedButton(
                onClick = onPrint,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.report_print)) }
        }
        if (spreadsheet != null) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = spreadsheet,
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                ) { Text(spreadsheetLabel) }
                FilledTonalButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_share), null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share_summary))
                }
            }
        } else {
            FilledTonalButton(
                onClick = onShare,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_share), null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_summary))
            }
        }
    }
}
