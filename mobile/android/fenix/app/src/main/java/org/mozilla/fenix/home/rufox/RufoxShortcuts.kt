/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import mozilla.components.support.ktx.kotlin.toNormalizedUrl
import mozilla.components.support.ktx.util.URLStringUtils
import org.mozilla.fenix.R

internal object RufoxShortcuts {
    const val MAX_TITLE = 64
    private const val MAX_URL = 2048

    fun isWebUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    /**
     * Turns what the user typed into a site address. Only http and https are accepted, so a
     * shortcut can never run javascript: or open a local file.
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.length > MAX_URL || !URLStringUtils.isURLLike(text)) return null
        return text.toNormalizedUrl().takeIf { isWebUrl(it) && it.toUri().host?.isNotEmpty() == true }
    }

    fun displayHost(url: String): String =
        url.toUri().host?.removePrefix("www.")?.takeIf { it.isNotEmpty() } ?: url
}

/**
 * Add or edit a home page shortcut.
 *
 * @param initialTitle The current name, empty for a new shortcut.
 * @param initialUrl The current address, empty for a new shortcut.
 * @param isNew Whether a shortcut is being added.
 * @param onSave Called with a trimmed name (the host if left empty) and a normalized address.
 * @param onDismiss Called when the dialog is closed without saving.
 */
@Composable
internal fun RufoxShortcutDialog(
    initialTitle: String,
    initialUrl: String,
    isNew: Boolean,
    onSave: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var showError by remember { mutableStateOf(false) }

    fun save() {
        val normalized = RufoxShortcuts.normalize(url)
        if (normalized == null) {
            showError = true
            return
        }
        val name = title.trim().take(RufoxShortcuts.MAX_TITLE).ifEmpty { RufoxShortcuts.displayHost(normalized) }
        onSave(name, normalized)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isNew) R.string.rufox_home_shortcut_add_title else R.string.rufox_home_shortcut_edit_title,
                ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(RufoxShortcuts.MAX_TITLE) },
                    label = { Text(text = stringResource(R.string.rufox_home_shortcut_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        showError = false
                    },
                    label = { Text(text = stringResource(R.string.rufox_home_shortcut_url)) },
                    singleLine = true,
                    isError = showError,
                    supportingText =
                        if (showError) {
                            { Text(text = stringResource(R.string.rufox_home_shortcut_url_invalid)) }
                        } else {
                            null
                        },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = ::save, enabled = url.isNotBlank()) {
                Text(text = stringResource(R.string.rufox_home_shortcut_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}
