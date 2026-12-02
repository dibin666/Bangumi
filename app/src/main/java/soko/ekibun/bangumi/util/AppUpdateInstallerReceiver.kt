package soko.ekibun.bangumi.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * 接收 Android PackageInstaller 会话安装结果广播（显式注册以适配 Android 12/14+ 限制）。
 */
class AppUpdateInstallerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != AppUpdateManager.ACTION_INSTALL_RESULT) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        val apkPath = intent.getStringExtra(AppUpdateManager.EXTRA_APK_PATH).orEmpty()
        val sessionId = intent.getIntExtra(AppUpdateManager.EXTRA_SESSION_ID, -1)
        AppUpdateManager.onInstallStatusReceived(
            context = context.applicationContext,
            status = status,
            message = message,
            confirmIntent = confirmIntent,
            apkPath = apkPath,
            sessionId = sessionId
        )
    }
}
