package soko.ekibun.bangumi.ui.setting

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreference
import android.widget.Toast
import soko.ekibun.bangumi.App
import soko.ekibun.bangumi.BuildConfig
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.github.Github
import soko.ekibun.bangumi.model.ThemeModel
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.gadget.GadgetActivity
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailAuthDialog
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.PluginPreference

/**
 * 设置Activity
 */
class SettingsActivity : BaseFragmentActivity(), PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    var lastFragment: Fragment? = null

    override fun onPreferenceStartScreen(caller: PreferenceFragmentCompat, pref: PreferenceScreen): Boolean {
        val subIntent = Intent(this, SettingsActivity::class.java).apply {
            putExtra(EXTRA_PREF_SCREEN_KEY, pref.key)
            putExtra(EXTRA_PREF_SCREEN_TITLE, pref.title?.toString())
        }
        startActivity(subIntent)
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeModel.setTheme(applicationContext, ThemeModel.getTheme())
        super.onCreate(savedInstanceState)

        intent?.getStringExtra(EXTRA_PREF_SCREEN_TITLE)?.takeIf { it.isNotEmpty() }?.let { title = it }
    }

    override fun onViewCreated(view: View) {
        val screenKey = intent?.getStringExtra(EXTRA_PREF_SCREEN_KEY)
        if (supportFragmentManager.findFragmentById(R.id.layout_content) == null) {
            val fragment = SettingsFragment().apply {
                if (!screenKey.isNullOrEmpty()) {
                    arguments = Bundle().apply {
                        putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, screenKey)
                    }
                }
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.layout_content, fragment, screenKey ?: "root")
                .commit()
            lastFragment = fragment
        } else {
            lastFragment = supportFragmentManager.findFragmentById(R.id.layout_content)
        }
    }

    companion object {
        const val EXTRA_PREF_SCREEN_KEY = "pref_screen_key"
        const val EXTRA_PREF_SCREEN_TITLE = "pref_screen_title"
    }

    /**
     * 设置Fragment
     */
    class SettingsFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
            val view = super.onCreateView(inflater, container, savedInstanceState)
            val relativeLayout = RelativeLayout(layoutInflater.context)
            relativeLayout.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            return relativeLayout
        }

        override fun onBindPreferences() {
            super.onBindPreferences()
            if (this.preferenceScreen.key == "pref_plugin") {
                val cat = findPreference<PreferenceCategory>("pref_plugin_list") ?: return
                cat.removeAll()
                App.app.pluginInstance.forEach { plugin ->
                    cat.addPreference(PluginPreference(context, plugin))
                }
            }
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            when (key) {
                TinyGrailManager.PREF_ENABLED -> {
                    val enabled = sharedPreferences?.getBoolean(TinyGrailManager.PREF_ENABLED, false) ?: false
                    TinyGrailManager.setManualEnabled(enabled)
                }
                TinyGrailManager.PREF_AUTO_DETECT -> {
                    val autoDetect = sharedPreferences?.getBoolean(TinyGrailManager.PREF_AUTO_DETECT, true) ?: true
                    TinyGrailManager.setAutoDetectEnabled(autoDetect)
                }
            }
            updatePreference()
            if (key == "pref_dark_mode") {
                activity?.let { ctx ->
                    val intent = Intent(ctx, ctx.javaClass)
                    intent.putExtra("pref_screen_key", preferenceScreen.key)
                    intent.putExtra("pref_screen_title", preferenceScreen.title)
                    ctx.finish()
                    startActivity(intent)
                    ctx.overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
                }
            }
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.app_preferences, rootKey)
            updatePreference()
        }

        private fun updatePreference() {
            findPreference<ListPreference>("image_uploader")?.let { it.summary = it.entry }
            findPreference<ListPreference>("pref_dark_mode")?.let { it.summary = it.entry }
            findPreference<ListPreference>("image_quality")?.let { it.summary = it.entry }
            findPreference<Preference>("check_update")?.isVisible = BuildConfig.AUTO_UPDATES
            findPreference<Preference>("check_update_now")?.summary =
                "${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE} (${BuildConfig.FLAVOR})"
            val gadgetCount = TinyGrailManager.getLastSyncedGadgetCount()
            val gadgetSummary = if (gadgetCount >= 0) {
                "已启用 $gadgetCount 个超合金组件"
            } else {
                getString(R.string.gadgets_pref_summary)
            }
            findPreference<Preference>("open_gadgets_manager")?.summary = gadgetSummary
            findPreference<Preference>("open_gadgets_from_tg")?.summary = gadgetSummary
            findPreference<Preference>("pref_tinygrail")?.summary = TinyGrailManager.getStatusSummary()
            findPreference<SwitchPreference>(TinyGrailManager.PREF_ENABLED)?.let { sw ->
                sw.isChecked = TinyGrailManager.isEnabled()
                sw.summary = TinyGrailManager.getStatusSummary()
            }
            findPreference<SwitchPreference>(TinyGrailManager.PREF_AUTO_DETECT)?.isChecked =
                TinyGrailManager.isAutoDetectEnabled()
            findPreference<Preference>("open_my_tinygrail")?.isEnabled = TinyGrailManager.isEnabled()
        }

        override fun onResume() {
            super.onResume()

            updatePreference()
            preferenceManager.sharedPreferences.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onPause() {
            preferenceManager.sharedPreferences.unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onPreferenceTreeClick(preference: Preference?): Boolean {
            when (preference?.key) {
                "open_gadgets_manager", "open_gadgets_from_tg" -> activity?.let {
                    GadgetActivity.startActivity(it)
                    return true
                }
                "open_my_tinygrail" -> activity?.let {
                    TinyGrailActivity.startActivity(it)
                    return true
                }
                "tinygrail_auth_action" -> activity?.let { act ->
                    TinyGrailAuthDialog.show(act) {
                        Toast.makeText(act, R.string.tinygrail_auth_success, Toast.LENGTH_SHORT).show()
                        updatePreference()
                    }
                    return true
                }
                "check_update_now" -> (activity as? BaseActivity)?.let {
                    AppUtil.checkUpdate(it, false) {
                        AlertDialog.Builder(it).setTitle("当前已是最新版")
                            .setPositiveButton(R.string.ok) { _, _ -> }.show()
                    }
                }
                "feed_back" -> activity?.let {
                    WebActivity.launchUrl(it, "https://bgm.tv/user/ekibun/timeline/status/20692126", "")
                }
                "bangumi_topic" -> activity?.let {
                    WebActivity.launchUrl(it, "https://bgm.tv/group/topic/346386", "")
                }
                "github_page" -> activity?.let {
                    WebActivity.launchUrl(it, Github.REPO_URL, "")
                }
            }

            return super.onPreferenceTreeClick(preference)
        }
    }
}
