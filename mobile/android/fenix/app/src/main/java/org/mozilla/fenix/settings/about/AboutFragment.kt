/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.about

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.pm.PackageInfoCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.navigation.fragment.findNavController
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import org.mozilla.fenix.BuildConfig
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.settings.about.AboutItemType.LICENSING_INFO
import org.mozilla.fenix.settings.about.AboutItemType.PRIVACY_NOTICE
import org.mozilla.fenix.settings.about.AboutItemType.RIGHTS
import org.mozilla.fenix.settings.about.AboutItemType.SUPPORT
import org.mozilla.fenix.settings.about.AboutItemType.WHATS_NEW
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.Settings
import org.mozilla.fenix.whatsnew.WhatsNew
import org.mozilla.geckoview.BuildConfig as GeckoViewBuildConfig

/** Displays the logo and information about the app, including library versions. */
class AboutFragment(private val toastHandler: ToastHandler = DefaultToastHandler()) :
    Fragment(), AboutPageListener, SystemInsetsPaddedFragment {

    private lateinit var appName: String
    private var secretDebugMenuTrigger: SecretDebugMenuTrigger? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        appName = getString(R.string.app_name)
        val settings = requireContext().components.settings
        val trigger =
            SecretDebugMenuTrigger(
                onLogoClicked = { clicksLeft -> onLogoClicked(requireContext(), clicksLeft) },
                onDebugMenuActivated = { onDebugMenuActivated(requireContext(), settings) },
            )
        secretDebugMenuTrigger = trigger
        lifecycle.addObserver(trigger)

        val info = buildInfo()
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    RufoxAboutScreen(
                        info = info,
                        onLogoClick = {
                            if (!settings.showSecretDebugMenuThisSession) trigger.onClick()
                        },
                        onCopyInfo = { copyInfo(info) },
                        onItemClick = ::onAboutItemClicked,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.preferences_about, appName))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        secretDebugMenuTrigger?.let { lifecycle.removeObserver(it) }
        secretDebugMenuTrigger = null
    }

    /**
     * Sets up the secret debug menu trigger.
     *
     * This function configures a secret debug menu that can be activated by multiple clicks on the view. It uses a
     * [SecretDebugMenuTrigger] to handle the click detection and menu activation.
     *
     * The [SecretDebugMenuTrigger] also observes the provided [Lifecycle] to properly handle lifecycle events.
     *
     * @param view The [View] that will trigger the debug menu when clicked.
     * @param settings The [Settings] object used to determine if the secret debug menu should be enabled this session.
     *   If `showSecretDebugMenuThisSession` is true, the debug menu trigger will be disabled.
     * @param lifecycle The [Lifecycle] of the component to which this debug menu is attached. This is used to add the
     *   [SecretDebugMenuTrigger] as an observer, allowing it to react to lifecycle events.
     * @see SecretDebugMenuTrigger
     * @see Settings
     * @see Lifecycle
     */
    @VisibleForTesting
    internal fun setupDebugMenu(view: View, settings: Settings, lifecycle: Lifecycle) {
        val secretDebugMenuTrigger =
            SecretDebugMenuTrigger(
                onLogoClicked = { clicksLeft -> onLogoClicked(view.context, clicksLeft) },
                onDebugMenuActivated = { onDebugMenuActivated(view.context, settings) },
            )

        if (!settings.showSecretDebugMenuThisSession) {
            view.setOnClickListener {
                secretDebugMenuTrigger.onClick()
            }
        }

        lifecycle.addObserver(secretDebugMenuTrigger)
    }

    /** Handles a click on the application logo, which is used as part of the debug menu activation process. */
    @VisibleForTesting
    internal fun onLogoClicked(context: Context, clicksLeft: Int) {
        toastHandler.showToast(
            context,
            context.getString(R.string.about_debug_menu_toast_progress, clicksLeft),
            Toast.LENGTH_SHORT,
        )
    }

    /** Handles the activation of the debug menu. */
    @VisibleForTesting
    internal fun onDebugMenuActivated(context: Context, settings: Settings) {
        settings.showSecretDebugMenuThisSession = true
        toastHandler.showToast(
            context,
            context.getString(R.string.about_debug_menu_toast_done),
            Toast.LENGTH_LONG,
        )
    }

    private fun buildInfo(): RufoxAboutInfo {
        val packageInfo =
            runCatching {
                requireContext().packageManagerCompatHelper.getPackageInfoCompat(requireContext().packageName, 0)
            }.getOrNull()
        return RufoxAboutInfo(
            appName = appName,
            version = packageInfo?.versionName.orEmpty(),
            buildNumber = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it).toString() }.orEmpty(),
            buildDate = BuildConfig.BUILD_DATE.take(BUILD_DATE_LENGTH),
            commit = BuildConfig.VCS_HASH.take(COMMIT_LENGTH),
            gecko = GeckoViewBuildConfig.MOZ_APP_VERSION + "-" + GeckoViewBuildConfig.MOZ_APP_BUILDID,
            appServices = mozilla.components.Build.APPLICATION_SERVICES_VERSION,
            android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
        )
    }

    private fun copyInfo(info: RufoxAboutInfo) {
        val context = requireContext()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(info.appName, info.asText()))
        // Android 13+ shows its own confirmation when something is copied.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            toastHandler.showToast(context, getString(R.string.rufox_about_copied), Toast.LENGTH_SHORT)
        }
    }

    private fun openLinkInNormalTab(url: String) {
        findNavController().openToBrowser()
        requireComponents.useCases.fenixBrowserUseCases.loadUrlOrSearch(
            searchTermOrURL = url,
            newTab = true,
        )
    }

    private fun openLibrariesPage() {
        val navController = findNavController()
        navController.navigate(R.id.action_aboutFragment_to_aboutLibrariesFragment)
    }

    override fun onAboutItemClicked(item: AboutItem) {
        when (item) {
            is AboutItem.ExternalLink -> {
                when (item.type) {
                    WHATS_NEW -> WhatsNew.userViewedWhatsNew(requireContext())
                    SUPPORT,
                    PRIVACY_NOTICE,
                    LICENSING_INFO,
                    RIGHTS -> {} // no telemetry needed
                }

                openLinkInNormalTab(item.url)
            }
            is AboutItem.Libraries -> {
                openLibrariesPage()
            }
            is AboutItem.Crashes -> {
                val navController = findNavController()
                navController.navigate(R.id.action_aboutFragment_to_crashListFragment)
            }
        }
    }

    companion object {
        internal const val ABOUT_LICENSE_URL = "about:license"
        private const val BUILD_DATE_LENGTH = 10
        private const val COMMIT_LENGTH = 12
    }

    /** Helper functions for handling Toast messages. */
    interface ToastHandler {
        /**
         * Displays a Toast message to the user.
         *
         * @param context The application context.
         * @param message The message to be displayed in the Toast.
         * @param duration The duration of the Toast. Can be either [Toast.LENGTH_SHORT] or [Toast.LENGTH_LONG].
         * @see Toast
         */
        fun showToast(context: Context, message: String, duration: Int)
    }

    /** Default implementation of the [ToastHandler] interface. */
    class DefaultToastHandler : ToastHandler {
        private var currentToast: Toast? = null

        /**
         * Displays a Toast message to the user, while ensuring that only one Toast is shown at a time.
         *
         * @param context The application context used to create the Toast.
         * @param message The message to be displayed in the Toast.
         * @param duration The duration for which the Toast should be displayed.
         */
        override fun showToast(context: Context, message: String, duration: Int) {
            // Because the user will mostly likely tap the logo in rapid succession,
            // we ensure only 1 toast is shown at any given time.
            cancelCurrentToast()
            val toast = Toast.makeText(context, message, duration)
            currentToast = toast
            toast.show()
        }

        /** Cancels the currently shown Toast, if any. */
        fun cancelCurrentToast() {
            currentToast?.cancel()
            currentToast = null
        }
    }
}
