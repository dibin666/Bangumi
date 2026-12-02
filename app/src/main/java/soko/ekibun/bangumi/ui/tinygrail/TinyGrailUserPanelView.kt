package soko.ekibun.bangumi.ui.tinygrail

import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.android.synthetic.main.content_list_page.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailAuction
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.api.tinygrail.TinyGrailUserAssets
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 可复用的用户小圣杯 MD1 面板
 * 用于 UserActivity (/user/{username}) 的「小圣杯」Tab 以及 TinyGrailActivity 的「我的」Tab
 */
class TinyGrailUserPanelView(
    private val activity: BaseActivity,
    private val usernameProvider: () -> String,
    private val includeSelfPrivateTabs: Boolean = false,
    private val onAssetsLoaded: ((TinyGrailUserAssets?) -> Unit)? = null
) {
    private val categories: List<Pair<String, String>> = if (includeSelfPrivateTabs) {
        listOf(
            CAT_TEMPLES to "我的圣殿",
            CAT_CHARAS to "我的持股",
            CAT_ICOS to "我的 ICO",
            CAT_LINKS to "我的连接",
            CAT_BIDS to "我的买单",
            CAT_ASKS to "我的卖单",
            CAT_AUCTIONS to "我的拍卖",
            CAT_ITEMS to "我的道具",
            CAT_LOGS to "资金日志"
        )
    } else {
        listOf(
            CAT_TEMPLES to "圣殿",
            CAT_CHARAS to "人物持股",
            CAT_ICOS to "ICO",
            CAT_LINKS to "连接"
        )
    }

    private var selectedCategory = CAT_TEMPLES
    private var currentPage = 1
    private var totalPages = 1
    private var userAssets: TinyGrailUserAssets? = null
    private var lastLoadedUsername: String = ""
    private val loadedRows = ArrayList<TinyGrailRow>()

    val rootView: LinearLayout
    val recyclerView: RecyclerView
    private val swipeLayout: FixSwipeRefreshLayout
    private val summaryBar: LinearLayout
    private val summaryText: TextView
    private val redPacketBtn: TextView
    private val redPacketLogBtn: TextView
    private val filterLabel: TextView
    private val adapter: TinyGrailListAdapter

    init {
        fun dp(v: Float) = ResourceUtil.toPixels(v)

        rootView = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 资产摘要 + 红包按钮栏（在 UserActivity 中展示；在 TinyGrailActivity 顶部已有 UserCard 时可精简）
        summaryBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(10f), dp(16f), dp(8f))
            visibility = if (includeSelfPrivateTabs) View.GONE else View.VISIBLE
        }
        summaryText = TextView(activity).apply {
            textSize = 12f
            setTextColor(ResourceUtil.resolveColorAttr(activity, android.R.attr.textColorSecondary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        redPacketBtn = TextView(activity).apply {
            text = "发红包"
            textSize = 11f
            setTextColor(ResourceUtil.resolveColorAttr(activity, R.attr.colorAccent))
            setBackgroundResource(R.drawable.bg_md1_captcha)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(6f)
            layoutParams = lp
            visibility = View.GONE
            setOnClickListener { showSendRedPacketDialog() }
        }
        redPacketLogBtn = TextView(activity).apply {
            text = "红包记录"
            textSize = 11f
            setTextColor(ResourceUtil.resolveColorAttr(activity, android.R.attr.textColorPrimary))
            setBackgroundResource(R.drawable.bg_md1_captcha)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(6f)
            layoutParams = lp
            visibility = View.GONE
            setOnClickListener { showRedPacketLogDialog() }
        }
        summaryBar.addView(summaryText)
        summaryBar.addView(redPacketBtn)
        summaryBar.addView(redPacketLogBtn)
        rootView.addView(summaryBar)

        // 子分类筛选条（与 UserActivity 收藏筛选条保持完全一致的 MD1 风格）
        filterLabel = TextView(activity).apply {
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            setTextColor(ResourceUtil.resolveColorAttr(activity, R.attr.colorAccent))
            ResourceUtil.resolveDrawableRes(activity, android.R.attr.selectableItemBackground)
                .takeIf { it != 0 }?.let { setBackgroundResource(it) }
            setOnClickListener { showCategoryMenu(this) }
        }
        updateFilterLabel()
        rootView.addView(
            filterLabel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val divider = View(activity).apply {
            setBackgroundColor(0x14888888)
        }
        rootView.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)))

        val pageView = LayoutInflater.from(activity).inflate(R.layout.content_list_page, rootView, false)
        swipeLayout = pageView.item_swipe
        recyclerView = pageView.item_list
        recyclerView.layoutManager = LinearLayoutManager(activity)
        adapter = TinyGrailListAdapter(
            onCharacterClick = { c ->
                TinyGrailCharacterDialog.show(activity, c.realCharacterId) {
                    reload(refreshAssets = true)
                }
            },
            onTempleClick = { t ->
                TinyGrailTempleDialog.show(activity, t, onChanged = { reload(refreshAssets = true) })
            },
            onUserClick = { uname ->
                activity.startActivity(UserActivity.parseIntent(activity, uname))
            }
        )
        recyclerView.adapter = adapter
        swipeLayout.setOnRefreshListener { reload(refreshAssets = true) }

        rootView.addView(
            pageView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
    }

    private fun updateFilterLabel() {
        val label = categories.firstOrNull { it.first == selectedCategory }?.second ?: selectedCategory
        filterLabel.text = "$label ▾"
    }

    private fun showCategoryMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        categories.forEachIndexed { idx, (_, title) ->
            popup.menu.add(0, idx, idx, title)
        }
        popup.setOnMenuItemClickListener { item ->
            val picked = categories.getOrNull(item.itemId)?.first ?: return@setOnMenuItemClickListener false
            if (picked != selectedCategory) {
                selectedCategory = picked
                updateFilterLabel()
                loadCategoryPage(1, append = false)
            }
            true
        }
        popup.show()
    }

    fun selectCategory(category: String) {
        if (categories.any { it.first == category }) {
            selectedCategory = category
            updateFilterLabel()
            loadCategoryPage(1, append = false)
        }
    }

    fun reloadIfUsernameChanged(username: String) {
        val clean = username.trim()
        if (clean.isNotEmpty() && !clean.equals(lastLoadedUsername, ignoreCase = true)) {
            reload(refreshAssets = false)
        }
    }

    fun reload(refreshAssets: Boolean = true) {
        val username = usernameProvider().trim()
        if (username.isEmpty() && !includeSelfPrivateTabs) {
            adapter.submitRows(listOf(TinyGrailRow.MessageRow("未指定用户")))
            return
        }
        if (refreshAssets) {
            activity.subscribe(key = "tg_user_assets_$username", onError = {}) {
                val res = if (includeSelfPrivateTabs && username.isEmpty()) {
                    TinyGrailApi.getUserAssets()
                } else {
                    TinyGrailApi.getUserAssets(username)
                }
                userAssets = res.data
                onAssetsLoaded?.invoke(res.data)
                if (!includeSelfPrivateTabs) {
                    if (res.success && res.data != null) {
                        val a = res.data
                        summaryBar.visibility = View.VISIBLE
                        summaryText.text = buildString {
                            append("总资产 ${TinyGrailFormat.formatCurrency(a.assets)}")
                            append(" · 余额 ${TinyGrailFormat.formatCurrency(a.balance)}")
                            if (a.lastIndex > 0) append(" · #${a.lastIndex}")
                        }
                        val isSelf = UserModel.current()?.username.equals(username, ignoreCase = true)
                        redPacketBtn.visibility = if (!isSelf) View.VISIBLE else View.GONE
                        redPacketLogBtn.visibility = View.VISIBLE
                    } else {
                        summaryBar.visibility = View.VISIBLE
                        summaryText.text = res.message.ifEmpty { "该用户尚未开启小圣杯" }
                        redPacketBtn.visibility = View.GONE
                        redPacketLogBtn.visibility = View.GONE
                    }
                }
            }
        }
        loadCategoryPage(1, append = false)
    }

    private fun loadCategoryPage(page: Int, append: Boolean) {
        val username = usernameProvider().trim().ifEmpty { userAssets?.name.orEmpty() }
        if (username.isNotEmpty()) lastLoadedUsername = username
        swipeLayout.isRefreshing = true
        activity.subscribe(
            key = "tg_user_cat_${username}_$selectedCategory",
            onError = { e ->
                swipeLayout.isRefreshing = false
                if (!append) {
                    adapter.submitRows(listOf(TinyGrailRow.MessageRow("加载失败：${e.message ?: "请下拉重试"}")))
                }
            }
        ) {
            if (!append) loadedRows.clear()
            var unauthorized = false
            var errMsg = ""
            when (selectedCategory) {
                CAT_TEMPLES -> {
                    if (username.isEmpty()) {
                        unauthorized = true
                    } else {
                        val res = TinyGrailApi.getUserTemples(username, page, 24)
                        unauthorized = res.unauthorized
                        errMsg = res.message
                        res.data?.let { p ->
                            currentPage = p.currentPage
                            totalPages = p.totalPages
                            p.items.forEach { loadedRows.add(TinyGrailRow.TempleRow(it, showOwner = false)) }
                        }
                    }
                }
                CAT_CHARAS -> {
                    if (username.isEmpty()) {
                        unauthorized = true
                    } else {
                        val res = TinyGrailApi.getUserCharas(username, page, 24)
                        unauthorized = res.unauthorized
                        errMsg = res.message
                        res.data?.let { p ->
                            currentPage = p.currentPage
                            totalPages = p.totalPages
                            p.items.forEach { loadedRows.add(TinyGrailRow.CharacterRow(it)) }
                        }
                    }
                }
                CAT_ICOS -> {
                    if (username.isEmpty()) {
                        unauthorized = true
                    } else {
                        val res = TinyGrailApi.getUserICOs(username, page, 24)
                        unauthorized = res.unauthorized
                        errMsg = res.message
                        res.data?.let { p ->
                            currentPage = p.currentPage
                            totalPages = p.totalPages
                            p.items.forEach { loadedRows.add(TinyGrailRow.CharacterRow(it)) }
                        }
                    }
                }
                CAT_LINKS -> {
                    if (username.isEmpty()) {
                        unauthorized = true
                    } else {
                        val res = TinyGrailApi.getUserCharaLinks(username, page, 12)
                        unauthorized = res.unauthorized
                        errMsg = res.message
                        res.data?.let { p ->
                            currentPage = p.currentPage
                            totalPages = p.totalPages
                            p.items.forEach { loadedRows.add(TinyGrailRow.TempleRow(it, showOwner = false)) }
                        }
                    }
                }
                CAT_BIDS -> {
                    val res = TinyGrailApi.getBidsList(page, 30)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.let { p ->
                        currentPage = p.currentPage
                        totalPages = p.totalPages
                        p.items.forEach { loadedRows.add(TinyGrailRow.CharacterRow(it)) }
                    }
                }
                CAT_ASKS -> {
                    val res = TinyGrailApi.getAsksList(page, 30)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.let { p ->
                        currentPage = p.currentPage
                        totalPages = p.totalPages
                        p.items.forEach { loadedRows.add(TinyGrailRow.CharacterRow(it)) }
                    }
                }
                CAT_AUCTIONS -> {
                    val res = TinyGrailApi.getUserAuctions(page, 30)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.let { p ->
                        currentPage = p.currentPage
                        totalPages = p.totalPages
                        p.items.forEach { auc ->
                            loadedRows.add(
                                TinyGrailListAdapter.auctionToRow(
                                    auction = auc,
                                    onCharacterClick = { id ->
                                        TinyGrailCharacterDialog.show(activity, id) { reload(true) }
                                    },
                                    onCancel = { cancelUserAuction(it) }
                                )
                            )
                        }
                    }
                }
                CAT_ITEMS -> {
                    val res = TinyGrailApi.getUserItems(page, 30)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.let { p ->
                        currentPage = p.currentPage
                        totalPages = p.totalPages
                        p.items.forEach { loadedRows.add(TinyGrailRow.TempleRow(it, showOwner = false)) }
                    }
                }
                CAT_LOGS -> {
                    val res = TinyGrailApi.getUserBalanceLog(page, 30)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.let { p ->
                        currentPage = p.currentPage
                        totalPages = p.totalPages
                        p.items.forEach { log ->
                            loadedRows.add(
                                TinyGrailListAdapter.balanceLogToRow(log) { cid ->
                                    TinyGrailCharacterDialog.show(activity, cid) { reload(true) }
                                }
                            )
                        }
                    }
                }
            }
            swipeLayout.isRefreshing = false

            val display = ArrayList<TinyGrailRow>(loadedRows)
            if (unauthorized) {
                display.clear()
                display.add(
                    TinyGrailRow.MessageRow(
                        message = "需要先授权登录小圣杯后查看此列表",
                        actionLabel = "授权登录",
                        onAction = {
                            TinyGrailAuthDialog.show(activity) { reload(refreshAssets = true) }
                        }
                    )
                )
            } else if (display.isEmpty()) {
                display.add(TinyGrailRow.MessageRow(errMsg.ifEmpty { "暂无数据" }))
            } else if (currentPage < totalPages) {
                val nextPage = currentPage + 1
                display.add(TinyGrailRow.LoadMoreRow("加载下一页（$currentPage/$totalPages）") {
                    loadCategoryPage(nextPage, append = true)
                })
            }
            adapter.submitRows(display)
        }
    }

    private fun cancelUserAuction(auction: TinyGrailAuction) {
        AlertDialog.Builder(activity)
            .setTitle("取消竞拍")
            .setMessage("确定要取消对「${auction.name}」的竞拍吗？")
            .setPositiveButton(R.string.ok) { _, _ ->
                activity.subscribe(key = "tg_cancel_auc_${auction.id}", onError = {}) {
                    val res = TinyGrailApi.cancelAuction(auction.id)
                    Toast.makeText(activity, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_SHORT).show()
                    if (res.success) reload(refreshAssets = true)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSendRedPacketDialog() {
        val targetUsername = usernameProvider().trim()
        if (targetUsername.isEmpty()) return
        val dp = { v: Float -> ResourceUtil.toPixels(v) }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
        }
        val amountEt = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "红包金额（₵）"
            setText("1000")
        }
        val msgEt = EditText(activity).apply {
            hint = "留言（可选）"
            setText("送你一个红包")
        }
        box.addView(amountEt)
        box.addView(msgEt)
        AlertDialog.Builder(activity)
            .setTitle("发红包给 ${userAssets?.nickname ?: targetUsername}")
            .setView(box)
            .setPositiveButton(R.string.submit) { _, _ ->
                val amt = amountEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                if (amt <= 0) {
                    Toast.makeText(activity, "请输入有效金额", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                activity.subscribe(key = "tg_send_rp_$targetUsername", onError = {}) {
                    val res = TinyGrailApi.sendRedPacket(targetUsername, amt, msgEt.text?.toString()?.trim().orEmpty())
                    Toast.makeText(activity, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                    if (res.success) reload(refreshAssets = true)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showRedPacketLogDialog() {
        val targetUsername = usernameProvider().trim()
        if (targetUsername.isEmpty()) return
        activity.subscribe(key = "tg_rp_log_$targetUsername", onError = {}) {
            val res = TinyGrailApi.getUserSendLog(targetUsername, 1, 20)
            val items = res.data?.items.orEmpty()
            val text = if (!res.success) {
                res.message.ifEmpty { "获取红包记录失败" }
            } else if (items.isEmpty()) {
                "暂无红包记录"
            } else {
                items.joinToString("\n\n") { log ->
                    val who = log.senderNickname.ifEmpty { log.senderName }
                    val time = TinyGrailFormat.formatShortTime(log.sendTime)
                    "$who · ${TinyGrailFormat.formatCurrency(log.amount, abbreviate = false)} · $time\n${log.message}"
                }
            }
            AlertDialog.Builder(activity)
                .setTitle("红包记录 · ${userAssets?.nickname ?: targetUsername}")
                .setMessage(text)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    companion object {
        const val CAT_TEMPLES = "temples"
        const val CAT_CHARAS = "charas"
        const val CAT_ICOS = "icos"
        const val CAT_LINKS = "links"
        const val CAT_BIDS = "bids"
        const val CAT_ASKS = "asks"
        const val CAT_AUCTIONS = "auctions"
        const val CAT_ITEMS = "items"
        const val CAT_LOGS = "logs"
    }
}
