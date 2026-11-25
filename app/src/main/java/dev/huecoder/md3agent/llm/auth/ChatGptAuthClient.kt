package dev.huecoder.md3agent.llm.auth

import dev.huecoder.md3agent.data.settings.ChatGptAuth
import dev.huecoder.md3agent.llm.ProviderException
import dev.huecoder.md3agent.llm.wire.JSON_MEDIA_TYPE
import dev.huecoder.md3agent.llm.wire.int
import dev.huecoder.md3agent.llm.wire.obj
import dev.huecoder.md3agent.llm.wire.text
import dev.huecoder.md3agent.llm.wire.wireJson
import dev.huecoder.md3agent.net.HttpClientProvider
import dev.huecoder.md3agent.net.executeCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64

data class DeviceCode(
    val userCode: String,
    val verificationUrl: String,
    val deviceAuthId: String,
    val intervalSeconds: Long,
)

class ChatGptAuthClient(
    private val httpClients: HttpClientProvider,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun requestDeviceCode(): DeviceCode {
        val reply = post(DEVICE_CODE_URL, jsonBody { put("client_id", CLIENT_ID) })
        if (reply.code == HTTP_NOT_FOUND) throw ProviderException.InvalidConfiguration("Sign in with a code is not available for this account")
        val body = reply.requireSuccess()
        val userCode = body.text("user_code") ?: body.text("usercode") ?: throw malformed()
        return DeviceCode(
            userCode = userCode,
            verificationUrl = VERIFICATION_URL,
            deviceAuthId = body.text("device_auth_id") ?: throw malformed(),
            intervalSeconds = body.interval() ?: DEFAULT_INTERVAL_SECONDS,
        )
    }

    suspend fun awaitSignIn(code: DeviceCode): ChatGptAuth {
        val grant = awaitAuthorization(code)
        val tokens = post(TOKEN_URL, grantForm(grant)).requireSuccess()
        return authFrom(tokens, previous = null)
    }

    suspend fun refresh(auth: ChatGptAuth): ChatGptAuth {
        val body = jsonBody {
            put("client_id", CLIENT_ID)
            put("grant_type", "refresh_token")
            put("refresh_token", auth.refreshToken)
        }
        return authFrom(post(TOKEN_URL, body).requireSuccess(), previous = auth)
    }

    private suspend fun awaitAuthorization(code: DeviceCode): JsonObject {
        val deadline = clock() + SIGN_IN_TIMEOUT_MILLIS
        val request = jsonBody {
            put("device_auth_id", code.deviceAuthId)
            put("user_code", code.userCode)
        }
        while (clock() < deadline) {
            val reply = post(DEVICE_TOKEN_URL, request)
            if (reply.code !in PENDING_CODES) return reply.requireSuccess()
            delay(code.intervalSeconds * MILLIS_PER_SECOND)
        }
        throw ProviderException.InvalidConfiguration("Sign in timed out")
    }

    private fun grantForm(grant: JsonObject): RequestBody = FormBody.Builder()
        .add("grant_type", "authorization_code")
        .add("code", grant.text("authorization_code") ?: throw malformed())
        .add("redirect_uri", DEVICE_REDIRECT_URI)
        .add("client_id", CLIENT_ID)
        .add("code_verifier", grant.text("code_verifier") ?: throw malformed())
        .build()

    private fun authFrom(tokens: JsonObject, previous: ChatGptAuth?): ChatGptAuth {
        val accessToken = tokens.text("access_token") ?: throw malformed()
        val claims = claimsOf(tokens.text("id_token")) ?: claimsOf(accessToken)
        val accountId = claims?.obj(AUTH_CLAIM)?.text("chatgpt_account_id") ?: previous?.accountId ?: throw malformed()
        val expiresAt = claimsOf(accessToken)?.int("exp")?.let { it * MILLIS_PER_SECOND }
            ?: (clock() + (tokens.int("expires_in") ?: DEFAULT_LIFETIME_SECONDS) * MILLIS_PER_SECOND)
        return ChatGptAuth(
            accessToken = accessToken,
            refreshToken = tokens.text("refresh_token") ?: previous?.refreshToken ?: throw malformed(),
            expiresAtMillis = expiresAt,
            accountId = accountId,
        )
    }

    private fun claimsOf(jwt: String?): JsonObject? {
        val payload = jwt?.split('.')?.getOrNull(JWT_PAYLOAD_PART) ?: return null
        return runCatching { wireJson.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload))).jsonObject }.getOrNull()
    }

    private fun JsonObject.interval(): Long? = (this["interval"] as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull()

    private fun jsonBody(build: JsonObjectBuilder.() -> Unit): RequestBody =
        buildJsonObject(build).toString().toRequestBody(JSON_MEDIA_TYPE)

    private suspend fun post(url: String, body: RequestBody): Reply = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).post(body).build()
        try {
            httpClients.current().newCall(request).executeCancellable { Reply(it.code, it.body.string()) }
        } catch (e: IOException) {
            throw ProviderException.Network(e)
        }
    }

    private fun malformed() = ProviderException.MalformedResponse("Unexpected sign in response")

    private class Reply(val code: Int, val text: String) {
        fun requireSuccess(): JsonObject {
            if (code !in HTTP_SUCCESS) throw ProviderException.Http(code, "HTTP $code: ${text.take(ERROR_PREVIEW_CHARS)}")
            return try {
                wireJson.parseToJsonElement(text).jsonObject
            } catch (e: SerializationException) {
                throw ProviderException.MalformedResponse("Unexpected sign in response")
            } catch (e: IllegalArgumentException) {
                throw ProviderException.MalformedResponse("Unexpected sign in response")
            }
        }
    }

    companion object {
        const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
        const val VERIFICATION_URL = "https://auth.openai.com/codex/device"
        private const val ISSUER = "https://auth.openai.com"
        private const val DEVICE_CODE_URL = "$ISSUER/api/accounts/deviceauth/usercode"
        private const val DEVICE_TOKEN_URL = "$ISSUER/api/accounts/deviceauth/token"
        private const val DEVICE_REDIRECT_URI = "$ISSUER/deviceauth/callback"
        private const val TOKEN_URL = "$ISSUER/oauth/token"
        private const val AUTH_CLAIM = "https://api.openai.com/auth"
        private const val JWT_PAYLOAD_PART = 1
        private const val DEFAULT_INTERVAL_SECONDS = 5L
        private const val DEFAULT_LIFETIME_SECONDS = 3600
        private const val SIGN_IN_TIMEOUT_MILLIS = 15 * 60 * 1000L
        private const val MILLIS_PER_SECOND = 1000L
        private const val ERROR_PREVIEW_CHARS = 300
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_FORBIDDEN = 403
        private val PENDING_CODES = setOf(HTTP_FORBIDDEN, HTTP_NOT_FOUND)
        private val HTTP_SUCCESS = 200..299
    }
}
