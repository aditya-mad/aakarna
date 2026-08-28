package com.aakarna.app.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(
    tableName = "recordings",
    indices = [Index("createdAt")]
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val format: String = "M4A",               // "M4A", "OPUS", "WAV"
    val mode: String,                          // "RETROSPECTIVE", "CONTINUOUS"
    val sampleRate: Int = 16000,
    val tags: String = "",                     // Comma-separated tags
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val durationFormatted: String
        get() {
            val totalSecs = durationMs / 1000
            val mins = totalSecs / 60
            val secs = totalSecs % 60
            return String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
        }

    val sizeFormatted: String
        get() {
            val kb = sizeBytes / 1024.0
            return if (kb < 1024) {
                String.format(Locale.getDefault(), "%.1f KB", kb)
            } else {
                val mb = kb / 1024.0
                String.format(Locale.getDefault(), "%.2f MB", mb)
            }
        }

    val dateFormatted: String
        get() {
            val sdf = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
            return sdf.format(Date(createdAt))
        }

    val tagList: List<String>
        get() = if (tags.isBlank()) emptyList() else tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}
