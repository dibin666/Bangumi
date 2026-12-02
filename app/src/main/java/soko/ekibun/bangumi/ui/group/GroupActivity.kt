package soko.ekibun.bangumi.ui.group

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.android.synthetic.main.content_list_page.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.GroupInfo
import soko.ekibun.bangumi.ui.subject.TopicAdapter
import soko.ekibun.bangumi.ui.topic.TopicActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 小组主页/讨论区原生页面 (/group/{id}, /group/{id}/forum)
 */
class GroupActivity : BaseFragmentActivity(R.layout.content_list_page) {
    private val groupId by lazy { intent.getStringExtra(EXTRA_GROUP_ID).orEmpty() }
    private val adapter = TopicAdapter()
    private var groupInfo: GroupInfo? = null
    private var page = 1
    private var headerView: LinearLayout? = null
    private var headerDesc: TextView? = null

    private val groupUrl get() = "${Bangumi.SERVER}/group/$groupId"

    override fun onViewCreated(view: View) {
        title = groupId.ifEmpty { getString(R.string.group_title) }
        collapsibleAppBarHelper.onTitleClickListener = {
            if (item_list.canScrollVertically(-1)) {
                item_list.stopScroll()
                item_list.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, groupUrl)
            }
        }

        item_list.layoutManager = LinearLayoutManager(this)
        item_list.adapter = adapter
        adapter.setEmptyView(LayoutInflater.from(this).inflate(R.layout.view_empty, item_list, false))
        adapter.isUseEmpty = false

        val pad = ResourceUtil.toPixels(16f)
        val descText = TextView(this).apply {
            setPadding(pad, ResourceUtil.toPixels(8f), pad, ResourceUtil.toPixels(10f))
            textSize = 13f
            maxLines = 4
            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
            setOnClickListener {
                maxLines = if (maxLines == 4) Int.MAX_VALUE else 4
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(descText)
            visibility = View.GONE
        }
        headerView = header
        headerDesc = descText

        adapter.setOnItemClickListener { _, _, position ->
            val topic = adapter.data.getOrNull(position) ?: return@setOnItemClickListener
            TopicActivity.startActivity(this, topic)
        }

        item_swipe.setOnRefreshListener { loadPage(refresh = true) }
        adapter.loadMoreModule.setOnLoadMoreListener { loadPage(refresh = false) }

        val listPaddingBottom = item_list.paddingBottom
        view.setOnApplyWindowInsetsListener { _, insets ->
            item_list.setPadding(
                item_list.paddingLeft,
                item_list.paddingTop,
                item_list.paddingRight,
                listPaddingBottom + insets.systemWindowInsetBottom
            )
            insets.consumeSystemWindowInsets()
        }

        loadPage(refresh = true)
    }

    private fun loadPage(refresh: Boolean) {
        if (refresh) {
            page = 1
            item_swipe.isRefreshing = true
        }
        val reqPage = page
        subscribe({
            if (refresh) adapter.isUseEmpty = true
            else adapter.loadMoreModule.loadMoreFail()
        }, {
            item_swipe.isRefreshing = false
        }, "group_load") {
            val info = GroupInfo.getGroup(groupId, reqPage)
            if (refresh) {
                groupInfo = info
                if (info.title.isNotEmpty()) title = info.title
                if (!info.description.isNullOrEmpty()) {
                    headerDesc?.text = info.description
                    headerView?.visibility = View.VISIBLE
                    if (adapter.headerLayoutCount == 0) {
                        headerView?.let { adapter.setHeaderView(it) }
                    }
                }
                adapter.isUseEmpty = true
                adapter.setNewInstance(info.topics.toMutableList())
            } else {
                val existingIds = adapter.data.map { it.id }.toSet()
                val fresh = info.topics.filter { it.id !in existingIds }
                if (fresh.isNotEmpty()) {
                    adapter.addData(fresh)
                } else {
                    adapter.loadMoreModule.loadMoreEnd()
                    return@subscribe
                }
            }
            if (info.topics.isEmpty()) {
                adapter.loadMoreModule.loadMoreEnd()
            } else {
                page = reqPage + 1
                adapter.loadMoreModule.loadMoreComplete()
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menu?.add(0, MENU_NEW_TOPIC, 0, R.string.new_topic_title)
            ?.setIcon(R.drawable.ic_add)
            ?.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menuInflater.inflate(R.menu.action_web, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_NEW_TOPIC -> {
                soko.ekibun.bangumi.ui.topic.NewTopicActivity.startGroup(
                    this,
                    groupId,
                    groupInfo?.title ?: title?.toString().orEmpty()
                )
                return true
            }
            R.id.action_share -> {
                AppUtil.shareString(this, "${groupInfo?.title ?: title} $groupUrl")
                return true
            }
            R.id.action_refresh -> {
                loadPage(refresh = true)
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, groupUrl)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val MENU_NEW_TOPIC = 1001
        private const val EXTRA_GROUP_ID = "extraGroupId"

        fun startActivity(context: Context, groupId: String) {
            context.startActivity(parseIntent(context, groupId))
        }

        fun parseIntent(context: Context, groupId: String): Intent {
            return Intent(context, GroupActivity::class.java).apply {
                putExtra(EXTRA_GROUP_ID, groupId)
            }
        }
    }
}
