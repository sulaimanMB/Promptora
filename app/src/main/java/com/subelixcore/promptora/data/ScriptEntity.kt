package com.subelixcore.promptora.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    val title: String = "",
    val content: String = "",
    val tagCount: Int = 0,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    

) {
    val wordCount: Int
        get() = content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
}

@Fts4(contentEntity = ScriptEntity::class)
@Entity(tableName = "scripts_fts")
data class ScriptFts(
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "content")
    val content: String
)
