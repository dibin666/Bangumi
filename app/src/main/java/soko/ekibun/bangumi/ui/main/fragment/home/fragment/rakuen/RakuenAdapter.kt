package soko.ekibun.bangumi.ui.main.fragment.home.fragment.rakuen

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import com.bumptech.glide.request.RequestOptions
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import kotlinx.android.synthetic.main.item_topic.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.bean.Images
import soko.ekibun.bangumi.api.bangumi.bean.Topic
import soko.ekibun.bangumi.api.tinygrail.TinyGrailCharacter
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailCharacterDialog
import soko.ekibun.bangumi.ui.tinygrail.TinyGrailListAdapter
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 超展开列表Adapter（支持角色讨论项上的小圣杯实时价格/ICO徽章）
 */
class RakuenAdapter(data: MutableList<Topic>? = null) :
    BaseQuickAdapter<Topic, BaseViewHolder>(R.layout.item_topic, data) {

    val tinyGrailMap = HashMap<Int, TinyGrailCharacter>()

    @SuppressLint("SetTextI18n")
    override fun convert(holder: BaseViewHolder, item: Topic) {
        holder.itemView.item_title.text = item.title
        holder.itemView.item_time.text = "${item.time} (+${item.replyCount})"
        holder.itemView.item_group.visibility = View.GONE
        item.links?.entries?.firstOrNull()?.let {
            holder.itemView.item_group.visibility = View.VISIBLE
            holder.itemView.item_group.text = it.key
        }

        val tgBadge = holder.itemView.item_tinygrail_badge
        val tgChara = if (item.model == "crt" && TinyGrailManager.isEnabled()) tinyGrailMap[item.id] else null
        if (tgChara != null) {
            tgBadge.visibility = View.VISIBLE
            if (tgChara.isIco) {
                val pred = TinyGrailFormat.calculateIco(tgChara.total, tgChara.users)
                tgBadge.text = "ICO Lv.${pred.level}"
                tgBadge.setTextColor(Color.WHITE)
                tgBadge.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_ICO)
            } else {
                tgBadge.text = TinyGrailFormat.formatCurrency(tgChara.current, abbreviate = false)
                when {
                    tgChara.fluctuation > 0.0001 -> {
                        tgBadge.setTextColor(Color.WHITE)
                        tgBadge.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_RISE)
                    }
                    tgChara.fluctuation < -0.0001 -> {
                        tgBadge.setTextColor(Color.WHITE)
                        tgBadge.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_FALL)
                    }
                    else -> {
                        tgBadge.setTextColor(ResourceUtil.resolveColorAttr(holder.itemView.context, R.attr.colorAccent))
                        tgBadge.backgroundTintList = ColorStateList.valueOf(
                            androidx.core.content.ContextCompat.getColor(holder.itemView.context, R.color.colorTransAccent)
                        )
                    }
                }
            }
            tgBadge.setOnClickListener {
                TinyGrailCharacterDialog.show(holder.itemView.context, item.id)
            }
        } else {
            tgBadge.visibility = View.GONE
            tgBadge.setOnClickListener(null)
        }

        GlideUtil.with(holder.itemView.item_avatar)
            ?.load(Images.small(item.image))
            ?.apply(
                RequestOptions.circleCropTransform().error(R.drawable.err_404).placeholder(R.drawable.placeholder_round)
            )
            ?.into(holder.itemView.item_avatar)
    }
}
