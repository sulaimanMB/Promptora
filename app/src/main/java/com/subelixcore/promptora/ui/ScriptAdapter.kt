package com.subelixcore.promptora.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.subelixcore.promptora.data.ScriptEntity
import com.subelixcore.promptora.databinding.ItemScriptCardBinding
import java.util.concurrent.TimeUnit

class ScriptAdapter(
    private val onCardClick: (ScriptEntity) -> Unit,
    private val onPlayClick: (ScriptEntity) -> Unit,
    private val onCardLongClick: (ScriptEntity) -> Unit
) : ListAdapter<ScriptEntity, ScriptAdapter.ViewHolder>(DIFF_CALLBACK) {

    var selectedIds: Set<Long> = emptySet()
    var isRecycleBinMode: Boolean = false
    var retentionDays: Int = 30

    inner class ViewHolder(private val binding: ItemScriptCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(script: ScriptEntity) {
            val isSelected = selectedIds.contains(script.id)

            if (isRecycleBinMode && script.deletedAt != null) {
                val ageDays = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - script.deletedAt)
                val daysLeft = (retentionDays - ageDays).coerceAtLeast(0)
                val daysText = if (daysLeft == 1L) "1 day left" else "$daysLeft days left"
                binding.tvWordCount.text = if (isSelected) "✓ $daysText" else daysText
                binding.btnQuickPlay.visibility = View.GONE
            } else {
                val words = script.wordCount
                val wordLabel = if (words == 1) "1 word" else "$words words"
                val prefix = when {
                    isSelected -> "✓ "
                    script.isPinned -> "📌 "
                    else -> ""
                }
                binding.tvWordCount.text = "$prefix$wordLabel"
                binding.btnQuickPlay.visibility = if (selectedIds.isNotEmpty()) View.GONE else View.VISIBLE
            }

            if (script.title.isNotBlank()) {
                binding.tvTitle.visibility = View.VISIBLE
                binding.tvTitle.text = script.title
            } else {
                binding.tvTitle.visibility = View.GONE
            }

            binding.tvPreview.text = script.content.ifBlank { "(Empty script)" }
            binding.tvTagCount.text = script.tagCount.toString()

            // Subtle cyan tint when selected
            binding.root.setBackgroundColor(
                if (isSelected) Color.parseColor("#3300E5FF") else Color.TRANSPARENT
            )

            binding.root.setOnClickListener { onCardClick(script) }
            binding.btnQuickPlay.setOnClickListener { onPlayClick(script) }
            binding.root.setOnLongClickListener {
                onCardLongClick(script)
                true
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemScriptCardBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ScriptEntity>() {
            override fun areItemsTheSame(oldItem: ScriptEntity, newItem: ScriptEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: ScriptEntity, newItem: ScriptEntity): Boolean =
                oldItem == newItem
        }
    }
}
