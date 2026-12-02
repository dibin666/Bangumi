package soko.ekibun.bangumi.ui.login

import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

/**
 * Bangumi 网页版 WebAuthn / Passkey 协议参数构建与响应校验器（基于 Gson，纯 JVM 可测，不依赖 Android API 34 类）。
 */
object PasskeyProtocol {
    const val ORIGIN = "https://bgm.tv"
    const val RP_ID = "bgm.tv"

    private const val MAX_JSON_LENGTH = 131072
    private val ALLOWED_REQUEST_KEYS = setOf(
        "challenge",
        "rpId",
        "timeout",
        "userVerification",
        "allowCredentials",
        "extensions"
    )
    private val ALLOWED_TRANSPORTS = setOf("usb", "nfc", "ble", "internal", "hybrid", "smart-card")
    private val ALLOWED_CLIENT_DATA_KEYS = setOf("type", "challenge", "origin", "crossOrigin", "androidPackageName")
    private val BASE64URL_REGEX = Regex("^[A-Za-z0-9_-]*$")

    data class Request(
        val optionsJson: String,
        val challenge: String,
        val clientDataJson: String,
        val clientDataHash: ByteArray,
        val requireUserVerification: Boolean,
        val allowedIds: Set<String>
    )

    /**
     * 解析并校验 Bangumi /passkey/login/options 返回的 publicKey options JSON，
     * 构造标准未转义的 WebAuthn clientDataJSON 及对应 SHA-256 clientDataHash。
     */
    fun parseRequestOptions(optionsJson: String): Request {
        require(optionsJson.isNotEmpty() && optionsJson.length <= MAX_JSON_LENGTH) {
            "Invalid passkey options size"
        }
        val options = parseObject(optionsJson)
        for (key in options.keySet()) {
            require(key in ALLOWED_REQUEST_KEYS) { "Unexpected passkey option key: $key" }
        }
        val rpId = requireString(options, "rpId")
        require(rpId == RP_ID) { "Unexpected rpId: $rpId" }

        val challenge = canonicalBase64Url(requireString(options, "challenge"))
        decodeBase64Url(challenge, minBytes = 16, maxBytes = 1024)

        val timeoutElem = options.get("timeout")
        if (timeoutElem != null && !timeoutElem.isJsonNull) {
            require(timeoutElem.isJsonPrimitive && timeoutElem.asJsonPrimitive.isNumber) { "Invalid timeout" }
            val timeout = timeoutElem.asInt
            require(timeout in 1..600000) { "Invalid timeout: $timeout" }
        }

        val uvElem = options.get("userVerification")
        val userVerification = if (uvElem != null && !uvElem.isJsonNull) {
            requireString(options, "userVerification").also {
                require(it in setOf("required", "preferred", "discouraged")) { "Invalid userVerification: $it" }
            }
        } else {
            null
        }

        val allowedIds = HashSet<String>()
        val allowElem = options.get("allowCredentials")
        if (allowElem != null && !allowElem.isJsonNull) {
            require(allowElem.isJsonArray) { "allowCredentials must be array" }
            val array = allowElem.asJsonArray
            require(array.size() <= 128) { "Too many allowCredentials" }
            for (elem in array) {
                require(elem.isJsonObject) { "Invalid allowCredentials item" }
                val item = elem.asJsonObject
                require(requireString(item, "type") == "public-key") { "Unsupported credential type" }
                val id = canonicalBase64Url(requireString(item, "id"))
                decodeBase64Url(id, minBytes = 1, maxBytes = 1024)
                allowedIds.add(id)
                val transportsElem = item.get("transports")
                if (transportsElem != null && !transportsElem.isJsonNull) {
                    require(transportsElem.isJsonArray) { "transports must be array" }
                    val transports = transportsElem.asJsonArray
                    require(transports.size() <= 6) { "Too many transports" }
                    for (t in transports) {
                        require(t.isJsonPrimitive && t.asJsonPrimitive.isString) { "Invalid transport" }
                        require(t.asString in ALLOWED_TRANSPORTS) { "Invalid transport: ${t.asString}" }
                    }
                }
            }
        }

        val extElem = options.get("extensions")
        if (extElem != null && !extElem.isJsonNull) {
            require(extElem.isJsonObject && extElem.asJsonObject.size() == 0) {
                "Unsupported non-empty extensions"
            }
        }

        val clientDataJson = """{"type":"webauthn.get","challenge":"$challenge","origin":"$ORIGIN","crossOrigin":false}"""
        val clientDataHash = sha256(clientDataJson.toByteArray(Charsets.UTF_8))

        return Request(
            optionsJson = options.toString(),
            challenge = challenge,
            clientDataJson = clientDataJson,
            clientDataHash = clientDataHash,
            requireUserVerification = userVerification == "required",
            allowedIds = allowedIds
        )
    }

    /**
     * 校验凭据提供方返回的 PublicKeyCredential assertion JSON，并规范化为 Bangumi /passkey/login/verify 所需结构。
     */
    fun validateAssertionResponse(
        assertionJson: String,
        request: Request,
        packageName: String
    ): JsonObject {
        require(assertionJson.isNotEmpty() && assertionJson.length <= MAX_JSON_LENGTH) {
            "Invalid assertion JSON size"
        }
        val credential = parseObject(assertionJson)
        require(requireString(credential, "type") == "public-key") { "Unexpected credential type" }

        val id = canonicalBase64Url(requireString(credential, "id"))
        val rawId = canonicalBase64Url(requireString(credential, "rawId"))
        val idBytes = decodeBase64Url(id, minBytes = 1, maxBytes = 1024)
        val rawIdBytes = decodeBase64Url(rawId, minBytes = 1, maxBytes = 1024)
        require(MessageDigest.isEqual(idBytes, rawIdBytes)) { "Credential id/rawId mismatch" }
        require(request.allowedIds.isEmpty() || id in request.allowedIds) { "Credential id not in allowCredentials" }

        val responseElem = credential.get("response")
        require(responseElem != null && responseElem.isJsonObject) { "Missing response object" }
        val response = responseElem.asJsonObject
        require(!response.has("attestationObject")) { "Unexpected attestationObject in login assertion" }

        val authenticatorData = canonicalBase64Url(requireString(response, "authenticatorData"))
        val authDataBytes = decodeBase64Url(authenticatorData, minBytes = 37, maxBytes = 65536)
        val expectedRpIdHash = sha256(RP_ID.toByteArray(Charsets.UTF_8))
        require(MessageDigest.isEqual(authDataBytes.copyOf(32), expectedRpIdHash)) { "RP ID hash mismatch" }
        require((authDataBytes[32].toInt() and 0x01) != 0) { "User presence flag missing" }
        if (request.requireUserVerification) {
            require((authDataBytes[32].toInt() and 0x04) != 0) { "User verification flag missing" }
        }

        val signature = canonicalBase64Url(requireString(response, "signature"))
        decodeBase64Url(signature, minBytes = 1, maxBytes = 8192)

        val userHandleElem = response.get("userHandle")
        val userHandle = if (userHandleElem != null && !userHandleElem.isJsonNull) {
            require(userHandleElem.isJsonPrimitive && userHandleElem.asJsonPrimitive.isString) { "Invalid userHandle" }
            val rawHandle = userHandleElem.asString
            if (rawHandle.isEmpty()) null else canonicalBase64Url(rawHandle).also {
                decodeBase64Url(it, minBytes = 0, maxBytes = 1024)
            }
        } else {
            null
        }

        var encodedClientData = requireString(response, "clientDataJSON")
        if (encodedClientData == "<placeholder>") {
            encodedClientData = encodeBase64Url(request.clientDataJson.toByteArray(Charsets.UTF_8))
        }
        val clientDataBytes = decodeBase64Url(encodedClientData, minBytes = 1, maxBytes = 16384)
        val clientDataText = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(clientDataBytes))
            .toString()
        val clientData = parseObject(clientDataText)
        require(requireString(clientData, "type") == "webauthn.get") { "Invalid clientData type" }
        val returnedChallenge = canonicalBase64Url(requireString(clientData, "challenge"))
        require(
            MessageDigest.isEqual(
                decodeBase64Url(request.challenge, minBytes = 16, maxBytes = 1024),
                decodeBase64Url(returnedChallenge, minBytes = 16, maxBytes = 1024)
            )
        ) { "Challenge mismatch" }
        require(requireString(clientData, "origin") == ORIGIN) { "Origin mismatch" }

        val crossOriginElem = clientData.get("crossOrigin")
        if (crossOriginElem != null && !crossOriginElem.isJsonNull) {
            require(
                crossOriginElem.isJsonPrimitive &&
                    crossOriginElem.asJsonPrimitive.isBoolean &&
                    !crossOriginElem.asBoolean
            ) { "crossOrigin must be false" }
        }
        require(!clientData.has("topOrigin")) { "Unexpected topOrigin" }

        val androidPkgElem = clientData.get("androidPackageName")
        if (androidPkgElem != null && !androidPkgElem.isJsonNull) {
            require(requireString(clientData, "androidPackageName") == packageName) {
                "androidPackageName mismatch"
            }
        }

        val finalClientDataEncoded = if (!MessageDigest.isEqual(sha256(clientDataBytes), request.clientDataHash)) {
            for (k in clientData.keySet()) {
                require(k in ALLOWED_CLIENT_DATA_KEYS) { "Unexpected clientData key: $k" }
            }
            encodeBase64Url(request.clientDataJson.toByteArray(Charsets.UTF_8))
        } else {
            encodeBase64Url(clientDataBytes)
        }

        val extElem = credential.get("clientExtensionResults")
        val clientExtensions = if (extElem != null && !extElem.isJsonNull) {
            require(extElem.isJsonObject) { "Invalid clientExtensionResults" }
            extElem.asJsonObject
        } else {
            JsonObject()
        }

        val normalizedResponse = JsonObject().apply {
            addProperty("clientDataJSON", finalClientDataEncoded)
            addProperty("authenticatorData", authenticatorData)
            addProperty("signature", signature)
            if (userHandle != null) addProperty("userHandle", userHandle) else add("userHandle", JsonNull.INSTANCE)
        }
        return JsonObject().apply {
            addProperty("id", id)
            addProperty("rawId", rawId)
            addProperty("type", "public-key")
            add("response", normalizedResponse)
            add("clientExtensionResults", clientExtensions)
        }
    }

    private fun parseObject(json: String): JsonObject {
        val elem = JsonParser.parseString(json)
        require(elem != null && elem.isJsonObject) { "Expected JSON object" }
        return elem.asJsonObject
    }

    private fun requireString(obj: JsonObject, key: String): String {
        val elem = obj.get(key)
        require(elem != null && elem.isJsonPrimitive && elem.asJsonPrimitive.isString) {
            "Missing or non-string field: $key"
        }
        return elem.asString
    }

    internal fun canonicalBase64Url(value: String): String {
        var end = value.length
        while (end > 0 && value[end - 1] == '=') end--
        return value.substring(0, end)
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    internal fun encodeBase64Url(input: ByteArray): String {
        val out = StringBuilder((input.size * 4 + 2) / 3)
        var i = 0
        while (i < input.size) {
            val b0 = input[i++].toInt() and 0xFF
            val hasB1 = i < input.size
            val b1 = if (hasB1) input[i++].toInt() and 0xFF else 0
            val hasB2 = i < input.size
            val b2 = if (hasB2) input[i++].toInt() and 0xFF else 0

            out.append(B64_ALPHABET[(b0 ushr 2) and 0x3F])
            out.append(B64_ALPHABET[((b0 and 0x03) shl 4) or ((b1 ushr 4) and 0x0F)])
            if (hasB1) out.append(B64_ALPHABET[((b1 and 0x0F) shl 2) or ((b2 ushr 6) and 0x03)])
            if (hasB2) out.append(B64_ALPHABET[b2 and 0x3F])
        }
        return out.toString()
    }

    internal fun decodeBase64Url(value: String, minBytes: Int = 0, maxBytes: Int = 65536): ByteArray {
        val unpadded = canonicalBase64Url(value)
        require(unpadded.length <= ((maxBytes + 2) / 3) * 4) { "Base64url too long" }
        require(BASE64URL_REGEX.matches(unpadded)) { "Invalid base64url chars" }
        require(unpadded.length % 4 != 1) { "Invalid base64url length" }

        val out = ByteArrayOutputStream((unpadded.length * 3) / 4)
        var i = 0
        while (i < unpadded.length) {
            val c0 = decodeChar(unpadded[i++])
            val c1 = decodeChar(unpadded[i++])
            out.write((c0 shl 2) or (c1 ushr 4))
            if (i < unpadded.length) {
                val c2 = decodeChar(unpadded[i++])
                out.write(((c1 and 0x0F) shl 4) or (c2 ushr 2))
                if (i < unpadded.length) {
                    val c3 = decodeChar(unpadded[i++])
                    out.write(((c2 and 0x03) shl 6) or c3)
                }
            }
        }
        val bytes = out.toByteArray()
        require(bytes.size in minBytes..maxBytes) { "Decoded byte length out of range: ${bytes.size}" }
        require(encodeBase64Url(bytes) == unpadded) { "Non-canonical base64url" }
        return bytes
    }

    private fun decodeChar(c: Char): Int = when (c) {
        in 'A'..'Z' -> c - 'A'
        in 'a'..'z' -> c - 'a' + 26
        in '0'..'9' -> c - '0' + 52
        '-' -> 62
        '_' -> 63
        else -> throw IllegalArgumentException("Invalid base64url char: $c")
    }

    internal fun sha256(bytes: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(bytes)
    }
}
