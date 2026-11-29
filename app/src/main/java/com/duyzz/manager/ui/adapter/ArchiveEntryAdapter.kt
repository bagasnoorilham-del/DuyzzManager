package com.duyzz.manager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ItemArchiveEntryBinding
import com.duyzz.manager.model.ArchiveEntryItem
import com.duyzz.manager.utils.FileUtils

class ArchiveEntryAdapter(
    private val onEntryClick: (ArchiveEntryItem) -> Unit,
    private val onExtractSingleClick: (ArchiveEntryItem) -> Unit
) : RecyclerView.Adapter<ArchiveEntryAdapter.EntryViewHolder>() {

    private var entries: List<ArchiveEntryItem> = emptyList()

    fun submitList(list: List<ArchiveEntryItem>) {
        entries = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryViewHolder {
        val binding = ItemArchiveEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: EntryViewHolder, position: Int) {
        holder.bind(entries[position])
    }

    override fun getItemCount(): Int = entries.size

    inner class EntryViewHolder(private val binding: ItemArchiveEntryBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: ArchiveEntryItem) {
            binding.tvEntryName.text = entry.displayName
            if (entry.isDirectory) {
                binding.ivEntryIcon.setImageResource(R.drawable.ic_folder)
                binding.tvEntrySize.text = "Folder"
                binding.btnExtractSingle.visibility = View.GONE
            } else {
                val iconRes = when {
                    FileUtils.isCodeFileName(entry.displayName) -> R.drawable.ic_code
                    entry.displayName.endsWith(".apk", true) -> R.drawable.ic_apk
                    entry.displayName.endsWith(".pdf", true) -> R.drawable.ic_pdf
                    else -> R.drawable.ic_file
                }
                binding.ivEntryIcon.setImageResource(iconRes)
                binding.tvEntrySize.text = FileUtils.formatSize(entry.size)
                binding.btnExtractSingle.visibility = View.VISIBLE
            }
            binding.root.setOnClickListener { onEntryClick(entry) }
            binding.btnExtractSingle.setOnClickListener { onExtractSingleClick(entry) }
        }
    }
}
