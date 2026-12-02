package soko.ekibun.bangumi.api.tinygrail

import org.jsoup.parser.Parser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * 小圣杯 (TinyGrail) 数据模型与格式化工具
 */
data class TinyGrailResult<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String = "",
    val unauthorized: Boolean = false
)

data class TinyGrailPage<T>(
    val items: List<T> = emptyList(),
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val totalItems: Int = 0
)

data class TinyGrailUserAssets(
    val id: Int = 0,
    val name: String = "",
    val nickname: String = "",
    val avatar: String = "",
    val balance: Double = 0.0,
    val assets: Double = 0.0,
    val type: Int = 0,
    val state: Int = 0,
    val lastIndex: Int = 0,
    val showDaily: Boolean = false,
    val showWeekly: Boolean = false
)

data class TinyGrailIcoPrediction(
    val level: Int,
    val next: Double,
    val price: Double,
    val amount: Int,
    val usersNeeded: Int
)

data class TinyGrailCharacter(
    val id: Int = 0,
    val characterId: Int = 0,
    val name: String = "",
    val icon: String = "",
    val level: Int = 0,
    val rank: Int = 0,
    val stars: Int = 0,
    val starForces: Int = 0,
    val total: Double = 0.0,
    val current: Double = 0.0,
    val fluctuation: Double = 0.0,
    val change: Double = 0.0,
    val marketValue: Double = 0.0,
    val sacrifices: Int = 0,
    val asks: Int = 0,
    val bids: Int = 0,
    val rate: Double = 0.0,
    val price: Double = 0.0,
    val state: Int = 0,
    val bonus: Int = 0,
    val type: Int = 0,
    val lastOrder: String = "",
    val lastDeal: String = "",
    val listedDate: String = "",
    val subjectId: Int = 0,
    val subjectName: String = "",
    val begin: String = "",
    val end: String = "",
    val users: Int = 0,
    val userTotal: Int = 0,
    val userAmount: Int = 0,
    val extra: Double = 0.0
) {
    val realCharacterId: Int get() = if (characterId > 0) characterId else id
    val isIco: Boolean get() = end.isNotEmpty() && begin.isNotEmpty()
    val icoId: Int get() = if (isIco) id else 0
}

data class TinyGrailDepthOrder(
    val price: Double = 0.0,
    val amount: Int = 0,
    val type: Int = 0
)

data class TinyGrailDepth(
    val asks: List<TinyGrailDepthOrder> = emptyList(),
    val bids: List<TinyGrailDepthOrder> = emptyList()
)

data class TinyGrailOrder(
    val id: Int = 0,
    val characterId: Int = 0,
    val price: Double = 0.0,
    val amount: Int = 0,
    val begin: String = "",
    val type: Int = 0
)

data class TinyGrailTradeRecord(
    val id: Int = 0,
    val price: Double = 0.0,
    val amount: Int = 0,
    val tradeTime: String = "",
    val characterId: Int = 0,
    val name: String = "",
    val icon: String = "",
    val type: Int = 0
)

data class TinyGrailUserChara(
    val amount: Int = 0,
    val sacrifices: Int = 0,
    val asks: List<TinyGrailOrder> = emptyList(),
    val bids: List<TinyGrailOrder> = emptyList(),
    val askHistory: List<TinyGrailTradeRecord> = emptyList(),
    val bidHistory: List<TinyGrailTradeRecord> = emptyList()
)

data class TinyGrailTemple(
    val id: Int = 0,
    val characterId: Int = 0,
    val userId: Int = 0,
    val name: String = "",
    val characterName: String = "",
    val nickname: String = "",
    val userName: String = "",
    val avatar: String = "",
    val cover: String = "",
    val largeCover: String = "",
    val line: String = "",
    val level: Int = 0,
    val refine: Int = 0,
    val assets: Int = 0,
    val sacrifices: Int = 0,
    val starForces: Int = 0,
    val rate: Double = 0.0,
    val price: Double = 0.0,
    val extra: Double = 0.0,
    val characterLevel: Int = 0,
    val link: TinyGrailTemple? = null
) {
    val displayCharacterName: String get() = characterName.ifEmpty { name }.ifEmpty { "#$characterId" }
    val displayCover: String get() = TinyGrailFormat.normalizeCoverUrl(largeCover.ifEmpty { cover }.ifEmpty { avatar }, large = true)
    val thumbCover: String get() = TinyGrailFormat.normalizeCoverUrl(cover.ifEmpty { largeCover }.ifEmpty { avatar }, large = false)
}

data class TinyGrailHolder(
    val id: Int = 0,
    val name: String = "",
    val nickname: String = "",
    val avatar: String = "",
    val balance: Double = 0.0,
    val state: Int = 0,
    val lastIndex: Int = 0,
    val type: Int = 0
)

data class TinyGrailAuction(
    val id: Int = 0,
    val characterId: Int = 0,
    val name: String = "",
    val icon: String = "",
    val price: Double = 0.0,
    val amount: Int = 0,
    val state: Int = 0,
    val type: Int = 0,
    val bid: String = "",
    val totalAmount: Int = 0,
    val totalUsers: Int = 0,
    val userPrice: Double = 0.0,
    val userAmount: Int = 0,
    val nickname: String = "",
    val username: String = ""
)

data class TinyGrailBalanceLog(
    val id: Int = 0,
    val change: Double = 0.0,
    val balance: Double = 0.0,
    val amount: Int = 0,
    val logTime: String = "",
    val description: String = "",
    val type: Int = 0,
    val relatedId: Int = 0
)

data class TinyGrailShareBonusTest(
    val total: Double = 0.0,
    val temples: Int = 0,
    val daily: Double = 0.0,
    val share: Double = 0.0,
    val tax: Double = 0.0
)

data class TinyGrailRedPacketLog(
    val id: Int = 0,
    val senderName: String = "",
    val senderNickname: String = "",
    val receiverName: String = "",
    val receiverNickname: String = "",
    val amount: Double = 0.0,
    val message: String = "",
    val sendTime: String = ""
)

object TinyGrailFormat {
    private const val CDN_HOST = "https://tinygrail.mange.cn/"
    private const val OSS_HOST_HTTPS = "https://tinygrail.oss-cn-hangzhou.aliyuncs.com/"
    private const val OSS_HOST_HTTP = "http://tinygrail.oss-cn-hangzhou.aliyuncs.com/"
    private const val CDN_HOST_HTTP = "http://tinygrail.mange.cn/"
    private const val CDN_HOST_PROTO_REL = "//tinygrail.mange.cn/"
    private val GIF_REGEX = Regex("""\.gif(?:!w\d+)?(?:[?#]|$)""", RegexOption.IGNORE_CASE)
    private val GIF_STRIP_WIDTH_REGEX = Regex("""(\.gif)!w\d+(?=[?#]|$)""", RegexOption.IGNORE_CASE)
    private val WIDTH_SUFFIX_REGEX = Regex("""!w\d+(?=[?#]|$)""", RegexOption.IGNORE_CASE)
    private val CHARA_ID_TAG_REGEX = Regex("""#(\d+)""")

    /**
     * 与官方 BalanceLog `parseDescription` 一致，从日志描述中提取 `#角色ID`（非 RelatedId）。
     */
    fun extractCharacterIds(description: String?): List<Int> {
        if (description.isNullOrEmpty()) return emptyList()
        return CHARA_ID_TAG_REGEX.findAll(description)
            .mapNotNull { it.groupValues[1].toIntOrNull()?.takeIf { id -> id > 0 } }
            .distinct()
            .toList()
    }

    /**
     * 与官方 src/utils/ico.js 完全一致的 ICO 等级/发行价/发行量预测算法
     */
    fun calculateIco(total: Double, users: Int): TinyGrailIcoPrediction {
        var level = 0
        var next = 600000.0
        val headLevel = floor((users - 10).toDouble() / 5.0).toInt().coerceAtLeast(0)
        while (total >= next && level < headLevel) {
            level += 1
            next += (level + 1).toDouble().pow(2.0) * 100000.0
        }
        val amount = 10000 + (level - 1) * 7500
        val price = if (amount > 0) (total - 500000.0) / amount else 10.0
        val nextUser = (level + 1) * 5 + 10
        return TinyGrailIcoPrediction(
            level = level,
            next = next,
            price = price,
            amount = amount,
            usersNeeded = (nextUser - users).coerceAtLeast(0)
        )
    }

    fun unescapeHtml(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        return try {
            Parser.unescapeEntities(raw, false)
        } catch (_: Exception) {
            raw
        }
    }

    private fun appendCdnWidth(url: String, width: Int): String {
        if (GIF_REGEX.containsMatchIn(url)) {
            return GIF_STRIP_WIDTH_REGEX.replace(url, "$1")
        }
        if (WIDTH_SUFFIX_REGEX.containsMatchIn(url) || url.contains('?')) {
            return url
        }
        return "$url!w$width"
    }

    /**
     * 与官方 userscript `getCover` 保持一致的圣殿封面 CDN 地址归一化：
     * Aliyun OSS 直链返回 403，必须改写到 https://tinygrail.mange.cn/ 并附带 !w150 / !w480（GIF 保留原图）。
     */
    fun normalizeCoverUrl(raw: String?, large: Boolean = false): String {
        var url = raw?.trim().orEmpty()
        if (url.isEmpty() || url == "null") return ""
        val isGif = GIF_REGEX.containsMatchIn(url)
        if (isGif) {
            url = GIF_STRIP_WIDTH_REGEX.replace(url, "$1")
        }
        val width = if (large) 480 else 150
        if (url.contains("/crt/")) {
            val normalized = when {
                url.startsWith("//") -> "https:$url"
                url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
                url.startsWith("/") -> "https://lain.bgm.tv$url"
                else -> url
            }
            return when {
                large && normalized.contains("/crt/m/") -> normalized.replace("/crt/m/", "/crt/l/")
                large && normalized.contains("/crt/g/") -> normalized.replace("/crt/g/", "/crt/l/")
                !large && normalized.contains("/crt/g/") -> normalized.replace("/crt/g/", "/crt/m/")
                else -> normalized
            }
        }
        return when {
            url.startsWith(OSS_HOST_HTTPS, ignoreCase = true) -> {
                val path = url.substring(OSS_HOST_HTTPS.length).trimStart('/')
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith(OSS_HOST_HTTP, ignoreCase = true) -> {
                val path = url.substring(OSS_HOST_HTTP.length).trimStart('/')
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith(CDN_HOST, ignoreCase = true) -> appendCdnWidth(url, width)
            url.startsWith(CDN_HOST_HTTP, ignoreCase = true) -> {
                val path = url.substring(CDN_HOST_HTTP.length).trimStart('/')
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith(CDN_HOST_PROTO_REL, ignoreCase = true) -> {
                val path = url.substring(CDN_HOST_PROTO_REL.length).trimStart('/')
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith("/cover/", ignoreCase = true) || url.startsWith("cover/", ignoreCase = true) -> {
                appendCdnWidth("$CDN_HOST${url.trimStart('/')}", width)
            }
            url.startsWith("/avatar/", ignoreCase = true) || url.startsWith("avatar/", ignoreCase = true) -> {
                appendCdnWidth("$CDN_HOST${url.trimStart('/')}", 120)
            }
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
            url.startsWith("https://") -> url
            url.startsWith("/") -> "https://lain.bgm.tv$url"
            else -> appendCdnWidth("$CDN_HOST$url", width)
        }
    }

    /**
     * 归一化头像、角色图与通用小圣杯图片地址（幂等），自动将 Aliyun OSS 及相对 /cover /avatar 路径改写到 CDN。
     */
    fun normalizeImageUrl(raw: String?): String {
        var url = raw?.trim().orEmpty()
        if (url.isEmpty() || url == "null") return ""
        if (GIF_REGEX.containsMatchIn(url)) {
            url = GIF_STRIP_WIDTH_REGEX.replace(url, "$1")
        }
        return when {
            url.startsWith(OSS_HOST_HTTPS, ignoreCase = true) -> {
                val path = url.substring(OSS_HOST_HTTPS.length).trimStart('/')
                val width = if (path.startsWith("cover/", ignoreCase = true)) 150 else 120
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith(OSS_HOST_HTTP, ignoreCase = true) -> {
                val path = url.substring(OSS_HOST_HTTP.length).trimStart('/')
                val width = if (path.startsWith("cover/", ignoreCase = true)) 150 else 120
                appendCdnWidth("$CDN_HOST$path", width)
            }
            url.startsWith(CDN_HOST, ignoreCase = true) -> url
            url.startsWith(CDN_HOST_HTTP, ignoreCase = true) -> {
                val path = url.substring(CDN_HOST_HTTP.length).trimStart('/')
                "$CDN_HOST$path"
            }
            url.startsWith(CDN_HOST_PROTO_REL, ignoreCase = true) -> {
                val path = url.substring(CDN_HOST_PROTO_REL.length).trimStart('/')
                "$CDN_HOST$path"
            }
            url.startsWith("/cover/", ignoreCase = true) || url.startsWith("cover/", ignoreCase = true) -> {
                appendCdnWidth("$CDN_HOST${url.trimStart('/')}", 150)
            }
            url.startsWith("/avatar/", ignoreCase = true) || url.startsWith("avatar/", ignoreCase = true) -> {
                appendCdnWidth("$CDN_HOST${url.trimStart('/')}", 120)
            }
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
            url.startsWith("https://") -> url
            url.startsWith("/") -> "https://lain.bgm.tv$url"
            else -> "$CDN_HOST$url"
        }
    }

    fun formatCurrency(value: Double, abbreviate: Boolean = true, symbol: String = "₵"): String {
        val sign = if (value < 0) "-" else ""
        val absVal = abs(value)
        if (abbreviate) {
            return when {
                absVal >= 1e8 -> String.format(Locale.US, "%s%s%.2f亿", sign, symbol, absVal / 1e8)
                absVal >= 1e4 -> String.format(Locale.US, "%s%s%.2f万", sign, symbol, absVal / 1e4)
                else -> String.format(Locale.US, "%s%s%.2f", sign, symbol, absVal)
            }
        }
        return String.format(Locale.US, "%s%s%,.2f", sign, symbol, absVal)
    }

    fun formatCount(value: Double): String {
        val absVal = abs(value)
        return when {
            absVal >= 1e8 -> String.format(Locale.US, "%.2f亿", value / 1e8)
            absVal >= 1e4 -> String.format(Locale.US, "%.2f万", value / 1e4)
            else -> String.format(Locale.US, "%,.0f", value)
        }
    }

    fun formatFluctuation(fluctuation: Double): String {
        val pct = fluctuation * 100.0
        return when {
            pct > 0.005 -> String.format(Locale.US, "+%.2f%%", pct)
            pct < -0.005 -> String.format(Locale.US, "%.2f%%", pct)
            else -> "0.00%"
        }
    }

    fun formatShortTime(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        val clean = iso.substringBefore('.').replace('T', ' ')
        return if (clean.length >= 16) clean.substring(0, 16) else clean
    }

    fun formatCountdown(endIso: String?, nowMillis: Long = System.currentTimeMillis()): String {
        if (endIso.isNullOrBlank()) return ""
        val endMillis = parseServerTimeMillis(endIso) ?: return ""
        val diff = endMillis - nowMillis
        if (diff <= 0L) return "已结束"
        val totalSec = diff / 1000L
        val days = totalSec / 86400L
        val hours = (totalSec % 86400L) / 3600L
        val mins = (totalSec % 3600L) / 60L
        return when {
            days > 0 -> "${days}天${hours}时${mins}分"
            hours > 0 -> "${hours}时${mins}分"
            else -> "${mins}分${totalSec % 60L}秒"
        }
    }

    fun parseServerTimeMillis(iso: String): Long? {
        val clean = iso.substringBefore('.').substringBefore('+').substringBefore('Z').replace('T', ' ')
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT+8")
            }
            sdf.parse(clean)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun templeLevelLabel(level: Int): String = when (level) {
        1 -> "光辉圣殿"
        2 -> "闪耀圣殿"
        3 -> "奇迹圣殿"
        else -> "圣殿 Lv.$level"
    }

    fun templeLevelColor(level: Int): Int = when (level) {
        1 -> 0xFF00A1D6.toInt()
        2 -> 0xFF9C27B0.toInt()
        3 -> 0xFFFFB300.toInt()
        else -> 0xFF757575.toInt()
    }
}
