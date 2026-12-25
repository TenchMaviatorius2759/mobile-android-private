package org.mozilla.fenix.translations

import java.util.Locale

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

internal fun rufoxLanguageDisplayName(code: String): String {
    val displayLocale = Locale.getDefault()
    val raw = Locale.forLanguageTag(code).getDisplayLanguage(displayLocale).ifBlank { code }
    return raw.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(displayLocale) else ch.toString()
    }
}
