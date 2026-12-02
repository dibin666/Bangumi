package soko.ekibun.bangumi.ui.tinygrail

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.bean.MonoDetail
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailCharacter
import soko.ekibun.bangumi.api.tinygrail.TinyGrailDepth
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.api.tinygrail.TinyGrailHolder
import soko.ekibun.bangumi.api.tinygrail.TinyGrailTemple
import soko.ekibun.bangumi.api.tinygrail.TinyGrailTradeRecord
import soko.ekibun.bangumi.api.tinygrail.TinyGrailUserAssets
import soko.ekibun.bangumi.api.tinygrail.TinyGrailUserChara
import soko.ekibun.bangumi.ui.mono.MonoActivity
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.util.ResourceUtil
import java.util.Locale

/**
 * 小圣杯角色交易 / ICO / 开启 ICO 原生 MD1 对话框
 * 支持买单/卖单/冰山挂单、一键点击深度填价、撤单、注资/开启ICO、资产重组、英灵殿竞拍、圣殿与董事会查看
 */
object TinyGrailCharacterDialog {

    const val TAB_TRADE = 0
    const val TAB_TEMPLES = 1
    const val TAB_HOLDERS = 2
    const val TAB_HISTORY = 3

    fun show(
        context: Context,
        characterId: Int,
        initialTab: Int = TAB_TRADE,
        onDismissOrChanged: () -> Unit = {}
    ) {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val dialog = Dialog(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_tg_character, null)
        dialog.setContentView(view)

        val titleTv = view.findViewById<TextView>(R.id.tg_dialog_title)
        val openMonoBtn = view.findViewById<TextView>(R.id.tg_dialog_open_mono)
        val closeBtn = view.findViewById<TextView>(R.id.tg_dialog_close)
        val progressBar = view.findViewById<ProgressBar>(R.id.tg_dialog_progress)
        val avatarIv = view.findViewById<ImageView>(R.id.tg_dialog_avatar)
        val nameTv = view.findViewById<TextView>(R.id.tg_dialog_name)
        val metricsTv = view.findViewById<TextView>(R.id.tg_dialog_metrics)
        val holdingTv = view.findViewById<TextView>(R.id.tg_dialog_holding)
        val authBar = view.findViewById<View>(R.id.tg_dialog_auth_bar)
        val authBtn = view.findViewById<TextView>(R.id.tg_dialog_auth_btn)
        val tabLayout = view.findViewById<TabLayout>(R.id.tg_dialog_tabs)
        val tradeScroll = view.findViewById<ScrollView>(R.id.tg_dialog_trade_scroll)
        val tradeContainer = view.findViewById<LinearLayout>(R.id.tg_dialog_trade_container)
        val listRv = view.findViewById<RecyclerView>(R.id.tg_dialog_list)

        var currentChara: TinyGrailCharacter? = null
        var currentAssets: TinyGrailUserAssets? = null
        var currentUserChara: TinyGrailUserChara? = null
        var currentDepth: TinyGrailDepth? = null
        var currentTemples: List<TinyGrailTemple> = emptyList()
        var currentHolders: List<TinyGrailHolder> = emptyList()
        var currentHistory: List<TinyGrailTradeRecord> = emptyList()
        var currentUserIcoAmount = 0.0
        var currentPool = 0
        var isUnlisted = false
        var selectedTab = initialTab
        var changed = false

        val listAdapter = TinyGrailListAdapter(
            onCharacterClick = { c ->
                if (c.realCharacterId > 0 && c.realCharacterId != characterId) {
                    dialog.dismiss()
                    show(context, c.realCharacterId, TAB_TRADE, onDismissOrChanged)
                }
            },
            onTempleClick = { temple ->
                TinyGrailTempleDialog.show(context, temple, onChanged = {
                    changed = true
                })
            },
            onUserClick = { username ->
                context.startActivity(UserActivity.parseIntent(context, username))
            }
        )
        listRv.layoutManager = LinearLayoutManager(context)
        listRv.adapter = listAdapter

        listOf("交易", "圣殿", "董事会", "记录").forEach { label ->
            tabLayout.addTab(tabLayout.newTab().setText(label))
        }

        openMonoBtn.setOnClickListener {
            context.startActivity(MonoActivity.parseIntent(context, MonoDetail.TYPE_CHARACTER, characterId))
        }
        closeBtn.setOnClickListener { dialog.dismiss() }

        lateinit var reloadAll: () -> Unit

        authBtn.setOnClickListener {
            TinyGrailAuthDialog.show(context) {
                changed = true
                reloadAll()
            }
        }

        fun dp(v: Float): Int = ResourceUtil.toPixels(v)

        fun renderListTab() {
            when (selectedTab) {
                TAB_TEMPLES -> {
                    if (currentTemples.isEmpty()) {
                        listAdapter.submitRows(listOf(TinyGrailRow.MessageRow("暂无圣殿")))
                    } else {
                        listAdapter.submitRows(currentTemples.mapIndexed { idx, t ->
                            TinyGrailRow.TempleRow(t, showOwner = true, showRank = idx + 1)
                        })
                    }
                }
                TAB_HOLDERS -> {
                    if (currentHolders.isEmpty()) {
                        listAdapter.submitRows(listOf(TinyGrailRow.MessageRow("暂无股东/参与记录")))
                    } else {
                        listAdapter.submitRows(currentHolders.mapIndexed { idx, h ->
                            TinyGrailListAdapter.holderToRow(h, idx + 1)
                        })
                    }
                }
                TAB_HISTORY -> {
                    if (currentHistory.isEmpty()) {
                        listAdapter.submitRows(listOf(TinyGrailRow.MessageRow("暂无成交记录")))
                    } else {
                        listAdapter.submitRows(currentHistory.map { rec ->
                            TinyGrailRow.LogRow(
                                title = "${TinyGrailFormat.formatCurrency(rec.price, abbreviate = false)} × ${rec.amount} 股",
                                subtitle = TinyGrailFormat.formatShortTime(rec.tradeTime),
                                valueText = TinyGrailFormat.formatCurrency(rec.price * rec.amount, abbreviate = false)
                            )
                        })
                    }
                }
            }
        }

        fun makeSectionTitle(text: String): TextView = TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(ResourceUtil.resolveColorAttr(context, R.attr.colorAccent))
            setPadding(0, dp(10f), 0, dp(6f))
        }

        fun makeOutlinedBtn(text: String, onClick: () -> Unit): TextView = TextView(context).apply {
            this.text = text
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
            setBackgroundResource(R.drawable.bg_md1_captcha)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            setOnClickListener { onClick() }
        }

        fun showSacrificeDialog(c: TinyGrailCharacter) {
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
            }
            val amountEt = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                hint = "输入重组/献祭股数（≥500 可建圣殿）"
                val held = currentUserChara?.amount ?: 0
                if (held > 0) setText(held.coerceAtMost(500).toString())
            }
            val equityCb = CheckBox(context).apply {
                text = "股权融资（仅变现不建圣殿）"
            }
            box.addView(amountEt)
            box.addView(equityCb)
            AlertDialog.Builder(context)
                .setTitle("资产重组 · ${c.name}")
                .setView(box)
                .setPositiveButton(R.string.ok) { _, _ ->
                    val amount = amountEt.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    if (amount <= 0) {
                        Toast.makeText(context, "请输入有效数量", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    scope.launch {
                        val res = TinyGrailApi.sacrificeCharacter(characterId, amount, equityCb.isChecked)
                        Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                        if (res.success) {
                            changed = true
                            reloadAll()
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        fun showAuctionDialog(c: TinyGrailCharacter) {
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
            }
            val priceEt = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                hint = "竞拍单价（₵）"
                val base = if (c.price > 0) c.price else c.current
                if (base > 0) setText(String.format(Locale.US, "%.2f", base))
            }
            val amountEt = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                hint = "竞拍数量"
                setText("100")
            }
            box.addView(priceEt)
            box.addView(amountEt)
            AlertDialog.Builder(context)
                .setTitle("英灵殿竞拍 · ${c.name}")
                .setView(box)
                .setPositiveButton(R.string.ok) { _, _ ->
                    val price = priceEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                    val amount = amountEt.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    if (price <= 0 || amount <= 0) {
                        Toast.makeText(context, "请输入有效的出价与数量", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    scope.launch {
                        val res = TinyGrailApi.auctionCharacter(characterId, price, amount)
                        Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                        if (res.success) {
                            changed = true
                            reloadAll()
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        fun showAuctionHistoryDialog(c: TinyGrailCharacter) {
            scope.launch {
                val res = TinyGrailApi.getAuctionHistory(characterId, 1)
                val items = res.data.orEmpty()
                val msg = if (!res.success) {
                    res.message.ifEmpty { "获取往期拍卖失败" }
                } else if (items.isEmpty()) {
                    "暂无往期拍卖记录"
                } else {
                    items.take(20).joinToString("\n") { a ->
                        val status = when (a.state) {
                            1 -> "成功"
                            2 -> "失败"
                            else -> "竞拍中"
                        }
                        val who = a.nickname.ifEmpty { a.username }.ifEmpty { "#${a.id}" }
                        "$who · ₵${String.format(Locale.US, "%.2f", a.price)} × ${a.amount} ($status)"
                    }
                }
                AlertDialog.Builder(context)
                    .setTitle("往期拍卖 · ${c.name}")
                    .setMessage(msg)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            }
        }

        fun renderTradeTab() {
            tradeContainer.removeAllViews()
            val c = currentChara

            if (isUnlisted || c == null) {
                val hintTv = TextView(context).apply {
                    text = "该角色尚未在「小圣杯」上市，你可以发起 ICO 开启认购（最低启动资金 ₵10,000）。"
                    textSize = 13f
                    setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
                }
                tradeContainer.addView(hintTv)

                val amountEt = EditText(context).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setHint("启动资金（最低 10000）")
                    setText("10000")
                }
                tradeContainer.addView(amountEt)

                val initBtn = TextView(context).apply {
                    text = "开启 ICO"
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    setBackgroundResource(R.drawable.bg_md1_button)
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(10f)
                    layoutParams = lp
                    setOnClickListener {
                        val amt = amountEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                        if (amt < 10000) {
                            Toast.makeText(context, "启动资金最低为 ₵10,000", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        scope.launch {
                            val res = TinyGrailApi.initICO(characterId, amt)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                            if (res.success) {
                                changed = true
                                reloadAll()
                            }
                        }
                    }
                }
                tradeContainer.addView(initBtn)
                return
            }

            if (c.isIco) {
                val pred = TinyGrailFormat.calculateIco(c.total, c.users)
                val pct = if (pred.next > 0) ((c.total / pred.next) * 100.0).toInt().coerceIn(0, 100) else 0
                val summary = TextView(context).apply {
                    text = buildString {
                        append("当前等级：Lv.${pred.level}（预计发行 ${pred.amount} 股，发行价 ${TinyGrailFormat.formatCurrency(pred.price, abbreviate = false)}）\n")
                        append("已筹资金：${TinyGrailFormat.formatCurrency(c.total, abbreviate = false)} / ${TinyGrailFormat.formatCurrency(pred.next, abbreviate = false)} ($pct%)\n")
                        append("参与人数：${c.users} 人（升下一级还差 ${pred.usersNeeded} 人）\n")
                        append("剩余时间：${TinyGrailFormat.formatCountdown(c.end)}")
                        if (currentUserIcoAmount > 0) {
                            append("\n我已注资：${TinyGrailFormat.formatCurrency(currentUserIcoAmount, abbreviate = false)}")
                        }
                    }
                    textSize = 13f
                    setLineSpacing(dp(3f).toFloat(), 1f)
                    setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
                }
                tradeContainer.addView(summary)

                val pb = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = pct
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6f))
                    lp.topMargin = dp(8f)
                    lp.bottomMargin = dp(12f)
                    layoutParams = lp
                }
                tradeContainer.addView(pb)

                tradeContainer.addView(makeSectionTitle("参与 ICO 注资"))
                val investEt = EditText(context).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    hint = "注资金额（最低 5000）"
                    setText("5000")
                }
                tradeContainer.addView(investEt)

                val presetRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(6f)
                    layoutParams = lp
                }
                listOf(5000, 10000, 50000).forEach { amt ->
                    val b = makeOutlinedBtn("₵$amt") { investEt.setText(amt.toString()) }
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    lp.marginEnd = dp(6f)
                    b.layoutParams = lp
                    presetRow.addView(b)
                }
                tradeContainer.addView(presetRow)

                val joinBtn = TextView(context).apply {
                    text = "立即注资"
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    setBackgroundResource(R.drawable.bg_md1_button)
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(10f)
                    layoutParams = lp
                    setOnClickListener {
                        val amt = investEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                        if (amt < 5000) {
                            Toast.makeText(context, "最低注资金额为 ₵5,000", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        scope.launch {
                            val res = TinyGrailApi.joinICO(c.icoId, amt)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                            if (res.success) {
                                changed = true
                                reloadAll()
                            }
                        }
                    }
                }
                tradeContainer.addView(joinBtn)
                return
            }

            // ========== 已上市角色交易视图 ==========
            val balanceText = currentAssets?.let {
                "账户余额：${TinyGrailFormat.formatCurrency(it.balance, abbreviate = false)}"
            } ?: "登录后可进行买入/卖出挂单操作"
            val infoTv = TextView(context).apply {
                text = buildString {
                    append(balanceText)
                    if (currentPool > 0) append(" · 奖池 $currentPool")
                }
                textSize = 12f
                setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
            }
            tradeContainer.addView(infoTv)

            // 交易表单（价格 / 数量 / 冰山）
            tradeContainer.addView(makeSectionTitle("买入 / 卖出委托"))

            val priceEt = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                hint = "价格（₵）"
                val defaultPrice = if (c.current > 0) c.current else 10.0
                setText(String.format(Locale.US, "%.2f", defaultPrice))
            }
            val amountEt = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                hint = "数量（股）"
                setText("100")
            }
            val formRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            priceEt.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8f)
            }
            amountEt.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            formRow.addView(priceEt)
            formRow.addView(amountEt)
            tradeContainer.addView(formRow)

            val icebergCb = CheckBox(context).apply {
                text = "冰山委托"
                textSize = 12f
            }
            tradeContainer.addView(icebergCb)

            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dp(6f)
                layoutParams = lp
            }
            val buyBtn = TextView(context).apply {
                text = "买入挂单"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 13f
                setBackgroundResource(R.drawable.bg_round_rect)
                backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_RISE)
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8f)
                }
                setOnClickListener {
                    val price = priceEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                    val amount = amountEt.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    if (price <= 0 || amount <= 0) {
                        Toast.makeText(context, "请输入有效的价格与数量", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    scope.launch {
                        val res = TinyGrailApi.bidCharacter(characterId, price, amount, icebergCb.isChecked)
                        Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                        if (res.success) {
                            changed = true
                            reloadAll()
                        }
                    }
                }
            }
            val sellBtn = TextView(context).apply {
                text = "卖出挂单"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 13f
                setBackgroundResource(R.drawable.bg_round_rect)
                backgroundTintList = ColorStateList.valueOf(TinyGrailListAdapter.COLOR_FALL)
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    val price = priceEt.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                    val amount = amountEt.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    if (price <= 0 || amount <= 0) {
                        Toast.makeText(context, "请输入有效的价格与数量", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    scope.launch {
                        val res = TinyGrailApi.askCharacter(characterId, price, amount, icebergCb.isChecked)
                        Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                        if (res.success) {
                            changed = true
                            reloadAll()
                        }
                    }
                }
            }
            btnRow.addView(buyBtn)
            btnRow.addView(sellBtn)
            tradeContainer.addView(btnRow)

            // 深度盘口（点击任意行自动填入价格）
            currentDepth?.let { depth ->
                tradeContainer.addView(makeSectionTitle("深度盘口（点击填入价格）"))
                val depthGrid = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                val bidCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(8f)
                    }
                }
                val askCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }

                bidCol.addView(TextView(context).apply {
                    text = "买盘 (Bids)"
                    textSize = 11f
                    setTextColor(TinyGrailListAdapter.COLOR_RISE)
                    setPadding(0, 0, 0, dp(4f))
                })
                askCol.addView(TextView(context).apply {
                    text = "卖盘 (Asks)"
                    textSize = 11f
                    setTextColor(TinyGrailListAdapter.COLOR_FALL)
                    setPadding(0, 0, 0, dp(4f))
                })

                val visibleBids = depth.bids.filter { it.price > 0 }.take(6)
                if (visibleBids.isEmpty()) {
                    bidCol.addView(TextView(context).apply {
                        text = "暂无买单"
                        textSize = 12f
                        setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
                    })
                } else {
                    visibleBids.forEach { o ->
                        bidCol.addView(TextView(context).apply {
                            text = "₵${String.format(Locale.US, "%.2f", o.price)}  ×${o.amount}"
                            textSize = 12f
                            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
                            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                            setBackgroundResource(R.drawable.bg_selectable)
                            setOnClickListener {
                                priceEt.setText(String.format(Locale.US, "%.2f", o.price))
                                amountEt.setText(o.amount.toString())
                            }
                        })
                    }
                }

                val visibleAsks = depth.asks.filter { it.price > 0 }.take(6)
                if (visibleAsks.isEmpty()) {
                    askCol.addView(TextView(context).apply {
                        text = "暂无卖单"
                        textSize = 12f
                        setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
                    })
                } else {
                    visibleAsks.forEach { o ->
                        askCol.addView(TextView(context).apply {
                            text = "₵${String.format(Locale.US, "%.2f", o.price)}  ×${o.amount}"
                            textSize = 12f
                            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
                            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                            setBackgroundResource(R.drawable.bg_selectable)
                            setOnClickListener {
                                priceEt.setText(String.format(Locale.US, "%.2f", o.price))
                                amountEt.setText(o.amount.toString())
                            }
                        })
                    }
                }
                depthGrid.addView(bidCol)
                depthGrid.addView(askCol)
                tradeContainer.addView(depthGrid)
            }

            // 当前活跃挂单（一键撤单）
            val userChara = currentUserChara
            if (userChara != null && (userChara.bids.isNotEmpty() || userChara.asks.isNotEmpty())) {
                tradeContainer.addView(makeSectionTitle("我的当前委托"))
                userChara.bids.forEach { bid ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4f), 0, dp(4f))
                    }
                    row.addView(TextView(context).apply {
                        text = "买单 ₵${String.format(Locale.US, "%.2f", bid.price)} × ${bid.amount}"
                        textSize = 12f
                        setTextColor(TinyGrailListAdapter.COLOR_RISE)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(makeOutlinedBtn("撤单") {
                        scope.launch {
                            val res = TinyGrailApi.cancelBid(bid.id)
                            Toast.makeText(context, res.message.ifEmpty { "已撤单" }, Toast.LENGTH_SHORT).show()
                            if (res.success) {
                                changed = true
                                reloadAll()
                            }
                        }
                    })
                    tradeContainer.addView(row)
                }
                userChara.asks.forEach { ask ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4f), 0, dp(4f))
                    }
                    row.addView(TextView(context).apply {
                        text = "卖单 ₵${String.format(Locale.US, "%.2f", ask.price)} × ${ask.amount}"
                        textSize = 12f
                        setTextColor(TinyGrailListAdapter.COLOR_FALL)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(makeOutlinedBtn("撤单") {
                        scope.launch {
                            val res = TinyGrailApi.cancelAsk(ask.id)
                            Toast.makeText(context, res.message.ifEmpty { "已撤单" }, Toast.LENGTH_SHORT).show()
                            if (res.success) {
                                changed = true
                                reloadAll()
                            }
                        }
                    })
                    tradeContainer.addView(row)
                }
            }

            // 扩展功能操作栏（资产重组 / 竞拍 / 往期拍卖）
            tradeContainer.addView(makeSectionTitle("更多操作"))
            val extraRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            val btnSacrifice = makeOutlinedBtn("资产重组") { showSacrificeDialog(c) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6f)
                }
            }
            val btnAuction = makeOutlinedBtn("英灵殿竞拍") { showAuctionDialog(c) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6f)
                }
            }
            val btnHistory = makeOutlinedBtn("往期拍卖") { showAuctionHistoryDialog(c) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            extraRow.addView(btnSacrifice)
            extraRow.addView(btnAuction)
            extraRow.addView(btnHistory)
            tradeContainer.addView(extraRow)
        }

        fun updateTabVisibility() {
            if (selectedTab == TAB_TRADE) {
                tradeScroll.visibility = View.VISIBLE
                listRv.visibility = View.GONE
                renderTradeTab()
            } else {
                tradeScroll.visibility = View.GONE
                listRv.visibility = View.VISIBLE
                renderListTab()
            }
        }

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                selectedTab = tab.position
                updateTabVisibility()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        reloadAll = {
            progressBar.visibility = View.VISIBLE
            scope.launch {
                val assetsRes = TinyGrailApi.getUserAssets()
                currentAssets = assetsRes.data
                authBar.visibility = if (assetsRes.unauthorized) View.VISIBLE else View.GONE

                val charaRes = TinyGrailApi.getCharacter(characterId)
                if (!charaRes.success || charaRes.data == null) {
                    isUnlisted = true
                    currentChara = null
                    titleTv.text = "小圣杯 · 角色 #$characterId"
                    nameTv.text = "角色 #$characterId"
                    metricsTv.text = charaRes.message.ifEmpty { "尚未开启小圣杯" }
                    holdingTv.visibility = View.GONE
                    progressBar.visibility = View.GONE
                    updateTabVisibility()
                    return@launch
                }

                isUnlisted = false
                val c = charaRes.data
                currentChara = c
                titleTv.text = "小圣杯 · ${c.name}"
                nameTv.text = c.name.ifEmpty { "角色 #$characterId" }
                TinyGrailListAdapter.loadRoundedImage(avatarIv, c.icon, R.drawable.placeholder)

                if (c.isIco) {
                    val pred = TinyGrailFormat.calculateIco(c.total, c.users)
                    metricsTv.text = "ICO Lv.${pred.level} · 已筹 ${TinyGrailFormat.formatCurrency(c.total)} · ${c.users}人 · ${TinyGrailFormat.formatCountdown(c.end)}"
                    val userIco = TinyGrailApi.getUserICOInfo(c.icoId)
                    currentUserIcoAmount = userIco.data ?: 0.0
                    if (currentUserIcoAmount > 0) {
                        holdingTv.visibility = View.VISIBLE
                        holdingTv.text = "我已注资 ${TinyGrailFormat.formatCurrency(currentUserIcoAmount, abbreviate = false)}"
                    } else {
                        holdingTv.visibility = View.GONE
                    }
                    currentHolders = TinyGrailApi.getICOUsers(c.icoId, 1, 30).data?.items.orEmpty()
                    currentTemples = emptyList()
                    currentHistory = emptyList()
                } else {
                    metricsTv.text = buildString {
                        append("现价 ${TinyGrailFormat.formatCurrency(c.current, abbreviate = false)}")
                        append(" (${TinyGrailFormat.formatFluctuation(c.fluctuation)})")
                        if (c.level > 0) append(" · Lv.${c.level}")
                        if (c.stars > 0) append(" · ★${c.stars}")
                        if (c.marketValue > 0) append("\n市值 ${TinyGrailFormat.formatCurrency(c.marketValue)}")
                        if (c.total > 0) append(" · 流通 ${TinyGrailFormat.formatCount(c.total)}")
                        if (c.rate > 0) append(" · 股息 ${String.format(Locale.US, "%.2f", c.rate)}")
                    }
                    val uRes = TinyGrailApi.getUserCharacter(characterId)
                    currentUserChara = uRes.data
                    if (uRes.success && uRes.data != null) {
                        holdingTv.visibility = View.VISIBLE
                        holdingTv.text = "我的持股：${uRes.data.amount} 股 · 固定资产：${uRes.data.sacrifices}"
                    } else {
                        holdingTv.visibility = View.GONE
                    }
                    currentDepth = TinyGrailApi.getCharacterDepth(characterId).data
                    currentPool = TinyGrailApi.getCharacterPool(characterId).data ?: 0
                    currentTemples = TinyGrailApi.getCharacterTemples(characterId).data.orEmpty()
                    currentHolders = TinyGrailApi.getCharacterUsers(characterId, 1, 30).data?.items.orEmpty()
                    currentHistory = TinyGrailApi.getCharacterTradeHistory(characterId, 1, 30).data?.items.orEmpty()
                }

                progressBar.visibility = View.GONE
                updateTabVisibility()
            }
        }

        dialog.setOnDismissListener {
            scope.cancel()
            if (changed) onDismissOrChanged()
        }
        dialog.window?.let { win ->
            val dm = context.resources.displayMetrics
            win.setLayout((dm.widthPixels * 0.95f).toInt(), (dm.heightPixels * 0.86f).toInt())
        }
        dialog.show()
        tabLayout.getTabAt(initialTab.coerceIn(0, 3))?.select()
        reloadAll()
    }
}
