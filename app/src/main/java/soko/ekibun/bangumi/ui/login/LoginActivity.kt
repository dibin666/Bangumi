package soko.ekibun.bangumi.ui.login

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import kotlinx.android.synthetic.main.activity_login.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.BangumiAuthSession
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * Bangumi 原生登录 / 重置密码 / 注册页面（MD1 风格）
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
        bindFocusLabelHighlight()
        bindInteractions()
        loadFormAndCaptcha()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_login, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_login_web -> {
                openWebFallback()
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
                login_subtitle.setText(R.string.reset_password_subtitle)
                login_subtitle.visibility = View.VISIBLE
                group_password.visibility = View.GONE
                group_signup_extra.visibility = View.GONE
                checkbox_dont_remember.visibility = View.GONE
                text_reset_tip.visibility = View.VISIBLE
                btn_primary_text.setText(R.string.reset_password_submit)
                divider_actions.visibility = View.VISIBLE
                group_footer_links.visibility = View.GONE
                btn_web_login.text = "在网页中重置密码"
            }
            MODE_SIGNUP -> {
                title = getString(R.string.signup_title)
                login_subtitle.setText(R.string.signup_subtitle)
                login_subtitle.visibility = View.VISIBLE
                label_password.setText(R.string.signup_password_label)
                group_password.visibility = View.VISIBLE
                group_signup_extra.visibility = View.VISIBLE
                checkbox_dont_remember.visibility = View.GONE
                text_reset_tip.visibility = View.GONE
                btn_primary_text.setText(R.string.signup_submit)
                divider_actions.visibility = View.VISIBLE
                group_footer_links.visibility = View.GONE
                btn_web_login.text = "在网页中注册账号"
                updateRegSourceSpinner(BangumiAuthSession.DEFAULT_REG_SOURCES)
            }
            else -> {
                title = getString(R.string.login)
                login_subtitle.visibility = View.GONE
                label_password.setText(R.string.login_password_label)
                group_password.visibility = View.VISIBLE
                group_signup_extra.visibility = View.GONE
                checkbox_dont_remember.visibility = View.VISIBLE
                text_reset_tip.visibility = View.GONE
                btn_primary_text.setText(R.string.login)
                divider_actions.visibility = View.VISIBLE
                group_footer_links.visibility = View.VISIBLE
                btn_web_login.setText(R.string.login_web_fallback_link)
            }
        }
    }

    /**
     * MD1 输入框聚焦高亮：获得焦点时对应标签变为强调色，失去焦点时恢复次要文本色。
     */
    private fun bindFocusLabelHighlight() {
        val accentColor = ResourceUtil.resolveColorAttr(this, R.attr.colorAccent)
        val secondaryColor = ResourceUtil.resolveColorAttr(this, android.R.attr.textColorSecondary)
        val pairs: List<Pair<EditText, TextView>> = listOf(
            input_email to label_email,
            input_password to label_password,
            input_password2 to label_password2,
            input_nickname to label_nickname,
            input_guideline to label_guideline,
            input_captcha to label_captcha
        )
        pairs.forEach { (editText, labelView) ->
            editText.setOnFocusChangeListener { _, hasFocus ->
                labelView.setTextColor(if (hasFocus) accentColor else secondaryColor)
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
                showStatusBanner("当前触发了安全人机验证，请点击下方「网页登录」完成验证。")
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
        btn_primary.isEnabled = !loading
        btn_primary_text.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        progress_submit.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun submitPrimaryForm() {
        if (isSubmitting) return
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
