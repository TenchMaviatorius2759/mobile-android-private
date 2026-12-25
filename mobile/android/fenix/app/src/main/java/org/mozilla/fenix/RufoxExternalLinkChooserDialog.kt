package org.mozilla.fenix

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.text.TextUtils
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.R as appcompatR
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.R as materialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.containers.RufoxContainers

internal object RufoxExternalLinkChooserDialog {

    fun show(
        activity: Activity,
        uri: Uri,
        onPick: (private: Boolean, containerContextId: String?) -> Unit,
        onCancel: () -> Unit,
    ): BottomSheetDialog {
        val themed = ContextThemeWrapper(activity, R.style.NormalTheme).apply {
            val nightOverride =
                when (AppCompatDelegate.getDefaultNightMode()) {
                    AppCompatDelegate.MODE_NIGHT_YES -> Configuration.UI_MODE_NIGHT_YES
                    AppCompatDelegate.MODE_NIGHT_NO -> Configuration.UI_MODE_NIGHT_NO
                    else -> null
                }
            if (nightOverride != null) {
                val config = Configuration(activity.resources.configuration)
                config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightOverride
                applyOverrideConfiguration(config)
            }
        }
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
        val rippleColor = ColorStateList.valueOf((onSurface and 0x00FFFFFF) or 0x1F000000)

        var handled = false
        val dialog = BottomSheetDialog(themed, R.style.BottomSheet)

        val root =
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(24))
                background =
                    GradientDrawable().apply {
                        setColor(surfaceLow)
                        val r = dpf(28f)
                        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    }
            }

        val handle =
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
        root.addView(handle)

        val title =
            TextView(themed).apply {
                text = themed.getString(R.string.rufox_external_link_title)
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(dp(4), 0, dp(4), dp(8))
                    }
            }
        root.addView(title)

        val displayHost = uri.host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: uri.toString()
        val displayUrl = uri.toString().removePrefix("https://").removePrefix("http://")
        val urlPillShape =
            GradientDrawable().apply {
                setColor(surfaceHigh)
                cornerRadius = dpf(14f)
            }
        val urlPill =
            LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(12), dp(10))
                background = urlPillShape
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(14)
                    }
            }
        val urlTextColumn =
            LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        val hostTextView =
            TextView(themed).apply {
                text = displayHost
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        urlTextColumn.addView(hostTextView)
        val urlTextView: TextView? =
            if (displayUrl != displayHost) {
                TextView(themed).apply {
                    text = displayUrl
                    setTextColor(onSurfaceVariant)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                    setPadding(0, dp(2), 0, 0)
                }.also(urlTextColumn::addView)
            } else {
                null
            }
        val expandChevron =
            ImageView(themed).apply {
                visibility = View.GONE
                layoutParams =
                    LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                        marginStart = dp(8)
                    }
                AppCompatResources.getDrawable(themed, iconsR.drawable.mozac_ic_chevron_down_16)
                    ?.mutate()
                    ?.let { drawable ->
                        drawable.setTint(onSurfaceVariant)
                        setImageDrawable(drawable)
                    }
            }
        urlPill.addView(urlTextColumn)
        urlPill.addView(expandChevron)

        var urlExpandable = false
        var urlExpanded = false

        fun isEllipsized(view: TextView?): Boolean {
            val layout = view?.layout ?: return false
            val lines = layout.lineCount
            return lines > 0 && layout.getEllipsisCount(lines - 1) > 0
        }

        fun updateExpandability() {
            if (urlExpanded || urlExpandable) return
            if (isEllipsized(hostTextView) || isEllipsized(urlTextView)) {
                urlExpandable = true
                expandChevron.visibility = View.VISIBLE
                urlPill.background = RippleDrawable(rippleColor, urlPillShape, urlPillShape)
                urlPill.isClickable = true
                urlPill.isFocusable = true
                urlPill.setOnClickListener {
                    urlExpanded = !urlExpanded
                    TransitionManager.beginDelayedTransition(
                        root,
                        ChangeBounds().apply {
                            duration = 180L
                            interpolator = DecelerateInterpolator()
                        },
                    )
                    if (urlExpanded) {
                        hostTextView.maxLines = 4
                        hostTextView.ellipsize = TextUtils.TruncateAt.END
                        if (urlTextView != null) {
                            urlTextView.maxLines = 16
                            urlTextView.ellipsize = TextUtils.TruncateAt.END
                        }
                    } else {
                        hostTextView.maxLines = 1
                        hostTextView.ellipsize = TextUtils.TruncateAt.END
                        if (urlTextView != null) {
                            urlTextView.maxLines = 1
                            urlTextView.ellipsize = TextUtils.TruncateAt.MIDDLE
                        }
                    }
                    expandChevron.animate().rotation(if (urlExpanded) 180f else 0f).setDuration(180L).start()
                }
            }
        }

        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateExpandability() }
        hostTextView.addOnLayoutChangeListener(layoutListener)
        urlTextView?.addOnLayoutChangeListener(layoutListener)
        root.addView(urlPill)

        fun createActionRow(
            @DrawableRes iconRes: Int,
            @StringRes labelRes: Int,
            @StringRes subtitleRes: Int,
            iconTint: Int,
            topRadiusDp: Float,
            bottomRadiusDp: Float,
            onClick: () -> Unit,
        ): View {
            val shape =
                GradientDrawable().apply {
                    setColor(surfaceHigh)
                    val top = dpf(topRadiusDp)
                    val bottom = dpf(bottomRadiusDp)
                    cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
                }
            return LinearLayout(themed).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = RippleDrawable(rippleColor, shape, shape)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!handled) {
                        handled = true
                        dialog.dismiss()
                        onClick()
                    }
                }
                addView(
                    ImageView(themed).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                                marginEnd = dp(14)
                            }
                        AppCompatResources.getDrawable(themed, iconRes)?.mutate()?.let { drawable ->
                            drawable.setTint(iconTint)
                            setImageDrawable(drawable)
                        }
                    }
                )
                addView(
                    LinearLayout(themed).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(
                            TextView(themed).apply {
                                text = themed.getString(labelRes)
                                setTextColor(onSurface)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                            }
                        )
                        addView(
                            TextView(themed).apply {
                                text = themed.getString(subtitleRes)
                                setTextColor(onSurfaceVariant)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                setPadding(0, dp(2), 0, 0)
                            }
                        )
                    }
                )
            }
        }

        val normalRow =
            createActionRow(
                iconRes = iconsR.drawable.mozac_ic_globe_24,
                labelRes = R.string.rufox_external_link_normal,
                subtitleRes = R.string.rufox_external_link_normal_summary,
                iconTint = primary,
                topRadiusDp = 18f,
                bottomRadiusDp = 6f,
                onClick = { onPick(false, null) },
            )
        normalRow.layoutParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(3)
            }
        root.addView(normalRow)

        val privateRow =
            createActionRow(
                iconRes = R.drawable.rufox_ic_incognito_24,
                labelRes = R.string.rufox_external_link_private,
                subtitleRes = R.string.rufox_external_link_private_summary,
                iconTint = onSurface,
                topRadiusDp = 6f,
                bottomRadiusDp = 18f,
                onClick = { onPick(true, null) },
            )
        privateRow.layoutParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        root.addView(privateRow)

        val containers = RufoxContainers.all
        if (containers.isNotEmpty()) {
            root.addView(
                TextView(themed).apply {
                    text = themed.getString(R.string.rufox_external_link_container)
                    setTextColor(onSurfaceVariant)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    layoutParams =
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            setMargins(dp(4), dp(14), dp(4), dp(8))
                        }
                }
            )
            val chipRow =
                LinearLayout(themed).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
            for ((index, container) in containers.withIndex()) {
                val colorArgb = container.color.toArgb()
                val chipShape =
                    GradientDrawable().apply {
                        setColor(surfaceHigh)
                        cornerRadius = dpf(14f)
                        setStroke(dp(1), (colorArgb and 0x00FFFFFF) or 0x55000000)
                    }
                val chip =
                    LinearLayout(themed).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(9), dp(14), dp(9))
                        background = RippleDrawable(rippleColor, chipShape, chipShape)
                        isClickable = true
                        isFocusable = true
                        layoutParams =
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                            ).apply {
                                if (index > 0) marginStart = dp(8)
                            }
                        setOnClickListener {
                            if (!handled) {
                                handled = true
                                dialog.dismiss()
                                onPick(false, container.contextId)
                            }
                        }
                        addView(
                            ImageView(themed).apply {
                                layoutParams =
                                    LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                                        marginEnd = dp(8)
                                    }
                                AppCompatResources.getDrawable(themed, container.icon)?.mutate()?.let { drawable ->
                                    drawable.setTint(colorArgb)
                                    setImageDrawable(drawable)
                                }
                            }
                        )
                        addView(
                            TextView(themed).apply {
                                text = container.name(themed)
                                setTextColor(onSurface)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                                maxLines = 1
                            }
                        )
                    }
                chipRow.addView(chip)
            }
            root.addView(
                HorizontalScrollView(themed).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(chipRow)
                }
            )
        }

        dialog.setContentView(root)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnShowListener {
            dialog.findViewById<View>(materialR.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        dialog.setOnDismissListener {
            if (!handled) {
                handled = true
                onCancel()
            }
        }
        dialog.show()
        return dialog
    }
}
