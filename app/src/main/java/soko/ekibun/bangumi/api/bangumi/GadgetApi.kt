package soko.ekibun.bangumi.api.bangumi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import soko.ekibun.bangumi.util.HttpUtil

/**
 * Bangumi 超合金组件（/settings/gadgets）网络与解析器
 */
object GadgetApi {
    const val GADGETS_URL = "${Bangumi.SERVER}/settings/gadgets"
    const val GARAGE_URL = "${Bangumi.SERVER}/dev/garage"

    val TINYGRAIL_PLUGIN_IDS = setOf(1143, 4058)

    data class GadgetItem(
        val id: Int,
        val title: String,
        val icon: String = "",
        val badge: String = "组件",
        val tags: List<String> = emptyList(),
        val createdAt: String = "",
        val updatedAt: String = "",
        val collectCount: Int = 0,
        val description: String = "",
        val alarm: String = "",
        val toggleHref: String = "",
        val enabled: Boolean = true,
        val isMine: Boolean = false
    ) {
        val url: String get() = "${Bangumi.SERVER}/dev/app/$id"

        val isTinyGrailPlugin: Boolean
            get() {
                if (id in TINYGRAIL_PLUGIN_IDS) return true
                if (title.contains("TinyGrail", ignoreCase = true)) return true
                if (title.contains("小圣杯") &&
                    !title.contains("bot", ignoreCase = true) &&
                    !title.contains("助手") &&
                    !title.contains("信息增强")
                ) return true
                return false
            }
    }

    data class GadgetListResult(
        val myGadgets: List<GadgetItem> = emptyList(),
        val collectedGadgets: List<GadgetItem> = emptyList(),
        val needLogin: Boolean = false,
        val errorMessage: String = ""
    ) {
        val allGadgets: List<GadgetItem>
            get() {
                val map = LinkedHashMap<Int, GadgetItem>()
                myGadgets.forEach { map[it.id] = it }
                collectedGadgets.forEach { map.putIfAbsent(it.id, it) }
                return map.values.toList()
            }

        val enabledCount: Int get() = allGadgets.count { it.enabled }

        val hasTinyGrailEnabled: Boolean
            get() = allGadgets.any { it.enabled && it.isTinyGrailPlugin }
    }

    data class ToggleResult(
        val success: Boolean,
        val newEnabled: Boolean,
        val newToggleHref: String,
        val message: String = ""
    )

    suspend fun fetchInstalledGadgets(): GadgetListResult = withContext(Dispatchers.IO) {
        val resp = HttpUtil.fetch(
            GADGETS_URL,
            HttpUtil.RequestOption(followRedirect = false)
        )
        val location = resp.header("Location").orEmpty()
        if (resp.code in 300..399 && location.contains("/login")) {
            return@withContext GadgetListResult(needLogin = true, errorMessage = "请先登录后再管理超合金组件")
        }
        val html = resp.body?.string().orEmpty()
        parseSettingsGadgetsHtml(html)
    }

    suspend fun toggleGadget(item: GadgetItem): ToggleResult = withContext(Dispatchers.IO) {
        val action = if (item.enabled) "disable" else "enable"
        val rawHref = item.toggleHref.ifEmpty {
            val gh = HttpUtil.formhash
            "/dev/app/${item.id}/$action" + if (gh.isNotEmpty()) "?gh=$gh" else ""
        }
        val fullUrl = Bangumi.parseUrl(rawHref)
        val ajaxUrl = if (fullUrl.contains("ajax=1")) {
            fullUrl
        } else {
            val sep = if (fullUrl.contains("?")) "&" else "?"
            "$fullUrl${sep}ajax=1"
        }
        val resp = HttpUtil.fetch(
            ajaxUrl,
            HttpUtil.RequestOption(
                header = mapOf(
                    "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to GADGETS_URL
                ),
                useCookie = true,
                followRedirect = true
            )
        )
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            return@withContext ToggleResult(
                success = false,
                newEnabled = item.enabled,
                newToggleHref = rawHref,
                message = "操作失败（HTTP ${resp.code}）"
            )
        }
        val notice = BangumiAuthSession.parseNotice(body)
        if (notice.isError && notice.message.isNotEmpty()) {
            return@withContext ToggleResult(
                success = false,
                newEnabled = item.enabled,
                newToggleHref = rawHref,
                message = notice.message
            )
        }
        val newEnabled = !item.enabled
        val flippedHref = if (newEnabled) {
            rawHref.replace("/enable", "/disable")
        } else {
            rawHref.replace("/disable", "/enable")
        }
        ToggleResult(
            success = true,
            newEnabled = newEnabled,
            newToggleHref = flippedHref,
            message = if (newEnabled) "已启用「${item.title}」" else "已停用「${item.title}」"
        )
    }

    fun parseSettingsGadgetsHtml(html: String): GadgetListResult {
        if (html.isBlank()) {
            return GadgetListResult(errorMessage = "页面内容为空，请下拉刷新重试")
        }
        if (BangumiAuthSession.isCloudflareChallenge(html)) {
            return GadgetListResult(errorMessage = "触发了安全验证，请稍后重试或使用网页版查看")
        }
        val notice = BangumiAuthSession.parseNotice(html)
        if (notice.isError && notice.message.contains("登录")) {
            return GadgetListResult(needLogin = true, errorMessage = notice.message)
        }
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("#loginForm") != null) {
            return GadgetListResult(needLogin = true, errorMessage = "请先登录后再管理超合金组件")
        }
        // 顺便刷新 formhash
        Regex("""gh=([A-Za-z0-9]+)""").find(html)?.groupValues?.getOrNull(1)?.let { gh ->
            if (gh.isNotEmpty()) HttpUtil.formhash = gh
        }

        val myList = doc.select("ul.gadgetList.list_my > li").mapNotNull { parseGadgetElement(it, isMine = true) }
        val collectedList = doc.select("ul.gadgetList.list_collected > li").mapNotNull {
            parseGadgetElement(it, isMine = false)
        }

        // 兜底：若页面结构无 list_my / list_collected 类名，则直接解析所有 ul.gadgetList li
        if (myList.isEmpty() && collectedList.isEmpty()) {
            val fallback = doc.select("ul.gadgetList > li").mapNotNull { parseGadgetElement(it, isMine = false) }
            return GadgetListResult(
                collectedGadgets = fallback,
                needLogin = false,
                errorMessage = if (notice.isError) notice.message else ""
            )
        }

        return GadgetListResult(
            myGadgets = myList,
            collectedGadgets = collectedList,
            needLogin = false,
            errorMessage = if (notice.isError) notice.message else ""
        )
    }

    private fun parseGadgetElement(li: Element, isMine: Boolean): GadgetItem? {
        val titleAnchor = li.selectFirst("h3 a.title") ?: li.selectFirst("h3 a")
        val id = li.attr("id").removePrefix("item_").toIntOrNull()
            ?: Regex("""/dev/app/(\d+)""").find(titleAnchor?.attr("href").orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null
        val title = titleAnchor?.text()?.trim().orEmpty().ifEmpty { "组件 #$id" }
        val rawIcon = li.selectFirst("img.avatar")?.attr("src").orEmpty()
        val icon = if (rawIcon.isEmpty() || rawIcon.contains("no_icon_gadget")) "" else Bangumi.parseUrl(rawIcon)
        val badge = li.selectFirst("span.badge_job")?.text()?.trim().orEmpty().ifEmpty { "组件" }
        val tags = li.selectFirst("span.tags")?.text()?.trim().orEmpty()
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        val createdAt = li.selectFirst(".attr_timestamp")?.text()?.trim().orEmpty()
        val updatedAt = li.selectFirst(".attr_lasttouch")?.text()?.trim().orEmpty()
        val collectCount = li.selectFirst(".attr_collects")?.text()?.trim()?.toIntOrNull() ?: 0
        val description = Bangumi.htmlToPlainText(li.selectFirst("p.desc"))
        val alarm = li.selectFirst("span.alarm")?.text()?.trim().orEmpty()
        val toggleBtn = li.selectFirst("a.btnToggleGadget")
        val toggleHref = toggleBtn?.attr("href").orEmpty()
        val enabled = when {
            toggleHref.contains("/disable") -> true
            toggleHref.contains("/enable") -> false
            toggleBtn?.text()?.contains("停用") == true -> true
            toggleBtn?.text()?.contains("启用") == true -> false
            else -> true
        }
        return GadgetItem(
            id = id,
            title = title,
            icon = icon,
            badge = badge,
            tags = tags,
            createdAt = createdAt,
            updatedAt = updatedAt,
            collectCount = collectCount,
            description = description,
            alarm = alarm,
            toggleHref = toggleHref,
            enabled = enabled,
            isMine = isMine
        )
    }

    /**
     * 快速检测页面脚本加载列表是否包含小圣杯组件
     */
    fun detectTinyGrailInPageHtml(html: String): Boolean {
        return TINYGRAIL_PLUGIN_IDS.any { id ->
            html.contains("app_id=$id&") || html.contains("app_id=$id\"") || html.contains("/dev/app/$id/")
        }
    }
}
