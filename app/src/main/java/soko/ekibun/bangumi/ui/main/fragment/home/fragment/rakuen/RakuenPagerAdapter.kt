package soko.ekibun.bangumi.ui.main.fragment.home.fragment.rakuen

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.bean.Topic
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailAuction
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailAuthDialog
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailCharacterDialog
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailListAdapter
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailRow
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailTempleDialog
import soko.ekibun.bangumi.ui.topic.TopicActivity
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.ui.view.ShadowDecoration

/**
 * 超展开 PagerAdapter
 * 在启用小圣杯时自动新增「小圣杯」标签页（对应 /rakuen/topiclist 的 TinygrailMenu），
 * 并为角色话题行批量加载小圣杯行情徽章。
 */
class RakuenPagerAdapter(
    context: Context,
    val fragment: RakuenFragment,
    private val pager: androidx.viewpager.widget.ViewPager
) : androidx.viewpager.widget.PagerAdapter() {
    private val baseTabs = context.resources.getStringArray(R.array.topic_list).toList()
    private val tinyGrailTabTitle = context.getString(R.string.tinygrail_title)
    var includeTinyGrailTab: Boolean = TinyGrailManager.isEnabled()

    private val tabList: List<String>
        get() = if (includeTinyGrailTab) baseTabs + tinyGrailTabTitle else baseTabs

    init {
        pager.addOnPageChangeListener(object : androidx.viewpager.widget.ViewPager.OnPageChangeListener {
            override fun onPageScrollStateChanged(state: Int) = Unit
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) = Unit
            override fun onPageSelected(position: Int) {
                loadTopicList(position)
            }
        })
    }

    @SuppressLint("UseSparseArrays")
    private val items = HashMap<Int, Pair<RakuenAdapter, FixSwipeRefreshLayout>>()
    private var tgSwipe: FixSwipeRefreshLayout? = null
    private var tgAdapter: TinyGrailListAdapter? = null
    private var tgLoaded = false

    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        if (includeTinyGrailTab && position == TINYGRAIL_TAB_POS) {
            val swipe = tgSwipe ?: FixSwipeRefreshLayout(container.context).also { s ->
                val rv = RecyclerView(container.context)
                ShadowDecoration.set(rv)
                val ad = TinyGrailListAdapter(
                    onCharacterClick = { c ->
                        TinyGrailCharacterDialog.show(container.context, c.realCharacterId) {
                            loadTinyGrailList()
                        }
                    },
                    onTempleClick = { t ->
                        TinyGrailTempleDialog.show(container.context, t) {
                            loadTinyGrailList()
                        }
                    },
                    onUserClick = { uname ->
                        container.context.startActivity(UserActivity.parseIntent(container.context, uname))
                    }
                )
                rv.adapter = ad
                rv.layoutManager = LinearLayoutManager(container.context)
                rv.isNestedScrollingEnabled = false
                s.addView(rv)
                s.setOnRefreshListener { loadTinyGrailList() }
                tgSwipe = s
                tgAdapter = ad
            }
            (swipe.parent as? ViewGroup)?.removeView(swipe)
            container.addView(swipe)
            if (!tgLoaded) loadTinyGrailList()
            return swipe
        }

        val item = items.getOrPut(position) {
            val swipeRefreshLayout = FixSwipeRefreshLayout(container.context)
            val recyclerView = RecyclerView(container.context)
            ShadowDecoration.set(recyclerView)
            val adapter = RakuenAdapter()
            adapter.setEmptyView(LayoutInflater.from(container.context).inflate(R.layout.view_empty, container, false))
            adapter.isUseEmpty = false
            adapter.setOnItemClickListener { _, v, pos ->
                adapter.data.getOrNull(pos)?.let { TopicActivity.startActivity(v.context, it) }
            }
            recyclerView.adapter = adapter
            recyclerView.layoutManager = LinearLayoutManager(container.context)
            recyclerView.isNestedScrollingEnabled = false
            swipeRefreshLayout.addView(recyclerView)
            swipeRefreshLayout.tag = recyclerView
            swipeRefreshLayout.setOnRefreshListener { loadTopicList(position) }
            Pair(adapter, swipeRefreshLayout)
        }
        (item.second.parent as? ViewGroup)?.removeView(item.second)
        container.addView(item.second)
        if ((item.second.tag as? RecyclerView)?.tag == null)
            loadTopicList(position)
        return item.second
    }

    fun reset(position: Int) {
        if (includeTinyGrailTab && position == TINYGRAIL_TAB_POS) {
            tgLoaded = false
            tgAdapter?.submitRows(emptyList())
            return
        }
        val item = items[position] ?: return
        (fragment.activity as? BaseActivity)?.cancel { it.startsWith(RAKUEN_CALL_PREFIX) }
        item.first.isUseEmpty = false
        item.first.setNewInstance(null)
    }

    fun loadTopicList(position: Int = pager.currentItem) {
        if (includeTinyGrailTab && position == TINYGRAIL_TAB_POS) {
            loadTinyGrailList()
            return
        }
        val item = items[position] ?: return
        item.first.isUseEmpty = false
        item.second.isRefreshing = true
        (fragment.activity as? BaseActivity)?.subscribe(onComplete = {
            item.second.isRefreshing = false
        }, key = RAKUEN_CALL_PREFIX + position) {
            val list = Topic.getList(
                if (position == 1) when (fragment.selectedFilter) {
                    R.id.topic_filter_join -> "my_group"
                    R.id.topic_filter_post -> "my_group&filter=topic"
                    R.id.topic_filter_reply -> "my_group&filter=reply"
                    else -> "group"
                } else listOf("", "group", "subject", "ep", "mono")[position]
            )
            item.first.isUseEmpty = true
            item.first.tinyGrailMap.clear()
            item.first.setNewInstance(list.toMutableList())
            (item.second.tag as? RecyclerView)?.tag = true

            // 超展开角色讨论行自动附加小圣杯价格/ICO徽章
            if (TinyGrailManager.isEnabled()) {
                val crtIds = list.filter { it.model == "crt" && it.id > 0 }.map { it.id }.distinct()
                if (crtIds.isNotEmpty()) {
                    val tgRes = TinyGrailApi.getCharacterList(crtIds)
                    if (tgRes.success && !tgRes.data.isNullOrEmpty()) {
                        tgRes.data.forEach { ch ->
                            item.first.tinyGrailMap[ch.realCharacterId] = ch
                        }
                        item.first.notifyDataSetChanged()
                    }
                }
            }
        }
    }

    fun loadTinyGrailList() {
        val swipe = tgSwipe ?: return
        val adapter = tgAdapter ?: return
        val activity = fragment.activity as? BaseActivity ?: return
        swipe.isRefreshing = true
        activity.subscribe(
            key = RAKUEN_TG_CALL,
            onError = { e ->
                swipe.isRefreshing = false
                adapter.submitRows(listOf(TinyGrailRow.MessageRow("加载失败：${e.message ?: "请下拉重试"}")))
            }
        ) {
            val rows = ArrayList<TinyGrailRow>()
            var unauthorized = false
            var errMsg = ""
            when (fragment.selectedTinyGrailFilter) {
                TG_FILTER_RECENT -> {
                    val res = TinyGrailApi.getRecentCharacters(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { rows.add(TinyGrailRow.CharacterRow(it)) }
                }
                TG_FILTER_CHARAS -> {
                    val uname = UserModel.current()?.username
                        ?: TinyGrailApi.getUserAssets().data?.name.orEmpty()
                    if (uname.isEmpty()) {
                        unauthorized = true
                    } else {
                        val res = TinyGrailApi.getUserCharas(uname, 1, 36)
                        unauthorized = res.unauthorized
                        errMsg = res.message
                        res.data?.items?.forEach { rows.add(TinyGrailRow.CharacterRow(it)) }
                    }
                }
                TG_FILTER_AUCTION -> {
                    val res = TinyGrailApi.getUserAuctions(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { auc ->
                        rows.add(
                            TinyGrailListAdapter.auctionToRow(
                                auction = auc,
                                onCharacterClick = { cid ->
                                    TinyGrailCharacterDialog.show(activity, cid) { loadTinyGrailList() }
                                },
                                onCancel = { cancelAuction(activity, it) }
                            )
                        )
                    }
                }
                TG_FILTER_BID -> {
                    val res = TinyGrailApi.getBidsList(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { rows.add(TinyGrailRow.CharacterRow(it)) }
                }
                TG_FILTER_ASK -> {
                    val res = TinyGrailApi.getAsksList(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { rows.add(TinyGrailRow.CharacterRow(it)) }
                }
                TG_FILTER_ITEM -> {
                    val res = TinyGrailApi.getUserItems(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { rows.add(TinyGrailRow.TempleRow(it, showOwner = false)) }
                }
                TG_FILTER_LOG -> {
                    val res = TinyGrailApi.getUserBalanceLog(1, 36)
                    unauthorized = res.unauthorized
                    errMsg = res.message
                    res.data?.items?.forEach { log ->
                        rows.add(
                            TinyGrailListAdapter.balanceLogToRow(log) { cid ->
                                TinyGrailCharacterDialog.show(activity, cid) { loadTinyGrailList() }
                            }
                        )
                    }
                }
            }
            swipe.isRefreshing = false
            tgLoaded = true
            if (unauthorized) {
                adapter.submitRows(
                    listOf(
                        TinyGrailRow.MessageRow(
                            message = "查看个人小圣杯列表需要先授权登录",
                            actionLabel = "授权登录",
                            onAction = {
                                TinyGrailAuthDialog.show(activity) { loadTinyGrailList() }
                            }
                        )
                    )
                )
            } else if (rows.isEmpty()) {
                adapter.submitRows(listOf(TinyGrailRow.MessageRow(errMsg.ifEmpty { "暂无数据" })))
            } else {
                adapter.submitRows(rows)
            }
        }
    }

    private fun cancelAuction(activity: BaseActivity, auction: TinyGrailAuction) {
        AlertDialog.Builder(activity)
            .setTitle("取消竞拍")
            .setMessage("确定要取消对「${auction.name}」的竞拍吗？")
            .setPositiveButton(R.string.ok) { _, _ ->
                activity.subscribe(key = "tg_rakuen_cancel_${auction.id}", onError = {}) {
                    val res = TinyGrailApi.cancelAuction(auction.id)
                    Toast.makeText(activity, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_SHORT).show()
                    if (res.success) loadTinyGrailList()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun getPageTitle(pos: Int): CharSequence = tabList[pos]

    override fun isViewFromObject(view: View, `object`: Any): Boolean = view === `object`

    override fun getCount(): Int = tabList.size

    override fun getItemPosition(`object`: Any): Int = POSITION_NONE

    override fun destroyItem(container: ViewGroup, position: Int, `object`: Any) {
        container.removeView(`object` as View)
    }

    companion object {
        const val TINYGRAIL_TAB_POS = 5
        const val TG_FILTER_RECENT = 0
        const val TG_FILTER_CHARAS = 1
        const val TG_FILTER_AUCTION = 2
        const val TG_FILTER_BID = 3
        const val TG_FILTER_ASK = 4
        const val TG_FILTER_ITEM = 5
        const val TG_FILTER_LOG = 6

        private const val RAKUEN_CALL_PREFIX = "bangumi_rakuen_"
        private const val RAKUEN_TG_CALL = "bangumi_rakuen_tinygrail"
    }
}
