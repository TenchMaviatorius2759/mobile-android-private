/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

private val languageTag = Regex("[a-z]{2,3}(?:[-_][a-z0-9]{1,8})*")

internal fun translationLanguageCode(tag: String?): String? =
    tag?.trim()
        ?.lowercase()
        ?.takeIf(languageTag::matches)
        ?.substringBefore('-')
        ?.substringBefore('_')
        ?.takeUnless { it == "und" || it == "mul" }

internal fun isTranslationLanguageExcluded(language: String?, exceptions: Set<String>): Boolean {
    val code = translationLanguageCode(language) ?: return false
    return exceptions.any { translationLanguageCode(it) == code }
}
