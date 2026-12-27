package com.chimezie.tidy.data

import android.os.Process
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher

/** For long work nobody is waiting on. Android gives these threads only what the screen doesn't need, so scrolling and taps stay smooth. */
val Calm: CoroutineDispatcher = Executors.newFixedThreadPool(2) { work ->
    Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); work.run() }, "calm").apply { isDaemon = true }
}.asCoroutineDispatcher()
