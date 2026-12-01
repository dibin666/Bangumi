package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HttpUtil

/**
 * 电波提醒
 */
data class NotifyItem(
    val id: String,
    val user: UserInfo,
    val title: String,
    val href: String,
    val message: String,
    val message2: String,
    val isUnread: Boolean = false
) {
    val fullText: String
        get() = buildString {
            append(user.name ?: "")
            if (message.isNotEmpty()) append(message)
            if (title.isNotEmpty()) append(title)
            if (message2.isNotEmpty()) append(message2)
        }.trim()

    data class NotifyResult(
        val items: List<NotifyItem>,
        val clearHref: String? = null,
        val unreadCount: Int = 0
    )

    companion object {
        suspend fun getList(unreadOnly: Boolean = false): NotifyResult {
            return withContext(Dispatchers.IO) {
                val url = if (unreadOnly) "${Bangumi.SERVER}/notify" else "${Bangumi.SERVER}/notify/all"
                val html = HttpUtil.fetch(url).body?.string() ?: ""
                val parsed = parseHtml(html, markUnread = unreadOnly)
                var clearHref = parsed.clearHref
                var unreadCount = parsed.unreadCount
                if (clearHref.isNullOrEmpty()) {
                    try {
                        val meta = HttpUtil.fetch("${Bangumi.SERVER}/json/notify").body?.string() ?: ""
                        if (meta.trim().startsWith("{")) {
                            val obj = JSONObject(meta)
                            unreadCount = obj.optInt("notify_count", unreadCount)
                            val ignoreUrl = obj.optString("notify_ignore_url", "")
                            if (ignoreUrl.isNotEmpty()) clearHref = ignoreUrl
                        }
                    } catch (_: Throwable) {
                    }
                }
                parsed.copy(clearHref = clearHref, unreadCount = unreadCount)
            }
        }

        suspend fun clearAll(clearHref: String?) {
            withContext(Dispatchers.IO) {
                val target = when {
                    !clearHref.isNullOrEmpty() -> Bangumi.parseUrl(clearHref)
                    HttpUtil.formhash.isNotEmpty() -> "${Bangumi.SERVER}/erase/notify/all?gh=${HttpUtil.formhash}"
                    else -> return@withContext
                }
                HttpUtil.fetch(target)
            }
        }

        internal fun parseHtml(html: String, markUnread: Boolean = false): NotifyResult {
            val doc = Jsoup.parse(html)
            val clearHref = doc.selectFirst("a[href*=/erase/notify]")?.attr("href")
                ?.takeIf { it.isNotEmpty() }
            val rows = doc.select("#comment_list div.tml_item").ifEmpty {
                doc.select("div.tml_item")
            }
            val items = rows.mapNotNull { row ->
                val userEl = row.selectFirst("a.l")
                val avatar = Bangumi.parseImageUrl(row.selectFirst("span.avatarNeue"))
                val user = UserInfo.parse(userEl, avatar)
                val ntLink = row.selectFirst("a.nt_link")
                val title = ntLink?.text()?.trim().orEmpty()
                val href = ntLink?.attr("href")?.takeIf { it.isNotEmpty() }?.let {
                    Bangumi.parseUrl(it)
                } ?: user.url
                val replyContent = row.selectFirst("div.reply_content")?.text()?.trim().orEmpty()
                val (msg1, msg2) = if (title.isNotEmpty() && replyContent.contains(title)) {
                    val idx = replyContent.indexOf(title)
                    replyContent.substring(0, idx) to replyContent.substring(idx + title.length)
                } else {
                    replyContent to ""
                }
                if (user.name.isNullOrEmpty() && replyContent.isEmpty() && title.isEmpty()) return@mapNotNull null
                NotifyItem(
                    id = row.attr("id").substringAfter("_"),
                    user = user,
                    title = title,
                    href = href,
                    message = msg1,
                    message2 = msg2,
                    isUnread = markUnread || row.hasClass("unread")
                )
            }
            return NotifyResult(
                items = items,
                clearHref = clearHref,
                unreadCount = if (markUnread) items.size else items.count { it.isUnread }
            )
        }
    }
}
