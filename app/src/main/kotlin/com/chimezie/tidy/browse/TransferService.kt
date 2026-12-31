package com.chimezie.tidy.browse

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.chimezie.tidy.MainActivity
import com.chimezie.tidy.R
import com.chimezie.tidy.core.browse.End
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.data.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps the app alive while files move, and shows how far it has got. */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var awake: PowerManager.WakeLock? = null
    private val queue by lazy { Queue.get(this) }
    private val bin by lazy { Queue.bin(this) }
    private val going get() = queue.moving.value ?: bin.moving.value

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PAUSE -> queue.pause()
            RESUME -> queue.resume()
            CANCEL -> if (queue.moving.value != null) queue.cancel() else bin.cancel()
        }
        Notices.channels(this)
        Notices.working = true
        startForeground(Notices.MOVING, Notices.moving(this, going), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (awake == null) awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tidy:transfer").apply { setReferenceCounted(false) }
        watching?.cancel()
        watching = scope.launch {
            val manager = getSystemService(NotificationManager::class.java)
            val pace = Pace()
            while (true) {
                val m = going ?: break
                // A paused copy doesn't need the processor.
                if (m.paused) awake?.let { if (it.isHeld) it.release() } else awake?.acquire(60_000)
                if (pace.due(m)) manager.notify(Notices.MOVING, Notices.moving(this@TransferService, m))
                // A second's rest, cut short when the work ends so nothing lingers.
                withTimeoutOrNull(1_000) { merge(queue.moving, bin.moving).first { going == null } }
            }
            end()
        }
        return START_NOT_STICKY
    }

    private fun end() {
        awake?.let { if (it.isHeld) it.release() }
        // The progress turns into the result where it stands. Two entries, even for a moment, make Android wrap them in a
        // group that then stays behind. The result goes in before the service lets go, since letting go shows the service's own last entry again.
        val last = Notices.last
        val shown = last != null && runCatching { startForeground(Notices.MOVING, last, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.isSuccess
        stopForeground(if (shown) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        Notices.working = false
        stopSelf()
    }

    /** Android 15 allows this kind of work a few hours a day. The queue waits until Tidy is opened again. */
    override fun onTimeout(startId: Int, fgsType: Int) { queue.pause(); bin.pause(); watching?.cancel(); end() }

    override fun onDestroy() { scope.cancel(); Notices.working = false; awake?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    companion object {
        const val PAUSE = "com.chimezie.tidy.PAUSE"
        const val RESUME = "com.chimezie.tidy.RESUME"
        const val CANCEL = "com.chimezie.tidy.CANCEL"
    }
}

/**
 * Decides when the progress in the notification panel is worth drawing again. The panel stutters a little at every change,
 * so it is told only when the percentage or the wording moves, and otherwise every few seconds to keep the time left true.
 */
internal class Pace(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var last: Pair<String, Int>? = null
    private var at = 0L

    fun due(m: Moving): Boolean {
        val now = Labels.headline(m) to (m.part * 100).toInt(); val time = clock()
        if (now == last && (m.paused || time - at < STALE)) return false
        last = now; at = time
        return true
    }

    private companion object { const val STALE = 5_000L }
}

/** The app's two lines of work: copies and moves in one, deletes in the other, so a delete never waits for a long copy. */
object Queue {
    @Volatile private var one: Transfers? = null
    @Volatile private var two: Transfers? = null

    fun get(context: Context): Transfers = one ?: synchronized(this) { one ?: make(context).also { one = it } }
    fun bin(context: Context): Transfers = two ?: synchronized(this) { two ?: make(context).also { two = it } }

    private fun make(context: Context): Transfers {
        val c = context.applicationContext
        val e = Engine.get(c)
        return Transfers(
            e.transfer,
            // Android refuses this from the background. The copy still runs while the app is alive.
            started = { runCatching { c.startForegroundService(Intent(c, TransferService::class.java)) } },
            finished = { f -> e.announce(f.outcome.touched); if (!f.quick) Notices.finished(c, f) },
        )
    }
}

object Notices {
    /** Progress, and then its result, share one entry. */
    const val MOVING = 41
    private const val DONE = 42
    /** The result to leave in the panel once the work is over. */
    @Volatile var last: Notification? = null
    /** Whether the service holds the entry, and so will leave the result itself. */
    @Volatile var working = false
    @Volatile private var onScreen = false

    /** Tidy came to the front. Whatever was waiting to be read there has now been seen. */
    fun opened(c: Context) {
        onScreen = true; last = null
        if (!working) c.getSystemService(NotificationManager::class.java).cancel(MOVING)
    }
    fun closed() { onScreen = false }

    /** Posting is refused quietly if the person has turned notifications off. */
    fun leave(c: Context, n: Notification) { runCatching { c.getSystemService(NotificationManager::class.java).notify(MOVING, n) } }

    private const val CHANNEL = "copying"
    /** The extra that asks the app to open a folder. */
    const val OPEN = "open"

    fun channels(c: Context) = c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Copying, moving and deleting", NotificationManager.IMPORTANCE_LOW))

    private fun open(c: Context, path: String?, code: Int): PendingIntent = PendingIntent.getActivity(
        c, code, Intent(c, MainActivity::class.java).putExtra(OPEN, path).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(c: Context, label: String, what: String) = Notification.Action.Builder(
        null, label, PendingIntent.getService(c, what.hashCode(), Intent(c, TransferService::class.java).setAction(what), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
    ).build()

    fun moving(c: Context, m: Moving?): Notification {
        val b = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_status).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(c, m?.intoPath, MOVING))
        // Newer Android waits a few seconds before showing a service's notification unless told not to.
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (m == null) return b.setContentTitle("Finishing").build()
        return b.setContentTitle(Labels.headline(m)).setContentText(Labels.progress(m)).setProgress(1000, (m.part * 1000).toInt(), m.total == 0L)
            .apply { if (!m.deleting) addAction(if (m.paused) action(c, "Resume", TransferService.RESUME) else action(c, "Pause", TransferService.PAUSE)) }
            .addAction(action(c, "Cancel", TransferService.CANCEL)).build()
    }

    /** What to say once it's over. Null when the person stopped it themselves. */
    fun summary(f: Finished): Pair<String, String>? {
        val o = f.outcome
        val verb = f.done ?: if (f.request.op == Op.COPY) "copied" else "moved"
        return when {
            o.end == End.FULL -> "Not enough space" to "${f.label} didn’t fit in ${f.into}"
            o.end == End.STOPPED -> null
            o.failed.isNotEmpty() -> "${Labels.count(o.failed.size, "item")} couldn’t be $verb" to o.failed.take(3).joinToString(", ")
            o.made.isEmpty() -> null
            else -> "${f.label.replaceFirstChar { it.uppercase() }} $verb" to "In ${f.into}"
        }
    }

    fun finished(c: Context, f: Finished) {
        // Tidy itself says how it went when it's open, so nothing is left behind in the panel.
        val (title, text) = summary(f).takeIf { !onScreen } ?: return run { last = null }
        channels(c)
        val n = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_status).setContentTitle(title).setContentText(text).setShowWhen(true).setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(open(c, f.request.into, DONE)).build()
        last = n
        if (!working) leave(c, n)
    }
}
