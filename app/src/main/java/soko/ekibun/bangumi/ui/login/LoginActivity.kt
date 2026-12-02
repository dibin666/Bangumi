package soko.ekibun.bangumi.ui.login

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import kotlinx.android.synthetic.main.activity_login.*
import kotlinx.coroutines.suspendCancellableCoroutine
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.BangumiAuthSession
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import kotlin.coroutines.resume

/**
 * Bangumi 原生登录 / Passkey 登录 / 重置密码 / 注册页面
 *
 * 子页面（重置密码、注册会员）以独立 LoginActivity 实例启动，确保 Android 13+ 原生预测性返回手势全局生效。
 */
class LoginActivity : BaseFragmentActivity(R.layout.activity_login) {
    private val mode by lazy { intent.getStringExtra(EXTRA_MODE) ?: MODE_LOGIN }
    private val forAuthResult by lazy { intent.getBooleanExtra(EXTRA_FOR_AUTH_RESULT, false) }

    private val authSession = BangumiAuthSession()
    private var formState = BangumiAuthSession.FormState()
    private var passwordVisible = false
    private var isSubmitting = false
    private var isPasskeyRunning = false
    private var passkeyCancellation: CancellationSignal? = null
    private var regSources: List<Pair<String, String>> = BangumiAuthSession.DEFAULT_REG_SOURCES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (mode == MODE_LOGIN) {
            setResult(Activity.RESULT_CANCELED, null)
        }
    }

    override fun onViewCreated(view: View) {
        val basePaddingBottom = login_scroll.paddingBottom
        view.setOnApplyWindowInsetsListener { _, insets ->
            login_scroll.setPadding(
                login_scroll.paddingLeft,
                login_scroll.paddingTop,
                login_scroll.paddingRight,
                basePaddingBottom + insets.systemWindowInsetBottom
            )
            insets
        }

        configureModeUi()
        bindInteractions()
        loadFormAndCaptcha()
    }

    override fun onDestroy() {
        passkeyCancellation?.cancel()
        passkeyCancellation = null
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_login, menu)
        menu?.findItem(R.id.action_passkey_help)?.isVisible = mode == MODE_LOGIN
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_login_web -> {
                openWebFallback()
                return true
            }
            R.id.action_passkey_help -> {
                showPasskeyHelpDialog()
                return true
            }
            R.id.action_login_refresh -> {
                loadFormAndCaptcha(clearStatus = true)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_WEB_AUTH && resultCode == Activity.RESULT_OK) {
            finishAuthSuccess()
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun configureModeUi() {
        when (mode) {
            MODE_RESET_PASSWORD -> {
                title = getString(R.string.reset_password_title)
                login_heading.setText(R.string.reset_password_heading)
                login_subtitle.setText(R.string.reset_password_subtitle)
                group_password.visibility = View.GONE
                group_signup_extra.visibility = View.GONE
                checkbox_dont_remember.visibility = View.GONE
                text_reset_tip.visibility = View.VISIBLE
                btn_primary_text.setText(R.string.reset_password_submit)
                group_passkey.visibility = View.GONE
                group_footer_links.visibility = View.GONE
                btn_web_login.text = "在网页中重置密码"
            }
            MODE_SIGNUP -> {
                title = getString(R.string.signup_title)
                login_heading.setText(R.string.signup_heading)
                login_subtitle.setText(R.string.signup_subtitle)
                label_password.setText(R.string.signup_password_label)
                group_password.visibility = View.VISIBLE
                group_signup_extra.visibility = View.VISIBLE
                checkbox_dont_remember.visibility = View.GONE
                text_reset_tip.visibility = View.GONE
                btn_primary_text.setText(R.string.signup_submit)
                group_passkey.visibility = View.GONE
                group_footer_links.visibility = View.GONE
                btn_web_login.text = "在网页中注册账号"
                updateRegSourceSpinner(BangumiAuthSession.DEFAULT_REG_SOURCES)
            }
            else -> {
                title = getString(R.string.login)
                login_heading.setText(R.string.login_heading)
                login_subtitle.setText(R.string.login_subtitle)
                label_password.setText(R.string.login_password_label)
                group_password.visibility = View.VISIBLE
                group_signup_extra.visibility = View.GONE
                checkbox_dont_remember.visibility = View.VISIBLE
                text_reset_tip.visibility = View.GONE
                btn_primary_text.setText(R.string.login)
                group_passkey.visibility = View.VISIBLE
                group_footer_links.visibility = View.VISIBLE
                btn_web_login.setText(R.string.login_web_fallback_link)
                text_passkey_hint.text = if (PasskeyPlatform.isAvailable(this)) {
                    getString(R.string.login_passkey_hint)
                } else {
                    "当前系统低于 Android 14，暂不支持原生 Passkey（仍可使用邮箱密码或网页登录）"
                }
            }
        }
    }

    private fun bindInteractions() {
        btn_toggle_password.setOnClickListener {
            passwordVisible = !passwordVisible
            val selection = input_password.selectionEnd.coerceAtLeast(0)
            input_password.inputType = if (passwordVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            input_password.setSelection(selection.coerceAtMost(input_password.text?.length ?: 0))
            btn_toggle_password.setText(
                if (passwordVisible) R.string.login_hide_password else R.string.login_show_password
            )
        }

        captcha_container.setOnClickListener {
            refreshCaptchaOnly()
        }

        input_captcha.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitPrimaryForm()
                true
            } else {
                false
            }
        }

        btn_primary.setOnClickListener {
            submitPrimaryForm()
        }

        btn_passkey.setOnClickListener {
            startPasskeyLogin()
        }

        btn_reset_password.setOnClickListener {
            startActivity(parseIntent(this, MODE_RESET_PASSWORD))
        }

        btn_signup.setOnClickListener {
            startActivity(parseIntent(this, MODE_SIGNUP))
        }

        btn_web_login.setOnClickListener {
            openWebFallback()
        }
    }

    private fun updateRegSourceSpinner(sources: List<Pair<String, String>>) {
        regSources = sources
        val labels = sources.map { it.second }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner_reg_source.adapter = adapter
    }

    private fun currentRefererPath(): String = when (mode) {
        MODE_RESET_PASSWORD -> "/reset_password"
        MODE_SIGNUP -> "/signup"
        else -> "/login"
    }

    private fun loadFormAndCaptcha(clearStatus: Boolean = false) {
        if (clearStatus) showStatusBanner(null)
        setCaptchaLoading(true)
        subscribe(
            key = KEY_LOAD_FORM,
            onError = {
                setCaptchaLoading(false, failed = true)
                showStatusBanner("加载页面失败，请检查网络连接后点击验证码或右上角刷新重试。")
            }
        ) {
            authSession.reset()
            val state = when (mode) {
                MODE_RESET_PASSWORD -> authSession.fetchResetPasswordPage()
                MODE_SIGNUP -> authSession.fetchSignupPage()
                else -> authSession.fetchLoginPage()
            }
            formState = state
            if (mode == MODE_SIGNUP) {
                updateRegSourceSpinner(state.regSources)
            }
            if (state.isCloudflareChallenge) {
                setCaptchaLoading(false, failed = true)
                showStatusBanner("当前触发了安全人机验证，请点击下方「切换网页登录」完成验证。")
                return@subscribe
            }
            val bitmap = authSession.fetchCaptchaBitmap(currentRefererPath())
            if (bitmap != null) {
                image_captcha.setImageBitmap(bitmap)
                setCaptchaLoading(false, failed = false)
            } else {
                setCaptchaLoading(false, failed = true)
            }
        }
    }

    private fun refreshCaptchaOnly() {
        if (formState.formhash.isEmpty()) {
            loadFormAndCaptcha()
            return
        }
        setCaptchaLoading(true)
        subscribe(
            key = KEY_CAPTCHA,
            onError = {
                setCaptchaLoading(false, failed = true)
            }
        ) {
            val bitmap = authSession.fetchCaptchaBitmap(currentRefererPath())
            if (bitmap != null) {
                image_captcha.setImageBitmap(bitmap)
                setCaptchaLoading(false, failed = false)
            } else {
                setCaptchaLoading(false, failed = true)
            }
        }
    }

    private fun setCaptchaLoading(loading: Boolean, failed: Boolean = false) {
        progress_captcha.visibility = if (loading) View.VISIBLE else View.GONE
        text_captcha_retry.visibility = if (!loading && failed) View.VISIBLE else View.GONE
        image_captcha.visibility = if (!loading && !failed) View.VISIBLE else View.INVISIBLE
    }

    private fun showStatusBanner(message: String?) {
        if (message.isNullOrBlank()) {
            login_status_banner.visibility = View.GONE
            login_status_banner.text = ""
        } else {
            login_status_banner.text = message
            login_status_banner.visibility = View.VISIBLE
        }
    }

    private fun setSubmitLoading(loading: Boolean) {
        isSubmitting = loading
        btn_primary.isEnabled = !loading && !isPasskeyRunning
        btn_passkey.isEnabled = !loading && !isPasskeyRunning
        btn_primary_text.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        progress_submit.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun setPasskeyLoading(loading: Boolean, statusText: String? = null) {
        isPasskeyRunning = loading
        btn_primary.isEnabled = !loading && !isSubmitting
        btn_passkey.isEnabled = !loading && !isSubmitting
        progress_passkey.visibility = if (loading) View.VISIBLE else View.GONE
        icon_passkey.visibility = if (loading) View.GONE else View.VISIBLE
        btn_passkey_text.text = statusText ?: getString(R.string.login_passkey)
    }

    private fun submitPrimaryForm() {
        if (isSubmitting || isPasskeyRunning) return
        when (mode) {
            MODE_RESET_PASSWORD -> submitResetPassword()
            MODE_SIGNUP -> submitSignup()
            else -> submitPasswordLogin()
        }
    }

    private fun submitPasswordLogin() {
        val email = input_email.text?.toString()?.trim().orEmpty()
        val password = input_password.text?.toString().orEmpty()
        val captcha = input_captcha.text?.toString()?.trim().orEmpty()
        val dontRemember = checkbox_dont_remember.isChecked

        when {
            email.isEmpty() -> {
                showStatusBanner("请输入 Email 地址")
                input_email.requestFocus()
                return
            }
            password.isEmpty() -> {
                showStatusBanner("请输入密码")
                input_password.requestFocus()
                return
            }
            captcha.isEmpty() -> {
                showStatusBanner("请输入验证码")
                input_captcha.requestFocus()
                return
            }
            formState.formhash.isEmpty() -> {
                showStatusBanner("登录令牌尚未就绪，正在重新加载…")
                loadFormAndCaptcha()
                return
            }
        }

        showStatusBanner(null)
        setSubmitLoading(true)
        subscribe(
            key = KEY_SUBMIT,
            onError = { e ->
                setSubmitLoading(false)
                showStatusBanner("网络请求失败：${e.message ?: "请稍后重试"}")
                refreshCaptchaOnly()
            }
        ) {
            val outcome = authSession.submitPasswordLogin(
                formhash = formState.formhash,
                referer = formState.referer,
                dreferer = formState.dreferer,
                email = email,
                password = password,
                captcha = captcha,
                dontRemember = dontRemember
            )
            setSubmitLoading(false)
            if (outcome.success) {
                authSession.commitCookiesToWebView()
                finishAuthSuccess()
            } else {
                showStatusBanner(outcome.message)
                input_captcha.setText("")
                if (outcome.requiresWebFallback) {
                    offerWebFallbackDialog(outcome.message)
                } else {
                    loadFormAndCaptcha()
                }
            }
        }
    }

    private fun submitResetPassword() {
        val email = input_email.text?.toString()?.trim().orEmpty()
        val captcha = input_captcha.text?.toString()?.trim().orEmpty()
        when {
            email.isEmpty() -> {
                showStatusBanner("请输入注册时使用的 Email 地址")
                input_email.requestFocus()
                return
            }
            captcha.isEmpty() -> {
                showStatusBanner("请输入验证码")
                input_captcha.requestFocus()
                return
            }
            formState.formhash.isEmpty() -> {
                showStatusBanner("页面令牌尚未就绪，正在重新加载…")
                loadFormAndCaptcha()
                return
            }
        }

        showStatusBanner(null)
        setSubmitLoading(true)
        subscribe(
            key = KEY_SUBMIT,
            onError = { e ->
                setSubmitLoading(false)
                showStatusBanner("网络请求失败：${e.message ?: "请稍后重试"}")
                refreshCaptchaOnly()
            }
        ) {
            val outcome = authSession.submitResetPassword(
                formhash = formState.formhash,
                email = email,
                captcha = captcha
            )
            setSubmitLoading(false)
            if (outcome.success) {
                AlertDialog.Builder(this@LoginActivity)
                    .setTitle(outcome.title.ifEmpty { "密码重置邮件已发送" })
                    .setMessage(outcome.message)
                    .setPositiveButton("返回登录") { _, _ -> finish() }
                    .show()
            } else {
                showStatusBanner(outcome.message)
                input_captcha.setText("")
                if (outcome.requiresWebFallback) {
                    offerWebFallbackDialog(outcome.message)
                } else {
                    loadFormAndCaptcha()
                }
            }
        }
    }

    private fun submitSignup() {
        val email = input_email.text?.toString()?.trim().orEmpty()
        val password = input_password.text?.toString().orEmpty()
        val password2 = input_password2.text?.toString().orEmpty()
        val nickname = input_nickname.text?.toString()?.trim().orEmpty()
        val guideline = input_guideline.text?.toString()?.trim().orEmpty()
        val captcha = input_captcha.text?.toString()?.trim().orEmpty()
        val selectedPos = spinner_reg_source.selectedItemPosition.coerceIn(0, (regSources.size - 1).coerceAtLeast(0))
        val regSource = regSources.getOrNull(selectedPos)?.first ?: "1"

        when {
            email.isEmpty() -> {
                showStatusBanner("请输入 Email 地址")
                input_email.requestFocus()
                return
            }
            password.isEmpty() -> {
                showStatusBanner("请设置密码")
                input_password.requestFocus()
                return
            }
            password != password2 -> {
                showStatusBanner("两次输入的密码不一致")
                input_password2.requestFocus()
                return
            }
            nickname.isEmpty() -> {
                showStatusBanner("请设置昵称")
                input_nickname.requestFocus()
                return
            }
            guideline != "不提供" -> {
                showStatusBanner("请先在社区须知输入框填写「不提供」")
                input_guideline.requestFocus()
                return
            }
            captcha.isEmpty() -> {
                showStatusBanner("请输入验证码")
                input_captcha.requestFocus()
                return
            }
            formState.formhash.isEmpty() -> {
                showStatusBanner("页面令牌尚未就绪，正在重新加载…")
                loadFormAndCaptcha()
                return
            }
        }

        showStatusBanner(null)
        setSubmitLoading(true)
        subscribe(
            key = KEY_SUBMIT,
            onError = { e ->
                setSubmitLoading(false)
                showStatusBanner("网络请求失败：${e.message ?: "请稍后重试"}")
                refreshCaptchaOnly()
            }
        ) {
            val outcome = authSession.submitSignup(
                formhash = formState.formhash,
                referer = formState.referer,
                email = email,
                password = password,
                password2 = password2,
                nickname = nickname,
                regSource = regSource,
                captcha = captcha,
                guideline = guideline
            )
            setSubmitLoading(false)
            if (outcome.success) {
                AlertDialog.Builder(this@LoginActivity)
                    .setTitle(outcome.title.ifEmpty { "注册请求已提交" })
                    .setMessage(outcome.message)
                    .setPositiveButton("返回登录") { _, _ -> finish() }
                    .show()
            } else {
                showStatusBanner(outcome.message)
                input_captcha.setText("")
                if (outcome.requiresWebFallback) {
                    offerWebFallbackDialog(outcome.message)
                } else {
                    loadFormAndCaptcha()
                }
            }
        }
    }

    private fun startPasskeyLogin() {
        if (isSubmitting || isPasskeyRunning) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !PasskeyPlatform.isAvailable(this)) {
            AlertDialog.Builder(this)
                .setTitle("当前设备不支持原生 Passkey")
                .setMessage("Android 系统原生凭据管理器（CredentialManager）需要 Android 14 及以上版本。你可以直接使用邮箱密码登录，或尝试切换网页登录。")
                .setPositiveButton("网页登录") { _, _ -> openWebFallback() }
                .setNegativeButton(R.string.ok, null)
                .show()
            return
        }

        val dontRemember = checkbox_dont_remember.isChecked
        showStatusBanner(null)
        setPasskeyLoading(true, "正在请求 Passkey 挑战…")
        val passkeySession = BangumiAuthSession()

        subscribe(
            key = KEY_PASSKEY,
            onError = { e ->
                setPasskeyLoading(false)
                showStatusBanner("Passkey 登录失败：${e.message ?: "请稍后重试"}")
            }
        ) {
            val optionsOutcome = passkeySession.fetchPasskeyLoginOptions(dontRemember)
            if (!optionsOutcome.ok) {
                setPasskeyLoading(false)
                showStatusBanner(optionsOutcome.error)
                return@subscribe
            }

            val protocolRequest = try {
                PasskeyProtocol.parseRequestOptions(optionsOutcome.optionsJson)
            } catch (e: Exception) {
                setPasskeyLoading(false)
                showStatusBanner("Passkey 挑战参数校验失败，请重试。")
                return@subscribe
            }

            setPasskeyLoading(true, "等待系统验证 Passkey…")
            val cancellation = CancellationSignal()
            passkeyCancellation = cancellation
            val assertionResult = awaitPasskeyAssertion(protocolRequest, cancellation)
            passkeyCancellation = null

            when (assertionResult) {
                is AssertionResult.Cancelled -> {
                    setPasskeyLoading(false)
                    Toast.makeText(this@LoginActivity, "已取消 Passkey 登录", Toast.LENGTH_SHORT).show()
                }
                is AssertionResult.Failure -> {
                    setPasskeyLoading(false)
                    handlePasskeyPlatformError(assertionResult.code, assertionResult.detail)
                }
                is AssertionResult.Success -> {
                    val normalizedCredential = try {
                        PasskeyProtocol.validateAssertionResponse(
                            assertionJson = assertionResult.json,
                            request = protocolRequest,
                            packageName = packageName
                        )
                    } catch (e: Exception) {
                        setPasskeyLoading(false)
                        showStatusBanner("Passkey 返回的凭据校验失败，请确认密码管理器已正确授权。")
                        return@subscribe
                    }

                    setPasskeyLoading(true, "正在向 Bangumi 验签…")
                    val verifyOutcome = passkeySession.verifyPasskeyLogin(
                        formhash = optionsOutcome.formhash,
                        cookietime = optionsOutcome.cookietime,
                        challenge = protocolRequest.challenge,
                        credential = normalizedCredential
                    )
                    setPasskeyLoading(false)
                    if (verifyOutcome.success) {
                        passkeySession.commitCookiesToWebView()
                        finishAuthSuccess()
                    } else {
                        showStatusBanner(verifyOutcome.message)
                    }
                }
            }
        }
    }

    private sealed class AssertionResult {
        data class Success(val json: String) : AssertionResult()
        object Cancelled : AssertionResult()
        data class Failure(val code: PasskeyPlatform.ErrorCode, val detail: String) : AssertionResult()
    }

    private suspend fun awaitPasskeyAssertion(
        request: PasskeyProtocol.Request,
        cancellation: CancellationSignal
    ): AssertionResult = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancellation.cancel() }
        PasskeyPlatform.getAssertion(
            activity = this@LoginActivity,
            request = request,
            cancellationSignal = cancellation,
            callback = object : PasskeyPlatform.Callback {
                override fun onSuccess(authenticationResponseJson: String) {
                    if (cont.isActive) cont.resume(AssertionResult.Success(authenticationResponseJson))
                }

                override fun onFailure(code: PasskeyPlatform.ErrorCode, detail: String) {
                    if (!cont.isActive) return
                    if (code == PasskeyPlatform.ErrorCode.CANCELLED) {
                        cont.resume(AssertionResult.Cancelled)
                    } else {
                        cont.resume(AssertionResult.Failure(code, detail))
                    }
                }
            }
        )
    }

    private fun handlePasskeyPlatformError(code: PasskeyPlatform.ErrorCode, detail: String) {
        val message = when (code) {
            PasskeyPlatform.ErrorCode.NO_CREDENTIAL ->
                "未找到可用的 bgm.tv Passkey。\n\n请确认：\n1. 已在系统设置中开启支持自定义特权应用的密码管理器（如 Bitwarden / KeePassDX）；\n2. 已在 bgm.tv 账号设置中绑定 Passkey 并保存到该密码管理器。"
            PasskeyPlatform.ErrorCode.PROVIDER_ERROR ->
                "密码管理器拒绝了本次 Passkey 请求。\n\n由于 bgm.tv 未配置官方 Asset Links，Bitwarden 首次使用需点击「信任」，KeePassDX 等管理器需将本应用包名与证书 SHA-256 加入特权应用列表。"
            PasskeyPlatform.ErrorCode.INVALID_RESPONSE ->
                "密码管理器返回的 Passkey 数据格式无效，请重试或改用邮箱密码登录。"
            PasskeyPlatform.ErrorCode.UNSUPPORTED ->
                "当前系统或凭据提供方不支持 Passkey 登录。"
            else ->
                "Passkey 登录失败${if (detail.isNotBlank()) "（$detail）" else ""}，可重试或改用邮箱密码登录。"
        }
        showStatusBanner(message.substringBefore("\n"))
        AlertDialog.Builder(this)
            .setTitle("Passkey 登录提示")
            .setMessage(message)
            .setPositiveButton("查看配置说明") { _, _ -> showPasskeyHelpDialog() }
            .setNeutralButton("网页登录") { _, _ -> openWebFallback() }
            .setNegativeButton(R.string.ok, null)
            .show()
    }

    private fun showPasskeyHelpDialog() {
        val sha256 = PasskeyPlatform.getSigningCertSha256(this).ifEmpty { "获取失败" }
        val infoText = buildString {
            append("Bangumi 主站尚未配置 Android Asset Links，因此第三方客户端通过系统 CredentialManager 使用 Passkey 时，需要密码管理器允许委派域名（https://bgm.tv）：\n\n")
            append("• 推荐密码管理器：Bitwarden（首次弹出时点「信任」即可）、KeePassDX 等支持自定义特权应用的管理器。\n")
            append("• 先在浏览器登录 bgm.tv -> 账号设置 -> Passkey 添加通行密钥。\n\n")
            append("本应用包名：\n").append(packageName).append("\n\n")
            append("固定签名 SHA-256：\n").append(sha256)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.login_passkey_help)
            .setMessage(infoText)
            .setPositiveButton("复制签名指纹") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Bangumi SHA-256", sha256))
                Toast.makeText(this, "已复制证书 SHA-256 指纹", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.ok, null)
            .show()
    }

    private fun offerWebFallbackDialog(message: String) {
        AlertDialog.Builder(this)
            .setTitle("需要网页验证")
            .setMessage(message)
            .setPositiveButton("切换网页登录") { _, _ -> openWebFallback() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openWebFallback() {
        when (mode) {
            MODE_RESET_PASSWORD -> WebActivity.startActivity(this, "${Bangumi.SERVER}/reset_password")
            MODE_SIGNUP -> WebActivity.startActivity(this, "${Bangumi.SERVER}/signup")
            else -> WebActivity.startActivityForWebAuth(this, REQUEST_WEB_AUTH)
        }
    }

    private fun finishAuthSuccess() {
        if (forAuthResult) {
            setResult(Activity.RESULT_OK, Intent())
            Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        subscribe(
            key = KEY_SYNC_USER,
            onError = {
                setResult(Activity.RESULT_OK, Intent())
                Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show()
                finish()
            }
        ) {
            Bangumi.getCollectionSax({ user ->
                UserModel.updateUser(user)
                UserModel.switchToUser(user)
            }, {})
            setResult(Activity.RESULT_OK, Intent())
            Toast.makeText(this@LoginActivity, "登录成功", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_MODE = "login_mode"
        const val EXTRA_FOR_AUTH_RESULT = "for_auth_result"

        const val MODE_LOGIN = "login"
        const val MODE_RESET_PASSWORD = "reset_password"
        const val MODE_SIGNUP = "signup"

        private const val REQUEST_WEB_AUTH = 101
        private const val KEY_LOAD_FORM = "login_load_form"
        private const val KEY_CAPTCHA = "login_captcha"
        private const val KEY_SUBMIT = "login_submit"
        private const val KEY_PASSKEY = "login_passkey"
        private const val KEY_SYNC_USER = "login_sync_user"

        fun parseIntent(context: Context, mode: String = MODE_LOGIN, forAuthResult: Boolean = false): Intent {
            return Intent(context, LoginActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_FOR_AUTH_RESULT, forAuthResult)
            }
        }

        fun startActivityForAuth(activity: Activity, requestCode: Int = WebActivity.REQUEST_AUTH) {
            activity.startActivityForResult(parseIntent(activity, MODE_LOGIN, forAuthResult = true), requestCode)
        }
    }
}
