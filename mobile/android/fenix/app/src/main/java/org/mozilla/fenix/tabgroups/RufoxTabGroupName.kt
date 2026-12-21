/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups

import java.net.URI
import java.util.Locale

internal object RufoxTabGroupName {

    private const val MAX_NAME_LENGTH = 40

    private val STRIPPED_PREFIXES = listOf("www.", "m.", "mobile.", "touch.", "amp.", "wap.", "web.")

    private val TWO_PART_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.ru", "org.ru", "net.ru", "spb.ru", "msk.ru", "gov.ru", "edu.ru", "pp.ru",
        "com.ua", "org.ua", "net.ua",
        "com.tr", "com.br", "com.au", "co.jp", "co.kr",
        "com.cn", "com.hk", "com.tw", "com.sg", "co.in", "co.il", "co.za",
        "com.mx", "com.ar", "com.pl", "com.es", "com.de", "com.fr",
    )

    private val EXACT_HOSTS = mapOf(
        "youtu.be" to "YouTube",
        "t.me" to "Telegram",
        "ya.ru" to "Yandex",
        "x.com" to "X",
        "vk.com" to "VK",
        "vk.ru" to "VK",
        "vk.cc" to "VK",
        "ok.ru" to "OK",
        "hh.ru" to "HH",
        "rbc.ru" to "RBC",
        "kp.ru" to "KP",
    )

    private val BRAND_NAMES = mapOf(
        "youtube" to "YouTube",
        "github" to "GitHub",
        "gitlab" to "GitLab",
        "linkedin" to "LinkedIn",
        "tiktok" to "TikTok",
        "whatsapp" to "WhatsApp",
        "chatgpt" to "ChatGPT",
        "openai" to "OpenAI",
        "rutube" to "RuTube",
        "sberbank" to "SberBank",
        "stackoverflow" to "Stack Overflow",
        "wikipedia" to "Wikipedia",
        "reddit" to "Reddit",
        "telegram" to "Telegram",
        "discord" to "Discord",
        "twitch" to "Twitch",
        "spotify" to "Spotify",
        "netflix" to "Netflix",
        "google" to "Google",
        "yandex" to "Yandex",
        "ozon" to "Ozon",
        "wildberries" to "Wildberries",
        "avito" to "Avito",
        "habr" to "Habr",
        "dzen" to "Dzen",
        "kinopoisk" to "Kinopoisk",
        "gosuslugi" to "Gosuslugi",
        "ebay" to "eBay",
        "icloud" to "iCloud",
        "imdb" to "IMDb",
        "bbc" to "BBC",
        "cnn" to "CNN",
        "npm" to "npm",
        "npmjs" to "npm",
        "pypi" to "PyPI",
        "steampowered" to "Steam",
        "steamcommunity" to "Steam",
        "aliexpress" to "AliExpress",
        "airbnb" to "Airbnb",
        "paypal" to "PayPal",
        "playstation" to "PlayStation",
        "xbox" to "Xbox",
        "soundcloud" to "SoundCloud",
        "wordpress" to "WordPress",
        "dribbble" to "Dribbble",
        "behance" to "Behance",
        "figma" to "Figma",
        "notion" to "Notion",
        "claude" to "Claude",
        "anthropic" to "Anthropic",
        "mozilla" to "Mozilla",
        "firefox" to "Firefox",
        "android" to "Android",
        "apple" to "Apple",
        "microsoft" to "Microsoft",
        "amazon" to "Amazon",
        "instagram" to "Instagram",
        "facebook" to "Facebook",
        "pinterest" to "Pinterest",
        "tbank" to "T-Bank",
        "tinkoff" to "Tinkoff",
        "vtb" to "VTB",
        "alfabank" to "Alfa-Bank",
        "pochta" to "Pochta",
        "nalog" to "Nalog",
    )

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun fromUrl(url: String?): String? {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (
            raw.startsWith("about:", ignoreCase = true) ||
                raw.startsWith("moz-extension:", ignoreCase = true) ||
                raw.startsWith("resource:", ignoreCase = true) ||
                raw.startsWith("data:", ignoreCase = true) ||
                raw.startsWith("file:", ignoreCase = true) ||
                raw.startsWith("javascript:", ignoreCase = true) ||
                raw.startsWith("blob:", ignoreCase = true)
        ) {
            return null
        }

        val parsedHost =
            runCatching { URI(raw).host }.getOrNull()
                ?.lowercase(Locale.ROOT)
                ?.trimEnd('.')
                ?.takeIf { it.isNotEmpty() }
                ?: return null

        if (parsedHost.contains(':') || IPV4_REGEX.matches(parsedHost)) {
            return null
        }

        val stripped = stripPrefixes(parsedHost)
        EXACT_HOSTS[stripped]?.let { return it }

        val labels = stripped.split('.').filter { it.isNotEmpty() }
        if (labels.isEmpty()) return null

        val sld =
            when {
                labels.size >= 3 && "${labels[labels.size - 2]}.${labels.last()}" in TWO_PART_SUFFIXES ->
                    labels[labels.size - 3]
                labels.size >= 2 -> labels[labels.size - 2]
                else -> labels[0]
            }

        BRAND_NAMES[sld]?.let { return it }

        return sld.split('-', '_')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
            .take(MAX_NAME_LENGTH)
            .ifBlank { null }
    }

    fun fromUrls(urls: Collection<String?>): String? {
        val names = urls.mapNotNull(::fromUrl)
        if (names.isEmpty()) return null
        val counts = LinkedHashMap<String, Int>()
        names.forEach { name -> counts[name] = (counts[name] ?: 0) + 1 }
        return counts.entries.maxByOrNull { it.value }?.key
    }

    private fun stripPrefixes(host: String): String {
        var current = host
        var changed = true
        while (changed) {
            changed = false
            for (prefix in STRIPPED_PREFIXES) {
                if (current.startsWith(prefix) && current.length > prefix.length) {
                    val remainder = current.removePrefix(prefix)
                    if ('.' in remainder) {
                        current = remainder
                        changed = true
                    }
                }
            }
        }
        return current
    }
}
