/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components

import android.content.Context
import mozilla.components.concept.fetch.Client
import mozilla.components.service.glean.net.PingUploader
import mozilla.components.support.base.log.logger.Logger
import mozilla.telemetry.glean.Glean
import mozilla.telemetry.glean.config.Configuration
import mozilla.telemetry.glean.net.CapablePingUploadRequest
import mozilla.telemetry.glean.net.HttpStatus
import mozilla.telemetry.glean.net.UploadResult
import org.mozilla.experiments.nimbus.Nimbus.Pings as NimbusPings
import org.mozilla.fenix.BuildConfig
import org.mozilla.fenix.GleanMetrics.GleanBuildInfo
import org.mozilla.fenix.GleanMetrics.Pings
import org.mozilla.fenix.debugsettings.gleandebugtools.DefaultGleanDebugToolsStorage
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.setCustomEndpointIfAvailable
import org.mozilla.fenix.nimbus.FxNimbus

/**
 * Helper function to initialize Glean.
 *
 * [applicationContext] the application context required for glean initialization. [logger] the logger to send logs
 * about initializing Glean. [isTelemetryUploadEnabled] indicate if telemetry should be enabled to be uploaded. [client]
 * an instance of [Client] used to upload metrics.
 */
@Suppress("UNUSED_PARAMETER")
fun initializeGlean(applicationContext: Context, logger: Logger, isTelemetryUploadEnabled: Boolean, client: Client) {
    logger.debug("Initializing Glean (uploadEnabled=false)")

    // rurefox: telemetry is never uploaded. Even if upload gets enabled later, pings only go to localhost.
    val customEndpoint = NO_UPLOAD_ENDPOINT

    val configuration =
        Configuration(
            channel = BuildConfig.BUILD_TYPE,
            // rurefox: pings are dropped right here and never reach the network, not even localhost.
            // Glean still queues some (for example the deletion request after upload is turned off);
            // reporting them as delivered stops the endless retries seen in the log.
            httpClient = DiscardingPingUploader,
            enableEventTimestamps = FxNimbus.features.glean.value().enableEventTimestamps,
            delayPingLifetimeIo = FxNimbus.features.glean.value().delayPingLifetimeIo,
            pingLifetimeThreshold = FxNimbus.features.glean.value().pingLifetimeThreshold,
            pingLifetimeMaxTime = FxNimbus.features.glean.value().pingLifetimeMaxTime,
        )

    // Since Glean v63.0.0, custom pings need to be registered prior to Glean init
    // in order to ensure they are enabled and able to collect data.
    // See https://bugzilla.mozilla.org/1934931 for more information.
    Glean.registerPings(Pings)
    Glean.registerPings(NimbusPings.nimbusTargetingContext)

    // Set the metric configuration from Nimbus.
    Glean.applyServerKnobsConfig(FxNimbus.features.glean.value().gleanMetricConfiguration.toJSONObject().toString())

    Glean.initialize(
        applicationContext = applicationContext,
        configuration = configuration.setCustomEndpointIfAvailable(customEndpoint),
        uploadEnabled = false,
        buildInfo = GleanBuildInfo.buildInfo,
    )

    // Re-apply any debug view tag persisted from a previous run so it survives the restart (Nightly/Debug only).
    DefaultGleanDebugToolsStorage.restorePersistedDebugViewTag(applicationContext.components.settings)
}

private const val NO_UPLOAD_ENDPOINT = "https://127.0.0.1"

/** Accepts every ping and throws it away. */
private object DiscardingPingUploader : PingUploader {
    override fun upload(request: CapablePingUploadRequest): UploadResult = HttpStatus(HTTP_OK)
}

private const val HTTP_OK = 200
