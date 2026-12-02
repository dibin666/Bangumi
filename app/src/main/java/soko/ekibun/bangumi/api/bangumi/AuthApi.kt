package soko.ekibun.bangumi.api.bangumi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.brotli.BrotliInterceptor
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.jsoup.Jsoup
import soko.ekibun.bangumi.util.HttpUtil
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Bangumi 原生账号认证接口（密码登录 / Passkey 登录 / 重置密码 / 注册）
 * 使用独立 SessionCookieJar 管理登录过程中的会话 Cookie，登录成功后统一同步到系统 CookieManager。
 */
class BangumiAuthSession {

    data class FormState(
        val formhash: String = "",
        val referer: String = "/",
        val dreferer: String = "/",
        val regSources: List<Pair<String, String>> = DEFAULT_REG_SOURCES,
        val isCloudflareChallenge: Boolean = false
    )

    data class NoticeResult(
        val title: String = "",
        val message: String = "",
        val isError: Boolean = false
    )

    data class AuthOutcome(
        val success: Boolean,
        val message: String = "",
        val title: String = "",
        val requiresWebFallback: Boolean = false
    )

    data class PasskeyOptionsOutcome(
        val ok: Boolean,
        val formhash: String = "",
        val cookietime: Int = DEFAULT_COOKIETIME,
        val optionsJson: String = "",
        val error: String = ""
    )

    private class SessionCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                val key = "${cookie.domain}|${cookie.path}|${cookie.name}"
                if (cookie.expiresAt <= now || cookie.value.isEmpty() || cookie.value == "deleted") {
                    store.remove(key)
                } else {
                    store[key] = cookie
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val matched = ArrayList<Cookie>()
            val expiredKeys = ArrayList<String>()
            for ((key, cookie) in store) {
                if (cookie.expiresAt <= now) {
                    expiredKeys.add(key)
                } else if (cookie.matches(url)) {
                    matched.add(cookie)
                }
            }
            for (key in expiredKeys) {
                store.remove(key)
            }
            return matched
        }

        fun allValidCookies(): List<Cookie> {
            val now = System.currentTimeMillis()
            return store.values.filter { it.expiresAt > now && it.value.isNotEmpty() && it.value != "deleted" }
        }

        fun hasCookie(name: String): Boolean {
            return allValidCookies().any { it.name == name && it.value.isNotBlank() }
        }

        fun clear() {
            store.clear()
        }
    }

    private val cookieJar = SessionCookieJar()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(BrotliInterceptor)
            .cookieJar(cookieJar)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun reset() {
        cookieJar.clear()
    }

    fun hasAuthCookie(): Boolean = cookieJar.hasCookie("chii_auth")

    /**
     * 将本次登录会话获得的 Cookie 持久化同步到 WebView/HttpUtil 共用的 CookieManager。
     */
    fun commitCookiesToWebView() {
        val cm = CookieManager.getInstance()
        val cookies = cookieJar.allValidCookies()
        val dateFormat = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        for (cookie in cookies) {
            val header = buildString {
                append(cookie.name).append('=').append(cookie.value)
                append("; Path=").append(cookie.path)
                if (!cookie.hostOnly) {
                    append("; Domain=.").append(cookie.domain.trimStart('.'))
                }
                if (cookie.persistent) {
                    append("; Expires=").append(dateFormat.format(Date(cookie.expiresAt)))
                }
                if (cookie.secure) append("; Secure")
                if (cookie.httpOnly) append("; HttpOnly")
            }
            cm.setCookie(Bangumi.SERVER, header)
            if (cookie.domain.endsWith("bgm.tv")) {
                cm.setCookie(Bangumi.COOKIE_HOST, header)
            }
        }
        cm.flush()
    }

    suspend fun fetchLoginPage(): FormState = fetchFormPage("${Bangumi.SERVER}/login")

    suspend fun fetchResetPasswordPage(): FormState = fetchFormPage("${Bangumi.SERVER}/reset_password")

    suspend fun fetchSignupPage(): FormState = fetchFormPage("${Bangumi.SERVER}/signup")

    private suspend fun fetchFormPage(url: String): FormState = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUtil.ua)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            parseFormState(html)
        }
    }

    suspend fun fetchCaptchaBitmap(refererPath: String): Bitmap? = withContext(Dispatchers.IO) {
        val suffix = "${System.currentTimeMillis()}${(1..6).random()}"
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/signup/captcha?$suffix")
            .header("User-Agent", HttpUtil.ua)
            .header("Referer", "${Bangumi.SERVER}$refererPath")
            .header("Accept", "image/webp,image/apng,image/gif,image/*,*/*;q=0.8")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val bytes = response.body?.bytes() ?: return@withContext null
            if (bytes.isEmpty()) return@withContext null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    suspend fun submitPasswordLogin(
        formhash: String,
        referer: String,
        dreferer: String,
        email: String,
        password: String,
        captcha: String,
        dontRemember: Boolean
    ): AuthOutcome = withContext(Dispatchers.IO) {
        val bodyBuilder = FormBody.Builder()
            .add("formhash", formhash)
            .add("referer", referer.ifEmpty { "/" })
            .add("dreferer", dreferer.ifEmpty { "/" })
            .add("email", email)
            .add("password", password)
            .add("captcha_challenge_field", captcha)
            .add("loginsubmit", "登录")
        if (dontRemember) {
            bodyBuilder.add("cookietime", "0")
        }
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/FollowTheRabbit")
            .header("User-Agent", HttpUtil.ua)
            .header("Origin", Bangumi.SERVER)
            .header("Referer", "${Bangumi.SERVER}/login")
            .post(bodyBuilder.build())
            .build()
        client.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            if (hasAuthCookie()) {
                return@withContext AuthOutcome(success = true, message = "登录成功")
            }
            if (isCloudflareChallenge(html)) {
                return@withContext AuthOutcome(
                    success = false,
                    message = "触发了安全人机验证，请使用右上角「网页登录」完成验证。",
                    requiresWebFallback = true
                )
            }
            val notice = parseNotice(html)
            val msg = notice.message.ifEmpty { notice.title }.ifEmpty { "登录失败，请检查邮箱、密码和验证码。" }
            AuthOutcome(success = false, title = notice.title, message = msg)
        }
    }

    suspend fun submitResetPassword(
        formhash: String,
        email: String,
        captcha: String
    ): AuthOutcome = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("formhash", formhash)
            .add("email", email)
            .add("captcha_challenge_field", captcha)
            .add("submit", "重设密码")
            .build()
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/reset_password")
            .header("User-Agent", HttpUtil.ua)
            .header("Origin", Bangumi.SERVER)
            .header("Referer", "${Bangumi.SERVER}/reset_password")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            if (isCloudflareChallenge(html)) {
                return@withContext AuthOutcome(
                    success = false,
                    message = "触发了安全人机验证，请使用右上角「网页登录」打开页面完成操作。",
                    requiresWebFallback = true
                )
            }
            val notice = parseNotice(html)
            val msg = notice.message.ifEmpty { notice.title }
            if (msg.isEmpty()) {
                AuthOutcome(success = false, message = "提交失败，请稍后重试。")
            } else {
                AuthOutcome(success = !notice.isError, title = notice.title, message = msg)
            }
        }
    }

    suspend fun submitSignup(
        formhash: String,
        referer: String,
        email: String,
        password: String,
        password2: String,
        nickname: String,
        regSource: String,
        captcha: String,
        guideline: String
    ): AuthOutcome = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("formhash", formhash)
            .add("referer", referer)
            .add("email", email)
            .add("password", password)
            .add("password2", password2)
            .add("nickname", nickname)
            .add("reg_source", regSource)
            .add("captcha_challenge_field", captcha)
            .add("guideline", guideline)
            .add("regsubmit", "注册会员")
            .build()
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/RedPill")
            .header("User-Agent", HttpUtil.ua)
            .header("Origin", Bangumi.SERVER)
            .header("Referer", "${Bangumi.SERVER}/signup")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            if (isCloudflareChallenge(html)) {
                return@withContext AuthOutcome(
                    success = false,
                    message = "触发了安全人机验证，请使用右上角「网页登录」打开页面完成注册。",
                    requiresWebFallback = true
                )
            }
            val notice = parseNotice(html)
            val msg = notice.message.ifEmpty { notice.title }
            if (msg.isEmpty()) {
                AuthOutcome(success = false, message = "注册提交失败，请检查填写内容后重试。")
            } else {
                AuthOutcome(success = !notice.isError, title = notice.title, message = msg)
            }
        }
    }

    /**
     * 拉取 Passkey 登录挑战参数。
     * 注意：每次 Passkey 登录都从干净的 /login 会话开始，避免与验证码会话耦合导致服务端冲突。
     */
    suspend fun fetchPasskeyLoginOptions(dontRemember: Boolean): PasskeyOptionsOutcome = withContext(Dispatchers.IO) {
        reset()
        val form = fetchLoginPage()
        if (form.isCloudflareChallenge) {
            return@withContext PasskeyOptionsOutcome(ok = false, error = "触发了安全人机验证，请稍后重试或改用网页登录。")
        }
        if (form.formhash.isEmpty()) {
            return@withContext PasskeyOptionsOutcome(ok = false, error = "获取登录页面令牌失败，请检查网络后重试。")
        }
        val cookietime = if (dontRemember) 0 else DEFAULT_COOKIETIME
        val payload = JsonObject().apply {
            addProperty("formhash", form.formhash)
            addProperty("cookietime", cookietime)
        }.toString()
        val body = FormBody.Builder().add("payload", payload).build()
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/passkey/login/options")
            .header("User-Agent", HttpUtil.ua)
            .header("Origin", Bangumi.SERVER)
            .header("Referer", "${Bangumi.SERVER}/login")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext PasskeyOptionsOutcome(ok = false, error = "获取 Passkey 登录挑战失败（HTTP ${response.code}）。")
            }
            try {
                val json = JsonParser.parseString(text).asJsonObject
                val ok = json.get("ok")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
                val options = json.get("options")?.takeIf { it.isJsonObject }?.asJsonObject
                if (!ok || options == null) {
                    val err = json.get("error")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    return@withContext PasskeyOptionsOutcome(
                        ok = false,
                        error = mapPasskeyServerError(err)
                    )
                }
                PasskeyOptionsOutcome(
                    ok = true,
                    formhash = form.formhash,
                    cookietime = cookietime,
                    optionsJson = options.toString()
                )
            } catch (_: Exception) {
                PasskeyOptionsOutcome(ok = false, error = "Passkey 服务返回异常，请稍后再试。")
            }
        }
    }

    /**
     * 向 Bangumi 提交 Passkey 断言验签，成功后会话 Cookie 将包含 chii_auth。
     */
    suspend fun verifyPasskeyLogin(
        formhash: String,
        cookietime: Int,
        challenge: String,
        credential: JsonObject
    ): AuthOutcome = withContext(Dispatchers.IO) {
        val payload = JsonObject().apply {
            addProperty("formhash", formhash)
            addProperty("cookietime", cookietime)
            addProperty("challenge", challenge)
            add("credential", credential)
        }.toString()
        val body = FormBody.Builder().add("payload", payload).build()
        val request = Request.Builder()
            .url("${Bangumi.SERVER}/passkey/login/verify")
            .header("User-Agent", HttpUtil.ua)
            .header("Origin", Bangumi.SERVER)
            .header("Referer", "${Bangumi.SERVER}/login")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext AuthOutcome(success = false, message = "Passkey 验证请求失败（HTTP ${response.code}）。")
            }
            try {
                val json = JsonParser.parseString(text).asJsonObject
                val ok = json.get("ok")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
                if (ok && hasAuthCookie()) {
                    AuthOutcome(success = true, message = "Passkey 登录成功")
                } else if (ok) {
                    AuthOutcome(success = false, message = "Passkey 验证通过但未获取到登录状态，请重试。")
                } else {
                    val err = json.get("error")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    AuthOutcome(success = false, message = mapPasskeyServerError(err))
                }
            } catch (_: Exception) {
                AuthOutcome(success = false, message = "Passkey 验证返回格式异常，请稍后再试。")
            }
        }
    }

    companion object {
        const val DEFAULT_COOKIETIME = 2592000

        val DEFAULT_REG_SOURCES = listOf(
            "1" to "朋友推荐",
            "2" to "搜索引擎",
            "3" to "社交网络",
            "7" to "贴吧",
            "8" to "bilibili",
            "5" to "UP 主",
            "4" to "聊天群组",
            "6" to "其他"
        )

        fun parseFormState(html: String): FormState {
            if (isCloudflareChallenge(html)) {
                return FormState(isCloudflareChallenge = true)
            }
            val doc = Jsoup.parse(html)
            val form = doc.selectFirst("#loginForm, #requestPasswordTokenForm, #signupForm, form[name=login], form[name=signup]")
                ?: doc
            val formhash = form.selectFirst("input[name=formhash]")?.attr("value").orEmpty()
            val referer = form.selectFirst("input[name=referer]")?.attr("value").orEmpty().ifEmpty { "/" }
            val dreferer = form.selectFirst("input[name=dreferer]")?.attr("value").orEmpty().ifEmpty { "/" }
            val sources = form.select("input[name=reg_source]").mapNotNull { input ->
                val value = input.attr("value").trim()
                val label = input.parent()?.text()?.trim().orEmpty()
                if (value.isNotEmpty() && label.isNotEmpty()) value to label else null
            }.ifEmpty { DEFAULT_REG_SOURCES }
            return FormState(
                formhash = formhash,
                referer = referer,
                dreferer = dreferer,
                regSources = sources,
                isCloudflareChallenge = false
            )
        }

        fun parseNotice(html: String): NoticeResult {
            val doc = Jsoup.parse(html)
            val noticeBox = doc.selectFirst("#colunmNotice .message, #colunmNotice, .message")
            val title = noticeBox?.selectFirst("h2, h1")?.text()?.trim().orEmpty()
            val message = noticeBox?.select("p.text")
                ?.joinToString("\n") { Bangumi.htmlToPlainText(it) }
                ?.trim()
                .orEmpty()
                .ifEmpty {
                    noticeBox?.select("p")
                        ?.filterNot { it.hasClass("tip_j") }
                        ?.joinToString("\n") { Bangumi.htmlToPlainText(it) }
                        ?.trim()
                        .orEmpty()
                }
            val combined = "$title $message"
            val isError = title.contains("出错") ||
                title.contains("错误") ||
                title.contains("失败") ||
                combined.contains("验证码错误") ||
                combined.contains("密码错误") ||
                combined.contains("请返回重试") ||
                combined.contains("格式不正确") ||
                combined.contains("不存在") ||
                combined.contains("已被注册") ||
                combined.contains("已被使用") ||
                combined.contains("不能为空") ||
                combined.contains("不一致") ||
                combined.contains("不正确") ||
                combined.contains("已过期") ||
                combined.contains("限制") ||
                combined.contains("频繁")
            return NoticeResult(title = title, message = message, isError = isError)
        }

        fun isCloudflareChallenge(html: String): Boolean {
            return html.contains("cf-turnstile", ignoreCase = true) ||
                html.contains("cdn-cgi/challenge-platform", ignoreCase = true) ||
                html.contains("Just a moment...", ignoreCase = true)
        }

        fun mapPasskeyServerError(code: String): String {
            return when (code) {
                "invalid_formhash" -> "页面令牌已过期，请重试。"
                "passkey_unavailable" -> "Passkey 服务暂时不可用，请稍后再试。"
                "passkey_invalid_response" -> "Passkey 凭据数据无效，请重试。"
                "passkey_failed" -> "Passkey 验证未通过，请确认使用正确的账号密钥。"
                else -> "Passkey 登录失败，请稍后再试或使用邮箱密码登录。"
            }
        }
    }
}
