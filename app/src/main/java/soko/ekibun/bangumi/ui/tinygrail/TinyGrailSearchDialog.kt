package soko.ekibun.bangumi.ui.tinygrail

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 小圣杯角色搜索对话框（支持关键字搜索或直接输入角色 ID）
 */
object TinyGrailSearchDialog {

    fun show(context: Context, onCharacterPicked: (Int) -> Unit) {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val dialog = Dialog(context)
        fun dp(v: Float) = ResourceUtil.toPixels(v)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ResourceUtil.resolveColorAttr(context, android.R.attr.colorBackground))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ResourceUtil.resolveColorAttr(context, R.attr.colorPrimary))
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.tinygrail_search_title)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(context).apply {
            text = context.getString(R.string.cancel)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(header)

        val searchBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
        }
        val input = EditText(context).apply {
            hint = context.getString(R.string.tinygrail_search_hint)
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSearch = TextView(context).apply {
            text = context.getString(R.string.search)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            setBackgroundResource(R.drawable.bg_md1_button)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(8f)
            layoutParams = lp
        }
        searchBar.addView(input)
        searchBar.addView(btnSearch)
        root.addView(searchBar)

        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f))
        }
        root.addView(progress)

        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val adapter = TinyGrailListAdapter(
            onCharacterClick = { c ->
                dialog.dismiss()
                onCharacterPicked(c.realCharacterId)
            }
        )
        rv.adapter = adapter
        root.addView(rv)

        fun doSearch() {
            val q = input.text?.toString()?.trim().orEmpty()
            if (q.isEmpty()) return
            // 支持直接输入纯数字角色 ID 跳转
            q.toIntOrNull()?.takeIf { it > 0 }?.let { directId ->
                progress.visibility = View.VISIBLE
                scope.launch {
                    val directRes = TinyGrailApi.getCharacter(directId)
                    progress.visibility = View.GONE
                    if (directRes.success && directRes.data != null) {
                        adapter.submitRows(listOf(TinyGrailRow.CharacterRow(directRes.data)))
                    } else {
                        adapter.submitRows(
                            listOf(
                                TinyGrailRow.MessageRow(
                                    message = "角色 #$directId（点击打开小圣杯交易面板）",
                                    actionLabel = "打开",
                                    onAction = {
                                        dialog.dismiss()
                                        onCharacterPicked(directId)
                                    }
                                )
                            )
                        )
                    }
                }
                return
            }

            progress.visibility = View.VISIBLE
            scope.launch {
                val res = TinyGrailApi.searchCharacter(q)
                progress.visibility = View.GONE
                if (res.unauthorized) {
                    adapter.submitRows(
                        listOf(
                            TinyGrailRow.MessageRow(
                                message = "搜索角色需要先授权登录小圣杯（也可直接输入角色数字 ID 打开）",
                                actionLabel = "授权",
                                onAction = {
                                    TinyGrailAuthDialog.show(context) { doSearch() }
                                }
                            )
                        )
                    )
                } else if (!res.success) {
                    Toast.makeText(context, res.message.ifEmpty { "搜索失败" }, Toast.LENGTH_SHORT).show()
                } else {
                    val list = res.data.orEmpty()
                    if (list.isEmpty()) {
                        adapter.submitRows(listOf(TinyGrailRow.MessageRow("未找到匹配角色")))
                    } else {
                        adapter.submitRows(list.map { TinyGrailRow.CharacterRow(it) })
                    }
                }
            }
        }

        btnSearch.setOnClickListener { doSearch() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doSearch()
                true
            } else false
        }

        dialog.setContentView(root)
        dialog.setOnDismissListener { scope.cancel() }
        dialog.window?.let { win ->
            val dm = context.resources.displayMetrics
            win.setLayout((dm.widthPixels * 0.92f).toInt(), (dm.heightPixels * 0.72f).toInt())
        }
        dialog.show()
    }
}
