package com.duyzz.manager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duyzz.manager.R
import com.duyzz.manager.model.FileItem
import com.duyzz.manager.utils.FileUtils
import java.util.Locale

class FileAdapter(
    private val onItemClick: (FileItem) -> Unit,
    private val onItemLongClick: (FileItem) -> Unit,
    private val onIconClick: (FileItem) -> Unit
) : ListAdapter<FileItem, FileAdapter.FileViewHolder>(DiffCallback) {

    private val selectedPaths: LinkedHashSet<String> = LinkedHashSet()
    var isGridMode: Boolean = false

    fun getSelectedItems(): List<FileItem> {
        return currentList.filter { it.path in selectedPaths }
    }

    fun getSelectedCount(): Int = selectedPaths.size

    fun isSelectionMode(): Boolean = selectedPaths.isNotEmpty()

    fun toggleSelection(item: FileItem) {
        if (!selectedPaths.remove(item.path)) {
            selectedPaths.add(item.path)
        }
        val index: Int = currentList.indexOfFirst { it.path == item.path }
        if (index != -1) notifyItemChanged(index)
    }

    fun selectAll() {
        selectedPaths.clear()
        currentList.forEach { selectedPaths.add(it.path) }
        notifyItemRangeChanged(0, itemCount)
    }

    fun invertSelection() {
        val next: LinkedHashSet<String> = LinkedHashSet()
        currentList.forEach { item ->
            if (item.path !in selectedPaths) {
                next.add(item.path)
            }
        }
        selectedPaths.clear()
        selectedPaths.addAll(next)
        notifyItemRangeChanged(0, itemCount)
    }

    fun clearSelection() {
        if (selectedPaths.isEmpty()) return
        selectedPaths.clear()
        notifyItemRangeChanged(0, itemCount)
    }

    override fun getItemViewType(position: Int): Int = if (isGridMode) VIEW_GRID else VIEW_LIST

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val layoutRes: Int = if (viewType == VIEW_GRID) R.layout.item_file_grid else R.layout.item_file
        val view: View = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return FileViewHolder(view)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val itemRoot: View = itemView.findViewById(R.id.itemRoot)
        private val iconContainer: FrameLayout = itemView.findViewById(R.id.iconContainer)
        private val ivFileIcon: ImageView = itemView.findViewById(R.id.ivFileIcon)
        private val tvFileName: TextView = itemView.findViewById(R.id.tvFileName)
        private val tvFileMeta: TextView = itemView.findViewById(R.id.tvFileMeta)
        private val tvExtBadge: TextView = itemView.findViewById(R.id.tvExtBadge)

        fun bind(item: FileItem) {
            val ctx = itemView.context
            val isSelected: Boolean = item.path in selectedPaths

            tvFileName.text = item.name
            val dateStr: String = FileUtils.formatDate(item.lastModified)
            tvFileMeta.text = if (item.isDirectory) {
                if (isGridMode) "${item.childCount} item" else "${item.childCount} item • $dateStr"
            } else {
                if (isGridMode) FileUtils.formatSize(item.size) else "${FileUtils.formatSize(item.size)} • $dateStr"
            }

            if (isSelected) {
                itemRoot.setBackgroundColor(ContextCompat.getColor(ctx, R.color.bg_elevated))
                iconContainer.setBackgroundResource(R.drawable.bg_icon_selected)
                ivFileIcon.setImageResource(R.drawable.ic_check)
            } else {
                if (isGridMode) {
                    itemRoot.setBackgroundResource(R.drawable.bg_icon_rounded)
                } else {
                    itemRoot.setBackgroundResource(android.R.color.transparent)
                }
                iconContainer.setBackgroundResource(R.drawable.bg_icon_rounded)
                ivFileIcon.setImageResource(FileUtils.getIconRes(item.file))
            }

            if (item.isDirectory) {
                tvExtBadge.visibility = View.GONE
            } else {
                val badgeText: String = item.extension.ifBlank { "FILE" }.take(6).uppercase(Locale.ROOT)
                tvExtBadge.visibility = View.VISIBLE
                tvExtBadge.text = badgeText
                tvExtBadge.setTextColor(
                    ContextCompat.getColor(ctx, FileUtils.getBadgeColorRes(item.file))
                )
            }

            iconContainer.setOnClickListener { onIconClick(item) }
            itemView.setOnClickListener { onItemClick(item) }
            itemView.setOnLongClickListener {
                onItemLongClick(item)
                true
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FileItem>() {
        override fun areItemsTheSame(oldItem: FileItem, newItem: FileItem): Boolean = oldItem.path == newItem.path
        override fun areContentsTheSame(oldItem: FileItem, newItem: FileItem): Boolean = oldItem == newItem
    }

    companion object {
        private const val VIEW_LIST = 0
        private const val VIEW_GRID = 1
    }
}
