package soko.ekibun.bangumi.ui.tinygrail

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.util.HttpUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 小圣杯 Bangumi OAuth 授权对话框（MD1 风格）
 * 复用应用已登录的 Bangumi Cookie，并自动捕获回调返回的 tinygrail_token 与 Cookie 会话
 */
object TinyGrailAuthDialog {
    private const val BRIDGE_NAME = "TinyGrailAuthBridge"

    @SuppressLint("SetJavaScriptEnabled")
    fun show(context: Context, onAuthorized: () -> Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        var completed = false

        val dialog = Dialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(ResourceUtil.resolveColorAttr(context, android.R.attr.colorBackground))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ResourceUtil.resolveColorAttr(context, R.attr.colorPrimary))
            val padH = ResourceUtil.toPixels(16f)
            val padV = ResourceUtil.toPixels(12f)
            setPadding(padH, padV, padH, padV)
        }
        val titleTv = TextView(context).apply {
            text = context.getString(R.string.tinygrail_auth_title)
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeTv = TextView(context).apply {
            text = context.getString(R.string.cancel)
            setTextColor(Color.WHITE)
            textSize = 14f
            val p = ResourceUtil.toPixels(8f)
            setPadding(p, p / 2, p, p / 2)
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(titleTv)
        header.addView(closeTv)

        val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ResourceUtil.toPixels(3f)
            )
        }

        val webView = WebView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = HttpUtil.ua
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }

        fun finishAuth(token: String?) {
            if (completed) return
            completed = true
            mainHandler.post {
                CookieManager.getInstance().flush()
                if (!token.isNullOrBlank()) {
                    TinyGrailManager.saveAccessToken(token)
                }
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
                CoroutineScope(Dispatchers.Main).launch {
                    val bonus = TinyGrailApi.getBangumiBonus()
                    if (bonus.success && bonus.message.isNotBlank()) {
                        Toast.makeText(context, bonus.message, Toast.LENGTH_LONG).show()
                    }
                    onAuthorized()
                }
            }
        }

        val bridge = object {
            @JavascriptInterface
            fun onMessage(raw: String?) {
                if (raw.isNullOrBlank()) return
                if (raw == "reloadEditBox" || raw == "\"reloadEditBox\"") {
                    TinyGrailManager.clearAccessToken()
                    finishAuth(null)
                    return
                }
                try {
                    val obj = JSONObject(raw)
                    val token = obj.optString("tinygrail_token").trim()
                    if (token.isNotEmpty()) {
                        finishAuth(token)
                    }
                } catch (_: Exception) {
                    if (raw.contains("reloadEditBox")) {
                        TinyGrailManager.clearAccessToken()
                        finishAuth(null)
                    }
                }
            }
        }

        webView.addJavascriptInterface(bridge, BRIDGE_NAME)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }
        }
        webView.webViewClient = object : WebViewClient() {
            private fun injectOpenerShim(view: WebView?) {
                view?.evaluateJavascript(
                    """
                    (function(){
                        if (!window.__tgShimInstalled) {
                            window.__tgShimInstalled = true;
                            window.opener = {
                                postMessage: function(msg) {
                                    try {
                                        var payload = (typeof msg === 'string') ? msg : JSON.stringify(msg);
                                        $BRIDGE_NAME.onMessage(payload);
                                    } catch (e) {}
                                }
                            };
                        }
                    })();
                    """.trimIndent(),
                    null
                )
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                injectOpenerShim(view)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectOpenerShim(view)
                if (url != null && url.startsWith(TinyGrailApi.CALLBACK_PREFIX)) {
                    // 回调页加载完成后，延迟检查若页面已发完消息或已设置 Cookie 则自动关闭
                    mainHandler.postDelayed({
                        if (!completed) {
                            view?.evaluateJavascript(
                                """
                                (function(){
                                    var html = document.documentElement ? document.documentElement.innerHTML : '';
                                    var m = html.match(/tinygrail_token['"]?\s*[:=]\s*['"]([^'"]+)['"]/);
                                    if (m && m[1]) {
                                        $BRIDGE_NAME.onMessage(JSON.stringify({tinygrail_token: m[1]}));
                                        return 'token';
                                    }
                                    return 'cookie';
                                })();
                                """.trimIndent()
                            ) { res ->
                                if (!completed && res?.contains("token") != true) {
                                    val ck = CookieManager.getInstance().getCookie("https://tinygrail.com").orEmpty()
                                    if (ck.isNotEmpty()) {
                                        finishAuth(null)
                                    }
                                }
                            }
                        }
                    }, 900L)
                }
            }
        }

        root.addView(header)
        root.addView(progressBar)
        root.addView(webView)

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            webView.stopLoading()
            webView.destroy()
        }
        dialog.window?.let { win ->
            val dm = context.resources.displayMetrics
            win.setLayout((dm.widthPixels * 0.94f).toInt(), (dm.heightPixels * 0.82f).toInt())
        }
        dialog.show()
        webView.loadUrl(TinyGrailApi.OAUTH_URL)
    }
}
