/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.ui.efficiency.selectors

import org.mozilla.fenix.R
import org.mozilla.fenix.helpers.DataGenerationHelper.getStringResource
import org.mozilla.fenix.ui.efficiency.helpers.PageReadinessProfiles
import org.mozilla.fenix.ui.efficiency.helpers.Selector
import org.mozilla.fenix.ui.efficiency.helpers.SelectorContainer
import org.mozilla.fenix.ui.efficiency.helpers.SelectorStrategy

object SettingsTranslationSelectors : SelectorContainer {

    val TOOLBAR_TITLE =
        navigationToolbarTitle(
            title = getStringResource(R.string.rufox_translator_title),
            description = "Translations toolbar title",
        )

    val DOWNLOAD_LANGUAGES_BUTTON =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT,
            value = getStringResource(R.string.rufox_translator_models),
            description = "Download languages button",
            readiness = PageReadinessProfiles.READY_CONTENT,
        )

    val OFFER_TO_TRANSLATE_WHEN_POSSIBLE_TOGGLE =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT_MERGED,
            value = getStringResource(R.string.translation_settings_offer_to_translate),
            description = "toggle offer to translate when possible",
        )

    /**
     * A row in the language models list, keyed by its visible language label.
     */
    @Suppress("ktlint:standard:function-naming", "FunctionName")
    fun DOWNLOAD_LANGUAGE_ROW(language: String = "") =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT_MERGED,
            value = language,
            description = "the $language row in the Download languages list",
        )

    /** Bulk deletion is only offered if there is at least one stored model. */
    val ANY_LANGUAGE_DOWNLOADED =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT_SUBSTRING,
            value = getStringResource(R.string.download_language_all_languages_item_preference_to_delete),
            description = "the Delete all languages row, shown only when a model is downloaded",
        )

    val AUTOMATIC_TRANSLATION_BUTTON =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT,
            value = getStringResource(R.string.rufox_translator_auto_models),
            description = "the Automatic translation button",
        )

    /** The Never translate option carries selected state on its merged radio row. */
    val NEVER_TRANSLATE_PREFERENCE =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT_MERGED,
            value = getStringResource(R.string.automatic_translation_option_never_translate_title_preference),
            description = "the Never translate preference row",
        )

    /** A language row in the Automatic translation list. */
    @Suppress("ktlint:standard:function-naming", "FunctionName")
    fun AUTOMATIC_TRANSLATION_LANGUAGE(language: String = "") =
        Selector(
            strategy = SelectorStrategy.COMPOSE_BY_TEXT,
            value = language,
            description = "the $language row in the Automatic translation list",
        )
}
