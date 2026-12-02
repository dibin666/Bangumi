package soko.ekibun.bangumi.ui.main

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.GravityCompat
import androidx.core.view.MenuItemCompat
import androidx.drawerlayout.widget.DrawerLayout
import kotlinx.android.synthetic.main.activity_main.*
import soko.ekibun.bangumi.App
import soko.ekibun.bangumi.BuildConfig
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.search.SearchActivity
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.NotifyActionProvider
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil

/**
 * 主页
 * @property mainPresenter MainPresenter
 * @property notifyMenu NotifyActionProvider?
 */
class MainActivity : BaseActivity(R.layout.activity_main) {
    val mainPresenter by lazy { MainPresenter(this) }
    private val exitHandler = Handler(Looper.getMainLooper())
    private var pendingExit = false
    private val resetExitRunnable = Runnable {
        pendingExit = false
        updateBackCallback()
    }
    private val tinyGrailStateListener: () -> Unit = {
        mainPresenter.drawerView.updateTinyGrailVisibility()
        invalidateOptionsMenu()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.AUTO_UPDATES && App.app.sp.getBoolean("check_update", true))
            AppUtil.checkUpdate(this)

        mainPresenter.updateConfiguration()
        TinyGrailManager.addListener(tinyGrailStateListener)
        drawer_layout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                nav_view.translationX = 0f
                cancelPendingExit()
            }

            override fun onDrawerClosed(drawerView: View) {
                nav_view.translationX = 0f
                updateBackCallback()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        mainPresenter.drawerView.updateTinyGrailVisibility()
        invalidateOptionsMenu()
    }

    fun cancelPendingExit() {
        exitHandler.removeCallbacks(resetExitRunnable)
        pendingExit = false
        updateBackCallback()
    }

    override fun onPause() {
        cancelPendingExit()
        super.onPause()
    }

    override fun onDestroy() {
        TinyGrailManager.removeListener(tinyGrailStateListener)
        exitHandler.removeCallbacks(resetExitRunnable)
        super.onDestroy()
    }

    var notifyMenu: NotifyActionProvider? = null
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.action_main, menu)
        menu.findItem(R.id.action_tinygrail)?.isVisible = TinyGrailManager.isEnabled()

        val menuItem = menu.findItem(R.id.action_notify)
        notifyMenu = MenuItemCompat.getActionProvider(menuItem) as? NotifyActionProvider
        notifyMenu?.badge = mainPresenter.notify?.let { it.first + it.second } ?: 0
        notifyMenu?.onClick = {
            val inbox = mainPresenter.notify?.first ?: 0
            val notify = mainPresenter.notify?.second ?: 0
            val anchor: View = menuItem.actionView ?: toolbar
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.list_notify, popup.menu)
            popup.menu.findItem(R.id.notify_type_inbox)?.title =
                "${getString(R.string.notify_inbox)}${if (inbox != 0) " (+$inbox)" else ""}"
            popup.menu.findItem(R.id.notify_type_notify)?.title =
                "${getString(R.string.notify_notify)}${if (notify != 0) " (+$notify)" else ""}"
            popup.setOnMenuItemClickListener {
                when (it.itemId) {
                    R.id.notify_type_inbox -> {
                        mainPresenter.notify = Pair(0, mainPresenter.notify?.second ?: 0)
                        notifyMenu?.badge = mainPresenter.notify?.let { it.first + it.second } ?: 0
                        WebActivity.launchUrl(this, "${Bangumi.SERVER}/pm", "")
                    }
                    R.id.notify_type_notify -> {
                        mainPresenter.notify = Pair(mainPresenter.notify?.first ?: 0, 0)
                        notifyMenu?.badge = mainPresenter.notify?.let { it.first + it.second } ?: 0
                        WebActivity.launchUrl(this, "${Bangumi.SERVER}/notify" + if (notify == 0) "/all" else "", "")
                    }
                }
                true
            }
            popup.show()
        }
        mainPresenter.drawerView.current()?.onCreateOptionsMenu(menu)
        return true
    }

    override fun shouldInterceptBack(): Boolean {
        return !pendingExit || mainPresenter.canProcessBack()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun createBackInvokedCallback(): OnBackInvokedCallback {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return object : OnBackAnimationCallback {
                private var previewingDrawer = false

                override fun onBackStarted(backEvent: BackEvent) {
                    previewingDrawer = drawer_layout.isDrawerOpen(GravityCompat.START) &&
                        nav_view.parent == drawer_layout
                    if (previewingDrawer) {
                        nav_view.animate().cancel()
                    }
                }

                override fun onBackProgressed(backEvent: BackEvent) {
                    if (previewingDrawer && drawer_layout.isDrawerOpen(GravityCompat.START)) {
                        val progress = backEvent.progress.coerceIn(0f, 1f)
                        nav_view.translationX = -nav_view.width * 0.25f * progress
                    }
                }

                override fun onBackCancelled() {
                    if (previewingDrawer) {
                        nav_view.animate().translationX(0f).setDuration(150L).start()
                    }
                    previewingDrawer = false
                }

                override fun onBackInvoked() {
                    if (previewingDrawer) {
                        nav_view.translationX = 0f
                    }
                    previewingDrawer = false
                    handleBackInvoked()
                    updateBackCallback()
                }
            }
        }
        return super.createBackInvokedCallback()
    }

    override fun handleBackInvoked() {
        if (mainPresenter.processBack()) {
            cancelPendingExit()
            return
        }
        if (!pendingExit) {
            Toast.makeText(applicationContext, R.string.hint_back_to_close, Toast.LENGTH_SHORT).show()
            pendingExit = true
            exitHandler.removeCallbacks(resetExitRunnable)
            exitHandler.postDelayed(resetExitRunnable, 2000)
            updateBackCallback()
        } else {
            finish()
        }
    }

    init {
        var exitTime = 0L
        onBackListener = {
            when {
                mainPresenter.processBack() -> {
                    true
                }
                (System.currentTimeMillis() - exitTime) > 2000 -> {
                    Toast.makeText(applicationContext, R.string.hint_back_to_close, Toast.LENGTH_SHORT).show()
                    exitTime = System.currentTimeMillis()
                    true
                }
                else -> false
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_tinygrail -> TinyGrailActivity.startActivity(this)
            R.id.action_search -> SearchActivity.startActivity(this)
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        mainPresenter.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        mainPresenter.onRestoreInstanceState(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mainPresenter.onSaveInstanceState(outState)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        mainPresenter.updateConfiguration()
    }

    companion object {
        /**
         * 启动
         * @param context Context
         */
        fun startActivity(context: Context) {
            val intent = Intent(context, MainActivity::class.java)
            context.startActivity(intent)
        }
    }
}
