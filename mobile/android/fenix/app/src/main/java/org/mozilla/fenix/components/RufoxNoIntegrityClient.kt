/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components

import mozilla.components.concept.integrity.IntegrityClient
import mozilla.components.concept.integrity.IntegrityToken

/**
 * Rufox ships without the Google Play Integrity library. Features that ask for an integrity
 * token (Mozilla's VPN and cloud summaries, both removed from Rufox) get a clean failure.
 */
object RufoxNoIntegrityClient : IntegrityClient {
    override suspend fun warmUp(): Boolean = false

    override suspend fun request(): Result<IntegrityToken> =
        Result.failure(UnsupportedOperationException("Google Play Integrity is not included in Rufox"))
}
