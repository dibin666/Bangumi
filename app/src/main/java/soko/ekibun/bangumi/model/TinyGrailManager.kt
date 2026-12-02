package soko.ekibun.bangumi.model

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import soko.ekibun.bangumi.App
import soko.ekibun.bangumi.api.bangumi.GadgetApi
import java.util.concurrent.CopyOnWriteArraySet

/**
 * 小组件与小圣杯功能状态管理器
 * 负责自动检测超合金组件中的小圣杯、持久化设置开关、以及同步 Token / 状态通知
 */
object TinyGrailManager {
    const val PREF_ENABLED = "tinygrail_enabled"
    const val PREF_AUTO_DETECT = "tinygrail_auto_detect"
    const val PREF_INSTALLED = "tinygrail_gadget_installed"
    const val PREF_INSTALLED_KNOWN = "tinygrail_gadget_installed_known"
    const val PREF_MANUAL_OVERRIDE = "tinygrail_manual_override"
    const val PREF_GADGET_COUNT = "bangumi_gadget_enabled_count"
    const val PREF_COLLAPSED_CHARACTER = "tinygrail_collapsed_character"
    const val PREF_COLLAPSED_TOPIC_CRT = "tinygrail_collapsed_topic_crt"
    private const val PREF_TOKEN_PREFIX = "tinygrail_access_token_"

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    private val sp: SharedPreferences?
        get() = if (App.isInitialized()) App.app.sp else null

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyStateChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listeners.forEach { it.invoke() }
        } else {
            mainHandler.post { listeners.forEach { it.invoke() } }
        }
    }

    fun isEnabled(): Boolean = sp?.getBoolean(PREF_ENABLED, false) ?: false

    fun isAutoDetectEnabled(): Boolean = sp?.getBoolean(PREF_AUTO_DETECT, true) ?: true

    fun isGadgetInstalled(): Boolean = sp?.getBoolean(PREF_INSTALLED, false) ?: false

    fun getLastSyncedGadgetCount(): Int = sp?.getInt(PREF_GADGET_COUNT, -1) ?: -1

    fun setManualEnabled(enabled: Boolean) {
        sp?.edit()
            ?.putBoolean(PREF_ENABLED, enabled)
            ?.putBoolean(PREF_MANUAL_OVERRIDE, true)
            ?.apply()
        notifyStateChanged()
    }

    fun setAutoDetectEnabled(autoDetect: Boolean) {
        val prefs = sp ?: return
        prefs.edit().putBoolean(PREF_AUTO_DETECT, autoDetect).apply()
        if (autoDetect && prefs.getBoolean(PREF_INSTALLED_KNOWN, false)) {
            val installed = isGadgetInstalled()
            prefs.edit()
                .putBoolean(PREF_ENABLED, installed)
                .putBoolean(PREF_MANUAL_OVERRIDE, false)
                .apply()
            notifyStateChanged()
        }
    }

    /**
     * 纯函数计算组件同步后的小圣杯启用状态（便于单元测试）
     */
    fun computeEnabledAfterGadgetSync(
        detectedInstalled: Boolean,
        previousDetectedInstalled: Boolean?,
        autoDetect: Boolean,
        currentEnabled: Boolean,
        manualOverride: Boolean
    ): Boolean {
        if (!autoDetect) return currentEnabled
        if (previousDetectedInstalled == null) {
            return if (manualOverride) currentEnabled else detectedInstalled
        }
        if (detectedInstalled != previousDetectedInstalled) {
            return detectedInstalled
        }
        return currentEnabled
    }

    fun onGadgetListSynced(result: GadgetApi.GadgetListResult) {
        if (result.needLogin || result.errorMessage.isNotEmpty()) return
        val detected = result.hasTinyGrailEnabled
        applyDetectedInstalled(detected, result.enabledCount)
    }

    fun onGadgetToggled(item: GadgetApi.GadgetItem, allGadgets: List<GadgetApi.GadgetItem>) {
        val enabledCount = allGadgets.count { it.enabled }
        val detected = allGadgets.any { it.enabled && it.isTinyGrailPlugin }
        applyDetectedInstalled(detected, enabledCount)
    }

    fun onHomePageDetected(hasTinyGrailScript: Boolean) {
        // 仅在首页明确发现小圣杯脚本时作为快速正向信号
        if (hasTinyGrailScript) {
            applyDetectedInstalled(true, null)
        }
    }

    private fun applyDetectedInstalled(detected: Boolean, enabledCount: Int?) {
        val prefs = sp ?: return
        val prevKnown = prefs.getBoolean(PREF_INSTALLED_KNOWN, false)
        val prevInstalled = if (prevKnown) prefs.getBoolean(PREF_INSTALLED, false) else null
        val prevEnabled = isEnabled()
        val autoDetect = isAutoDetectEnabled()
        val manualOverride = prefs.getBoolean(PREF_MANUAL_OVERRIDE, false)
        val newEnabled = computeEnabledAfterGadgetSync(
            detectedInstalled = detected,
            previousDetectedInstalled = prevInstalled,
            autoDetect = autoDetect,
            currentEnabled = prevEnabled,
            manualOverride = manualOverride
        )
        val editor = prefs.edit()
            .putBoolean(PREF_INSTALLED, detected)
            .putBoolean(PREF_INSTALLED_KNOWN, true)
            .putBoolean(PREF_ENABLED, newEnabled)
        if (prevInstalled != null && detected != prevInstalled && autoDetect) {
            editor.putBoolean(PREF_MANUAL_OVERRIDE, false)
        }
        if (enabledCount != null) {
            editor.putInt(PREF_GADGET_COUNT, enabledCount)
        }
        editor.apply()
        if (prevEnabled != newEnabled) {
            notifyStateChanged()
        }
    }

    /**
     * 后台静默同步当前账号的超合金组件列表，用于自动检测小圣杯是否已安装
     */
    suspend fun syncFromServer(): GadgetApi.GadgetListResult? = withContext(Dispatchers.IO) {
        try {
            val result = GadgetApi.fetchInstalledGadgets()
            onGadgetListSynced(result)
            result
        } catch (_: Exception) {
            null
        }
    }

    fun onUserLoggedOut() {
        val prefs = sp ?: return
        val prev = isEnabled()
        prefs.edit()
            .putBoolean(PREF_INSTALLED, false)
            .putBoolean(PREF_INSTALLED_KNOWN, false)
            .remove(PREF_GADGET_COUNT)
            .apply()
        if (isAutoDetectEnabled() && !prefs.getBoolean(PREF_MANUAL_OVERRIDE, false)) {
            prefs.edit().putBoolean(PREF_ENABLED, false).apply()
            if (prev) notifyStateChanged()
        }
    }

    // ---- TinyGrail Access Token (per Bangumi user) ----

    private fun tokenKey(): String {
        val username = if (App.isInitialized()) UserModel.current()?.username?.takeIf { it.isNotEmpty() } else null
        return "$PREF_TOKEN_PREFIX${username ?: "default"}"
    }

    fun getAccessToken(): String? {
        val prefs = sp ?: return null
        return prefs.getString(tokenKey(), null)?.takeIf { it.isNotBlank() }
            ?: prefs.getString("${PREF_TOKEN_PREFIX}default", null)?.takeIf { it.isNotBlank() }
    }

    fun saveAccessToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty() || clean.contains('\r') || clean.contains('\n')) return
        sp?.edit()
            ?.putString(tokenKey(), clean)
            ?.putString("${PREF_TOKEN_PREFIX}default", clean)
            ?.apply()
    }

    fun clearAccessToken() {
        sp?.edit()
            ?.remove(tokenKey())
            ?.remove("${PREF_TOKEN_PREFIX}default")
            ?.apply()
    }

    fun isCharacterCollapsed(): Boolean = sp?.getBoolean(PREF_COLLAPSED_CHARACTER, false) ?: false
    fun setCharacterCollapsed(collapsed: Boolean) {
        sp?.edit()?.putBoolean(PREF_COLLAPSED_CHARACTER, collapsed)?.apply()
    }

    fun isTopicCrtCollapsed(): Boolean = sp?.getBoolean(PREF_COLLAPSED_TOPIC_CRT, false) ?: false
    fun setTopicCrtCollapsed(collapsed: Boolean) {
        sp?.edit()?.putBoolean(PREF_COLLAPSED_TOPIC_CRT, collapsed)?.apply()
    }

    fun getStatusSummary(): String {
        val enabled = isEnabled()
        val installed = isGadgetInstalled()
        val known = sp?.getBoolean(PREF_INSTALLED_KNOWN, false) ?: false
        return when {
            enabled && installed -> "已开启（已检测到超合金小圣杯组件）"
            enabled && !known -> "已手动开启"
            enabled -> "已手动开启（未检测到小圣杯组件）"
            installed -> "已手动关闭（检测到小圣杯组件已安装）"
            known -> "未开启（未检测到小圣杯组件）"
            else -> "未开启（安装小圣杯组件后自动启用，或手动开启）"
        }
    }
}
