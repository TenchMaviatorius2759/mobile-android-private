/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.darkmode.RufoxSiteDarkMode
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.translations.RufoxTranslationProvider
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxPressScale

/**
 * "For this site": quick switches for the page the menu was opened on, as in the new menu design. Each tile shows what
 * it does and whether it is on, and changes its colour and corners when switched.
 *
 * Only the switches that apply are shown: the dark theme while sites are made dark, protection while tracking
 * protection is on, translation where the page can be translated.
 *
 * @param tab The tab the menu was opened on.
 * @param onTranslate Called to translate the page, or show it untranslated.
 * @param modifier The [Modifier] for the section.
 */
@Composable
internal fun RufoxMenuSiteToggles(
    tab: TabSessionState,
    onTranslate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val components = context.components
    val url = tab.content.url
    val host = remember(url) { runCatching { java.net.URI(url).host }.getOrNull() }
    val toggles = mutableListOf<SiteToggle>()

    val darkMode = components.core.rufoxDarkMode
    if (host != null && darkMode.mode != RufoxSiteDarkMode.APP) {
        var on by remember(host) { mutableStateOf(!darkMode.isExcluded(host)) }
        toggles +=
            SiteToggle(
                title = stringResource(R.string.rufox_site_toggle_dark),
                state = stringResource(if (on) R.string.rufox_site_toggle_on else R.string.rufox_site_toggle_off),
                icon = R.drawable.rufox_ic_moon_24,
                on = on,
                onClick = {
                    on = !on
                    darkMode.setExcluded(host, excluded = !on)
                    components.useCases.sessionUseCases.reload(tab.id)
                },
            )
    }

    val desktop = tab.content.desktopMode
    toggles +=
        SiteToggle(
            title = stringResource(R.string.rufox_site_toggle_desktop),
            state = stringResource(if (desktop) R.string.rufox_site_toggle_on else R.string.rufox_site_toggle_off),
            icon = iconsR.drawable.mozac_ic_device_desktop_24,
            on = desktop,
            enabled = !tab.content.isPdf,
            onClick = { components.useCases.sessionUseCases.requestDesktopSite(enable = !desktop, tabId = tab.id) },
        )

    if (components.settings.shouldUseTrackingProtection) {
        var protectedSite by
            remember(tab.id, url) { mutableStateOf(!tab.trackingProtection.ignoredOnTrackingProtection) }
        val blocked = tab.trackingProtection.blockedTrackers.size
        toggles +=
            SiteToggle(
                title = stringResource(R.string.rufox_site_toggle_protection),
                state =
                    when {
                        !protectedSite -> stringResource(R.string.rufox_site_toggle_off)
                        blocked > 0 -> stringResource(R.string.rufox_site_toggle_trackers, blocked)
                        else -> stringResource(R.string.rufox_site_toggle_on)
                    },
                icon =
                    if (protectedSite) iconsR.drawable.mozac_ic_shield_24 else iconsR.drawable.mozac_ic_shield_slash_24,
                on = protectedSite,
                onClick = {
                    protectedSite = !protectedSite
                    val useCases = components.useCases.trackingProtectionUseCases
                    if (protectedSite) useCases.removeException(tab.id) else useCases.addException(tab.id)
                    components.useCases.sessionUseCases.reload(tab.id)
                },
            )
    }

    val translator = components.core.rufoxPageTranslator
    val languages by translator.pageLanguages.collectAsState()
    val changes by translator.changes.collectAsState()
    val engineSupported by
        components.core.store.observeAsComposableState { it.translationEngine.isEngineSupported == true }
    val translatedInFirefox = tab.translationsState.isTranslated
    val canTranslateInFirefox =
        engineSupported && (translatedInFirefox || (!tab.readerState.active && !tab.content.isPdf))
    val translateToggle =
        remember(url, languages, changes, canTranslateInFirefox, translatedInFirefox) {
            if (translator.provider == RufoxTranslationProvider.FIREFOX) {
                if (canTranslateInFirefox) translatedInFirefox to null else null
            } else if (translator.canTranslate(url)) {
                false to languages[url]
            } else {
                null
            }
        }
    translateToggle?.let { (translated, language) ->
        val own = Locale.getDefault().language
        toggles +=
            SiteToggle(
                title = stringResource(R.string.rufox_site_toggle_translate),
                state =
                    when {
                        translated -> stringResource(R.string.rufox_site_toggle_translate_on)
                        language == null -> stringResource(R.string.rufox_site_toggle_translate_offer)
                        language == own -> stringResource(R.string.rufox_site_toggle_translate_not_needed)
                        else -> languageName(language)
                    },
                icon = iconsR.drawable.mozac_ic_translate_24,
                on = translated,
                isSwitch = false,
                onClick = onTranslate,
            )
    }

    if (toggles.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.rufox_site_toggles_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
        )
        toggles.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { toggle -> SiteToggleTile(toggle, Modifier.weight(1f)) }
            }
        }
    }
}

/** The name of [code] in the user's language, capitalised: "Английский". */
private fun languageName(code: String): String {
    val locale = Locale.getDefault()
    return Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

private class SiteToggle(
    val title: String,
    val state: String,
    @param:DrawableRes val icon: Int,
    val on: Boolean,
    val enabled: Boolean = true,
    val isSwitch: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
private fun SiteToggleTile(toggle: SiteToggle, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    // On: a filled tile with squarer corners, as switched buttons in Material 3 Expressive. Off: a round tonal one.
    val corner by animateDpAsState(if (toggle.on) 12.dp else 20.dp, RufoxMotion.fastSpatial(), label = "toggleCorner")
    val container by
        animateColorAsState(
            if (toggle.on) colors.primaryContainer else colors.surfaceContainerHigh,
            RufoxMotion.effects(),
            label = "toggleContainer",
        )
    val content by
        animateColorAsState(
            if (toggle.on) colors.onPrimaryContainer else colors.onSurface,
            RufoxMotion.effects(),
            label = "toggleContent",
        )
    Surface(
        onClick = toggle.onClick,
        enabled = toggle.enabled,
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier =
            modifier.heightIn(min = 52.dp).rufoxPressScale(interaction).semantics {
                role = if (toggle.isSwitch) Role.Switch else Role.Button
                if (toggle.isSwitch) toggleableState = ToggleableState(toggle.on)
                stateDescription = toggle.state
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painter = painterResource(toggle.icon), contentDescription = null, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = toggle.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = toggle.state,
                    modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
