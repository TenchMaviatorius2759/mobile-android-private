/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RufoxTranslationLanguageTest {
    @Test
    fun `regional and script variants share the base language exception`() {
        assertEquals("ru", translationLanguageCode(" RU_ru "))
        assertTrue(isTranslationLanguageExcluded("ru-RU", setOf("ru")))
        assertTrue(isTranslationLanguageExcluded("zh-Hant-TW", setOf("zh-CN")))
    }

    @Test
    fun `another language does not match an exclusion`() {
        assertFalse(isTranslationLanguageExcluded("uk", setOf("ru")))
    }

    @Test
    fun `mixed unknown and malformed values are not language exclusions`() {
        listOf(null, "mul", "und", "???", "ru--RU").forEach { value ->
            assertNull(translationLanguageCode(value))
            assertFalse(isTranslationLanguageExcluded(value, setOf("ru", "mul", "und")))
        }
    }
}
