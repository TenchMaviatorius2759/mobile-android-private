package org.mozilla.fenix.library.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.DiffUtil
import org.mozilla.fenix.library.history.viewholders.HistoryListItemViewHolder
import org.mozilla.fenix.selection.SelectionHolder

class HistoryAdapter(
    private val store: HistoryFragmentStore,
    private val onRecentlyClosedClicked: () -> Unit,
    private val onHistoryItemClicked: (History) -> Unit,
    private val onDeleteInitiated: (Set<History>) -> Unit,
    private val onEmptyStateChanged: (Boolean) -> Unit,
) : PagingDataAdapter<History, HistoryListItemViewHolder>(historyDiffCallback), SelectionHolder<History> {

    private var mode: HistoryFragmentState.Mode = HistoryFragmentState.Mode.Normal
    private var pendingDeletionItems = emptySet<PendingDeletionHistory>()
    private val itemsWithHeaders: MutableMap<HistoryItemTimeGroup, Int> = mutableMapOf()
    private var isEmpty = true

    override val selectedItems
        get() = mode.selectedItems

    override fun getItemViewType(position: Int): Int = HistoryListItemViewHolder.LAYOUT_ID

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryListItemViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(viewType, parent, false)

        return HistoryListItemViewHolder(
            view = view,
            selectionHolder = this,
            store = store,
            onHistoryItemClicked = onHistoryItemClicked,
            onRecentlyClosedClicked = onRecentlyClosedClicked,
            onDeleteInitiated = onDeleteInitiated,
        )
    }

    fun updateMode(mode: HistoryFragmentState.Mode) {
        this.mode = mode
        if (itemCount > 0) notifyItemChanged(0)
    }

    private fun isItemPendingDeletion(item: History): Boolean {
        if (pendingDeletionItems.isEmpty()) return false
        return when (item) {
            is History.Regular ->
                pendingDeletionItems.any { it is PendingDeletionHistory.Item && it.visitedAt == item.visitedAt }
            is History.Group -> {
                if (pendingDeletionItems.any { it is PendingDeletionHistory.Group && it.visitedAt == item.visitedAt }) {
                    true
                } else {
                    val hiddenChildren =
                        item.items.count { meta ->
                            pendingDeletionItems.any {
                                it is PendingDeletionHistory.MetaData &&
                                    it.key == meta.historyMetadataKey &&
                                    it.visitedAt == meta.visitedAt
                            }
                        }
                    hiddenChildren == item.items.size
                }
            }
            else -> false
        }
    }

    private fun adjacentVisibleTimeGroup(startPosition: Int, step: Int): HistoryItemTimeGroup? {
        var index = startPosition + step
        var scanned = 0
        while (index in 0 until itemCount && scanned < 8) {
            val candidate = peek(index) ?: return null
            if (!isItemPendingDeletion(candidate)) return candidate.historyTimeGroup
            index += step
            scanned++
        }
        return null
    }

    @Suppress("CognitiveComplexMethod", "CyclomaticComplexMethod")
    override fun onBindViewHolder(holder: HistoryListItemViewHolder, position: Int) {
        val current = getItem(position) ?: return
        var isPendingDeletion = false
        var groupPendingDeletionCount = 0
        var timeGroup: HistoryItemTimeGroup? = null
        if (position == 0) {
            isEmpty = true
        }

        if (pendingDeletionItems.isNotEmpty()) {
            when (current) {
                is History.Regular -> {
                    isPendingDeletion =
                        pendingDeletionItems.find {
                            it is PendingDeletionHistory.Item && it.visitedAt == current.visitedAt
                        } != null
                }
                is History.Group -> {
                    isPendingDeletion =
                        pendingDeletionItems.find {
                            it is PendingDeletionHistory.Group && it.visitedAt == current.visitedAt
                        } != null

                    if (!isPendingDeletion) {
                        groupPendingDeletionCount =
                            current.items
                                .count { historyMetadata ->
                                    pendingDeletionItems.find {
                                        it is PendingDeletionHistory.MetaData &&
                                            it.key == historyMetadata.historyMetadataKey &&
                                            it.visitedAt == historyMetadata.visitedAt
                                    } != null
                                }
                                .also {
                                    if (it == current.items.size) {
                                        isPendingDeletion = true
                                    }
                                }
                    }
                }
                else -> {}
            }
        }

        if (itemsWithHeaders.containsKey(current.historyTimeGroup)) {
            if (isPendingDeletion && itemsWithHeaders[current.historyTimeGroup] == position) {
                itemsWithHeaders.remove(current.historyTimeGroup)
            } else if (!isPendingDeletion && position <= itemsWithHeaders[current.historyTimeGroup] as Int) {
                itemsWithHeaders[current.historyTimeGroup] = position
                timeGroup = current.historyTimeGroup
            }
        } else if (!isPendingDeletion) {
            itemsWithHeaders[current.historyTimeGroup] = position
            timeGroup = current.historyTimeGroup
        }

        if (isEmpty && !isPendingDeletion) {
            isEmpty = false
            onEmptyStateChanged.invoke(isEmpty)
        } else if (position + 1 == itemCount) {
            if (isEmpty) {
                onEmptyStateChanged.invoke(isEmpty)
            }
        }

        val prevGroup = adjacentVisibleTimeGroup(position, -1)
        val nextGroup = adjacentVisibleTimeGroup(position, 1)
        val isFirstInGroup = timeGroup != null || prevGroup != current.historyTimeGroup
        val isLastInGroup = nextGroup != current.historyTimeGroup

        holder.bind(
            item = current,
            timeGroup = timeGroup,
            showTopContent = position == 0,
            mode = mode,
            isPendingDeletion = isPendingDeletion,
            groupPendingDeletionCount = groupPendingDeletionCount,
            isFirstInGroup = isFirstInGroup,
            isLastInGroup = isLastInGroup,
        )
    }

    fun updatePendingDeletionItems(pendingDeletionItems: Set<PendingDeletionHistory>) {
        this.pendingDeletionItems = pendingDeletionItems
    }

    companion object {
        private val historyDiffCallback =
            object : DiffUtil.ItemCallback<History>() {
                override fun areItemsTheSame(oldItem: History, newItem: History): Boolean {
                    return oldItem == newItem
                }

                override fun areContentsTheSame(oldItem: History, newItem: History): Boolean {
                    return oldItem == newItem
                }

                override fun getChangePayload(oldItem: History, newItem: History): Any? {
                    return newItem
                }
            }
    }
}
