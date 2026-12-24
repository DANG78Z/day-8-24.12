package com.finpulse.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.finpulse.model.Account
import com.finpulse.model.Transaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

@Serializable data class AuthRequest(val email: String, val password: String)
@Serializable data class AuthResponse(val token: String)
@Serializable data class SyncRequest(val accounts: List<Account>, val transactions: List<Transaction>)
@Serializable data class SyncResponse(val acceptedIds: List<String>, val accounts: List<Account> = emptyList(),
    val transactions: List<Transaction> = emptyList())

interface SyncApiService {
    @POST("auth/login") suspend fun login(@Body credentials: AuthRequest): AuthResponse
    @POST("sync") suspend fun sync(@Body body: SyncRequest): SyncResponse
}
class AuthInterceptor(private val token: String?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain) = chain.proceed(
        chain.request().newBuilder().apply {
            if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        }.build()
    )
}
fun syncApi(baseUrl: String, token: String? = null): SyncApiService {
    require(baseUrl.startsWith("https://")) { "Для сервера нужен HTTPS" }
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    return Retrofit.Builder().baseUrl(baseUrl.trimEnd('/') + "/")
        .client(OkHttpClient.Builder().addInterceptor(AuthInterceptor(token)).build())
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(SyncApiService::class.java)
}
class NetworkMonitor(context: Context) {
    private val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    fun isOnline(): Boolean {
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
