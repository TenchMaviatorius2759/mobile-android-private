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
internal const val RUFOX_SHEET_HIDE_FRICTION = 0.05f
internal const val RUFOX_SHEET_DISMISS_VELOCITY = 2800

internal class RufoxMenuSheetDialog(context: Context, theme: Int) : BottomSheetDialog(context, theme) {
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_DOWN) {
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
    hideFriction: Float = RUFOX_SHEET_HIDE_FRICTION,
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
        isFitToContents = true
        peekHeight = fullPeekHeight
        skipCollapsed = false
        state = BottomSheetBehavior.STATE_EXPANDED
        this.hideFriction = hideFriction
        significantVelocityThreshold = RUFOX_SHEET_DISMISS_VELOCITY
    }

    behavior.addBottomSheetCallback(
        object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_COLLAPSED) {
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
        },
    )

    sheet.addOnLayoutChangeListener { view, _, top, _, bottom, _, oldTop, _, oldBottom ->
        val measuredHeight = bottom - top
        val previousHeight = oldBottom - oldTop
        if (measuredHeight > 0 && measuredHeight != previousHeight) {
            view.post {
                val state = behavior.state
                if (
                    view.isAttachedToWindow &&
                        view.height > 0 &&
                        behavior.peekHeight != view.height &&
                        state != BottomSheetBehavior.STATE_DRAGGING &&
                        state != BottomSheetBehavior.STATE_SETTLING &&
                        state != BottomSheetBehavior.STATE_HIDDEN
                ) {
                    behavior.peekHeight = view.height
                }
            }
        }
    }

    ViewCompat.setOnApplyWindowInsetsListener(sheet) { view, insets ->
        val bars = insets.getInsets(systemBars())
        view.setPadding(0, bars.top, 0, bars.bottom)
        behavior.maxHeight = heightForTopInset(bars.top)
        insets
    }
    return behavior
}
