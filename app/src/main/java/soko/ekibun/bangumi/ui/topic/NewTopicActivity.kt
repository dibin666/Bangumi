package soko.ekibun.bangumi.ui.topic

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Filter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.GridLayoutManager
import kotlinx.android.synthetic.main.activity_new_topic.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.NewTopicApi
import soko.ekibun.bangumi.api.bangumi.bean.Topic
import soko.ekibun.bangumi.ui.login.LoginActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 原生添加新讨论页面（MD1 风格）
 * 支持：超展开选小组/条目发帖 (/rakuen/new_topic，含下拉选择与自动补全)、
 * 小组发帖 (/group/{id}/new_topic)、条目讨论版发帖 (/subject/{id}/new_topic)
 */
class NewTopicActivity : BaseFragmentActivity(R.layout.activity_new_topic) {
    private val mode by lazy { intent.getStringExtra(EXTRA_MODE) ?: MODE_RAKUEN }
    private val presetTargetId by lazy { intent.getStringExtra(EXTRA_TARGET_ID).orEmpty() }
    private val presetTargetName by lazy { intent.getStringExtra(EXTRA_TARGET_NAME).orEmpty() }

    private var formData = NewTopicApi.FormData()
    private var discoverGroups: List<NewTopicApi.TargetOption> = emptyList()
    private var remoteSuggestions: List<NewTopicApi.TargetOption> = emptyList()
    private var selectedTarget: NewTopicApi.TargetOption? = null
    private var suppressTextWatcher = false
    private var suppressNextFocusDropdown = false
    private var pendingOpenDropdownAfterLoad = false
    private var lastDropdownDismissTime = 0L
    private var isSubmitting = false

    private val suggestHandler = Handler(Looper.getMainLooper())
    private var pendingSearchRunnable: Runnable? = null
    private lateinit var targetAdapter: TargetSuggestAdapter

    private val sourcePageUrl: String
        get() = when (mode) {
            MODE_GROUP -> "${Bangumi.SERVER}/group/$presetTargetId/new_topic"
            MODE_SUBJECT -> "${Bangumi.SERVER}/subject/$presetTargetId/new_topic"
            else -> "${Bangumi.SERVER}/rakuen/new_topic"
        }

    override fun onViewCreated(view: View) {
        title = getString(R.string.new_topic_title)
        if (mode != MODE_RAKUEN) {
            group_target_picker.visibility = View.GONE
            if (presetTargetName.isNotEmpty()) {
                collapsibleAppBarHelper.setTitle(getString(R.string.new_topic_title), presetTargetName)
            }
        } else {
            group_target_picker.visibility = View.VISIBLE
        }

        val rootPaddingBottom = new_topic_root.paddingBottom
        view.setOnApplyWindowInsetsListener { _, insets ->
            new_topic_root.setPadding(
                new_topic_root.paddingLeft,
                new_topic_root.paddingTop,
                new_topic_root.paddingRight,
                rootPaddingBottom + insets.systemWindowInsetBottom
            )
            insets
        }

        bindFocusLabelHighlight()
        bindEditorToolbar()
        bindTargetPicker()
        btn_submit_topic.setOnClickListener { submitTopic() }

        loadForm()
    }

    override fun onDestroy() {
        pendingSearchRunnable?.let { suggestHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    override fun shouldInterceptBack(): Boolean {
        return new_topic_emoji_list?.visibility == View.VISIBLE
    }

    override fun handleBackInvoked() {
        if (new_topic_emoji_list?.visibility == View.VISIBLE) {
            new_topic_emoji_list.visibility = View.GONE
            btn_topic_emoji.isSelected = false
            updateBackCallback()
        } else {
            super.handleBackInvoked()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_new_topic, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_new_topic_send -> {
                submitTopic()
                return true
            }
            R.id.action_new_topic_web -> {
                WebActivity.startActivity(this, sourcePageUrl)
                return true
            }
            R.id.action_new_topic_refresh -> {
                loadForm()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == WebActivity.REQUEST_AUTH && resultCode == Activity.RESULT_OK) {
            loadForm()
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun bindFocusLabelHighlight() {
        val accentColor = ResourceUtil.resolveColorAttr(this, R.attr.colorAccent)
        val secondaryColor = ResourceUtil.resolveColorAttr(this, android.R.attr.textColorSecondary)
        input_target_autocomplete.setOnFocusChangeListener { _, hasFocus ->
            label_target.setTextColor(if (hasFocus) accentColor else secondaryColor)
            if (hasFocus) {
                hideEmojiPanel()
                if (suppressNextFocusDropdown) {
                    suppressNextFocusDropdown = false
                } else if (mode == MODE_RAKUEN) {
                    val currentText = input_target_autocomplete.text?.toString().orEmpty()
                    val q = if (selectedTarget != null && currentText == selectedTarget?.name) "" else currentText
                    updateDropdownItems(q, showDropdown = true)
                }
            }
        }
        input_topic_title.setOnFocusChangeListener { _, hasFocus ->
            label_topic_title.setTextColor(if (hasFocus) accentColor else secondaryColor)
            if (hasFocus) hideEmojiPanel()
        }
        input_topic_content.setOnFocusChangeListener { _, hasFocus ->
            label_topic_content.setTextColor(if (hasFocus) accentColor else secondaryColor)
            if (hasFocus) hideEmojiPanel()
        }
    }

    private fun bindTargetPicker() {
        targetAdapter = TargetSuggestAdapter(this)
        input_target_autocomplete.setAdapter(targetAdapter)
        input_target_autocomplete.threshold = 1
        input_target_autocomplete.dropDownVerticalOffset = ResourceUtil.toPixels(2f)
        input_target_autocomplete.setOnDismissListener {
            lastDropdownDismissTime = SystemClock.uptimeMillis()
        }

        input_target_autocomplete.setOnItemClickListener { _, _, position, _ ->
            val picked = targetAdapter.getItem(position) ?: return@setOnItemClickListener
            applySelectedTarget(picked)
            input_target_autocomplete.dismissDropDown()
        }

        input_target_autocomplete.setOnClickListener {
            if (mode == MODE_RAKUEN && !input_target_autocomplete.isPopupShowing) {
                val query = if (selectedTarget != null && input_target_autocomplete.text?.toString() == selectedTarget?.name) {
                    ""
                } else {
                    input_target_autocomplete.text?.toString().orEmpty()
                }
                updateDropdownItems(query, showDropdown = true)
            }
        }

        btn_target_dropdown.setOnClickListener {
            if (mode != MODE_RAKUEN) return@setOnClickListener
            hideEmojiPanel()
            if (input_target_autocomplete.isPopupShowing) {
                input_target_autocomplete.dismissDropDown()
                return@setOnClickListener
            }
            // 若刚刚因点击外部（即本按钮 ACTION_DOWN）关闭了下拉框，则保持关闭状态
            if (SystemClock.uptimeMillis() - lastDropdownDismissTime < 250L) {
                return@setOnClickListener
            }
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(input_target_autocomplete.windowToken, 0)

            val allOptions = NewTopicApi.mergeSuggestions(
                query = "",
                primary = currentPrimaryOptions(),
                secondary = currentSecondaryOptions()
            )
            if (allOptions.isEmpty()) {
                if (selectedTargetType() == NewTopicApi.TYPE_GROUP) {
                    pendingOpenDropdownAfterLoad = true
                    preloadDiscoverGroups()
                    Toast.makeText(this, "正在加载小组列表…", Toast.LENGTH_SHORT).show()
                } else {
                    suppressNextFocusDropdown = true
                    input_target_autocomplete.requestFocus()
                    Toast.makeText(this, "请输入条目关键词搜索自动补全", Toast.LENGTH_SHORT).show()
                }
                return@setOnClickListener
            }
            if (!input_target_autocomplete.hasFocus()) {
                suppressNextFocusDropdown = true
                input_target_autocomplete.requestFocus()
            }
            updateDropdownItems("", showDropdown = true)
        }

        btn_target_clear.setOnClickListener {
            selectedTarget = null
            remoteSuggestions = emptyList()
            suppressTextWatcher = true
            input_target_autocomplete.setText("", false)
            suppressTextWatcher = false
            btn_target_clear.visibility = View.GONE
            updateTargetHelperText()
            if (!input_target_autocomplete.hasFocus()) {
                suppressNextFocusDropdown = true
                input_target_autocomplete.requestFocus()
            }
            updateDropdownItems("", showDropdown = true)
        }

        input_target_autocomplete.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressTextWatcher) return
                val text = s?.toString().orEmpty()
                btn_target_clear.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
                if (selectedTarget != null && text.trim() != selectedTarget?.name) {
                    selectedTarget = null
                }
                updateTargetHelperText()
                updateDropdownItems(text, showDropdown = input_target_autocomplete.hasFocus())
                scheduleRemoteAutocomplete(text.trim())
            }
        })

        radio_target_type.setOnCheckedChangeListener { _, _ ->
            selectedTarget = null
            remoteSuggestions = emptyList()
            pendingOpenDropdownAfterLoad = false
            pendingSearchRunnable?.let { suggestHandler.removeCallbacks(it) }
            cancel { it == KEY_AUTOCOMPLETE }
            progress_target?.visibility = View.GONE
            suppressTextWatcher = true
            input_target_autocomplete.setText("", false)
            suppressTextWatcher = false
            btn_target_clear.visibility = View.GONE
            refreshTargetInputHint()
            updateTargetHelperText()
            updateDropdownItems("", showDropdown = false)
        }

        refreshTargetInputHint()
        updateTargetHelperText()
    }

    private fun applySelectedTarget(option: NewTopicApi.TargetOption) {
        selectedTarget = option
        suppressTextWatcher = true
        input_target_autocomplete.setText(option.name, false)
        input_target_autocomplete.setSelection(option.name.length)
        suppressTextWatcher = false
        btn_target_clear.visibility = View.VISIBLE
        updateTargetHelperText()
    }

    private fun refreshTargetInputHint() {
        val type = selectedTargetType()
        input_target_autocomplete.setHint(
            if (type == NewTopicApi.TYPE_SUBJECT) R.string.new_topic_target_subject_autocomplete_hint
            else R.string.new_topic_target_group_autocomplete_hint
        )
    }

    private fun updateTargetHelperText() {
        val type = selectedTargetType()
        val picked = selectedTarget
        if (picked != null && picked.type == type) {
            text_target_selected.text = getString(R.string.new_topic_target_selected_fmt, picked.name, picked.metaLabel)
            return
        }
        val count = if (type == NewTopicApi.TYPE_SUBJECT) formData.subjects.size else formData.groups.size
        text_target_selected.text = when {
            type == NewTopicApi.TYPE_SUBJECT && count > 0 ->
                getString(R.string.new_topic_target_subject_ready_fmt, count)
            type == NewTopicApi.TYPE_GROUP && count > 0 ->
                getString(R.string.new_topic_target_group_ready_fmt, count)
            type == NewTopicApi.TYPE_SUBJECT ->
                getString(R.string.new_topic_target_subject_helper)
            else ->
                getString(R.string.new_topic_target_group_helper)
        }
    }

    private fun currentPrimaryOptions(): List<NewTopicApi.TargetOption> {
        return if (selectedTargetType() == NewTopicApi.TYPE_SUBJECT) formData.subjects else formData.groups
    }

    private fun currentSecondaryOptions(): List<NewTopicApi.TargetOption> {
        return if (selectedTargetType() == NewTopicApi.TYPE_GROUP) discoverGroups else emptyList()
    }

    private fun updateDropdownItems(query: String, showDropdown: Boolean) {
        val merged = NewTopicApi.mergeSuggestions(
            query = query,
            primary = currentPrimaryOptions(),
            secondary = currentSecondaryOptions(),
            remote = if (query.isNotBlank()) remoteSuggestions.filter { it.type == selectedTargetType() } else emptyList()
        )
        targetAdapter.submitList(merged)
        if (showDropdown && merged.isNotEmpty() && !isFinishing) {
            input_target_autocomplete.post {
                if (!isFinishing && input_target_autocomplete.windowToken != null && targetAdapter.count > 0) {
                    input_target_autocomplete.showDropDown()
                }
            }
        } else if (merged.isEmpty()) {
            input_target_autocomplete.dismissDropDown()
        }
    }

    private fun scheduleRemoteAutocomplete(query: String) {
        pendingSearchRunnable?.let { suggestHandler.removeCallbacks(it) }
        cancel { it == KEY_AUTOCOMPLETE }
        if (query.isEmpty()) {
            remoteSuggestions = emptyList()
            progress_target?.visibility = View.GONE
            return
        }
        val type = selectedTargetType()
        val runnable = Runnable {
            if (isFinishing) return@Runnable
            progress_target?.visibility = View.VISIBLE
            subscribe(
                key = KEY_AUTOCOMPLETE,
                onError = {
                    progress_target?.visibility = View.GONE
                }
            ) {
                val results = if (type == NewTopicApi.TYPE_SUBJECT) {
                    NewTopicApi.searchSubjectSuggestions(query)
                } else {
                    if (discoverGroups.isEmpty()) {
                        discoverGroups = NewTopicApi.fetchDiscoverGroups()
                    }
                    val localMatches = NewTopicApi.mergeSuggestions(query, formData.groups, discoverGroups)
                    if (localMatches.any { it.id.equals(query, ignoreCase = true) || it.name.equals(query, ignoreCase = true) }) {
                        emptyList()
                    } else {
                        listOfNotNull(NewTopicApi.lookupGroupBySlug(query))
                    }
                }
                progress_target?.visibility = View.GONE
                if (selectedTargetType() != type) return@subscribe
                if (input_target_autocomplete.text?.toString()?.trim() != query) return@subscribe
                remoteSuggestions = results
                updateDropdownItems(query, showDropdown = input_target_autocomplete.hasFocus())
            }
        }
        pendingSearchRunnable = runnable
        suggestHandler.postDelayed(runnable, 300L)
    }

    private fun bindEditorToolbar() {
        val emojiAdapter = EmojiAdapter(ReplyDialog.emojiList)
        emojiAdapter.setOnItemChildClickListener { _, _, position ->
            val code = ReplyDialog.emojiList.getOrNull(position)?.first ?: return@setOnItemChildClickListener
            val start = input_topic_content.selectionStart.coerceAtLeast(0)
            val end = input_topic_content.selectionEnd.coerceAtLeast(0)
            input_topic_content.editableText.replace(minOf(start, end), maxOf(start, end), code)
        }
        new_topic_emoji_list.layoutManager = GridLayoutManager(this, 7)
        new_topic_emoji_list.adapter = emojiAdapter

        btn_topic_emoji.setOnClickListener {
            val show = new_topic_emoji_list.visibility != View.VISIBLE
            if (show) {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(input_topic_content.windowToken, 0)
                new_topic_emoji_list.visibility = View.VISIBLE
            } else {
                new_topic_emoji_list.visibility = View.GONE
            }
            btn_topic_emoji.isSelected = show
            updateBackCallback()
        }

        btn_topic_format.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.list_format, popup.menu)
            popup.setOnMenuItemClickListener { item ->
                val tag = when (item.itemId) {
                    R.id.format_bold -> "b"
                    R.id.format_italic -> "i"
                    R.id.format_strike -> "s"
                    R.id.format_underline -> "u"
                    R.id.format_mask -> "mask"
                    else -> return@setOnMenuItemClickListener false
                }
                wrapSelectionWithBbcode(tag)
                true
            }
            popup.show()
        }
    }

    private fun hideEmojiPanel() {
        if (new_topic_emoji_list.visibility == View.VISIBLE) {
            new_topic_emoji_list.visibility = View.GONE
            btn_topic_emoji.isSelected = false
            updateBackCallback()
        }
    }

    private fun wrapSelectionWithBbcode(tag: String) {
        val editable = input_topic_content.editableText ?: return
        val start = input_topic_content.selectionStart.coerceAtLeast(0)
        val end = input_topic_content.selectionEnd.coerceAtLeast(0)
        val lo = minOf(start, end)
        val hi = maxOf(start, end)
        editable.insert(hi, "[/$tag]")
        editable.insert(lo, "[$tag]")
        input_topic_content.setSelection(hi + tag.length + 2)
    }

    private fun selectedTargetType(): String {
        return when (mode) {
            MODE_GROUP -> NewTopicApi.TYPE_GROUP
            MODE_SUBJECT -> NewTopicApi.TYPE_SUBJECT
            else -> if (radio_target_subject.isChecked) NewTopicApi.TYPE_SUBJECT else NewTopicApi.TYPE_GROUP
        }
    }

    private fun showStatusBanner(msg: String?) {
        if (msg.isNullOrBlank()) {
            new_topic_status_banner.visibility = View.GONE
            new_topic_status_banner.text = ""
        } else {
            new_topic_status_banner.text = msg
            new_topic_status_banner.visibility = View.VISIBLE
        }
    }

    private fun setSubmitting(loading: Boolean) {
        isSubmitting = loading
        btn_submit_topic.isEnabled = !loading
        btn_submit_topic_text.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        progress_submit_topic.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun loadForm() {
        showStatusBanner(null)
        progress_target?.visibility = View.VISIBLE
        subscribe(
            key = KEY_LOAD,
            onError = {
                progress_target?.visibility = View.GONE
                showStatusBanner("加载发帖页面失败，请检查网络或点击右上角刷新重试。")
                if (mode == MODE_RAKUEN) {
                    updateTargetHelperText()
                    updateDropdownItems(input_target_autocomplete.text?.toString().orEmpty(), showDropdown = false)
                }
            }
        ) {
            val data = when (mode) {
                MODE_GROUP -> NewTopicApi.fetchTargetForm(NewTopicApi.TYPE_GROUP, presetTargetId)
                MODE_SUBJECT -> NewTopicApi.fetchTargetForm(NewTopicApi.TYPE_SUBJECT, presetTargetId)
                else -> NewTopicApi.fetchRakuenForm()
            }
            progress_target?.visibility = View.GONE
            formData = data
            if (data.needLogin) {
                showStatusBanner(data.errorMessage.ifEmpty { "请先登录后再发布新讨论" })
                AlertDialog.Builder(this@NewTopicActivity)
                    .setTitle(R.string.login)
                    .setMessage(data.errorMessage.ifEmpty { "发布新讨论需要先登录 Bangumi 账号。" })
                    .setPositiveButton(R.string.login) { _, _ ->
                        LoginActivity.startActivityForAuth(this@NewTopicActivity, WebActivity.REQUEST_AUTH)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
                return@subscribe
            }
            if (data.errorMessage.isNotEmpty()) {
                showStatusBanner(data.errorMessage)
            }
            if (mode == MODE_RAKUEN) {
                if (data.groups.isEmpty() && data.subjects.isNotEmpty()) {
                    radio_target_subject.isChecked = true
                }
                refreshTargetInputHint()
                updateTargetHelperText()
                val shouldOpen = pendingOpenDropdownAfterLoad
                if (shouldOpen && currentPrimaryOptions().isNotEmpty()) {
                    pendingOpenDropdownAfterLoad = false
                }
                updateDropdownItems(
                    if (shouldOpen) "" else input_target_autocomplete.text?.toString().orEmpty(),
                    showDropdown = shouldOpen && currentPrimaryOptions().isNotEmpty()
                )
                preloadDiscoverGroups()
            } else if (data.pageTitle.isNotEmpty()) {
                collapsibleAppBarHelper.setTitle(getString(R.string.new_topic_title), data.pageTitle)
            }
        }
    }

    private fun preloadDiscoverGroups() {
        if (discoverGroups.isNotEmpty()) {
            if (pendingOpenDropdownAfterLoad && selectedTargetType() == NewTopicApi.TYPE_GROUP) {
                pendingOpenDropdownAfterLoad = false
                updateDropdownItems("", showDropdown = true)
            }
            return
        }
        subscribe(key = KEY_DISCOVER_GROUPS, onError = {
            pendingOpenDropdownAfterLoad = false
        }) {
            discoverGroups = NewTopicApi.fetchDiscoverGroups()
            if (selectedTargetType() == NewTopicApi.TYPE_GROUP) {
                val shouldOpen = pendingOpenDropdownAfterLoad || input_target_autocomplete.isPopupShowing
                pendingOpenDropdownAfterLoad = false
                updateDropdownItems(
                    if (shouldOpen && !input_target_autocomplete.isPopupShowing) "" else input_target_autocomplete.text?.toString().orEmpty(),
                    showDropdown = shouldOpen
                )
            }
        }
    }

    private fun submitTopic() {
        if (isSubmitting) return
        val type = selectedTargetType()
        val allCandidates = currentPrimaryOptions() + currentSecondaryOptions() + remoteSuggestions
        val targetId = when (mode) {
            MODE_GROUP, MODE_SUBJECT -> presetTargetId
            else -> NewTopicApi.resolveTargetId(
                rawInput = input_target_autocomplete.text?.toString().orEmpty(),
                type = type,
                selected = selectedTarget,
                candidates = allCandidates
            )
        }
        val topicTitle = input_topic_title.text?.toString()?.trim().orEmpty()
        val topicContent = input_topic_content.text?.toString()?.trim().orEmpty()

        when {
            targetId.isEmpty() -> {
                showStatusBanner(if (type == NewTopicApi.TYPE_SUBJECT) "请选择或搜索目标条目" else "请选择或输入目标小组")
                input_target_autocomplete.requestFocus()
                return
            }
            topicTitle.isEmpty() -> {
                showStatusBanner("请输入讨论标题")
                input_topic_title.requestFocus()
                return
            }
            topicContent.isEmpty() -> {
                showStatusBanner("请输入讨论内容")
                input_topic_content.requestFocus()
                return
            }
        }

        showStatusBanner(null)
        setSubmitting(true)
        subscribe(
            key = KEY_SUBMIT,
            onError = { e ->
                setSubmitting(false)
                showStatusBanner("发布失败：${e.message ?: "请稍后重试"}")
            }
        ) {
            val result = NewTopicApi.createTopic(
                type = type,
                targetId = targetId,
                title = topicTitle,
                content = topicContent,
                formhash = formData.formhash,
                submitValue = formData.submitValue,
                refererUrl = sourcePageUrl
            )
            setSubmitting(false)
            when {
                result.success -> {
                    Toast.makeText(this@NewTopicActivity, R.string.new_topic_posted, Toast.LENGTH_SHORT).show()
                    if (result.topicId > 0) {
                        TopicActivity.startActivity(this@NewTopicActivity, Topic(result.topicModel, result.topicId))
                    }
                    setResult(Activity.RESULT_OK)
                    finish()
                }
                result.needLogin -> {
                    showStatusBanner(result.message)
                    LoginActivity.startActivityForAuth(this@NewTopicActivity, WebActivity.REQUEST_AUTH)
                }
                result.requiresWebFallback -> {
                    showStatusBanner(result.message)
                    AlertDialog.Builder(this@NewTopicActivity)
                        .setTitle("需要网页验证")
                        .setMessage(result.message)
                        .setPositiveButton(R.string.new_topic_open_web) { _, _ ->
                            WebActivity.startActivity(this@NewTopicActivity, sourcePageUrl)
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
                else -> {
                    showStatusBanner(result.message)
                }
            }
        }
    }

    private class TargetSuggestAdapter(context: Context) :
        ArrayAdapter<NewTopicApi.TargetOption>(context, R.layout.item_target_dropdown, ArrayList()) {

        @Volatile
        private var items: List<NewTopicApi.TargetOption> = emptyList()

        fun submitList(newItems: List<NewTopicApi.TargetOption>) {
            if (items == newItems) return
            items = ArrayList(newItems)
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): NewTopicApi.TargetOption? = items.getOrNull(position)

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_target_dropdown, parent, false)
            val item = items.getOrNull(position)
            view.findViewById<TextView>(R.id.dropdown_title).text = item?.name.orEmpty()
            view.findViewById<TextView>(R.id.dropdown_subtitle).text = item?.metaLabel.orEmpty()
            return view
        }

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val snapshot = items
                return FilterResults().apply {
                    values = snapshot
                    count = snapshot.size
                }
            }

            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                notifyDataSetChanged()
            }

            override fun convertResultToString(resultValue: Any?): CharSequence {
                return (resultValue as? NewTopicApi.TargetOption)?.name ?: resultValue?.toString().orEmpty()
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "new_topic_mode"
        const val EXTRA_TARGET_ID = "new_topic_target_id"
        const val EXTRA_TARGET_NAME = "new_topic_target_name"

        const val MODE_RAKUEN = "rakuen"
        const val MODE_GROUP = "group"
        const val MODE_SUBJECT = "subject"

        private const val KEY_LOAD = "new_topic_load"
        private const val KEY_DISCOVER_GROUPS = "new_topic_discover_groups"
        private const val KEY_AUTOCOMPLETE = "new_topic_autocomplete"
        private const val KEY_SUBMIT = "new_topic_submit"

        fun parseIntent(
            context: Context,
            mode: String = MODE_RAKUEN,
            targetId: String = "",
            targetName: String = ""
        ): Intent {
            return Intent(context, NewTopicActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_TARGET_ID, targetId)
                putExtra(EXTRA_TARGET_NAME, targetName)
            }
        }

        fun startRakuen(context: Context) {
            context.startActivity(parseIntent(context, MODE_RAKUEN))
        }

        fun startGroup(context: Context, groupId: String, groupName: String = "") {
            context.startActivity(parseIntent(context, MODE_GROUP, groupId, groupName))
        }

        fun startSubject(context: Context, subjectId: Int, subjectName: String = "") {
            context.startActivity(parseIntent(context, MODE_SUBJECT, subjectId.toString(), subjectName))
        }
    }
}
