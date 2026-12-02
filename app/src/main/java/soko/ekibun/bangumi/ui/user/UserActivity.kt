package soko.ekibun.bangumi.ui.user

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.request.RequestOptions
import kotlinx.android.synthetic.main.content_list_page.view.*
import kotlinx.android.synthetic.main.content_user.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Collection
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.api.bangumi.bean.TimeLine
import soko.ekibun.bangumi.api.bangumi.bean.UserInfo
import soko.ekibun.bangumi.api.bangumi.bean.UserProfile
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.main.fragment.home.fragment.timeline.TimeLineAdapter
import soko.ekibun.bangumi.ui.pm.PmDetailActivity
import soko.ekibun.bangumi.ui.search.SearchAdapter
import soko.ekibun.bangumi.ui.subject.SubjectActivity
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailUserPanelView
import soko.ekibun.bangumi.ui.topic.PhotoPagerAdapter
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.view.FixSwipeRefreshLayout
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.HttpUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 用户主页原生页面 (/user/{username}, /user/{username}/timeline, /{type}/list/{username}/{status})
 */
class UserActivity : BaseFragmentActivity(R.layout.content_user) {
    private val username by lazy { intent.getStringExtra(EXTRA_USERNAME).orEmpty() }
    private val defaultTab by lazy { intent.getIntExtra(EXTRA_TAB, TAB_TIMELINE) }
    private var selectedSubjectType = Subject.TYPE_ANIME
    private var selectedStatus = Collection.STATUS_DO

    private var profile: UserProfile? = null
    private var bottomInset = 0

    private var timelineSwipe: FixSwipeRefreshLayout? = null
    private var timelineList: RecyclerView? = null
    private val timelineAdapter = TimeLineAdapter()
    private var timelinePage = 1

    private var collectionSwipe: FixSwipeRefreshLayout? = null
    private var collectionList: RecyclerView? = null
    private var collectionFilterLabel: TextView? = null
    private val collectionAdapter = SearchAdapter()
    private var collectionPage = 1

    private var tinyGrailPanel: TinyGrailUserPanelView? = null
    private val tinyGrailEnabled get() = TinyGrailManager.isEnabled()

    private val subjectTypes = listOf(
        Subject.TYPE_ANIME to R.string.anime,
        Subject.TYPE_BOOK to R.string.book,
        Subject.TYPE_MUSIC to R.string.music,
        Subject.TYPE_GAME to R.string.game,
        Subject.TYPE_REAL to R.string.real
    )

    private val collectionStatuses = listOf(
        Collection.STATUS_DO,
        Collection.STATUS_COLLECT,
        Collection.STATUS_WISH,
        Collection.STATUS_ON_HOLD,
        Collection.STATUS_DROPPED
    )

    private val userUrl get() = "${Bangumi.SERVER}/user/$username"

    override fun onViewCreated(view: View) {
        selectedSubjectType = intent.getStringExtra(EXTRA_SUBJECT_TYPE)?.takeIf { it.isNotEmpty() }
            ?: Subject.TYPE_ANIME
        selectedStatus = intent.getStringExtra(EXTRA_COLLECTION_STATUS)?.takeIf { it.isNotEmpty() }
            ?: Collection.STATUS_DO

        title = username
        user_name.text = username
        user_handle.text = "@$username"

        collapsibleAppBarHelper.onTitleClickListener = {
            val activeList = when (item_pager.currentItem) {
                TAB_TIMELINE -> timelineList
                TAB_COLLECTION -> collectionList
                else -> tinyGrailPanel?.recyclerView
            }
            if (activeList?.canScrollVertically(-1) == true) {
                activeList.stopScroll()
                activeList.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, userUrl)
            }
        }

        btn_user_pm.setOnClickListener { openComposePm() }

        val tabTitles = ArrayList<String>().apply {
            add(getString(R.string.timeline))
            add(getString(R.string.collect))
            if (tinyGrailEnabled) add(getString(R.string.tinygrail_title))
        }
        item_pager.offscreenPageLimit = tabTitles.size
        item_pager.adapter = object : PagerAdapter() {
            override fun getCount(): Int = tabTitles.size
            override fun getPageTitle(position: Int): CharSequence = tabTitles[position]
            override fun isViewFromObject(v: View, obj: Any): Boolean = v === obj

            override fun instantiateItem(container: ViewGroup, position: Int): Any {
                return when (position) {
                    TAB_TIMELINE -> {
                        val pageView = LayoutInflater.from(container.context)
                            .inflate(R.layout.content_list_page, container, false)
                        timelineSwipe = pageView.item_swipe
                        timelineList = pageView.item_list
                        pageView.item_list.layoutManager = LinearLayoutManager(this@UserActivity)
                        timelineAdapter.setEmptyView(
                            LayoutInflater.from(container.context).inflate(R.layout.view_empty, pageView.item_list, false)
                        )
                        timelineAdapter.isUseEmpty = false
                        pageView.item_list.adapter = timelineAdapter
                        pageView.item_list.setPadding(0, pageView.item_list.paddingTop, 0, bottomInset)
                        pageView.item_swipe.setOnRefreshListener { loadTimeline(refresh = true) }
                        timelineAdapter.loadMoreModule.setOnLoadMoreListener { loadTimeline(refresh = false) }
                        container.addView(pageView)
                        loadTimeline(refresh = true)
                        pageView
                    }
                    TAB_COLLECTION -> {
                        val wrapper = LinearLayout(container.context).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                        val filterBar = TextView(container.context).apply {
                            val padH = ResourceUtil.toPixels(16f)
                            val padV = ResourceUtil.toPixels(10f)
                            setPadding(padH, padV, padH, padV)
                            setTextColor(ResourceUtil.resolveColorAttr(context, R.attr.colorAccent))
                            ResourceUtil.resolveDrawableRes(context, android.R.attr.selectableItemBackground)
                                .takeIf { it != 0 }?.let { setBackgroundResource(it) }
                            setOnClickListener { showCollectionFilterMenu(this) }
                        }
                        collectionFilterLabel = filterBar
                        updateFilterLabel()
                        wrapper.addView(
                            filterBar,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        )

                        val pageView = LayoutInflater.from(container.context)
                            .inflate(R.layout.content_list_page, wrapper, false)
                        collectionSwipe = pageView.item_swipe
                        collectionList = pageView.item_list
                        pageView.item_list.layoutManager = LinearLayoutManager(this@UserActivity)
                        collectionAdapter.setEmptyView(
                            LayoutInflater.from(container.context).inflate(R.layout.view_empty, pageView.item_list, false)
                        )
                        collectionAdapter.isUseEmpty = false
                        collectionAdapter.setOnItemClickListener { _, _, idx ->
                            collectionAdapter.data.getOrNull(idx)?.let { SubjectActivity.startActivity(this@UserActivity, it) }
                        }
                        pageView.item_list.adapter = collectionAdapter
                        pageView.item_list.setPadding(0, pageView.item_list.paddingTop, 0, bottomInset)
                        pageView.item_swipe.setOnRefreshListener { loadCollections(refresh = true) }
                        collectionAdapter.loadMoreModule.setOnLoadMoreListener { loadCollections(refresh = false) }
                        wrapper.addView(
                            pageView,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                0,
                                1f
                            )
                        )
                        container.addView(wrapper)
                        loadCollections(refresh = true)
                        wrapper
                    }
                    else -> {
                        val panel = TinyGrailUserPanelView(
                            activity = this@UserActivity,
                            usernameProvider = { username },
                            includeSelfPrivateTabs = false
                        )
                        tinyGrailPanel = panel
                        panel.recyclerView.setPadding(0, panel.recyclerView.paddingTop, 0, bottomInset)
                        container.addView(panel.rootView)
                        panel.reload(refreshAssets = true)
                        panel.rootView
                    }
                }
            }

            override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
                container.removeView(obj as View)
                if (position == TAB_TINYGRAIL) tinyGrailPanel = null
            }
        }
        item_tabs.setupWithViewPager(item_pager)
        item_pager.currentItem = defaultTab.coerceIn(0, tabTitles.size - 1)

        view.setOnApplyWindowInsetsListener { _, insets ->
            bottomInset = insets.systemWindowInsetBottom
            timelineList?.setPadding(0, timelineList?.paddingTop ?: 0, 0, bottomInset)
            collectionList?.setPadding(0, collectionList?.paddingTop ?: 0, 0, bottomInset)
            tinyGrailPanel?.recyclerView?.setPadding(0, tinyGrailPanel?.recyclerView?.paddingTop ?: 0, 0, bottomInset)
            insets.consumeSystemWindowInsets()
        }

        loadProfile()
    }

    private fun updateFilterLabel() {
        val typeRes = subjectTypes.firstOrNull { it.first == selectedSubjectType }?.second ?: R.string.anime
        val statusIdx = collectionStatuses.indexOf(selectedStatus).coerceAtLeast(0)
        val statusResId = Collection.getStatusNamesRes(selectedSubjectType)
        val statusOrder = listOf(2, 1, 0, 3, 4) // do, collect, wish, on_hold, dropped -> array index
        val statusName = resources.getStringArray(statusResId).getOrNull(statusOrder[statusIdx]) ?: selectedStatus
        collectionFilterLabel?.text = "${getString(typeRes)} · $statusName ▾"
    }

    private fun showCollectionFilterMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val statusRes = Collection.getStatusNamesRes(selectedSubjectType)
        val statusNames = resources.getStringArray(statusRes)
        val statusOrder = listOf(2, 1, 0, 3, 4)

        subjectTypes.forEachIndexed { idx, (_, titleRes) ->
            popup.menu.add(1, idx, idx, getString(titleRes))
        }
        collectionStatuses.forEachIndexed { idx, _ ->
            popup.menu.add(2, 100 + idx, 100 + idx, statusNames.getOrNull(statusOrder[idx]) ?: "")
        }
        popup.setOnMenuItemClickListener { item ->
            if (item.groupId == 1) {
                selectedSubjectType = subjectTypes[item.itemId].first
            } else if (item.groupId == 2) {
                selectedStatus = collectionStatuses[item.itemId - 100]
            }
            updateFilterLabel()
            loadCollections(refresh = true)
            true
        }
        popup.show()
    }

    private fun loadProfile() {
        subscribe({}, {}, "user_profile") {
            val p = UserProfile.getProfile(username)
            profile = p
            title = p.user.name ?: username
            user_name.text = p.user.name ?: username
            user_handle.text = buildString {
                append("@${p.user.username ?: username}")
                if (p.joinDate.isNotEmpty()) append(" · ${p.joinDate}")
            }
            if (p.bio.isNotEmpty()) {
                user_bio.visibility = View.VISIBLE
                user_bio.text = p.bio
            } else {
                user_bio.visibility = View.GONE
            }
            val isSelf = UserModel.current()?.username == p.user.username
            btn_user_pm.visibility = if (!isSelf && HttpUtil.formhash.isNotEmpty() && !p.pmUid.isNullOrEmpty()) {
                View.VISIBLE
            } else View.GONE

            val avatarUrl = Images.getImage(p.user.avatar)
            if (avatarUrl.isNotEmpty()) {
                GlideUtil.with(user_avatar)
                    ?.load(avatarUrl)
                    ?.apply(
                        RequestOptions.circleCropTransform()
                            .error(R.drawable.err_404)
                            .placeholder(R.drawable.placeholder_round)
                    )
                    ?.into(user_avatar)
                user_avatar.setOnClickListener {
                    PhotoPagerAdapter.showWindow(
                        user_avatar,
                        listOf(Images.large(p.user.avatar)),
                        listOf(user_avatar.drawable)
                    )
                }
            }
        }
    }

    private fun loadTimeline(refresh: Boolean) {
        if (refresh) {
            timelinePage = 1
            timelineSwipe?.isRefreshing = true
        }
        val reqPage = timelinePage
        val targetUser = profile?.user ?: UserInfo(username = username)
        subscribe({
            if (refresh) timelineAdapter.isUseEmpty = true
            else timelineAdapter.loadMoreModule.loadMoreFail()
        }, {
            timelineSwipe?.isRefreshing = false
        }, "user_timeline") {
            val data = TimeLine.getList("all", reqPage, targetUser, global = false)
            if (refresh) {
                timelineAdapter.isUseEmpty = true
                timelineAdapter.setNewInstance(data.toMutableList())
            } else {
                val filtered = data.toMutableList()
                val lastHeader = timelineAdapter.data.lastOrNull { it.isHeader }?.header
                if (filtered.firstOrNull()?.isHeader == true && filtered.first().header == lastHeader) {
                    filtered.removeAt(0)
                }
                timelineAdapter.addData(filtered)
            }
            if (data.none { !it.isHeader }) {
                timelineAdapter.loadMoreModule.loadMoreEnd()
            } else {
                timelinePage = reqPage + 1
                timelineAdapter.loadMoreModule.loadMoreComplete()
            }
        }
    }

    private fun loadCollections(refresh: Boolean) {
        if (refresh) {
            collectionPage = 1
            collectionSwipe?.isRefreshing = true
        }
        val reqPage = collectionPage
        subscribe({
            if (refresh) collectionAdapter.isUseEmpty = true
            else collectionAdapter.loadMoreModule.loadMoreFail()
        }, {
            collectionSwipe?.isRefreshing = false
        }, "user_collections") {
            val items = Bangumi.getCollectionList(selectedSubjectType, username, selectedStatus, reqPage)
                .map { it.copy(type = selectedSubjectType) }
            if (refresh) {
                collectionAdapter.isUseEmpty = true
                collectionAdapter.setNewInstance(items.toMutableList())
            } else if (items.isNotEmpty()) {
                collectionAdapter.addData(items)
            }
            if (items.isEmpty()) {
                collectionAdapter.loadMoreModule.loadMoreEnd()
            } else {
                collectionPage = reqPage + 1
                collectionAdapter.loadMoreModule.loadMoreComplete()
            }
        }
    }

    private fun openComposePm() {
        val uid = profile?.pmUid ?: username
        PmDetailActivity.startCompose(this, uid, profile?.user?.name ?: username)
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_user, menu)
        val isSelf = UserModel.current()?.username == username
        menu?.findItem(R.id.action_pm)?.isVisible = !isSelf && HttpUtil.formhash.isNotEmpty()
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_pm -> {
                openComposePm()
                return true
            }
            R.id.action_share -> {
                AppUtil.shareString(this, "${profile?.user?.name ?: username} $userUrl")
                return true
            }
            R.id.action_refresh -> {
                loadProfile()
                when (item_pager.currentItem) {
                    TAB_TIMELINE -> loadTimeline(refresh = true)
                    TAB_COLLECTION -> loadCollections(refresh = true)
                    else -> tinyGrailPanel?.reload(refreshAssets = true)
                }
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, userUrl)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        const val TAB_TIMELINE = 0
        const val TAB_COLLECTION = 1
        const val TAB_TINYGRAIL = 2

        private const val EXTRA_USERNAME = "extraUsername"
        private const val EXTRA_TAB = "extraTab"
        private const val EXTRA_SUBJECT_TYPE = "extraSubjectType"
        private const val EXTRA_COLLECTION_STATUS = "extraCollectionStatus"

        fun startActivity(context: Context, user: UserInfo) {
            val uname = user.username ?: return
            context.startActivity(parseIntent(context, uname))
        }

        fun parseIntent(
            context: Context,
            username: String,
            tab: Int = TAB_TIMELINE,
            subjectType: String? = null,
            collectionStatus: String? = null
        ): Intent {
            return Intent(context, UserActivity::class.java).apply {
                putExtra(EXTRA_USERNAME, username)
                putExtra(EXTRA_TAB, tab)
                if (!subjectType.isNullOrEmpty()) putExtra(EXTRA_SUBJECT_TYPE, subjectType)
                if (!collectionStatus.isNullOrEmpty()) putExtra(EXTRA_COLLECTION_STATUS, collectionStatus)
            }
        }
    }
}
