/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.preferences.BrowserPreference
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Settings screen with a curated set of Gecko preferences and plain-language descriptions, a
 * friendlier front for about:config. Values are written to the user branch, so they survive
 * restarts and win over the defaults that GeckoView applies at startup.
 */
@OptIn(ExperimentalAndroidComponentsApi::class)
class RufoxGeckoPrefsFragment : Fragment(), SystemInsetsPaddedFragment {

    private var prefs by mutableStateOf<Map<String, BrowserPreference<*>>>(emptyMap())
    private var loadFailed by mutableStateOf(false)

    private val engine by lazy { requireComponents.core.engine }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    RufoxGeckoPrefsScreen(
                        sections = RufoxGeckoPrefsCatalog.sections,
                        prefs = prefs,
                        loadFailed = loadFailed,
                        onToggle = { name, value ->
                            if (name == RufoxGeckoPrefsCatalog.ABOUT_CONFIG) {
                                requireComponents.settings.rufoxAboutConfigEnabled = value
                            }
                            setPref(name) { onSuccess, onError ->
                                engine.setBrowserPref(name, value, Branch.USER, onSuccess, onError)
                            }
                        },
                        onChoice = { name, value -> setPref(name) { onSuccess, onError ->
                            engine.setBrowserPref(name, value, Branch.USER, onSuccess, onError)
                        } },
                        onReset = { name ->
                            if (name == RufoxGeckoPrefsCatalog.ABOUT_CONFIG) {
                                requireComponents.settings.rufoxAboutConfigEnabled = false
                            }
                            setPref(name) { onSuccess, onError ->
                                if (name == RufoxGeckoPrefsCatalog.ABOUT_CONFIG) {
                                    // The default branch holds what the app passed at start, so it is turned off too.
                                    engine.setBrowserPref(
                                        name,
                                        false,
                                        Branch.DEFAULT,
                                        { engine.clearBrowserUserPref(name, onSuccess, onError) },
                                        onError,
                                    )
                                } else {
                                    engine.clearBrowserUserPref(name, onSuccess, onError)
                                }
                            }
                        },
                        onOpenFullConfig = ::openFullConfig,
                        onFixTracking = ::fixTracking,
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_gecko_prefs_title))
        reload()
    }

    private fun reload() {
        engine.getBrowserPrefs(
            prefs = RufoxGeckoPrefsCatalog.allNames + RufoxTrackingChecks.names,
            onSuccess = { list ->
                onMain {
                    prefs = list.associateBy { it.pref }
                    loadFailed = false
                }
            },
            onError = { onMain { loadFailed = true } },
        )
    }

    private fun setPref(
        name: String,
        write: (onSuccess: () -> Unit, onError: (Throwable) -> Unit) -> Unit,
    ) {
        if (name !in RufoxGeckoPrefsCatalog.allNames && name !in RufoxTrackingChecks.names) return
        write(
            { onMain { reload() } },
            {
                onMain {
                    context?.let { Toast.makeText(it, R.string.rufox_gecko_prefs_set_failed, Toast.LENGTH_SHORT).show() }
                    reload()
                }
            },
        )
    }

    private fun openFullConfig() {
        findNavController().openToBrowser()
        requireComponents.useCases.fenixBrowserUseCases.loadUrlOrSearch(
            searchTermOrURL = "about:config",
            newTab = true,
        )
    }

    private fun fixTracking() {
        RufoxTrackingChecks.items
            .filter { !it.isSafe(prefs[it.name]) }
            .forEach { check ->
                when (val safe = check.safeValue) {
                    is Boolean -> setPref(check.name) { onSuccess, onError ->
                        engine.setBrowserPref(check.name, safe, Branch.USER, onSuccess, onError)
                    }
                    is String -> setPref(check.name) { onSuccess, onError ->
                        engine.setBrowserPref(check.name, safe, Branch.USER, onSuccess, onError)
                    }
                    else -> Unit
                }
            }
    }

    private fun onMain(block: () -> Unit) {
        viewLifecycleOwnerLiveData.value?.let { owner ->
            owner.lifecycleScope.launch(Dispatchers.Main) { block() }
        }
    }
}
