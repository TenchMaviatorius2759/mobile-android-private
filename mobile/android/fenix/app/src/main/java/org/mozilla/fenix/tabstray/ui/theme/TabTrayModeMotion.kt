/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.theme

import android.provider.Settings
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import mozilla.components.compose.base.theme.Theme
import mozilla.components.compose.base.theme.acornDarkColorScheme
import mozilla.components.compose.base.theme.acornLightColorScheme
import mozilla.components.compose.base.theme.acornOledColorScheme
import mozilla.components.compose.base.theme.acornPrivateColorScheme
import mozilla.components.compose.base.theme.darkColorPalette
import mozilla.components.compose.base.theme.interpolateSurfaces
import mozilla.components.compose.base.theme.lightColorPalette
import mozilla.components.compose.base.theme.oledColorPalette
import mozilla.components.compose.base.theme.privateColorPalette
import org.mozilla.fenix.tabstray.redux.state.Page
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState
import org.mozilla.fenix.theme.FirefoxTheme

internal const val TAB_TRAY_MODE_MOTION_MS = 240

internal class TabTrayModeMotion(val pagerState: PagerState, val enabled: Boolean)

internal val LocalTabTrayModeMotion = staticCompositionLocalOf<TabTrayModeMotion?> { null }

@Composable
internal fun rememberTabTrayModeMotion(state: TabsTrayState): TabTrayModeMotion {
    val tabGroupsEnabled = state.config.tabGroupsEnabled
    val pagerState =
        rememberPagerState(
            initialPage = Page.pageToPosition(state.selectedPage, tabGroupsEnabled),
            pageCount = { Page.visiblePages(tabGroupsEnabled).size },
        )
    val resolver = LocalContext.current.contentResolver
    val inPreview = LocalInspectionMode.current
    val enabled =
        remember(resolver, state.selectedPage, inPreview) {
            inPreview ||
                (Settings.Global.getFloat(
                    resolver,
                    Settings.Global.TRANSITION_ANIMATION_SCALE,
                    1f,
                ) != 0f &&
                    Settings.Global.getFloat(
                        resolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    ) != 0f)
        }
    return remember(pagerState, enabled) { TabTrayModeMotion(pagerState, enabled) }
}

@Composable
internal fun TabTrayAppearance(state: TabsTrayState, content: @Composable () -> Unit) {
    val motion = rememberTabTrayModeMotion(state)
    val paletteAmount by
        remember(motion.pagerState) {
            derivedStateOf {
                privatePaletteAmount(
                    motion.pagerState.currentPage,
                    motion.pagerState.currentPageOffsetFraction,
                )
            }
        }
    val amount =
        if (motion.enabled) paletteAmount
        else privatePaletteAmount(Page.pageToPosition(state.selectedPage), 0f)
    val normalTheme = TabManagerThemeProvider(Page.NormalTabs).provideTheme()
    val baseTheme = if (amount >= 0.5f) Theme.Private else normalTheme
    val normal =
        remember(normalTheme) {
            when (normalTheme) {
                Theme.Light -> acornLightColorScheme()
                Theme.Dark -> acornDarkColorScheme()
                Theme.Oled -> acornOledColorScheme()
                Theme.Private -> acornPrivateColorScheme()
            }
        }
    val privateScheme = remember { acornPrivateColorScheme() }
    val scheme =
        remember(normal, privateScheme, amount) {
            blendTabTraySchemes(normal, privateScheme, amount)
        }
    val acornColors =
        remember(normalTheme, amount) {
            val normalPalette =
                when (normalTheme) {
                    Theme.Light -> lightColorPalette
                    Theme.Dark -> darkColorPalette
                    Theme.Oled -> oledColorPalette
                    Theme.Private -> privateColorPalette
                }
            normalPalette.interpolateSurfaces(privateColorPalette, amount)
        }
    CompositionLocalProvider(LocalTabTrayModeMotion provides motion) {
        FirefoxTheme(
            theme = baseTheme,
            colorSchemeOverride = scheme,
            acornColorsOverride = acornColors,
            content = content,
        )
    }
}
