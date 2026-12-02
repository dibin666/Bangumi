package soko.ekibun.bangumi.ui.tinygrail

import android.content.Context
import android.content.Intent
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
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
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.request.RequestOptions
import kotlinx.android.synthetic.main.activity_tinygrail.*
import kotlinx.android.synthetic.main.content_list_page.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailCharacter
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.api.tinygrail.TinyGrailUserAssets
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.gadget.GadgetActivity
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil
import java.util.Locale

/**
 * 我的小圣杯原生 MD1 主页（覆盖 /rakuen/home 全部核心板块 + 个人资产管理）
 */
class TinyGrailActivity : BaseFragmentActivity(R.layout.activity_tinygrail) {
    private var currentAssets: TinyGrailUserAssets? = null
    private var abbreviateBalance = true
    private var bottomInset = 0
    private var myPanelView: TinyGrailUserPanelView? = null
    private val marketTabs = HashMap<Int, MarketTabHolder>()

    private val tabTitles = listOf("我的", "首页", "热门排行", "交易榜单", "英灵殿", "ICO", "ST")

    override fun onViewCreated(view: View) {
        title = getString(R.string.tinygrail_my_title)

        collapsibleAppBarHelper.onTitleClickListener = {
            val activeRv = if (tg_pager.currentItem == TAB_MY) {
                myPanelView?.recyclerView
            } else {
                marketTabs[tg_pager.currentItem]?.recyclerView
            }
            if (activeRv?.canScrollVertically(-1) == true) {
                activeRv.stopScroll()
                activeRv.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, "${Bangumi.SERVER}/rakuen/home")
            }
        }

        bindUserCardActions()
        setupTabs()

        view.setOnApplyWindowInsetsListener { _, insets ->
            bottomInset = insets.systemWindowInsetBottom
            myPanelView?.recyclerView?.setPadding(0, 0, 0, bottomInset)
            marketTabs.values.forEach { it.recyclerView.setPadding(0, 0, 0, bottomInset) }
            insets.consumeSystemWindowInsets()
        }

        val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, TAB_MY).coerceIn(0, tabTitles.size - 1)
        tg_pager.currentItem = initialTab

        loadUserCard()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_tinygrail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_tg_search -> {
                TinyGrailSearchDialog.show(this) { cid ->
                    TinyGrailCharacterDialog.show(this, cid) { refreshAll() }
                }
                return true
            }
            R.id.action_tg_refresh -> {
                refreshAll()
                return true
            }
            R.id.action_tg_gadgets -> {
                GadgetActivity.startActivity(this)
                return true
            }
            R.id.action_tg_web -> {
                WebActivity.startActivity(this, "${Bangumi.SERVER}/rakuen/home")
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refreshAll() {
        loadUserCard()
        if (tg_pager.currentItem == TAB_MY) {
            myPanelView?.reload(refreshAssets = false)
        } else {
            marketTabs[tg_pager.currentItem]?.load(1, append = false)
        }
    }

    private fun bindUserCardActions() {
        tg_btn_authorize.setOnClickListener {
            TinyGrailAuthDialog.show(this) {
                Toast.makeText(this, R.string.tinygrail_auth_success, Toast.LENGTH_SHORT).show()
                refreshAll()
            }
        }
        tg_user_balance.setOnClickListener {
            abbreviateBalance = !abbreviateBalance
            updateUserBalanceDisplay()
        }
        tg_user_avatar.setOnClickListener {
            val uname = currentAssets?.name?.takeIf { it.isNotEmpty() } ?: UserModel.current()?.username
            if (!uname.isNullOrEmpty()) {
                startActivity(UserActivity.parseIntent(this, uname))
            }
        }
        tg_btn_daily.setOnClickListener {
            subscribe(key = "tg_daily", onError = {}) {
                val res = TinyGrailApi.claimDailyBonus()
                showResultDialog("每日签到", res.message.ifEmpty { if (res.success) "签到成功" else "签到失败" })
                if (res.success) {
                    tg_btn_daily.visibility = View.GONE
                    loadUserCard()
                }
            }
        }
        tg_btn_weekly.setOnClickListener {
            subscribe(key = "tg_weekly", onError = {}) {
                val res = TinyGrailApi.claimWeeklyBonus()
                showResultDialog("每周分红", res.message.ifEmpty { if (res.success) "领取成功" else "领取失败" })
                if (res.success) {
                    tg_btn_weekly.visibility = View.GONE
                    loadUserCard()
                }
            }
        }
        tg_btn_holiday.setOnClickListener {
            subscribe(key = "tg_holiday", onError = {}) {
                val res = TinyGrailApi.claimHolidayBonus()
                showResultDialog("节日福利", res.message.ifEmpty { if (res.success) "领取成功" else "领取失败" })
                if (res.success) {
                    tg_btn_holiday.visibility = View.GONE
                    loadUserCard()
                }
            }
        }
        tg_btn_bonus_test.setOnClickListener {
            subscribe(key = "tg_bonus_test", onError = {}) {
                val res = TinyGrailApi.getShareBonusTest()
                val d = res.data
                if (res.success && d != null) {
                    val net = (d.share - d.tax).coerceAtLeast(0.0)
                    val msg = buildString {
                        append("总股息：${TinyGrailFormat.formatCurrency(d.share, abbreviate = false)}\n")
                        append("预计税收：${TinyGrailFormat.formatCurrency(d.tax, abbreviate = false)}\n")
                        append("税后实得：${TinyGrailFormat.formatCurrency(net, abbreviate = false)}\n")
                        append("圣殿数量：${d.temples}\n")
                        append("总持股估值：${TinyGrailFormat.formatCurrency(d.total)}")
                    }
                    showResultDialog("股息预测", msg)
                } else {
                    Toast.makeText(this@TinyGrailActivity, res.message.ifEmpty { "获取失败" }, Toast.LENGTH_SHORT).show()
                }
            }
        }
        tg_btn_scratch.setOnClickListener { showScratchDialog() }
        tg_btn_balance_log.setOnClickListener {
            tg_pager.currentItem = TAB_MY
            myPanelView?.selectCategory(TinyGrailUserPanelView.CAT_LOGS)
        }
        tg_btn_logout.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("退出小圣杯登录")
                .setMessage("确定要退出当前小圣杯授权会话吗？")
                .setPositiveButton(R.string.ok) { _, _ ->
                    subscribe(key = "tg_logout", onError = {}) {
                        val res = TinyGrailApi.logout()
                        Toast.makeText(this@TinyGrailActivity, res.message.ifEmpty { "已退出" }, Toast.LENGTH_SHORT).show()
                        currentAssets = null
                        updateUserCardState(unauthorized = true)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun showScratchDialog() {
        subscribe(key = "tg_scratch_count", onError = {}) {
            val countRes = TinyGrailApi.getDailyEventCount()
            val lotusUsed = countRes.data ?: 0
            val choices = arrayOf(
                "普通刮刮乐（消耗 ₵1,000）",
                "幻想乡刮刮乐（今日已用 $lotusUsed 次）"
            )
            AlertDialog.Builder(this@TinyGrailActivity)
                .setTitle(R.string.tinygrail_scratch)
                .setItems(choices) { _, which ->
                    val isLotus = which == 1
                    subscribe(key = "tg_scratch_run", onError = {}) {
                        val res = TinyGrailApi.scratchBonus(isLotus)
                        if (res.success) {
                            val list = res.data.orEmpty()
                            val msg = if (list.isNotEmpty()) {
                                list.joinToString("\n") { c ->
                                    "${c.name} · 现价 ${TinyGrailFormat.formatCurrency(c.current, abbreviate = false)} · 数量 ${c.amountOrState()}"
                                }
                            } else {
                                res.message.ifEmpty { "刮刮乐完成" }
                            }
                            showResultDialog(if (isLotus) "幻想乡刮刮乐" else "刮刮乐结果", msg)
                            loadUserCard()
                        } else {
                            Toast.makeText(this@TinyGrailActivity, res.message.ifEmpty { "刮刮乐失败" }, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun TinyGrailCharacter.amountOrState(): Int =
        when {
            userAmount > 0 -> userAmount
            state > 0 -> state
            else -> 1
        }

    private fun showResultDialog(titleText: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(titleText)
            .setMessage(message)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun loadUserCard() {
        subscribe(key = "tg_hub_user_assets", onError = {
            updateUserCardState(unauthorized = true, errorText = "获取小圣杯资产失败，请检查网络或重新授权")
        }) {
            val res = TinyGrailApi.getUserAssets()
            if (res.success && res.data != null) {
                currentAssets = res.data
                updateUserCardState(unauthorized = false)
                checkHolidayBonus()
                // 仅在「我的」Tab 尚未按当前用户名加载时补刷一次，避免取消正在进行的同用户请求
                myPanelView?.reloadIfUsernameChanged(res.data.name)
            } else {
                currentAssets = null
                updateUserCardState(
                    unauthorized = true,
                    errorText = if (res.unauthorized) getString(R.string.tinygrail_auth_required) else res.message
                )
            }
        }
    }

    private fun checkHolidayBonus() {
        subscribe(key = "tg_holiday_check", onError = {}) {
            val res = TinyGrailApi.checkHolidayBonus()
            if (res.success && !res.data.isNullOrBlank()) {
                tg_btn_holiday.text = "${res.data}福利"
                tg_btn_holiday.visibility = View.VISIBLE
            } else {
                tg_btn_holiday.visibility = View.GONE
            }
        }
    }

    private fun updateUserCardState(unauthorized: Boolean, errorText: String = "") {
        if (unauthorized || currentAssets == null) {
            tg_user_authorized.visibility = View.GONE
            tg_user_unauthorized.visibility = View.VISIBLE
            tg_user_unauth_text.text = errorText.ifEmpty { getString(R.string.tinygrail_auth_required) }
            return
        }
        val a = currentAssets!!
        tg_user_authorized.visibility = View.VISIBLE
        tg_user_unauthorized.visibility = View.GONE
        tg_user_name.text = buildString {
            append(a.nickname.ifEmpty { a.name })
            if (a.lastIndex > 0) append("  #${a.lastIndex}")
        }
        updateUserBalanceDisplay()
        tg_btn_daily.visibility = if (a.showDaily) View.VISIBLE else View.GONE
        tg_btn_weekly.visibility = if (a.showWeekly) View.VISIBLE else View.GONE

        if (a.avatar.isNotEmpty()) {
            GlideUtil.with(tg_user_avatar)
                ?.load(a.avatar)
                ?.apply(
                    RequestOptions.circleCropTransform()
                        .placeholder(R.drawable.placeholder_round)
                        .error(R.drawable.err_404)
                )
                ?.into(tg_user_avatar)
        }
    }

    private fun updateUserBalanceDisplay() {
        val a = currentAssets ?: return
        tg_user_balance.text = "余额 ${TinyGrailFormat.formatCurrency(a.balance, abbreviateBalance)} · 总资产 ${TinyGrailFormat.formatCurrency(a.assets, abbreviateBalance)}"
    }

    private fun setupTabs() {
        tg_pager.offscreenPageLimit = 2
        tg_pager.adapter = object : PagerAdapter() {
            override fun getCount(): Int = tabTitles.size
            override fun getPageTitle(position: Int): CharSequence = tabTitles[position]
            override fun isViewFromObject(v: View, obj: Any): Boolean = v === obj

            override fun instantiateItem(container: ViewGroup, position: Int): Any {
                if (position == TAB_MY) {
                    val panel = TinyGrailUserPanelView(
                        activity = this@TinyGrailActivity,
                        usernameProvider = {
                            currentAssets?.name?.takeIf { it.isNotEmpty() }
                                ?: UserModel.current()?.username.orEmpty()
                        },
                        includeSelfPrivateTabs = true
                    )
                    myPanelView = panel
                    panel.recyclerView.setPadding(0, 0, 0, bottomInset)
                    container.addView(panel.rootView)
                    panel.reload(refreshAssets = false)
                    return panel.rootView
                }

                val subOptions = subOptionsForTab(position)
                val holder = MarketTabHolder(position, subOptions)
                marketTabs[position] = holder
                holder.recyclerView.setPadding(0, 0, 0, bottomInset)
                container.addView(holder.rootView)
                holder.load(1, append = false)
                return holder.rootView
            }

            override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
                container.removeView(obj as View)
                if (position == TAB_MY) myPanelView = null else marketTabs.remove(position)
            }
        }
        tg_tabs.setupWithViewPager(tg_pager)
    }

    private fun subOptionsForTab(position: Int): List<Pair<String, String>> = when (position) {
        TAB_HOME -> listOf(
            "babel" to "通天塔",
            "topweek" to "本周萌王",
            "links" to "最新连接",
            "temples" to "最新圣殿"
        )
        TAB_HOT -> listOf(
            "refine" to "精炼排行",
            "userRank" to "番市首富",
            "rateRank" to "最高股息"
        )
        TAB_TRADE -> listOf(
            "mvc" to "最高市值",
            "mrc" to "最大涨幅",
            "mfc" to "最大跌幅"
        )
        TAB_VALHALLA -> listOf(
            "valhalla" to "英灵殿",
            "gensokyo" to "幻想乡"
        )
        TAB_ICO -> listOf(
            "mvi" to "最多资金",
            "rai" to "最近活跃",
            "mri" to "即将结束"
        )
        TAB_ST -> listOf(
            "st" to "ST 角色"
        )
        else -> emptyList()
    }

    private inner class MarketTabHolder(
        private val tabPos: Int,
        private val options: List<Pair<String, String>>
    ) {
        var selectedKey: String = options.firstOrNull()?.first.orEmpty()
        private var page = 1
        private var hasMore = false
        private val loadedRows = ArrayList<TinyGrailRow>()

        val rootView: LinearLayout
        val recyclerView: RecyclerView
        private val swipeLayout: FixSwipeRefreshLayout
        private val filterLabel: TextView
        private val adapter: TinyGrailListAdapter

        init {
            val dp = { v: Float -> ResourceUtil.toPixels(v) }
            rootView = LinearLayout(this@TinyGrailActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            filterLabel = TextView(this@TinyGrailActivity).apply {
                setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
                setTextColor(ResourceUtil.resolveColorAttr(context, R.attr.colorAccent))
                ResourceUtil.resolveDrawableRes(context, android.R.attr.selectableItemBackground)
                    .takeIf { it != 0 }?.let { setBackgroundResource(it) }
                visibility = if (options.size > 1) View.VISIBLE else View.GONE
                setOnClickListener { anchor ->
                    val popup = PopupMenu(this@TinyGrailActivity, anchor)
                    options.forEachIndexed { idx, (_, title) -> popup.menu.add(0, idx, idx, title) }
                    popup.setOnMenuItemClickListener { item ->
                        val picked = options.getOrNull(item.itemId)?.first ?: return@setOnMenuItemClickListener false
                        if (picked != selectedKey) {
                            selectedKey = picked
                            updateFilterText()
                            load(1, append = false)
                        }
                        true
                    }
                    popup.show()
                }
            }
            updateFilterText()
            rootView.addView(
                filterLabel,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )

            val pageView = LayoutInflater.from(this@TinyGrailActivity).inflate(R.layout.content_list_page, rootView, false)
            swipeLayout = pageView.item_swipe
            recyclerView = pageView.item_list
            recyclerView.layoutManager = LinearLayoutManager(this@TinyGrailActivity)
            adapter = TinyGrailListAdapter(
                onCharacterClick = { c ->
                    TinyGrailCharacterDialog.show(this@TinyGrailActivity, c.realCharacterId) {
                        loadUserCard()
                    }
                },
                onTempleClick = { t ->
                    TinyGrailTempleDialog.show(this@TinyGrailActivity, t) {
                        load(1, append = false)
                    }
                },
                onUserClick = { uname ->
                    startActivity(UserActivity.parseIntent(this@TinyGrailActivity, uname))
                }
            )
            recyclerView.adapter = adapter
            swipeLayout.setOnRefreshListener { load(1, append = false) }
            rootView.addView(pageView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        private fun updateFilterText() {
            val label = options.firstOrNull { it.first == selectedKey }?.second ?: ""
            filterLabel.text = "$label ▾"
        }

        fun load(reqPage: Int, append: Boolean) {
            swipeLayout.isRefreshing = true
            subscribe(
                key = "tg_market_${tabPos}_$selectedKey",
                onError = { e ->
                    swipeLayout.isRefreshing = false
                    if (!append) adapter.submitRows(listOf(TinyGrailRow.MessageRow("加载失败：${e.message ?: "请重试"}")))
                }
            ) {
                if (!append) loadedRows.clear()
                page = reqPage
                hasMore = false
                var errMsg = ""
                when (selectedKey) {
                    "babel" -> {
                        val res = TinyGrailApi.getBabelTower(reqPage, 24)
                        errMsg = res.message
                        val list = res.data.orEmpty()
                        val offset = (reqPage - 1) * 24
                        list.forEachIndexed { idx, c ->
                            loadedRows.add(TinyGrailRow.CharacterRow(c, rank = offset + idx + 1))
                        }
                        hasMore = list.size >= 24 && reqPage < 5
                    }
                    "topweek" -> {
                        val res = TinyGrailApi.getTopWeek()
                        errMsg = res.message
                        res.data.orEmpty().forEachIndexed { idx, t ->
                            loadedRows.add(TinyGrailRow.TempleRow(t, showOwner = false, showRank = idx + 1))
                        }
                    }
                    "links" -> {
                        val res = TinyGrailApi.getLatestLinks(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            p.items.forEach { loadedRows.add(TinyGrailRow.TempleRow(it, showOwner = true)) }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                    "temples" -> {
                        val res = TinyGrailApi.getLatestTemples(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            p.items.forEach { loadedRows.add(TinyGrailRow.TempleRow(it, showOwner = true)) }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                    "refine" -> {
                        val res = TinyGrailApi.getRefineRank(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            val offset = (reqPage - 1) * 24
                            p.items.forEachIndexed { idx, t ->
                                loadedRows.add(TinyGrailRow.TempleRow(t, showOwner = true, showRank = offset + idx + 1))
                            }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                    "userRank" -> {
                        val res = TinyGrailApi.getUserRank(reqPage, 20)
                        errMsg = res.message
                        val list = res.data.orEmpty()
                        val offset = (reqPage - 1) * 20
                        list.forEachIndexed { idx, u ->
                            loadedRows.add(TinyGrailListAdapter.userRankToRow(u, offset + idx + 1))
                        }
                        hasMore = list.size >= 20 && reqPage < 5
                    }
                    "rateRank" -> {
                        val res = TinyGrailApi.getRateRank(reqPage, 20)
                        errMsg = res.message
                        val list = res.data.orEmpty()
                        val offset = (reqPage - 1) * 20
                        list.forEachIndexed { idx, c ->
                            loadedRows.add(TinyGrailRow.CharacterRow(c, rank = offset + idx + 1))
                        }
                        hasMore = list.size >= 20 && reqPage < 5
                    }
                    "mvc", "mrc", "mfc" -> {
                        val res = when (selectedKey) {
                            "mrc" -> TinyGrailApi.getMaxRiseRank(reqPage, 20)
                            "mfc" -> TinyGrailApi.getMaxFallRank(reqPage, 20)
                            else -> TinyGrailApi.getMarketValueRank(reqPage, 20)
                        }
                        errMsg = res.message
                        val list = res.data.orEmpty()
                        val offset = (reqPage - 1) * 20
                        list.forEachIndexed { idx, c ->
                            loadedRows.add(TinyGrailRow.CharacterRow(c, rank = offset + idx + 1))
                        }
                        hasMore = list.size >= 20 && reqPage < 5
                    }
                    "valhalla" -> {
                        val res = TinyGrailApi.getValhalla(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            val offset = (reqPage - 1) * 24
                            p.items.forEachIndexed { idx, c ->
                                loadedRows.add(
                                    TinyGrailRow.CharacterRow(
                                        character = c,
                                        rank = offset + idx + 1,
                                        subtitleOverride = "底价 ${TinyGrailFormat.formatCurrency(c.price, abbreviate = false)} · 剩余 ${c.state} 股",
                                        actionLabel = "竞拍",
                                        onAction = { ch -> showQuickAuctionDialog(ch) }
                                    )
                                )
                            }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                    "gensokyo" -> {
                        val res = TinyGrailApi.getGensokyo(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            val offset = (reqPage - 1) * 24
                            p.items.forEachIndexed { idx, c ->
                                loadedRows.add(
                                    TinyGrailRow.CharacterRow(
                                        character = c,
                                        rank = offset + idx + 1,
                                        subtitleOverride = "幻想乡库存 ${c.state} 股"
                                    )
                                )
                            }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                    "mvi", "rai", "mri" -> {
                        val res = when (selectedKey) {
                            "rai" -> TinyGrailApi.getRecentActiveICO(reqPage, 30)
                            "mri" -> TinyGrailApi.getMostRecentICO(reqPage, 30)
                            else -> TinyGrailApi.getMaxValueICO(reqPage, 30)
                        }
                        errMsg = res.message
                        val list = res.data.orEmpty()
                        val offset = (reqPage - 1) * 30
                        list.forEachIndexed { idx, c ->
                            loadedRows.add(TinyGrailRow.CharacterRow(c, rank = offset + idx + 1))
                        }
                        hasMore = list.size >= 30 && reqPage < 5
                    }
                    "st" -> {
                        val res = TinyGrailApi.getDelistCharas(reqPage, 24)
                        errMsg = res.message
                        res.data?.let { p ->
                            val offset = (reqPage - 1) * 24
                            p.items.forEachIndexed { idx, c ->
                                loadedRows.add(TinyGrailRow.CharacterRow(c, rank = offset + idx + 1))
                            }
                            hasMore = p.currentPage < p.totalPages
                        }
                    }
                }
                swipeLayout.isRefreshing = false
                val display = ArrayList<TinyGrailRow>(loadedRows)
                if (display.isEmpty()) {
                    display.add(TinyGrailRow.MessageRow(errMsg.ifEmpty { "暂无数据" }))
                } else if (hasMore) {
                    val next = page + 1
                    display.add(TinyGrailRow.LoadMoreRow("加载下一页（第 $next 页）") {
                        load(next, append = true)
                    })
                }
                adapter.submitRows(display)
            }
        }
    }

    private fun showQuickAuctionDialog(c: TinyGrailCharacter) {
        val dp = { v: Float -> ResourceUtil.toPixels(v) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
        }
        val priceEt = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "竞拍单价（底价 ₵${String.format(Locale.US, "%.2f", c.price)}）"
            val p = if (c.price > 0) c.price else c.current
            if (p > 0) setText(String.format(Locale.US, "%.2f", p))
        }
        val amountEt = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "竞拍数量（最多 ${c.state} 股）"
            setText(c.state.coerceAtMost(100).coerceAtLeast(1).toString())
        }
        box.addView(priceEt)
        box.addView(amountEt)
        AlertDialog.Builder(this)
            .setTitle("英灵殿竞拍 · ${c.name}")
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ ->
                val price = priceEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                val amount = amountEt.text?.toString()?.trim()?.toIntOrNull() ?: 0
                if (price <= 0 || amount <= 0) {
                    Toast.makeText(this, "请输入有效的价格与数量", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                subscribe(key = "tg_quick_auc_${c.realCharacterId}", onError = {}) {
                    val res = TinyGrailApi.auctionCharacter(c.realCharacterId, price, amount)
                    Toast.makeText(this@TinyGrailActivity, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                    if (res.success) loadUserCard()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "tg_initial_tab"
        const val TAB_MY = 0
        const val TAB_HOME = 1
        const val TAB_HOT = 2
        const val TAB_TRADE = 3
        const val TAB_VALHALLA = 4
        const val TAB_ICO = 5
        const val TAB_ST = 6

        fun parseIntent(context: Context, initialTab: Int = TAB_MY): Intent {
            return Intent(context, TinyGrailActivity::class.java).apply {
                putExtra(EXTRA_INITIAL_TAB, initialTab)
            }
        }

        fun startActivity(context: Context, initialTab: Int = TAB_MY) {
            context.startActivity(parseIntent(context, initialTab))
        }
    }
}
