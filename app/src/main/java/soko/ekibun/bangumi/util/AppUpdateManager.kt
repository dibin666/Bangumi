package soko.ekibun.bangumi.util

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import soko.ekibun.bangumi.BuildConfig
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.github.bean.Release
import soko.ekibun.bangumi.ui.web.WebActivity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 应用内更新下载与多版本 Android 自动安装管理器：
 * - Android 12+ (API 31+)：使用 PackageInstaller Session + USER_ACTION_NOT_REQUIRED 优先触发系统自动更新，
 *   需要确认时自动拉起系统原生安装确认界面；
 * - Android 10–11 (API 29–30)：使用 PackageInstaller Session（替代已废弃的 ACTION_INSTALL_PACKAGE）；
 * - Android 7.0–9.0 (API 24–28)：使用 FileProvider + ACTION_VIEW（并在 API 26+ 引导授予安装未知应用权限）；
 * - Android 5.1–6.0 (API 22–23)：使用外部缓存目录 + file:// URI + ACTION_VIEW 保持旧系统完整兼容；
 * - 新版 PackageInstaller 若受 OEM ROM 限制异常失败，自动降级为传统安装方式。
 */
object AppUpdateManager {

    const val ACTION_INSTALL_RESULT = "soko.ekibun.bangumi.action.APP_UPDATE_INSTALL_RESULT"
    const val EXTRA_APK_PATH = "extra_apk_path"
    const val EXTRA_SESSION_ID = "extra_session_id"

    private const val FILE_PROVIDER_AUTHORITY = "soko.ekibun.bangumi.fileprovider"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val UPDATES_DIR_NAME = "updates"

    enum class InstallStrategy {
        PACKAGE_INSTALLER_AUTO,
        PACKAGE_INSTALLER_SESSION,
        LEGACY_FILE_PROVIDER,
        LEGACY_FILE_URI
    }

    private fun postMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            Handler(Looper.getMainLooper()).post(action)
        }
    }
    private val updateScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private var registeredAppRef: WeakReference<Application>? = null
    private var appContext: Context? = null
    private var currentActivityRef: WeakReference<Activity>? = null

    private var activeDownloadJob: Job? = null
    private var activeDownloadCall: Call? = null
    private var activeDownloadUrl: String? = null

    private var progressDialog: AlertDialog? = null
    private var progressBar: ProgressBar? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null

    private var lastStatusText: String = ""
    private var lastDetailText: String = ""
    private var lastProgressPercent: Int = -1

    private var pendingInstallApk: File? = null
    private var awaitingUnknownSourcesPermission = false
    private var pendingConfirmIntent: Intent? = null
    private val fallbackTriedSessions = Collections.synchronizedSet(HashSet<Int>())

    fun init(application: Application) {
        if (registeredAppRef?.get() === application) return
        registeredAppRef = WeakReference(application)
        appContext = application.applicationContext
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {
                currentActivityRef = WeakReference(activity)
                onHostActivityResumed(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (currentActivityRef?.get() === activity) {
                    currentActivityRef = null
                }
            }

            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (progressDialog?.ownerActivity === activity) {
                    dismissProgressDialog()
                }
            }
        })

        // 启动时后台清理历史更新残留缓存文件
        updateScope.launch(Dispatchers.IO) {
            cleanupStaleUpdateFiles(application.applicationContext)
        }
    }

    internal fun selectInstallStrategy(sdkInt: Int = Build.VERSION.SDK_INT): InstallStrategy {
        return when {
            sdkInt >= Build.VERSION_CODES.S -> InstallStrategy.PACKAGE_INSTALLER_AUTO
            sdkInt >= Build.VERSION_CODES.Q -> InstallStrategy.PACKAGE_INSTALLER_SESSION
            sdkInt >= Build.VERSION_CODES.N -> InstallStrategy.LEGACY_FILE_PROVIDER
            else -> InstallStrategy.LEGACY_FILE_URI
        }
    }

    internal fun resolveApkAssetUrl(release: Release): String? {
        return release.assets
            ?.firstOrNull {
                it.name?.endsWith(".apk", ignoreCase = true) == true &&
                    !it.browser_download_url.isNullOrBlank()
            }
            ?.browser_download_url
            ?: release.assets
                ?.firstOrNull {
                    it.browser_download_url?.contains(".apk", ignoreCase = true) == true
                }
                ?.browser_download_url
    }

    internal fun buildSafeApkFileName(tagName: String?): String {
        val safeTag = (tagName.orEmpty().trim().ifEmpty { "latest" })
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(48)
        return "bangumi_$safeTag.apk"
    }

    internal fun isZipHeaderValid(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 4L) return false
        return try {
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    internal fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return "未知大小"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.2f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    /**
     * 启动应用内下载并安装更新；若 Release 无直接 APK 附件则回退到网页打开。
     */
    fun startUpdate(activity: Activity, release: Release) {
        val ctx = activity.applicationContext
        if (appContext == null) appContext = ctx
        currentActivityRef = WeakReference(activity)

        val apkUrl = resolveApkAssetUrl(release)
        val fallbackUrl = AppUtil.resolveReleaseDownloadUrl(release)
        if (apkUrl.isNullOrBlank()) {
            if (!fallbackUrl.isNullOrBlank()) {
                WebActivity.launchUrl(activity, fallbackUrl, "")
            } else {
                Toast.makeText(activity, R.string.update_no_download_url, Toast.LENGTH_SHORT).show()
            }
            return
        }

        // 若同一版本正在下载，直接重新展示进度对话框
        if (activeDownloadJob?.isActive == true && activeDownloadUrl == apkUrl) {
            showProgressDialog(activity, release, fallbackUrl ?: apkUrl)
            updateDialogUi(lastStatusText, lastDetailText, lastProgressPercent)
            return
        }

        activeDownloadJob?.cancel()
        activeDownloadUrl = apkUrl
        lastProgressPercent = -1
        lastStatusText = activity.getString(R.string.update_connecting)
        lastDetailText = release.tag_name.orEmpty()

        showProgressDialog(activity, release, fallbackUrl ?: apkUrl)

        activeDownloadJob = updateScope.launch {
            try {
                val targetFile = resolveTargetApkFile(ctx, release.tag_name)
                if (isValidUpdateApk(ctx, targetFile)) {
                    updateDialogUi(
                        ctx.getString(R.string.update_ready_install),
                        "${targetFile.name} (${formatFileSize(targetFile.length())})",
                        100
                    )
                    proceedToInstall(ctx, targetFile)
                    return@launch
                }

                val downloadedFile = downloadApk(ctx, apkUrl, targetFile) { downloaded, total ->
                    val percent = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else -1
                    val status = if (percent >= 0) {
                        ctx.getString(R.string.update_downloading_percent, percent)
                    } else {
                        ctx.getString(R.string.update_downloading)
                    }
                    val detail = if (total > 0L) {
                        "${formatFileSize(downloaded)} / ${formatFileSize(total)}"
                    } else {
                        formatFileSize(downloaded)
                    }
                    postMain {
                        updateDialogUi(status, detail, percent)
                    }
                }

                updateDialogUi(ctx.getString(R.string.update_verifying), downloadedFile.name, -1)
                val valid = withContext(Dispatchers.IO) { isValidUpdateApk(ctx, downloadedFile) }
                if (!valid) {
                    downloadedFile.delete()
                    throw IOException(ctx.getString(R.string.update_verify_failed))
                }

                proceedToInstall(ctx, downloadedFile)
            } catch (_: CancellationException) {
                // 用户取消下载或转到浏览器下载
            } catch (t: Throwable) {
                t.printStackTrace()
                dismissProgressDialog()
                showDownloadErrorDialog(release, fallbackUrl ?: apkUrl, t.message)
            } finally {
                if (activeDownloadUrl == apkUrl) {
                    activeDownloadJob = null
                }
            }
        }
    }

    private fun resolveUpdateDir(context: Context): File {
        val baseDir = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            val ext = try {
                if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
                    context.externalCacheDir
                } else null
            } catch (_: Exception) {
                null
            }
            ext ?: context.cacheDir
        } else {
            context.cacheDir
        }
        return File(baseDir, UPDATES_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun resolveTargetApkFile(context: Context, tagName: String?): File {
        return File(resolveUpdateDir(context), buildSafeApkFileName(tagName))
    }

    private fun cleanupStaleUpdateFiles(context: Context) {
        if (activeDownloadJob?.isActive == true || pendingInstallApk != null) return
        val dirs = listOfNotNull(
            File(context.cacheDir, UPDATES_DIR_NAME),
            try {
                context.externalCacheDir?.let { File(it, UPDATES_DIR_NAME) }
            } catch (_: Exception) {
                null
            }
        )
        dirs.forEach { dir ->
            if (!dir.exists() || !dir.isDirectory) return@forEach
            dir.listFiles()?.forEach { f ->
                try {
                    if (f.name.endsWith(".part")) {
                        f.delete()
                    } else if (f.name.endsWith(".apk")) {
                        // 清理版本号不高于当前已安装版本的安装包
                        val pkgInfo = getArchivePackageInfo(context, f)
                        val archiveCode = if (pkgInfo != null) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                pkgInfo.longVersionCode
                            } else {
                                @Suppress("DEPRECATION")
                                pkgInfo.versionCode.toLong()
                            }
                        } else -1L
                        if (archiveCode in 1L..BuildConfig.VERSION_CODE.toLong() ||
                            System.currentTimeMillis() - f.lastModified() > 24L * 3600L * 1000L
                        ) {
                            f.delete()
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun downloadApk(
        context: Context,
        url: String,
        targetFile: File,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        if (tempFile.exists()) tempFile.delete()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUtil.ua)
            .header("Accept", "application/octet-stream, application/vnd.android.package-archive, */*")
            .build()

        val call = downloadClient.newCall(request)
        activeDownloadCall = call
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException(context.getString(R.string.update_empty_response))
                val contentLength = body.contentLength()
                var downloaded = 0L
                var lastReportTime = 0L
                var lastReportPercent = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (!isActive) {
                                call.cancel()
                                throw CancellationException()
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                val percent = if (contentLength > 0L) {
                                    ((downloaded * 100L) / contentLength).toInt().coerceIn(0, 100)
                                } else -1
                                if (now - lastReportTime >= 100L || percent != lastReportPercent) {
                                    lastReportTime = now
                                    lastReportPercent = percent
                                    onProgress(downloaded, contentLength)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L || (contentLength > 0L && downloaded < contentLength)) {
                    throw IOException(context.getString(R.string.update_incomplete_download))
                }
                onProgress(downloaded, if (contentLength > 0L) contentLength else downloaded)
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                targetFile.setReadable(true, false)
            }
            targetFile
        } catch (t: Throwable) {
            try {
                call.cancel()
            } catch (_: Exception) {
            }
            tempFile.delete()
            throw t
        } finally {
            if (activeDownloadCall === call) {
                activeDownloadCall = null
            }
        }
    }

    private fun getArchivePackageInfo(context: Context, apkFile: File): android.content.pm.PackageInfo? {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isValidUpdateApk(context: Context, apkFile: File): Boolean {
        if (!isZipHeaderValid(apkFile)) return false
        val pkgInfo = getArchivePackageInfo(context, apkFile) ?: return false
        return pkgInfo.packageName == context.packageName || pkgInfo.packageName == BuildConfig.APPLICATION_ID
    }

    private fun proceedToInstall(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            pendingInstallApk = apkFile
            dismissProgressDialog()
            showUnknownSourcesPermissionDialog(context, apkFile)
            return
        }
        installApk(context, apkFile)
    }

    private fun showUnknownSourcesPermissionDialog(context: Context, apkFile: File) {
        val activity = getActiveHostActivity()
        if (activity == null) {
            Toast.makeText(context, R.string.update_permission_toast, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_permission_title)
            .setMessage(R.string.update_permission_message)
            .setPositiveButton(R.string.update_go_settings) { _, _ ->
                pendingInstallApk = apkFile
                awaitingUnknownSourcesPermission = true
                openUnknownSourcesSettings(activity)
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                pendingInstallApk = null
                awaitingUnknownSourcesPermission = false
            }
            .setOnCancelListener {
                pendingInstallApk = null
                awaitingUnknownSourcesPermission = false
            }
            .show()
    }

    private fun openUnknownSourcesSettings(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}")
            )
            try {
                activity.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        try {
            activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        } catch (_: Exception) {
            awaitingUnknownSourcesPermission = false
            Toast.makeText(activity, R.string.update_permission_toast, Toast.LENGTH_LONG).show()
        }
    }

    private fun onHostActivityResumed(activity: Activity) {
        val confirm = pendingConfirmIntent
        if (confirm != null) {
            pendingConfirmIntent = null
            try {
                activity.startActivity(confirm)
                return
            } catch (_: Exception) {
                // 继续检查后续状态
            }
        }

        if (awaitingUnknownSourcesPermission) {
            awaitingUnknownSourcesPermission = false
            val apk = pendingInstallApk
            if (apk != null && apk.exists()) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    activity.packageManager.canRequestPackageInstalls()
                ) {
                    pendingInstallApk = null
                    installApk(activity.applicationContext, apk)
                } else {
                    pendingInstallApk = null
                    Toast.makeText(activity, R.string.update_permission_denied, Toast.LENGTH_LONG).show()
                }
            } else {
                pendingInstallApk = null
            }
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        when (selectInstallStrategy(Build.VERSION.SDK_INT)) {
            InstallStrategy.PACKAGE_INSTALLER_AUTO,
            InstallStrategy.PACKAGE_INSTALLER_SESSION -> {
                installWithPackageInstaller(context, apkFile)
            }
            InstallStrategy.LEGACY_FILE_PROVIDER,
            InstallStrategy.LEGACY_FILE_URI -> {
                dismissProgressDialog()
                installWithLegacyIntent(context, apkFile)
            }
        }
    }

    private fun installWithPackageInstaller(context: Context, apkFile: File) {
        val isAutoInstall = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        updateDialogUi(
            context.getString(
                if (isAutoInstall) R.string.update_auto_installing else R.string.update_preparing_install
            ),
            apkFile.name,
            -1
        )
        updateScope.launch {
            val committed = withContext(Dispatchers.IO) {
                commitPackageInstallerSession(context.applicationContext, apkFile)
            }
            if (!committed) {
                dismissProgressDialog()
                installWithLegacyIntent(context, apkFile)
            }
        }
    }

    @SuppressLint("RequestInstallPackagesPolicy")
    private fun commitPackageInstallerSession(context: Context, apkFile: File): Boolean {
        val packageInstaller = context.packageManager.packageInstaller
        var session: PackageInstaller.Session? = null
        var sessionId = -1
        return try {
            // 清理本应用之前未完成的历史会话，避免触及系统会话上限
            try {
                packageInstaller.mySessions.forEach { info ->
                    if (!info.isActive) {
                        try {
                            packageInstaller.abandonSession(info.sessionId)
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            }

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
                }
            }

            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) output.write(buffer, 0, read)
                    }
                    session.fsync(output)
                }
            }

            val callbackIntent = Intent(context, AppUpdateInstallerReceiver::class.java).apply {
                action = ACTION_INSTALL_RESULT
                putExtra(EXTRA_APK_PATH, apkFile.absolutePath)
                putExtra(EXTRA_SESSION_ID, sessionId)
            }
            val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, pendingFlags)
            session.commit(pendingIntent.intentSender)
            true
        } catch (t: Throwable) {
            t.printStackTrace()
            try {
                session?.abandon()
            } catch (_: Exception) {
            }
            if (sessionId >= 0) {
                try {
                    packageInstaller.abandonSession(sessionId)
                } catch (_: Exception) {
                }
            }
            false
        } finally {
            try {
                session?.close()
            } catch (_: Exception) {
            }
        }
    }

    internal fun onInstallStatusReceived(
        context: Context,
        status: Int,
        message: String,
        confirmIntent: Intent?,
        apkPath: String,
        sessionId: Int
    ) {
        postMain {
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    dismissProgressDialog()
                    if (confirmIntent != null) {
                        launchConfirmIntent(context, confirmIntent, apkPath)
                    } else if (apkPath.isNotEmpty()) {
                        installWithLegacyIntent(context, File(apkPath))
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    dismissProgressDialog()
                    if (apkPath.isNotEmpty()) {
                        try {
                            File(apkPath).delete()
                        } catch (_: Exception) {
                        }
                    }
                    Toast.makeText(context, R.string.update_install_success, Toast.LENGTH_SHORT).show()
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    dismissProgressDialog()
                    Toast.makeText(context, R.string.update_install_cancelled, Toast.LENGTH_SHORT).show()
                }
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    dismissProgressDialog()
                    Toast.makeText(context, R.string.update_install_conflict, Toast.LENGTH_LONG).show()
                }
                PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    dismissProgressDialog()
                    Toast.makeText(context, R.string.update_install_storage, Toast.LENGTH_LONG).show()
                }
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                    dismissProgressDialog()
                    Toast.makeText(context, R.string.update_install_incompatible, Toast.LENGTH_LONG).show()
                }
                else -> {
                    dismissProgressDialog()
                    val apkFile = if (apkPath.isNotEmpty()) File(apkPath) else null
                    val shouldFallback = apkFile != null && apkFile.exists() &&
                        (sessionId < 0 || fallbackTriedSessions.add(sessionId))
                    if (shouldFallback && apkFile != null) {
                        installWithLegacyIntent(context, apkFile)
                    } else {
                        val reason = message.ifBlank { context.getString(R.string.update_install_failed_generic) }
                        Toast.makeText(
                            context,
                            context.getString(R.string.update_install_failed, reason),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun launchConfirmIntent(context: Context, confirmIntent: Intent, apkPath: String) {
        val hostActivity = getActiveHostActivity()
        if (hostActivity != null) {
            try {
                hostActivity.startActivity(confirmIntent)
                return
            } catch (_: Exception) {
            }
        }
        try {
            val newTaskIntent = Intent(confirmIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(newTaskIntent)
        } catch (_: Exception) {
            pendingConfirmIntent = confirmIntent
            if (apkPath.isNotEmpty() && File(apkPath).exists()) {
                installWithLegacyIntent(context, File(apkPath))
            } else {
                Toast.makeText(context, R.string.update_return_to_install, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun installWithLegacyIntent(context: Context, apkFile: File) {
        if (!apkFile.exists()) {
            Toast.makeText(context, R.string.update_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, apkFile)
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                apkFile.setReadable(true, false)
                setDataAndType(Uri.fromFile(apkFile), APK_MIME_TYPE)
            }
        }
        val hostActivity = getActiveHostActivity()
        try {
            if (hostActivity != null) {
                hostActivity.startActivity(intent)
            } else {
                context.startActivity(intent)
            }
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.update_installer_not_found, Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            t.printStackTrace()
            Toast.makeText(
                context,
                context.getString(R.string.update_install_failed, t.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showProgressDialog(
        activity: Activity,
        release: Release,
        fallbackUrl: String
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        dismissProgressDialog()

        val contentView = LayoutInflater.from(activity).inflate(R.layout.dialog_app_update, null)
        statusView = contentView.findViewById(R.id.update_status)
        progressBar = contentView.findViewById(R.id.update_progress)
        detailView = contentView.findViewById(R.id.update_detail)

        statusView?.text = lastStatusText.ifBlank { activity.getString(R.string.update_connecting) }
        detailView?.text = lastDetailText.ifBlank { release.tag_name.orEmpty() }
        if (lastProgressPercent >= 0) {
            progressBar?.isIndeterminate = false
            progressBar?.progress = lastProgressPercent
        } else {
            progressBar?.isIndeterminate = true
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_downloading_title, release.tag_name.orEmpty()))
            .setView(contentView)
            .setCancelable(false)
            .setPositiveButton(R.string.update_background) { _, _ ->
                Toast.makeText(activity, R.string.update_background_toast, Toast.LENGTH_SHORT).show()
                clearProgressDialogRefs()
            }
            .setNeutralButton(R.string.update_browser_download) { _, _ ->
                cancelActiveDownload()
                WebActivity.launchUrl(activity, fallbackUrl, "")
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                cancelActiveDownload()
                Toast.makeText(activity, R.string.update_download_cancelled, Toast.LENGTH_SHORT).show()
            }
            .create()
        dialog.setOwnerActivity(activity)
        dialog.show()
        progressDialog = dialog
    }

    private fun showDownloadErrorDialog(release: Release, fallbackUrl: String, errorMsg: String?) {
        val activity = getActiveHostActivity()
        val ctx = activity ?: appContext ?: return
        val reason = errorMsg?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.update_network_error)
        if (activity == null) {
            Toast.makeText(ctx, ctx.getString(R.string.update_download_failed, reason), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_download_failed_title)
            .setMessage(activity.getString(R.string.update_download_failed, reason))
            .setPositiveButton(R.string.update_retry) { _, _ ->
                startUpdate(activity, release)
            }
            .setNeutralButton(R.string.update_browser_download) { _, _ ->
                WebActivity.launchUrl(activity, fallbackUrl, "")
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun cancelActiveDownload() {
        try {
            activeDownloadCall?.cancel()
        } catch (_: Exception) {
        }
        activeDownloadCall = null
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        activeDownloadUrl = null
        dismissProgressDialog()
    }

    private fun updateDialogUi(status: String, detail: String, percent: Int) {
        lastStatusText = status
        lastDetailText = detail
        lastProgressPercent = percent
        statusView?.text = status
        detailView?.text = detail
        progressBar?.let { bar ->
            if (percent >= 0) {
                if (bar.isIndeterminate) bar.isIndeterminate = false
                bar.progress = percent.coerceIn(0, 100)
            } else {
                bar.isIndeterminate = true
            }
        }
    }

    private fun dismissProgressDialog() {
        try {
            if (progressDialog?.isShowing == true) {
                progressDialog?.dismiss()
            }
        } catch (_: Exception) {
        }
        clearProgressDialogRefs()
    }

    private fun clearProgressDialogRefs() {
        progressDialog = null
        progressBar = null
        statusView = null
        detailView = null
    }

    private fun getActiveHostActivity(): Activity? {
        val act = currentActivityRef?.get() ?: return null
        return if (!act.isFinishing && !act.isDestroyed) act else null
    }
}
