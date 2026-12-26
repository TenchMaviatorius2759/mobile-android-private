/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.Settings
import org.mozilla.fenix.utils.rememberRufoxSliderHaptics

/**
 * Settings → Homepage. Replaces Firefox's screen, whose sections (stories, recent tabs, top
 * sites) no longer exist on the Rufox home page.
 */
class RufoxHomeSettingsFragment : Fragment(), SystemInsetsPaddedFragment {

    private var importing by mutableStateOf(false)
    private var openingScreen by mutableStateOf(OpeningScreen.HOMEPAGE_AFTER_4H)

    private val pickFromGallery =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::importWallpaper) }

    private val pickFromFiles =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importWallpaper) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RufoxHomePrefs.load(requireContext(), requireComponents.settings.preferences)
        openingScreen = OpeningScreen.from(requireComponents.settings)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    RufoxHomeSettingsScreen(
                        importing = importing,
                        openingScreen = openingScreen,
                        onPickGallery = {
                            pickFromGallery.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onPickFile = { pickFromFiles.launch(arrayOf("image/*")) },
                        onRemoveWallpaper = { RufoxHomePrefs.removeWallpaper(requireContext()) },
                        onOpeningScreen = ::chooseOpeningScreen,
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.preferences_home_2))
    }

    private fun importWallpaper(uri: Uri) {
        val appContext = requireContext().applicationContext
        importing = true
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = RufoxHomePrefs.importWallpaper(appContext, uri)
            importing = false
            if (!ok) Toast.makeText(appContext, R.string.rufox_home_wallpaper_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun chooseOpeningScreen(value: OpeningScreen) {
        openingScreen = value
        value.applyTo(requireComponents.settings)
    }
}

internal enum class OpeningScreen(@param:StringRes val label: Int) {
    HOMEPAGE(R.string.opening_screen_homepage),
    LAST_TAB(R.string.opening_screen_last_tab),
    HOMEPAGE_AFTER_4H(R.string.opening_screen_after_four_hours_of_inactivity),
    ;

    fun applyTo(settings: Settings) {
        settings.alwaysOpenTheHomepageWhenOpeningTheApp = this == HOMEPAGE
        settings.alwaysOpenTheLastTabWhenOpeningTheApp = this == LAST_TAB
        settings.openHomepageAfterFourHoursOfInactivity = this == HOMEPAGE_AFTER_4H
    }

    companion object {
        fun from(settings: Settings) =
            when {
                settings.alwaysOpenTheHomepageWhenOpeningTheApp -> HOMEPAGE
                settings.alwaysOpenTheLastTabWhenOpeningTheApp -> LAST_TAB
                else -> HOMEPAGE_AFTER_4H
            }
    }
}

@Composable
private fun RufoxHomeSettingsScreen(
    importing: Boolean,
    openingScreen: OpeningScreen,
    onPickGallery: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveWallpaper: () -> Unit,
    onOpeningScreen: (OpeningScreen) -> Unit,
) {
    val hasWallpaper = RufoxHomePrefs.wallpaperVersion != 0L
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
    ) {
        Header(R.string.rufox_home_wallpaper)
        Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            WallpaperPreview(importing = importing)
            Column(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickGallery, enabled = !importing) {
                        Text(text = stringResource(R.string.rufox_home_wallpaper_gallery))
                    }
                    OutlinedButton(onClick = onPickFile, enabled = !importing) {
                        Text(text = stringResource(R.string.rufox_home_wallpaper_files))
                    }
                }
                if (hasWallpaper) {
                    TextButton(onClick = onRemoveWallpaper, enabled = !importing) {
                        Text(text = stringResource(R.string.rufox_home_wallpaper_remove))
                    }
                }
            }
        }
        if (hasWallpaper) {
            val dim = RufoxHomePrefs.wallpaperDim
            val dimLabel = stringResource(R.string.rufox_home_wallpaper_dim)
            val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
            val percentFormat = remember(locale) { NumberFormat.getPercentInstance(locale) }
            val dimPercent = percentFormat.format(dim.toDouble())
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dimLabel,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = dimPercent,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val sliderContext = LocalContext.current
            val sliderHaptics = rememberRufoxSliderHaptics()
            Slider(
                value = dim,
                onValueChange = { next ->
                    RufoxHomePrefs.saveWallpaperDim(next)
                    sliderHaptics.onContinuousChange(sliderContext, next / RufoxHomePrefs.MAX_DIM)
                },
                onValueChangeFinished = { sliderHaptics.reset() },
                valueRange = 0f..RufoxHomePrefs.MAX_DIM,
                modifier =
                    Modifier.padding(horizontal = 16.dp).semantics {
                        contentDescription = dimLabel
                        stateDescription = dimPercent
                    },
            )
        }
        Hint(R.string.rufox_home_wallpaper_note)

        Header(R.string.rufox_home_sections)
        SwitchRow(R.string.rufox_home_show_title, RufoxHomePrefs.showTitle, RufoxHomePrefs::saveShowTitle)
        SwitchRow(R.string.rufox_home_shortcuts, RufoxHomePrefs.showShortcuts, RufoxHomePrefs::saveShowShortcuts)
        SwitchRow(R.string.rufox_home_show_favorites, RufoxHomePrefs.showFavorites, RufoxHomePrefs::saveShowFavorites)
        Hint(R.string.rufox_home_shortcuts_note)

        Header(R.string.preferences_opening_screen)
        OpeningScreen.entries.forEach { option ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = option == openingScreen,
                            role = Role.RadioButton,
                            onClick = { onOpeningScreen(option) },
                        )
                        .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = option == openingScreen, onClick = null, modifier = Modifier.padding(12.dp))
                Text(
                    text = stringResource(option.label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun WallpaperPreview(importing: Boolean) {
    val context = LocalContext.current
    val version = RufoxHomePrefs.wallpaperVersion
    val preview by produceState<ImageBitmap?>(initialValue = null, version) {
        value =
            if (version == 0L) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    val options = BitmapFactory.Options().apply { inSampleSize = PREVIEW_SAMPLE }
                    BitmapFactory.decodeFile(RufoxHomePrefs.wallpaperFile(context).path, options)?.asImageBitmap()
                }
            }
    }
    Box(
        modifier =
            Modifier
                .width(72.dp)
                .height(128.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val image = preview
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = stringResource(R.string.rufox_home_wallpaper),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            RufoxWallpaperScrim(RufoxHomePrefs.wallpaperDim)
        }
        if (importing) {
            CircularProgressIndicator(color = if (image != null) Color.White else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Header(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Hint(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SwitchRow(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

private const val PREVIEW_SAMPLE = 8
