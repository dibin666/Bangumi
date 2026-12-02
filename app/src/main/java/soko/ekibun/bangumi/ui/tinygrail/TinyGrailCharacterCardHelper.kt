package soko.ekibun.bangumi.ui.tinygrail

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.util.ResourceUtil
import java.util.Locale

/**
 * 嵌入到角色页 (/character/{id}) 与超展开角色讨论页 (/rakuen/topic/crt/{id}) 的可折叠 MD1 小圣杯卡片
 */
class TinyGrailCharacterCardHelper(
    private val activity: BaseActivity,
    private val characterId: Int,
    private val isTopicPage: Boolean,
    val rootView: View
) {
    private val toggleTv: TextView = rootView.findViewById(R.id.tg_embed_toggle)
    private val refreshTv: TextView = rootView.findViewById(R.id.tg_embed_refresh)
    private val bodyView: View = rootView.findViewById(R.id.tg_embed_body)
    private val statusTv: TextView = rootView.findViewById(R.id.tg_embed_status)
    private val metricsBox: View = rootView.findViewById(R.id.tg_embed_metrics_box)
    private val priceTv: TextView = rootView.findViewById(R.id.tg_embed_price)
    private val changeTv: TextView = rootView.findViewById(R.id.tg_embed_change)
    private val levelTv: TextView = rootView.findViewById(R.id.tg_embed_level)
    private val detailTv: TextView = rootView.findViewById(R.id.tg_embed_detail)
    private val icoProgress: ProgressBar = rootView.findViewById(R.id.tg_embed_ico_progress)
    private val holdingTv: TextView = rootView.findViewById(R.id.tg_embed_user_holding)
    private val btnTrade: TextView = rootView.findViewById(R.id.tg_embed_btn_trade)
    private val btnTemples: TextView = rootView.findViewById(R.id.tg_embed_btn_temples)
    private val btnHub: TextView = rootView.findViewById(R.id.tg_embed_btn_hub)

    private var collapsed: Boolean =
        if (isTopicPage) TinyGrailManager.isTopicCrtCollapsed() else TinyGrailManager.isCharacterCollapsed()

    init {
        if (isTopicPage) {
            rootView.findViewById<View>(R.id.tg_embed_top_divider)?.visibility = View.GONE
            rootView.findViewById<View>(R.id.tg_embed_bottom_divider)?.visibility = View.VISIBLE
            rootView.setPadding(
                rootView.paddingLeft,
                ResourceUtil.toPixels(12f),
                rootView.paddingRight,
                0
            )
        }
        applyCollapsedState()
        toggleTv.setOnClickListener {
            collapsed = !collapsed
            if (isTopicPage) {
                TinyGrailManager.setTopicCrtCollapsed(collapsed)
            } else {
                TinyGrailManager.setCharacterCollapsed(collapsed)
            }
            applyCollapsedState()
            if (!collapsed && metricsBox.visibility != View.VISIBLE) {
                load()
            }
        }
        refreshTv.setOnClickListener { load() }
        btnTrade.setOnClickListener {
            TinyGrailCharacterDialog.show(activity, characterId, TinyGrailCharacterDialog.TAB_TRADE) {
                load()
            }
        }
        btnTemples.setOnClickListener {
            TinyGrailCharacterDialog.show(activity, characterId, TinyGrailCharacterDialog.TAB_TEMPLES) {
                load()
            }
        }
        btnHub.setOnClickListener {
            TinyGrailActivity.startActivity(activity)
        }
        bodyView.setOnClickListener {
            TinyGrailCharacterDialog.show(activity, characterId, TinyGrailCharacterDialog.TAB_TRADE) {
                load()
            }
        }
    }

    private fun applyCollapsedState() {
        bodyView.visibility = if (collapsed) View.GONE else View.VISIBLE
        toggleTv.setText(if (collapsed) R.string.tinygrail_expand_tag else R.string.tinygrail_collapse_tag)
    }

    fun load() {
        if (!TinyGrailManager.isEnabled() || characterId <= 0) {
            rootView.visibility = View.GONE
            return
        }
        rootView.visibility = View.VISIBLE
        if (collapsed) return

        statusTv.visibility = View.VISIBLE
        statusTv.text = activity.getString(R.string.tinygrail_loading)
        metricsBox.visibility = View.GONE

        activity.subscribe(
            key = "tg_embed_chara_$characterId",
            onError = {
                statusTv.visibility = View.VISIBLE
                statusTv.text = "加载小圣杯信息失败，点击重试"
                metricsBox.visibility = View.GONE
            }
        ) {
            val charaRes = TinyGrailApi.getCharacter(characterId)
            if (!charaRes.success || charaRes.data == null) {
                statusTv.visibility = View.VISIBLE
                statusTv.text = "该角色尚未在「小圣杯」上市，可点击下方按钮发起 ICO"
                metricsBox.visibility = View.GONE
                btnTrade.text = "开启 ICO"
                return@subscribe
            }
            val c = charaRes.data
            statusTv.visibility = View.GONE
            metricsBox.visibility = View.VISIBLE

            if (c.isIco) {
                val pred = TinyGrailFormat.calculateIco(c.total, c.users)
                val pct = if (pred.next > 0) ((c.total / pred.next) * 100.0).toInt().coerceIn(0, 100) else 0
                priceTv.text = "ICO ${TinyGrailFormat.formatCurrency(c.total)}"
                changeTv.text = "$pct%"
                changeTv.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_ICO)
                changeTv.setTextColor(Color.WHITE)
                levelTv.text = "Lv.${pred.level}"
                levelTv.visibility = View.VISIBLE
                detailTv.text = "参与 ${c.users} 人 · 预计发行 ${pred.amount} 股 (${TinyGrailFormat.formatCurrency(pred.price, abbreviate = false)}) · 剩余 ${TinyGrailFormat.formatCountdown(c.end)}"
                icoProgress.visibility = View.VISIBLE
                icoProgress.progress = pct
                btnTrade.text = "参与 ICO"

                val userIco = TinyGrailApi.getUserICOInfo(c.icoId)
                if (userIco.success && (userIco.data ?: 0.0) > 0.0) {
                    holdingTv.visibility = View.VISIBLE
                    holdingTv.text = "我已注资 ${TinyGrailFormat.formatCurrency(userIco.data ?: 0.0, abbreviate = false)}"
                } else {
                    holdingTv.visibility = View.GONE
                }
            } else {
                icoProgress.visibility = View.GONE
                priceTv.text = TinyGrailFormat.formatCurrency(c.current, abbreviate = false)
                changeTv.text = TinyGrailFormat.formatFluctuation(c.fluctuation)
                when {
                    c.fluctuation > 0.0001 -> {
                        changeTv.setTextColor(Color.WHITE)
                        changeTv.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_RISE)
                    }
                    c.fluctuation < -0.0001 -> {
                        changeTv.setTextColor(Color.WHITE)
                        changeTv.backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_FALL)
                    }
                    else -> {
                        changeTv.setTextColor(ResourceUtil.resolveColorAttr(activity, android.R.attr.textColorSecondary))
                        changeTv.backgroundTintList = ColorStateList.valueOf(0x1F888888)
                    }
                }
                if (c.level > 0) {
                    levelTv.visibility = View.VISIBLE
                    levelTv.text = buildString {
                        append("Lv.${c.level}")
                        if (c.stars > 0) append(" ★${c.stars}")
                    }
                } else {
                    levelTv.visibility = View.GONE
                }
                detailTv.text = buildString {
                    append("市值 ${TinyGrailFormat.formatCurrency(c.marketValue)}")
                    append(" · 流通 ${TinyGrailFormat.formatCount(c.total)}")
                    if (c.rate > 0) append(" · 股息 ${String.format(Locale.US, "%.2f", c.rate)}")
                    if (c.rank > 0) append(" · 通天塔 #${c.rank}")
                    if (c.bids > 0 || c.asks > 0) append("\n买盘 ${c.bids} · 卖盘 ${c.asks} · 献祭 ${c.sacrifices}")
                }
                btnTrade.text = activity.getString(R.string.tinygrail_action_trade)

                val uChara = TinyGrailApi.getUserCharacter(characterId)
                if (uChara.success && uChara.data != null && (uChara.data.amount > 0 || uChara.data.sacrifices > 0)) {
                    holdingTv.visibility = View.VISIBLE
                    holdingTv.text = "我的持股：${uChara.data.amount} 股 · 固定资产：${uChara.data.sacrifices}"
                } else {
                    holdingTv.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        fun inflate(
            activity: BaseActivity,
            parent: ViewGroup,
            characterId: Int,
            isTopicPage: Boolean
        ): TinyGrailCharacterCardHelper {
            val v = LayoutInflater.from(activity).inflate(R.layout.view_tg_character_card, parent, false)
            return TinyGrailCharacterCardHelper(activity, characterId, isTopicPage, v)
        }
    }
}
