package io.github.qi1021.signalmap.network

import android.os.Build
import io.github.qi1021.signalmap.BuildConfig
import io.github.qi1021.signalmap.data.IdentityManager
import io.github.qi1021.signalmap.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val api: Int,
)

class SignalMapApi(
    private val settings: SettingsStore,
    private val identity: IdentityManager,
    private val client: OkHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }
    private val mediaJson = "application/json; charset=utf-8".toMediaType()

    suspend fun ensureRegistered(
        carrierMccMnc: String,
        simSlot: Int,
        device: DeviceInfo = currentDevice(),
    ): String {
        settings.snapshot().contributorId?.let { if (it.isNotBlank()) return it }
        val request = RegisterRequest(
            publicKey = identity.publicKeyBase64Url(),
            carrierMccMnc = carrierMccMnc.ifBlank { "00000" },
            simSlot = simSlot,
            device = DeviceDto(device.manufacturer, device.model, device.api),
            appVersion = BuildConfig.VERSION_NAME,
        )
        val body = json.encodeToString(request).toRequestBody(mediaJson)
        val httpRequest = Request.Builder()
            .url(baseUrl() + "/api/v1/contributors")
            .post(body)
            .build()
        val response = withContext(Dispatchers.IO) { client.newCall(httpRequest).execute() }
        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw apiError("注册失败", it.code, text)
            val parsed = json.decodeFromString<RegisterResponse>(text)
            if (parsed.contributorId.isBlank()) throw IllegalStateException("服务端没有返回 contributor_id")
            settings.setContributorId(parsed.contributorId)
            return parsed.contributorId
        }
    }

    suspend fun upload(observations: List<ObservationDto>) {
        if (observations.isEmpty()) return
        val current = settings.snapshot()
        val contributorId = current.contributorId
            ?: throw IllegalStateException("尚未注册贡献者，请先完成一次测量")
        val path = "/api/v1/observations"
        val payload = json.encodeToString(UploadRequest(observations = observations)).toByteArray()
        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val nonce = randomHex(16)
        val canonical = buildString {
            append("POST\n")
            append(path)
            append('\n')
            append(sha256Hex(payload))
            append('\n')
            append(timestamp)
            append('\n')
            append(nonce)
        }
        val signature = identity.signBase64Url(canonical.toByteArray())
        val request = Request.Builder()
            .url(baseUrl() + path)
            .post(payload.toRequestBody(mediaJson))
            .header("X-SM-Key", contributorId)
            .header("X-SM-Timestamp", timestamp)
            .header("X-SM-Nonce", nonce)
            .header("X-SM-Signature", signature)
            .build()
        val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw apiError("上传失败", it.code, text)
            if (text.isNotBlank()) json.decodeFromString<UploadResponse>(text)
        }
    }

    suspend fun deleteContributor() {
        val current = settings.snapshot()
        val contributorId = current.contributorId ?: return
        val path = "/api/v1/contributor/self"
        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val nonce = randomHex(16)
        val canonical = buildString {
            append("DELETE\n")
            append(path)
            append('\n')
            append(sha256Hex(ByteArray(0)))
            append('\n')
            append(timestamp)
            append('\n')
            append(nonce)
        }
        val request = Request.Builder()
            .url(baseUrl() + path)
            .delete()
            .header("X-SM-Key", contributorId)
            .header("X-SM-Timestamp", timestamp)
            .header("X-SM-Nonce", nonce)
            .header("X-SM-Signature", identity.signBase64Url(canonical.toByteArray()))
            .build()
        val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw apiError("删除失败", it.code, text)
            settings.clearContributorId()
        }
    }

    suspend fun fetchConfig(): ServerConfig {
        val request = Request.Builder().url(baseUrl() + "/api/v1/config").get().build()
        val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw apiError("读取配置失败", it.code, text)
            return json.decodeFromString<ServerConfig>(text)
        }
    }

    suspend fun fetchCells(carrier: String, rat: String, windowDays: Int): String {
        val url = baseUrl().toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("api/v1/map/cells")
            ?.addQueryParameter("carrier", carrier)
            ?.addQueryParameter("rat", rat)
            ?.addQueryParameter("window", windowDays.toString())
            ?.build()
            ?: throw IllegalStateException("服务器地址无效")
        val request = Request.Builder().url(url).get().build()
        val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
        response.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw apiError("读取地图失败", it.code, text)
            return text
        }
    }

    private suspend fun baseUrl(): String = settings.snapshot().serverUrl.trimEnd('/')

    private fun apiError(prefix: String, code: Int, body: String): IllegalStateException {
        val parsed = runCatching { json.decodeFromString<ApiErrorEnvelope>(body) }.getOrNull()
        val message = parsed?.error?.message ?: body.take(240)
        return IllegalStateException("$prefix（HTTP $code）：$message")
    }

    private fun randomHex(bytes: Int): String {
        val data = ByteArray(bytes)
        SecureRandom().nextBytes(data)
        return data.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun currentDevice(): DeviceInfo =
        DeviceInfo(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), Build.VERSION.SDK_INT)

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }
}
