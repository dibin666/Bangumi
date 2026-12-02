package soko.ekibun.bangumi.ui.gadget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import kotlinx.android.synthetic.main.content_gadgets.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.bangumi.GadgetApi
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.ui.login.LoginActivity
import soko.ekibun.bangumi.ui.view.BaseFragmentActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil
import java.util.Locale

/**
 * Bangumi 超合金组件管理原生页面（MD1 风格）
 * 支持查看并启停当前账号已安装/创建的超合金组件
 */
class GadgetActivity : BaseFragmentActivity(R.layout.content_gadgets) {
    private val myGadgets = ArrayList<GadgetApi.GadgetItem>()
    private val collectedGadgets = ArrayList<GadgetApi.GadgetItem>()
    private val togglingIds = HashSet<Int>()
    private var filterQuery = ""

    private val adapter = GadgetListAdapter(
        onItemClick = { item -> showGadgetDetailDialog(item) },
        onToggleClick = { item -> toggleGadget(item) },
        isToggling = { id -> id in togglingIds }
    )

    override fun onViewCreated(view: View) {
        title = getString(R.string.gadgets_title)
        collapsibleAppBarHelper.onTitleClickListener = {
            if (item_list.canScrollVertically(-1)) {
                item_list.stopScroll()
                item_list.scrollToPosition(0)
            } else {
                WebActivity.startActivity(this, GadgetApi.GADGETS_URL)
            }
        }

        item_list.layoutManager = LinearLayoutManager(this)
        item_list.adapter = adapter
        item_swipe.setOnRefreshListener { loadGadgets() }

        input_gadget_filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                filterQuery = s?.toString()?.trim().orEmpty()
                rebuildDisplayList()
            }
        })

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

        loadGadgets()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.action_gadgets, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_gadgets_refresh -> {
                loadGadgets()
                return true
            }
            R.id.action_gadgets_garage -> {
                WebActivity.startActivity(this, GadgetApi.GARAGE_URL)
                return true
            }
            R.id.action_gadgets_web -> {
                WebActivity.startActivity(this, GadgetApi.GADGETS_URL)
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == WebActivity.REQUEST_AUTH && resultCode == Activity.RESULT_OK) {
            loadGadgets()
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun showBanner(message: String?) {
        if (message.isNullOrBlank()) {
            gadget_status_banner.visibility = View.GONE
            gadget_status_banner.text = ""
        } else {
            gadget_status_banner.text = message
            gadget_status_banner.visibility = View.VISIBLE
        }
    }

    private fun loadGadgets() {
        item_swipe.isRefreshing = true
        showBanner(null)
        subscribe(
            key = KEY_LOAD,
            onError = { e ->
                item_swipe.isRefreshing = false
                showBanner("加载超合金组件失败：${e.message ?: "请检查网络后重试"}")
            }
        ) {
            val result = GadgetApi.fetchInstalledGadgets()
            item_swipe.isRefreshing = false
            if (result.needLogin) {
                myGadgets.clear()
                collectedGadgets.clear()
                rebuildDisplayList()
                showBanner(result.errorMessage.ifEmpty { "请先登录后再管理超合金组件" })
                AlertDialog.Builder(this@GadgetActivity)
                    .setTitle(R.string.login)
                    .setMessage(result.errorMessage.ifEmpty { "管理超合金组件需要先登录 Bangumi 账号。" })
                    .setPositiveButton(R.string.login) { _, _ ->
                        LoginActivity.startActivityForAuth(this@GadgetActivity, WebActivity.REQUEST_AUTH)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
                return@subscribe
            }
            if (result.errorMessage.isNotEmpty()) {
                showBanner(result.errorMessage)
            }
            myGadgets.clear()
            myGadgets.addAll(result.myGadgets)
            collectedGadgets.clear()
            collectedGadgets.addAll(result.collectedGadgets)
            TinyGrailManager.onGadgetListSynced(result)
            updateTitleSubtitle()
            rebuildDisplayList()
        }
    }

    private fun allCurrentGadgets(): List<GadgetApi.GadgetItem> {
        val map = LinkedHashMap<Int, GadgetApi.GadgetItem>()
        myGadgets.forEach { map[it.id] = it }
        collectedGadgets.forEach { map.putIfAbsent(it.id, it) }
        return map.values.toList()
    }

    private fun updateTitleSubtitle() {
        val all = allCurrentGadgets()
        val enabledCount = all.count { it.enabled }
        val subtitle = if (all.isEmpty()) null else getString(R.string.gadget_subtitle_count, enabledCount, all.size)
        collapsibleAppBarHelper.setTitle(getString(R.string.gadgets_title), subtitle)
    }

    private fun matchesFilter(item: GadgetApi.GadgetItem): Boolean {
        if (filterQuery.isEmpty()) return true
        val q = filterQuery.toLowerCase(Locale.ROOT)
        return item.title.toLowerCase(Locale.ROOT).contains(q) ||
            item.description.toLowerCase(Locale.ROOT).contains(q) ||
            item.tags.any { it.toLowerCase(Locale.ROOT).contains(q) } ||
            item.id.toString().contains(q)
    }

    private fun rebuildDisplayList() {
        val rows = ArrayList<GadgetRow>()
        val filteredMine = myGadgets.filter { matchesFilter(it) }
        val filteredCollected = collectedGadgets.filter { matchesFilter(it) }
        if (filteredMine.isNotEmpty()) {
            rows.add(GadgetRow.Header(getString(R.string.gadget_section_mine, filteredMine.size)))
            filteredMine.forEach { rows.add(GadgetRow.Item(it)) }
        }
        if (filteredCollected.isNotEmpty()) {
            rows.add(GadgetRow.Header(getString(R.string.gadget_section_enabled, filteredCollected.size)))
            filteredCollected.forEach { rows.add(GadgetRow.Item(it)) }
        }
        if (rows.isEmpty() && !item_swipe.isRefreshing) {
            rows.add(
                GadgetRow.Empty(
                    if (filterQuery.isNotEmpty()) getString(R.string.gadget_empty_filter)
                    else getString(R.string.gadget_empty_list)
                )
            )
        }
        adapter.submitRows(rows)
    }

    private fun toggleGadget(item: GadgetApi.GadgetItem) {
        if (item.id in togglingIds) return
        togglingIds.add(item.id)
        adapter.notifyDataSetChanged()
        subscribe(
            key = "${KEY_TOGGLE}_${item.id}",
            onError = { e ->
                togglingIds.remove(item.id)
                adapter.notifyDataSetChanged()
                Toast.makeText(this@GadgetActivity, "切换失败：${e.message ?: "请重试"}", Toast.LENGTH_SHORT).show()
            }
        ) {
            val res = GadgetApi.toggleGadget(item)
            togglingIds.remove(item.id)
            if (res.success) {
                val updated = item.copy(enabled = res.newEnabled, toggleHref = res.newToggleHref)
                replaceGadgetInList(myGadgets, updated)
                replaceGadgetInList(collectedGadgets, updated)
                TinyGrailManager.onGadgetToggled(updated, allCurrentGadgets())
                updateTitleSubtitle()
                rebuildDisplayList()
                Toast.makeText(this@GadgetActivity, res.message, Toast.LENGTH_SHORT).show()
            } else {
                adapter.notifyDataSetChanged()
                Toast.makeText(this@GadgetActivity, res.message.ifEmpty { "操作失败" }, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun replaceGadgetInList(list: MutableList<GadgetApi.GadgetItem>, updated: GadgetApi.GadgetItem) {
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            list[idx] = updated
        }
    }

    private fun showGadgetDetailDialog(item: GadgetApi.GadgetItem) {
        val message = buildString {
            append("组件 ID：#${item.id}")
            if (item.collectCount > 0) append(" · ${item.collectCount} 人启用")
            if (item.createdAt.isNotEmpty()) append("\n创建于：${item.createdAt}")
            if (item.updatedAt.isNotEmpty()) append("\n更新于：${item.updatedAt}")
            if (item.tags.isNotEmpty()) append("\n标签：${item.tags.joinToString(" / ")}")
            if (item.description.isNotEmpty()) append("\n\n${item.description}")
            if (item.alarm.isNotEmpty()) append("\n\n${item.alarm}")
            if (item.isTinyGrailPlugin) {
                append("\n\n提示：本应用已为小圣杯提供原生 MD1 界面适配，启用后自动生效，也可在设置中手动开关。")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(item.title)
            .setMessage(message)
            .setPositiveButton(if (item.enabled) R.string.gadget_disable else R.string.gadget_enable) { _, _ ->
                toggleGadget(item)
            }
            .setNeutralButton(R.string.gadget_view_web) { _, _ ->
                WebActivity.startActivity(this, item.url)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    sealed class GadgetRow {
        data class Header(val title: String) : GadgetRow()
        data class Item(val item: GadgetApi.GadgetItem) : GadgetRow()
        data class Empty(val message: String) : GadgetRow()
    }

    class GadgetListAdapter(
        private val onItemClick: (GadgetApi.GadgetItem) -> Unit,
        private val onToggleClick: (GadgetApi.GadgetItem) -> Unit,
        private val isToggling: (Int) -> Boolean
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<GadgetRow>()

        fun submitRows(newRows: List<GadgetRow>) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is GadgetRow.Header -> TYPE_HEADER
            is GadgetRow.Item -> TYPE_ITEM
            is GadgetRow.Empty -> TYPE_EMPTY
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_HEADER -> HeaderVH(inflater.inflate(R.layout.item_gadget_header, parent, false))
                TYPE_EMPTY -> EmptyVH(inflater.inflate(R.layout.view_empty, parent, false))
                else -> ItemVH(inflater.inflate(R.layout.item_gadget, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is GadgetRow.Header -> {
                    (holder as HeaderVH).title.text = row.title
                }
                is GadgetRow.Empty -> {
                    (holder as EmptyVH).bind(row.message)
                }
                is GadgetRow.Item -> {
                    (holder as ItemVH).bind(row.item, isToggling(row.item.id), onItemClick, onToggleClick)
                }
            }
        }

        private class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.gadget_section_title)
        }

        private class EmptyVH(view: View) : RecyclerView.ViewHolder(view) {
            private val label: TextView? = view.findViewById(android.R.id.text1)
                ?: (view as? ViewGroup)?.let { findFirstTextView(it) }

            fun bind(msg: String) {
                label?.text = msg
            }

            private fun findFirstTextView(vg: ViewGroup): TextView? {
                for (i in 0 until vg.childCount) {
                    val c = vg.getChildAt(i)
                    if (c is TextView) return c
                    if (c is ViewGroup) findFirstTextView(c)?.let { return it }
                }
                return null
            }
        }

        private class ItemVH(view: View) : RecyclerView.ViewHolder(view) {
            private val icon: ImageView = view.findViewById(R.id.gadget_icon)
            private val iconFallback: ImageView = view.findViewById(R.id.gadget_icon_fallback)
            private val title: TextView = view.findViewById(R.id.gadget_title)
            private val nativeBadge: TextView = view.findViewById(R.id.gadget_native_badge)
            private val meta: TextView = view.findViewById(R.id.gadget_meta)
            private val desc: TextView = view.findViewById(R.id.gadget_desc)
            private val alarm: TextView = view.findViewById(R.id.gadget_alarm)
            private val toggle: SwitchCompat = view.findViewById(R.id.gadget_switch)
            private val progress: ProgressBar = view.findViewById(R.id.gadget_progress)

            fun bind(
                item: GadgetApi.GadgetItem,
                loading: Boolean,
                onItemClick: (GadgetApi.GadgetItem) -> Unit,
                onToggleClick: (GadgetApi.GadgetItem) -> Unit
            ) {
                title.text = item.title
                nativeBadge.visibility = if (item.isTinyGrailPlugin) View.VISIBLE else View.GONE

                val metaParts = ArrayList<String>()
                metaParts.add("#${item.id}")
                if (item.updatedAt.isNotEmpty()) metaParts.add("更新 ${item.updatedAt}")
                if (item.collectCount > 0) metaParts.add("${item.collectCount} 人启用")
                meta.text = metaParts.joinToString(" · ")

                if (item.description.isNotEmpty()) {
                    desc.text = item.description
                    desc.visibility = View.VISIBLE
                } else {
                    desc.visibility = View.GONE
                }

                if (item.alarm.isNotEmpty()) {
                    alarm.text = item.alarm
                    alarm.visibility = View.VISIBLE
                } else {
                    alarm.visibility = View.GONE
                }

                if (item.icon.isNotEmpty()) {
                    icon.visibility = View.VISIBLE
                    iconFallback.visibility = View.GONE
                    GlideUtil.with(icon)
                        ?.load(item.icon)
                        ?.apply(
                            RequestOptions()
                                .transform(CenterCrop(), RoundedCorners(ResourceUtil.toPixels(6f)))
                                .error(R.drawable.ic_widgets)
                        )
                        ?.into(icon)
                } else {
                    icon.visibility = View.GONE
                    iconFallback.visibility = View.VISIBLE
                }

                toggle.setOnCheckedChangeListener(null)
                toggle.isChecked = item.enabled
                toggle.visibility = if (loading) View.INVISIBLE else View.VISIBLE
                progress.visibility = if (loading) View.VISIBLE else View.GONE
                toggle.isEnabled = !loading
                toggle.setOnClickListener {
                    // 保持旧状态直到请求完成，避免未完成时视觉闪烁
                    toggle.isChecked = item.enabled
                    onToggleClick(item)
                }

                itemView.setOnClickListener { onItemClick(item) }
            }
        }

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_ITEM = 1
            private const val TYPE_EMPTY = 2
        }
    }

    companion object {
        private const val KEY_LOAD = "gadgets_load"
        private const val KEY_TOGGLE = "gadgets_toggle"

        fun parseIntent(context: Context): Intent = Intent(context, GadgetActivity::class.java)

        fun startActivity(context: Context) {
            context.startActivity(parseIntent(context))
        }
    }
}
