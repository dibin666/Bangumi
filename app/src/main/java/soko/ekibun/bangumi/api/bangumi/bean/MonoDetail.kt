package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HtmlUtil
import soko.ekibun.bangumi.util.HttpUtil

/**
 * 人物/角色详情
 */
data class MonoDetail(
    val type: String, // "character" or "person"
    val id: Int,
    val name: String = "",
    val nameCn: String? = null,
    val image: String? = null,
    val jobs: String? = null,
    val summary: String? = null,
    val infobox: List<Pair<String, String>> = emptyList(),
    val works: List<MonoWork> = emptyList(),
    val commentCount: Int = 0
) {
    val url get() = "${Bangumi.SERVER}/$type/$id"
    val topicModel get() = if (type == TYPE_CHARACTER) "crt" else "prsn"
    val displayName get() = if (nameCn.isNullOrEmpty()) name else nameCn

    data class MonoWork(
        val subject: Subject,
        val role: String = "",
        val actors: List<MonoInfo> = emptyList()
    )

    companion object {
        const val TYPE_CHARACTER = "character"
        const val TYPE_PERSON = "person"

        suspend fun getDetail(type: String, id: Int): MonoDetail {
            return withContext(Dispatchers.IO) {
                val html = HttpUtil.fetch("${Bangumi.SERVER}/$type/$id").body?.string() ?: ""
                parseHtml(html, type, id)
            }
        }

        internal fun parseHtml(html: String, type: String, id: Int): MonoDetail {
            val doc = Jsoup.parse(html)
            doc.outputSettings().prettyPrint(false)

            val titleLink = doc.selectFirst("h1.nameSingle a")
            val name = titleLink?.text()?.trim().orEmpty()
            var nameCn = titleLink?.attr("title")?.trim()?.takeIf { it.isNotEmpty() && it != name }

            val image = doc.selectFirst(".infobox a.thickbox")?.attr("href")?.takeIf { it.isNotEmpty() }
                ?.let { Bangumi.parseUrl(it) }
                ?: Bangumi.parseImageUrl(doc.selectFirst(".infobox img.cover"))

            val infobox = ArrayList<Pair<String, String>>()
            doc.select("#infobox > li").forEach { li ->
                if (li.hasClass("sub_container")) {
                    val section = li.selectFirst("li.sub_section span.tip")?.text()?.trim(':', ' ', '：').orEmpty()
                    li.select("li.sub").forEach { sub ->
                        val subTip = sub.selectFirst("span.tip")?.text()?.trim(':', ' ', '：').orEmpty()
                        var value = ""
                        sub.childNodes().forEach { node ->
                            if (node !is Element || !node.hasClass("tip")) value += node.outerHtml()
                        }
                        val key = if (subTip.isNotEmpty()) subTip else section
                        if (key.isNotEmpty() && value.trim().isNotEmpty()) {
                            infobox.add(key to value.trim())
                        }
                    }
                } else {
                    val tip = li.selectFirst("span.tip")?.text()?.trim(':', ' ', '：').orEmpty()
                    var value = ""
                    li.childNodes().forEach { node ->
                        if (node !is Element || !node.hasClass("tip")) value += node.outerHtml()
                    }
                    if (tip.isNotEmpty() && value.trim().isNotEmpty()) {
                        infobox.add(tip to value.trim())
                        if (nameCn == null && tip == "简体中文名") {
                            nameCn = Jsoup.parse(value).text().trim().takeIf { it.isNotEmpty() && it != name }
                        }
                    }
                }
            }

            val jobs = doc.select("h2.subtitle").firstOrNull {
                it.text().trim().startsWith("职业")
            }?.text()?.trim()

            val summary = Bangumi.htmlToPlainText(doc.selectFirst("div.detail")).takeIf { it.isNotEmpty() }

            val works = doc.select("ul.browserList li.item").mapNotNull { item ->
                val left = item.selectFirst(".innerLeftItem") ?: item
                val subLink = left.selectFirst("h3 a.l") ?: left.selectFirst("a[href*=/subject/]")
                    ?: return@mapNotNull null
                val subId = Regex("""/subject/(\d+)""").find(subLink.attr("href"))?.groupValues?.get(1)?.toIntOrNull()
                    ?: return@mapNotNull null
                val subType = Subject.parseType(
                    left.selectFirst(".ico_subject_type")?.classNames()?.mapNotNull {
                        it.substringAfter("subject_type_", "").toIntOrNull()
                    }?.firstOrNull()
                )
                val origName = subLink.text().trim()
                val cnName = left.selectFirst("small.grey")?.text()?.trim()?.takeIf { it.isNotEmpty() }
                val role = left.select(".badge_job").joinToString(" / ") { it.text().trim() }
                val cover = Bangumi.parseImageUrl(left.selectFirst("img.cover"))
                val actors = item.select(".innerRightList li.badge_actor").mapNotNull { actorEl ->
                    val a = actorEl.selectFirst("a[href*=/person/], a[href*=/character/]") ?: return@mapNotNull null
                    val actorName = a.attr("title").trim().ifEmpty { actorEl.selectFirst("a.l")?.text()?.trim().orEmpty() }
                    MonoInfo(
                        name = actorName,
                        name_cn = actorEl.selectFirst("small.grey")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                        image = Bangumi.parseImageUrl(actorEl.selectFirst("img")),
                        url = Bangumi.parseUrl(a.attr("href"))
                    )
                }
                MonoWork(
                    subject = Subject(
                        id = subId,
                        type = subType,
                        name = origName,
                        name_cn = cnName ?: origName,
                        image = cover
                    ),
                    role = role,
                    actors = actors
                )
            }

            val commentCount = doc.select("#comment_list .row_reply").size

            return MonoDetail(
                type = type,
                id = id,
                name = name,
                nameCn = nameCn,
                image = image,
                jobs = jobs,
                summary = summary,
                infobox = infobox,
                works = works,
                commentCount = commentCount
            )
        }
    }
}
