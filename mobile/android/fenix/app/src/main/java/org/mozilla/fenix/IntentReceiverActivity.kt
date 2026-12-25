package org.mozilla.fenix

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.StrictMode
import android.view.ContextThemeWrapper
import androidx.annotation.VisibleForTesting
import androidx.browser.customtabs.CustomTabsIntent
import com.google.android.material.bottomsheet.BottomSheetDialog
import mozilla.appservices.fxaclient.contentUrl
import mozilla.components.browser.state.state.SessionState
import mozilla.components.concept.engine.EngineSession.LoadUrlFlags
import mozilla.components.feature.customtabs.isTrustedWebActivityIntent
import mozilla.components.feature.intent.ext.sanitize
import mozilla.components.feature.intent.processing.IntentProcessor
import mozilla.components.feature.intent.processing.TabIntentProcessor.Companion.EXTRA_APP_LINK_LAUNCH_TYPE
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.ktx.kotlin.isSameOriginAs
import mozilla.components.support.utils.EXTRA_ACTIVITY_REFERRER_CATEGORY
import mozilla.components.support.utils.EXTRA_ACTIVITY_REFERRER_PACKAGE
import mozilla.components.support.utils.INTENT_TYPE_PDF
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import mozilla.components.support.utils.toSafeIntent
import org.mozilla.fenix.GleanMetrics.Events
import org.mozilla.fenix.GleanMetrics.SyncAuth
import org.mozilla.fenix.HomeActivity.Companion.PRIVATE_BROWSING_MODE
import org.mozilla.fenix.components.FxaServer
import org.mozilla.fenix.components.IntentProcessorType
import org.mozilla.fenix.components.getType
import org.mozilla.fenix.customtabs.EXTRA_IS_SANDBOX_CUSTOM_TAB
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.isIntentInternal
import org.mozilla.fenix.perf.MarkersActivityLifecycleCallbacks
import org.mozilla.fenix.perf.StartupTimeline
import org.mozilla.fenix.settings.SupportUtils
import org.mozilla.fenix.shortcut.NewTabShortcutIntentProcessor
import org.mozilla.fenix.shortcut.UninstallShortcutIntentProcessor

class IntentReceiverActivity : Activity() {

    private val logger = Logger("IntentReceiverActivity")
    private var chooserDialog: BottomSheetDialog? = null

    @VisibleForTesting
    override fun onCreate(savedInstanceState: Bundle?) {
        val startTimeProfiler = components.core.engine.profiler?.getProfilerTime()

        val intent = intent?.let { Intent(it) } ?: Intent()
        intent.sanitize().stripUnwantedFlags()

        if (intent.dataString != null) {
            val type = components.appLinkIntentLaunchTypeProvider.getExternalIntentLaunchType(HomeActivity::class.java)
            intent.putExtra(EXTRA_APP_LINK_LAUNCH_TYPE, type)
        }

        components.strictMode.allowViolation(StrictMode::allowThreadDiskReads) {
            super.onCreate(savedInstanceState)
        }

        val promptUri = promptExternalLinkUri(intent)
        if (promptUri != null) {
            chooserDialog =
                RufoxExternalLinkChooserDialog.show(
                    activity = this,
                    uri = promptUri,
                    onPick = { isPrivate, containerContextId ->
                        chooserDialog = null
                        intent.stripCustomTabExtras()
                        processIntent(
                            intent = intent,
                            overridePrivate = isPrivate,
                            containerContextId = containerContextId,
                        )
                    },
                    onCancel = {
                        chooserDialog = null
                        finish()
                    },
                )
        } else {
            processIntent(intent)
        }

        components.core.engine.profiler?.addMarker(
            MarkersActivityLifecycleCallbacks.MARKER_NAME,
            startTimeProfiler,
            "IntentReceiverActivity.onCreate",
        )
        StartupTimeline.onActivityCreateEndIntentReceiver()
    }

    override fun onDestroy() {
        chooserDialog?.setOnDismissListener(null)
        chooserDialog?.dismiss()
        chooserDialog = null
        super.onDestroy()
    }

    private fun promptExternalLinkUri(intent: Intent): Uri? {
        if (!components.settings.rufoxAskExternalLinkMode || components.settings.openLinksInAPrivateTab) {
            return null
        }
        if (intent.action != Intent.ACTION_VIEW) return null
        if (intent.type == INTENT_TYPE_PDF) return null
        if (intent.hasExtra(PRIVATE_BROWSING_MODE)) return null
        if (intent.getBooleanExtra(EXTRA_IS_SANDBOX_CUSTOM_TAB, false)) return null
        if (isTrustedWebActivityIntent(intent)) return null
        if (this.isIntentInternal() || isLaunchedBySelf()) return null
        val data = intent.toSafeIntent().data ?: return null
        val scheme = data.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (isFxaPairingLink(data, fxaServerUrl())) return null
        return data
    }

    private fun isLaunchedBySelf(): Boolean =
        runCatching { referrer?.host == packageName }.getOrDefault(false)

    @JvmOverloads
    fun processIntent(
        intent: Intent,
        overridePrivate: Boolean? = null,
        containerContextId: String? = null,
    ) {
        val data = intent.toSafeIntent().data
        if (intent.action == Intent.ACTION_VIEW && data != null && isFxaPairingLink(data, fxaServerUrl())) {
            SyncAuth.pairingLinkOpened.record(
                SyncAuth.PairingLinkOpenedExtra(
                    campaignAttributed = components.settings.isUserPairingCampaignAttributed
                )
            )
            launchAuthCustomTab(data)
            return
        }

        if (containerContextId != null && data != null) {
            Events.openedLink.record(Events.OpenedLinkExtra("NORMAL"))
            components.useCases.tabsUseCases.addTab(
                url = data.toString(),
                selectTab = true,
                startLoading = true,
                flags = LoadUrlFlags.external(),
                contextId = containerContextId,
                source = SessionState.Source.External.ActionView(null),
                private = false,
            )
            val launchIntent =
                Intent(this, HomeActivity::class.java).apply {
                    putExtra(PRIVATE_BROWSING_MODE, false)
                    putExtra(HomeActivity.OPEN_TO_BROWSER, true)
                }
            components.strictMode.allowViolation(StrictMode::allowThreadDiskReads) {
                startActivity(launchIntent)
            }
            finish()
            return
        }

        var private =
            overridePrivate
                ?: if (components.settings.openLinksInAPrivateTab) {
                    true
                } else {
                    intent.getBooleanExtra(PRIVATE_BROWSING_MODE, false)
                }
        intent.putExtra(PRIVATE_BROWSING_MODE, private)
        if (private) {
            Events.openedLink.record(Events.OpenedLinkExtra("PRIVATE"))
        } else {
            Events.openedLink.record(Events.OpenedLinkExtra("NORMAL"))
        }

        addReferrerInformation(intent)

        if (intent.type == INTENT_TYPE_PDF) {
            val referrerIsFenix = this.isIntentInternal()
            Events.openedExtPdf.record(Events.OpenedExtPdfExtra(referrerIsFenix))
            if (!referrerIsFenix) {
                data?.let(::persistUriReadPermission)
            }
        }

        val processor = getIntentProcessors(private).firstOrNull { it.process(intent) }
        val intentProcessorType = components.intentProcessors.getType(processor)

        if (intentProcessorType.shouldOpenToBrowser(intent)) {
            components.core.engine.speculativeCreateSession(private = private)
        }

        launch(intent, intentProcessorType)
    }

    private fun fxaServerUrl(): String = FxaServer.config(this).server.contentUrl()

    private fun persistUriReadPermission(uri: Uri) {
        try {
            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION
            contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (securityException: SecurityException) {
            logger.debug("UriPermission could not be persisted", securityException)
        }
    }

    @VisibleForTesting
    internal fun launch(intent: Intent, intentProcessorType: IntentProcessorType) {
        intent.setClassName(applicationContext, intentProcessorType.activityClassName)

        if (!intent.hasExtra(HomeActivity.OPEN_TO_BROWSER)) {
            intent.putExtra(
                HomeActivity.OPEN_TO_BROWSER,
                intentProcessorType.shouldOpenToBrowser(intent),
            )
        }
        components.strictMode.allowViolation(StrictMode::allowThreadDiskReads) {
            startActivity(intent)
        }
        finish()
    }

    @VisibleForTesting
    internal fun launchAuthCustomTab(pairingUrl: Uri) {
        val themedContext = ContextThemeWrapper(this, R.style.NormalTheme)
        val intent = SupportUtils.createAuthCustomTabIntent(themedContext, pairingUrl.toString())
        components.strictMode.allowViolation(StrictMode::allowThreadDiskReads) {
            startActivity(intent)
        }
        finish()
    }

    private fun getIntentProcessors(private: Boolean): List<IntentProcessor> {
        val modeDependentProcessors =
            if (private) {
                listOf(
                    components.intentProcessors.privateCustomTabIntentProcessor,
                    components.intentProcessors.privateIntentProcessor,
                )
            } else {
                listOf(
                    components.intentProcessors.customTabIntentProcessor,
                    components.intentProcessors.intentProcessor,
                )
            }

        return components.intentProcessors.externalAppIntentProcessors +
            components.intentProcessors.fennecPageShortcutIntentProcessor +
            components.intentProcessors.externalDeepLinkIntentProcessor +
            components.intentProcessors.webNotificationsIntentProcessor +
            components.intentProcessors.passwordManagerIntentProcessor +
            modeDependentProcessors +
            NewTabShortcutIntentProcessor(components.settings.enableHomepageAsNewTab) +
            UninstallShortcutIntentProcessor()
    }

    private fun addReferrerInformation(intent: Intent) {
        @Suppress("TooGenericExceptionCaught")
        val r =
            try {
                referrer
            } catch (_: RuntimeException) {
                return
            } ?: return
        intent.putExtra(EXTRA_ACTIVITY_REFERRER_PACKAGE, r.host)
        r.host?.let { host ->
            try {
                val category = packageManagerCompatHelper.getApplicationInfoCompat(host, 0).category
                intent.putExtra(EXTRA_ACTIVITY_REFERRER_CATEGORY, category)
            } catch (_: PackageManager.NameNotFoundException) {
                Unit
            }
        }
    }
}

private fun Intent.stripUnwantedFlags() {
    flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
    flags = flags and Intent.FLAG_ACTIVITY_CLEAR_TASK.inv()
    flags = flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS.inv()
}

private fun Intent.stripCustomTabExtras() {
    removeExtra(CustomTabsIntent.EXTRA_SESSION)
    val keys = extras?.keySet()?.toList().orEmpty()
    for (key in keys) {
        if (
            key.startsWith("android.support.customtabs.") ||
                key.startsWith("androidx.browser.customtabs.")
        ) {
            removeExtra(key)
        }
    }
}

private const val FXA_PAIRING_PATH = "/pair"

@VisibleForTesting
internal fun isFxaPairingLink(uri: Uri, fxaServerUrl: String): Boolean =
    uri.toString().lowercase().isSameOriginAs(fxaServerUrl) && uri.path == FXA_PAIRING_PATH
