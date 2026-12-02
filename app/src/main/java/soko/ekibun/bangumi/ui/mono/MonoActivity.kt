package soko.ekibun.bangumi.ui.mono

import android.content.Context
import android.content.Intent
import android.text.method.LinkMovementMethod
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TableRow
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import kotlinx.android.synthetic.main.content_mono.*
import kotlinx.android.synthetic.main.item_mono_work.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.MonoDetail
import soko.ekibun.bangumi.api.bangumi.bean.Topic
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.subject.SubjectActivity
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailCharacterCardHelper
import soko.ekibun.bangumi.ui.topic.PhotoPagerAdapter
import soko.ekibun.bangumi.ui.topic.TopicActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.HtmlUtil

/**
 * 人物/角色详情原生页面 (/character/{id}, /person/{id})
 */
class MonoActivity : BaseFragmentActivity(R.layout.content_mono) {
    private val monoType by lazy { intent.getStringExtra(EXTRA_TYPE) ?: MonoDetail.TYPE_CHARACTER }
    private val monoId by lazy { intent.getIntExtra(EXTRA_ID, 0) }
    private var detail: MonoDetail? = null
    private val worksAdapter = MonoWorkAdapter()
    private var tinyGrailCard: TinyGrailCharacterCardHelper? = null

    private val monoUrl get() = "${Bangumi.SERVER}/$monoType/$monoId"
    private val topicModel get() = if (monoType == MonoDetail.TYPE_CHARACTER) "crt" else "prsn"

    override fun onViewCreated(view: View) {
        title = getString(if (monoType == MonoDetail.TYPE_CHARACTER) R.string.mono_ctr else R.string.mono_psn)
        collapsibleAppBarHelper.onTitleClickListener = {
            if (mono_scroll.canScrollVertically(-1)) {
                mono_scroll.smoothScrollTo(0, 0)
            } else {
                WebActivity.startActivity(this, monoUrl)
            }
        }

        mono_works_list.layoutManager = LinearLayoutManager(this)
        mono_works_list.adapter = worksAdapter
        worksAdapter.setOnItemClickListener { _, _, position ->
            val work = worksAdapter.data.getOrNull(position) ?: return@setOnItemClickListener
            SubjectActivity.startActivity(this, work.subject)
        }
        worksAdapter.setOnItemLongClickListener { _, _, position ->
            val actor = worksAdapter.data.getOrNull(position)?.actors?.firstOrNull() ?: return@setOnItemLongClickListener false
            if (!actor.url.isNullOrEmpty()) {
                WebActivity.launchUrl(this, actor.url, "")
                true
            } else false
        }

        btn_mono_comments.setOnClickListener {
            TopicActivity.startActivity(this, Topic(topicModel, monoId, title = detail?.displayName))
        }

        item_swipe.setOnRefreshListener {
            loadDetail()
            refreshTinyGrailCard()
        }

        val scrollPaddingBottom = mono_scroll.paddingBottom
        view.setOnApplyWindowInsetsListener { _, insets ->
            mono_scroll.setPadding(
                mono_scroll.paddingLeft,
                mono_scroll.paddingTop,
                mono_scroll.paddingRight,
                scrollPaddingBottom + insets.systemWindowInsetBottom
            )
            insets.consumeSystemWindowInsets()
        }

        loadDetail()
        refreshTinyGrailCard()
    }

    override fun onResume() {
        super.onResume()
        refreshTinyGrailCard()
    }

    private fun refreshTinyGrailCard() {
        if (monoType != MonoDetail.TYPE_CHARACTER || monoId <= 0 || !TinyGrailManager.isEnabled()) {
            mono_tinygrail_container?.visibility = View.GONE
            return
        }
        mono_tinygrail_container?.visibility = View.VISIBLE
        val helper = tinyGrailCard ?: TinyGrailCharacterCardHelper.inflate(
            activity = this,
            parent = mono_tinygrail_container,
            characterId = monoId,
            isTopicPage = false
        ).also {
            mono_tinygrail_container.removeAllViews()
            mono_tinygrail_container.addView(it.rootView)
            tinyGrailCard = it
        }
        helper.load()
    }

    private fun loadDetail() {
        item_swipe.isRefreshing = true
        subscribe({}, {
            item_swipe.isRefreshing = false
        }, "mono_detail") {
            val d = MonoDetail.getDetail(monoType, monoId)
            detail = d
            bindDetail(d)
        }
    }

    private fun bindDetail(d: MonoDetail) {
        title = d.displayName.ifEmpty { title }
        mono_name.text = d.name.ifEmpty { d.displayName }
        val subtitleParts = listOfNotNull(
            d.nameCn?.takeIf { it.isNotEmpty() && it != d.name },
            d.jobs?.takeIf { it.isNotEmpty() }
        )
        mono_subtitle.text = subtitleParts.joinToString("\n")
        mono_subtitle.visibility = if (subtitleParts.isEmpty()) View.GONE else View.VISIBLE

        btn_mono_comments.text = if (d.commentCount > 0) {
            "${getString(R.string.mono_comments)} (${d.commentCount})"
        } else {
            getString(R.string.mono_comments)
        }

        if (!d.image.isNullOrEmpty()) {
            GlideUtil.with(mono_cover)
                ?.load(Images.getImage(d.image))
                ?.apply(
                    RequestOptions.errorOf(R.drawable.err_404)
                        .placeholder(R.drawable.placeholder)
                        .transform(CenterCrop(), RoundedCorners(mono_cover.radius.coerceAtLeast(1)))
                )
                ?.into(mono_cover)
            mono_cover.setOnClickListener {
                PhotoPagerAdapter.showWindow(
                    mono_cover,
                    listOf(Images.large(d.image)),
                    listOf(mono_cover.drawable)
                )
            }
        }

        val hasSummary = !d.summary.isNullOrEmpty()
        mono_summary_label.visibility = if (hasSummary) View.VISIBLE else View.GONE
        mono_summary.visibility = if (hasSummary) View.VISIBLE else View.GONE
        mono_summary.text = d.summary ?: ""

        mono_infobox.removeAllViews()
        val hasInfobox = d.infobox.isNotEmpty()
        mono_infobox_label.visibility = if (hasInfobox) View.VISIBLE else View.GONE
        mono_infobox.visibility = if (hasInfobox) View.VISIBLE else View.GONE
        val dp = resources.displayMetrics.density
        d.infobox.map { it.first }.distinct().forEach { key ->
            val row = TableRow(this)
            val txtKey = TextView(this).apply {
                alpha = 0.75f
                text = key
                setPadding(0, 0, (8 * dp + 0.5f).toInt(), (6 * dp + 0.5f).toInt())
            }
            val txtVal = TextView(this).apply {
                val html = d.infobox.filter { it.first == key }.joinToString("<br>") { it.second }
                text = HtmlUtil.html2span(html)
                movementMethod = LinkMovementMethod.getInstance()
                setLineSpacing(4 * dp, 1f)
                setPadding(0, 0, 0, (6 * dp + 0.5f).toInt())
            }
            row.addView(txtKey)
            row.addView(txtVal)
            mono_infobox.addView(row)
        }

        val hasWorks = d.works.isNotEmpty()
        mono_works_label.visibility = if (hasWorks) View.VISIBLE else View.GONE
        mono_works_list.visibility = if (hasWorks) View.VISIBLE else View.GONE
        worksAdapter.setNewInstance(d.works.toMutableList())
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_web, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_share -> {
                AppUtil.shareString(this, "${detail?.displayName ?: title} $monoUrl")
                return true
            }
            R.id.action_refresh -> {
                loadDetail()
                refreshTinyGrailCard()
                return true
            }
            R.id.action_open -> {
                AppUtil.openBrowser(this, monoUrl)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    class MonoWorkAdapter(data: MutableList<MonoDetail.MonoWork>? = null) :
        BaseQuickAdapter<MonoDetail.MonoWork, BaseViewHolder>(R.layout.item_mono_work, data) {

        override fun convert(holder: BaseViewHolder, item: MonoDetail.MonoWork) {
            val subject = item.subject
            holder.itemView.item_title.text = subject.displayName
            val orig = subject.name.orEmpty()
            holder.itemView.item_subtitle.text = orig
            holder.itemView.item_subtitle.visibility =
                if (orig.isEmpty() || orig == subject.displayName) View.GONE else View.VISIBLE

            val actorText = item.actors.mapNotNull { it.name?.takeIf { n -> n.isNotEmpty() } }.joinToString(" / ")
            val roleLine = listOfNotNull(
                item.role.takeIf { it.isNotEmpty() },
                actorText.takeIf { it.isNotEmpty() }?.let { "CV: $it" }
            ).joinToString(" · ")
            holder.itemView.item_role.text = roleLine
            holder.itemView.item_role.visibility = if (roleLine.isEmpty()) View.GONE else View.VISIBLE

            GlideUtil.with(holder.itemView.item_cover)
                ?.load(Images.getImage(subject.image))
                ?.apply(
                    RequestOptions.errorOf(R.drawable.err_404)
                        .placeholder(R.drawable.placeholder)
                        .transform(CenterCrop(), RoundedCorners(holder.itemView.item_cover.radius.coerceAtLeast(1)))
                )
                ?.into(holder.itemView.item_cover)
        }
    }

    companion object {
        private const val EXTRA_TYPE = "extraType"
        private const val EXTRA_ID = "extraId"

        fun startActivity(context: Context, type: String, id: Int) {
            context.startActivity(parseIntent(context, type, id))
        }

        fun parseIntent(context: Context, type: String, id: Int): Intent {
            return Intent(context, MonoActivity::class.java).apply {
                putExtra(EXTRA_TYPE, type)
                putExtra(EXTRA_ID, id)
            }
        }
    }
}
