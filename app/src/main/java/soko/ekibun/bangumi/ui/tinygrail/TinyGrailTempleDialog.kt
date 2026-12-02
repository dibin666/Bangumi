package soko.ekibun.bangumi.ui.tinygrail

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.bumptech.glide.request.RequestOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.tinygrail.TinyGrailApi
import soko.ekibun.bangumi.api.tinygrail.TinyGrailFormat
import soko.ekibun.bangumi.api.tinygrail.TinyGrailTemple
import soko.ekibun.bangumi.model.UserModel
import soko.ekibun.bangumi.ui.topic.PhotoPagerAdapter
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.util.GlideUtil
import soko.ekibun.bangumi.util.ResourceUtil

/**
 * 小圣杯圣殿详情对话框（MD1 风格）
 * 支持查看高清封面、台词、属性，以及对自己圣殿的精炼/改台词/转化星之力/拆除操作
 */
object TinyGrailTempleDialog {

    fun show(
        context: Context,
        temple: TinyGrailTemple,
        onChanged: () -> Unit = {},
        onOpenCharacter: (Int) -> Unit = { id -> TinyGrailCharacterDialog.show(context, id) }
    ) {
        val isOwner = !UserModel.current()?.username.isNullOrEmpty() &&
            (temple.userName.equals(UserModel.current()?.username, ignoreCase = true) ||
                temple.name.equals(UserModel.current()?.username, ignoreCase = true))

        val pad = ResourceUtil.toPixels(16f)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val coverUrl = temple.displayCover
        if (coverUrl.isNotEmpty()) {
            val coverIv = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ResourceUtil.toPixels(260f)
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            GlideUtil.with(coverIv)
                ?.load(coverUrl)
                ?.apply(RequestOptions().placeholder(R.drawable.placeholder).error(R.drawable.err_404))
                ?.into(coverIv)
            coverIv.setOnClickListener {
                PhotoPagerAdapter.showWindow(coverIv, listOf(coverUrl), listOf(coverIv.drawable))
            }
            container.addView(coverIv)
        }

        val badgeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = ResourceUtil.toPixels(12f)
            layoutParams = lp
        }
        val levelPill = TextView(context).apply {
            text = buildString {
                append(TinyGrailFormat.templeLevelLabel(temple.level))
                if (temple.refine > 0) append(" +${temple.refine}")
            }
            setTextColor(Color.WHITE)
            textSize = 11f
            setBackgroundResource(R.drawable.bg_round_rect)
            backgroundTintList = ColorStateList.valueOf(TinyGrailFormat.templeLevelColor(temple.level))
            setPadding(ResourceUtil.toPixels(8f), ResourceUtil.toPixels(3f), ResourceUtil.toPixels(8f), ResourceUtil.toPixels(3f))
        }
        val charNameTv = TextView(context).apply {
            text = temple.displayCharacterName
            textSize = 17f
            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = ResourceUtil.toPixels(8f)
            layoutParams = lp
        }
        badgeRow.addView(levelPill)
        badgeRow.addView(charNameTv)
        container.addView(badgeRow)

        val infoText = buildString {
            if (temple.nickname.isNotEmpty()) append("拥有者：${temple.nickname}")
            if (temple.assets > 0 || temple.sacrifices > 0) {
                if (isNotEmpty()) append("\n")
                append("固定资产：${temple.assets} / ${temple.sacrifices}")
            }
            if (temple.starForces > 0) {
                if (isNotEmpty()) append(" · ")
                append("星之力：${temple.starForces}")
            }
            if (temple.link != null) {
                if (isNotEmpty()) append("\n")
                append("已连接圣殿：${temple.link.displayCharacterName}")
            }
        }
        if (infoText.isNotEmpty()) {
            val infoTv = TextView(context).apply {
                text = infoText
                textSize = 13f
                setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorSecondary))
                setPadding(0, ResourceUtil.toPixels(8f), 0, 0)
            }
            container.addView(infoTv)
        }

        val lineTv = TextView(context).apply {
            text = if (temple.line.isNotEmpty()) "「${temple.line}」" else "暂无圣殿台词"
            textSize = 14f
            setTextColor(ResourceUtil.resolveColorAttr(context, android.R.attr.textColorPrimary))
            setPadding(0, ResourceUtil.toPixels(10f), 0, ResourceUtil.toPixels(6f))
        }
        container.addView(lineTv)

        scroll.addView(container)

        val builder = AlertDialog.Builder(context)
            .setTitle(temple.displayCharacterName)
            .setView(scroll)
            .setPositiveButton("角色交易") { _, _ ->
                if (temple.characterId > 0) onOpenCharacter(temple.characterId)
            }
            .setNegativeButton(R.string.cancel, null)

        val ownerUsername = temple.userName.takeIf { it.isNotEmpty() && it != temple.displayCharacterName }
        if (!ownerUsername.isNullOrEmpty() && !isOwner) {
            builder.setNeutralButton("访问拥有者") { _, _ ->
                context.startActivity(UserActivity.parseIntent(context, ownerUsername))
            }
        }

        val dialog = builder.create()

        if (isOwner && temple.characterId > 0) {
            val actionsTitle = TextView(context).apply {
                text = "圣殿管理"
                textSize = 12f
                setTextColor(ResourceUtil.resolveColorAttr(context, R.attr.colorAccent))
                setPadding(0, ResourceUtil.toPixels(10f), 0, ResourceUtil.toPixels(6f))
            }
            container.addView(actionsTitle)

            val actionsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            fun makeActionButton(label: String, onClick: () -> Unit): TextView {
                return TextView(context).apply {
                    text = label
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(ResourceUtil.resolveColorAttr(context, R.attr.colorAccent))
                    setBackgroundResource(R.drawable.bg_md1_captcha)
                    val pV = ResourceUtil.toPixels(8f)
                    val pH = ResourceUtil.toPixels(6f)
                    setPadding(pH, pV, pH, pV)
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    lp.marginEnd = ResourceUtil.toPixels(6f)
                    layoutParams = lp
                    setOnClickListener { onClick() }
                }
            }

            actionsRow.addView(makeActionButton("改台词") {
                val input = EditText(context).apply {
                    setText(temple.line)
                    hint = "输入圣殿台词"
                }
                AlertDialog.Builder(context)
                    .setTitle("修改圣殿台词")
                    .setView(input)
                    .setPositiveButton(R.string.ok) { _, _ ->
                        val newLine = input.text?.toString()?.trim().orEmpty()
                        CoroutineScope(Dispatchers.Main).launch {
                            val res = TinyGrailApi.changeTempleLine(temple.characterId, newLine)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_SHORT).show()
                            if (res.success) {
                                lineTv.text = if (newLine.isNotEmpty()) "「$newLine」" else "暂无圣殿台词"
                                onChanged()
                            }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            })

            actionsRow.addView(makeActionButton("精炼") {
                AlertDialog.Builder(context)
                    .setTitle("精炼圣殿")
                    .setMessage("确认对「${temple.displayCharacterName}」执行精炼操作？")
                    .setPositiveButton(R.string.ok) { _, _ ->
                        CoroutineScope(Dispatchers.Main).launch {
                            val res = TinyGrailApi.refineCharacter(temple.characterId)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                            if (res.success) {
                                onChanged()
                                dialog.dismiss()
                            }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            })

            actionsRow.addView(makeActionButton("星之力") {
                val input = EditText(context).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    hint = "输入转化的固定资产数量"
                }
                AlertDialog.Builder(context)
                    .setTitle("转化星之力")
                    .setView(input)
                    .setPositiveButton(R.string.ok) { _, _ ->
                        val count = input.text?.toString()?.trim()?.toIntOrNull() ?: 0
                        if (count <= 0) {
                            Toast.makeText(context, "请输入有效数量", Toast.LENGTH_SHORT).show()
                            return@setPositiveButton
                        }
                        CoroutineScope(Dispatchers.Main).launch {
                            val res = TinyGrailApi.convertStarForces(temple.characterId, count)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                            if (res.success) {
                                onChanged()
                                dialog.dismiss()
                            }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            })

            actionsRow.addView(makeActionButton("拆除") {
                AlertDialog.Builder(context)
                    .setTitle("拆除圣殿")
                    .setMessage("拆除「${temple.displayCharacterName}」的圣殿不可恢复，确认继续？")
                    .setPositiveButton(R.string.ok) { _, _ ->
                        CoroutineScope(Dispatchers.Main).launch {
                            val res = TinyGrailApi.destroyTemple(temple.characterId)
                            Toast.makeText(context, res.message.ifEmpty { "操作完成" }, Toast.LENGTH_LONG).show()
                            if (res.success) {
                                onChanged()
                                dialog.dismiss()
                            }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            })

            container.addView(actionsRow)
        }

        dialog.show()
    }
}
