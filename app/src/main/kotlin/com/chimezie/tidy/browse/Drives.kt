package com.chimezie.tidy.browse

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager

/** The phone's storage and whatever cards and sticks are plugged in. */
class Drives(private val context: Context) {
    fun all(): List<Volume> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        return manager.storageVolumes.mapNotNull { v ->
            val dir = v.directory ?: return@mapNotNull null
            if (v.state != Environment.MEDIA_MOUNTED && v.state != Environment.MEDIA_MOUNTED_READ_ONLY) return@mapNotNull null
            var total = dir.totalSpace; var free = dir.usableSpace
            // For its own storage Android can report the size on the box, which the folder alone doesn't.
            if (v.isPrimary) runCatching {
                val stats = context.getSystemService(StorageStatsManager::class.java)
                total = stats.getTotalBytes(StorageManager.UUID_DEFAULT); free = stats.getFreeBytes(StorageManager.UUID_DEFAULT)
            }
            Volume(if (v.isPrimary) "Phone" else v.getDescription(context), dir.path, total, free, !v.isPrimary)
        }.sortedBy { it.removable }
    }
}
