package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Response
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HttpUtil

/**
 * 短信/收件箱
 */
data class PmItem(
    val id: String,
    val title: String,
    val content: String,
    val user: UserInfo,
    val time: String,
    val isNew: Boolean,
    val url: String
) {
    data class PmMessage(
        val user: UserInfo = UserInfo(),
        val contentHtml: String = "",
        val time: String = "",
        val isSelf: Boolean = false,
        val isLabel: Boolean = false,
        val labelText: String = ""
    )

    data class PmForm(
        val related: String = "",
        val msgReceivers: String = "",
        val currentMsgId: String = "",
        val formhash: String = "",
        val msgTitle: String = "",
        val newTopic: String? = null,
        val peerUser: UserInfo? = null
    )

    data class PmDetail(
        val messages: List<PmMessage> = emptyList(),
        val form: PmForm = PmForm(),
        val title: String = ""
    )

    companion object {
        const val BOX_INBOX = "inbox"
        const val BOX_OUTBOX = "outbox"

        suspend fun getList(box: String = BOX_INBOX, page: Int = 1): List<PmItem> {
            return withContext(Dispatchers.IO) {
                val path = if (box == BOX_OUTBOX) "outbox.chii" else "inbox.chii"
                val html = HttpUtil.fetch("${Bangumi.SERVER}/pm/$path?page=$page").body?.string() ?: ""
                parseListHtml(html)
            }
        }

        suspend fun getDetail(url: String): PmDetail {
            return withContext(Dispatchers.IO) {
                val targetUrl = Bangumi.parseUrl(url)
                val html = HttpUtil.fetch(targetUrl).body?.string() ?: ""
                parseDetailHtml(html)
            }
        }

        suspend fun getComposeForm(uid: String): PmForm {
            return withContext(Dispatchers.IO) {
                val html = HttpUtil.fetch("${Bangumi.SERVER}/pm/compose/$uid.chii").body?.string() ?: ""
                parseComposeParams(html, uid)
            }
        }

        suspend fun sendPm(form: PmForm, title: String, body: String): Response {
            return withContext(Dispatchers.IO) {
                val formhash = form.formhash.ifEmpty { HttpUtil.formhash }
                val effectiveTitle = title.trim().ifEmpty { form.msgTitle.ifEmpty { "Re:" } }
                val builder = FormBody.Builder()
                    .add("formhash", formhash)
                    .add("msg_receivers", form.msgReceivers)
                    .add("msg_title", effectiveTitle)
                    .add("msg_body", body)
                if (form.related.isNotEmpty()) {
                    builder.add("related", form.related)
                    builder.add("chat", "on")
                    builder.add("submit", "回复")
                } else {
                    builder.add("submit", "发送")
                }
                if (form.currentMsgId.isNotEmpty()) {
                    builder.add("current_msg_id", form.currentMsgId)
                }
                HttpUtil.fetch(
                    "${Bangumi.SERVER}/pm/create.chii",
                    HttpUtil.RequestOption(body = builder.build())
                )
            }
        }

        internal fun parseListHtml(html: String): List<PmItem> {
            val doc = Jsoup.parse(html)
            // PM V2 conversation list
            val v2Rows = doc.select("a.pm-conversation-item")
            if (v2Rows.isNotEmpty()) {
                return v2Rows.mapNotNull { row ->
                    val href = row.attr("href").trim()
                    val id = Regex("""/(?:conversation|view)/(\d+)""").find(href)?.groupValues?.get(1)
                        ?: return@mapNotNull null
                    val avatar = Bangumi.parseImageUrl(row.selectFirst(".avatarNeue"))
                    val name = row.selectFirst(".pm-conversation-name")?.text()?.trim().orEmpty()
                    val time = row.selectFirst(".pm-conversation-date")?.text()?.trim().orEmpty()
                    val rawDesc = row.selectFirst(".pm-conversation-desc")?.text()
                        ?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
                    val isNew = row.hasClass("pm_new")
                        || row.selectFirst(".pm_new, .pm-conversation-unread") != null
                    val hasRe = rawDesc.startsWith("Re:")
                    val cleanDesc = if (hasRe) rawDesc.removePrefix("Re:").trim() else rawDesc
                    var title = cleanDesc
                    var content = cleanDesc
                    if (cleanDesc.contains(" / ")) {
                        val idx = cleanDesc.indexOf(" / ")
                        title = cleanDesc.substring(0, idx).trim()
                        content = cleanDesc.substring(idx + 3).trim()
                    }
                    if (hasRe && content.isNotEmpty()) content = "Re: $content"
                    val uid = Regex("""/(\d+)(?:_[^/]*)?\.jpg""").find(avatar)?.groupValues?.get(1) ?: ""
                    PmItem(
                        id = id,
                        title = title,
                        content = content,
                        user = UserInfo(
                            id = uid.toIntOrNull() ?: 0,
                            username = uid.ifEmpty { name },
                            nickname = name,
                            avatar = avatar
                        ),
                        time = time,
                        isNew = isNew,
                        url = Bangumi.parseUrl(href)
                    )
                }
            }

            // Legacy PM V1 table fallback
            return doc.select("table.topic_list tbody tr").mapNotNull { row ->
                val link = row.selectFirst("a.avatar") ?: return@mapNotNull null
                val href = link.attr("href").trim()
                val id = Regex("""/(?:conversation|view)/(\d+)""").find(href)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val userLink = row.selectFirst("small.sub_title a")
                val avatar = Bangumi.parseImageUrl(row.selectFirst("img") ?: row.selectFirst("span.avatarNeue"))
                val user = if (userLink != null) UserInfo.parse(userLink, avatar) else UserInfo(avatar = avatar)
                PmItem(
                    id = id,
                    title = link.text().trim(),
                    content = row.selectFirst("span.tip")?.text()?.trim().orEmpty(),
                    user = user,
                    time = row.selectFirst("small.grey")?.text()?.trim().orEmpty(),
                    isNew = row.selectFirst("td.pm_new") != null,
                    url = Bangumi.parseUrl(href)
                )
            }
        }

        internal fun parseDetailHtml(html: String): PmDetail {
            val doc = Jsoup.parse(html)
            doc.outputSettings().prettyPrint(false)

            val form = PmForm(
                related = doc.selectFirst("input[name=related]")?.attr("value").orEmpty(),
                msgReceivers = doc.selectFirst("input[name=msg_receivers]")?.attr("value").orEmpty(),
                currentMsgId = doc.selectFirst("input[name=current_msg_id]")?.attr("value").orEmpty(),
                formhash = doc.selectFirst("input[name=formhash]")?.attr("value").orEmpty(),
                msgTitle = doc.selectFirst("input[name=msg_title]")?.attr("value").orEmpty(),
                newTopic = doc.selectFirst("input[name=new_topic]")?.attr("value")?.takeIf { it.isNotEmpty() }
            )

            // PM V2 chat panel
            val chatPanel = doc.selectFirst("div.pm-chat-panel")
            if (chatPanel != null) {
                val peerLink = chatPanel.selectFirst(".pm-chat-title strong a.l")
                val peerUser = peerLink?.let { UserInfo.parse(it) }
                val peerName = peerUser?.name.orEmpty()
                val messages = chatPanel.selectFirst("div.pm-message-list")?.children()?.mapNotNull { el ->
                    when {
                        el.hasClass("pm-thread-label") -> PmMessage(
                            isLabel = true,
                            labelText = el.text().trim()
                        )
                        el.hasClass("pm-message") -> {
                            val isSelf = el.hasClass("pm-message-self")
                            val avatar = Bangumi.parseImageUrl(el.selectFirst("span.avatarNeue"))
                            val avatarLink = el.selectFirst("a.avatar")
                            val username = UserInfo.getUserName(avatarLink?.attr("href"))
                            val msgUser = UserInfo(
                                id = username?.toIntOrNull() ?: 0,
                                username = username,
                                nickname = if (isSelf) "我" else peerName.ifEmpty { username },
                                avatar = avatar
                            )
                            PmMessage(
                                user = msgUser,
                                contentHtml = el.selectFirst("div.pm-message-body")?.html()?.trim().orEmpty(),
                                time = el.selectFirst("div.pm-message-info small")?.text()
                                    ?.replace(Regex("""\s*/\s*del\s*$"""), "")?.trim().orEmpty(),
                                isSelf = isSelf
                            )
                        }
                        else -> null
                    }
                }.orEmpty()
                return PmDetail(
                    messages = messages,
                    form = form.copy(peerUser = peerUser),
                    title = peerName.ifEmpty { form.msgTitle }
                )
            }

            // Legacy PM V1 detail fallback
            val messages = doc.select("div#comment_box > div.item").mapNotNull { row ->
                val userLink = row.selectFirst("div.rr + a.l") ?: row.selectFirst("a.l")
                val avatarEl = row.selectFirst("span.avatarNeue") ?: row.selectFirst("span.avatarSize32")
                val avatar = Bangumi.parseImageUrl(avatarEl)
                val user = UserInfo.parse(userLink ?: row.selectFirst("a.avatar"), avatar)
                val rawBody = row.selectFirst("div.text_pm")?.html().orEmpty()
                val cleanBody = if (rawBody.contains("</a>:")) {
                    rawBody.substringAfter("</a>:").trim()
                } else rawBody.trim()
                val time = row.selectFirst("small.grey")?.text()
                    ?.replace(" / del", "")?.trimStart(' ', '-', '@', '·')?.trim().orEmpty()
                PmMessage(
                    user = user,
                    contentHtml = cleanBody,
                    time = time,
                    isSelf = false
                )
            }
            val title = doc.selectFirst("#header h1")?.text()?.trim().orEmpty().ifEmpty { form.msgTitle }
            return PmDetail(
                messages = messages,
                form = form,
                title = title
            )
        }

        internal fun parseComposeParams(html: String, fallbackUid: String = ""): PmForm {
            val doc = Jsoup.parse(html)
            val peerLink = doc.selectFirst("#pm_compose a[href*=/user/], .pm-chat-title a.l, h1 a[href*=/user/]")
            return PmForm(
                msgReceivers = doc.selectFirst("input[name=msg_receivers]")?.attr("value").orEmpty()
                    .ifEmpty { fallbackUid },
                formhash = doc.selectFirst("input[name=formhash]")?.attr("value").orEmpty(),
                msgTitle = doc.selectFirst("input[name=msg_title]")?.attr("value").orEmpty(),
                peerUser = peerLink?.let { UserInfo.parse(it) }
            )
        }
    }
}
