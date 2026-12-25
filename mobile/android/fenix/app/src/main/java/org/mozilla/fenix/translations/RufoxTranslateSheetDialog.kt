package org.mozilla.fenix.translations

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.R as appcompatR
import androidx.appcompat.content.res.AppCompatResources
import com.google.android.material.R as materialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale
import mozilla.components.browser.state.selector.findTabOrCustomTab
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

internal object RufoxTranslateSheetDialog {

    private val POPULAR_LANGUAGES =
        listOf(
            "ru",
            "en",
            "uk",
            "be",
            "kk",
            "de",
            "fr",
            "es",
            "it",
            "pt",
            "zh",
            "ja",
            "ko",
            "tr",
            "pl",
            "ar",
            "nl",
            "cs",
            "sv",
            "vi",
            "th",
            "id",
            "hi",
            "he",
        )

    private data class LanguageOption(
        val code: String,
        val displayName: String,
        val nativeName: String,
    )

    fun show(
        context: Context,
        translator: RufoxPageTranslator,
        browserStore: BrowserStore,
        url: String?,
        tabId: String? = null,
        onOpenSettings: (() -> Unit)? = null,
    ): BottomSheetDialog {
        val themed = ContextThemeWrapper(context, R.style.NormalTheme)
        val density = themed.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        fun dpf(value: Float): Float = value * density

        val surfaceLow =
            MaterialColors.getColor(themed, materialR.attr.colorSurfaceContainerLow, Color.DKGRAY)
        val surfaceHigh =
            MaterialColors.getColor(themed, materialR.attr.colorSurfaceContainerHigh, Color.GRAY)
        val onSurface =
            MaterialColors.getColor(themed, materialR.attr.colorOnSurface, Color.WHITE)
        val onSurfaceVariant =
            MaterialColors.getColor(themed, materialR.attr.colorOnSurfaceVariant, Color.LTGRAY)
        val primary =
            MaterialColors.getColor(themed, appcompatR.attr.colorPrimary, Color.CYAN)
        val onPrimary =
            MaterialColors.getColor(themed, materialR.attr.colorOnPrimary, Color.BLACK)
        val primaryContainer =
            MaterialColors.getColor(themed, materialR.attr.colorPrimaryContainer, surfaceHigh)
        val onPrimaryContainer =
            MaterialColors.getColor(themed, materialR.attr.colorOnPrimaryContainer, onSurface)
        val outlineVariant =
            MaterialColors.getColor(themed, materialR.attr.colorOutlineVariant, Color.GRAY)
        val rippleColor = ColorStateList.valueOf((onSurface and 0x00FFFFFF) or 0x1F000000)

        val browserState = browserStore.state
        val tab = tabId?.let { browserState.findTabOrCustomTab(it) } ?: browserState.selectedTab
        val effectiveUrl = url ?: tab?.content?.url
        val effectiveTabId = tab?.id ?: tabId
        val host = translator.hostOf(effectiveUrl)
        val canTranslatePage = translator.isWebPage(effectiveUrl)

        val externalStatus = translator.externalStatusFor(effectiveUrl)
        val isExternalTranslated =
            externalStatus?.phase == RufoxExternalTranslationPhase.TRANSLATED ||
                externalStatus?.phase == RufoxExternalTranslationPhase.TRANSLATING
        val isLocalTranslated =
            tab?.translationsState?.isTranslated == true ||
                tab?.translationsState?.isTranslateProcessing == true
        val isCurrentlyTranslated = isExternalTranslated || isLocalTranslated

        val activeProvider =
            when {
                isExternalTranslated -> externalStatus?.provider ?: translator.provider
                isLocalTranslated -> RufoxTranslationProvider.FIREFOX
                else -> translator.provider
            }
        val activeTargetLang =
            when {
                isExternalTranslated -> externalStatus?.targetLanguage ?: translator.effectiveTargetLanguage()
                isLocalTranslated ->
                    tab?.translationsState?.translationEngineState?.requestedTranslationPair?.toLanguage
                        ?.let(::translationLanguageCode)
                        ?: translator.effectiveTargetLanguage()
                else -> translator.effectiveTargetLanguage()
            }

        var selectedProvider = activeProvider
        var selectedLangPref = translator.targetLanguagePreference
        var actionTaken = false

        fun effectiveSelectedLang(): String =
            translationLanguageCode(selectedLangPref)
                ?: translationLanguageCode(Locale.getDefault().language)
                ?: "en"

        val dialog = BottomSheetDialog(themed)

        val root =
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(24))
                background =
                    GradientDrawable().apply {
                        setColor(surfaceLow)
                        val r = dpf(28f)
                        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                        setStroke(dp(1), (outlineVariant and 0x00FFFFFF) or 0x66000000)
                    }
            }

        root.addView(
            View(themed).apply {
                layoutParams =
                    LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(16)
                    }
                background =
                    GradientDrawable().apply {
                        setColor((onSurfaceVariant and 0x00FFFFFF) or 0x66000000)
                        cornerRadius = dpf(2f)
                    }
            }
        )

        val headerRow =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(18)
                    }
            }

        headerRow.addView(
            LinearLayout(themed).apply {
                gravity = Gravity.CENTER
                layoutParams =
                    LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                        marginEnd = dp(12)
                    }
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(primaryContainer)
                    }
                addView(
                    ImageView(themed).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                        AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_translate_24)
                            ?.mutate()
                            ?.let { drawable ->
                                drawable.setTint(onPrimaryContainer)
                                setImageDrawable(drawable)
                            }
                    }
                )
            }
        )

        headerRow.addView(
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(
                    TextView(themed).apply {
                        text = themed.getString(R.string.rufox_translate_sheet_title)
                        setTextColor(onSurface)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    }
                )
                if (host != null) {
                    addView(
                        TextView(themed).apply {
                            text = host
                            setTextColor(onSurfaceVariant)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                }
            }
        )

        if (isCurrentlyTranslated) {
            headerRow.addView(
                TextView(themed).apply {
                    text = themed.getString(R.string.rufox_translate_sheet_translated_badge)
                    setTextColor(onPrimaryContainer)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    background =
                        GradientDrawable().apply {
                            setColor(primaryContainer)
                            cornerRadius = dpf(14f)
                        }
                }
            )
        }
        root.addView(headerRow)

        root.addView(
            TextView(themed).apply {
                text = themed.getString(R.string.rufox_translate_provider_section)
                setTextColor(onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(dp(4), 0, dp(4), dp(8))
                    }
            }
        )

        val providerButtons = LinkedHashMap<RufoxTranslationProvider, TextView>()
        val segmentBar =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background =
                    GradientDrawable().apply {
                        setColor(surfaceHigh)
                        cornerRadius = dpf(22f)
                    }
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(16)
                    }
            }

        lateinit var refreshUi: () -> Unit

        for (entry in RufoxTranslationProvider.entries) {
            val seg =
                TextView(themed).apply {
                    text = themed.getString(entry.shortTitle)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        if (selectedProvider != entry) {
                            selectedProvider = entry
                            refreshUi()
                        }
                    }
                }
            providerButtons[entry] = seg
            segmentBar.addView(seg)
        }
        root.addView(segmentBar)

        root.addView(
            TextView(themed).apply {
                text = themed.getString(R.string.rufox_translate_target_language)
                setTextColor(onSurfaceVariant)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(dp(4), 0, dp(4), dp(8))
                    }
            }
        )

        val languageValueView =
            TextView(themed).apply {
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

        val languageShape =
            GradientDrawable().apply {
                setColor(surfaceHigh)
                cornerRadius = dpf(18f)
            }
        val languageCard =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(12), dp(13))
                background = RippleDrawable(rippleColor, languageShape, languageShape)
                isClickable = true
                isFocusable = true
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(16)
                    }
                addView(
                    ImageView(themed).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                                marginEnd = dp(12)
                            }
                        AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_globe_24)
                            ?.mutate()
                            ?.let { drawable ->
                                drawable.setTint(primary)
                                setImageDrawable(drawable)
                            }
                    }
                )
                addView(
                    LinearLayout(themed).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(languageValueView)
                        addView(
                            TextView(themed).apply {
                                text = themed.getString(R.string.rufox_translate_target_language_hint)
                                setTextColor(onSurfaceVariant)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                setPadding(0, dp(2), 0, 0)
                            }
                        )
                    }
                )
                addView(
                    ImageView(themed).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                        AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_chevron_right_24)
                            ?.mutate()
                            ?.let { drawable ->
                                drawable.setTint(onSurfaceVariant)
                                setImageDrawable(drawable)
                            }
                    }
                )
                setOnClickListener {
                    showLanguagePicker(
                        themed = themed,
                        browserStore = browserStore,
                        provider = selectedProvider,
                        currentPref = selectedLangPref,
                        surfaceLow = surfaceLow,
                        surfaceHigh = surfaceHigh,
                        onSurface = onSurface,
                        onSurfaceVariant = onSurfaceVariant,
                        primary = primary,
                        primaryContainer = primaryContainer,
                        onPrimaryContainer = onPrimaryContainer,
                        outlineVariant = outlineVariant,
                        rippleColor = rippleColor,
                    ) { pickedCode ->
                        selectedLangPref = pickedCode
                        refreshUi()
                    }
                }
            }
        root.addView(languageCard)

        val actionContainer =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(16)
                    }
            }
        root.addView(actionContainer)

        fun createPillButton(
            label: String,
            bgColor: Int,
            fgColor: Int,
            enabled: Boolean,
            weight: Float,
            marginEndDp: Int = 0,
            onClick: () -> Unit,
        ): TextView {
            val shape =
                GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = dpf(24f)
                }
            return TextView(themed).apply {
                text = label
                setTextColor(fgColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minHeight = dp(48)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = RippleDrawable(rippleColor, shape, shape)
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.45f
                isClickable = enabled
                isFocusable = enabled
                layoutParams =
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
                        if (marginEndDp > 0) marginEnd = dp(marginEndDp)
                    }
                setOnClickListener {
                    if (!actionTaken) {
                        actionTaken = true
                        dialog.dismiss()
                        onClick()
                    }
                }
            }
        }

        refreshUi = {
            for ((entry, view) in providerButtons) {
                val active = entry == selectedProvider
                val bg =
                    GradientDrawable().apply {
                        setColor(if (active) primaryContainer else Color.TRANSPARENT)
                        cornerRadius = dpf(18f)
                    }
                view.background = RippleDrawable(rippleColor, bg, bg)
                view.setTextColor(if (active) onPrimaryContainer else onSurfaceVariant)
                view.typeface =
                    Typeface.create(
                        if (active) "sans-serif-medium" else "sans-serif",
                        Typeface.NORMAL,
                    )
            }

            val effLang = effectiveSelectedLang()
            val effName = rufoxLanguageDisplayName(effLang)
            languageValueView.text =
                if (selectedLangPref.isEmpty()) {
                    themed.getString(R.string.rufox_translate_language_auto_short, effName)
                } else {
                    effName
                }

            actionContainer.removeAllViews()
            val hasChanges = selectedProvider != activeProvider || effLang != activeTargetLang
            when {
                isCurrentlyTranslated && !hasChanges -> {
                    actionContainer.addView(
                        createPillButton(
                            label = themed.getString(R.string.rufox_translate_show_original),
                            bgColor = primaryContainer,
                            fgColor = onPrimaryContainer,
                            enabled = true,
                            weight = 1f,
                        ) {
                            translator.restoreCurrent(browserStore, effectiveTabId)
                        }
                    )
                }
                isCurrentlyTranslated && hasChanges -> {
                    actionContainer.addView(
                        createPillButton(
                            label = themed.getString(R.string.rufox_translate_original_short),
                            bgColor = surfaceHigh,
                            fgColor = onSurface,
                            enabled = true,
                            weight = 1f,
                            marginEndDp = 10,
                        ) {
                            translator.restoreCurrent(browserStore, effectiveTabId)
                        }
                    )
                    actionContainer.addView(
                        createPillButton(
                            label = themed.getString(R.string.rufox_translate_action_retranslate),
                            bgColor = primary,
                            fgColor = onPrimary,
                            enabled = canTranslatePage,
                            weight = 1.3f,
                        ) {
                            translator.applyAndTranslate(
                                browserStore = browserStore,
                                newProvider = selectedProvider,
                                newTargetLanguage = selectedLangPref,
                                tabId = effectiveTabId,
                            )
                        }
                    )
                }
                else -> {
                    actionContainer.addView(
                        createPillButton(
                            label = themed.getString(R.string.rufox_translate_action_translate),
                            bgColor = primary,
                            fgColor = onPrimary,
                            enabled = canTranslatePage,
                            weight = 1f,
                        ) {
                            translator.applyAndTranslate(
                                browserStore = browserStore,
                                newProvider = selectedProvider,
                                newTargetLanguage = selectedLangPref,
                                tabId = effectiveTabId,
                            )
                        }
                    )
                }
            }
        }
        refreshUi()

        val hasNeverRow = host != null
        val openSettings = onOpenSettings
        val hasSettingsRow = openSettings != null
        if (host != null) {
            val topR = dpf(18f)
            val botR = dpf(if (hasSettingsRow) 6f else 18f)
            val neverShape =
                GradientDrawable().apply {
                    setColor(surfaceHigh)
                    cornerRadii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                }
            val nativeSites = browserState.translationEngine.neverTranslateSites.orEmpty()
            val neverSwitch =
                MaterialSwitch(themed).apply {
                    isChecked = translator.isNeverTranslated(effectiveUrl, nativeSites)
                    setOnCheckedChangeListener { _, checked ->
                        translator.setNeverTranslate(effectiveUrl, checked)
                    }
                }
            val neverRow =
                LinearLayout(themed).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(10), dp(12), dp(10))
                    background = RippleDrawable(rippleColor, neverShape, neverShape)
                    isClickable = true
                    isFocusable = true
                    layoutParams =
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            if (hasSettingsRow) bottomMargin = dp(3)
                        }
                    setOnClickListener { neverSwitch.toggle() }
                    addView(
                        LinearLayout(themed).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams =
                                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                    marginEnd = dp(12)
                                }
                            addView(
                                TextView(themed).apply {
                                    text = themed.getString(R.string.rufox_translate_never_site)
                                    setTextColor(onSurface)
                                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                                }
                            )
                            addView(
                                TextView(themed).apply {
                                    text = host
                                    setTextColor(onSurfaceVariant)
                                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                    maxLines = 1
                                    ellipsize = TextUtils.TruncateAt.END
                                }
                            )
                        }
                    )
                    addView(neverSwitch)
                }
            root.addView(neverRow)
        }

        if (openSettings != null) {
            val topR = dpf(if (hasNeverRow) 6f else 18f)
            val botR = dpf(18f)
            val settingsShape =
                GradientDrawable().apply {
                    setColor(surfaceHigh)
                    cornerRadii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                }
            val settingsRow =
                LinearLayout(themed).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(14), dp(12), dp(14))
                    background = RippleDrawable(rippleColor, settingsShape, settingsShape)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (!actionTaken) {
                            actionTaken = true
                            dialog.dismiss()
                            openSettings()
                        }
                    }
                    addView(
                        ImageView(themed).apply {
                            layoutParams =
                                LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                                    marginEnd = dp(12)
                                }
                            AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_settings_24)
                                ?.mutate()
                                ?.let { drawable ->
                                    drawable.setTint(onSurfaceVariant)
                                    setImageDrawable(drawable)
                                }
                        }
                    )
                    addView(
                        TextView(themed).apply {
                            text = themed.getString(R.string.rufox_translate_open_settings)
                            setTextColor(onSurface)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                            layoutParams =
                                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        }
                    )
                    addView(
                        ImageView(themed).apply {
                            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                            AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_chevron_right_24)
                                ?.mutate()
                                ?.let { drawable ->
                                    drawable.setTint(onSurfaceVariant)
                                    setImageDrawable(drawable)
                                }
                        }
                    )
                }
            root.addView(settingsRow)
        }

        dialog.setContentView(root)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnShowListener {
            dialog.findViewById<View>(materialR.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    this.state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        dialog.setOnDismissListener {
            if (!actionTaken && !isCurrentlyTranslated) {
                translator.setTargetLanguage(selectedLangPref)
                translator.setProvider(selectedProvider)
            }
        }
        dialog.show()
        return dialog
    }

    private fun buildLanguageOptions(
        browserStore: BrowserStore,
        provider: RufoxTranslationProvider,
    ): List<LanguageOption> {
        val displayLocale = Locale.getDefault()
        val engineCodes =
            if (provider == RufoxTranslationProvider.FIREFOX) {
                browserStore.state.translationEngine.supportedLanguages?.toLanguages
                    ?.mapNotNull { translationLanguageCode(it.code) }
                    ?.distinct()
                    .orEmpty()
            } else {
                emptyList()
            }

        val allCodes =
            if (engineCodes.isNotEmpty()) {
                engineCodes
            } else {
                (POPULAR_LANGUAGES + Locale.getISOLanguages().mapNotNull(::translationLanguageCode))
                    .distinct()
            }

        val popularOrder = POPULAR_LANGUAGES.withIndex().associate { (i, c) -> c to i }
        return allCodes
            .map { code ->
                val locale = Locale.forLanguageTag(code)
                val display = rufoxLanguageDisplayName(code)
                val native =
                    locale.getDisplayLanguage(locale).ifBlank { display }.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
                    }
                LanguageOption(code = code, displayName = display, nativeName = native)
            }
            .sortedWith(
                compareBy<LanguageOption>(
                    { popularOrder[it.code] ?: Int.MAX_VALUE },
                    { it.displayName.lowercase(displayLocale) },
                )
            )
    }

    @Suppress("LongParameterList")
    private fun showLanguagePicker(
        themed: Context,
        browserStore: BrowserStore,
        provider: RufoxTranslationProvider,
        currentPref: String,
        surfaceLow: Int,
        surfaceHigh: Int,
        onSurface: Int,
        onSurfaceVariant: Int,
        primary: Int,
        primaryContainer: Int,
        onPrimaryContainer: Int,
        outlineVariant: Int,
        rippleColor: ColorStateList,
        onPicked: (String) -> Unit,
    ) {
        val density = themed.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        fun dpf(value: Float): Float = value * density

        val picker = BottomSheetDialog(themed)
        val options = buildLanguageOptions(browserStore, provider)
        val deviceLangName =
            rufoxLanguageDisplayName(translationLanguageCode(Locale.getDefault().language) ?: "en")

        val container =
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(20))
                background =
                    GradientDrawable().apply {
                        setColor(surfaceLow)
                        val r = dpf(28f)
                        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                        setStroke(dp(1), (outlineVariant and 0x00FFFFFF) or 0x66000000)
                    }
            }

        container.addView(
            View(themed).apply {
                layoutParams =
                    LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(14)
                    }
                background =
                    GradientDrawable().apply {
                        setColor((onSurfaceVariant and 0x00FFFFFF) or 0x66000000)
                        cornerRadius = dpf(2f)
                    }
            }
        )

        container.addView(
            TextView(themed).apply {
                text = themed.getString(R.string.rufox_translate_pick_language)
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(dp(4), 0, dp(4), dp(12))
                    }
            }
        )

        val searchBox =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(4), dp(14), dp(4))
                background =
                    GradientDrawable().apply {
                        setColor(surfaceHigh)
                        cornerRadius = dpf(16f)
                    }
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(12)
                    }
                addView(
                    ImageView(themed).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                                marginEnd = dp(10)
                            }
                        AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_search_20)
                            ?.mutate()
                            ?.let { drawable ->
                                drawable.setTint(onSurfaceVariant)
                                setImageDrawable(drawable)
                            }
                    }
                )
            }

        val searchInput =
            EditText(themed).apply {
                hint = themed.getString(R.string.rufox_translate_search_language)
                setHintTextColor(onSurfaceVariant)
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                background = null
                isSingleLine = true
                setPadding(0, dp(10), 0, dp(10))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        searchBox.addView(searchInput)
        container.addView(searchBox)

        val listLayout =
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
            }

        val maxListHeight = (themed.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val scroll =
            ScrollView(themed).apply {
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        maxListHeight,
                    )
                addView(listLayout)
            }
        container.addView(scroll)

        fun addRow(title: String, subtitle: String?, selected: Boolean, codeToPick: String) {
            val shape =
                GradientDrawable().apply {
                    setColor(if (selected) primaryContainer else Color.TRANSPARENT)
                    cornerRadius = dpf(14f)
                }
            val row =
                LinearLayout(themed).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    background = RippleDrawable(rippleColor, shape, shape)
                    isClickable = true
                    isFocusable = true
                    layoutParams =
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            bottomMargin = dp(2)
                        }
                    setOnClickListener {
                        picker.dismiss()
                        onPicked(codeToPick)
                    }
                    addView(
                        LinearLayout(themed).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams =
                                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            addView(
                                TextView(themed).apply {
                                    text = title
                                    setTextColor(if (selected) onPrimaryContainer else onSurface)
                                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                                    typeface =
                                        Typeface.create(
                                            if (selected) "sans-serif-medium" else "sans-serif",
                                            Typeface.NORMAL,
                                        )
                                }
                            )
                            if (!subtitle.isNullOrEmpty() && subtitle != title) {
                                addView(
                                    TextView(themed).apply {
                                        text = subtitle
                                        setTextColor(
                                            if (selected) onPrimaryContainer else onSurfaceVariant
                                        )
                                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                    }
                                )
                            }
                        }
                    )
                    if (selected) {
                        addView(
                            ImageView(themed).apply {
                                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                                AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_checkmark_24)
                                    ?.mutate()
                                    ?.let { drawable ->
                                        drawable.setTint(primary)
                                        setImageDrawable(drawable)
                                    }
                            }
                        )
                    }
                }
            listLayout.addView(row)
        }

        fun renderList(query: String) {
            listLayout.removeAllViews()
            val q = query.trim().lowercase(Locale.getDefault())
            val autoLabel = themed.getString(R.string.rufox_translate_language_auto, deviceLangName)
            if (q.isEmpty() || autoLabel.lowercase(Locale.getDefault()).contains(q)) {
                addRow(
                    title = autoLabel,
                    subtitle = null,
                    selected = currentPref.isEmpty(),
                    codeToPick = "",
                )
            }
            for (opt in options) {
                if (
                    q.isNotEmpty() &&
                        !opt.displayName.lowercase(Locale.getDefault()).contains(q) &&
                        !opt.nativeName.lowercase(Locale.getDefault()).contains(q) &&
                        !opt.code.contains(q)
                ) {
                    continue
                }
                addRow(
                    title = opt.displayName,
                    subtitle = opt.nativeName,
                    selected = currentPref == opt.code,
                    codeToPick = opt.code,
                )
            }
        }

        renderList("")
        searchInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderList(s?.toString().orEmpty())
                }

                override fun afterTextChanged(s: Editable?) = Unit
            }
        )

        picker.setContentView(container)
        picker.setOnShowListener {
            picker.findViewById<View>(materialR.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    this.state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        picker.show()
    }
}
