package soko.ekibun.bangumi.ui.subject

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.android.synthetic.main.content_list_page.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.api.bangumi.bean.SubjectSub
import soko.ekibun.bangumi.ui.search.MonoAdapter
import soko.ekibun.bangumi.ui.search.SearchAdapter
import soko.ekibun.bangumi.ui.topic.TopicActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.ResourceUtil
import java.net.URLEncoder

/**
 * 条目子页面、标签条目列表与目录详情原生页面
 * 支持：讨论版(board)、长评(reviews)、全部角色(characters)、制作人员(persons)、
 * 收藏/好友评分(collections)、标签(tag)、目录(index)
 */
class SubjectSubActivity : BaseFragmentActivity(R.layout.content_list_page) {
    private val mode by lazy { intent.getStringExtra(EXTRA_MODE) ?: MODE_BOARD }
    private val targetId by lazy { intent.getIntExtra(EXTRA_ID, 0) }
    private val subjectType by lazy { intent.getStringExtra(EXTRA_SUBJECT_TYPE) ?: Subject.TYPE_ANIME }
    private val tagName by lazy { intent.getStringExtra(EXTRA_TAG).orEmpty() }
    private val subPath by lazy { intent.getStringExtra(EXTRA_SUB_PATH) ?: "collections" }
    private val friendsOnly by lazy { intent.getBooleanExtra(EXTRA_FRIENDS_ONLY, false) }

    private val topicAdapter = TopicAdapter()
    private val blogAdapter = BlogAdapter()
    private val monoAdapter = MonoAdapter()
    private val commentAdapter = CommentAdapter()
    private val subjectAdapter = SearchAdapter()
    private var page = 1

    private val pageUrl: String
        get() = when (mode) {
            MODE_BOARD -> "${Bangumi.SERVER}/subject/$targetId/board"
            MODE_REVIEWS -> "${Bangumi.SERVER}/subject/$targetId/reviews"
            MODE_CHARACTERS -> "${Bangumi.SERVER}/subject/$targetId/characters"
            MODE_PERSONS -> "${Bangumi.SERVER}/subject/$targetId/persons"
            MODE_COLLECTIONS -> "${Bangumi.SERVER}/subject/$targetId/$subPath" +
                if (friendsOnly) "?filter=friends" else ""
            MODE_TAG -> "${Bangumi.SERVER}/$subjectType/tag/${URLEncoder.encode(tagName, "UTF-8").replace("+", "%20")}"
            MODE_INDEX -> "${Bangumi.SERVER}/index/$targetId"
            else -> Bangumi.SERVER
        }

    override fun onViewCreated(view: View) {
        title = defaultTitle()
        collapsibleAppBarHelper.onTitleClickListener = {
            if (item_list.canScrollVertically(-1)) {
                item_list.stopScroll()
                item_list.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, pageUrl)
            }
        }

        item_list.layoutManager = LinearLayoutManager(this)
        val emptyView = LayoutInflater.from(this).inflate(R.layout.view_empty, item_list, false)

        when (mode) {
            MODE_BOARD -> {
                topicAdapter.setEmptyView(emptyView)
                topicAdapter.isUseEmpty = false
                topicAdapter.setOnItemClickListener { _, _, position ->
                    topicAdapter.data.getOrNull(position)?.let { TopicActivity.startActivity(this, it) }
                }
                topicAdapter.loadMoreModule.setOnLoadMoreListener { loadPage(refresh = false) }
                item_list.adapter = topicAdapter
            }
            MODE_REVIEWS -> {
                blogAdapter.setEmptyView(emptyView)
                blogAdapter.isUseEmpty = false
                blogAdapter.setOnItemClickListener { _, _, position ->
                    blogAdapter.data.getOrNull(position)?.let { TopicActivity.startActivity(this, it) }
                }
                blogAdapter.loadMoreModule.setOnLoadMoreListener { loadPage(refresh = false) }
                item_list.adapter = blogAdapter
            }
            MODE_CHARACTERS, MODE_PERSONS -> {
                monoAdapter.setEmptyView(emptyView)
                monoAdapter.isUseEmpty = false
                monoAdapter.setOnItemClickListener { _, _, position ->
                    val mono = monoAdapter.data.getOrNull(position) ?: return@setOnItemClickListener
                    WebActivity.launchUrl(this, mono.url, "")
                }
                item_list.adapter = monoAdapter
            }
            MODE_COLLECTIONS -> {
                commentAdapter.setEmptyView(emptyView)
                commentAdapter.isUseEmpty = false
                commentAdapter.setOnItemClickListener { _, _, position ->
                    val user = commentAdapter.data.getOrNull(position)?.user ?: return@setOnItemClickListener
                    WebActivity.launchUrl(this, user.url, "")
                }
                commentAdapter.loadMoreModule.setOnLoadMoreListener { loadPage(refresh = false) }
                item_list.adapter = commentAdapter
            }
            MODE_TAG, MODE_INDEX -> {
                subjectAdapter.setEmptyView(emptyView)
                subjectAdapter.isUseEmpty = false
                subjectAdapter.setOnItemClickListener { _, _, position ->
                    subjectAdapter.data.getOrNull(position)?.let { SubjectActivity.startActivity(this, it) }
                }
                if (mode == MODE_TAG) {
                    subjectAdapter.loadMoreModule.setOnLoadMoreListener { loadPage(refresh = false) }
                }
                item_list.adapter = subjectAdapter
            }
        }

        item_swipe.setOnRefreshListener { loadPage(refresh = true) }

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

    private fun defaultTitle(): String {
        return when (mode) {
            MODE_BOARD -> getString(R.string.subject_topics)
            MODE_REVIEWS -> getString(R.string.subject_blog)
            MODE_CHARACTERS -> getString(R.string.subject_characters)
            MODE_PERSONS -> getString(R.string.subject_persons)
            MODE_COLLECTIONS -> if (friendsOnly) getString(R.string.friend_score) else getString(R.string.subject_collections)
            MODE_TAG -> "#$tagName"
            MODE_INDEX -> getString(R.string.catalog_title)
            else -> ""
        }
    }

    private fun updateHeaderTitle(pageTitle: String) {
        if (pageTitle.isEmpty()) return
        when (mode) {
            MODE_TAG -> collapsibleAppBarHelper.setTitle("#$tagName", getString(Subject.getTypeRes(subjectType)))
            MODE_INDEX -> title = pageTitle
            else -> collapsibleAppBarHelper.setTitle(defaultTitle(), pageTitle)
        }
    }

    private fun loadPage(refresh: Boolean) {
        if (refresh) {
            page = 1
            item_swipe.isRefreshing = true
        }
        val reqPage = page
        subscribe({
            if (refresh) {
                topicAdapter.isUseEmpty = true
                blogAdapter.isUseEmpty = true
                monoAdapter.isUseEmpty = true
                commentAdapter.isUseEmpty = true
                subjectAdapter.isUseEmpty = true
            } else {
                when (mode) {
                    MODE_BOARD -> topicAdapter.loadMoreModule.loadMoreFail()
                    MODE_REVIEWS -> blogAdapter.loadMoreModule.loadMoreFail()
                    MODE_COLLECTIONS -> commentAdapter.loadMoreModule.loadMoreFail()
                    MODE_TAG -> subjectAdapter.loadMoreModule.loadMoreFail()
                }
            }
        }, {
            item_swipe.isRefreshing = false
        }, "subject_sub_load") {
            when (mode) {
                MODE_BOARD -> {
                    val res = SubjectSub.getBoard(targetId, reqPage)
                    if (refresh) {
                        updateHeaderTitle(res.title)
                        topicAdapter.isUseEmpty = true
                        topicAdapter.setNewInstance(res.items.toMutableList())
                    } else {
                        val ids = topicAdapter.data.map { it.id }.toSet()
                        val fresh = res.items.filter { it.id !in ids }
                        if (fresh.isNotEmpty()) topicAdapter.addData(fresh)
                        else {
                            topicAdapter.loadMoreModule.loadMoreEnd()
                            return@subscribe
                        }
                    }
                    if (res.items.isEmpty()) topicAdapter.loadMoreModule.loadMoreEnd()
                    else {
                        page = reqPage + 1
                        topicAdapter.loadMoreModule.loadMoreComplete()
                    }
                }
                MODE_REVIEWS -> {
                    val res = SubjectSub.getReviews(targetId, reqPage)
                    if (refresh) {
                        updateHeaderTitle(res.title)
                        blogAdapter.isUseEmpty = true
                        blogAdapter.setNewInstance(res.items.toMutableList())
                    } else {
                        val ids = blogAdapter.data.map { it.id }.toSet()
                        val fresh = res.items.filter { it.id !in ids }
                        if (fresh.isNotEmpty()) blogAdapter.addData(fresh)
                        else {
                            blogAdapter.loadMoreModule.loadMoreEnd()
                            return@subscribe
                        }
                    }
                    if (res.items.isEmpty()) blogAdapter.loadMoreModule.loadMoreEnd()
                    else {
                        page = reqPage + 1
                        blogAdapter.loadMoreModule.loadMoreComplete()
                    }
                }
                MODE_CHARACTERS -> {
                    val res = SubjectSub.getCharacters(targetId)
                    updateHeaderTitle(res.title)
                    monoAdapter.isUseEmpty = true
                    monoAdapter.setNewInstance(res.items.toMutableList())
                    monoAdapter.loadMoreModule.loadMoreEnd()
                }
                MODE_PERSONS -> {
                    val res = SubjectSub.getPersons(targetId)
                    updateHeaderTitle(res.title)
                    monoAdapter.isUseEmpty = true
                    monoAdapter.setNewInstance(res.items.toMutableList())
                    monoAdapter.loadMoreModule.loadMoreEnd()
                }
                MODE_COLLECTIONS -> {
                    val res = SubjectSub.getCollections(targetId, subPath, friendsOnly, reqPage)
                    if (refresh) {
                        updateHeaderTitle(res.title)
                        commentAdapter.isUseEmpty = true
                        commentAdapter.setNewInstance(res.items.toMutableList())
                    } else {
                        val keys = commentAdapter.data.map { "${it.user?.username}_${it.time}" }.toSet()
                        val fresh = res.items.filter { "${it.user?.username}_${it.time}" !in keys }
                        if (fresh.isNotEmpty()) commentAdapter.addData(fresh)
                        else {
                            commentAdapter.loadMoreModule.loadMoreEnd()
                            return@subscribe
                        }
                    }
                    if (res.items.isEmpty()) commentAdapter.loadMoreModule.loadMoreEnd()
                    else {
                        page = reqPage + 1
                        commentAdapter.loadMoreModule.loadMoreComplete()
                    }
                }
                MODE_TAG -> {
                    val res = SubjectSub.getTagSubjects(subjectType, tagName, reqPage)
                    if (refresh) {
                        updateHeaderTitle(res.title)
                        subjectAdapter.isUseEmpty = true
                        subjectAdapter.setNewInstance(res.items.toMutableList())
                    } else {
                        val ids = subjectAdapter.data.map { it.id }.toSet()
                        val fresh = res.items.filter { it.id !in ids }
                        if (fresh.isNotEmpty()) subjectAdapter.addData(fresh)
                        else {
                            subjectAdapter.loadMoreModule.loadMoreEnd()
                            return@subscribe
                        }
                    }
                    if (res.items.isEmpty()) subjectAdapter.loadMoreModule.loadMoreEnd()
                    else {
                        page = reqPage + 1
                        subjectAdapter.loadMoreModule.loadMoreComplete()
                    }
                }
                MODE_INDEX -> {
                    val res = SubjectSub.getIndexDetail(targetId)
                    updateHeaderTitle(res.title)
                    if (res.subtitle.isNotEmpty() && subjectAdapter.headerLayoutCount == 0) {
                        val pad = ResourceUtil.toPixels(16f)
                        val descView = TextView(this@SubjectSubActivity).apply {
                            setPadding(pad, ResourceUtil.toPixels(8f), pad, ResourceUtil.toPixels(10f))
                            textSize = 13f
                            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
                            text = res.subtitle
                        }
                        subjectAdapter.setHeaderView(descView)
                    }
                    subjectAdapter.isUseEmpty = true
                    subjectAdapter.setNewInstance(res.items.toMutableList())
                    subjectAdapter.loadMoreModule.loadMoreEnd()
                }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        if (mode == MODE_BOARD) {
            menu?.add(0, MENU_NEW_TOPIC, 0, R.string.new_topic_title)
                ?.setIcon(R.drawable.ic_add)
                ?.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
        menuInflater.inflate(R.menu.action_web, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_NEW_TOPIC -> {
                soko.ekibun.bangumi.ui.topic.NewTopicActivity.startSubject(
                    this,
                    targetId,
                    supportActionBar?.subtitle?.toString().orEmpty()
                )
                return true
            }
            R.id.action_share -> {
                AppUtil.shareString(this, "$title $pageUrl")
                return true
            }
            R.id.action_refresh -> {
                loadPage(refresh = true)
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, pageUrl)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val MENU_NEW_TOPIC = 1002
        const val MODE_BOARD = "board"
        const val MODE_REVIEWS = "reviews"
        const val MODE_CHARACTERS = "characters"
        const val MODE_PERSONS = "persons"
        const val MODE_COLLECTIONS = "collections"
        const val MODE_TAG = "tag"
        const val MODE_INDEX = "index"

        private const val EXTRA_MODE = "extraMode"
        private const val EXTRA_ID = "extraId"
        private const val EXTRA_SUBJECT_TYPE = "extraSubjectType"
        private const val EXTRA_TAG = "extraTag"
        private const val EXTRA_SUB_PATH = "extraSubPath"
        private const val EXTRA_FRIENDS_ONLY = "extraFriendsOnly"

        fun parseSubjectSubIntent(
            context: Context,
            mode: String,
            subjectId: Int,
            subPath: String = "collections",
            friendsOnly: Boolean = false
        ): Intent {
            return Intent(context, SubjectSubActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_ID, subjectId)
                putExtra(EXTRA_SUB_PATH, subPath)
                putExtra(EXTRA_FRIENDS_ONLY, friendsOnly)
            }
        }

        fun parseTagIntent(context: Context, @Subject.SubjectType subjectType: String, tag: String): Intent {
            return Intent(context, SubjectSubActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_TAG)
                putExtra(EXTRA_SUBJECT_TYPE, subjectType)
                putExtra(EXTRA_TAG, tag)
            }
        }

        fun parseIndexIntent(context: Context, indexId: Int): Intent {
            return Intent(context, SubjectSubActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_INDEX)
                putExtra(EXTRA_ID, indexId)
            }
        }
    }
}
