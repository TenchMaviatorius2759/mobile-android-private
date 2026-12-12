/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings

import android.content.Context
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.text.HtmlCompat
import androidx.core.text.getSpans
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import mozilla.components.concept.engine.Engine
import org.mozilla.fenix.R
import org.mozilla.fenix.databinding.SettingsHttpsOnlyBinding
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.openToBrowser
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.settings.rufox.styleRufoxSettingsRows

/** Lets the user customize HTTPS-only mode. */
class HttpsOnlyFragment : Fragment(), SystemInsetsPaddedFragment {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = SettingsHttpsOnlyBinding.inflate(inflater, container, false)

        val summary = requireContext().getString(R.string.preferences_https_only_summary)
        val learnMore = requireContext().getString(R.string.preferences_http_only_learn_more)

        binding.httpsOnlySummary.run {
            text =
                combineTextWithLink(summary, learnMore).apply {
                    setActionToUrlClick(this)
                }
            movementMethod = LinkMovementMethod.getInstance()
        }

        binding.httpsOnlySwitch.run {
            isChecked = context.components.settings.shouldUseHttpsOnly
            setHttpsModes(binding, isChecked)

            setOnCheckedChangeListener { _, isHttpsOnlyEnabled ->
                context.components.settings.shouldUseHttpsOnly = isHttpsOnlyEnabled
                setHttpsModes(binding, isHttpsOnlyEnabled)
                updateEngineHttpsOnlyMode()
            }
        }

        // Since the http-only modes are in a RadioGroup we only need one listener to know of all their changes.
        binding.httpsOnlyAllTabs.setOnCheckedChangeListener { _, _ ->
            updateEngineHttpsOnlyMode()
        }

        binding.rufoxDohEntry.isVisible = requireComponents.settings.showDohEntryPoint
        binding.rufoxDohEntry.setOnClickListener {
            findNavController().navigate(R.id.action_httpsOnlyFragment_to_dohSettingsFragment)
        }

        styleRufoxSettingsRows(binding.httpsOnlyAllTabs, binding.httpsOnlyPrivateTabs)
        styleRufoxSettingsRows(binding.rufoxDohEntry)

        return binding.root
    }

    override fun onResume() {
        super.onResume()
        view?.findViewById<TextView>(R.id.rufox_doh_summary)?.text = dohSummary(requireContext())
    }

    private fun setHttpsModes(binding: SettingsHttpsOnlyBinding, isHttpsOnlyEnabled: Boolean) {
        if (!isHttpsOnlyEnabled) {
            binding.httpsOnlyModes.apply {
                clearCheck()
                children.forEach { it.isEnabled = false }
            }
        } else {
            binding.httpsOnlyModes.children.forEach { it.isEnabled = true }
        }
    }

    private fun updateEngineHttpsOnlyMode() {
        requireContext().components.core.engine.settings.httpsOnlyMode = requireComponents.settings.getHttpsOnlyMode()
    }

    private fun combineTextWithLink(
        text: String,
        linkTitle: String,
    ): SpannableStringBuilder {
        val rawTextWithLink =
            HtmlCompat.fromHtml(
                "$text <a href=\"\">$linkTitle</a>",
                HtmlCompat.FROM_HTML_MODE_COMPACT,
            )

        return SpannableStringBuilder(rawTextWithLink)
    }

    private fun setActionToUrlClick(spannableStringBuilder: SpannableStringBuilder) {
        val link = spannableStringBuilder.getSpans<URLSpan>()[0]
        val linkStart = spannableStringBuilder.getSpanStart(link)
        val linkEnd = spannableStringBuilder.getSpanEnd(link)
        val linkFlags = spannableStringBuilder.getSpanFlags(link)
        val linkClickListener: ClickableSpan =
            object : ClickableSpan() {
                override fun onClick(view: View) {
                    view.setOnClickListener {
                        findNavController().openToBrowser()
                        requireComponents.useCases.fenixBrowserUseCases.loadUrlOrSearch(
                            searchTermOrURL =
                                SupportUtils.getGenericSumoURLForTopic(SupportUtils.SumoTopic.HTTPS_ONLY_MODE),
                            newTab = true,
                        )
                    }
                }
            }
        spannableStringBuilder.setSpan(linkClickListener, linkStart, linkEnd, linkFlags)
        spannableStringBuilder.removeSpan(link)
    }
}

/** What DNS over HTTPS is set to, in words. */
internal fun dohSummary(context: Context): String =
    context.getString(
        when (context.components.settings.getDohSettingsMode()) {
            Engine.DohSettingsMode.DEFAULT -> R.string.preference_doh_default_protection
            Engine.DohSettingsMode.OFF -> R.string.preference_doh_off
            Engine.DohSettingsMode.INCREASED -> R.string.preference_doh_increased_protection
            Engine.DohSettingsMode.MAX -> R.string.preference_doh_max_protection
        }
    )
