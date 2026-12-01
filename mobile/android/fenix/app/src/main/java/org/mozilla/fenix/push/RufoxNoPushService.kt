/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.push

import android.content.Context
import mozilla.components.concept.push.PushService

/**
 * Firefox delivered push messages through Firebase Cloud Messaging. Rufox ships without the
 * Firebase library, so there is no push channel: site notifications that need push stay off
 * until an alternative (for example UnifiedPush) is added.
 */
class RufoxNoPushService : PushService {
    override fun start(context: Context) = Unit

    override fun stop() = Unit

    override fun deleteToken() = Unit

    override fun isServiceAvailable(context: Context): Boolean = false
}
