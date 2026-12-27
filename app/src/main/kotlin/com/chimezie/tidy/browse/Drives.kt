package com.chimezie.tidy.browse

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import java.io.File

/** The phone's storage and whatever cards and sticks are plugged in. */
class Drives(private val context: Context) {
    /** The top of each card and stick. Sizes are left out, since those are slow to ask for. */
    fun cards(): List<File> = context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty().filter { !it.isPrimary && ready(it) }.mapNotNull { it.directory }

    private fun ready(v: StorageVolume) = v.state == Environment.MEDIA_MOUNTED || v.state == Environment.MEDIA_MOUNTED_READ_ONLY

    fun all(): List<Volume> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        return manager.storageVolumes.mapNotNull { v ->
            val dir = v.directory ?: return@mapNotNull null
            if (!ready(v)) return@mapNotNull null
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
