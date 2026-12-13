/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.contextmenu

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.text.Html
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.annotation.VisibleForTesting
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.text.HtmlCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.textview.MaterialTextView
import mozilla.components.browser.state.state.SessionState

private const val EXPANDED_TITLE_MAX_LINES = 15
private const val EXPRESSIVE_TITLE_MAX_LINES = 5
private const val KEY_TITLE = "title"
private const val KEY_SESSION_ID = "session_id"
private const val KEY_IDS = "ids"
private const val KEY_LABELS = "labels"
private const val KEY_ADDITIONAL_NOTE = "additional_note"
private const val KEY_EXPRESSIVE_PRESENTATION = "expressive_presentation"
private const val EXPRESSIVE_DIM_AMOUNT = 0.48f

/** [DialogFragment] implementation to display the actual context menu dialog. */
class ContextMenuFragment : DialogFragment() {
    internal var feature: ContextMenuFeature? = null

    @VisibleForTesting
    internal val itemIds: List<String> by lazy {
        requireArguments().getStringArrayList(KEY_IDS)!!
    }

    @VisibleForTesting
    internal val itemLabels: List<String> by lazy {
        requireArguments().getStringArrayList(KEY_LABELS)!!
    }

    @VisibleForTesting
    internal val sessionId: String by lazy {
        requireArguments().getString(KEY_SESSION_ID)!!
    }

    @VisibleForTesting
    internal val title: String by lazy {
        requireArguments().getString(KEY_TITLE)!!
    }

    @VisibleForTesting
    internal val additionalNote: String? by lazy {
        requireArguments().getString(KEY_ADDITIONAL_NOTE)
    }

    internal val expressivePresentation: Boolean
        get() = requireArguments().getBoolean(KEY_EXPRESSIVE_PRESENTATION)

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        @SuppressLint("UseGetLayoutInflater") val inflater = LayoutInflater.from(requireContext())

        val builder =
            MaterialAlertDialogBuilder(requireContext())
                .setCustomTitle(createDialogTitleView(inflater))
                .setView(createDialogContentView(inflater))

        if (expressivePresentation) {
            (builder.background as? MaterialShapeDrawable)
                ?.setCornerSize(resources.getDimension(R.dimen.mozac_contextmenu_dialog_corner))
        }
        return builder.create()
    }

    override fun onStart() {
        super.onStart()
        if (!expressivePresentation) return

        // This is compositor-managed blur, never a bitmap or a RenderEffect on the web view.
        // On unsupported devices or when the system disables cross-window blur, the dim stays.
        dialog?.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(EXPRESSIVE_DIM_AMOUNT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply {
                    blurBehindRadius = context.resources
                        .getDimensionPixelSize(R.dimen.mozac_contextmenu_blur_radius)
                }
            }
        }
    }

    @SuppressLint("InflateParams")
    internal fun createDialogTitleView(inflater: LayoutInflater): View {
        return inflater
            .inflate(
                R.layout.mozac_feature_contextmenu_title,
                null,
            )
            .findViewById<AppCompatTextView>(R.id.titleView)
            .apply {
                text = title

                setOnClickListener {
                    maxLines = if (expressivePresentation) {
                        EXPRESSIVE_TITLE_MAX_LINES
                    } else {
                        EXPANDED_TITLE_MAX_LINES
                    }
                }
            }
    }

    @SuppressLint("InflateParams")
    internal fun createDialogContentView(inflater: LayoutInflater): View {
        val view = inflater.inflate(R.layout.mozac_feature_contextmenu_dialog, null)

        view.findViewById<RecyclerView>(R.id.recyclerView).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.VERTICAL, false)
            adapter = ContextMenuAdapter(this@ContextMenuFragment, inflater)
        }

        additionalNote?.let { value ->
            val additionalNoteView = view.findViewById<MaterialTextView>(R.id.additional_note)
            additionalNoteView.visibility = View.VISIBLE
            additionalNoteView.text = getSpannedValueOfString(value)
        }

        return view
    }

    private fun getSpannedValueOfString(value: String) = Html.fromHtml(value, HtmlCompat.FROM_HTML_MODE_LEGACY)

    internal fun onItemSelected(position: Int) {
        feature?.onMenuItemSelected(sessionId, itemIds[position])

        dismiss()
    }

    override fun onCancel(dialog: DialogInterface) {
        feature?.onMenuCancelled(sessionId)
    }

    companion object {
        /** Create a new [ContextMenuFragment]. */
        fun create(
            tab: SessionState,
            title: String,
            ids: List<String>,
            labels: List<String>,
            additionalNote: String?,
            expressivePresentation: Boolean = false,
        ): ContextMenuFragment {
            val arguments = Bundle()
            arguments.putString(KEY_TITLE, title)
            arguments.putStringArrayList(KEY_IDS, ArrayList(ids))
            arguments.putStringArrayList(KEY_LABELS, ArrayList(labels))
            arguments.putString(KEY_SESSION_ID, tab.id)
            arguments.putString(KEY_ADDITIONAL_NOTE, additionalNote)
            arguments.putBoolean(KEY_EXPRESSIVE_PRESENTATION, expressivePresentation)

            val fragment = ContextMenuFragment()
            fragment.arguments = arguments
            return fragment
        }
    }
}

/** RecyclerView adapter for displaying the context menu. */
internal class ContextMenuAdapter(
    private val fragment: ContextMenuFragment,
    private val inflater: LayoutInflater,
) : RecyclerView.Adapter<ContextMenuViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ContextMenuViewHolder {
        val layout = if (fragment.expressivePresentation) {
            R.layout.mozac_feature_contextmenu_expressive_item
        } else {
            R.layout.mozac_feature_contextmenu_item
        }
        return ContextMenuViewHolder(inflater.inflate(layout, parent, false))
    }

    override fun getItemCount(): Int = fragment.itemIds.size

    override fun onBindViewHolder(holder: ContextMenuViewHolder, position: Int) {
        val label = fragment.itemLabels[position]
        holder.labelView.text = label
        if (fragment.expressivePresentation) {
            holder.labelView.bindExpressiveStyle(
                id = fragment.itemIds[position],
                isFirst = position == 0,
                isLast = position == itemCount - 1,
            )
        }

        holder.itemView.setOnClickListener { fragment.onItemSelected(position) }
    }
}

/** View holder for a context menu item. */
internal class ContextMenuViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
    internal val labelView = itemView.findViewById<TextView>(R.id.labelView)
}
