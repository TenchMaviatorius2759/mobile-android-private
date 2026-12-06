/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.debugsettings.info

import android.content.res.Resources
import org.mozilla.fenix.R

/**
 * Rufox: the debug info sections and labels are written in English in the code. This puts them in
 * the app's language for the screen and the JSON report. Names that aren't words (preference keys,
 * experiment slugs, "GeckoView") stay as they are.
 */
private val LABELS =
    mapOf(
        "Build" to R.string.rufox_debug_info_build,
        "Device" to R.string.rufox_debug_info_device,
        "Configuration" to R.string.rufox_debug_info_configuration,
        "Nimbus experiments" to R.string.rufox_debug_info_nimbus_experiments,
        "Homepage" to R.string.rufox_debug_info_homepage,
        "Toolbar" to R.string.rufox_debug_info_toolbar,
        "Secret settings" to R.string.rufox_debug_info_secret_settings,
        "Version" to R.string.rufox_debug_info_version,
        "VCS Commit" to R.string.rufox_debug_info_vcs_commit,
        "Build Date" to R.string.rufox_debug_info_build_date,
        "Manufacturer" to R.string.rufox_debug_info_manufacturer,
        "Model" to R.string.rufox_debug_info_model,
        "Locale" to R.string.rufox_debug_info_locale,
        "Telemetry" to R.string.rufox_debug_info_telemetry,
        "Crash reporting" to R.string.rufox_debug_info_crash_reporting,
        "Enrolled experiments" to R.string.rufox_debug_info_enrolled_experiments,
        "Top sites" to R.string.rufox_debug_info_top_sites,
        "Jump back in" to R.string.rufox_debug_info_jump_back_in,
        "Bookmarks" to R.string.rufox_debug_info_bookmarks,
        "Recently visited" to R.string.rufox_debug_info_recently_visited,
        "Stories" to R.string.rufox_debug_info_stories,
        "Sponsored stories" to R.string.rufox_debug_info_sponsored_stories,
        "Synced tabs" to R.string.rufox_debug_info_synced_tabs,
        "Collections" to R.string.rufox_debug_info_collections,
        "Privacy report" to R.string.rufox_debug_info_privacy_report,
        "Position" to R.string.rufox_debug_info_position,
        "Expanded toolbar" to R.string.rufox_debug_info_expanded_toolbar,
        "Tab strip" to R.string.rufox_debug_info_tab_strip,
        "Persisted settings" to R.string.rufox_debug_info_persisted_settings,
        "TOP" to R.string.rufox_debug_info_top,
        "BOTTOM" to R.string.rufox_debug_info_bottom,
    )

internal fun List<DebugInfoSection>.localized(resources: Resources): List<DebugInfoSection> =
    map { section ->
        DebugInfoSection(
            title = resources.label(section.title),
            items =
                section.items.map { item ->
                    val value = item.value
                    item.copy(
                        label = resources.label(item.label),
                        value = if (value is DebugInfoValue.Text) DebugInfoValue.Text(resources.label(value.text)) else value,
                    )
                },
        )
    }

private fun Resources.label(text: String): String = LABELS[text]?.let { getString(it) } ?: text
