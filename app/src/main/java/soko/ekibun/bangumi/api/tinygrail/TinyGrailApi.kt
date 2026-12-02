package soko.ekibun.bangumi.api.tinygrail

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import soko.ekibun.bangumi.model.TinyGrailManager
import soko.ekibun.bangumi.util.HttpUtil
import java.net.URLEncoder

/**
 * 小圣杯 (https://tinygrail.com/api/) 完整原生 API 客户端
 * 同时携带 WebView Cookie（CookieManager）与 x-access-token 访问令牌
 */
object TinyGrailApi {
    const val BASE_URL = "https://tinygrail.com/api/"
    const val OAUTH_URL =
        "https://bgm.tv/oauth/authorize?response_type=code&client_id=bgm2525b0e4c7d93fec&redirect_uri=https%3A%2F%2Ftinygrail.com%2Fapi%2Faccount%2Fcallback"
    const val CALLBACK_PREFIX = "https://tinygrail.com/api/account/callback"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    private fun JsonObject.str(key: String, fallback: String = ""): String {
        val el = get(key) ?: return fallback
        if (el.isJsonNull) return fallback
        return try {
            el.asString
        } catch (_: Exception) {
            fallback
        }
    }

    private fun JsonObject.intVal(key: String, fallback: Int = 0): Int {
        val el = get(key) ?: return fallback
        if (el.isJsonNull) return fallback
        return try {
            el.asInt
        } catch (_: Exception) {
            fallback
        }
    }

    private fun JsonObject.doubleVal(key: String, fallback: Double = 0.0): Double {
        val el = get(key) ?: return fallback
        if (el.isJsonNull) return fallback
        return try {
            el.asDouble
        } catch (_: Exception) {
            fallback
        }
    }

    private fun JsonObject.boolVal(key: String, fallback: Boolean = false): Boolean {
        val el = get(key) ?: return fallback
        if (el.isJsonNull) return fallback
        return try {
            el.asBoolean
        } catch (_: Exception) {
            fallback
        }
    }

    private fun JsonObject.obj(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.arr(key: String): JsonArray? {
        val el = get(key) ?: return null
        return if (el.isJsonArray) el.asJsonArray else null
    }

    private fun buildHeaders(): Map<String, String> {
        val headers = HashMap<String, String>()
        headers["Accept"] = "application/json, text/plain, */*"
        headers["Origin"] = "https://bgm.tv"
        headers["Referer"] = "https://bgm.tv/"
        TinyGrailManager.getAccessToken()?.let { token ->
            headers["x-access-token"] = token
        }
        return headers
    }

    private suspend fun getJson(endpoint: String): Pair<Int, JsonObject?> = withContext(Dispatchers.IO) {
        val url = if (endpoint.startsWith("http")) endpoint else "$BASE_URL$endpoint"
        val resp = HttpUtil.fetch(
            url,
            HttpUtil.RequestOption(
                header = buildHeaders(),
                useCookie = true,
                followRedirect = true
            )
        )
        val text = resp.body?.string().orEmpty()
        val json = try {
            if (text.isBlank()) null else JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        }
        resp.code to json
    }

    private suspend fun postJson(endpoint: String, payload: Any? = null): Pair<Int, JsonObject?> =
        withContext(Dispatchers.IO) {
            val url = if (endpoint.startsWith("http")) endpoint else "$BASE_URL$endpoint"
            val jsonStr = when (payload) {
                null -> "null"
                is JsonObject -> payload.toString()
                is JsonArray -> payload.toString()
                else -> gson.toJson(payload)
            }
            val resp = HttpUtil.fetch(
                url,
                HttpUtil.RequestOption(
                    header = buildHeaders(),
                    body = jsonStr.toRequestBody(JSON_MEDIA),
                    useCookie = true,
                    followRedirect = true
                )
            )
            val text = resp.body?.string().orEmpty()
            val json = try {
                if (text.isBlank()) null else JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
            } catch (_: Exception) {
                null
            }
            resp.code to json
        }

    private fun isUnauthorizedMessage(code: Int, message: String, isSelfAssets: Boolean = false): Boolean {
        if (code == 401) return true
        if (isSelfAssets && message == "此用户暂无资产信息。") return true
        return message.contains("登陆状态") ||
            message.contains("登录状态") ||
            message.contains("未登录") ||
            message.contains("请先登录") ||
            message.contains("授权")
    }

    private fun <T> failure(
        code: Int,
        json: JsonObject?,
        defaultMsg: String,
        isSelfAssets: Boolean = false
    ): TinyGrailResult<T> {
        val msg = json?.str("Message").orEmpty().ifEmpty {
            if (code == 401) "请先授权登录小圣杯" else defaultMsg
        }
        return TinyGrailResult(
            success = false,
            message = msg,
            unauthorized = isUnauthorizedMessage(code, msg, isSelfAssets)
        )
    }

    // ==================== 用户与授权 ====================

    suspend fun getUserAssets(username: String? = null): TinyGrailResult<TinyGrailUserAssets> {
        return try {
            val ep = if (username.isNullOrBlank()) "chara/user/assets" else "chara/user/assets/$username"
            val (code, json) = getJson(ep)
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取用户资产失败", isSelfAssets = username.isNullOrBlank())
            }
            TinyGrailResult(true, parseUserAssets(v))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "网络请求失败")
        }
    }

    suspend fun logout(): TinyGrailResult<Unit> {
        return try {
            val (code, json) = postJson("account/logout")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "退出登录失败")
            }
            TinyGrailManager.clearAccessToken()
            TinyGrailResult(true, Unit, "已退出小圣杯登录")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "退出登录失败")
        }
    }

    suspend fun getBangumiBonus(): TinyGrailResult<String> = getSimpleMessage("event/bangumi/bonus", "获取奖励失败")
    suspend fun claimDailyBonus(): TinyGrailResult<String> = getSimpleMessage("event/bangumi/bonus/daily", "签到失败")
    suspend fun claimWeeklyBonus(): TinyGrailResult<String> = getSimpleMessage("event/share/bonus", "领取分红失败")
    suspend fun checkHolidayBonus(): TinyGrailResult<String> = getSimpleMessage("event/holiday/bonus/check", "")
    suspend fun claimHolidayBonus(): TinyGrailResult<String> = getSimpleMessage("event/holiday/bonus", "领取节日奖励失败")

    suspend fun getDailyEventCount(): TinyGrailResult<Int> {
        return try {
            val (code, json) = getJson("event/daily/count/10")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取次数失败")
            }
            TinyGrailResult(true, json.intVal("Value", 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取次数失败")
        }
    }

    suspend fun getShareBonusTest(): TinyGrailResult<TinyGrailShareBonusTest> {
        return try {
            val (code, json) = getJson("event/share/bonus/test")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取股息预测失败")
            }
            TinyGrailResult(
                true,
                TinyGrailShareBonusTest(
                    total = v.doubleVal("Total", 0.0),
                    temples = v.intVal("Temples", 0),
                    daily = v.doubleVal("Daily", 0.0),
                    share = v.doubleVal("Share", 0.0),
                    tax = v.doubleVal("Tax", 0.0)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取股息预测失败")
        }
    }

    suspend fun scratchBonus(isLotus: Boolean = false): TinyGrailResult<List<TinyGrailCharacter>> {
        return try {
            val ep = if (isLotus) "event/scratch/bonus2/true" else "event/scratch/bonus2"
            val (code, json) = getJson(ep)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "刮刮乐施法失败")
            }
            val arr = json.arr("Value")
            if (arr != null) {
                val list = arr.mapNotNull { el ->
                    if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
                }
                TinyGrailResult(true, list, json.str("Message").ifEmpty { "刮刮乐成功" })
            } else {
                TinyGrailResult(true, emptyList(), json.str("Value").ifEmpty { "刮刮乐成功" })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "刮刮乐施法失败")
        }
    }

    suspend fun sendRedPacket(username: String, amount: Double, message: String): TinyGrailResult<String> {
        return try {
            val encoded = URLEncoder.encode(message.ifEmpty { "送你一个红包" }, "UTF-8")
            val (code, json) = postJson("event/send/$username/$amount/$encoded", null)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "发送红包失败")
            }
            TinyGrailResult(true, json.str("Value").ifEmpty { "红包发送成功" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "发送红包失败")
        }
    }

    suspend fun getUserSendLog(username: String, page: Int = 1, pageSize: Int = 20): TinyGrailResult<TinyGrailPage<TinyGrailRedPacketLog>> {
        return try {
            val (code, json) = getJson("chara/user/send/log/$username/$page/$pageSize")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取红包记录失败")
            }
            val arr = v.arr("Items") ?: JsonArray()
            val items = arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                TinyGrailRedPacketLog(
                    id = o.intVal("Id"),
                    senderName = o.str("SenderName").ifEmpty { o.str("Name") },
                    senderNickname = TinyGrailFormat.unescapeHtml(o.str("SenderNickname").ifEmpty { o.str("Nickname") }),
                    receiverName = o.str("ReceiverName"),
                    receiverNickname = TinyGrailFormat.unescapeHtml(o.str("ReceiverNickname")),
                    amount = o.doubleVal("Amount", o.doubleVal("Change", 0.0)),
                    message = TinyGrailFormat.unescapeHtml(o.str("Message").ifEmpty { o.str("Description") }),
                    sendTime = o.str("SendTime").ifEmpty { o.str("LogTime") }
                )
            }
            TinyGrailResult(
                true,
                TinyGrailPage(
                    items = items,
                    currentPage = v.intVal("CurrentPage", page),
                    totalPages = v.intVal("TotalPages", 1),
                    totalItems = v.intVal("TotalItems", items.size)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取红包记录失败")
        }
    }

    // ==================== 用户小圣杯资产列表 ====================

    suspend fun getUserTemples(username: String, page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> {
        return fetchPagedTemples("chara/user/temple/$username/$page/$pageSize", usePost = false, page = page)
    }

    suspend fun getUserCharas(username: String, page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> {
        return fetchPagedCharacters("chara/user/chara/$username/$page/$pageSize", usePost = true, page = page)
    }

    suspend fun getUserICOs(username: String, page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> {
        return fetchPagedCharacters("chara/user/initial/$username/$page/$pageSize", usePost = false, page = page)
    }

    suspend fun getUserCharaLinks(username: String, page: Int = 1, pageSize: Int = 12): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> {
        return fetchPagedTemples("chara/user/link/$username/$page/$pageSize", usePost = false, page = page)
    }

    suspend fun getUserBalanceLog(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailBalanceLog>> {
        return try {
            val (code, json) = getJson("chara/user/balance/$page/$pageSize")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取资金日志失败")
            }
            val arr = v.arr("Items") ?: JsonArray()
            val items = arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                TinyGrailBalanceLog(
                    id = o.intVal("Id"),
                    change = o.doubleVal("Change", 0.0),
                    balance = o.doubleVal("Balance", 0.0),
                    amount = o.intVal("Amount", 0),
                    logTime = o.str("LogTime"),
                    description = TinyGrailFormat.unescapeHtml(o.str("Description")),
                    type = o.intVal("Type"),
                    relatedId = o.intVal("RelatedId")
                )
            }
            TinyGrailResult(
                true,
                TinyGrailPage(
                    items = items,
                    currentPage = v.intVal("CurrentPage", page),
                    totalPages = v.intVal("TotalPages", 1),
                    totalItems = v.intVal("TotalItems", items.size)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取资金日志失败")
        }
    }

    suspend fun getUserAuctions(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailAuction>> {
        return try {
            val (code, json) = getJson("chara/user/auction/$page/$pageSize")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取拍卖列表失败")
            }
            val arr = v.arr("Items") ?: JsonArray()
            val items = arr.mapNotNull { el ->
                if (el.isJsonObject) parseAuction(el.asJsonObject) else null
            }
            TinyGrailResult(
                true,
                TinyGrailPage(
                    items = items,
                    currentPage = v.intVal("CurrentPage", page),
                    totalPages = v.intVal("TotalPages", 1),
                    totalItems = v.intVal("TotalItems", items.size)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取拍卖列表失败")
        }
    }

    suspend fun getBidsList(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        fetchPagedCharacters("chara/bids/0/$page/$pageSize", usePost = false, page = page)

    suspend fun getAsksList(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        fetchPagedCharacters("chara/asks/0/$page/$pageSize", usePost = false, page = page)

    suspend fun getUserItems(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> =
        fetchPagedTemples("chara/user/item/0/$page/$pageSize", usePost = false, page = page)

    suspend fun getRecentCharacters(page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        fetchPagedCharacters("chara/recent/$page/$pageSize", usePost = false, page = page)

    // ==================== 首页 / 榜单 / 英灵殿 / ICO / ST ====================

    suspend fun getBabelTower(page: Int = 1, pageSize: Int = 24): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/babel/$page/$pageSize", "获取通天塔失败")

    suspend fun getTopWeek(): TinyGrailResult<List<TinyGrailTemple>> =
        fetchTempleArray("chara/topweek", "获取本周萌王失败")

    suspend fun getLatestLinks(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> =
        fetchPagedTemples("chara/link/last/$page/$pageSize", usePost = false, page = page)

    suspend fun getLatestTemples(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> =
        fetchPagedTemples("chara/temple/last/$page/$pageSize", usePost = false, page = page)

    suspend fun getRefineRank(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> =
        fetchPagedTemples("chara/refine/temple/$page/$pageSize", usePost = false, page = page)

    suspend fun getUserRank(page: Int = 1, pageSize: Int = 20): TinyGrailResult<List<TinyGrailUserAssets>> {
        return try {
            val (code, json) = getJson("chara/top/$page/$pageSize")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取番市首富失败")
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseUserAssets(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取番市首富失败")
        }
    }

    suspend fun getRateRank(page: Int = 1, pageSize: Int = 20): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/msrc/$page/$pageSize", "获取最高股息失败")

    suspend fun getMarketValueRank(page: Int = 1, pageSize: Int = 20): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/mvc/$page/$pageSize", "获取最高市值失败")

    suspend fun getMaxRiseRank(page: Int = 1, pageSize: Int = 20): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/mrc/$page/$pageSize", "获取最大涨幅失败")

    suspend fun getMaxFallRank(page: Int = 1, pageSize: Int = 20): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/mfc/$page/$pageSize", "获取最大跌幅失败")

    suspend fun getValhalla(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        getUserCharas("tinygrail", page, pageSize)

    suspend fun getGensokyo(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        getUserCharas("blueleaf", page, pageSize)

    suspend fun getMaxValueICO(page: Int = 1, pageSize: Int = 48): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/mvi/$page/$pageSize", "获取ICO列表失败")

    suspend fun getRecentActiveICO(page: Int = 1, pageSize: Int = 48): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/rai/$page/$pageSize", "获取最近活跃ICO失败")

    suspend fun getMostRecentICO(page: Int = 1, pageSize: Int = 48): TinyGrailResult<List<TinyGrailCharacter>> =
        fetchCharacterArray("chara/mri/$page/$pageSize", "获取即将结束ICO失败")

    suspend fun getDelistCharas(page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> =
        fetchPagedCharacters("chara/delist/chara/$page/$pageSize", usePost = false, page = page)

    suspend fun getCharacterList(characterIds: List<Int>): TinyGrailResult<List<TinyGrailCharacter>> {
        if (characterIds.isEmpty()) return TinyGrailResult(true, emptyList())
        return try {
            val (code, json) = postJson("chara/list", characterIds)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "批量获取角色失败")
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "批量获取角色失败")
        }
    }

    suspend fun getAuctionList(characterIds: List<Int>): TinyGrailResult<List<TinyGrailAuction>> {
        if (characterIds.isEmpty()) return TinyGrailResult(true, emptyList())
        return try {
            val (code, json) = postJson("chara/auction/list", characterIds)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取拍卖信息失败")
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseAuction(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取拍卖信息失败")
        }
    }

    suspend fun searchCharacter(keyword: String): TinyGrailResult<List<TinyGrailCharacter>> {
        val q = keyword.trim()
        if (q.isEmpty()) return TinyGrailResult(true, emptyList())
        return try {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val (code, json) = getJson("chara/search/character?keyword=$encoded")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "搜索角色失败")
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "搜索角色失败")
        }
    }

    // ==================== 角色详情、交易、ICO、圣殿操作 ====================

    suspend fun getCharacter(characterId: Int): TinyGrailResult<TinyGrailCharacter> {
        return try {
            val (code, json) = getJson("chara/$characterId")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "该角色尚未开启小圣杯")
            }
            TinyGrailResult(true, parseCharacter(v))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取角色信息失败")
        }
    }

    suspend fun getCharacterPool(characterId: Int): TinyGrailResult<Int> {
        return try {
            val (code, json) = getJson("chara/pool/$characterId")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取奖池失败")
            }
            TinyGrailResult(true, json.intVal("Value", 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取奖池失败")
        }
    }

    suspend fun getUserCharacter(characterId: Int): TinyGrailResult<TinyGrailUserChara> {
        return try {
            val (code, json) = getJson("chara/user/$characterId")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取持仓信息失败")
            }
            TinyGrailResult(
                true,
                TinyGrailUserChara(
                    amount = v.intVal("Amount", 0),
                    sacrifices = v.intVal("Sacrifices", 0),
                    asks = parseOrderArray(v.arr("Asks")),
                    bids = parseOrderArray(v.arr("Bids")),
                    askHistory = parseTradeRecordArray(v.arr("AskHistory")),
                    bidHistory = parseTradeRecordArray(v.arr("BidHistory"))
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取持仓信息失败")
        }
    }

    suspend fun getCharacterDepth(characterId: Int): TinyGrailResult<TinyGrailDepth> {
        return try {
            val (code, json) = getJson("chara/depth/$characterId")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取深度信息失败")
            }
            val asks = parseDepthOrderArray(v.arr("Asks")).filter { it.amount > 0 }
            val bids = parseDepthOrderArray(v.arr("Bids")).filter { it.amount > 0 }
            TinyGrailResult(true, TinyGrailDepth(asks = asks, bids = bids))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取深度信息失败")
        }
    }

    suspend fun getCharacterTemples(characterId: Int): TinyGrailResult<List<TinyGrailTemple>> =
        fetchTempleArray("chara/temple/$characterId", "获取圣殿列表失败")

    suspend fun getCharacterLinks(characterId: Int): TinyGrailResult<List<TinyGrailTemple>> =
        fetchTempleArray("chara/links/$characterId", "获取连接列表失败")

    suspend fun getCharacterUsers(characterId: Int, page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailHolder>> {
        return fetchPagedHolders("chara/users/$characterId/$page/$pageSize", page)
    }

    suspend fun getICOUsers(icoId: Int, page: Int = 1, pageSize: Int = 24): TinyGrailResult<TinyGrailPage<TinyGrailHolder>> {
        return fetchPagedHolders("chara/initial/users/$icoId/$page/$pageSize", page)
    }

    suspend fun getUserICOInfo(icoId: Int): TinyGrailResult<Double> {
        return try {
            val (code, json) = getJson("chara/initial/$icoId")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "未参与ICO")
            }
            val v = json.obj("Value")
            val amount = v?.doubleVal("Amount", 0.0) ?: json.doubleVal("Value", 0.0)
            TinyGrailResult(true, amount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取ICO信息失败")
        }
    }

    suspend fun getCharacterTradeHistory(characterId: Int, page: Int = 1, pageSize: Int = 30): TinyGrailResult<TinyGrailPage<TinyGrailTradeRecord>> {
        return try {
            val (code, json) = getJson("chara/history/$characterId/$page/$pageSize")
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取成交记录失败")
            }
            val items = parseTradeRecordArray(v.arr("Items"))
            TinyGrailResult(
                true,
                TinyGrailPage(
                    items = items,
                    currentPage = v.intVal("CurrentPage", page),
                    totalPages = v.intVal("TotalPages", 1),
                    totalItems = v.intVal("TotalItems", items.size)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取成交记录失败")
        }
    }

    suspend fun getAuctionHistory(characterId: Int, page: Int = 1): TinyGrailResult<List<TinyGrailAuction>> {
        return try {
            val (code, json) = getJson("chara/auction/list/$characterId/$page")
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取往期拍卖失败")
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseAuction(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取往期拍卖失败")
        }
    }

    suspend fun bidCharacter(characterId: Int, price: Double, amount: Int, isIceberg: Boolean = false): TinyGrailResult<String> {
        val ep = if (isIceberg) "chara/bid/$characterId/$price/$amount/true" else "chara/bid/$characterId/$price/$amount"
        return postSimpleMessage(ep, "买入委托失败", "买入委托已提交")
    }

    suspend fun askCharacter(characterId: Int, price: Double, amount: Int, isIceberg: Boolean = false): TinyGrailResult<String> {
        val ep = if (isIceberg) "chara/ask/$characterId/$price/$amount/true" else "chara/ask/$characterId/$price/$amount"
        return postSimpleMessage(ep, "卖出委托失败", "卖出委托已提交")
    }

    suspend fun cancelBid(bidId: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/bid/cancel/$bidId", "撤单失败", "买单已取消")

    suspend fun cancelAsk(askId: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/ask/cancel/$askId", "撤单失败", "卖单已取消")

    suspend fun joinICO(icoId: Int, amount: Double): TinyGrailResult<String> =
        postSimpleMessage("chara/join/$icoId/$amount", "注资失败", "注资成功")

    suspend fun initICO(characterId: Int, amount: Double): TinyGrailResult<String> =
        postSimpleMessage("chara/init/$characterId/$amount", "开启ICO失败", "ICO已开启")

    suspend fun sacrificeCharacter(characterId: Int, amount: Int, isEquity: Boolean = false): TinyGrailResult<String> =
        postSimpleMessage("chara/sacrifice/$characterId/$amount/$isEquity", "资产重组失败", "资产重组成功")

    suspend fun auctionCharacter(characterId: Int, price: Double, amount: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/auction/$characterId/$price/$amount", "竞拍失败", "竞拍出价成功")

    suspend fun cancelAuction(auctionId: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/auction/cancel/$auctionId", "取消竞拍失败", "已取消竞拍")

    suspend fun convertStarForces(characterId: Int, count: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/star/$characterId/$count", "转化星之力失败", "星之力转化成功")

    suspend fun refineCharacter(characterId: Int): TinyGrailResult<String> =
        postSimpleMessage("magic/refine/$characterId", "精炼失败", "精炼成功")

    suspend fun changeTempleLine(characterId: Int, line: String): TinyGrailResult<String> {
        return try {
            val (code, json) = postJson("chara/temple/line/$characterId", line)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "修改台词失败")
            }
            TinyGrailResult(true, "台词已更新")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "修改台词失败")
        }
    }

    suspend fun destroyTemple(characterId: Int): TinyGrailResult<String> =
        postSimpleMessage("chara/temple/destroy/$characterId", "拆除圣殿失败", "圣殿已拆除")

    // ==================== 内部通用解析与请求 ====================

    private suspend fun getSimpleMessage(endpoint: String, defaultError: String): TinyGrailResult<String> {
        return try {
            val (code, json) = getJson(endpoint)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, defaultError)
            }
            val value = json.str("Value").ifEmpty { json.str("Message") }
            TinyGrailResult(true, value, value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: defaultError)
        }
    }

    private suspend fun postSimpleMessage(
        endpoint: String,
        defaultError: String,
        defaultOk: String
    ): TinyGrailResult<String> {
        return try {
            val (code, json) = postJson(endpoint, null)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, defaultError)
            }
            val msg = json.str("Value").takeIf { it.isNotBlank() && it != "null" }
                ?: json.str("Message").takeIf { it.isNotBlank() && it != "null" }
                ?: defaultOk
            TinyGrailResult(true, msg, msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: defaultError)
        }
    }

    private suspend fun fetchCharacterArray(endpoint: String, defaultErr: String): TinyGrailResult<List<TinyGrailCharacter>> {
        return try {
            val (code, json) = getJson(endpoint)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, defaultErr)
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: defaultErr)
        }
    }

    private suspend fun fetchTempleArray(endpoint: String, defaultErr: String): TinyGrailResult<List<TinyGrailTemple>> {
        return try {
            val (code, json) = getJson(endpoint)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, defaultErr)
            }
            val arr = json.arr("Value") ?: JsonArray()
            val list = arr.mapNotNull { el ->
                if (el.isJsonObject) parseTemple(el.asJsonObject) else null
            }
            TinyGrailResult(true, list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: defaultErr)
        }
    }

    private suspend fun fetchPagedCharacters(
        endpoint: String,
        usePost: Boolean,
        page: Int
    ): TinyGrailResult<TinyGrailPage<TinyGrailCharacter>> {
        return try {
            val (code, json) = if (usePost) postJson(endpoint, null) else getJson(endpoint)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取角色列表失败")
            }
            val v = json.obj("Value")
            if (v != null) {
                val arr = v.arr("Items") ?: JsonArray()
                val items = arr.mapNotNull { el ->
                    if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
                }
                TinyGrailResult(
                    true,
                    TinyGrailPage(
                        items = items,
                        currentPage = v.intVal("CurrentPage", page),
                        totalPages = v.intVal("TotalPages", 1),
                        totalItems = v.intVal("TotalItems", items.size)
                    )
                )
            } else {
                val arr = json.arr("Value") ?: JsonArray()
                val items = arr.mapNotNull { el ->
                    if (el.isJsonObject) parseCharacter(el.asJsonObject) else null
                }
                TinyGrailResult(true, TinyGrailPage(items, page, 1, items.size))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取角色列表失败")
        }
    }

    private suspend fun fetchPagedTemples(
        endpoint: String,
        usePost: Boolean,
        page: Int
    ): TinyGrailResult<TinyGrailPage<TinyGrailTemple>> {
        return try {
            val (code, json) = if (usePost) postJson(endpoint, null) else getJson(endpoint)
            if (json == null || json.intVal("State", -1) != 0) {
                return failure(code, json, "获取圣殿列表失败")
            }
            val v = json.obj("Value")
            if (v != null) {
                val arr = v.arr("Items") ?: JsonArray()
                val items = arr.mapNotNull { el ->
                    if (el.isJsonObject) parseTemple(el.asJsonObject) else null
                }
                TinyGrailResult(
                    true,
                    TinyGrailPage(
                        items = items,
                        currentPage = v.intVal("CurrentPage", page),
                        totalPages = v.intVal("TotalPages", 1),
                        totalItems = v.intVal("TotalItems", items.size)
                    )
                )
            } else {
                val arr = json.arr("Value") ?: JsonArray()
                val items = arr.mapNotNull { el ->
                    if (el.isJsonObject) parseTemple(el.asJsonObject) else null
                }
                TinyGrailResult(true, TinyGrailPage(items, page, 1, items.size))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取圣殿列表失败")
        }
    }

    private suspend fun fetchPagedHolders(endpoint: String, page: Int): TinyGrailResult<TinyGrailPage<TinyGrailHolder>> {
        return try {
            val (code, json) = getJson(endpoint)
            val v = json?.obj("Value")
            if (json == null || json.intVal("State", -1) != 0 || v == null) {
                return failure(code, json, "获取股东列表失败")
            }
            val arr = v.arr("Items") ?: JsonArray()
            val items = arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                TinyGrailHolder(
                    id = o.intVal("Id"),
                    name = o.str("Name"),
                    nickname = TinyGrailFormat.unescapeHtml(o.str("Nickname")),
                    avatar = TinyGrailFormat.normalizeImageUrl(o.str("Avatar")),
                    balance = o.doubleVal("Balance", o.doubleVal("Amount", 0.0)),
                    state = o.intVal("State", 0),
                    lastIndex = o.intVal("LastIndex", 0),
                    type = o.intVal("Type", 0)
                )
            }
            TinyGrailResult(
                true,
                TinyGrailPage(
                    items = items,
                    currentPage = v.intVal("CurrentPage", page),
                    totalPages = v.intVal("TotalPages", 1),
                    totalItems = v.intVal("TotalItems", items.size)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TinyGrailResult(false, message = e.message ?: "获取股东列表失败")
        }
    }

    internal fun parseUserAssets(v: JsonObject): TinyGrailUserAssets {
        return TinyGrailUserAssets(
            id = v.intVal("Id"),
            name = v.str("Name"),
            nickname = TinyGrailFormat.unescapeHtml(v.str("Nickname")).ifEmpty { v.str("Name") },
            avatar = TinyGrailFormat.normalizeImageUrl(v.str("Avatar")),
            balance = v.doubleVal("Balance", 0.0),
            assets = v.doubleVal("Assets", 0.0),
            type = v.intVal("Type", 0),
            state = v.intVal("State", 0),
            lastIndex = v.intVal("LastIndex", 0),
            showDaily = v.boolVal("ShowDaily", false),
            showWeekly = v.boolVal("ShowWeekly", false)
        )
    }

    internal fun parseCharacter(o: JsonObject): TinyGrailCharacter {
        return TinyGrailCharacter(
            id = o.intVal("Id"),
            characterId = o.intVal("CharacterId"),
            name = TinyGrailFormat.unescapeHtml(o.str("Name").ifEmpty { o.str("CharacterName") }),
            icon = TinyGrailFormat.normalizeImageUrl(o.str("Icon").ifEmpty { o.str("Avatar") }),
            level = o.intVal("Level", o.intVal("CharacterLevel", 0)),
            rank = o.intVal("Rank", 0),
            stars = o.intVal("Stars", 0),
            starForces = o.intVal("StarForces", 0),
            total = o.doubleVal("Total", 0.0),
            current = o.doubleVal("Current", 0.0),
            fluctuation = o.doubleVal("Fluctuation", 0.0),
            change = o.doubleVal("Change", 0.0),
            marketValue = o.doubleVal("MarketValue", 0.0),
            sacrifices = o.intVal("Sacrifices", 0),
            asks = o.intVal("Asks", 0),
            bids = o.intVal("Bids", 0),
            rate = o.doubleVal("Rate", 0.0),
            price = o.doubleVal("Price", 0.0),
            state = o.intVal("State", 0),
            bonus = o.intVal("Bonus", 0),
            type = o.intVal("Type", 0),
            lastOrder = o.str("LastOrder"),
            lastDeal = o.str("LastDeal"),
            listedDate = o.str("ListedDate"),
            subjectId = o.intVal("SubjectId", 0),
            subjectName = TinyGrailFormat.unescapeHtml(o.str("SubjectName")),
            begin = o.str("Begin").takeIf { it != "null" }.orEmpty(),
            end = o.str("End").takeIf { it != "null" }.orEmpty(),
            users = o.intVal("Users", 0),
            userTotal = o.intVal("UserTotal", 0),
            userAmount = o.intVal("UserAmount", 0),
            extra = o.doubleVal("Extra", 0.0)
        )
    }

    internal fun parseTemple(o: JsonObject): TinyGrailTemple {
        val linkObj = o.obj("Link")
        return TinyGrailTemple(
            id = o.intVal("Id"),
            characterId = o.intVal("CharacterId"),
            userId = o.intVal("UserId"),
            name = TinyGrailFormat.unescapeHtml(o.str("Name").takeIf { it != "null" }.orEmpty()),
            characterName = TinyGrailFormat.unescapeHtml(o.str("CharacterName").takeIf { it != "null" }.orEmpty()),
            nickname = TinyGrailFormat.unescapeHtml(o.str("Nickname").takeIf { it != "null" }.orEmpty()),
            userName = o.str("UserName").takeIf { it.isNotEmpty() && it != "null" }
                ?: o.str("Name").takeIf { it != "null" }.orEmpty(),
            avatar = TinyGrailFormat.normalizeImageUrl(o.str("Avatar").takeIf { it != "null" }.orEmpty()),
            cover = o.str("Cover").takeIf { it != "null" }.orEmpty(),
            largeCover = o.str("LargeCover").takeIf { it != "null" }.orEmpty(),
            line = TinyGrailFormat.unescapeHtml(o.str("Line").takeIf { it != "null" }.orEmpty()),
            level = o.intVal("Level", 0),
            refine = o.intVal("Refine", 0),
            assets = o.intVal("Assets", 0),
            sacrifices = o.intVal("Sacrifices", 0),
            starForces = o.intVal("StarForces", o.intVal("CharacterStarForces", 0)),
            rate = o.doubleVal("Rate", 0.0),
            price = o.doubleVal("Price", 0.0),
            extra = o.doubleVal("Extra", 0.0),
            characterLevel = o.intVal("CharacterLevel", 0),
            link = linkObj?.let { parseTemple(it) }
        )
    }

    private fun parseDepthOrderArray(arr: JsonArray?): List<TinyGrailDepthOrder> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            TinyGrailDepthOrder(
                price = o.doubleVal("Price", 0.0),
                amount = o.intVal("Amount", 0),
                type = o.intVal("Type", 0)
            )
        }
    }

    private fun parseOrderArray(arr: JsonArray?): List<TinyGrailOrder> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            TinyGrailOrder(
                id = o.intVal("Id"),
                characterId = o.intVal("CharacterId"),
                price = o.doubleVal("Price", 0.0),
                amount = o.intVal("Amount", 0),
                begin = o.str("Begin"),
                type = o.intVal("Type", 0)
            )
        }
    }

    private fun parseTradeRecordArray(arr: JsonArray?): List<TinyGrailTradeRecord> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            TinyGrailTradeRecord(
                id = o.intVal("Id"),
                price = o.doubleVal("Price", 0.0),
                amount = o.intVal("Amount", 0),
                tradeTime = o.str("TradeTime"),
                characterId = o.intVal("CharacterId"),
                name = TinyGrailFormat.unescapeHtml(o.str("Name")),
                icon = TinyGrailFormat.normalizeImageUrl(o.str("Icon")),
                type = o.intVal("Type", 0)
            )
        }
    }

    private fun parseAuction(o: JsonObject): TinyGrailAuction {
        return TinyGrailAuction(
            id = o.intVal("Id"),
            characterId = o.intVal("CharacterId"),
            name = TinyGrailFormat.unescapeHtml(o.str("Name")),
            icon = TinyGrailFormat.normalizeImageUrl(o.str("Icon")),
            price = o.doubleVal("Price", 0.0),
            amount = o.intVal("Amount", 0),
            state = o.intVal("State", 0),
            type = o.intVal("Type", 0),
            bid = o.str("Bid"),
            totalAmount = o.intVal("TotalAmount", o.intVal("Amount", 0)),
            totalUsers = o.intVal("TotalUsers", o.intVal("State", 0)),
            userPrice = o.doubleVal("UserPrice", o.doubleVal("Price", 0.0)),
            userAmount = o.intVal("UserAmount", o.intVal("Amount", 0)),
            nickname = TinyGrailFormat.unescapeHtml(o.str("Nickname")),
            username = o.str("Username")
        )
    }
}
