package com.example

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.model.AppNotification
import com.example.model.Product
import com.example.model.RemoteCategory
import com.example.model.Review
import com.example.model.SpecFieldSchema
import com.example.model.SpecFieldType
import com.example.model.UserProfile
import com.example.model.formatDisplayPrice
import com.example.model.formatRelativeTimeFromMillis
import com.example.model.mapConditionToSupabaseEnum
import com.example.model.mapSupabaseConditionToDisplay
import com.example.model.parseIsoTimestampMillis
import com.example.model.parseNumericPrice
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID
import javax.net.ssl.SSLException

// --- Auth & DTO Models ---

@JsonClass(generateAdapter = true)
data class ImageKitUploadResponse(
    @Json(name = "fileId") val fileId: String?,
    @Json(name = "name") val name: String?,
    @Json(name = "url") val url: String?,
    @Json(name = "thumbnailUrl") val thumbnailUrl: String?
)

@JsonClass(generateAdapter = true)
data class BaseUserMetadata(
    @Json(name = "name") val name: String,
    @Json(name = "city") val city: String
)

@JsonClass(generateAdapter = true)
data class SupabaseSignUpRequest(
    @Json(name = "email") val email: String,
    @Json(name = "password") val password: String,
    @Json(name = "data") val data: BaseUserMetadata? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseSignInRequest(
    @Json(name = "email") val email: String,
    @Json(name = "password") val password: String
)

@JsonClass(generateAdapter = true)
data class SupabaseRefreshTokenRequest(
    @Json(name = "refresh_token") val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthUserMetadata(
    @Json(name = "name") val name: String? = null,
    @Json(name = "city") val city: String? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthUser(
    @Json(name = "id") val id: String,
    @Json(name = "email") val email: String?,
    @Json(name = "user_metadata") val userMetadata: SupabaseAuthUserMetadata? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseAuthResponse(
    @Json(name = "access_token") val accessToken: String?,
    @Json(name = "token_type") val tokenType: String?,
    @Json(name = "expires_in") val expiresIn: Long?,
    @Json(name = "refresh_token") val refreshToken: String?,
    @Json(name = "user") val user: SupabaseAuthUser? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseConversationDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "product_id") val productId: String,
    @Json(name = "buyer_id") val buyerId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "last_message") val lastMessage: String? = null,
    @Json(name = "last_message_at") val lastMessageAt: String? = null
)

@JsonClass(generateAdapter = true)
data class SupabaseMessageDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "sender_id") val senderId: String,
    @Json(name = "recipient_id") val recipientId: String? = null,
    @Json(name = "content") val content: String,
    @Json(name = "is_read") val isRead: Boolean? = false
)

@JsonClass(generateAdapter = true)
data class SupabaseFavoriteInsertDto(
    @Json(name = "user_id") val userId: String,
    @Json(name = "product_id") val productId: String
)

@JsonClass(generateAdapter = true)
data class SupabaseReviewInsertDto(
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "author_id") val authorId: String,
    @Json(name = "rating") val rating: Int,
    @Json(name = "comment") val comment: String
)

@JsonClass(generateAdapter = true)
data class SupabaseBoostRequestInsertDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "user_id") val userId: String,
    @Json(name = "boost_package") val boostPackage: String,
    @Json(name = "price") val price: Double,
    @Json(name = "transaction_id") val transactionId: String,
    @Json(name = "payment_method") val paymentMethod: String = "CBE",
    @Json(name = "duration_days") val durationDays: Int = 7
)

// --- Retrofit API Interfaces ---

interface SupabaseAuthApi {
    @POST("signup")
    suspend fun signUp(@Body request: SupabaseSignUpRequest): Response<SupabaseAuthResponse>

    @POST("token?grant_type=password")
    suspend fun signIn(@Body request: SupabaseSignInRequest): Response<SupabaseAuthResponse>

    @POST("token?grant_type=refresh_token")
    suspend fun refreshToken(@Body request: SupabaseRefreshTokenRequest): Response<SupabaseAuthResponse>

    @GET("user")
    suspend fun getCurrentUser(): Response<SupabaseAuthUser>
}

interface SupabaseApi {
    // --- Products ---
    @GET("products")
    suspend fun getProducts(
        @Query("select") select: String = "*,profiles(id,name,profile_image_url,phone_number,location,is_verified,rating,review_count,store_name),categories(id,parent_id,name)",
        @Query("status") statusFilter: String? = "eq.active",
        @Query("order") order: String = "boost_level.desc,created_at.desc",
        @Query("limit") limit: Int = 60,
        @Query("offset") offset: Int = 0
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @GET("products")
    suspend fun getProductsByUser(
        @Query("select") select: String = "*,profiles(id,name,profile_image_url,phone_number,location,is_verified,rating,review_count,store_name),categories(id,parent_id,name)",
        @Query("user_id") userIdFilter: String,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 60
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @POST("products")
    suspend fun insertProduct(
        @Body product: Map<String, @JvmSuppressWildcards Any>,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @PATCH("products")
    suspend fun updateProduct(
        @Query("id") idQuery: String,
        @Body product: Map<String, @JvmSuppressWildcards Any>,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @DELETE("products")
    suspend fun deleteProduct(
        @Query("id") idQuery: String,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- Categories ---
    @GET("categories")
    suspend fun getCategories(
        @Query("select") select: String = "id,parent_id,name,specifications",
        @Query("order") order: String = "id.asc",
        @Query("limit") limit: Int = 500
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- Profiles ---
    @GET("profiles")
    suspend fun getProfiles(
        @Query("select") select: String = "*",
        @Query("id") idFilter: String? = null,
        @Query("limit") limit: Int = 50
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @PATCH("profiles")
    suspend fun updateProfile(
        @Query("id") idFilter: String,
        @Body updates: Map<String, @JvmSuppressWildcards Any>,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- Conversations & Messages ---
    @GET("conversations")
    suspend fun getConversations(
        @Query("select") select: String = "*",
        @Query("or") participantOr: String? = null,
        @Query("product_id") productIdFilter: String? = null,
        @Query("buyer_id") buyerIdFilter: String? = null,
        @Query("seller_id") sellerIdFilter: String? = null,
        @Query("order") order: String = "last_message_at.desc.nullslast"
    ): List<SupabaseConversationDto>

    @POST("conversations")
    suspend fun insertConversation(
        @Body conversation: SupabaseConversationDto,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<SupabaseConversationDto>

    @PATCH("conversations")
    suspend fun updateConversation(
        @Query("id") idFilter: String,
        @Body updates: Map<String, @JvmSuppressWildcards Any>
    ): Response<Unit>

    @GET("messages")
    suspend fun getMessages(
        @Query("select") select: String = "*",
        @Query("conversation_id") conversationIdFilter: String? = null,
        @Query("or") participantOr: String? = null,
        @Query("order") order: String = "created_at.asc",
        @Query("limit") limit: Int = 250
    ): List<SupabaseMessageDto>

    @POST("messages")
    suspend fun insertMessage(
        @Body message: SupabaseMessageDto,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<SupabaseMessageDto>

    @PATCH("messages")
    suspend fun markMessagesRead(
        @Query("conversation_id") conversationIdFilter: String,
        @Query("recipient_id") recipientIdFilter: String,
        @Query("is_read") isReadFilter: String = "eq.false",
        @Body updates: Map<String, @JvmSuppressWildcards Any> = mapOf("is_read" to true)
    ): Response<Unit>

    // --- Favorites ---
    @GET("user_favorites")
    suspend fun getFavorites(
        @Query("select") select: String = "id,user_id,product_id",
        @Query("user_id") userIdFilter: String
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @POST("user_favorites")
    suspend fun insertFavorite(
        @Body fav: SupabaseFavoriteInsertDto,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @DELETE("user_favorites")
    suspend fun deleteFavorite(
        @Query("user_id") userIdFilter: String,
        @Query("product_id") productIdFilter: String
    ): Response<Unit>

    // --- Reviews ---
    @GET("reviews")
    suspend fun getReviews(
        @Query("select") select: String = "id,created_at,seller_id,author_id,rating,comment",
        @Query("seller_id") sellerIdFilter: String? = null,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @POST("reviews")
    suspend fun insertReview(
        @Body review: SupabaseReviewInsertDto,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- Notifications ---
    @GET("notifications")
    suspend fun getNotifications(
        @Query("select") select: String = "*",
        @Query("user_id") userIdFilter: String,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 50
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @PATCH("notifications")
    suspend fun markNotificationRead(
        @Query("id") idFilter: String,
        @Body updates: Map<String, @JvmSuppressWildcards Any> = mapOf("is_read" to true)
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @PATCH("notifications")
    suspend fun markAllNotificationsRead(
        @Query("user_id") userIdFilter: String,
        @Query("is_read") isReadFilter: String = "eq.false",
        @Body updates: Map<String, @JvmSuppressWildcards Any> = mapOf("is_read" to true)
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- Boost Requests ---
    @GET("boost_requests")
    suspend fun getBoostRequests(
        @Query("select") select: String = "*",
        @Query("user_id") userIdFilter: String,
        @Query("order") order: String = "created_at.desc"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    @POST("boost_requests")
    suspend fun insertBoostRequest(
        @Body request: SupabaseBoostRequestInsertDto,
        @Header("Prefer") prefer: String = "return=representation"
    ): List<Map<String, @JvmSuppressWildcards Any>>

    // --- SDUI & Feed RPCs ---
    @POST("rpc/get_category_form_config")
    suspend fun getCategoryFormConfig(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): Map<String, @JvmSuppressWildcards Any>

    @POST("rpc/get_recent_categories")
    suspend fun getRecentCategories(): List<Map<String, @JvmSuppressWildcards Any>>

    @POST("rpc/get_products_feed")
    suspend fun getProductsFeed(
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): List<Map<String, @JvmSuppressWildcards Any>>
}

interface SupabaseFunctionsApi {
    @POST("get-presigned-upload-urls")
    suspend fun getPresignedUploadUrls(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): Map<String, @JvmSuppressWildcards Any>

    @POST("submit-ad")
    suspend fun submitAd(
        @Body body: Map<String, @JvmSuppressWildcards Any>
    ): Map<String, @JvmSuppressWildcards Any>
}

interface ImageKitApi {
    @Multipart
    @POST("files/upload")
    suspend fun uploadFile(
        @Header("Authorization") authHeader: String,
        @Part file: MultipartBody.Part,
        @Part("fileName") fileName: RequestBody,
        @Part("publicKey") publicKey: RequestBody
    ): Response<ImageKitUploadResponse>
}

interface SupabaseStorageApi {
    @POST("object/{bucket}/{filename}")
    suspend fun uploadFile(
        @Header("Authorization") authHeader: String,
        @Header("apikey") apiKey: String,
        @Header("x-upsert") upsert: String = "true",
        @Path(value = "bucket", encoded = true) bucket: String,
        @Path(value = "filename", encoded = true) filename: String,
        @Body file: RequestBody
    ): Response<Map<String, Any>>
}

// --- Network & Session Manager ---

object NetworkManager {
    private const val TAG = "NetworkManager"
    private const val DEFAULT_SUPABASE_URL = "https://ymjlffqyaspdbtukssah.supabase.co"
    private const val DEFAULT_SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InltamxmZnF5YXNwZGJ0dWtzc2FoIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NTY0MDEzOTYsImV4cCI6MjA3MTk3NzM5Nn0.aFO0NDBFXl3hkiTANMqjvZHbbnGBqCo2FsEsi3tKt3g"
    private val refreshMutex = Mutex()

    var syncErrorMessage by mutableStateOf<String?>(null)
    var syncItemCount by mutableStateOf(0)
    var lastSyncMillis by mutableStateOf(0L)

    fun isDeviceOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    fun toFriendlyMessage(
        e: Throwable,
        fallback: String = "Something went wrong. Please try again."
    ): String {
        val cause: Throwable = e.cause ?: e
        if (e is UnknownHostException || cause is UnknownHostException ||
            e is ConnectException || cause is ConnectException ||
            e is NoRouteToHostException || cause is NoRouteToHostException ||
            e is SocketException || cause is SocketException
        ) {
            return "No internet connection. Please check your Wi-Fi or mobile data and try again."
        }
        if (e is SocketTimeoutException || cause is SocketTimeoutException) {
            return "The connection timed out. Please check your internet and try again."
        }
        if (e is SSLException || cause is SSLException) {
            return "Could not establish a secure connection. Please check your network or device clock."
        }
        if (e is HttpException) {
            val code = e.code()
            val rawBody = try {
                e.response()?.errorBody()?.string()
            } catch (_: Exception) {
                null
            }
            val parsedBody = rawBody?.let { extractFriendlyServerMessage(it) }
            return when (code) {
                401, 403 -> "Your session has expired or you don't have permission. Please sign in again."
                404 -> "The requested item could not be found."
                408, 504 -> "The server took too long to respond. Please try again."
                429 -> "Too many requests right now. Please wait a moment and try again."
                in 500..599 -> "Our servers are temporarily busy. Please try again in a moment."
                else -> parsedBody ?: fallback
            }
        }
        val raw = e.message?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return fallback
        val lower = raw.lowercase(Locale.US)
        return when {
            lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("network is unreachable") ||
                lower.contains("no address associated") ||
                lower.contains("connection abort") ||
                lower.contains("connection reset") ||
                lower.contains("broken pipe") ->
                "No internet connection. Please check your Wi-Fi or mobile data and try again."
            lower.contains("timeout") || lower.contains("timed out") ->
                "The connection timed out. Please check your internet and try again."
            lower.contains("nullpointer") ||
                lower.contains("response from") ||
                lower.contains("was null") ||
                lower.contains("com.example.") ||
                lower.contains("retrofit") ||
                lower.contains("illegalstate") ||
                lower.contains("json") ||
                lower.contains("moshi") ||
                lower.contains("eofexception") ||
                lower.contains("unexpected end of stream") ||
                lower.startsWith("http ") -> fallback
            else -> raw
        }
    }

    private fun extractFriendlyServerMessage(rawBody: String): String? {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val json = org.json.JSONObject(trimmed)
            val candidate = json.optString("message")
                .ifBlank { json.optString("error_description") }
                .ifBlank { json.optString("msg") }
                .ifBlank { json.optString("error") }
                .trim()
            if (candidate.isBlank() || candidate.equals("null", ignoreCase = true)) null else candidate
        } catch (_: Exception) {
            null
        }
    }

    fun getErrorMessage(e: Exception): String = toFriendlyMessage(e)

    private var sharedPrefs: SharedPreferences? = null
    var customSupabaseUrl: String = ""
    var customSupabaseAnonKey: String = ""

    @Volatile
    var currentAccessToken: String = ""
        private set

    @Volatile
    var currentRefreshToken: String = ""
        private set

    @Volatile
    var tokenExpiresAtEpochSec: Long = 0L
        private set

    @Volatile
    var currentUserId: String = ""
        private set

    fun initialize(context: Context) {
        if (sharedPrefs == null) {
            sharedPrefs = context.applicationContext.getSharedPreferences("supabase_config", Context.MODE_PRIVATE)
            customSupabaseUrl = sharedPrefs?.getString("supabase_url", "") ?: ""
            customSupabaseAnonKey = sharedPrefs?.getString("supabase_anon_key", "") ?: ""
            currentAccessToken = sharedPrefs?.getString("supabase_access_token", "") ?: ""
            currentRefreshToken = sharedPrefs?.getString("supabase_refresh_token", "") ?: ""
            tokenExpiresAtEpochSec = sharedPrefs?.getLong("supabase_token_expires_at", 0L) ?: 0L
            currentUserId = sharedPrefs?.getString("supabase_user_id", "") ?: ""
        }
    }

    fun saveSession(authResp: SupabaseAuthResponse) {
        val cleanAccess = authResp.accessToken?.trim().orEmpty()
        val cleanRefresh = authResp.refreshToken?.trim().orEmpty()
        val uid = authResp.user?.id?.trim().orEmpty()
        val nowSec = System.currentTimeMillis() / 1000L
        val expiresAt = if ((authResp.expiresIn ?: 0L) > 0L) nowSec + authResp.expiresIn!! else 0L

        if (cleanAccess.isNotEmpty()) {
            currentAccessToken = cleanAccess
            sharedPrefs?.edit()?.putString("supabase_access_token", cleanAccess)?.apply()
        }
        if (cleanRefresh.isNotEmpty()) {
            currentRefreshToken = cleanRefresh
            sharedPrefs?.edit()?.putString("supabase_refresh_token", cleanRefresh)?.apply()
        }
        if (expiresAt > 0L) {
            tokenExpiresAtEpochSec = expiresAt
            sharedPrefs?.edit()?.putLong("supabase_token_expires_at", expiresAt)?.apply()
        }
        if (uid.isNotEmpty()) {
            currentUserId = uid
            sharedPrefs?.edit()?.putString("supabase_user_id", uid)?.apply()
        }
    }

    fun saveAuthToken(token: String?) {
        val clean = token?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            currentAccessToken = clean
            sharedPrefs?.edit()?.putString("supabase_access_token", clean)?.apply()
        }
    }

    fun clearAuthToken() {
        currentAccessToken = ""
        currentRefreshToken = ""
        tokenExpiresAtEpochSec = 0L
        currentUserId = ""
        sharedPrefs?.edit()
            ?.remove("supabase_access_token")
            ?.remove("supabase_refresh_token")
            ?.remove("supabase_token_expires_at")
            ?.remove("supabase_user_id")
            ?.apply()
    }

    fun saveConfig(context: Context, url: String, key: String) {
        initialize(context)
        customSupabaseUrl = url.trim()
        customSupabaseAnonKey = key.trim()
        sharedPrefs?.edit()?.apply {
            putString("supabase_url", customSupabaseUrl)
            putString("supabase_anon_key", customSupabaseAnonKey)
            apply()
        }
    }

    fun clearConfig(context: Context) {
        initialize(context)
        customSupabaseUrl = ""
        customSupabaseAnonKey = ""
        sharedPrefs?.edit()?.apply {
            remove("supabase_url")
            remove("supabase_anon_key")
            apply()
        }
    }

    val supabaseUrl: String
        get() = customSupabaseUrl.ifEmpty {
            try {
                BuildConfig.SUPABASE_URL.trim()
                    .takeIf { it.isNotEmpty() && !it.contains("YOUR_SUPABASE_URL_HERE") }
                    ?: DEFAULT_SUPABASE_URL
            } catch (_: Throwable) {
                DEFAULT_SUPABASE_URL
            }
        }

    val supabaseAnonKey: String
        get() = customSupabaseAnonKey.ifEmpty {
            try {
                BuildConfig.SUPABASE_ANON_KEY.trim()
                    .takeIf { it.isNotEmpty() && !it.contains("YOUR_SUPABASE_ANON_KEY_HERE") }
                    ?: DEFAULT_SUPABASE_ANON_KEY
            } catch (_: Throwable) {
                DEFAULT_SUPABASE_ANON_KEY
            }
        }

    val imageKitPublicKey: String = try {
        BuildConfig.IMAGEKIT_PUBLIC_KEY.trim()
    } catch (_: Throwable) {
        ""
    }

    val imageKitPrivateKey: String = try {
        BuildConfig.IMAGEKIT_PRIVATE_KEY.trim()
    } catch (_: Throwable) {
        ""
    }

    val isSupabaseConfigured: Boolean
        get() {
            val url = supabaseUrl
            val key = supabaseAnonKey
            return url.isNotEmpty() && key.isNotEmpty() && !url.contains("YOUR_SUPABASE_URL_HERE")
        }

    val isImageKitConfigured: Boolean =
        imageKitPublicKey.isNotEmpty() &&
            imageKitPrivateKey.isNotEmpty() &&
            !imageKitPublicKey.contains("YOUR_IMAGEKIT_PUBLIC_KEY_HERE")

    val hasAuthenticatedSession: Boolean
        get() = currentAccessToken.isNotBlank() && currentUserId.isNotBlank()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private fun createOkHttpClient(apiKey: String): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            })
            .addInterceptor { chain ->
                val bearer = currentAccessToken.ifBlank { apiKey }
                val request = chain.request().newBuilder()
                    .addHeader("apikey", apiKey)
                    .addHeader("Authorization", "Bearer $bearer")
                    .addHeader("Content-Type", "application/json")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    private var cachedFunctionsApi: SupabaseFunctionsApi? = null
    private var cachedUrlForFunctions: String = ""
    private var cachedKeyForFunctions: String = ""

    val supabaseFunctionsApi: SupabaseFunctionsApi?
        get() {
            if (!isSupabaseConfigured) return null
            val url = supabaseUrl
            val key = supabaseAnonKey
            if (cachedFunctionsApi != null && cachedUrlForFunctions == url && cachedKeyForFunctions == key) {
                return cachedFunctionsApi
            }
            return try {
                val baseUrl = if (url.endsWith("/")) url else "$url/"
                val fullUrl = "${baseUrl}functions/v1/"
                cachedFunctionsApi = Retrofit.Builder()
                    .baseUrl(fullUrl)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .client(createOkHttpClient(key))
                    .build()
                    .create(SupabaseFunctionsApi::class.java)
                cachedUrlForFunctions = url
                cachedKeyForFunctions = key
                cachedFunctionsApi
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize SupabaseFunctionsApi client: ", e)
                null
            }
        }

    data class PresignedUploadResult(
        val baseKey: String,
        val storageProvider: String,
        val thumbKey: String,
        val fullKey: String,
        val publicFullUrl: String
    )

    private val rawPutClient: OkHttpClient by lazy { OkHttpClient.Builder().build() }

    suspend fun uploadPresignedWebpPair(
        thumbBytes: ByteArray,
        fullBytes: ByteArray
    ): Result<PresignedUploadResult> {
        val fnApi = supabaseFunctionsApi
            ?: return Result.failure(Exception("Supabase functions unavailable"))
        return try {
            ensureValidSession()
            val resp = withAuthenticatedRetry {
                fnApi.getPresignedUploadUrls(mapOf("count" to 1))
            }
            val items = resp["items"] as? List<*> ?: return Result.failure(Exception("No upload URLs returned"))
            val first = items.firstOrNull() as? Map<*, *> ?: return Result.failure(Exception("Empty upload URL item"))
            val baseKey = first["base_key"]?.toString().orEmpty()
            val provider = first["storage_provider"]?.toString() ?: "supabase"
            val thumbKey = first["thumb_key"]?.toString().orEmpty()
            val fullKey = first["full_key"]?.toString().orEmpty()
            val thumbPutUrl = first["thumb_put_url"]?.toString().orEmpty()
            val fullPutUrl = first["full_put_url"]?.toString().orEmpty()

            if (thumbPutUrl.isBlank() || fullPutUrl.isBlank()) {
                return Result.failure(Exception("Invalid presigned URLs returned"))
            }

            val mediaType = "image/webp".toMediaTypeOrNull()
            val thumbReq = okhttp3.Request.Builder()
                .url(thumbPutUrl)
                .put(thumbBytes.toRequestBody(mediaType))
                .header("Content-Type", "image/webp")
                .header("Cache-Control", "public, max-age=31536000, immutable")
                .build()
            val fullReq = okhttp3.Request.Builder()
                .url(fullPutUrl)
                .put(fullBytes.toRequestBody(mediaType))
                .header("Content-Type", "image/webp")
                .header("Cache-Control", "public, max-age=31536000, immutable")
                .build()

            rawPutClient.newCall(thumbReq).execute().use { r1 ->
                if (!r1.isSuccessful) {
                    return Result.failure(Exception("Thumbnail upload failed (${r1.code})"))
                }
            }
            rawPutClient.newCall(fullReq).execute().use { r2 ->
                if (!r2.isSuccessful) {
                    return Result.failure(Exception("Full image upload failed (${r2.code})"))
                }
            }

            val publicFullUrl = com.example.util.resolveMediaKeyToUrl(fullKey, supabaseUrl)
            Result.success(PresignedUploadResult(baseKey, provider, thumbKey, fullKey, publicFullUrl))
        } catch (e: Exception) {
            Result.failure(Exception(getErrorMessage(e)))
        }
    }

    private var cachedSupabaseApi: SupabaseApi? = null
    private var cachedUrlForApi: String = ""
    private var cachedKeyForApi: String = ""

    val supabaseApi: SupabaseApi?
        get() {
            if (!isSupabaseConfigured) return null
            val url = supabaseUrl
            val key = supabaseAnonKey
            if (cachedSupabaseApi != null && cachedUrlForApi == url && cachedKeyForApi == key) {
                return cachedSupabaseApi
            }
            return try {
                val baseUrl = if (url.endsWith("/")) url else "$url/"
                val fullUrl = "${baseUrl}rest/v1/"
                cachedSupabaseApi = Retrofit.Builder()
                    .baseUrl(fullUrl)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .client(createOkHttpClient(key))
                    .build()
                    .create(SupabaseApi::class.java)
                cachedUrlForApi = url
                cachedKeyForApi = key
                cachedSupabaseApi
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize SupabaseApi client: ", e)
                null
            }
        }

    private var cachedSupabaseAuthApi: SupabaseAuthApi? = null
    private var cachedUrlForAuth: String = ""
    private var cachedKeyForAuth: String = ""

    val supabaseAuthApi: SupabaseAuthApi?
        get() {
            if (!isSupabaseConfigured) return null
            val url = supabaseUrl
            val key = supabaseAnonKey
            if (cachedSupabaseAuthApi != null && cachedUrlForAuth == url && cachedKeyForAuth == key) {
                return cachedSupabaseAuthApi
            }
            return try {
                val baseUrl = if (url.endsWith("/")) url else "$url/"
                val fullUrl = "${baseUrl}auth/v1/"
                cachedSupabaseAuthApi = Retrofit.Builder()
                    .baseUrl(fullUrl)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .client(createOkHttpClient(key))
                    .build()
                    .create(SupabaseAuthApi::class.java)
                cachedUrlForAuth = url
                cachedKeyForAuth = key
                cachedSupabaseAuthApi
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize SupabaseAuthApi client: ", e)
                null
            }
        }

    val imageKitApi: ImageKitApi? by lazy {
        try {
            val loggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .addInterceptor(loggingInterceptor)
                .build()

            Retrofit.Builder()
                .baseUrl("https://upload.imagekit.io/api/v1/")
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .client(client)
                .build()
                .create(ImageKitApi::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ImageKit API client: ", e)
            null
        }
    }

    private var cachedSupabaseStorageApi: SupabaseStorageApi? = null
    private var cachedUrlForStorage: String = ""
    private var cachedKeyForStorage: String = ""

    val supabaseStorageApi: SupabaseStorageApi?
        get() {
            if (!isSupabaseConfigured) return null
            val url = supabaseUrl
            val key = supabaseAnonKey
            if (cachedSupabaseStorageApi != null && cachedUrlForStorage == url && cachedKeyForStorage == key) {
                return cachedSupabaseStorageApi
            }
            return try {
                val loggingInterceptor = HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
                val storageClient = OkHttpClient.Builder()
                    .addInterceptor(loggingInterceptor)
                    .build()

                val baseUrl = if (url.endsWith("/")) url else "$url/"
                val fullUrl = "${baseUrl}storage/v1/"
                cachedSupabaseStorageApi = Retrofit.Builder()
                    .baseUrl(fullUrl)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .client(storageClient)
                    .build()
                    .create(SupabaseStorageApi::class.java)
                cachedUrlForStorage = url
                cachedKeyForStorage = key
                cachedSupabaseStorageApi
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize SupabaseStorageApi client: ", e)
                null
            }
        }

    fun getImageKitBasicAuthToken(): String {
        val credentials = "$imageKitPrivateKey:"
        val base64Token = Base64.encodeToString(credentials.toByteArray(), Base64.NO_WRAP)
        return "Basic $base64Token"
    }

    suspend fun ensureValidSession(): Boolean = refreshMutex.withLock {
        if (!isSupabaseConfigured || currentRefreshToken.isBlank()) {
            return hasAuthenticatedSession
        }
        val nowSec = System.currentTimeMillis() / 1000L
        val needsRefresh = currentAccessToken.isBlank() ||
            (tokenExpiresAtEpochSec > 0L && nowSec >= tokenExpiresAtEpochSec - 90L)
        if (!needsRefresh && currentUserId.isNotBlank()) {
            return true
        }
        return try {
            val authApi = supabaseAuthApi ?: return false
            val resp = authApi.refreshToken(SupabaseRefreshTokenRequest(currentRefreshToken))
            if (resp.isSuccessful && resp.body() != null) {
                saveSession(resp.body()!!)
                if (currentUserId.isBlank()) {
                    val userResp = authApi.getCurrentUser()
                    if (userResp.isSuccessful && userResp.body() != null) {
                        currentUserId = userResp.body()!!.id
                        sharedPrefs?.edit()?.putString("supabase_user_id", currentUserId)?.apply()
                    }
                }
                true
            } else {
                Log.w(TAG, "Token refresh rejected (${resp.code()}): ${resp.errorBody()?.string()}")
                if (resp.code() == 400 || resp.code() == 401) {
                    clearAuthToken()
                }
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Token refresh skipped due to network error: ${e.message}")
            hasAuthenticatedSession
        }
    }

    suspend fun <T> withAuthenticatedRetry(block: suspend () -> T): T {
        ensureValidSession()
        return try {
            block()
        } catch (e: HttpException) {
            if (e.code() == 401 && currentRefreshToken.isNotBlank()) {
                tokenExpiresAtEpochSec = 1L
                val refreshed = ensureValidSession()
                if (refreshed) {
                    return block()
                }
            }
            throw e
        }
    }

    suspend fun uploadImageToImageKit(
        imageBytes: ByteArray,
        customFileName: String = "ad_${UUID.randomUUID()}.jpg"
    ): String? {
        if (!isImageKitConfigured) return null
        val api = imageKitApi ?: return null
        return try {
            val authHeader = getImageKitBasicAuthToken()
            val fileRequestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull(), 0, imageBytes.size)
            val filePart = MultipartBody.Part.createFormData("file", customFileName, fileRequestBody)
            val fileNameBody = customFileName.toRequestBody("text/plain".toMediaTypeOrNull())
            val publicKeyBody = imageKitPublicKey.toRequestBody("text/plain".toMediaTypeOrNull())

            val response = api.uploadFile(authHeader, filePart, fileNameBody, publicKeyBody)
            if (response.isSuccessful && response.body() != null) {
                response.body()?.url
            } else {
                Log.e(TAG, "ImageKit upload failed (${response.code()}): ${response.errorBody()?.string()}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception uploading to ImageKit", e)
            null
        }
    }

    suspend fun uploadImageToSupabase(
        imageBytes: ByteArray,
        customFileName: String = "ad_${UUID.randomUUID()}.jpg",
        buckets: List<String> = listOf("products", "chat_images")
    ): String? {
        if (!isSupabaseConfigured) return null
        ensureValidSession()
        val api = supabaseStorageApi ?: return null
        val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull(), 0, imageBytes.size)
        val bearer = currentAccessToken.ifBlank { supabaseAnonKey }
        val authHeader = "Bearer $bearer"
        val uidPrefix = currentUserId.ifBlank { "anon" }

        for (bucket in buckets) {
            val objectPath = if (bucket == "chat_images") "$uidPrefix/$customFileName" else customFileName
            try {
                val response = api.uploadFile(
                    authHeader = authHeader,
                    apiKey = supabaseAnonKey,
                    upsert = "true",
                    bucket = bucket,
                    filename = objectPath,
                    file = requestBody
                )
                if (response.isSuccessful) {
                    val cleanBaseUrl = supabaseUrl.removeSuffix("/")
                    return "$cleanBaseUrl/storage/v1/object/public/$bucket/$objectPath"
                } else {
                    Log.w(TAG, "Upload to bucket '$bucket' failed (${response.code()}): ${response.errorBody()?.string()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception uploading to bucket '$bucket'", e)
            }
        }
        return null
    }

    suspend fun uploadAdImage(imageBytes: ByteArray): String? {
        val fileName = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        return uploadImageToImageKit(imageBytes, fileName)
            ?: uploadImageToSupabase(imageBytes, fileName, listOf("products", "chat_images"))
    }

    suspend fun signUpWithEmail(email: String, password: String, name: String, city: String): SupabaseAuthResponse {
        val api = supabaseAuthApi ?: throw Exception("Authentication service is temporarily unavailable. Please try again.")
        val cleanEmail = email.trim().lowercase(Locale.US)
        val response = api.signUp(SupabaseSignUpRequest(cleanEmail, password, BaseUserMetadata(name.trim(), city.trim())))
        if (response.isSuccessful) {
            val authResp = response.body() ?: throw Exception("Could not complete sign up. Please try again.")
            saveSession(authResp)
            // Persist city/location onto profiles row created by handle_new_user() trigger
            val uid = authResp.user?.id
            if (!uid.isNullOrBlank() && !authResp.accessToken.isNullOrBlank()) {
                try {
                    supabaseApi?.updateProfile(
                        idFilter = "eq.$uid",
                        updates = mapOf(
                            "name" to name.trim(),
                            "location" to city.trim()
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Initial profile patch skipped: ${e.message}")
                }
            }
            return authResp
        } else {
            val errorBody = response.errorBody()?.string() ?: "Unknown sign up error"
            throw Exception(parseAuthError(errorBody))
        }
    }

    suspend fun signInWithEmail(email: String, password: String): SupabaseAuthResponse {
        val api = supabaseAuthApi ?: throw Exception("Authentication service is temporarily unavailable. Please try again.")
        val cleanEmail = email.trim().lowercase(Locale.US)
        val response = api.signIn(SupabaseSignInRequest(cleanEmail, password))
        if (response.isSuccessful) {
            val authResp = response.body() ?: throw Exception("Could not complete sign in. Please try again.")
            saveSession(authResp)
            return authResp
        } else {
            val errorBody = response.errorBody()?.string() ?: "Unknown sign in error"
            throw Exception(parseAuthError(errorBody))
        }
    }

    suspend fun fetchUserProfile(userId: String): UserProfile? {
        val api = supabaseApi ?: return null
        return try {
            val rows = api.getProfiles(idFilter = "eq.$userId", limit = 1)
            rows.firstOrNull()?.let { mapMapToUserProfile(it) }
        } catch (e: Exception) {
            Log.w(TAG, "fetchUserProfile failed: ${getErrorMessage(e)}")
            null
        }
    }

    suspend fun updateMyProfile(
        name: String,
        city: String,
        phoneNumber: String,
        bio: String,
        storeName: String,
        avatarUrl: String? = null
    ): UserProfile? {
        val uid = currentUserId
        if (uid.isBlank()) return null
        val api = supabaseApi ?: return null
        val updates = mutableMapOf<String, Any>(
            "name" to name.trim(),
            "location" to city.trim(),
            "phone_number" to phoneNumber.trim(),
            "bio" to bio.trim(),
            "store_name" to storeName.trim(),
            "last_active" to java.time.Instant.now().toString()
        )
        if (!avatarUrl.isNullOrBlank()) {
            updates["profile_image_url"] = avatarUrl.trim()
        }
        val rows = withAuthenticatedRetry {
            api.updateProfile(idFilter = "eq.$uid", updates = updates)
        }
        return rows.firstOrNull()?.let { mapMapToUserProfile(it) }
    }

    // --- Schema Parsers & Payload Builders ---

    fun parseCategorySpecifications(rawSpecs: Any?): List<SpecFieldSchema> {
        val specMap = rawSpecs as? Map<*, *> ?: return emptyList()
        val fields = mutableListOf<SpecFieldSchema>()
        for ((rawKey, rawVal) in specMap) {
            val key = rawKey?.toString()?.trim().orEmpty()
            if (key.isEmpty()) continue
            val prettyLabel = key.replace('_', ' ')
                .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }

            when (rawVal) {
                is List<*> -> {
                    val opts = rawVal.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                    if (opts.isNotEmpty()) {
                        val fieldType = if (key.equals("features", ignoreCase = true)) {
                            SpecFieldType.MULTI_SELECT
                        } else {
                            SpecFieldType.SELECT
                        }
                        fields.add(SpecFieldSchema(key = key, label = prettyLabel, type = fieldType, options = opts))
                    }
                }
                is String -> {
                    val type = when (rawVal.lowercase(Locale.US)) {
                        "number" -> SpecFieldType.NUMBER
                        "boolean" -> SpecFieldType.BOOLEAN
                        else -> SpecFieldType.TEXT
                    }
                    fields.add(SpecFieldSchema(key = key, label = prettyLabel, type = type))
                }
                is Map<*, *> -> {
                    val innerType = rawVal["type"]?.toString()?.lowercase(Locale.US) ?: "text"
                    val innerLabel = rawVal["label"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: prettyLabel
                    val opts = (rawVal["options"] as? List<*>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                    val mappedType = when (innerType) {
                        "select" -> if (opts.isNotEmpty()) SpecFieldType.SELECT else SpecFieldType.TEXT
                        "number" -> SpecFieldType.NUMBER
                        "boolean" -> SpecFieldType.BOOLEAN
                        else -> SpecFieldType.TEXT
                    }
                    fields.add(SpecFieldSchema(key = key, label = innerLabel, type = mappedType, options = opts))
                }
            }
        }
        return fields
    }

    fun mapMapToRemoteCategory(map: Map<String, Any?>): RemoteCategory? {
        val id = (map["id"] as? Number)?.toInt() ?: map["id"]?.toString()?.toDoubleOrNull()?.toInt() ?: return null
        val parentId = (map["parent_id"] as? Number)?.toInt() ?: map["parent_id"]?.toString()?.toDoubleOrNull()?.toInt()
        val name = map["name"]?.toString()?.trim().orEmpty()
        if (name.isEmpty()) return null
        val specs = parseCategorySpecifications(map["specifications"])
        return RemoteCategory(id = id, parentId = parentId, name = name, specFields = specs)
    }

    fun mapMapToUserProfile(map: Map<String, Any?>): UserProfile {
        val id = map["id"]?.toString().orEmpty()
        val name = map["name"]?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: "Vibro Member"
        val email = map["email"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val phone = map["phone_number"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val location = map["location"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val bio = map["bio"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val storeName = map["store_name"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val avatar = map["profile_image_url"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val isVerified = (map["is_verified"] as? Boolean) ?: false
        val rating = (map["rating"] as? Number)?.toDouble()
        val reviewCount = (map["review_count"] as? Number)?.toInt() ?: 0
        val memberSince = map["member_since"]?.toString()?.takeIf { it != "null" }.orEmpty()
        return UserProfile(
            id = id,
            name = name,
            email = email,
            phoneNumber = phone,
            location = location,
            bio = bio,
            storeName = storeName,
            profileImageUrl = avatar,
            isVerified = isVerified,
            rating = rating,
            reviewCount = reviewCount,
            memberSince = memberSince
        )
    }

    fun mapMapToNotification(map: Map<String, Any?>): AppNotification {
        return AppNotification(
            id = map["id"]?.toString().orEmpty(),
            title = map["title"]?.toString()?.takeIf { it.isNotBlank() } ?: "Notification",
            body = map["body"]?.toString().orEmpty(),
            type = map["type"]?.toString() ?: "info",
            link = map["link"]?.toString()?.takeIf { it != "null" },
            isRead = (map["is_read"] as? Boolean) ?: false,
            createdAt = map["created_at"]?.toString().orEmpty()
        )
    }

    fun mapMapToReview(map: Map<String, Any?>, profileNameById: Map<String, String>): Review {
        val sellerId = map["seller_id"]?.toString().orEmpty()
        val authorId = map["author_id"]?.toString().orEmpty()
        val sellerName = profileNameById[sellerId] ?: "Seller"
        val reviewerName = profileNameById[authorId] ?: "Buyer"
        val rating = (map["rating"] as? Number)?.toInt() ?: 5
        val comment = map["comment"]?.toString().orEmpty()
        val millis = parseIsoTimestampMillis(map["created_at"]?.toString()) ?: System.currentTimeMillis()
        return Review(
            id = map["id"]?.toString().orEmpty(),
            sellerId = sellerId,
            authorId = authorId,
            sellerName = sellerName,
            reviewerName = reviewerName,
            rating = rating,
            comment = comment,
            timeAgo = formatRelativeTimeFromMillis(millis)
        )
    }

    fun mapMapToProduct(
        map: Map<String, Any?>,
        categoryParentMap: Map<Int, Int?> = emptyMap(),
        categoryNameMap: Map<Int, String> = emptyMap()
    ): Product {
        val id = map["id"]?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: UUID.randomUUID().toString()
        val rawTitle = map["title"]?.toString()?.trim().orEmpty()
        val title = rawTitle.ifBlank { "Untitled Listing" }

        val numericPrice = when (val rawP = map["price"]) {
            is Number -> rawP.toDouble()
            else -> rawP?.toString()?.let { parseNumericPrice(it) }
        }
        val isNegotiable = (map["is_negotiable"] as? Boolean) ?: false
        val formattedPrice = when {
            numericPrice != null && numericPrice > 0.0 -> {
                val base = if (numericPrice % 1.0 == 0.0) {
                    String.format(Locale.US, "ETB %,d", numericPrice.toLong())
                } else {
                    String.format(Locale.US, "ETB %,.2f", numericPrice)
                }
                if (isNegotiable) "$base (Negotiable)" else base
            }
            numericPrice == 0.0 -> "Negotiable"
            else -> formatDisplayPrice(map["price"]?.toString().orEmpty())
        }

        // Parse image_urls JSONB array cleanly
        val parsedImageUrls = mutableListOf<String>()
        when (val rawImgs = map["image_urls"]) {
            is List<*> -> {
                rawImgs.mapNotNull { it?.toString()?.trim() }
                    .filter { it.isNotBlank() && it != "null" }
                    .forEach { parsedImageUrls.add(normalizeStorageUrl(it)) }
            }
            is String -> {
                val clean = rawImgs.trim().removePrefix("[").removeSuffix("]")
                clean.split(",").map { it.trim().removeSurrounding("\"") }
                    .filter { it.isNotBlank() && it != "null" }
                    .forEach { parsedImageUrls.add(normalizeStorageUrl(it)) }
            }
        }
        if (parsedImageUrls.isEmpty()) {
            val single = map["image_url"]?.toString()?.trim()
                ?: map["imageUrl"]?.toString()?.trim()
            if (!single.isNullOrBlank() && single != "null") {
                parsedImageUrls.add(normalizeStorageUrl(single))
            }
        }

        val catInt = (map["category_id"] as? Number)?.toInt()
            ?: map["category_id"]?.toString()?.toDoubleOrNull()?.toInt()
            ?: 2
        val categoryId = catInt.toString()

        // Extract nested category & resolve root parent category ID
        val nestedCategory = map["categories"] as? Map<*, *>
        val resolvedCategoryName = nestedCategory?.get("name")?.toString()
            ?: categoryNameMap[catInt]
            ?: ""
        val rootCatId = resolveRootCategoryId(catInt, categoryParentMap).toString()

        // Extract nested seller profile
        val nestedProfile = map["profiles"] as? Map<*, *>
        val sellerId = map["user_id"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val rawSellerName = nestedProfile?.get("store_name")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: nestedProfile?.get("name")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: map["seller_name"]?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: if (sellerId.isNotBlank() && sellerId == currentUserId) "You" else "Verified Seller"
        val sellerAvatar = nestedProfile?.get("profile_image_url")?.toString()?.takeIf { it != "null" }.orEmpty()
        val sellerVerified = (nestedProfile?.get("is_verified") as? Boolean) ?: false
        val sellerRating = (nestedProfile?.get("rating") as? Number)?.toDouble()
        val sellerReviewCount = (nestedProfile?.get("review_count") as? Number)?.toInt() ?: 0
        val contactPhone = map["contact_phone_number"]?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: nestedProfile?.get("phone_number")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: ""

        // Extract structured specifications JSONB
        val specsMap = mutableMapOf<String, String>()
        val rawSpecs = map["specifications"] as? Map<*, *>
        rawSpecs?.forEach { (k, v) ->
            val key = k?.toString()?.trim().orEmpty()
            val value = when (v) {
                is List<*> -> v.mapNotNull { it?.toString() }.joinToString(", ")
                else -> v?.toString()?.trim().orEmpty()
            }
            if (key.isNotEmpty() && value.isNotEmpty() && value != "null") {
                specsMap[key] = value
            }
        }

        val condition = mapSupabaseConditionToDisplay(map["condition"]?.toString())
        val location = map["location"]?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: "Addis Ababa"
        val description = map["description"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val status = map["status"]?.toString()?.takeIf { it != "null" } ?: "active"
        val boostLevel = (map["boost_level"] as? Number)?.toInt() ?: 0
        val viewCount = (map["view_count"] as? Number)?.toInt() ?: 0

        val createdAtStr = map["created_at"]?.toString()
        val createdAtMillis = parseIsoTimestampMillis(createdAtStr) ?: System.currentTimeMillis()
        val timeAgo = formatRelativeTimeFromMillis(createdAtMillis)

        val primaryImage = parsedImageUrls.firstOrNull()
            ?: map["cover_thumb_key"]?.toString()?.takeIf { it.isNotBlank() && it != "null" }?.let {
                com.example.util.resolveMediaKeyToUrl(it, supabaseUrl)
            }
            ?: getFallbackImageUrl(rootCatId, title)
        val isMine = sellerId.isNotBlank() && sellerId == currentUserId
        val negotiableMode = map["negotiable_mode"]?.toString()?.takeIf { it != "null" }
            ?: if (isNegotiable) "yes" else "not_sure"
        val videoUrl = map["video_url"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val rejectionReason = map["rejection_reason"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val coverThumbKey = map["cover_thumb_key"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val coverBlurhash = map["cover_blurhash"]?.toString()?.takeIf { it != "null" }.orEmpty()
        val deliveryMap = map["delivery_options"] as? Map<*, *>
        val deliveryNote = deliveryMap?.get("note")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: if (deliveryMap?.get("available") == true) "Delivery available" else ""

        return Product(
            id = id,
            title = title,
            price = formattedPrice,
            imageUrl = primaryImage,
            imageUrls = parsedImageUrls.ifEmpty { listOf(primaryImage) },
            numericPrice = numericPrice,
            isNegotiable = isNegotiable,
            location = location,
            condition = condition,
            description = description,
            categoryId = categoryId,
            categoryName = resolvedCategoryName,
            parentCategoryId = rootCatId,
            sellerId = sellerId,
            sellerName = if (isMine) "You" else rawSellerName,
            sellerAvatarUrl = sellerAvatar,
            sellerVerified = sellerVerified,
            sellerRating = sellerRating,
            sellerReviewCount = sellerReviewCount,
            contactPhone = contactPhone,
            specifications = specsMap,
            status = status,
            boostLevel = boostLevel,
            isPromoted = boostLevel > 0,
            viewCount = viewCount,
            timeAgo = timeAgo,
            createdAt = createdAtMillis,
            negotiableMode = negotiableMode,
            videoUrl = videoUrl,
            deliveryNote = deliveryNote,
            rejectionReason = rejectionReason,
            coverThumbKey = coverThumbKey,
            coverBlurhash = coverBlurhash
        )
    }

    private fun resolveRootCategoryId(catId: Int, parentMap: Map<Int, Int?>): Int {
        var current = catId
        var guard = 0
        while (guard < 8) {
            val parent = parentMap[current] ?: return current
            current = parent
            guard++
        }
        return current
    }

    private fun normalizeStorageUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://") ||
            trimmed.startsWith("data:image") || trimmed.startsWith("file:/") || trimmed.startsWith("content:/")
        ) {
            return trimmed
        }
        val cleanSupabaseUrl = supabaseUrl.trim().removeSuffix("/")
        if (cleanSupabaseUrl.isEmpty()) return trimmed
        return when {
            trimmed.startsWith("public/") -> "$cleanSupabaseUrl/storage/v1/object/$trimmed"
            trimmed.contains("/") -> "$cleanSupabaseUrl/storage/v1/object/public/$trimmed"
            else -> "$cleanSupabaseUrl/storage/v1/object/public/products/$trimmed"
        }
    }

    /**
     * Builds an exact PostgREST payload matching `public.products` column types and constraints.
     */
    fun buildSupabaseProductPayload(
        userId: String,
        title: String,
        numericPrice: Double,
        isNegotiable: Boolean,
        categoryId: Int,
        location: String,
        displayCondition: String,
        description: String,
        imageUrls: List<String>,
        specifications: Map<String, Any>,
        contactPhone: String?,
        status: String = "active",
        boostLevel: Int = 0
    ): Map<String, Any> {
        val remoteImages = imageUrls
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()

        val payload = mutableMapOf<String, Any>(
            "user_id" to userId,
            "title" to title.trim(),
            "price" to numericPrice,
            "is_negotiable" to isNegotiable,
            "category_id" to categoryId,
            "location" to location.trim(),
            "condition" to mapConditionToSupabaseEnum(displayCondition),
            "description" to description.trim(),
            "image_urls" to remoteImages,
            "specifications" to specifications,
            "status" to status,
            "boost_level" to boostLevel
        )
        if (!contactPhone.isNullOrBlank()) {
            payload["contact_phone_number"] = contactPhone.trim()
        }
        return payload
    }

    private fun parseAuthError(errorJson: String): String {
        return try {
            val jsonObject = org.json.JSONObject(errorJson)
            val raw = jsonObject.optString("error_description")
                .ifBlank { jsonObject.optString("msg") }
                .ifBlank { jsonObject.optString("message") }
                .ifBlank { jsonObject.optString("error") }
                .trim()
            val lower = raw.lowercase(Locale.US)
            when {
                lower.contains("invalid login credentials") || lower.contains("invalid_grant") ->
                    "Incorrect email or password. Please check and try again."
                lower.contains("email not confirmed") ->
                    "Please confirm your email address using the link we sent you before signing in."
                lower.contains("already registered") || lower.contains("already been registered") ->
                    "An account with this email already exists. Try signing in instead."
                lower.contains("password should be at least") ->
                    "Password must be at least 6 characters long."
                lower.contains("rate limit") || lower.contains("too many") ->
                    "Too many attempts. Please wait a minute and try again."
                lower.contains("unable to validate email") || lower.contains("invalid email") ->
                    "Please enter a valid email address."
                raw.isNotEmpty() && !raw.equals("null", ignoreCase = true) -> raw
                else -> "Authentication failed. Please check your details and try again."
            }
        } catch (_: Exception) {
            "Authentication failed. Please check your details and try again."
        }
    }

    fun getFallbackImageUrl(categoryId: String, title: String): String {
        val titleLower = title.lowercase(Locale.US)
        val catLower = categoryId.lowercase(Locale.US).trim()
        return when {
            catLower == "1" || titleLower.contains("car") || titleLower.contains("toyota") || titleLower.contains("camry") || titleLower.contains("suzuki") || titleLower.contains("hyundai") ->
                "https://images.unsplash.com/photo-1621007947382-bb3c3994e3fd?auto=format&fit=crop&w=600&q=80"
            catLower == "55" || catLower == "2" || titleLower.contains("phone") || titleLower.contains("iphone") || titleLower.contains("samsung") ->
                "https://images.unsplash.com/photo-1632661674596-df8be070a5c5?auto=format&fit=crop&w=600&q=80"
            catLower == "36" || catLower == "3" || titleLower.contains("house") || titleLower.contains("flat") || titleLower.contains("apartment") ->
                "https://images.unsplash.com/photo-1554995207-c18c203602cb?auto=format&fit=crop&w=600&q=80"
            catLower == "120" || catLower == "4" || titleLower.contains("shoe") || titleLower.contains("sneaker") || titleLower.contains("dress") ->
                "https://images.unsplash.com/photo-1595950653106-6c9ebd614d3a?auto=format&fit=crop&w=600&q=80"
            catLower == "87" || catLower == "469" || catLower == "5" || titleLower.contains("sofa") || titleLower.contains("chair") || titleLower.contains("table") ->
                "https://images.unsplash.com/photo-1538688525198-9b88f6f53126?auto=format&fit=crop&w=600&q=80"
            catLower == "54" || catLower == "6" || titleLower.contains("tv") || titleLower.contains("laptop") || titleLower.contains("ps5") ->
                "https://images.unsplash.com/photo-1588508065123-287b28e013da?auto=format&fit=crop&w=600&q=80"
            catLower == "143" || catLower == "491" || catLower == "7" ->
                "https://images.unsplash.com/photo-1522335789203-aabd1fc54bc9?auto=format&fit=crop&w=600&q=80"
            catLower == "174" || catLower == "8" ->
                "https://images.unsplash.com/photo-1621905251189-08b45d6a269e?auto=format&fit=crop&w=600&q=80"
            catLower == "163" || catLower == "9" ->
                "https://images.unsplash.com/photo-1486406146926-c627a92ad1ab?auto=format&fit=crop&w=600&q=80"
            catLower == "187" || catLower == "10" ->
                "https://images.unsplash.com/photo-1450778869180-41d0601e046e?auto=format&fit=crop&w=600&q=80"
            catLower == "416" || catLower == "499" || catLower == "11" ->
                "https://images.unsplash.com/photo-1593113598332-cd288d649433?auto=format&fit=crop&w=600&q=80"
            else ->
                "https://images.unsplash.com/photo-1523275335684-37898b6baf30?auto=format&fit=crop&w=600&q=80"
        }
    }
}
