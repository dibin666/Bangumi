package soko.ekibun.bangumi.api.bangumi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import org.jsoup.Jsoup
import soko.ekibun.bangumi.util.HttpUtil
import java.net.URI
import java.net.URLDecoder

/**
 * Bangumi 添加新讨论（超展开 / 小组 / 条目讨论版）网络与表单解析器
 */
object NewTopicApi {
    const val TYPE_GROUP = "group"
    const val TYPE_SUBJECT = "subject"

    data class TargetOption(
        val type: String,
        val id: String,
        val name: String
    ) {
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

        // 1. 解析 Bangumi 标准 PostTo('id', 'name', 'group'|'subject')
        val postToRegex = Regex("""PostTo\(\s*['"]([^'"]+)['"]\s*,\s*['"]([^'"]*)['"]\s*,\s*['"](group|subject)['"]\s*\)""")
        for (match in postToRegex.findAll(html)) {
            val id = match.groupValues[1].trim()
            val rawName = match.groupValues[2].trim()
            val type = match.groupValues[3].trim()
            val name = try {
                URLDecoder.decode(rawName, "UTF-8").ifEmpty { id }
            } catch (_: Exception) {
                rawName.ifEmpty { id }
            }
            if (id.isNotEmpty()) {
                if (type == TYPE_SUBJECT) {
                    subjects.putIfAbsent(id, TargetOption(TYPE_SUBJECT, id, name))
                } else {
                    groups.putIfAbsent(id, TargetOption(TYPE_GROUP, id, name))
                }
            }
        }

        // 2. 兜底解析 #topicTabMain 中的小组/条目链接
        if (groups.isEmpty() && subjects.isEmpty()) {
            doc.select("#topicTabMain a[href], .groupsLarge a[href]").forEach { a ->
                val href = a.attr("href")
                val label = a.attr("title").ifEmpty { a.text() }.trim()
                Regex("""/group/([^/?#]+)""").find(href)?.groupValues?.getOrNull(1)?.let { slug ->
                    if (slug !in setOf("topic", "discover", "all", "mine", "my_topic", "my_reply")) {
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

        // 部分情况下页面返回 200 并包含跳转至新话题的链接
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
