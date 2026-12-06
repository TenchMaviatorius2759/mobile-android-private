/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.support.base.log.logger.Logger

/**
 * Rufox: moves Gecko prefs away from values the settings screen no longer offers.
 *
 * "Referer only to the same host" (network.http.referer.XOriginPolicy = 2) also hid it from the
 * site's own subdomains. Sites like joyreactor.cc keep their videos on img2.joyreactor.cc and serve
 * them only to visitors who came from the site, so their videos failed with "No video with
 * supported format and MIME type found". Such users get "the same site and its subdomains" (1):
 * other sites still don't learn where they came from.
 */
@OptIn(ExperimentalAndroidComponentsApi::class)
internal object RufoxGeckoPrefsMigration {
    private val logger = Logger("RufoxGeckoPrefsMigration")

    internal const val REFERER_POLICY = "network.http.referer.XOriginPolicy"
    private const val REFERER_SAME_HOST = 2
    private const val REFERER_SAME_SITE = 1

    fun apply(engine: Engine) {
        val onError: (Throwable) -> Unit = { logger.warn("Could not update $REFERER_POLICY", it) }
        engine.getBrowserPref(
            REFERER_POLICY,
            onSuccess = { pref ->
                if (pref.value == REFERER_SAME_HOST) {
                    engine.setBrowserPref(REFERER_POLICY, REFERER_SAME_SITE, Branch.USER, onSuccess = {}, onError = onError)
                }
            },
            onError = onError,
        )
    }
}
