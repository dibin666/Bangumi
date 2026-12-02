package soko.ekibun.bangumi.ui.main.fragment.home.fragment.rakuen

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.PopupMenu
import kotlinx.android.synthetic.main.fragment_rakuen.*
import kotlinx.android.synthetic.main.item_rakuen_tab.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.main.fragment.home.fragment.HomeTabFragment
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 超展开（启用小圣杯时自动集成「小圣杯」标签页及菜单）
 */
class RakuenFragment : HomeTabFragment(R.layout.fragment_rakuen) {
    override val titleRes: Int = R.string.rakuen
    override val iconRes: Int = R.drawable.ic_explore

    var selectedFilter = R.id.topic_filter_all
    var selectedTinyGrailFilter = RakuenPagerAdapter.TG_FILTER_RECENT

    private var pagerAdapter: RakuenPagerAdapter? = null
    private val tinyGrailMenuItems = listOf(
        RakuenPagerAdapter.TG_FILTER_RECENT to "最近活跃",
        RakuenPagerAdapter.TG_FILTER_CHARAS to "我的持仓",
        RakuenPagerAdapter.TG_FILTER_AUCTION to "我的拍卖",
        RakuenPagerAdapter.TG_FILTER_BID to "我的买单",
        RakuenPagerAdapter.TG_FILTER_ASK to "我的卖单",
        RakuenPagerAdapter.TG_FILTER_ITEM to "我的道具",
        RakuenPagerAdapter.TG_FILTER_LOG to "资金日志"
    )

    private val tinyGrailListener: () -> Unit = {
        syncTinyGrailTab()
    }

    var refresh = {}

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val adapter = RakuenPagerAdapter(view.context, this, item_pager)
        pagerAdapter = adapter
        item_pager?.adapter = adapter
        item_tabs?.setupWithViewPager(item_pager)

        setupCustomTabs(view)
        refresh = { adapter.loadTopicList() }
        TinyGrailManager.addListener(tinyGrailListener)
    }

    override fun onDestroyView() {
        TinyGrailManager.removeListener(tinyGrailListener)
        super.onDestroyView()
    }

    private fun syncTinyGrailTab() {
        val v = view ?: return
        val adapter = pagerAdapter ?: return
        val enabled = TinyGrailManager.isEnabled()
        if (adapter.includeTinyGrailTab != enabled) {
            if (!enabled && item_pager?.currentItem == RakuenPagerAdapter.TINYGRAIL_TAB_POS) {
                item_pager?.currentItem = 0
            }
            adapter.includeTinyGrailTab = enabled
            adapter.notifyDataSetChanged()
            setupCustomTabs(v)
        }
    }

    private fun setupCustomTabs(view: View) {
        val adapter = pagerAdapter ?: return
        val topicTab = LayoutInflater.from(view.context).inflate(R.layout.item_rakuen_tab, item_tabs, false)
        val popup = PopupMenu(view.context, topicTab)
        popup.menuInflater.inflate(R.menu.list_topic_filter, popup.menu)
        popup.setOnMenuItemClickListener {
            if (selectedFilter != it.itemId) adapter.reset(1)
            selectedFilter = it.itemId
            topicTab.item_filter.text = it.title
            adapter.loadTopicList()
            true
        }
        topicTab.item_filter.text = popup.menu.findItem(selectedFilter)?.title
        topicTab.setOnClickListener {
            if (item_pager?.currentItem != 1) item_pager?.currentItem = 1
            else {
                ResourceUtil.checkMenu(view.context, popup.menu) {
                    selectedFilter == it.itemId
                }
                popup.show()
            }
        }
        item_tabs?.getTabAt(1)?.customView = topicTab

        if (adapter.includeTinyGrailTab) {
            val tgTab = LayoutInflater.from(view.context).inflate(R.layout.item_rakuen_tab, item_tabs, false)
            val tgPopup = PopupMenu(view.context, tgTab)
            tinyGrailMenuItems.forEach { (id, title) ->
                tgPopup.menu.add(0, id, id, title)
            }
            tgPopup.menu.add(1, MENU_OPEN_MY_TINYGRAIL, 100, getString(R.string.tinygrail_my_title))
            tgPopup.setOnMenuItemClickListener { item ->
                if (item.itemId == MENU_OPEN_MY_TINYGRAIL) {
                    TinyGrailActivity.startActivity(view.context)
                } else {
                    if (selectedTinyGrailFilter != item.itemId) adapter.reset(RakuenPagerAdapter.TINYGRAIL_TAB_POS)
                    selectedTinyGrailFilter = item.itemId
                    tgTab.item_filter.text = item.title
                    adapter.loadTinyGrailList()
                }
                true
            }
            val currentLabel = tinyGrailMenuItems.firstOrNull { it.first == selectedTinyGrailFilter }?.second
                ?: getString(R.string.tinygrail_title)
            tgTab.item_filter.text = if (selectedTinyGrailFilter == RakuenPagerAdapter.TG_FILTER_RECENT) {
                getString(R.string.tinygrail_title)
            } else {
                currentLabel
            }
            tgTab.setOnClickListener {
                if (item_pager?.currentItem != RakuenPagerAdapter.TINYGRAIL_TAB_POS) {
                    item_pager?.currentItem = RakuenPagerAdapter.TINYGRAIL_TAB_POS
                } else {
                    ResourceUtil.checkMenu(view.context, tgPopup.menu) {
                        selectedTinyGrailFilter == it.itemId
                    }
                    tgPopup.show()
                }
            }
            item_tabs?.getTabAt(RakuenPagerAdapter.TINYGRAIL_TAB_POS)?.customView = tgTab
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        item_pager?.currentItem?.let {
            outState.putInt("rakuen_fragment_item_index", it)
        }
        outState.putInt("rakuen_fragment_filter_index", selectedFilter)
        outState.putInt("rakuen_fragment_tg_filter_index", selectedTinyGrailFilter)
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        savedInstanceState?.getInt("rakuen_fragment_item_index")?.let { idx ->
            val maxIdx = (pagerAdapter?.count ?: 1) - 1
            item_pager?.currentItem = idx.coerceIn(0, maxIdx.coerceAtLeast(0))
        }
        savedInstanceState?.getInt("rakuen_fragment_filter_index")?.let {
            selectedFilter = it
        }
        savedInstanceState?.getInt("rakuen_fragment_tg_filter_index")?.let {
            selectedTinyGrailFilter = it
        }
    }

    override fun onCreateOptionsMenu(menu: Menu) {
        super.onCreateOptionsMenu(menu)
        menu.add(R.string.new_topic_title).setIcon(R.drawable.ic_add).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            .setOnMenuItemClickListener {
                context?.let { soko.ekibun.bangumi.ui.topic.NewTopicActivity.startRakuen(it) }
                true
            }
    }

    override fun onSelect() {
        syncTinyGrailTab()
        refresh()
    }

    override fun onUserChange() {
        pagerAdapter?.reset(RakuenPagerAdapter.TINYGRAIL_TAB_POS)
    }

    companion object {
        private const val MENU_OPEN_MY_TINYGRAIL = 999
    }
}
