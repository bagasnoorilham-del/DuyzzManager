package com.duyzz.manager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.duyzz.manager.R
import com.duyzz.manager.databinding.ItemBreadcrumbBinding
import java.io.File

data class BreadcrumbSegment(
    val label: String,
    val directory: File
)

class BreadcrumbAdapter(
    private val onSegmentClick: (File) -> Unit,
    private val onSegmentLongClick: (File) -> Unit
) : RecyclerView.Adapter<BreadcrumbAdapter.BreadcrumbViewHolder>() {

    private var segments: List<BreadcrumbSegment> = emptyList()

    fun submitDirectory(directory: File, storageRoot: File) {
        val list = mutableListOf<BreadcrumbSegment>()
        val rootPath = storageRoot.absolutePath
        val dirPath = directory.absolutePath

        if (dirPath.startsWith(rootPath)) {
            list.add(BreadcrumbSegment("Internal", storageRoot))
            val relative = dirPath.removePrefix(rootPath).trimStart(File.separatorChar)
            if (relative.isNotEmpty()) {
                var current = storageRoot
                for (part in relative.split(File.separatorChar)) {
                    if (part.isNotEmpty()) {
                        current = File(current, part)
                        list.add(BreadcrumbSegment(part, current))
                    }
                }
            }
        } else {
            val chain = mutableListOf<File>()
            var cur: File? = directory
            while (cur != null) {
                chain.add(cur)
                cur = cur.parentFile
            }
            chain.reverse()
            for (f in chain) {
                val label = f.name.ifEmpty { "/" }
                list.add(BreadcrumbSegment(label, f))
            }
        }

        segments = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BreadcrumbViewHolder {
        val binding = ItemBreadcrumbBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BreadcrumbViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BreadcrumbViewHolder, position: Int) {
        holder.bind(segments[position], position == segments.lastIndex)
    }

    override fun getItemCount(): Int = segments.size

    inner class BreadcrumbViewHolder(private val binding: ItemBreadcrumbBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(segment: BreadcrumbSegment, isLast: Boolean) {
            val ctx = binding.root.context
            binding.tvSegment.text = segment.label
            binding.tvSegment.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (isLast) R.color.accent_primary else R.color.text_secondary
                )
            )
            binding.ivSeparator.visibility = if (isLast) View.GONE else View.VISIBLE
            binding.root.setOnClickListener { onSegmentClick(segment.directory) }
            binding.root.setOnLongClickListener {
                onSegmentLongClick(segment.directory)
                true
            }
        }
    }
}
