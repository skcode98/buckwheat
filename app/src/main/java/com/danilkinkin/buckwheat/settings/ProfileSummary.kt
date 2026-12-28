package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ProfileAvatar
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.ui.LocalAppearance
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * The profile card on the Settings page. It previews exactly what the editor changes
 * (picture, colour, name) and opens the editor sheet.
 */
@Composable
internal fun ProfileSummary(
    profile: ProfileSettings,
    onEdit: () -> Unit,
) {
    val spacing = LocalAppearance.current.spacing
    val editLabel = stringResource(R.string.settings_profile_edit)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = editLabel, onClick = onEdit)
                .padding(
                    start = spacing.gutter,
                    end = spacing.gutter,
                    top = 24.dp,
                    bottom = 24.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.gap),
        ) {
            ProfileAvatar(
                name = profile.name,
                avatarId = profile.avatarId,
                backgroundColor = profile.backgroundColor,
                size = 72.dp,
                initialsStyle = MaterialTheme.typography.titleLarge,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (profile.name.isNotBlank()) {
                    Text(stringResource(R.string.settings_profile_title), style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    text = profile.name.ifBlank { stringResource(R.string.settings_profile_title) },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (profile.bio.isNotBlank()) {
                    Text(profile.bio, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                }
                ProfilePrivacyChip()
            }
            Icon(
                painter = painterResource(R.drawable.ic_edit),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).testTag(PROFILE_EDIT_ICON_TAG),
            )
        }
    }
}

/** Test hook: the trailing pencil is the only node whose bounds prove the name left room. */
internal const val PROFILE_EDIT_ICON_TAG = "profileEditIcon"

/** The one promise the profile makes: it never leaves this device. */
@Composable
internal fun ProfilePrivacyChip(modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = stringResource(R.string.profile_on_device),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
