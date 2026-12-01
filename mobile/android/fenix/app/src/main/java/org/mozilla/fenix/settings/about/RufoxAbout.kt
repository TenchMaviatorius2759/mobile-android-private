/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.about

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.mozilla.fenix.R
import mozilla.components.ui.icons.R as iconsR

/**
 * What the About screen shows about this build.
 *
 * @property buildDate Build day as yyyy-MM-dd.
 * @property commit Short hash of the source the build was made from, empty for local builds.
 */
internal data class RufoxAboutInfo(
    val appName: String,
    val version: String,
    val buildNumber: String,
    val buildDate: String,
    val commit: String,
    val gecko: String,
    val appServices: String,
    val android: String,
    val device: String,
) {
    /** Plain text for bug reports. */
    fun asText(): String =
        buildList {
            add("$appName $version (#$buildNumber)")
            if (buildDate.isNotEmpty()) add("Build date: $buildDate")
            if (commit.isNotEmpty()) add("Commit: $commit")
            add("GeckoView: $gecko")
            add("Application Services: $appServices")
            add(android)
            add(device)
        }.joinToString("\n")
}

private val RufoxRed = Color(0xFFC8102E)

@Composable
internal fun RufoxAboutScreen(
    info: RufoxAboutInfo,
    onLogoClick: () -> Unit,
    onCopyInfo: () -> Unit,
    onItemClick: (AboutItem) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Box(
            modifier =
                Modifier
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(RufoxRed)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Image,
                        onClick = onLogoClick,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.rufox_splash_logo),
                contentDescription = info.appName,
                modifier = Modifier.size(112.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = info.appName,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.rufox_about_version, info.version),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.rufox_about_tagline),
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        AboutCard {
            InfoRow(R.string.rufox_about_engine, "GeckoView ${info.gecko}")
            InfoRow(R.string.rufox_about_build, "#${info.buildNumber}")
            if (info.buildDate.isNotEmpty()) InfoRow(R.string.rufox_about_build_date, info.buildDate)
            if (info.commit.isNotEmpty()) InfoRow(R.string.rufox_about_commit, info.commit, monospace = true)
            InfoRow(R.string.rufox_about_app_services, info.appServices)
            InfoRow(R.string.rufox_about_system, info.android)
            InfoRow(R.string.rufox_about_device, info.device)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCopyInfo) { Text(text = stringResource(R.string.rufox_about_copy)) }
            }
        }

        AboutCard {
            LinkRow(R.string.about_licensing_information) {
                onItemClick(AboutItem.ExternalLink(AboutItemType.LICENSING_INFO, AboutFragment.ABOUT_LICENSE_URL))
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            LinkRow(R.string.about_other_open_source_libraries) { onItemClick(AboutItem.Libraries) }
        }

        Text(
            text = stringResource(R.string.rufox_about_footer),
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    Column(
        modifier =
            Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = 8.dp),
    ) {
        content()
    }
}

@Composable
private fun InfoRow(@StringRes label: Int, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(0.4f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(0.6f),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else null,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun LinkRow(@StringRes label: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_chevron_right_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
