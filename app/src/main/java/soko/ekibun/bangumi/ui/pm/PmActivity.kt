package soko.ekibun.bangumi.ui.pm

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.request.RequestOptions
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.module.LoadMoreModule
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import kotlinx.android.synthetic.main.content_list_page.view.*
import kotlinx.android.synthetic.main.content_tab_pager.*
import kotlinx.android.synthetic.main.item_pm.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.PmItem
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil

/**
 * 短信收件箱/发件箱原生页面 (/pm, /pm/inbox.chii, /pm/outbox.chii)
 */
class PmActivity : BaseFragmentActivity(R.layout.content_tab_pager) {
    private val defaultBox by lazy { intent.getStringExtra(EXTRA_BOX) ?: PmItem.BOX_INBOX }
    private var bottomInset = 0
    private val pageHolders = HashMap<Int, PageHolder>()

    private data class PageHolder(
        val box: String,
        val swipe: FixSwipeRefreshLayout,
        val list: RecyclerView,
        val adapter: PmAdapter,
        var page: Int = 1
    )

    override fun onViewCreated(view: View) {
        title = getString(R.string.notify_inbox)
        collapsibleAppBarHelper.onTitleClickListener = {
            val currentList = pageHolders[item_pager.currentItem]?.list
            if (currentList?.canScrollVertically(-1) == true) {
                currentList.stopScroll()
                currentList.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, currentBoxUrl())
            }
        }

        val tabs = listOf(
            getString(R.string.notify_inbox) to PmItem.BOX_INBOX,
            getString(R.string.notify_outbox) to PmItem.BOX_OUTBOX
        )

        item_pager.adapter = object : PagerAdapter() {
            override fun getCount(): Int = tabs.size
            override fun getPageTitle(position: Int): CharSequence = tabs[position].first
            override fun isViewFromObject(v: View, obj: Any): Boolean = v === obj

            override fun instantiateItem(container: ViewGroup, position: Int): Any {
                val pageView = LayoutInflater.from(container.context)
                    .inflate(R.layout.content_list_page, container, false)
                val box = tabs[position].second
                pageView.item_list.layoutManager = LinearLayoutManager(this@PmActivity)
                val adapter = PmAdapter()
                adapter.setEmptyView(
                    LayoutInflater.from(container.context).inflate(R.layout.view_empty, pageView.item_list, false)
                )
                adapter.isUseEmpty = false
                adapter.addChildClickViewIds(R.id.item_avatar)
                adapter.setOnItemClickListener { _, _, idx ->
                    val item = adapter.data.getOrNull(idx) ?: return@setOnItemClickListener
                    PmDetailActivity.startActivity(this@PmActivity, item.url, item.user.name ?: item.title)
                }
                adapter.setOnItemChildClickListener { _, v, idx ->
                    if (v.id == R.id.item_avatar) {
                        val item = adapter.data.getOrNull(idx) ?: return@setOnItemChildClickListener
                        if (!item.user.username.isNullOrEmpty()) {
                            WebActivity.launchUrl(this@PmActivity, item.user.url, "")
                        }
                    }
                }
                pageView.item_list.adapter = adapter
                pageView.item_list.setPadding(0, pageView.item_list.paddingTop, 0, bottomInset)
                val holder = PageHolder(box, pageView.item_swipe, pageView.item_list, adapter)
                pageHolders[position] = holder
                pageView.item_swipe.setOnRefreshListener { loadPage(position, refresh = true) }
                adapter.loadMoreModule.setOnLoadMoreListener { loadPage(position, refresh = false) }
                container.addView(pageView)
                loadPage(position, refresh = true)
                return pageView
            }

            override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
                pageHolders.remove(position)
                container.removeView(obj as View)
            }
        }
        item_tabs.setupWithViewPager(item_pager)
        item_pager.currentItem = if (defaultBox == PmItem.BOX_OUTBOX) 1 else 0

        view.setOnApplyWindowInsetsListener { _, insets ->
            bottomInset = insets.systemWindowInsetBottom
            pageHolders.values.forEach { h ->
                h.list.setPadding(0, h.list.paddingTop, 0, bottomInset)
            }
            insets.consumeSystemWindowInsets()
        }
    }

    private fun currentBoxUrl(): String {
        return if (item_pager?.currentItem == 1) "${Bangumi.SERVER}/pm/outbox.chii" else "${Bangumi.SERVER}/pm/inbox.chii"
    }

    private fun loadPage(position: Int, refresh: Boolean) {
        val holder = pageHolders[position] ?: return
        if (refresh) {
            holder.page = 1
            holder.swipe.isRefreshing = true
        }
        val requestPage = holder.page
        subscribe({
            if (refresh) holder.adapter.isUseEmpty = true
            else holder.adapter.loadMoreModule.loadMoreFail()
        }, {
            holder.swipe.isRefreshing = false
        }, "pm_load_$position") {
            val items = PmItem.getList(holder.box, requestPage)
            if (refresh) {
                holder.adapter.isUseEmpty = true
                holder.adapter.setNewInstance(items.toMutableList())
            } else if (items.isNotEmpty()) {
                val existingIds = holder.adapter.data.map { it.id }.toSet()
                val fresh = items.filter { it.id !in existingIds }
                if (fresh.isNotEmpty()) {
                    holder.adapter.addData(fresh)
                } else {
                    holder.adapter.loadMoreModule.loadMoreEnd()
                    return@subscribe
                }
            }
            if (items.isEmpty()) {
                holder.adapter.loadMoreModule.loadMoreEnd()
            } else {
                holder.page = requestPage + 1
                holder.adapter.loadMoreModule.loadMoreComplete()
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_web, menu)
        menu?.findItem(R.id.action_share)?.isVisible = false
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_refresh -> {
                loadPage(item_pager.currentItem, refresh = true)
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, currentBoxUrl())
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    class PmAdapter(data: MutableList<PmItem>? = null) :
        BaseQuickAdapter<PmItem, BaseViewHolder>(R.layout.item_pm, data), LoadMoreModule {

        override fun convert(holder: BaseViewHolder, item: PmItem) {
            holder.itemView.item_user.text = item.user.name.orEmpty().ifEmpty { item.title }
            holder.itemView.item_time.text = item.time
            holder.itemView.item_title.text = item.title
            holder.itemView.item_title.visibility = if (item.title.isEmpty()) View.GONE else View.VISIBLE
            holder.itemView.item_content.text = item.content
            holder.itemView.item_content.visibility =
                if (item.content.isEmpty() || item.content == item.title) View.GONE else View.VISIBLE
            holder.itemView.item_unread_dot.visibility = if (item.isNew) View.VISIBLE else View.GONE

            GlideUtil.with(holder.itemView.item_avatar)
                ?.load(Images.small(item.user.avatar))
                ?.apply(
                    RequestOptions.circleCropTransform()
                        .error(R.drawable.err_404)
                        .placeholder(R.drawable.placeholder_round)
                )
                ?.into(holder.itemView.item_avatar)
        }
    }

    companion object {
        private const val EXTRA_BOX = "extraBox"

        fun startActivity(context: Context, box: String = PmItem.BOX_INBOX) {
            context.startActivity(parseIntent(context, box))
        }

        fun parseIntent(context: Context, box: String = PmItem.BOX_INBOX): Intent {
            return Intent(context, PmActivity::class.java).apply {
                putExtra(EXTRA_BOX, box)
            }
        }
    }
}
