package soko.ekibun.bangumi.ui.notify

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.request.RequestOptions
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import kotlinx.android.synthetic.main.content_list_page.view.*
import kotlinx.android.synthetic.main.content_tab_pager.*
import kotlinx.android.synthetic.main.item_notify.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.NotifyItem
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 电波提醒原生页面 (/notify, /notify/all)
 */
class NotifyActivity : BaseFragmentActivity(R.layout.content_tab_pager) {
    private val unreadOnly by lazy { intent.getBooleanExtra(EXTRA_UNREAD_ONLY, false) }
    private var clearHref: String? = null
    private var bottomInset = 0
    private val pageHolders = HashMap<Int, PageHolder>()

    private data class PageHolder(
        val unread: Boolean,
        val swipe: FixSwipeRefreshLayout,
        val list: RecyclerView,
        val adapter: NotifyAdapter
    )

    override fun onViewCreated(view: View) {
        title = getString(R.string.notify_notify)
        collapsibleAppBarHelper.onTitleClickListener = {
            val currentList = pageHolders[item_pager.currentItem]?.list
            if (currentList?.canScrollVertically(-1) == true) {
                currentList.stopScroll()
                currentList.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, currentPageUrl())
            }
        }

        val tabs = listOf(
            getString(R.string.notify_unread) to true,
            getString(R.string.notify_all) to false
        )
        item_pager.adapter = object : PagerAdapter() {
            override fun getCount(): Int = tabs.size
            override fun getPageTitle(position: Int): CharSequence = tabs[position].first
            override fun isViewFromObject(v: View, obj: Any): Boolean = v === obj

            override fun instantiateItem(container: ViewGroup, position: Int): Any {
                val pageView = LayoutInflater.from(container.context)
                    .inflate(R.layout.content_list_page, container, false)
                val isUnreadTab = tabs[position].second
                pageView.item_list.layoutManager = LinearLayoutManager(this@NotifyActivity)
                val adapter = NotifyAdapter()
                adapter.setEmptyView(
                    LayoutInflater.from(container.context).inflate(R.layout.view_empty, pageView.item_list, false)
                )
                adapter.isUseEmpty = false
                adapter.addChildClickViewIds(R.id.item_avatar)
                adapter.setOnItemClickListener { _, _, idx ->
                    val item = adapter.data.getOrNull(idx) ?: return@setOnItemClickListener
                    WebActivity.launchUrl(this@NotifyActivity, item.href, "")
                }
                adapter.setOnItemChildClickListener { _, v, idx ->
                    if (v.id == R.id.item_avatar) {
                        val item = adapter.data.getOrNull(idx) ?: return@setOnItemChildClickListener
                        WebActivity.launchUrl(this@NotifyActivity, item.user.url, "")
                    }
                }
                pageView.item_list.adapter = adapter
                pageView.item_list.setPadding(0, pageView.item_list.paddingTop, 0, bottomInset)
                val holder = PageHolder(isUnreadTab, pageView.item_swipe, pageView.item_list, adapter)
                pageHolders[position] = holder
                pageView.item_swipe.setOnRefreshListener { loadPage(position) }
                container.addView(pageView)
                loadPage(position)
                return pageView
            }

            override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
                pageHolders.remove(position)
                container.removeView(obj as View)
            }
        }
        item_tabs.setupWithViewPager(item_pager)
        item_pager.currentItem = if (unreadOnly) 0 else 1

        view.setOnApplyWindowInsetsListener { _, insets ->
            bottomInset = insets.systemWindowInsetBottom
            pageHolders.values.forEach { h ->
                h.list.setPadding(0, h.list.paddingTop, 0, bottomInset)
            }
            insets.consumeSystemWindowInsets()
        }
    }

    private fun currentPageUrl(): String {
        return if (item_pager?.currentItem == 0) "${Bangumi.SERVER}/notify" else "${Bangumi.SERVER}/notify/all"
    }

    private fun loadPage(position: Int) {
        val holder = pageHolders[position] ?: return
        holder.swipe.isRefreshing = true
        subscribe({
            holder.adapter.isUseEmpty = true
        }, {
            holder.swipe.isRefreshing = false
        }, "notify_load_$position") {
            val result = NotifyItem.getList(unreadOnly = holder.unread)
            if (!result.clearHref.isNullOrEmpty()) clearHref = result.clearHref
            holder.adapter.isUseEmpty = true
            holder.adapter.setNewInstance(result.items.toMutableList())
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_notify, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_clear_notify -> {
                subscribe {
                    NotifyItem.clearAll(clearHref)
                    Toast.makeText(this@NotifyActivity, R.string.notify_cleared, Toast.LENGTH_SHORT).show()
                    loadPage(0)
                    loadPage(1)
                }
                return true
            }
            R.id.action_refresh -> {
                loadPage(item_pager.currentItem)
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, currentPageUrl())
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    class NotifyAdapter(data: MutableList<NotifyItem>? = null) :
        BaseQuickAdapter<NotifyItem, BaseViewHolder>(R.layout.item_notify, data) {

        override fun convert(holder: BaseViewHolder, item: NotifyItem) {
            val ctx = holder.itemView.context
            val accentColor = ResourceUtil.resolveColorAttr(ctx, R.attr.colorAccent)
            val sb = SpannableStringBuilder()
            val userName = item.user.name.orEmpty()
            if (userName.isNotEmpty()) {
                val start = sb.length
                sb.append(userName)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append(" ")
            }
            if (item.message.isNotEmpty()) sb.append(item.message)
            if (item.title.isNotEmpty()) {
                val start = sb.length
                sb.append(item.title)
                sb.setSpan(ForegroundColorSpan(accentColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (item.message2.isNotEmpty()) sb.append(item.message2)

            holder.itemView.item_content.text = sb
            holder.itemView.item_unread_dot.visibility = if (item.isUnread) View.VISIBLE else View.GONE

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
        private const val EXTRA_UNREAD_ONLY = "extraUnreadOnly"

        fun startActivity(context: Context, unreadOnly: Boolean = false) {
            context.startActivity(parseIntent(context, unreadOnly))
        }

        fun parseIntent(context: Context, unreadOnly: Boolean = false): Intent {
            return Intent(context, NotifyActivity::class.java).apply {
                putExtra(EXTRA_UNREAD_ONLY, unreadOnly)
            }
        }
    }
}
