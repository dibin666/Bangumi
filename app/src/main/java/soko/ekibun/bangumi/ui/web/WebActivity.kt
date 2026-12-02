package soko.ekibun.bangumi.ui.web

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.google.android.material.appbar.AppBarLayout
import kotlinx.android.synthetic.main.activity_web.*
import kotlinx.android.synthetic.main.appbar_layout.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Say
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.api.bangumi.bean.Topic
import soko.ekibun.bangumi.ui.say.SayActivity
import soko.ekibun.bangumi.ui.subject.SubjectActivity
import soko.ekibun.bangumi.ui.topic.TopicActivity
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.CollapsibleAppBarHelper
import soko.ekibun.bangumi.ui.view.NestedWebView
import soko.ekibun.bangumi.util.AppUtil
import java.net.URI

/**
 * 内置浏览器Activity
 * @property isAuth Boolean
 * @property openUrl String
 * @property filePathsCallback ValueCallback<Array<Uri>>?
 * @property collapsibleAppBarHelper CollapsibleAppBarHelper
 */
class WebActivity : BaseActivity(R.layout.activity_web) {
    private val isAuth by lazy { intent.getBooleanExtra(IS_AUTH, false) }
    private val openUrl by lazy {
        (intent.getStringExtra(OPEN_URL) ?: {
            val url = intent.data?.toString()
            if (jumpUrl(this, url, "")?.let { startActivity(it) } != null) {
                finish()
                ""
            } else url ?: ""
        }()).replace(Regex("""^https?://(bgm\.tv|bangumi\.tv|chii\.in)"""), Bangumi.SERVER)
    }

    private var filePathsCallback: ValueCallback<Array<Uri>>? = null

    private val collapsibleAppBarHelper by lazy { CollapsibleAppBarHelper(app_bar as AppBarLayout) }
    override fun setTitle(title: CharSequence?) {
        collapsibleAppBarHelper.setTitle(title.toString(), supportActionBar?.subtitle?.toString())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        collapsibleAppBarHelper.updateStatus(1f)
        collapsibleAppBarHelper.appbarCollapsible(CollapsibleAppBarHelper.CollapseStatus.COLLAPSED)

        val paddingBottom = item_swipe.paddingBottom
        root_layout.setOnApplyWindowInsetsListener { _, insets ->
            item_swipe.setPadding(
                item_swipe.paddingLeft,
                item_swipe.paddingTop,
                item_swipe.paddingRight,
                paddingBottom + insets.systemWindowInsetBottom
            )
            insets
        }

        item_swipe.setOnChildScrollUpCallback { _, _ ->
            !curWebView.overScrollY
        }

        item_swipe.setOnRefreshListener {
            curWebView.reload()
        }

        webview_progress.max = 100
        webview.onProgressChanged = onProgressChanged@{ v: WebView, newProgress: Int ->
            if (curWebView != v) return@onProgressChanged
            webview_progress.visibility = if (newProgress == 100) View.GONE else View.VISIBLE
            webview_progress.progress = newProgress
            item_swipe.isRefreshing = newProgress < 100
        }

        webview.onNavigationStateChanged = {
            updateBackCallback()
        }

        if (!isAuth) {
            title = ""
            webview.loadUrl(openUrl)
            webview.onShowFileChooser =
                { valueCallback: ValueCallback<Array<Uri>>?, fileChooserParams: WebChromeClient.FileChooserParams? ->
                    filePathsCallback = valueCallback
                    fileChooserParams?.createIntent()?.let {
                        startActivityForResult(it, FILECHOOSER_RESULTCODE)
                    }
                    true
                }
            webview.onReceivedTitle = { _: WebView?, title: String? ->
                if (title != null) this@WebActivity.title = title
            }
            webview.shouldOverrideUrlLoading = { view: WebView, url: String ->
                if (jumpUrl(this, url, openUrl)?.let { startActivity(it) } != null) {
                    true
                } else if (!url.startsWith("http") || !isBgmPage(url)) {
                    try {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), url))
                        true
                    } catch (e: Exception) {
                        e.printStackTrace()
                        false
                    }
                } else {
                    val bgmUrl = url.replace(Regex("""^https?://(bgm\.tv|bangumi\.tv|chii\.in)"""), Bangumi.SERVER)
                    if (bgmUrl != url) {
                        view.post { view.loadUrl(bgmUrl) }
                        false
                    } else false
                }
            }
            webview.shouldInterceptRequest = { view: WebView, url: String ->
                if (openUrl != url) Say.parse(url)?.let { startActivity(SayActivity.parseIntent(view.context, it)) }
                null
            }
        } else {
            setResult(Activity.RESULT_CANCELED, null)
            title = getString(R.string.login)
            val authUrl = "${Bangumi.SERVER}/login"
            val acceptList = arrayOf(
                authUrl,
                "${Bangumi.SERVER}/FollowTheRabbit",
                "${Bangumi.SERVER}/signup",
                "${Bangumi.SERVER}/RedPill",
                "${Bangumi.SERVER}/reset_password"
            )

            webview.shouldOverrideUrlLoading = { _: WebView, url: String ->
                Log.v("webview", "shouldOverrideUrlLoading url=${url}")
                if (url != authUrl && !isUrlAvailable(url, acceptList)) {
                    CookieManager.getInstance().flush()
                    if (CookieManager.getInstance().getCookie(Bangumi.COOKIE_HOST)?.contains("chii_auth") == true) {
                        webview.loadUrl("about:blank")
                        setResult(Activity.RESULT_OK, Intent())
                        finish()
                    } else {
                        Log.v("redirect", url)
                        webview.loadUrl(authUrl)
                    }
                }
                false
            }
            webview.loadUrl(authUrl)
        }
    }

    private fun isUrlAvailable(url: String, acceptList: Array<String>): Boolean {
        acceptList.forEach {
            if (url.contains(it)) return true
        }
        return false
    }

    val curWebView: NestedWebView
        get() {
            var view = webview
            while (view.childWebView != null)
                view = view.childWebView!!
            return view
        }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        if (!isAuth)
            menuInflater.inflate(R.menu.action_web, menu)
        return true
    }

    override fun shouldInterceptBack(): Boolean {
        val view = curWebView
        return view.canGoBack() || view.parentWebView != null
    }

    override fun handleBackInvoked() {
        val view = curWebView
        when {
            view.canGoBack() -> view.goBack()
            view.parentWebView != null -> view.close()
            else -> {
                if (isAuth) setResult(Activity.RESULT_CANCELED, null)
                finish()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            handleBackInvoked()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == FILECHOOSER_RESULTCODE) {
            val result = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            filePathsCallback?.onReceiveValue(result)
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        var view = webview
        while (view.childWebView != null)
            view = view.childWebView!!
        when (item.itemId) {
            android.R.id.home -> {
                if (isAuth) setResult(Activity.RESULT_CANCELED, null)
                finish()
            }
            R.id.action_open -> AppUtil.openBrowser(this, view.url)
            R.id.action_share -> AppUtil.shareString(this, view.url)
            R.id.action_refresh -> view.reload()
        }
        return super.onOptionsItemSelected(item)
    }

    internal sealed class NativeRoute {
        data class TopicRoute(val model: String, val id: Int, val post: Int = 0) : NativeRoute()
        data class SubjectRoute(val id: Int) : NativeRoute()
        data class SayRoute(val say: Say) : NativeRoute()
        data class NotifyRoute(val unreadOnly: Boolean) : NativeRoute()
        data class PmListRoute(val box: String) : NativeRoute()
        data class PmDetailRoute(val url: String) : NativeRoute()
        data class PmComposeRoute(val uid: String) : NativeRoute()
        data class MonoRoute(val type: String, val id: Int) : NativeRoute()
        data class SubjectSubRoute(
            val mode: String,
            val subjectId: Int,
            val subPath: String = "collections",
            val friendsOnly: Boolean = false
        ) : NativeRoute()
        data class TagRoute(val subjectType: String, val tag: String) : NativeRoute()
        data class IndexRoute(val id: Int) : NativeRoute()
        data class GroupRoute(val groupId: String) : NativeRoute()
        data class UserRoute(
            val username: String,
            val tab: Int = soko.ekibun.bangumi.ui.user.UserActivity.TAB_TIMELINE,
            val subjectType: String? = null,
            val collectionStatus: String? = null
        ) : NativeRoute()
        data class LoginRoute(val mode: String) : NativeRoute()
        data class NewTopicRoute(val mode: String, val targetId: String = "") : NativeRoute()
        object GadgetsRoute : NativeRoute()
        object TinyGrailRoute : NativeRoute()
    }

    companion object {
        const val REQUEST_AUTH = 1
        const val FILECHOOSER_RESULTCODE = 2
        const val IS_AUTH = "auth"
        const val OPEN_URL = "openUrl"
        /**
         * 启动原生登录验证
         * @param context Activity
         */
        fun startActivityForAuth(context: Activity) {
            soko.ekibun.bangumi.ui.login.LoginActivity.startActivityForAuth(context, REQUEST_AUTH)
        }

        /**
         * 启动网页兜底登录验证
         * @param context Activity
         * @param requestCode Int
         */
        fun startActivityForWebAuth(context: Activity, requestCode: Int = REQUEST_AUTH) {
            val intent = Intent(context, WebActivity::class.java)
            intent.putExtra(IS_AUTH, true)
            context.startActivityForResult(intent, requestCode)
        }

        /**
         * 启动
         * @param context Context
         * @param page String?
         */
        fun startActivity(context: Context, page: String?) {
            parseIntent(context, page)?.let { context.startActivity(it) }
        }

        /**
         * 启动url
         * @param context Context
         * @param url String?
         * @param openUrl String
         */
        fun launchUrl(context: Context, url: String?, openUrl: String) {
            parseUrlIntent(context, url, openUrl)?.let { context.startActivity(it) }
        }

        /**
         * intent
         * @param context Context
         * @param page String?
         * @return Intent?
         */
        private fun parseIntent(context: Context, page: String?): Intent? {
            if (page.isNullOrEmpty()) return null
            val intent = Intent(context, WebActivity::class.java)
            intent.putExtra(OPEN_URL, page)
            return intent
        }

        /**
         * url intent
         * @param context Context
         * @param url String?
         * @param openUrl String
         * @return Intent?
         */
        fun parseUrlIntent(context: Context, url: String?, openUrl: String): Intent? {
            return jumpUrl(context, url, openUrl) ?: {
                if (url?.startsWith("http") == false || !isBgmPage(url ?: "")) try {
                    Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), url)
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                } else null
            }() ?: parseIntent(context, url)
        }

        private fun host(url: String) = try {
            URI.create(url).host
        } catch (e: Exception) {
            url
        }

        /**
         * 判断是否是bgm页面
         * @param url String
         * @return Boolean
         */
        fun isBgmPage(url: String): Boolean {
            val host = host(url)
            if (host.isNullOrEmpty()) return false
            bgmHosts.forEach {
                if (host.contains(it)) return true
            }
            return false
        }

        internal fun getRakuen(page: String?): String? {
            val url = page?.split("#")?.get(0) ?: return page
            val cleanUrl = url.split("?")[0].trimEnd('/')
            var regex = Regex("""/m/topic/([^/]+)/([0-9]+)$""")
            var match = regex.find(cleanUrl)
            if (match != null) {
                val model = match.groupValues[1]
                val id = match.groupValues[2].toIntOrNull()
                if (id != null) return "${Bangumi.SERVER}/rakuen/topic/$model/$id"
            }

            regex = Regex("""/([^/]+)/topic/([0-9]+)$""")
            match = regex.find(cleanUrl)
            if (match != null) {
                val model = match.groupValues[1]
                val id = match.groupValues[2].toIntOrNull()
                if (id != null) return "${Bangumi.SERVER}/rakuen/topic/$model/$id"
            }

            regex = Regex("""^https?://[^/]+/(?:subject/)?ep/([0-9]+)$""")
            match = regex.find(cleanUrl)
            if (match != null) {
                val id = match.groupValues[1].toIntOrNull()
                if (id != null) return "${Bangumi.SERVER}/rakuen/topic/ep/$id"
            }

            return url
        }

        private val bgmHosts = arrayOf("bgm.tv", "bangumi.tv", "chii.in", "tinygrail.com")
        private val reservedGroupPaths = setOf(
            "topic", "my_topic", "my_reply", "discover", "mine", "all", "new_topic", "category"
        )

        internal fun resolveNativeRoute(
            page: String?,
            openUrl: String,
            tinyGrailEnabled: Boolean = soko.ekibun.bangumi.model.TinyGrailManager.isEnabled()
        ): NativeRoute? {
            val url = page?.split("#")?.get(0) // 去掉post
            val rakuen = getRakuen(url)
            if (url == null || url.isEmpty() ||
                !isBgmPage(url) ||                  // 不是bgm页面
                rakuen == getRakuen(openUrl) ||     // 不与openUrl相同
                host(url).contains("doujin") // 忽略天窗联盟
            ) return null

            val uri = try {
                URI.create(url)
            } catch (_: Exception) {
                null
            }
            val rawPath = (uri?.rawPath ?: url.substringBefore("?").replace(Regex("""^https?://[^/]+"""), ""))
            val cleanPath = rawPath.trimEnd('/')
            val query = uri?.rawQuery ?: url.substringAfter("?", "")

            // Native auth pages (keep token/verify subpaths in WebView)
            if (!query.contains("token=", ignoreCase = true)) {
                when (cleanPath) {
                    "/login" -> return NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_LOGIN)
                    "/reset_password" -> return NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_RESET_PASSWORD)
                    "/signup" -> return NativeRoute.LoginRoute(soko.ekibun.bangumi.ui.login.LoginActivity.MODE_SIGNUP)
                }
            }

            // Native new discussion pages (/rakuen/new_topic, /group/{id}/new_topic, /subject/{id}/new_topic)
            if (cleanPath == "/rakuen/new_topic") {
                return NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_RAKUEN)
            }
            Regex("""^/group/([^/]+)/new_topic$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.let { groupId ->
                if (groupId !in reservedGroupPaths) {
                    return NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_GROUP, groupId)
                }
            }
            Regex("""^/subject/(\d+)/new_topic$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.let { subjectId ->
                return NativeRoute.NewTopicRoute(soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_SUBJECT, subjectId)
            }

            // Native Bangumi Gadgets management page (/settings/gadgets)
            if (cleanPath == "/settings/gadgets") {
                return NativeRoute.GadgetsRoute
            }

            // Native TinyGrail pages (/rakuen/home, tinygrail.com excluding OAuth callback)
            val urlHost = host(url).orEmpty()
            if (cleanPath == "/rakuen/home" && tinyGrailEnabled) {
                return NativeRoute.TinyGrailRoute
            }
            if (urlHost.contains("tinygrail.com") &&
                !cleanPath.startsWith("/api/") &&
                tinyGrailEnabled
            ) {
                return NativeRoute.TinyGrailRoute
            }

            // Exclude edit/create/auth-subpath/settings pages so they stay in WebView
            if (cleanPath.startsWith("/login") ||
                cleanPath.startsWith("/signup") ||
                cleanPath.startsWith("/reset_password") ||
                cleanPath.startsWith("/settings") ||
                cleanPath.startsWith("/logout") ||
                cleanPath.startsWith("/erase/") ||
                cleanPath.startsWith("/update/") ||
                cleanPath.startsWith("/pm/create") ||
                cleanPath == "/blog/create" ||
                cleanPath == "/index/create" ||
                cleanPath == "/index/browser" ||
                cleanPath.endsWith("/edit") ||
                cleanPath.endsWith("/delete") ||
                cleanPath.endsWith("/new_topic") ||
                cleanPath.endsWith("/upload")
            ) return null

            val post = Regex("""#post_([0-9]+)$""").find(page)?.groupValues?.get(1)?.toIntOrNull() ?: 0

            // Blog
            Regex("""^/blog/(\d+)$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { blogId ->
                return NativeRoute.TopicRoute("blog", blogId, post)
            }

            // Topic / Episode / Character / Person rakuen topic
            Regex("""/rakuen/topic/([^/]+)/(\d+)""").find(rakuen ?: "")?.groupValues?.let { modelId ->
                return NativeRoute.TopicRoute(modelId[1], modelId[2].toInt(), post)
            }

            // Say (must be checked before User)
            Say.parse(url)?.let { return NativeRoute.SayRoute(it) }

            // Notify
            if (cleanPath == "/notify") return NativeRoute.NotifyRoute(unreadOnly = true)
            if (cleanPath == "/notify/all") return NativeRoute.NotifyRoute(unreadOnly = false)

            // PM
            if (cleanPath == "/pm" || cleanPath == "/pm/inbox.chii") {
                return NativeRoute.PmListRoute(soko.ekibun.bangumi.api.bangumi.bean.PmItem.BOX_INBOX)
            }
            if (cleanPath == "/pm/outbox.chii") {
                return NativeRoute.PmListRoute(soko.ekibun.bangumi.api.bangumi.bean.PmItem.BOX_OUTBOX)
            }
            if (Regex("""^/pm/(?:conversation|view)/(\d+)\.chii$""").matches(cleanPath)) {
                return NativeRoute.PmDetailRoute(url)
            }
            Regex("""^/pm/compose/([^/]+)\.chii$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.let { uid ->
                return NativeRoute.PmComposeRoute(uid)
            }

            // Subject & Subject Subpages
            Regex("""^/subject/(\d+)(?:/(ep|comments))?$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.SubjectRoute(id)
            }
            Regex("""^/subject/(\d+)/board$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.SubjectSubRoute(soko.ekibun.bangumi.ui.subject.SubjectSubActivity.MODE_BOARD, id)
            }
            Regex("""^/subject/(\d+)/reviews$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.SubjectSubRoute(soko.ekibun.bangumi.ui.subject.SubjectSubActivity.MODE_REVIEWS, id)
            }
            Regex("""^/subject/(\d+)/characters$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.SubjectSubRoute(soko.ekibun.bangumi.ui.subject.SubjectSubActivity.MODE_CHARACTERS, id)
            }
            Regex("""^/subject/(\d+)/persons$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.SubjectSubRoute(soko.ekibun.bangumi.ui.subject.SubjectSubActivity.MODE_PERSONS, id)
            }
            Regex("""^/subject/(\d+)/(collections|wishes|doings|on_hold|dropped)$""").matchEntire(cleanPath)?.let { match ->
                val id = match.groupValues[1].toIntOrNull() ?: return null
                val subPath = match.groupValues[2]
                val friendsOnly = query.split("&").any { it == "filter=friends" }
                return NativeRoute.SubjectSubRoute(
                    soko.ekibun.bangumi.ui.subject.SubjectSubActivity.MODE_COLLECTIONS,
                    id,
                    subPath,
                    friendsOnly
                )
            }

            // Character / Person
            Regex("""^/(character|person)/(\d+)$""").matchEntire(cleanPath)?.let { match ->
                val type = match.groupValues[1]
                val id = match.groupValues[2].toIntOrNull() ?: return null
                return NativeRoute.MonoRoute(type, id)
            }

            // Tag
            Regex("""^/(anime|book|music|game|real)/tag/([^/]+)$""").matchEntire(cleanPath)?.let { match ->
                val subjectType = match.groupValues[1]
                val decodedTag = try {
                    java.net.URLDecoder.decode(match.groupValues[2], "UTF-8")
                } catch (_: Exception) {
                    match.groupValues[2]
                }
                return NativeRoute.TagRoute(subjectType, decodedTag)
            }

            // Index / Catalog
            Regex("""^/index/(\d+)$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
                return NativeRoute.IndexRoute(id)
            }

            // Group
            Regex("""^/group/([^/]+)(?:/forum)?$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.let { groupId ->
                if (groupId !in reservedGroupPaths) {
                    return NativeRoute.GroupRoute(groupId)
                }
            }

            // User profile / timeline / collection list
            Regex("""^/user/([^/]+)(?:/timeline)?$""").matchEntire(cleanPath)?.groupValues?.getOrNull(1)?.let { username ->
                return NativeRoute.UserRoute(username, soko.ekibun.bangumi.ui.user.UserActivity.TAB_TIMELINE)
            }
            Regex("""^/(anime|book|music|game|real)/list/([^/]+)(?:/(do|collect|wish|on_hold|dropped))?$""").matchEntire(cleanPath)?.let { match ->
                val subjectType = match.groupValues[1]
                val username = match.groupValues[2]
                val status = match.groupValues[3].takeIf { it.isNotEmpty() }
                return NativeRoute.UserRoute(
                    username = username,
                    tab = soko.ekibun.bangumi.ui.user.UserActivity.TAB_COLLECTION,
                    subjectType = subjectType,
                    collectionStatus = status
                )
            }

            return null
        }

        /**
         * 跳转到对应Activity
         * @param context Context
         * @param page String?
         * @param openUrl String
         * @return Intent?
         */
        fun jumpUrl(context: Context, page: String?, openUrl: String): Intent? {
            return when (val route = resolveNativeRoute(page, openUrl)) {
                is NativeRoute.TopicRoute -> TopicActivity.parseIntent(context, Topic(route.model, route.id), route.post)
                is NativeRoute.SubjectRoute -> SubjectActivity.parseIntent(context, Subject(route.id))
                is NativeRoute.SayRoute -> SayActivity.parseIntent(context, route.say)
                is NativeRoute.NotifyRoute -> soko.ekibun.bangumi.ui.notify.NotifyActivity.parseIntent(context, route.unreadOnly)
                is NativeRoute.PmListRoute -> soko.ekibun.bangumi.ui.pm.PmActivity.parseIntent(context, route.box)
                is NativeRoute.PmDetailRoute -> soko.ekibun.bangumi.ui.pm.PmDetailActivity.parseIntent(context, route.url)
                is NativeRoute.PmComposeRoute -> soko.ekibun.bangumi.ui.pm.PmDetailActivity.parseComposeIntent(context, route.uid)
                is NativeRoute.MonoRoute -> soko.ekibun.bangumi.ui.mono.MonoActivity.parseIntent(context, route.type, route.id)
                is NativeRoute.SubjectSubRoute -> soko.ekibun.bangumi.ui.subject.SubjectSubActivity.parseSubjectSubIntent(
                    context, route.mode, route.subjectId, route.subPath, route.friendsOnly
                )
                is NativeRoute.TagRoute -> soko.ekibun.bangumi.ui.subject.SubjectSubActivity.parseTagIntent(
                    context, route.subjectType, route.tag
                )
                is NativeRoute.IndexRoute -> soko.ekibun.bangumi.ui.subject.SubjectSubActivity.parseIndexIntent(
                    context, route.id
                )
                is NativeRoute.GroupRoute -> soko.ekibun.bangumi.ui.group.GroupActivity.parseIntent(context, route.groupId)
                is NativeRoute.UserRoute -> soko.ekibun.bangumi.ui.user.UserActivity.parseIntent(
                    context, route.username, route.tab, route.subjectType, route.collectionStatus
                )
                is NativeRoute.LoginRoute -> soko.ekibun.bangumi.ui.login.LoginActivity.parseIntent(
                    context, route.mode
                )
                is NativeRoute.NewTopicRoute -> soko.ekibun.bangumi.ui.topic.NewTopicActivity.parseIntent(
                    context, route.mode, route.targetId
                )
                is NativeRoute.GadgetsRoute -> soko.ekibun.bangumi.ui.gadget.GadgetActivity.parseIntent(context)
                is NativeRoute.TinyGrailRoute -> soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity.parseIntent(context)
                null -> null
            }
        }
    }
}
