package soko.ekibun.bangumi.api.bangumi.bean

import android.util.Log
import com.chad.library.adapter.base.entity.SectionEntity
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HttpUtil
import soko.ekibun.bangumi.util.JsonUtil
import java.util.*

/**
 * 时间线
 */
class TimeLine(override val isHeader: Boolean) : SectionEntity {
    var header = ""
    var t: TimeLineItem? = null

    constructor(header: String) : this(true) {
        this.header = header
    }

    constructor(t: TimeLineItem) : this(false) {
        this.t = t
    }

    /**
     * 时间线条目
     * @property user UserInfo
     * @property action String
     * @property time String
     * @property content String?
     * @property contentUrl String?
     * @property collectStar Int
     * @property thumbs List<ThumbItem>
     * @property delUrl String?
     * @property say Say?
     * @constructor
     */
    data class TimeLineItem(
        val id: String,
        val user: UserInfo,
        val action: String,
        val time: String,
        val content: String?,
        val contentUrl: String?,
        val collectStar: Int,
        val thumbs: List<ThumbItem>,
        val delUrl: String?,
        val say: Say?,
        val isUserRating: Boolean = false,
        val rateScore: Float = 0f,
        val subjectNameCn: String? = null,
        val subjectUrl: String? = null
    ) {
        data class ThumbItem(
            val image: String,
            val title: String,
            val url: String
        )
    }

    companion object {
        /**
         * 时间线列表
         * @param type String
         * @param page Int
         * @param usr UserInfo?
         * @param global Boolean
         * @return Call<List<TimeLine>>
         */
        suspend fun getList(
            type: String,
            page: Int,
            usr: UserInfo?,
            global: Boolean
        ): List<TimeLine> {
            return withContext(Dispatchers.IO) {
                val rsp = HttpUtil.fetch(
                    "${Bangumi.SERVER}${if (usr == null) "" else "/user/${usr.username}"}/timeline?type=$type&page=$page&ajax=1",
                    HttpUtil.RequestOption(
                        useCookie = !global
                    )
                ).body?.string() ?: ""
                parseHtml(rsp, usr)
            }
        }

        internal fun parseHtml(rsp: String, usr: UserInfo? = null): List<TimeLine> {
            val doc = Jsoup.parse(rsp)
            val ret = ArrayList<TimeLine>()
            var user = usr ?: UserInfo()
            val cssInfo = if (usr == null) ".info" else ".info_full"
            doc.selectFirst("#timeline")?.children()?.forEach { timeline ->
                if (timeline.hasClass("Header")) {
                    ret += TimeLine(timeline.text())
                } else timeline.select(".tml_item")?.forEach { item ->
                    item.selectFirst("a.avatar")?.let {
                        user = UserInfo.parse(
                            item.selectFirst("$cssInfo a.l") ?: it,
                            Bangumi.parseImageUrl(it.selectFirst("span.avatarNeue"))
                        )
                    }
                    val delUrl = item.selectFirst(".tml_del")?.attr("href")
                    val infoEl = item.selectFirst(cssInfo)
                    val actionHtml = infoEl?.childNodes()?.map {
                        if (it is TextNode || (it as? Element)?.tagName() == "a" && it.selectFirst("img") == null)
                            it.outerHtml()
                        else if ((it as? Element)?.hasClass("status") == true)
                            (if (usr == null) "<br/>" else "") + it.html()
                        else ""
                    }?.joinToString("") ?: ""

                    val directLinkTexts = infoEl?.children()?.filter {
                        it.tagName() == "a" && it.selectFirst("img") == null
                    }?.map { it.text().trim() }?.toSet().orEmpty()

                    // 用户主动打分（排除 .card 内嵌条目卡片自带的综合评分）
                    val userStarEl = item.select(".starlight").firstOrNull { el ->
                        el.parents().none { it.hasClass("card") }
                    }
                    val userStar = Regex("""stars([0-9]+)""").find(
                        userStarEl?.outerHtml() ?: ""
                    )?.groupValues?.get(1)?.toIntOrNull() ?: 0

                    // 条目卡片自带的番剧评分
                    val cardRateInfo = item.selectFirst(".card .rateInfo")
                    val cardStar = Regex("""stars([0-9]+)""").find(
                        cardRateInfo?.selectFirst(".starlight")?.outerHtml() ?: ""
                    )?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val cardScore = cardRateInfo?.selectFirst(".fade")?.text()?.trim()?.toFloatOrNull() ?: 0f

                    val isUserRating = userStar > 0
                    val collectStar = when {
                        isUserRating -> userStar
                        cardStar > 0 -> cardStar
                        cardScore > 0f -> Math.round(cardScore)
                        else -> 0
                    }
                    val rateScore = when {
                        isUserRating -> userStar.toFloat()
                        cardScore > 0f -> cardScore
                        cardStar > 0 -> cardStar.toFloat()
                        else -> 0f
                    }

                    // 提取番剧中文命名（优先从 .card .title 获取，其次从 data-subject-name-cn 属性获取）
                    val cardTitleLink = item.selectFirst(".card .title a")
                    val cardMainTitle = cardTitleLink?.ownText()?.trim().orEmpty()
                    val cardUrl = cardTitleLink?.attr("href")?.takeIf { it.isNotEmpty() }?.let {
                        Bangumi.parseUrl(it)
                    }
                    val attrNameCn = infoEl?.children()?.filter {
                        it.tagName() == "a" && it.hasAttr("data-subject-name-cn")
                    }?.mapNotNull {
                        val cn = it.attr("data-subject-name-cn").trim()
                        val orig = it.attr("data-subject-name").trim().ifEmpty { it.text().trim() }
                        if (cn.isNotEmpty() && cn != orig) cn else null
                    }?.joinToString("、").orEmpty()
                    val subjectNameCn = when {
                        cardMainTitle.isNotEmpty() && cardMainTitle !in directLinkTexts -> cardMainTitle
                        attrNameCn.isNotEmpty() -> attrNameCn
                        else -> null
                    }

                    ret += TimeLine(TimeLineItem(
                        id = item.attr("id")?.substringAfter("_") ?: "",
                        user = user,
                        action = actionHtml,
                        time = item.selectFirst(".date")?.text()?.trim('·', ' ', '回', '复', '贴') ?: "",
                        content = item.selectFirst(".collectInfo")?.text()
                            ?: item.selectFirst(".info_sub")?.text(),
                        contentUrl = item.selectFirst(".info_sub a")?.attr("href"),
                        collectStar = collectStar,
                        thumbs = item.select("$cssInfo img").map {
                            val url = it.parent().attr("href")
                            TimeLineItem.ThumbItem(
                                image = Bangumi.parseImageUrl(it),
                                title = item.select("a[href=\"$url\"]")?.text() ?: "",
                                url = url
                            )
                        },
                        delUrl = delUrl,
                        say = Say.parse(
                            item.selectFirst("a.tml_comment")?.attr("href") ?: "",
                            user = user,
                            message = item.selectFirst("$cssInfo .status")?.html(),
                            time = item.selectFirst(".date")?.ownText()?.trim('·', ' ')?.replace("·", "via") ?: ""
                        ),
                        isUserRating = isUserRating,
                        rateScore = rateScore,
                        subjectNameCn = subjectNameCn,
                        subjectUrl = cardUrl
                    ))
                }
            }
            try {
                val script = doc.select("script").firstOrNull {
                    it.html().contains("data_likes_list")
                }?.html() ?: ""
                val data_likes_list = Regex("""data_likes_list\s*=\s*(\{[^\n\r]*\})\s*;?""")
                    .find(script)?.groupValues?.getOrNull(1)
                if (!data_likes_list.isNullOrEmpty()) {
                    val entities = JsonUtil.toEntity<Map<String, JsonObject>>(data_likes_list)
                    ret.forEach { r ->
                        val obj = entities?.get(r.t?.id) ?: return@forEach
                        val list = if (obj.isJsonArray) {
                            JsonUtil.toEntity<List<TopicPost.Like>>(obj)
                        } else {
                            JsonUtil.toEntity<Map<String, TopicPost.Like>>(obj)?.values?.toList()
                        }
                        r.t?.say?.likes = list
                    }
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
            return ret
        }

        /**
         * 时间线吐槽
         * @param say_input String
         * @return Call<Boolean>
         */
        suspend fun addComment(
            say_input: String
        ): Response {
            return withContext(Dispatchers.IO) {
                HttpUtil.fetch(
                    "${Bangumi.SERVER}/update/user/say?ajax=1",
                    HttpUtil.RequestOption(
                        body = FormBody.Builder()
                            .add("say_input", say_input)
                            .add("formhash", HttpUtil.formhash)
                            .add("submit", "submit").build()
                    )
                )
            }
        }

        /**
         * 删除时间线
         * @param item TimeLine
         * @return Call<Boolean>
         */
        suspend fun removeTimeLine(
            item: TimeLine
        ): Response {
            return withContext(Dispatchers.IO) {
                HttpUtil.fetch(
                    "${item.t?.delUrl}&ajax=1"
                )
            }
        }
    }
}