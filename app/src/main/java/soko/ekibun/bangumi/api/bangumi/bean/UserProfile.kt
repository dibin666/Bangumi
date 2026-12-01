package soko.ekibun.bangumi.api.bangumi.bean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import soko.ekibun.bangumi.api.bangumi.Bangumi
import soko.ekibun.bangumi.util.HtmlUtil
import soko.ekibun.bangumi.util.HttpUtil

/**
 * 用户主页信息
 */
data class UserProfile(
    val user: UserInfo,
    val bio: String = "",
    val joinDate: String = "",
    val pmUid: String? = null
) {
    companion object {
        suspend fun getProfile(username: String): UserProfile {
            return withContext(Dispatchers.IO) {
                val html = HttpUtil.fetch("${Bangumi.SERVER}/user/$username").body?.string() ?: ""
                parseHtml(html, username)
            }
        }

        internal fun parseHtml(html: String, fallbackUsername: String): UserProfile {
            val doc = Jsoup.parse(html)
            val h1 = doc.selectFirst("h1.nameSingle")
            val nameLink = h1?.selectFirst(".name a")
            val handleText = h1?.selectFirst(".name small")?.text()?.trim()?.trimStart('@')
            val username = UserInfo.getUserName(nameLink?.attr("href"))
                ?: handleText?.takeIf { it.isNotEmpty() }
                ?: fallbackUsername
            val nickname = nameLink?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: username
            val avatar = Bangumi.parseImageUrl(
                h1?.selectFirst(".headerAvatar span.avatarNeue")
                    ?: doc.selectFirst(".headerAvatar span.avatarNeue")
            )
            val pmLink = doc.selectFirst("a[href*=/pm/compose/]")?.attr("href")
            val pmUid = Regex("""/pm/compose/(\d+)\.chii""").find(pmLink ?: "")?.groupValues?.get(1)
                ?: Regex("""/pic/user/[^/]+/\d+/\d+/\d+/(\d+)""").find(avatar)?.groupValues?.get(1)
                ?: username.takeIf { it.all { ch -> ch.isDigit() } }
            val bio = Bangumi.htmlToPlainText(doc.selectFirst(".bio"))
            val joinDate = doc.select("ul.network_service li").firstOrNull()?.text()?.trim().orEmpty()
            return UserProfile(
                user = UserInfo(
                    id = pmUid?.toIntOrNull() ?: username.toIntOrNull() ?: 0,
                    username = username,
                    nickname = nickname,
                    avatar = avatar,
                    sign = bio
                ),
                bio = bio,
                joinDate = joinDate,
                pmUid = pmUid
            )
        }
    }
}
