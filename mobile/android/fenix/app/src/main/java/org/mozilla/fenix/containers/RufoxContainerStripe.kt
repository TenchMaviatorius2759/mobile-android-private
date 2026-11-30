/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.containers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import mozilla.components.browser.state.selector.findTab
import org.mozilla.fenix.FenixApplication

/**
 * A thin coloured line marking a tab that lives in a container. Draws nothing for ordinary tabs.
 * A tab's container never changes, so it is looked up once per tab id.
 *
 * @param tabId The id of the tab in the browser store.
 * @param modifier The [Modifier] applied to the line.
 */
@Composable
internal fun RufoxContainerStripe(tabId: String, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) return
    val context = LocalContext.current
    val container = remember(tabId) {
        val store = (context.applicationContext as? FenixApplication)?.components?.core?.store
        RufoxContainers.find(store?.state?.findTab(tabId)?.contextId)
    } ?: return

    Box(modifier = modifier.fillMaxWidth().height(3.dp).background(container.color))
}
