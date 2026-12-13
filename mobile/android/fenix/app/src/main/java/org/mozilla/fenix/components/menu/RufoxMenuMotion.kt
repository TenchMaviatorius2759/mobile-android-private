/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import com.google.android.material.R as materialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.mozilla.fenix.R

private const val PRIVATE_HOME_MENU_BACKGROUND_ALPHA = 100

internal class RufoxMenuSheetDialog(context: Context, theme: Int) : BottomSheetDialog(context, theme) {
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_DOWN) {
            // Holding the hardware key must not keep dismissing and reopening the menu.
            if (event.repeatCount == 0) dismiss()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

internal fun BottomSheetDialog.prepareRufoxMenuWindow(privateHome: Boolean) {
    val resolver = context.contentResolver
    val reducedMotion =
        Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f ||
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    window?.apply {
        setWindowAnimations(if (reducedMotion) 0 else R.style.Rufox_Menu_SheetMotion)
        if (privateHome) {
            setBackgroundDrawable(
                Color.BLACK.toDrawable().mutate().apply { alpha = PRIVATE_HOME_MENU_BACKGROUND_ALPHA },
            )
        }
    }
}

internal fun menuSystemBars(view: View): Insets? =
    ViewCompat.getRootWindowInsets(view)?.getInsets(systemBars())

internal fun Dialog.currentMenuTopInset(): Int =
    window?.decorView?.let(::menuSystemBars)?.top ?: 0

internal fun BottomSheetDialog.prepareRufoxMenuSheet(
    maxWidth: Int,
    fullPeekHeight: Int,
    heightForTopInset: (Int) -> Int,
    hideFriction: Float,
    initialInsets: Insets?,
    drawNativeSurface: Boolean = true,
): BottomSheetBehavior<View>? {
    val sheet = findViewById<View>(materialR.id.design_bottom_sheet) ?: return null
    if (drawNativeSurface) {
        sheet.setBackgroundResource(R.drawable.bottom_sheet_with_top_rounded_corners)
    }
    initialInsets?.let { sheet.setPadding(0, it.top, 0, it.bottom) }

    val behavior = BottomSheetBehavior.from(sheet).apply {
        this.maxWidth = maxWidth
        this.maxHeight = heightForTopInset(initialInsets?.top ?: 0)
        peekHeight = fullPeekHeight
        skipCollapsed = true
        state = BottomSheetBehavior.STATE_EXPANDED
        this.hideFriction = hideFriction
    }

    ViewCompat.setOnApplyWindowInsetsListener(sheet) { view, insets ->
        val bars = insets.getInsets(systemBars())
        view.setPadding(0, bars.top, 0, bars.bottom)
        behavior.maxHeight = heightForTopInset(bars.top)
        insets
    }
    return behavior
}
