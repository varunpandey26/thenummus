package com.thenummus.app.data.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Where an update is, from tapping Update to Android's own confirm. */
sealed interface InstallStep {
    data object Idle : InstallStep
    data class Downloading(val done: Long, val total: Long) : InstallStep
    data object Checking : InstallStep
    /** Downloaded and checked; Android needs "Install unknown apps" allowed for The Nummus first. */
    data object NeedsPermission : InstallStep
    /** Handed to Android, which shows its Update box. */
    data object Installing : InstallStep
    data class Failed(val message: String) : InstallStep
}

/**
 * Downloads a release's APK, makes sure it's signed with the same key as this app, and hands it to
 * Android's installer (IDEA 4.15). Runs on its own scope, so leaving the screen doesn't stop it.
 */
@Singleton
class UpdateInstaller @Inject constructor(@ApplicationContext private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var ready: File? = null

    private val _step = MutableStateFlow<InstallStep>(InstallStep.Idle)
    val step: StateFlow<InstallStep> = _step.asStateFlow()

    init {
        // Android closes the app while it updates, so a finished download can be left behind.
        scope.launch { if (_step.value == InstallStep.Idle) clearFiles() }
    }

    fun start(release: Release) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                val file = download(release)
                _step.value = InstallStep.Checking
                if (!sameApp(file)) {
                    file.delete()
                    _step.value = InstallStep.Failed("This file isn't from The Nummus, so it wasn't installed.")
                    return@launch
                }
                ready = file
                installOrAsk()
            } catch (e: Exception) {
                clearFiles()
                _step.value = InstallStep.Failed("The download didn't finish. Check your connection and try again.")
            }
        }
    }

    /** Back from the "Install unknown apps" setting: carries on if it's now allowed. */
    fun resume() {
        if (_step.value == InstallStep.NeedsPermission && canInstall()) scope.launch { installOrAsk() }
    }

    fun dismiss() {
        if (_step.value is InstallStep.Failed || _step.value == InstallStep.NeedsPermission) _step.value = InstallStep.Idle
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The phone's "Install unknown apps" page for this app. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** From [UpdateStatusReceiver]: what Android's installer said. */
    internal fun onStatus(status: Int, message: String?) {
        _step.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> InstallStep.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallStep.Idle
            else -> InstallStep.Failed("Android couldn't install the update${message?.let { " ($it)" }.orEmpty()}. Try again.")
        }
        clearFiles()
    }

    private fun installOrAsk() {
        val file = ready ?: return
        if (!canInstall()) {
            _step.value = InstallStep.NeedsPermission
            return
        }
        _step.value = InstallStep.Installing
        try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("the-nummus.apk", 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val callback = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, UpdateStatusReceiver::class.java).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            clearFiles()
            _step.value = InstallStep.Failed("Android couldn't start the update. Try again.")
        }
    }

    private fun download(release: Release): File {
        clearFiles()
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, "the-nummus-${release.version}.apk")
        val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "TheNummus-Android")
            if (conn.responseCode !in 200..299) throw IOException("Download answered ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            var done = 0L
            _step.value = InstallStep.Downloading(0, total)
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        _step.value = InstallStep.Downloading(done, total)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return file
    }

    /** Same package, signed with the same key as the installed app. */
    private fun sameApp(apk: File): Boolean {
        val pm = context.packageManager
        val theirs = pm.getPackageArchiveInfo(apk.path, signingFlags()) ?: return false
        if (theirs.packageName != context.packageName) return false
        val ours = pm.getPackageInfo(context.packageName, signingFlags())
        val a = signers(ours)
        val b = signers(theirs)
        return a.isNotEmpty() && a == b
    }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.signingInfo != null) {
            info.signingInfo!!.apkContentsSigners
        } else {
            info.signatures
        }
        return certs.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun clearFiles() {
        ready = null
        File(context.cacheDir, DIR).listFiles()?.forEach { it.delete() }
    }

    private companion object {
        const val DIR = "updates"
    }
}

/** Android's installer reports back here: shows its Update box, or says how it went. */
@AndroidEntryPoint
class UpdateStatusReceiver : BroadcastReceiver() {
    @Inject lateinit var installer: UpdateInstaller

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        installer.onStatus(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
