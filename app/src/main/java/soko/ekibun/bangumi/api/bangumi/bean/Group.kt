package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HtmlUtil
import soko.ekibun.bangumi.util.HttpUtil

/**
 * 小组信息与话题列表
 */
data class GroupInfo(
    val id: String,
    val title: String = "",
    val icon: String? = null,
    val description: String? = null,
    val created: String? = null,
    val topics: List<Topic> = emptyList()
) {
    val url get() = "${Bangumi.SERVER}/group/$id"

    companion object {
        suspend fun getGroup(groupId: String, page: Int = 1): GroupInfo {
            return withContext(Dispatchers.IO) {
                val url = if (page <= 1) {
                    "${Bangumi.SERVER}/group/$groupId"
                } else {
                    "${Bangumi.SERVER}/group/$groupId/forum?page=$page"
                }
                val html = HttpUtil.fetch(url).body?.string() ?: ""
                val info = parseHtml(html, groupId)
                // If page == 1 and /group/{id} had topics, return them; if forum has more, page 2+ fetches /forum?page=N
                if (page <= 1 && info.topics.isEmpty()) {
                    val forumHtml = HttpUtil.fetch("${Bangumi.SERVER}/group/$groupId/forum?page=1").body?.string() ?: ""
                    val forumInfo = parseHtml(forumHtml, groupId)
                    info.copy(
                        title = info.title.ifEmpty { forumInfo.title },
                        topics = forumInfo.topics
                    )
                } else info
            }
        }

        internal fun parseHtml(html: String, groupId: String): GroupInfo {
            val doc = Jsoup.parse(html)
            val title = doc.selectFirst("h1.SecondaryNavTitle")?.text()?.trim()
                ?: doc.selectFirst("#header h1")?.text()?.trim()
                ?: groupId
            val icon = Bangumi.parseImageUrl(doc.selectFirst(".grp_box img"))
                .takeIf { it.isNotEmpty() }
            val desc = Bangumi.htmlToPlainText(doc.selectFirst(".grp_box .line_detail"))
                .takeIf { it.isNotEmpty() }
            val created = doc.select(".grp_box > span.tip").lastOrNull()?.text()?.trim()

            val rows = doc.select("table.topic_list tbody tr.topic").ifEmpty {
                doc.select("table.topic_list tbody tr")
            }
            val topics = rows.mapNotNull { row ->
                val subjectLink = row.selectFirst("td.subject a") ?: return@mapNotNull null
                val topicId = Regex("""/group/topic/(\d+)""").find(subjectLink.attr("href"))
                    ?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val authorLink = row.selectFirst("td.author a") ?: row.select("td").getOrNull(1)?.selectFirst("a")
                val repliesText = row.selectFirst("td.posts")?.text()
                    ?: row.select("td").getOrNull(2)?.text().orEmpty()
                val replyCount = Regex("""\d+""").find(repliesText)?.value?.toIntOrNull() ?: 0
                val time = row.selectFirst("td.lastpost")?.text()?.trim()
                    ?: row.select("td").getOrNull(3)?.text()?.trim().orEmpty()
                Topic(
                    model = "group",
                    id = topicId,
                    title = subjectLink.text().trim(),
                    user = UserInfo.parse(authorLink),
                    time = time,
                    replyCount = replyCount
                )
            }

            return GroupInfo(
                id = groupId,
                title = title,
                icon = icon,
                description = desc,
                created = created,
                topics = topics
            )
        }
    }
}
