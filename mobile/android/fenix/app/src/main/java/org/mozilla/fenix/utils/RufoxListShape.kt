/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val OUTER = 24.dp
private val INNER = 6.dp

/**
 * The shape of one row of a Material 3 Expressive list group: rows sit close together and only the
 * group's ends are fully rounded.
 *
 * @param index The row's place in the group.
 * @param count How many rows the group has.
 */
internal fun rufoxListShape(index: Int, count: Int): Shape {
    val top = if (index == 0) OUTER else INNER
    val bottom = if (index == count - 1) OUTER else INNER
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
