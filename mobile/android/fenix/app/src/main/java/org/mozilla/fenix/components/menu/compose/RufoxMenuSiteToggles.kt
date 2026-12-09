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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mozilla.components.browser.state.state.TabSessionState
import org.mozilla.fenix.R
import org.mozilla.fenix.darkmode.RufoxSiteDarkMode
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.translations.RufoxTranslationProvider
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxPressScale
import java.util.Locale
import mozilla.components.ui.icons.R as iconsR

/**
 * "For this site": quick switches for the page the menu was opened on, as in the new menu design. Each tile shows
 * what it does and whether it is on, and changes its colour and corners when switched.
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
        var protectedSite by remember(tab.id, url) { mutableStateOf(!tab.trackingProtection.ignoredOnTrackingProtection) }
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
                icon = if (protectedSite) iconsR.drawable.mozac_ic_shield_24 else iconsR.drawable.mozac_ic_shield_slash_24,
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
    val translateToggle =
        remember(url, languages, changes, tab.translationsState.isTranslated) {
            if (translator.provider == RufoxTranslationProvider.FIREFOX) {
                val translated = tab.translationsState.isTranslated
                val supported = components.core.store.state.translationEngine.isEngineSupported == true
                if (!supported) null else translated to null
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
                onClick = onTranslate,
            )
    }

    if (toggles.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.rufox_site_toggles_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
        )
        toggles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { toggle -> SiteToggleTile(toggle, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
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
    val onClick: () -> Unit,
)

@Composable
private fun SiteToggleTile(toggle: SiteToggle, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    // On: a filled tile with squarer corners, as switched buttons in Material 3 Expressive. Off: a round tonal one.
    val corner by animateDpAsState(if (toggle.on) 18.dp else 28.dp, RufoxMotion.fastSpatial(), label = "toggleCorner")
    val container by animateColorAsState(
        if (toggle.on) colors.primaryContainer else colors.surfaceContainerHigh,
        RufoxMotion.effects(),
        label = "toggleContainer",
    )
    val content by animateColorAsState(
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
            modifier
                .heightIn(min = 64.dp)
                .rufoxPressScale(interaction)
                .semantics {
                    role = Role.Switch
                    stateDescription = toggle.state
                },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(painter = painterResource(toggle.icon), contentDescription = null, modifier = Modifier.size(22.dp))
            Column {
                Text(
                    text = toggle.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = toggle.state,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
