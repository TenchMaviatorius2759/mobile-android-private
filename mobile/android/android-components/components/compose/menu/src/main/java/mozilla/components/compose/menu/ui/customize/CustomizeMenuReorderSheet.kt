/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.menu.ui.customize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mozilla.components.compose.menu.R
import mozilla.components.compose.menu.store.MenuGroupReorderAction
import mozilla.components.ui.icons.R as iconsR

internal val MenuGroupReorderAction.label: Int
    get() =
        when (this) {
            MenuGroupReorderAction.MOVE_UP -> R.string.mozac_menu_reorder_action_up
            MenuGroupReorderAction.MOVE_DOWN -> R.string.mozac_menu_reorder_action_down
            MenuGroupReorderAction.HIDE -> R.string.mozac_menu_reorder_action_hide
            MenuGroupReorderAction.SHOW -> R.string.mozac_menu_reorder_action_show
        }

private val MenuGroupReorderAction.icon: Int
    get() =
        when (this) {
            MenuGroupReorderAction.MOVE_UP -> iconsR.drawable.mozac_ic_chevron_up_24
            MenuGroupReorderAction.MOVE_DOWN -> iconsR.drawable.mozac_ic_chevron_down_24
            MenuGroupReorderAction.HIDE -> iconsR.drawable.mozac_ic_eye_slash_24
            MenuGroupReorderAction.SHOW -> iconsR.drawable.mozac_ic_eye_24
        }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomizeMenuReorderSheet(
    groupTitle: String,
    actions: List<MenuGroupReorderAction>,
    isEnabled: (MenuGroupReorderAction) -> Boolean,
    onAction: (MenuGroupReorderAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.mozac_menu_reorder_title),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = groupTitle,
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painterResource(iconsR.drawable.mozac_ic_cross_24),
                        contentDescription = stringResource(R.string.mozac_menu_reorder_close),
                    )
                }
            }
            actions.forEach { action ->
                val enabled = isEnabled(action)
                val color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = enabled, role = Role.Button) { onAction(action) }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(action.icon), contentDescription = null, tint = color)
                    Text(stringResource(action.label), color = color, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
