package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HtmlUtil
import soko.ekibun.bangumi.util.HttpUtil
import java.net.URLEncoder

/**
 * 条目子页面、标签列表及目录解析
 */
object SubjectSub {

    data class PageResult<T>(
        val title: String = "",
        val subtitle: String = "",
        val items: List<T> = emptyList()
    )

    suspend fun getBoard(subjectId: Int, page: Int = 1): PageResult<Topic> {
        return withContext(Dispatchers.IO) {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/subject/$subjectId/board?page=$page").body?.string() ?: ""
            parseBoardHtml(html)
        }
    }

    suspend fun getReviews(subjectId: Int, page: Int = 1): PageResult<Topic> {
        return withContext(Dispatchers.IO) {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/subject/$subjectId/reviews?page=$page").body?.string() ?: ""
            parseReviewsHtml(html)
        }
    }

    suspend fun getCharacters(subjectId: Int): PageResult<MonoInfo> {
        return withContext(Dispatchers.IO) {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/subject/$subjectId/characters").body?.string() ?: ""
            parseCharactersHtml(html)
        }
    }

    suspend fun getPersons(subjectId: Int): PageResult<MonoInfo> {
        return withContext(Dispatchers.IO) {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/subject/$subjectId/persons").body?.string() ?: ""
            parsePersonsHtml(html)
        }
    }

    suspend fun getCollections(
        subjectId: Int,
        subPath: String = "collections",
        friendsOnly: Boolean = false,
        page: Int = 1
    ): PageResult<Comment> {
        return withContext(Dispatchers.IO) {
            val query = if (friendsOnly) "?filter=friends&page=$page" else "?page=$page"
            val html = HttpUtil.fetch("${Bangumi.SERVER}/subject/$subjectId/$subPath$query").body?.string() ?: ""
            parseCollectionsHtml(html)
        }
    }

    suspend fun getTagSubjects(
        @Subject.SubjectType subjectType: String,
        tag: String,
        page: Int = 1
    ): PageResult<Subject> {
        return withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
            val html = HttpUtil.fetch("${Bangumi.SERVER}/$subjectType/tag/$encoded?page=$page").body?.string() ?: ""
            parseTagHtml(html, subjectType, tag)
        }
    }

    suspend fun getIndexDetail(indexId: Int): PageResult<Subject> {
        return withContext(Dispatchers.IO) {
            val html = HttpUtil.fetch("${Bangumi.SERVER}/index/$indexId").body?.string() ?: ""
            parseIndexHtml(html)
        }
    }

    internal fun parseBoardHtml(html: String): PageResult<Topic> {
        val doc = Jsoup.parse(html)
        val subjectTitle = doc.selectFirst("h1.nameSingle a")?.text()?.trim().orEmpty()
        val items = doc.select("table.topic_list tbody tr").mapNotNull { row ->
            val link = row.selectFirst("td.subject a") ?: return@mapNotNull null
            val topicId = Regex("""/subject/topic/(\d+)""").find(link.attr("href"))
                ?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val tds = row.select("td")
            val authorLink = tds.getOrNull(1)?.selectFirst("a")
            val replyCount = Regex("""\d+""").find(tds.getOrNull(2)?.text().orEmpty())?.value?.toIntOrNull() ?: 0
            val time = tds.getOrNull(3)?.text()?.trim().orEmpty()
            Topic(
                model = "subject",
                id = topicId,
                title = link.text().trim(),
                user = UserInfo.parse(authorLink),
                time = time,
                replyCount = replyCount
            )
        }
        return PageResult(title = subjectTitle, items = items)
    }

    internal fun parseReviewsHtml(html: String): PageResult<Topic> {
        val doc = Jsoup.parse(html)
        val subjectTitle = doc.selectFirst("h1.nameSingle a")?.text()?.trim().orEmpty()
        val items = doc.select("#entry_list .item").mapNotNull { item ->
            val titleLink = item.selectFirst("h2.title a") ?: return@mapNotNull null
            val blogId = Regex("""/blog/(\d+)""").find(titleLink.attr("href"))
                ?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val userLink = item.selectFirst(".tools a[href*=/user/]")
            val avatar = Bangumi.parseImageUrl(item.selectFirst(".cover img"))
            val timeText = item.selectFirst(".tools .time")?.text().orEmpty()
            val time = Regex("""\d{4}-\d{1,2}-\d{1,2}(?:\s+\d{1,2}:\d{2})?""").find(timeText)?.value.orEmpty()
            val replyLink = item.selectFirst(".tools a[href*=/blog/]")
            val replyCount = Regex("""\d+""").find(replyLink?.text().orEmpty())?.value?.toIntOrNull() ?: 0
            val summary = item.selectFirst(".content")?.text()?.trim().orEmpty()
            Topic(
                model = "blog",
                id = blogId,
                title = titleLink.text().trim(),
                image = avatar,
                user = UserInfo.parse(userLink, avatar),
                time = time,
                replyCount = replyCount,
                blog = TopicPost(pst_content = summary)
            )
        }
        return PageResult(title = subjectTitle, items = items)
    }

    internal fun parseCharactersHtml(html: String): PageResult<MonoInfo> {
        val doc = Jsoup.parse(html)
        val subjectTitle = doc.selectFirst("h1.nameSingle a")?.text()?.trim().orEmpty()
        val items = doc.select("#browserItemList .item, #columnInSubjectA .light_odd").mapNotNull { item ->
            val link = item.selectFirst("h2.subtitle a") ?: return@mapNotNull null
            val href = link.attr("href")
            if (!href.contains("/character/")) return@mapNotNull null
            val name = link.ownText().trim().ifEmpty { link.text().trim() }
            val nameCn = item.selectFirst("h2.subtitle span.tip")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            val crtInfo = item.selectFirst(".crt_info")?.text()?.trim().orEmpty()
            val actors = item.select(".actorBadge").mapNotNull { badge ->
                val cvName = badge.selectFirst("p a.l")?.text()?.trim()
                val role = badge.selectFirst("span.tip_j")?.text()?.trim().orEmpty()
                if (cvName.isNullOrEmpty()) null else if (role.isNotEmpty()) "$role: $cvName" else cvName
            }
            val summary = listOfNotNull(
                actors.takeIf { it.isNotEmpty() }?.joinToString(" / "),
                crtInfo.takeIf { it.isNotEmpty() }
            ).joinToString(" · ")
            MonoInfo(
                name = name,
                name_cn = nameCn ?: name,
                image = Bangumi.parseImageUrl(item.selectFirst("a.avatar img")),
                summary = summary,
                url = Bangumi.parseUrl(href)
            )
        }
        return PageResult(title = subjectTitle, items = items)
    }

    internal fun parsePersonsHtml(html: String): PageResult<MonoInfo> {
        val doc = Jsoup.parse(html)
        val subjectTitle = doc.selectFirst("h1.nameSingle a")?.text()?.trim().orEmpty()
        val items = doc.select("#columnInSubjectA .light_odd").mapNotNull { item ->
            val link = item.selectFirst("h2.subtitle a") ?: return@mapNotNull null
            val href = link.attr("href")
            if (!href.contains("/person/")) return@mapNotNull null
            val nameCn = link.selectFirst("span.tip")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            val name = link.ownText().trim().ifEmpty { link.text().trim() }
            val jobs = item.select(".badge_job").joinToString(" / ") { it.text().trim() }
            val extra = item.select(".prsn_info").lastOrNull()?.selectFirst("span.tip")?.text()?.trim().orEmpty()
            val summary = listOfNotNull(
                jobs.takeIf { it.isNotEmpty() },
                extra.takeIf { it.isNotEmpty() }
            ).joinToString(" · ")
            MonoInfo(
                name = name,
                name_cn = nameCn ?: name,
                image = Bangumi.parseImageUrl(item.selectFirst("a.avatar img")),
                summary = summary,
                url = Bangumi.parseUrl(href)
            )
        }
        return PageResult(title = subjectTitle, items = items)
    }

    internal fun parseCollectionsHtml(html: String): PageResult<Comment> {
        val doc = Jsoup.parse(html)
        val subjectTitle = doc.selectFirst("h1.nameSingle a")?.text()?.trim().orEmpty()
        val items = doc.select("#memberUserList li.user").mapNotNull { item ->
            val userLink = item.selectFirst("a.avatar") ?: return@mapNotNull null
            val avatar = Bangumi.parseImageUrl(item.selectFirst(".avatarNeue"))
            val username = UserInfo.getUserName(userLink.attr("href"))
            val nickname = userLink.text().trim()
            val rate = Regex("""stars(\d+)""").find(
                item.selectFirst(".starlight")?.outerHtml().orEmpty()
            )?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val infoEl = item.selectFirst("p.info")
            val time = infoEl?.ownText()?.trim() ?: infoEl?.text()?.trim().orEmpty()
            val comment = item.selectFirst("p.comment, div.comment")?.text()?.trim()
                ?: item.select("p").getOrNull(1)?.text()?.trim()
            Comment(
                user = UserInfo(
                    id = username?.toIntOrNull() ?: 0,
                    username = username,
                    nickname = nickname.ifEmpty { username },
                    avatar = avatar
                ),
                time = time,
                comment = comment ?: "",
                rate = rate
            )
        }
        return PageResult(title = subjectTitle, items = items)
    }

    internal fun parseTagHtml(
        html: String,
        @Subject.SubjectType subjectType: String,
        tag: String
    ): PageResult<Subject> {
        val doc = Jsoup.parse(html)
        val items = doc.select("#browserItemList li.item").mapNotNull { item ->
            val id = item.attr("id").substringAfter("_").toIntOrNull() ?: return@mapNotNull null
            val nameCn = item.selectFirst("h3 a")?.text()?.trim()
            val name = item.selectFirst("h3 small")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: nameCn
            val detectedType = item.selectFirst(".ico_subject_type")?.classNames()?.mapNotNull {
                it.substringAfter("subject_type_", "").toIntOrNull()
            }?.firstOrNull()?.let { Subject.parseType(it) } ?: subjectType
            Subject(
                id = id,
                type = detectedType,
                name = name,
                name_cn = nameCn,
                summary = item.selectFirst("p.info")?.text()?.trim(),
                image = Bangumi.parseImageUrl(item.selectFirst("img.cover") ?: item.selectFirst("img")),
                collect = if (item.selectFirst(".collectBlock")?.text()?.contains("修改") == true) Collection() else null
            )
        }
        return PageResult(title = tag, items = items)
    }

    internal fun parseIndexHtml(html: String): PageResult<Subject> {
        val doc = Jsoup.parse(html)
        val title = doc.selectFirst("#header h1")?.text()?.trim()
            ?: doc.selectFirst("h1.nameSingle")?.text()?.trim()
            ?: ""
        val desc = Bangumi.htmlToPlainText(doc.selectFirst(".line_detail"))
        val items = doc.select("#browserItemList li.item").mapNotNull { item ->
            val id = item.attr("id").substringAfter("_").toIntOrNull() ?: return@mapNotNull null
            val nameCn = item.selectFirst("h3 a")?.text()?.trim()
            val name = item.selectFirst("h3 small")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: nameCn
            val type = item.selectFirst(".ico_subject_type")?.classNames()?.mapNotNull {
                it.substringAfter("subject_type_", "").toIntOrNull()
            }?.firstOrNull()?.let { Subject.parseType(it) } ?: Subject.TYPE_ANY
            val note = item.selectFirst(".comment-box .text")?.text()?.trim().orEmpty()
            val info = item.selectFirst("p.info")?.text()?.trim().orEmpty()
            Subject(
                id = id,
                type = type,
                name = name,
                name_cn = nameCn,
                summary = if (note.isNotEmpty()) "$note\n$info".trim() else info,
                image = Bangumi.parseImageUrl(item.selectFirst("img.cover") ?: item.selectFirst("img"))
            )
        }
        return PageResult(title = title, subtitle = desc, items = items)
    }
}
