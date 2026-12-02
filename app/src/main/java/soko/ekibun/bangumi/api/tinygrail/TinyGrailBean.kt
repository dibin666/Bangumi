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
    val displayCover: String get() = TinyGrailFormat.normalizeImageUrl(largeCover.ifEmpty { cover }.ifEmpty { avatar })
    val thumbCover: String get() = TinyGrailFormat.normalizeImageUrl(cover.ifEmpty { largeCover }.ifEmpty { avatar })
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
    private const val OSS_HOST = "https://tinygrail.oss-cn-hangzhou.aliyuncs.com/"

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

    fun normalizeImageUrl(raw: String?): String {
        val url = raw?.trim().orEmpty()
        if (url.isEmpty() || url == "null") return ""
        return when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
            url.startsWith("https://") -> url
            url.startsWith("/") -> "https://lain.bgm.tv$url"
            else -> "$OSS_HOST$url"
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
