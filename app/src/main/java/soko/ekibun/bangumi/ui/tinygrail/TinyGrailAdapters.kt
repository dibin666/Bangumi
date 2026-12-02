package soko.ekibun.bangumi.ui.tinygrail

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailAuction
import soko.ekibun.bangumi.api.tinygrail.TinyGrailBalanceLog
import soko.ekibun.bangumi.api.tinygrail.TinyGrailCharacter
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.api.tinygrail.TinyGrailHolder
import soko.ekibun.bangumi.api.tinygrail.TinyGrailTemple
import soko.ekibun.bangumi.api.tinygrail.TinyGrailUserAssets
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 小圣杯统一 MD1 列表项模型与 RecyclerView Adapter
 */
sealed class TinyGrailRow {
    data class SectionHeader(val title: String) : TinyGrailRow()
    data class CharacterRow(
        val character: TinyGrailCharacter,
        val rank: Int = 0,
        val subtitleOverride: String = "",
        val priceOverride: String = "",
        val badgeOverride: String = "",
        val actionLabel: String = "",
        val onAction: ((TinyGrailCharacter) -> Unit)? = null
    ) : TinyGrailRow()

    data class TempleRow(
        val temple: TinyGrailTemple,
        val showOwner: Boolean = true,
        val showRank: Int = 0
    ) : TinyGrailRow()

    data class UserRow(
        val username: String,
        val nickname: String,
        val avatar: String,
        val subtitle: String,
        val rightPrimary: String,
        val rightSecondary: String = "",
        val rank: Int = 0
    ) : TinyGrailRow()

    data class LogRow(
        val title: String,
        val subtitle: String,
        val valueText: String,
        val valueColor: Int? = null,
        val extraText: String = "",
        val actionLabel: String = "",
        val onAction: (() -> Unit)? = null,
        val onClick: (() -> Unit)? = null,
        val characterIds: List<Int> = emptyList(),
        val onCharacterIdClick: ((Int) -> Unit)? = null
    ) : TinyGrailRow()

    data class MessageRow(
        val message: String,
        val actionLabel: String = "",
        val onAction: (() -> Unit)? = null
    ) : TinyGrailRow()

    data class LoadMoreRow(
        val label: String = "加载更多",
        val onClick: () -> Unit
    ) : TinyGrailRow()
}

class TinyGrailListAdapter(
    private val onCharacterClick: (TinyGrailCharacter) -> Unit = {},
    private val onTempleClick: (TinyGrailTemple) -> Unit = {},
    private val onUserClick: (String) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val rows = ArrayList<TinyGrailRow>()

    fun submitRows(newRows: List<TinyGrailRow>) {
        rows.clear()
        rows.addAll(newRows)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is TinyGrailRow.SectionHeader -> TYPE_HEADER
        is TinyGrailRow.CharacterRow -> TYPE_CHARACTER
        is TinyGrailRow.TempleRow -> TYPE_TEMPLE
        is TinyGrailRow.UserRow -> TYPE_USER
        is TinyGrailRow.LogRow -> TYPE_LOG
        is TinyGrailRow.MessageRow -> TYPE_MESSAGE
        is TinyGrailRow.LoadMoreRow -> TYPE_LOAD_MORE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(inflater.inflate(R.layout.item_gadget_header, parent, false))
            TYPE_CHARACTER, TYPE_USER -> CharacterVH(inflater.inflate(R.layout.item_tg_character, parent, false))
            TYPE_TEMPLE -> TempleVH(inflater.inflate(R.layout.item_tg_temple, parent, false))
            TYPE_LOG -> LogVH(inflater.inflate(R.layout.item_tg_log, parent, false))
            TYPE_LOAD_MORE -> LoadMoreVH(inflater.inflate(R.layout.item_tg_log, parent, false))
            else -> MessageVH(inflater.inflate(R.layout.item_tg_log, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is TinyGrailRow.SectionHeader -> (holder as HeaderVH).title.text = row.title
            is TinyGrailRow.CharacterRow -> (holder as CharacterVH).bindCharacter(row, onCharacterClick)
            is TinyGrailRow.UserRow -> (holder as CharacterVH).bindUser(row, onUserClick)
            is TinyGrailRow.TempleRow -> (holder as TempleVH).bind(row, onTempleClick)
            is TinyGrailRow.LogRow -> (holder as LogVH).bind(row)
            is TinyGrailRow.MessageRow -> (holder as MessageVH).bind(row)
            is TinyGrailRow.LoadMoreRow -> (holder as LoadMoreVH).bind(row)
        }
    }

    private class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.gadget_section_title)
    }

    private class CharacterVH(view: View) : RecyclerView.ViewHolder(view) {
        private val rankTv: TextView = view.findViewById(R.id.tg_rank)
        private val avatar: ImageView = view.findViewById(R.id.tg_avatar)
        private val levelTv: TextView = view.findViewById(R.id.tg_level)
        private val nameTv: TextView = view.findViewById(R.id.tg_name)
        private val subTv: TextView = view.findViewById(R.id.tg_sub)
        private val progress: ProgressBar = view.findViewById(R.id.tg_progress)
        private val priceTv: TextView = view.findViewById(R.id.tg_price)
        private val badgeTv: TextView = view.findViewById(R.id.tg_badge)
        private val actionBtn: TextView = view.findViewById(R.id.tg_action_btn)

        fun bindCharacter(row: TinyGrailRow.CharacterRow, onClick: (TinyGrailCharacter) -> Unit) {
            val c = row.character
            if (row.rank > 0) {
                rankTv.visibility = View.VISIBLE
                rankTv.text = "#${row.rank}"
            } else {
                rankTv.visibility = View.GONE
            }

            loadRoundedImage(avatar, c.icon, R.drawable.placeholder)
            nameTv.text = c.name.ifEmpty { "角色 #${c.realCharacterId}" }

            if (c.isIco) {
                val pred = TinyGrailFormat.calculateIco(c.total, c.users)
                levelTv.visibility = View.VISIBLE
                levelTv.text = "Lv.${pred.level}"
                val countdown = TinyGrailFormat.formatCountdown(c.end)
                subTv.text = row.subtitleOverride.ifEmpty {
                    "${TinyGrailFormat.formatCurrency(c.total)} · ${c.users}人 · $countdown"
                }
                val pct = if (pred.next > 0) ((c.total / pred.next) * 100.0).toInt().coerceIn(0, 100) else 0
                progress.visibility = View.VISIBLE
                progress.progress = pct
                priceTv.text = row.priceOverride.ifEmpty { "$pct%" }
                badgeTv.visibility = View.VISIBLE
                badgeTv.text = row.badgeOverride.ifEmpty { "ICO" }
                badgeTv.setTextColor(Color.WHITE)
                badgeTv.backgroundTintList = ColorStateList.valueOf(COLOR_ICO)
            } else {
                progress.visibility = View.GONE
                if (c.level > 0) {
                    levelTv.visibility = View.VISIBLE
                    levelTv.text = "Lv.${c.level}"
                } else {
                    levelTv.visibility = View.GONE
                }
                subTv.text = row.subtitleOverride.ifEmpty {
                    buildString {
                        if (c.state > 0 && c.price > 0) {
                            append("持股 ${c.state}")
                        } else if (c.userAmount > 0) {
                            append("持有 ${c.userAmount}")
                        } else if (c.total > 0) {
                            append("流通 ${TinyGrailFormat.formatCount(c.total)}")
                        }
                        if (c.rate > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("股息 ${String.format(java.util.Locale.US, "%.2f", c.rate)}")
                        }
                        if (c.stars > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("★${c.stars}")
                        }
                        if (c.rank > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("通天塔 #${c.rank}")
                        }
                    }.ifEmpty { "角色 #${c.realCharacterId}" }
                }
                val displayPrice = if (c.current > 0) c.current else c.price
                priceTv.text = row.priceOverride.ifEmpty {
                    if (displayPrice > 0) TinyGrailFormat.formatCurrency(displayPrice, abbreviate = false) else "--"
                }
                badgeTv.visibility = View.VISIBLE
                val badgeTxt = row.badgeOverride.ifEmpty { TinyGrailFormat.formatFluctuation(c.fluctuation) }
                badgeTv.text = badgeTxt
                when {
                    row.badgeOverride.isNotEmpty() -> {
                        badgeTv.setTextColor(ResourceUtil.resolveColorAttr(itemView.context, android.R.attr.textColorSecondary))
                        badgeTv.backgroundTintList = ColorStateList.valueOf(0x1F888888)
                    }
                    c.fluctuation > 0.0001 -> {
                        badgeTv.setTextColor(Color.WHITE)
                        badgeTv.backgroundTintList = ColorStateList.valueOf(COLOR_RISE)
                    }
                    c.fluctuation < -0.0001 -> {
                        badgeTv.setTextColor(Color.WHITE)
                        badgeTv.backgroundTintList = ColorStateList.valueOf(COLOR_FALL)
                    }
                    else -> {
                        badgeTv.setTextColor(ResourceUtil.resolveColorAttr(itemView.context, android.R.attr.textColorSecondary))
                        badgeTv.backgroundTintList = ColorStateList.valueOf(0x1F888888)
                    }
                }
            }

            if (row.actionLabel.isNotEmpty() && row.onAction != null) {
                actionBtn.visibility = View.VISIBLE
                actionBtn.text = row.actionLabel
                actionBtn.setOnClickListener { row.onAction.invoke(c) }
            } else {
                actionBtn.visibility = View.GONE
            }

            itemView.setOnClickListener { onClick(c) }
        }

        fun bindUser(row: TinyGrailRow.UserRow, onUserClick: (String) -> Unit) {
            if (row.rank > 0) {
                rankTv.visibility = View.VISIBLE
                rankTv.text = "#${row.rank}"
            } else {
                rankTv.visibility = View.GONE
            }
            loadRoundedImage(avatar, row.avatar, R.drawable.placeholder_round)
            levelTv.visibility = View.GONE
            progress.visibility = View.GONE
            actionBtn.visibility = View.GONE
            nameTv.text = row.nickname.ifEmpty { row.username }
            subTv.text = row.subtitle
            priceTv.text = row.rightPrimary
            if (row.rightSecondary.isNotEmpty()) {
                badgeTv.visibility = View.VISIBLE
                badgeTv.text = row.rightSecondary
                badgeTv.setTextColor(ResourceUtil.resolveColorAttr(itemView.context, android.R.attr.textColorSecondary))
                badgeTv.backgroundTintList = ColorStateList.valueOf(0x1F888888)
            } else {
                badgeTv.visibility = View.GONE
            }
            itemView.setOnClickListener {
                if (row.username.isNotEmpty()) onUserClick(row.username)
            }
        }
    }

    private class TempleVH(view: View) : RecyclerView.ViewHolder(view) {
        private val cover: ImageView = view.findViewById(R.id.tg_temple_cover)
        private val linkCover: ImageView = view.findViewById(R.id.tg_temple_link_cover)
        private val levelTv: TextView = view.findViewById(R.id.tg_temple_level)
        private val titleTv: TextView = view.findViewById(R.id.tg_temple_title)
        private val metaTv: TextView = view.findViewById(R.id.tg_temple_meta)
        private val lineTv: TextView = view.findViewById(R.id.tg_temple_line)

        fun bind(row: TinyGrailRow.TempleRow, onClick: (TinyGrailTemple) -> Unit) {
            val t = row.temple
            loadRoundedImage(cover, t.thumbCover, R.drawable.placeholder)

            val levelLabel = buildString {
                if (row.showRank > 0) append("#${row.showRank} ")
                append(TinyGrailFormat.templeLevelLabel(t.level))
                if (t.refine > 0) append(" +${t.refine}")
            }
            levelTv.text = levelLabel
            levelTv.backgroundTintList = ColorStateList.valueOf(TinyGrailFormat.templeLevelColor(t.level))

            val linked = t.link
            if (linked != null) {
                titleTv.text = "${t.displayCharacterName} ⇄ ${linked.displayCharacterName}"
                linkCover.visibility = View.VISIBLE
                loadRoundedImage(linkCover, linked.thumbCover, R.drawable.placeholder)
            } else {
                titleTv.text = t.displayCharacterName
                linkCover.visibility = View.GONE
            }

            val metaParts = ArrayList<String>()
            if (row.showOwner && t.nickname.isNotEmpty()) metaParts.add(t.nickname)
            if (t.assets > 0 || t.sacrifices > 0) metaParts.add("固定资产 ${t.assets}/${t.sacrifices}")
            if (t.extra > 0) metaParts.add("票数/市值 ${TinyGrailFormat.formatCount(t.extra)}")
            if (t.rate > 0) metaParts.add("股息 ${String.format(java.util.Locale.US, "%.2f", t.rate)}")
            if (t.price > 0) metaParts.add("价格 ${TinyGrailFormat.formatCurrency(t.price, abbreviate = false)}")
            metaTv.text = metaParts.joinToString(" · ").ifEmpty { "角色 #${t.characterId}" }

            if (t.line.isNotEmpty()) {
                lineTv.text = "「${t.line}」"
                lineTv.visibility = View.VISIBLE
            } else {
                lineTv.visibility = View.GONE
            }

            itemView.setOnClickListener { onClick(t) }
        }
    }

    private class LogVH(view: View) : RecyclerView.ViewHolder(view) {
        private val titleTv: TextView = view.findViewById(R.id.tg_log_title)
        private val subTv: TextView = view.findViewById(R.id.tg_log_sub)
        private val valTv: TextView = view.findViewById(R.id.tg_log_value)
        private val extraTv: TextView = view.findViewById(R.id.tg_log_extra)
        private val actionTv: TextView = view.findViewById(R.id.tg_log_action)

        fun bind(row: TinyGrailRow.LogRow) {
            titleTv.text = row.title
            subTv.text = row.subtitle
            subTv.visibility = if (row.subtitle.isNotEmpty()) View.VISIBLE else View.GONE
            valTv.text = row.valueText
            valTv.setTextColor(
                row.valueColor ?: ResourceUtil.resolveColorAttr(itemView.context, android.R.attr.textColorPrimary)
            )
            extraTv.text = row.extraText
            extraTv.visibility = if (row.extraText.isNotEmpty()) View.VISIBLE else View.GONE
            if (row.actionLabel.isNotEmpty() && row.onAction != null) {
                actionTv.visibility = View.VISIBLE
                actionTv.text = row.actionLabel
                actionTv.setOnClickListener { row.onAction.invoke() }
            } else {
                actionTv.visibility = View.GONE
            }
            when {
                row.onClick != null -> {
                    itemView.isClickable = true
                    itemView.setOnClickListener { row.onClick.invoke() }
                }
                row.characterIds.size == 1 && row.onCharacterIdClick != null -> {
                    itemView.isClickable = true
                    itemView.setOnClickListener { row.onCharacterIdClick.invoke(row.characterIds[0]) }
                }
                row.characterIds.size > 1 && row.onCharacterIdClick != null -> {
                    itemView.isClickable = true
                    itemView.setOnClickListener {
                        val labels = row.characterIds.map { "角色 #$it" }.toTypedArray()
                        AlertDialog.Builder(itemView.context)
                            .setTitle("选择要查看的角色")
                            .setItems(labels) { _, which ->
                                row.characterIds.getOrNull(which)?.let { cid ->
                                    row.onCharacterIdClick.invoke(cid)
                                }
                            }
                            .show()
                    }
                }
                else -> {
                    itemView.setOnClickListener(null)
                    itemView.isClickable = false
                }
            }
        }
    }

    private class MessageVH(view: View) : RecyclerView.ViewHolder(view) {
        private val titleTv: TextView = view.findViewById(R.id.tg_log_title)
        private val subTv: TextView = view.findViewById(R.id.tg_log_sub)
        private val valTv: TextView = view.findViewById(R.id.tg_log_value)
        private val extraTv: TextView = view.findViewById(R.id.tg_log_extra)
        private val actionTv: TextView = view.findViewById(R.id.tg_log_action)

        fun bind(row: TinyGrailRow.MessageRow) {
            titleTv.text = row.message
            titleTv.setTextColor(ResourceUtil.resolveColorAttr(itemView.context, android.R.attr.textColorSecondary))
            subTv.visibility = View.GONE
            valTv.visibility = View.GONE
            extraTv.visibility = View.GONE
            if (row.actionLabel.isNotEmpty() && row.onAction != null) {
                actionTv.visibility = View.VISIBLE
                actionTv.text = row.actionLabel
                actionTv.setOnClickListener { row.onAction.invoke() }
            } else {
                actionTv.visibility = View.GONE
            }
            itemView.setOnClickListener { row.onAction?.invoke() }
        }
    }

    private class LoadMoreVH(view: View) : RecyclerView.ViewHolder(view) {
        private val titleTv: TextView = view.findViewById(R.id.tg_log_title)
        private val subTv: TextView = view.findViewById(R.id.tg_log_sub)
        private val valTv: TextView = view.findViewById(R.id.tg_log_value)
        private val extraTv: TextView = view.findViewById(R.id.tg_log_extra)
        private val actionTv: TextView = view.findViewById(R.id.tg_log_action)

        fun bind(row: TinyGrailRow.LoadMoreRow) {
            titleTv.text = row.label
            titleTv.setTextColor(ResourceUtil.resolveColorAttr(itemView.context, R.attr.colorAccent))
            titleTv.gravity = android.view.Gravity.CENTER
            subTv.visibility = View.GONE
            valTv.visibility = View.GONE
            extraTv.visibility = View.GONE
            actionTv.visibility = View.GONE
            itemView.setOnClickListener { row.onClick() }
        }
    }

    companion object {
        const val COLOR_RISE = 0xFFE53935.toInt()
        const val COLOR_FALL = 0xFF2E7D32.toInt()
        const val COLOR_ICO = 0xFF1976D2.toInt()

        private const val TYPE_HEADER = 0
        private const val TYPE_CHARACTER = 1
        private const val TYPE_TEMPLE = 2
        private const val TYPE_USER = 3
        private const val TYPE_LOG = 4
        private const val TYPE_MESSAGE = 5
        private const val TYPE_LOAD_MORE = 6

        fun loadRoundedImage(view: ImageView, url: String, placeholderRes: Int) {
            val clean = TinyGrailFormat.normalizeImageUrl(url)
            if (clean.isEmpty()) {
                view.setImageResource(placeholderRes)
                return
            }
            GlideUtil.with(view)
                ?.load(clean)
                ?.apply(
                    RequestOptions()
                        .placeholder(placeholderRes)
                        .error(placeholderRes)
                        .transform(CenterCrop(), RoundedCorners(ResourceUtil.toPixels(5f)))
                )
                ?.into(view)
        }

        fun balanceLogToRow(log: TinyGrailBalanceLog, onCharacterIdClick: ((Int) -> Unit)? = null): TinyGrailRow.LogRow {
            val positive = log.change >= 0
            val prefix = if (positive) "+" else ""
            val charaIds = TinyGrailFormat.extractCharacterIds(log.description)
            val extra = buildString {
                append("余额 ${TinyGrailFormat.formatCurrency(log.balance)}")
                if (log.amount != 0) {
                    val amtPrefix = if (log.amount > 0) "+" else ""
                    append(" · $amtPrefix${log.amount}股")
                }
            }
            return TinyGrailRow.LogRow(
                title = log.description.ifEmpty { "资金变动 #${log.id}" },
                subtitle = TinyGrailFormat.formatShortTime(log.logTime),
                valueText = "$prefix${TinyGrailFormat.formatCurrency(log.change, abbreviate = false)}",
                valueColor = if (positive) COLOR_RISE else COLOR_FALL,
                extraText = extra,
                characterIds = charaIds,
                onCharacterIdClick = onCharacterIdClick
            )
        }

        fun auctionToRow(
            auction: TinyGrailAuction,
            onCharacterClick: (Int) -> Unit,
            onCancel: ((TinyGrailAuction) -> Unit)? = null
        ): TinyGrailRow.LogRow {
            val stateLabel = when (auction.state) {
                0 -> "竞拍中"
                1 -> "已成功"
                2 -> "未中标"
                else -> "状态 ${auction.state}"
            }
            val sub = buildString {
                append(stateLabel)
                if (auction.bid.isNotEmpty()) append(" · ${TinyGrailFormat.formatShortTime(auction.bid)}")
                if (auction.nickname.isNotEmpty()) append(" · ${auction.nickname}")
            }
            return TinyGrailRow.LogRow(
                title = auction.name.ifEmpty { "角色 #${auction.characterId}" },
                subtitle = sub,
                valueText = "${TinyGrailFormat.formatCurrency(auction.price, abbreviate = false)} × ${auction.amount}",
                extraText = "总额 ${TinyGrailFormat.formatCurrency(auction.price * auction.amount)}",
                actionLabel = if (auction.state == 0 && onCancel != null) "取消" else "",
                onAction = if (auction.state == 0 && onCancel != null) ({ onCancel(auction) }) else null,
                onClick = { if (auction.characterId > 0) onCharacterClick(auction.characterId) }
            )
        }

        fun userRankToRow(u: TinyGrailUserAssets, rank: Int): TinyGrailRow.UserRow {
            return TinyGrailRow.UserRow(
                username = u.name,
                nickname = u.nickname.ifEmpty { u.name },
                avatar = u.avatar,
                subtitle = "@${u.name} · 余额 ${TinyGrailFormat.formatCurrency(u.balance)}",
                rightPrimary = TinyGrailFormat.formatCurrency(u.assets),
                rightSecondary = "总资产",
                rank = rank
            )
        }

        fun holderToRow(h: TinyGrailHolder, rank: Int): TinyGrailRow.UserRow {
            return TinyGrailRow.UserRow(
                username = h.name,
                nickname = h.nickname.ifEmpty { h.name },
                avatar = h.avatar,
                subtitle = "@${h.name}",
                rightPrimary = TinyGrailFormat.formatCount(h.balance),
                rightSecondary = if (h.state > 0) "固定资产 ${h.state}" else "持股/注资",
                rank = rank
            )
        }
    }
}
