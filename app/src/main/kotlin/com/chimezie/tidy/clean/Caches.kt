package com.chimezie.tidy.clean

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.compose.runtime.Immutable

/** An app and the room its cache takes. */
@Immutable data class AppCache(val id: String, val name: String, val bytes: Long)
/** The phone's own storage, in bytes. */
@Immutable data class Room(val total: Long, val free: Long) { val used: Long get() = (total - free).coerceAtLeast(0) }

interface Caches {
    /** Whether Android lets Tidy see the sizes. */
    fun allowed(): Boolean
    fun room(): Room
    /** Every app with a cache worth mentioning, and [always] those named, largest first. [seen] is told how far it has got, from 0 to 1, with what has been found. */
    fun read(always: Set<String> = emptySet(), stop: () -> Boolean = { false }, seen: (Float, Long) -> Unit = { _, _ -> }): List<AppCache>
}

class PhoneCaches(private val context: Context) : Caches {
    private val stats get() = context.getSystemService(StorageStatsManager::class.java)

    override fun allowed() = context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    override fun room(): Room {
        // The size on the box, as Settings shows it, with what Android itself takes counted as used.
        val total = runCatching { stats.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrElse { StatFs(Environment.getDataDirectory().path).totalBytes }
        return Room(total, StatFs(Environment.getDataDirectory().path).availableBytes)
    }

    override fun read(always: Set<String>, stop: () -> Boolean, seen: (Float, Long) -> Unit): List<AppCache> {
        val me = Process.myUserHandle(); val packages = context.packageManager
        val apps = packages.getInstalledApplications(0).filter { it.packageName != context.packageName }
        val out = ArrayList<AppCache>(); var sum = 0L
        for ((i, a) in apps.withIndex()) {
            if (stop()) break
            val bytes = runCatching { stats.queryStatsForPackage(a.storageUuid, a.packageName, me).cacheBytes }.getOrDefault(0)
            if (bytes >= LEAST || a.packageName in always) { out += AppCache(a.packageName, a.loadLabel(packages).toString(), bytes); sum += bytes }
            seen((i + 1f) / apps.size, sum)
        }
        return out.sortedByDescending { it.bytes }
    }

    private companion object { /** Smaller ones come straight back and would only make the list long. */ const val LEAST = 1_000_000L }
}
