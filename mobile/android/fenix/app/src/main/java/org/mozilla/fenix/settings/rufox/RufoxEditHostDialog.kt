/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Rufox: a dialog for editing a domain in one of the site lists (Ministry certificates, dark theme
 * exceptions).
 *
 * @param initial The domain as the user should see it, e.g. with Cyrillic letters.
 * @param normalize Turns the typed text into the stored form, or returns null if it isn't a domain.
 * @param onSave Called with the normalized domain.
 * @param onDismiss Called when the dialog is cancelled.
 */
@Composable
internal fun RufoxEditHostDialog(
    initial: String,
    normalize: (String) -> String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var invalid by remember { mutableStateOf(false) }
    val save = {
        val normalized = normalize(text)
        if (normalized == null) {
            invalid = true
        } else {
            onSave(normalized)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painter = painterResource(iconsR.drawable.mozac_ic_globe_24), contentDescription = null) },
        title = { Text(text = stringResource(R.string.rufox_ministry_domain_edit_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                isError = invalid,
                supportingText =
                    if (invalid) {
                        { Text(text = stringResource(R.string.rufox_ministry_domain_invalid)) }
                    } else {
                        null
                    },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = {
            FilledTonalButton(onClick = save, enabled = text.isNotBlank()) {
                Text(text = stringResource(R.string.rufox_cookies_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}
