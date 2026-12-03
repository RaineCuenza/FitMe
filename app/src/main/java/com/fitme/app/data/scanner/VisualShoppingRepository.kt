package com.fitme.app.data.scanner

import com.fitme.app.BuildConfig
import com.fitme.app.data.firebase.FirebaseServices
import com.fitme.app.data.repository.FitMeException
import com.fitme.app.domain.scanner.*
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class VisualShoppingRepository(private val services: FirebaseServices) {
    val configured get() = ShoppingSearch.safeWebUrl(BuildConfig.SHOPPING_PROXY_URL)
    private val client = OkHttpClient.Builder().callTimeout(55, TimeUnit.SECONDS).connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(50, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    suspend fun search(item: DetectedClothingItem): ProductMatches {
        val body = AnalysisCodec.json.encodeToString(ShoppingRequest(ShoppingSearch.query(item), item.category))
        return request("/v1/shopping/search", body.toRequestBody("application/json".toMediaType()))
    }
    suspend fun search(crop: File): List<SimilarProduct> = request("/v1/visual-search", crop.asRequestBody("image/jpeg".toMediaType()))
        .products.map { it.copy(destinationKind = "VISUAL_MATCH") }

    private suspend fun request(path: String, requestBody: RequestBody): ProductMatches = kotlinx.coroutines.withTimeout(65_000) {
        if (!configured) throw FitMeException("Product listings are not connected yet. Use the marketplace searches below.")
        val app = services.app ?: throw FitMeException("Firebase is not configured.")
        val user = services.auth?.currentUser?.takeIf { it.isEmailVerified } ?: throw FitMeException("Sign in with a verified account.")
        val token = user.getIdToken(false).await().token ?: throw FitMeException("Sign in again.")
        val attestation = FirebaseAppCheck.getInstance(app).getAppCheckToken(false).await().token
        val request = Request.Builder().url(BuildConfig.SHOPPING_PROXY_URL.trimEnd('/') + path)
            .header("Authorization", "Bearer $token").header("X-Firebase-AppCheck", attestation)
            .post(requestBody).build()
        val body = suspendCancellableCoroutine<String> { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            if (!it.isSuccessful) throw FitMeException(when (it.code) {
                                429 -> "Shopping allowance reached. Use marketplace searches or try later."
                                401, 403 -> "Shopping authorization failed. Refresh your account and try again."
                                503 -> "Product listings are not available yet. Use marketplace searches below."
                                504 -> "Shopping search timed out. Retry or use marketplace searches."
                                else -> "Shopping search is unavailable. Retry or use marketplace searches below."
                            })
                            val source = it.body?.source() ?: throw IOException("Empty response")
                            source.request(200_001)
                            require(source.buffer.size <= 200_000) { "Invalid shopping response." }
                            val raw = source.readUtf8()
                            if (continuation.isActive) continuation.resume(raw)
                        } catch (e: Exception) { if (continuation.isActive) continuation.resumeWithException(e) }
                    }
                }
            })
        }
        val response = AnalysisCodec.json.decodeFromString<ProductMatches>(body)
        require(response.provider.length <= 100 && response.fetchedAtMillis >= 0 && response.notice.orEmpty().length <= 300) { "Invalid shopping response." }
        response.copy(products = response.products.filter(ProductValidation::valid).distinctBy { it.url }.take(6))
    }
}
