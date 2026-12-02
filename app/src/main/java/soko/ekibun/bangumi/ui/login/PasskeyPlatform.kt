package soko.ekibun.bangumi.ui.login

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.credentials.CredentialManager
import android.credentials.CredentialOption
import android.credentials.GetCredentialException
import android.credentials.GetCredentialRequest
import android.credentials.GetCredentialResponse
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import java.security.MessageDigest
import java.util.Locale

/**
 * Android 14+ 原生 CredentialManager Passkey 桥接。
 * API 34 类型隔离在独立对象中，避免低版本 Android 类加载时触发 VerifyError。
 */
object PasskeyPlatform {
    private const val PUBLIC_KEY_TYPE = "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL"
    private const val KEY_SUBTYPE = "androidx.credentials.BUNDLE_KEY_SUBTYPE"
    private const val GET_SUBTYPE = "androidx.credentials.BUNDLE_VALUE_SUBTYPE_GET_PUBLIC_KEY_CREDENTIAL_OPTION"
    private const val KEY_REQUEST_JSON = "androidx.credentials.BUNDLE_KEY_REQUEST_JSON"
    private const val KEY_CLIENT_DATA_HASH = "androidx.credentials.BUNDLE_KEY_CLIENT_DATA_HASH"
    private const val KEY_RESPONSE_JSON = "androidx.credentials.BUNDLE_KEY_AUTHENTICATION_RESPONSE_JSON"
    private const val KEY_AUTO_SELECT = "androidx.credentials.BUNDLE_KEY_IS_AUTO_SELECT_ALLOWED"
    private const val KEY_TYPE_PRIORITY = "androidx.credentials.BUNDLE_KEY_TYPE_PRIORITY_VALUE"

    enum class ErrorCode {
        UNSUPPORTED,
        CANCELLED,
        NO_CREDENTIAL,
        PROVIDER_ERROR,
        INVALID_RESPONSE,
        FAILED
    }

    interface Callback {
        fun onSuccess(authenticationResponseJson: String)
        fun onFailure(code: ErrorCode, detail: String = "")
    }

    fun isAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return Api34Helper.isAvailable(context)
    }

    fun getAssertion(
        activity: Activity,
        request: PasskeyProtocol.Request,
        cancellationSignal: CancellationSignal,
        callback: Callback
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            callback.onFailure(ErrorCode.UNSUPPORTED, "Android 14+")
            return
        }
        Api34Helper.getAssertion(activity, request, cancellationSignal, callback)
    }

    /**
     * 获取当前应用签名证书 SHA-256 指纹（冒号分隔大写十六进制），方便在 KeePassDX / Bitwarden 等密码管理器中配置特权应用。
     */
    @Suppress("DEPRECATION")
    fun getSigningCertSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
                } else {
                    emptyArray()
                }
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures ?: emptyArray()
            }
            val first = signatures.firstOrNull() ?: return ""
            val digest = MessageDigest.getInstance("SHA-256").digest(first.toByteArray())
            digest.joinToString(":") { b -> String.format(Locale.US, "%02X", b.toInt() and 0xFF) }
        } catch (_: Exception) {
            ""
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object Api34Helper {
        fun isAvailable(context: Context): Boolean {
            return try {
                context.getSystemService(CredentialManager::class.java) != null
            } catch (_: Throwable) {
                false
            }
        }

        fun getAssertion(
            activity: Activity,
            request: PasskeyProtocol.Request,
            cancellationSignal: CancellationSignal,
            callback: Callback
        ) {
            try {
                val manager = activity.getSystemService(CredentialManager::class.java)
                if (manager == null) {
                    callback.onFailure(ErrorCode.PROVIDER_ERROR, "CredentialManager unavailable")
                    return
                }
                val optionData = Bundle().apply {
                    putString(KEY_SUBTYPE, GET_SUBTYPE)
                    putString(KEY_REQUEST_JSON, request.optionsJson)
                    putByteArray(KEY_CLIENT_DATA_HASH, request.clientDataHash.clone())
                    putBoolean(KEY_AUTO_SELECT, false)
                    putInt(KEY_TYPE_PRIORITY, 100)
                }
                val option = CredentialOption.Builder(
                    PUBLIC_KEY_TYPE,
                    optionData,
                    Bundle(optionData)
                ).build()
                val platformRequest = GetCredentialRequest.Builder(Bundle())
                    .addCredentialOption(option)
                    .setAlwaysSendAppInfoToProvider(true)
                    .setOrigin(PasskeyProtocol.ORIGIN)
                    .build()

                manager.getCredential(
                    activity,
                    platformRequest,
                    cancellationSignal,
                    activity.mainExecutor,
                    object : OutcomeReceiver<GetCredentialResponse, GetCredentialException> {
                        override fun onResult(response: GetCredentialResponse) {
                            try {
                                val credential = response.credential
                                if (credential.type != PUBLIC_KEY_TYPE) {
                                    callback.onFailure(ErrorCode.INVALID_RESPONSE, credential.type)
                                    return
                                }
                                val json = credential.data.getString(KEY_RESPONSE_JSON)
                                if (json.isNullOrEmpty()) {
                                    callback.onFailure(ErrorCode.INVALID_RESPONSE, "empty response json")
                                } else {
                                    callback.onSuccess(json)
                                }
                            } catch (e: RuntimeException) {
                                callback.onFailure(ErrorCode.INVALID_RESPONSE, e.message.orEmpty())
                            }
                        }

                        override fun onError(error: GetCredentialException) {
                            val code = when (error.type) {
                                GetCredentialException.TYPE_USER_CANCELED -> ErrorCode.CANCELLED
                                GetCredentialException.TYPE_NO_CREDENTIAL -> ErrorCode.NO_CREDENTIAL
                                GetCredentialException.TYPE_INTERRUPTED -> ErrorCode.FAILED
                                else -> ErrorCode.PROVIDER_ERROR
                            }
                            callback.onFailure(code, error.message.orEmpty())
                        }
                    }
                )
            } catch (e: SecurityException) {
                callback.onFailure(ErrorCode.PROVIDER_ERROR, e.message.orEmpty())
            } catch (e: UnsupportedOperationException) {
                callback.onFailure(ErrorCode.UNSUPPORTED, e.message.orEmpty())
            } catch (e: RuntimeException) {
                callback.onFailure(ErrorCode.FAILED, e.message.orEmpty())
            }
        }
    }
}
