package soko.ekibun.bangumi.ui.pm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.util.Size
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.request.RequestOptions
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.google.android.material.appbar.AppBarLayout
import kotlinx.android.synthetic.main.activity_topic.*
import kotlinx.android.synthetic.main.appbar_layout.*
import kotlinx.android.synthetic.main.item_say.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.PmItem
import soko.ekibun.bangumi.model.ThemeModel
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.topic.ReplyDialog
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.CollapsibleAppBarHelper
import soko.ekibun.bangumi.ui.view.RoundBackgroundDecoration
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.HtmlUtil
import soko.ekibun.bangumi.util.HttpUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 短信对话详情 & 发送新短信原生页面
 * 支持 /pm/conversation/{id}.chii, /pm/view/{id}.chii, /pm/compose/{uid}.chii
 */
class PmDetailActivity : BaseActivity(R.layout.activity_topic) {
    private val pmUrl by lazy { intent.getStringExtra(EXTRA_URL).orEmpty() }
    private val composeUid by lazy { intent.getStringExtra(EXTRA_COMPOSE_UID).orEmpty() }
    private val initialTitle by lazy { intent.getStringExtra(EXTRA_TITLE).orEmpty() }

    private val collapsibleAppBarHelper by lazy { CollapsibleAppBarHelper(app_bar as AppBarLayout) }
    private val adapter = PmMessageAdapter()
    private var currentForm = PmItem.PmForm()
    private var draftText: String? = null
    private var draftTitle: String? = null
    private var autoOpenedCompose = false

    private val pageUrl: String
        get() = if (composeUid.isNotEmpty()) "${Bangumi.SERVER}/pm/compose/$composeUid.chii" else pmUrl

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        collapsibleAppBarHelper.setTitle(
            initialTitle.ifEmpty {
                getString(if (composeUid.isNotEmpty()) R.string.pm_compose else R.string.pm_title)
            }
        )
        collapsibleAppBarHelper.onTitleClickListener = {
            if (item_list.canScrollVertically(-1)) {
                item_list.stopScroll()
                item_list.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, pageUrl)
            }
        }

        item_list.layoutManager = LinearLayoutManager(this)
        item_list.adapter = adapter
        item_list.addItemDecoration(RoundBackgroundDecoration())
        adapter.setEmptyView(LayoutInflater.from(this).inflate(R.layout.view_empty, item_list, false))
        adapter.isUseEmpty = false
        adapter.addChildClickViewIds(R.id.item_avatar)
        adapter.setOnItemChildClickListener { _, v, position ->
            if (v.id == R.id.item_avatar) {
                val msg = adapter.data.getOrNull(position) ?: return@setOnItemChildClickListener
                if (!msg.user.username.isNullOrEmpty()) {
                    WebActivity.launchUrl(this, msg.user.url, "")
                }
            }
        }

        val listPaddingBottom = item_list.paddingBottom
        val replyPaddingBottom = item_reply_container.paddingBottom
        root_layout.setOnApplyWindowInsetsListener { _, insets ->
            item_list.setPadding(
                item_list.paddingLeft,
                item_list.paddingTop,
                item_list.paddingRight,
                listPaddingBottom + insets.systemWindowInsetBottom
            )
            item_reply_container.setPadding(
                item_reply_container.paddingLeft,
                item_reply_container.paddingTop,
                item_reply_container.paddingRight,
                replyPaddingBottom + insets.systemWindowInsetBottom
            )
            insets
        }

        item_swipe.setOnRefreshListener { loadData() }

        btn_reply.text = getString(if (composeUid.isNotEmpty()) R.string.pm_compose else R.string.pm_reply_hint)
        btn_reply.setCompoundDrawablesWithIntrinsicBounds(
            ResourceUtil.getDrawable(this, R.drawable.ic_edit),
            null,
            ResourceUtil.getDrawable(this, R.drawable.ic_send),
            null
        )
        btn_reply.setOnClickListener { openReplyDialog() }

        loadData()
    }

    private fun loadData() {
        item_swipe.isRefreshing = true
        subscribe({
            adapter.isUseEmpty = true
        }, {
            item_swipe.isRefreshing = false
        }, "pm_detail") {
            if (composeUid.isNotEmpty()) {
                val form = PmItem.getComposeForm(composeUid)
                currentForm = form
                val peerName = form.peerUser?.name?.takeIf { it.isNotEmpty() } ?: initialTitle
                collapsibleAppBarHelper.setTitle(
                    if (peerName.isNotEmpty()) "${getString(R.string.pm_compose)} · $peerName"
                    else getString(R.string.pm_compose)
                )
                adapter.isUseEmpty = true
                if (!autoOpenedCompose) {
                    autoOpenedCompose = true
                    openReplyDialog()
                }
            } else {
                val detail = PmItem.getDetail(pmUrl)
                currentForm = detail.form
                val titleText = detail.title.ifEmpty { initialTitle.ifEmpty { getString(R.string.pm_title) } }
                val sub = detail.form.peerUser?.username?.let { "@$it" }
                collapsibleAppBarHelper.setTitle(titleText, sub)
                adapter.isUseEmpty = true
                adapter.setNewInstance(detail.messages.toMutableList())
                if (detail.messages.isNotEmpty()) {
                    item_list.scrollToPosition(detail.messages.lastIndex)
                }
            }
        }
    }

    private fun openReplyDialog() {
        if (currentForm.msgReceivers.isEmpty() && composeUid.isEmpty()) {
            if (HttpUtil.formhash.isEmpty()) {
                WebActivity.startActivity(this, pageUrl)
                return
            }
        }
        val isNewCompose = composeUid.isNotEmpty() || currentForm.related.isEmpty()
        val peerName = currentForm.peerUser?.name ?: initialTitle
        val hint = if (peerName.isNotEmpty()) {
            getString(R.string.parse_hint_reply_topic, peerName)
        } else {
            getString(R.string.pm_reply_hint)
        }
        ReplyDialog.showDialog(
            supportFragmentManager,
            hint = hint,
            draft = draftText,
            title = if (isNewCompose) (draftTitle ?: currentForm.msgTitle) else null
        ) { body, subjectTitle, send ->
            draftText = body
            if (isNewCompose) draftTitle = subjectTitle
            if (send && !body.isNullOrBlank()) {
                val formToSend = if (currentForm.msgReceivers.isEmpty() && composeUid.isNotEmpty()) {
                    currentForm.copy(msgReceivers = composeUid)
                } else currentForm
                subscribe({
                    Toast.makeText(this@PmDetailActivity, R.string.hint_submit_error, Toast.LENGTH_SHORT).show()
                }, {}, "pm_send") {
                    PmItem.sendPm(formToSend, subjectTitle ?: "", body)
                    draftText = null
                    draftTitle = null
                    Toast.makeText(this@PmDetailActivity, R.string.pm_sent, Toast.LENGTH_SHORT).show()
                    if (composeUid.isNotEmpty()) {
                        finish()
                    } else {
                        loadData()
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) ThemeModel.updateNavigationTheme(this)
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_web, menu)
        menu?.findItem(R.id.action_share)?.isVisible = false
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_refresh -> {
                loadData()
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, pageUrl)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    class PmMessageAdapter(data: MutableList<PmItem.PmMessage>? = null) :
        BaseQuickAdapter<PmItem.PmMessage, BaseViewHolder>(R.layout.item_say, data) {

        private val imageSizes = HashMap<String, Size>()

        override fun convert(holder: BaseViewHolder, item: PmItem.PmMessage) {
            val dpStart = ResourceUtil.toPixels(56f)
            val dpEnd = ResourceUtil.toPixels(64f)

            if (item.isLabel) {
                holder.itemView.item_avatar.visibility = View.GONE
                holder.itemView.item_user.visibility = View.GONE
                (holder.itemView.item_message.layoutParams as ConstraintLayout.LayoutParams).let {
                    it.horizontalBias = 0.5f
                    it.marginStart = ResourceUtil.toPixels(16f)
                    it.marginEnd = ResourceUtil.toPixels(16f)
                }
                holder.itemView.item_message.background = null
                holder.itemView.item_message.text = item.labelText
                return
            }

            val currentUser = UserModel.current()?.username
            val isSelf = item.isSelf || (!currentUser.isNullOrEmpty() && item.user.username == currentUser)
            holder.itemView.item_avatar.visibility = View.VISIBLE
            (holder.itemView.item_avatar.layoutParams as ConstraintLayout.LayoutParams).let {
                it.horizontalBias = if (isSelf) 1f else 0f
            }
            (holder.itemView.item_user.layoutParams as ConstraintLayout.LayoutParams).let {
                it.startToStart = if (isSelf) ConstraintLayout.LayoutParams.UNSET else holder.itemView.item_message.id
                it.endToEnd = if (isSelf) holder.itemView.item_message.id else ConstraintLayout.LayoutParams.UNSET
            }
            (holder.itemView.item_message.layoutParams as ConstraintLayout.LayoutParams).let {
                it.horizontalBias = if (isSelf) 1f else 0f
                it.marginEnd = if (isSelf) dpStart else dpEnd
                it.marginStart = if (isSelf) dpEnd else dpStart
            }
            holder.itemView.item_message.setBackgroundResource(
                if (isSelf) R.drawable.bg_say_right else R.drawable.bg_say_left
            )

            val headerText = listOfNotNull(
                item.user.name?.takeIf { it.isNotEmpty() },
                item.time.takeIf { it.isNotEmpty() }
            ).joinToString(" · ")
            holder.itemView.item_user.visibility = if (headerText.isEmpty()) View.GONE else View.VISIBLE
            holder.itemView.item_user.text = headerText

            val span = HtmlUtil.html2span(
                item.contentHtml,
                HtmlUtil.ImageGetter(imageSizes) {
                    Math.min(
                        (holder.itemView.width.takeIf { it > 0 } ?: 600).toFloat() - dpStart - dpEnd,
                        Math.max(holder.itemView.item_message.textSize, it)
                    )
                }
            )
            HtmlUtil.attachToTextView(span, holder.itemView.item_message)
            holder.itemView.item_message.movementMethod = LinkMovementMethod.getInstance()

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
        private const val EXTRA_URL = "extraUrl"
        private const val EXTRA_COMPOSE_UID = "extraComposeUid"
        private const val EXTRA_TITLE = "extraTitle"

        fun startActivity(context: Context, url: String, title: String = "") {
            context.startActivity(parseIntent(context, url, title))
        }

        fun startCompose(context: Context, uid: String, peerName: String = "") {
            context.startActivity(parseComposeIntent(context, uid, peerName))
        }

        fun parseIntent(context: Context, url: String, title: String = ""): Intent {
            return Intent(context, PmDetailActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
            }
        }

        fun parseComposeIntent(context: Context, uid: String, peerName: String = ""): Intent {
            return Intent(context, PmDetailActivity::class.java).apply {
                putExtra(EXTRA_COMPOSE_UID, uid)
                putExtra(EXTRA_TITLE, peerName)
            }
        }
    }
}
