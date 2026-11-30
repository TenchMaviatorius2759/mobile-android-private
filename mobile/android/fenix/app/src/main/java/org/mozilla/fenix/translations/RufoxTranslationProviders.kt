/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

import android.net.Uri
import androidx.annotation.StringRes
import mozilla.components.browser.state.state.SessionState
import mozilla.components.feature.tabs.TabsUseCases
import org.mozilla.fenix.R
import java.util.Locale

/**
 * Who translates pages. Firefox translates on the device and sends nothing anywhere; the others
 * open the page through their own website, so they see its address and content.
 *
 * @property id Value stored in settings.
 * @property title Name shown to the user.
 * @property description What happens to the page with this provider.
 */
enum class RufoxTranslationProvider(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
) {
    FIREFOX("firefox", R.string.rufox_translation_provider_firefox, R.string.rufox_translation_provider_firefox_desc),
    GOOGLE("google", R.string.rufox_translation_provider_google, R.string.rufox_translation_provider_google_desc),
    YANDEX("yandex", R.string.rufox_translation_provider_yandex, R.string.rufox_translation_provider_yandex_desc),
    ;

    /** Address that shows [pageUrl] translated into [targetLanguage], or null for on-device translation. */
    fun translatedUrl(pageUrl: String, targetLanguage: String): String? =
        when (this) {
            FIREFOX -> null
            GOOGLE ->
                Uri.parse("https://translate.google.com/translate").buildUpon()
                    .appendQueryParameter("sl", "auto")
                    .appendQueryParameter("tl", targetLanguage)
                    .appendQueryParameter("u", pageUrl)
                    .build()
                    .toString()
            YANDEX ->
                Uri.parse("https://translate.yandex.ru/translate").buildUpon()
                    .appendQueryParameter("url", pageUrl)
                    .build()
                    .toString()
        }

    companion object {
        /** The provider stored under [id], falling back to on-device translation. */
        fun fromId(id: String?): RufoxTranslationProvider = entries.firstOrNull { it.id == id } ?: FIREFOX
    }
}

/**
 * Opens pages in an external translator chosen in settings.
 *
 * @param provider The external provider, never [RufoxTranslationProvider.FIREFOX].
 * @param tabsUseCases Used to open the translated page next to the original.
 */
class RufoxExternalTranslation(
    val provider: RufoxTranslationProvider,
    private val tabsUseCases: TabsUseCases,
) {
    /** Whether [url] is a page the provider can fetch. */
    fun canTranslate(url: String?): Boolean = url != null && (url.startsWith("https://") || url.startsWith("http://"))

    /** Opens [session] translated into the device language, in a new tab with the same privacy and container. */
    fun open(session: SessionState) {
        val url = session.content.url
        if (!canTranslate(url)) return
        val translated = provider.translatedUrl(url, Locale.getDefault().language) ?: return
        tabsUseCases.addTab(
            url = translated,
            selectTab = true,
            parentId = session.id,
            private = session.content.private,
            contextId = session.contextId,
        )
    }

    companion object {
        /** Returns the external translator for the stored [providerId], or null when Firefox translates. */
        fun from(providerId: String, tabsUseCases: TabsUseCases): RufoxExternalTranslation? =
            RufoxTranslationProvider.fromId(providerId)
                .takeIf { it != RufoxTranslationProvider.FIREFOX }
                ?.let { RufoxExternalTranslation(it, tabsUseCases) }
    }
}
