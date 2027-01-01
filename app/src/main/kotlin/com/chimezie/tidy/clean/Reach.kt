package com.chimezie.tidy.clean

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** How far setting up Shizuku has got. */
enum class Link { MISSING, STOPPED, ASKING, READY }

/** A way to do what Android keeps from ordinary apps. */
interface Reach {
    val link: StateFlow<Link>
    /** Looks again. Nothing says when Shizuku has been installed. */
    fun check()
    /** Has Shizuku ask the person. */
    fun ask()
    suspend fun clearCaches(): Boolean
    suspend fun allowSizes(): Boolean
    /** Turns on Tidy's [service] that taps. */
    suspend fun allowTaps(service: String): Boolean
}

class ShizukuReach private constructor(private val context: Context) : Reach {
    private val state = MutableStateFlow(Link.MISSING)
    override val link = state.asStateFlow()
    @Volatile private var helper: IHelper? = null

    init {
        Shizuku.addBinderReceivedListenerSticky { check() }
        Shizuku.addBinderDeadListener { helper = null; check() }
        Shizuku.addRequestPermissionResultListener { _, _ -> check() }
        check()
    }

    override fun check() {
        state.value = when {
            // Running is what counts, since a build of Shizuku under another name works as well.
            !runCatching { Shizuku.pingBinder() }.getOrDefault(false) -> if (installed()) Link.STOPPED else Link.MISSING
            runCatching { Shizuku.checkSelfPermission() }.getOrNull() == PackageManager.PERMISSION_GRANTED -> Link.READY
            else -> Link.ASKING
        }
    }

    private fun installed() = runCatching { context.packageManager.getPackageInfo(APP, 0) }.isSuccess

    override fun ask() { runCatching { Shizuku.requestPermission(1) } }

    override suspend fun clearCaches() = use { it.clearCaches() }
    override suspend fun allowSizes() = use { it.allowSizes(context.packageName, android.os.Process.myUid() / PER_USER) }

    override suspend fun allowTaps(service: String) = use { it.allowTaps(service, android.os.Process.myUid() / PER_USER) }

    /** False when Shizuku stops part way, which shows as an error on the call. */
    private suspend fun use(f: (IHelper) -> Boolean): Boolean = withContext(Dispatchers.IO) {
        val h = helper?.takeIf { it.asBinder().pingBinder() } ?: connect() ?: return@withContext false
        runCatching { f(h) }.getOrDefault(false)
    }

    private suspend fun connect(): IHelper? = withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine { wait ->
            val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, Helper::class.java.name)).daemon(false).processNameSuffix("helper").version(VERSION)
            val to = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                    helper = binder?.takeIf { it.pingBinder() }?.let(IHelper.Stub::asInterface)
                    if (wait.isActive) wait.resume(helper)
                }
                override fun onServiceDisconnected(name: ComponentName) { helper = null }
            }
            runCatching { Shizuku.bindUserService(args, to) }.onFailure { if (wait.isActive) wait.resume(null) }
        }
    }

    companion object {
        const val APP = "moe.shizuku.privileged.api"
        private const val PER_USER = 100_000
        /** Raise this when [Helper] changes, so an old one still running is replaced. */
        private const val VERSION = 2
        @Volatile private var only: ShizukuReach? = null
        fun get(context: Context) = only ?: synchronized(this) { only ?: ShizukuReach(context.applicationContext).also { only = it } }
    }
}
