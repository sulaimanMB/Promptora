package com.subelixcore.promptora.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.subelixcore.promptora.data.ScriptEntity
import com.subelixcore.promptora.databinding.ItemScriptCardBinding

class ScriptAdapter(
    private val onCardClick: (ScriptEntity) -> Unit,
    private val onPlayClick: (ScriptEntity) -> Unit,
    private val onCardLongClick: (ScriptEntity) -> Unit
) : ListAdapter<ScriptEntity, ScriptAdapter.ViewHolder>(DIFF_CALLBACK) {

    inner class ViewHolder(private val binding: ItemScriptCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(script: ScriptEntity) {
            val words = script.wordCount
            val wordLabel = if (words == 1) "1 word" else "$words words"
            binding.tvWordCount.text = if (script.isPinned) "📌 $wordLabel" else wordLabel

            if (script.title.isNotBlank()) {
                binding.tvTitle.visibility = View.VISIBLE
                binding.tvTitle.text = script.title
            } else {
                binding.tvTitle.visibility = View.GONE
            }

            binding.tvPreview.text = script.content.ifBlank { "(Empty script)" }
            binding.tvTagCount.text = script.tagCount.toString()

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
