package com.chimezie.tidy.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.chimezie.tidy.MainActivity
import com.chimezie.tidy.R
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.When
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sorts in the background with no lasting notification. Android wakes it when files change, or once a night. */
class AutoSort(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val e = Engine.get(applicationContext)
        try {
            val music = e.sources.filter { it.id in e.store.auto && it.id in e.store.picked }.flatMap { e.waiting(it) }
            e.learn(music, { isStopped })
            val moved = e.auto { isStopped }
            e.housekeeping()
            if (moved > 0) e.store.movedSince += moved
            summary(applicationContext, e)
        } catch (_: Exception) {
            // A folder went away or access was turned off mid-way. The next run starts fresh.
        } finally {
            if (e.store.whenAuto == When.ARRIVE && e.store.auto.isNotEmpty()) watch(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        Result.success()
    }

    companion object {
        private const val ARRIVE = "arrive"
        private const val NIGHT = "night"

        /** Makes the schedule match the settings. Safe to call at any time. */
        fun schedule(c: Context, store: Store) {
            val w = WorkManager.getInstance(c)
            val on = store.auto.isNotEmpty() && store.whenAuto != When.OFF
            if (on && store.whenAuto == When.ARRIVE) watch(c, ExistingWorkPolicy.KEEP) else w.cancelUniqueWork(ARRIVE)
            // The nightly run also catches anything the phone was too sleepy to report, and empties old Trash.
            val now = LocalDateTime.now()
            val two = now.toLocalDate().atTime(2, 0).let { if (it.isAfter(now)) it else it.plusDays(1) }
            w.enqueueUniquePeriodicWork(NIGHT, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<AutoSort>(1, TimeUnit.DAYS).setInitialDelay(Duration.between(now, two)).setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
        }

        private fun watch(c: Context, policy: ExistingWorkPolicy) {
            val when_ = Constraints.Builder()
                .addContentUriTrigger(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true)
                .setTriggerContentUpdateDelay(65, TimeUnit.SECONDS).setTriggerContentMaxDelay(5, TimeUnit.MINUTES).build()
            WorkManager.getInstance(c).enqueueUniqueWork(ARRIVE, policy, OneTimeWorkRequestBuilder<AutoSort>().setConstraints(when_).build())
        }

        fun canNotify(c: Context) = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        private fun summary(c: Context, e: Engine) {
            val n = e.store.movedSince; val now = System.currentTimeMillis()
            if (n == 0) return
            if (Switch.SUMMARY !in e.store.switches || !canNotify(c)) { e.store.movedSince = 0; return }
            if (now - e.store.lastSummary < TimeUnit.HOURS.toMillis(20)) return
            val m = c.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel("summary", "Daily summary", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            m.notify(1, Notification.Builder(c, "summary").setSmallIcon(R.drawable.ic_status).setContentTitle("$n ${if (n == 1) "file" else "files"} sorted").setContentText("Tap to see them, or undo.").setContentIntent(open).setAutoCancel(true).build())
            e.store.lastSummary = now; e.store.movedSince = 0
        }
    }
}
