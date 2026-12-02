package soko.ekibun.bangumi.api.bangumi

import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.util.HttpUtil
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Bangumi 添加新讨论（超展开 / 小组 / 条目讨论版）网络与表单解析器
 */
object NewTopicApi {
    const val TYPE_GROUP = "group"
    const val TYPE_SUBJECT = "subject"

    private val reservedGroupSlugs = setOf(
        "topic", "discover", "all", "mine", "my_topic", "my_reply", "new_topic", "category"
    )

    data class TargetOption(
        val type: String,
        val id: String,
        val name: String,
        val subtitle: String = ""
    ) {
        fun matchesQuery(query: String): Boolean {
            val q = query.trim().toLowerCase(java.util.Locale.ROOT)
            if (q.isEmpty()) return true
            return name.toLowerCase(java.util.Locale.ROOT).contains(q) ||
                subtitle.toLowerCase(java.util.Locale.ROOT).contains(q) ||
                id.toLowerCase(java.util.Locale.ROOT).contains(q)
        }

        val metaLabel: String
            get() = buildString {
                if (subtitle.isNotEmpty() && subtitle != name) {
                    append(subtitle)
                    append(" · ")
                }
                append(if (type == TYPE_SUBJECT) "条目 #$id" else "小组 #$id")
            }

        override fun toString(): String = name
    }

    data class FormData(
        val formhash: String = "",
        val submitValue: String = "加上去",
        val pageTitle: String = "",
        val groups: List<TargetOption> = emptyList(),
        val subjects: List<TargetOption> = emptyList(),
        val needLogin: Boolean = false,
        val errorMessage: String = ""
    )

    data class CreateResult(
        val success: Boolean,
        val topicModel: String = TYPE_GROUP,
        val topicId: Int = 0,
        val message: String = "",
        val needLogin: Boolean = false,
        val requiresWebFallback: Boolean = false
    )

    suspend fun fetchRakuenForm(): FormData = withContext(Dispatchers.IO) {
        val resp = HttpUtil.fetch(
            "${Bangumi.SERVER}/rakuen/new_topic",
            HttpUtil.RequestOption(followRedirect = false)
        )
        val location = resp.header("Location").orEmpty()
        if (resp.code in 300..399 && (location.contains("/login") || location.contains("/group/discover"))) {
            return@withContext FormData(needLogin = true, errorMessage = "请先登录 Bangumi 账号后再发布新讨论")
        }
        val html = resp.body?.string().orEmpty()
        parseRakuenNewTopicHtml(html)
    }

    suspend fun fetchTargetForm(type: String, targetId: String): FormData = withContext(Dispatchers.IO) {
        val url = when (type) {
            TYPE_SUBJECT -> "${Bangumi.SERVER}/subject/$targetId/new_topic"
            else -> "${Bangumi.SERVER}/group/$targetId/new_topic"
        }
        val resp = HttpUtil.fetch(url, HttpUtil.RequestOption(followRedirect = false))
        val location = resp.header("Location").orEmpty()
        if (resp.code in 300..399 && location.contains("/login")) {
            return@withContext FormData(needLogin = true, errorMessage = "请先登录 Bangumi 账号后再发布新讨论")
        }
        val html = resp.body?.string().orEmpty()
        parseTargetNewTopicHtml(html, type, targetId)
    }

    /**
     * 获取发现页热门小组与已加入小组（用于小组自动补全）
     */
    suspend fun fetchDiscoverGroups(): List<TargetOption> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, TargetOption>()
        listOf("${Bangumi.SERVER}/group/mine", "${Bangumi.SERVER}/group/discover").forEach { url ->
            try {
                val html = HttpUtil.fetch(url).body?.string().orEmpty()
                parseGroupLinksHtml(html).forEach { opt ->
                    result.putIfAbsent(opt.id, opt)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore individual source failures
            }
        }
        result.values.toList()
    }

    /**
     * 按标识精确查找小组（支持用户输入小组英文标识或数字 ID 时自动补全）
     */
    suspend fun lookupGroupBySlug(slug: String): TargetOption? = withContext(Dispatchers.IO) {
        val clean = slug.trim()
        if (clean.isEmpty() || clean in reservedGroupSlugs || !Regex("""^[A-Za-z0-9_\-]{1,48}$""").matches(clean)) {
            return@withContext null
        }
        try {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/group/$clean").body?.string().orEmpty()
            val doc = Jsoup.parse(html)
            if (doc.selectFirst("#colunmNotice") != null) return@withContext null
            val title = doc.selectFirst("h1.SecondaryNavTitle")?.text()?.trim()
                ?: doc.selectFirst("#header h1")?.text()?.trim()
                ?: return@withContext null
            if (title.isEmpty()) return@withContext null
            TargetOption(TYPE_GROUP, clean, title, "小组标识: $clean")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 条目远程自动补全搜索（优先官方 JSON API，失败时回退站内搜索）
     */
    suspend fun searchSubjectSuggestions(keyword: String): List<TargetOption> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val fromApi = try {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val body = HttpUtil.fetch(
                "https://api.bgm.tv/search/subject/$encoded?responseGroup=small&max_results=12",
                HttpUtil.RequestOption(useCookie = false)
            ).body?.string().orEmpty()
            parseSubjectSearchJson(body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (fromApi.isNotEmpty()) return@withContext fromApi
        try {
            Bangumi.searchSubject(q, Subject.TYPE_ANY, 1).take(12).map { subj ->
                val display = subj.displayName.ifEmpty { subj.name.orEmpty().ifEmpty { "条目 #${subj.id}" } }
                val orig = subj.name.orEmpty().takeIf { it.isNotEmpty() && it != display }.orEmpty()
                TargetOption(TYPE_SUBJECT, subj.id.toString(), display, orig)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseSubjectSearchJson(jsonText: String): List<TargetOption> {
        if (jsonText.isBlank()) return emptyList()
        return try {
            val obj = JsonParser.parseString(jsonText).asJsonObject
            val arr = obj.getAsJsonArray("list") ?: return emptyList()
            val list = ArrayList<TargetOption>(arr.size())
            for (elem in arr) {
                if (!elem.isJsonObject) continue
                val item = elem.asJsonObject
                val id = item.get("id")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                if (id <= 0) continue
                val nameCn = item.get("name_cn")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val name = item.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val display = nameCn.ifEmpty { name }.ifEmpty { "条目 #$id" }
                val sub = if (nameCn.isNotEmpty() && name.isNotEmpty() && name != nameCn) name else ""
                list.add(TargetOption(TYPE_SUBJECT, id.toString(), display, sub))
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseGroupLinksHtml(html: String): List<TargetOption> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html)
        val result = LinkedHashMap<String, TargetOption>()
        doc.select("a[href^='/group/']").forEach { a ->
            val href = a.attr("href")
            val slug = Regex("""^/group/([^/?#]+)$""").matchEntire(href)?.groupValues?.getOrNull(1)
                ?: return@forEach
            if (slug in reservedGroupSlugs) return@forEach
            val label = a.text().trim().ifEmpty { a.attr("title").trim() }
            if (label.isNotEmpty()) {
                result.putIfAbsent(slug, TargetOption(TYPE_GROUP, slug, label))
            }
        }
        return result.values.toList()
    }

    /**
     * 合并本地与远程自动补全候选并去重（按名称和 ID 保留优先级更高的项）
     */
    fun mergeSuggestions(
        query: String,
        primary: List<TargetOption>,
        secondary: List<TargetOption> = emptyList(),
        remote: List<TargetOption> = emptyList()
    ): List<TargetOption> {
        val seenIds = HashSet<String>()
        val seenNames = HashSet<String>()
        val result = ArrayList<TargetOption>()

        fun appendAll(source: List<TargetOption>, filterByQuery: Boolean) {
            for (item in source) {
                if (filterByQuery && !item.matchesQuery(query)) continue
                val normName = item.name.trim().toLowerCase(java.util.Locale.ROOT)
                if (item.id in seenIds || (normName.isNotEmpty() && normName in seenNames)) continue
                seenIds.add(item.id)
                if (normName.isNotEmpty()) seenNames.add(normName)
                result.add(item)
            }
        }

        appendAll(primary, filterByQuery = true)
        appendAll(secondary, filterByQuery = true)
        appendAll(remote, filterByQuery = false)
        return result
    }

    /**
     * 解析最终提交的目标 ID（支持下拉选择项、名称匹配、纯 ID/标识、Bangumi URL）
     */
    fun resolveTargetId(
        rawInput: String,
        type: String,
        selected: TargetOption?,
        candidates: List<TargetOption>
    ): String {
        val text = rawInput.trim()
        if (selected != null && selected.type == type &&
            (text == selected.name || text == selected.id || text.isEmpty())
        ) {
            return selected.id
        }
        if (text.isEmpty()) return ""

        // 兼容直接粘贴小组或条目 URL
        if (type == TYPE_SUBJECT) {
            Regex("""/subject/(\d+)""").find(text)?.groupValues?.getOrNull(1)?.let { return it }
        } else {
            Regex("""/group/([^/?#]+)""").find(text)?.groupValues?.getOrNull(1)?.let { slug ->
                if (slug !in reservedGroupSlugs) return slug
            }
        }

        // 精确匹配名称或 ID
        candidates.firstOrNull {
            it.type == type && (it.name.equals(text, ignoreCase = true) || it.id.equals(text, ignoreCase = true))
        }?.let { return it.id }

        return text
    }

    suspend fun createTopic(
        type: String,
        targetId: String,
        title: String,
        content: String,
        formhash: String,
        submitValue: String = "加上去",
        refererUrl: String
    ): CreateResult = withContext(Dispatchers.IO) {
        val model = if (type == TYPE_SUBJECT) TYPE_SUBJECT else TYPE_GROUP
        val actionUrl = "${Bangumi.SERVER}/$model/$targetId/topic/new"
        val effectiveHash = formhash.ifEmpty { HttpUtil.formhash }
        val body = FormBody.Builder()
            .add("formhash", effectiveHash)
            .add("title", title)
            .add("content", content)
            .add("submit", submitValue.ifEmpty { "加上去" })
            .build()
        val resp = HttpUtil.fetch(
            actionUrl,
            HttpUtil.RequestOption(
                header = mapOf(
                    "Origin" to Bangumi.SERVER,
                    "Referer" to refererUrl
                ),
                body = body,
                useCookie = true,
                followRedirect = false
            )
        )
        val location = resp.header("Location").orEmpty()
        val html = resp.body?.string().orEmpty()
        parseCreateResponse(resp.code, location, html, model)
    }

    fun parseRakuenNewTopicHtml(html: String): FormData {
        if (html.isBlank()) {
            return FormData(errorMessage = "页面内容为空，请重试")
        }
        if (BangumiAuthSession.isCloudflareChallenge(html)) {
            return FormData(errorMessage = "触发了安全验证，请使用右上角「网页版」发布")
        }
        val notice = BangumiAuthSession.parseNotice(html)
        if (notice.message.contains("登录") && notice.isError) {
            return FormData(needLogin = true, errorMessage = notice.message)
        }
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("#loginForm") != null) {
            return FormData(needLogin = true, errorMessage = "请先登录 Bangumi 账号后再发布新讨论")
        }
        val form = doc.selectFirst("form[name=new_comment], #rakuen_new_topic form, form[action*=/topic/new]")
        val formhash = form?.selectFirst("input[name=formhash]")?.attr("value").orEmpty()
            .ifEmpty { doc.selectFirst("input[name=formhash]")?.attr("value").orEmpty() }
            .ifEmpty { HttpUtil.formhash }
        val submitValue = form?.selectFirst("input[name=submit]")?.attr("value").orEmpty().ifEmpty { "加上去" }

        val groups = LinkedHashMap<String, TargetOption>()
        val subjects = LinkedHashMap<String, TargetOption>()

        // 1. 优先从带 onclick="PostTo(...)" 的 <a> 标签解析，同时兼容未加引号数字 ID 及 'grp' 类型
        val postToRegex = Regex(
            """PostTo\(\s*['"]?([^'",\s)]+)['"]?\s*,\s*['"]([^'"]*)['"]\s*,\s*['"](group|grp|subject)['"]\s*\)"""
        )

        fun decodeOptionName(rawName: String, anchorText: String, fallbackId: String): String {
            if (anchorText.isNotEmpty()) return anchorText
            val decoded = try {
                URLDecoder.decode(rawName, "UTF-8")
            } catch (_: Exception) {
                rawName
            }
            return decoded.removeSuffix(" 小组").trim().ifEmpty { fallbackId }
        }

        doc.select("a[onclick*=PostTo]").forEach { a ->
            val onclick = a.attr("onclick")
            val match = postToRegex.find(onclick) ?: return@forEach
            val id = match.groupValues[1].trim()
            val rawName = match.groupValues[2].trim()
            val rawType = match.groupValues[3].trim()
            val name = decodeOptionName(rawName, a.text().trim(), id)
            if (id.isNotEmpty()) {
                if (rawType == TYPE_SUBJECT) {
                    subjects.putIfAbsent(id, TargetOption(TYPE_SUBJECT, id, name))
                } else {
                    groups.putIfAbsent(id, TargetOption(TYPE_GROUP, id, name))
                }
            }
        }

        // 2. 正则全量补充（防止非 <a> 标签的 PostTo 调用漏检）
        for (match in postToRegex.findAll(html)) {
            val id = match.groupValues[1].trim()
            val rawName = match.groupValues[2].trim()
            val rawType = match.groupValues[3].trim()
            val name = decodeOptionName(rawName, "", id)
            if (id.isNotEmpty()) {
                if (rawType == TYPE_SUBJECT) {
                    subjects.putIfAbsent(id, TargetOption(TYPE_SUBJECT, id, name))
                } else {
                    groups.putIfAbsent(id, TargetOption(TYPE_GROUP, id, name))
                }
            }
        }

        // 3. 兜底解析 #topicTabMain 中的小组/条目链接
        if (groups.isEmpty() && subjects.isEmpty()) {
            doc.select("#topicTabMain a[href], .groupsLarge a[href]").forEach { a ->
                val href = a.attr("href")
                val label = a.attr("title").ifEmpty { a.text() }.trim()
                Regex("""/group/([^/?#]+)""").find(href)?.groupValues?.getOrNull(1)?.let { slug ->
                    if (slug !in reservedGroupSlugs) {
                        groups.putIfAbsent(slug, TargetOption(TYPE_GROUP, slug, label.ifEmpty { slug }))
                    }
                }
                Regex("""/subject/(\d+)""").find(href)?.groupValues?.getOrNull(1)?.let { sid ->
                    subjects.putIfAbsent(sid, TargetOption(TYPE_SUBJECT, sid, label.ifEmpty { "条目 #$sid" }))
                }
            }
        }

        return FormData(
            formhash = formhash,
            submitValue = submitValue,
            groups = groups.values.toList(),
            subjects = subjects.values.toList(),
            needLogin = false,
            errorMessage = if (notice.isError) notice.message else ""
        )
    }

    fun parseTargetNewTopicHtml(html: String, type: String, targetId: String): FormData {
        if (BangumiAuthSession.isCloudflareChallenge(html)) {
            return FormData(errorMessage = "触发了安全验证，请使用右上角「网页版」发布")
        }
        val notice = BangumiAuthSession.parseNotice(html)
        if (notice.isError && notice.message.contains("登录")) {
            return FormData(needLogin = true, errorMessage = notice.message)
        }
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("#loginForm") != null) {
            return FormData(needLogin = true, errorMessage = "请先登录 Bangumi 账号后再发布新讨论")
        }
        val form = doc.selectFirst("form[name=new_comment], form[action*=/topic/new], form[method=post]")
        val formhash = form?.selectFirst("input[name=formhash]")?.attr("value").orEmpty()
            .ifEmpty { doc.selectFirst("input[name=formhash]")?.attr("value").orEmpty() }
            .ifEmpty { HttpUtil.formhash }
        val submitValue = form?.selectFirst("input[name=submit]")?.attr("value").orEmpty().ifEmpty { "加上去" }
        val pageTitle = doc.selectFirst("h1.nameSingle a, #header h1 a, #header h1")?.text()?.trim().orEmpty()
            .ifEmpty { targetId }
        val err = if (notice.isError && form == null) notice.message.ifEmpty { notice.title } else ""
        return FormData(
            formhash = formhash,
            submitValue = submitValue,
            pageTitle = pageTitle,
            needLogin = false,
            errorMessage = err
        )
    }

    fun parseCreateResponse(
        statusCode: Int,
        locationHeader: String,
        bodyHtml: String,
        defaultModel: String
    ): CreateResult {
        if (locationHeader.isNotEmpty()) {
            val resolvedPath = try {
                URI.create(Bangumi.SERVER).resolve(locationHeader).rawPath.orEmpty()
            } catch (_: Exception) {
                locationHeader
            }
            if (resolvedPath.startsWith("/login")) {
                return CreateResult(success = false, needLogin = true, message = "登录状态已失效，请重新登录")
            }
            Regex("""^/(group|subject)/topic/(\d+)/?$""").matchEntire(resolvedPath)?.let { m ->
                val model = m.groupValues[1]
                val id = m.groupValues[2].toIntOrNull() ?: 0
                if (id > 0) {
                    return CreateResult(success = true, topicModel = model, topicId = id, message = "发布成功")
                }
            }
        }

        if (BangumiAuthSession.isCloudflareChallenge(bodyHtml)) {
            return CreateResult(
                success = false,
                message = "触发了安全人机验证，请使用右上角「网页版」发布。",
                requiresWebFallback = true
            )
        }

        val notice = BangumiAuthSession.parseNotice(bodyHtml)
        if (notice.isError && notice.message.contains("登录")) {
            return CreateResult(success = false, needLogin = true, message = notice.message)
        }
        if (notice.isError) {
            return CreateResult(
                success = false,
                message = notice.message.ifEmpty { notice.title }.ifEmpty { "发布失败，请检查内容后重试。" }
            )
        }

        Regex("""/(group|subject)/topic/(\d+)""").find(bodyHtml)?.let { m ->
            val model = m.groupValues[1]
            val id = m.groupValues[2].toIntOrNull() ?: 0
            if (id > 0 && statusCode in 200..399) {
                return CreateResult(success = true, topicModel = model, topicId = id, message = "发布成功")
            }
        }

        return CreateResult(
            success = false,
            topicModel = defaultModel,
            message = notice.message.ifEmpty { notice.title }.ifEmpty { "发布失败（HTTP $statusCode），请重试。" }
        )
    }
}
