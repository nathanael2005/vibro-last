package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.NetworkManager
import com.example.SupabaseBoostRequestInsertDto
import com.example.SupabaseConversationDto
import com.example.SupabaseFavoriteInsertDto
import com.example.SupabaseMessageDto
import com.example.SupabaseReviewInsertDto
import com.example.model.AppNotification
import com.example.model.CategoryFormConfig
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.Product
import com.example.model.PromotionPlanOption
import com.example.model.RemoteCategory
import com.example.model.Review
import com.example.model.UserProfile
import com.example.model.formatDisplayPrice
import com.example.model.formatRelativeTimeFromMillis
import com.example.model.mapConditionToSupabaseEnum
import com.example.model.parseIsoTimestampMillis
import com.example.util.compressImageUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object MarketplaceRepository {
    private const val TAG = "MarketplaceRepo"

    private val formConfigCache = mutableMapOf<Int, CategoryFormConfig>()

    suspend fun fetchCategoryFormConfig(categoryId: Int): CategoryFormConfig? = withContext(Dispatchers.IO) {
        formConfigCache[categoryId]?.let { return@withContext it }
        val api = NetworkManager.supabaseApi ?: return@withContext null
        try {
            val raw = api.getCategoryFormConfig(mapOf("p_category_id" to categoryId))
            val catMap = raw["category"] as? Map<*, *> ?: return@withContext null
            val specs = NetworkManager.parseCategorySpecifications(raw["specifications"])
            val promos = (raw["promotions"] as? List<*>)?.mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                PromotionPlanOption(
                    id = m["id"]?.toString() ?: return@mapNotNull null,
                    name = m["name"]?.toString() ?: "Promo",
                    durationDays = (m["duration_days"] as? Number)?.toInt() ?: 0,
                    bumpIntervalHours = (m["bump_interval_hours"] as? Number)?.toInt(),
                    priorityWeight = (m["priority_weight"] as? Number)?.toInt() ?: 0,
                    priceEtb = (m["price_etb"] as? Number)?.toDouble() ?: 0.0
                )
            }.orEmpty()
            val config = CategoryFormConfig(
                categoryId = (catMap["id"] as? Number)?.toInt() ?: categoryId,
                name = catMap["name"]?.toString().orEmpty(),
                minPhotos = (catMap["min_photos"] as? Number)?.toInt() ?: 1,
                maxPhotos = (catMap["max_photos"] as? Number)?.toInt() ?: 12,
                titleRequired = (catMap["title_required"] as? Boolean) ?: true,
                titleTemplate = catMap["title_template"]?.toString()?.takeIf { it != "null" },
                specFields = specs,
                promotions = promos
            )
            formConfigCache[categoryId] = config
            config
        } catch (e: Exception) {
            Log.w(TAG, "fetchCategoryFormConfig failed: ${NetworkManager.getErrorMessage(e)}")
            null
        }
    }

    suspend fun fetchRecentCategories(): List<RemoteCategory> = withContext(Dispatchers.IO) {
        if (!NetworkManager.hasAuthenticatedSession) return@withContext emptyList()
        val api = NetworkManager.supabaseApi ?: return@withContext emptyList()
        try {
            val rows = NetworkManager.withAuthenticatedRetry { api.getRecentCategories() }
            rows.mapNotNull { NetworkManager.mapMapToRemoteCategory(it) }
        } catch (e: Exception) {
            Log.w(TAG, "fetchRecentCategories failed: ${NetworkManager.getErrorMessage(e)}")
            emptyList()
        }
    }

    suspend fun submitAdSdui(
        context: Context,
        editingProductId: String?,
        title: String,
        numericPrice: Double,
        negotiableMode: String,
        categoryId: Int,
        location: String,
        displayCondition: String,
        description: String,
        imagesMeta: List<Map<String, Any>>,
        specifications: Map<String, Any>,
        deliveryOptions: Map<String, Any>,
        videoUrl: String?,
        contactPhone: String?,
        promoPlanId: String,
        categories: List<RemoteCategory>
    ): Result<Product> = withContext(Dispatchers.IO) {
        val fnApi = NetworkManager.supabaseFunctionsApi
        val sessionReady = NetworkManager.ensureValidSession()
        val uid = NetworkManager.currentUserId
        if (!sessionReady || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to publish ads."))
        }

        if (fnApi != null) {
            try {
                val payload = mutableMapOf<String, Any>(
                    "category_id" to categoryId,
                    "title" to title.trim(),
                    "description" to description.trim(),
                    "price" to numericPrice,
                    "negotiable_mode" to negotiableMode,
                    "is_negotiable" to (negotiableMode != "no"),
                    "condition" to mapConditionToSupabaseEnum(displayCondition),
                    "location" to location.trim(),
                    "specifications" to specifications,
                    "delivery_options" to deliveryOptions,
                    "promo_plan_id" to promoPlanId,
                    "images" to imagesMeta
                )
                if (!editingProductId.isNullOrBlank()) payload["product_id"] = editingProductId
                if (!videoUrl.isNullOrBlank()) payload["video_url"] = videoUrl.trim()
                if (!contactPhone.isNullOrBlank()) payload["contact_phone_number"] = contactPhone.trim()

                val resp = NetworkManager.withAuthenticatedRetry { fnApi.submitAd(payload) }
                @Suppress("UNCHECKED_CAST")
                val prodMap = resp["product"] as? Map<String, Any?>
                    ?: return@withContext Result.failure(Exception("Server did not return product."))
                val parentMap = categories.associate { it.id to it.parentId }
                val nameMap = categories.associate { it.id to it.name }
                val prod = NetworkManager.mapMapToProduct(prodMap, parentMap, nameMap)
                    .copy(sellerName = "You", sellerId = uid)
                NetworkManager.syncErrorMessage = null
                return@withContext Result.success(prod)
            } catch (e: Exception) {
                Log.w(TAG, "submit-ad Edge Function failed, falling back to direct REST: ${NetworkManager.getErrorMessage(e)}")
            }
        }

        val urls = imagesMeta.mapNotNull { it["full_url"]?.toString() }
        if (editingProductId != null) {
            return@withContext updateProductFromEditor(
                context = context,
                productId = editingProductId,
                title = title,
                numericPrice = numericPrice,
                isNegotiable = negotiableMode != "no",
                categoryId = categoryId,
                location = location,
                displayCondition = displayCondition,
                description = description,
                imageInputs = urls,
                specifications = specifications,
                contactPhone = contactPhone,
                categories = categories
            )
        }
        return@withContext publishAd(
            context = context,
            title = title,
            numericPrice = numericPrice,
            isNegotiable = negotiableMode != "no",
            categoryId = categoryId,
            location = location,
            displayCondition = displayCondition,
            description = description,
            imageInputs = urls,
            specifications = specifications,
            contactPhone = contactPhone,
            categories = categories
        )
    }

    suspend fun fetchCategories(): List<RemoteCategory> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext emptyList()
        try {
            val rows = api.getCategories()
            rows.mapNotNull { NetworkManager.mapMapToRemoteCategory(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch categories: ${NetworkManager.getErrorMessage(e)}")
            emptyList()
        }
    }

    suspend fun fetchPublicAndMyProducts(
        categories: List<RemoteCategory>,
        limit: Int = 60,
        offset: Int = 0
    ): Result<List<Product>> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))

        val parentMap = categories.associate { it.id to it.parentId }
        val nameMap = categories.associate { it.id to it.name }

        try {
            NetworkManager.ensureValidSession()
            val activeRows = try {
                api.getProducts(statusFilter = "eq.active", limit = limit, offset = offset)
            } catch (e: Exception) {
                Log.w(TAG, "Embedded product query failed, retrying flat select: ${NetworkManager.getErrorMessage(e)}")
                api.getProducts(select = "*", statusFilter = "eq.active", limit = limit, offset = offset)
            }

            val myRows = if (NetworkManager.hasAuthenticatedSession) {
                try {
                    api.getProductsByUser(userIdFilter = "eq.${NetworkManager.currentUserId}")
                } catch (_: Exception) {
                    emptyList()
                }
            } else emptyList()

            val merged = (myRows + activeRows)
                .map { NetworkManager.mapMapToProduct(it, parentMap, nameMap) }
                .distinctBy { it.id }

            NetworkManager.syncErrorMessage = null
            NetworkManager.syncItemCount = merged.size
            NetworkManager.lastSyncMillis = System.currentTimeMillis()
            Result.success(merged)
        } catch (e: Exception) {
            val msg = NetworkManager.getErrorMessage(e)
            NetworkManager.syncErrorMessage = msg
            Log.e(TAG, "fetchPublicAndMyProducts failed: $msg", e)
            Result.failure(Exception(msg))
        }
    }

    suspend fun publishAd(
        context: Context,
        title: String,
        numericPrice: Double,
        isNegotiable: Boolean,
        categoryId: Int,
        location: String,
        displayCondition: String,
        description: String,
        imageInputs: List<String>,
        specifications: Map<String, Any>,
        contactPhone: String?,
        categories: List<RemoteCategory>
    ): Result<Product> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))

        val sessionReady = NetworkManager.ensureValidSession()
        val uid = NetworkManager.currentUserId
        if (!sessionReady || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to publish ads publicly."))
        }

        // Upload any local content:// or file:// URIs before inserting
        val finalRemoteUrls = mutableListOf<String>()
        for (item in imageInputs) {
            val trimmed = item.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                finalRemoteUrls.add(trimmed)
            } else if (trimmed.startsWith("content://") || trimmed.startsWith("file://")) {
                val bytes = compressImageUri(context, Uri.parse(trimmed))
                    ?: return@withContext Result.failure(Exception("Could not read selected image from device."))
                val uploaded = NetworkManager.uploadAdImage(bytes)
                    ?: return@withContext Result.failure(Exception("Photo upload failed. Check your internet connection and retry."))
                finalRemoteUrls.add(uploaded)
            }
        }

        val payload = NetworkManager.buildSupabaseProductPayload(
            userId = uid,
            title = title,
            numericPrice = numericPrice,
            isNegotiable = isNegotiable,
            categoryId = categoryId,
            location = location,
            displayCondition = displayCondition,
            description = description,
            imageUrls = finalRemoteUrls,
            specifications = specifications,
            contactPhone = contactPhone,
            status = "active",
            boostLevel = 0
        )

        return@withContext try {
            val inserted = NetworkManager.withAuthenticatedRetry {
                api.insertProduct(payload)
            }
            val row = inserted.firstOrNull()
                ?: return@withContext Result.failure(Exception("Server did not return the created listing."))
            val parentMap = categories.associate { it.id to it.parentId }
            val nameMap = categories.associate { it.id to it.name }
            val prod = NetworkManager.mapMapToProduct(row, parentMap, nameMap)
                .copy(sellerName = "You", sellerId = uid)
            NetworkManager.syncErrorMessage = null
            Result.success(prod)
        } catch (e: Exception) {
            val msg = NetworkManager.getErrorMessage(e)
            NetworkManager.syncErrorMessage = msg
            Log.e(TAG, "publishAd failed: $msg", e)
            Result.failure(Exception(msg))
        }
    }

    suspend fun updateProduct(
        productId: String,
        updates: Map<String, Any>,
        categories: List<RemoteCategory>
    ): Result<Product?> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        return@withContext try {
            val rows = NetworkManager.withAuthenticatedRetry {
                api.updateProduct(idQuery = "eq.$productId", product = updates)
            }
            val parentMap = categories.associate { it.id to it.parentId }
            val nameMap = categories.associate { it.id to it.name }
            val updated = rows.firstOrNull()?.let { NetworkManager.mapMapToProduct(it, parentMap, nameMap) }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }

    suspend fun updateProductFromEditor(
        context: Context,
        productId: String,
        title: String,
        numericPrice: Double,
        isNegotiable: Boolean,
        categoryId: Int,
        location: String,
        displayCondition: String,
        description: String,
        imageInputs: List<String>,
        specifications: Map<String, Any>,
        contactPhone: String?,
        categories: List<RemoteCategory>
    ): Result<Product> = withContext(Dispatchers.IO) {
        val finalRemoteUrls = mutableListOf<String>()
        for (item in imageInputs) {
            val trimmed = item.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                finalRemoteUrls.add(trimmed)
            } else if (trimmed.startsWith("content://") || trimmed.startsWith("file://")) {
                val bytes = compressImageUri(context, Uri.parse(trimmed))
                    ?: return@withContext Result.failure(Exception("Could not read selected image."))
                val uploaded = NetworkManager.uploadAdImage(bytes)
                    ?: return@withContext Result.failure(Exception("Photo upload failed. Please retry."))
                finalRemoteUrls.add(uploaded)
            }
        }
        val updates = mutableMapOf<String, Any>(
            "title" to title.trim(),
            "price" to numericPrice,
            "is_negotiable" to isNegotiable,
            "category_id" to categoryId,
            "location" to location.trim(),
            "condition" to mapConditionToSupabaseEnum(displayCondition),
            "description" to description.trim(),
            "image_urls" to finalRemoteUrls,
            "specifications" to specifications
        )
        if (!contactPhone.isNullOrBlank()) {
            updates["contact_phone_number"] = contactPhone.trim()
        }
        val res = updateProduct(productId, updates, categories)
        res.fold(
            onSuccess = { p ->
                if (p != null) Result.success(p.copy(sellerName = "You"))
                else Result.failure(Exception("Updated listing not returned by server."))
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun deleteProduct(productId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        return@withContext try {
            NetworkManager.withAuthenticatedRetry {
                api.deleteProduct("eq.$productId")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }

    suspend fun incrementViewCount(product: Product) = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext
        if (product.sellerId == NetworkManager.currentUserId && NetworkManager.currentUserId.isNotBlank()) return@withContext
        try {
            api.updateProduct(
                idQuery = "eq.${product.id}",
                product = mapOf("view_count" to (product.viewCount + 1))
            )
        } catch (_: Exception) {
        }
    }

    // --- Favorites ---
    suspend fun fetchFavoriteProductIds(): Set<String> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext emptySet()
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) return@withContext emptySet()
        try {
            val rows = NetworkManager.withAuthenticatedRetry {
                api.getFavorites(userIdFilter = "eq.$uid")
            }
            rows.mapNotNull { it["product_id"]?.toString() }.toSet()
        } catch (e: Exception) {
            Log.w(TAG, "fetchFavoriteProductIds failed: ${NetworkManager.getErrorMessage(e)}")
            emptySet()
        }
    }

    suspend fun setFavorite(productId: String, isFavorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext false
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) return@withContext false
        return@withContext try {
            NetworkManager.withAuthenticatedRetry {
                if (isFavorite) {
                    api.insertFavorite(SupabaseFavoriteInsertDto(userId = uid, productId = productId))
                } else {
                    api.deleteFavorite(userIdFilter = "eq.$uid", productIdFilter = "eq.$productId")
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "setFavorite failed: ${NetworkManager.getErrorMessage(e)}")
            false
        }
    }

    // --- Conversations & Messages ---
    suspend fun fetchConversationsAndMessages(products: List<Product>): List<ChatThread> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext emptyList()
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) return@withContext emptyList()

        try {
            val convs = NetworkManager.withAuthenticatedRetry {
                api.getConversations(participantOr = "(buyer_id.eq.$uid,seller_id.eq.$uid)")
            }
            if (convs.isEmpty()) return@withContext emptyList()

            val msgs = NetworkManager.withAuthenticatedRetry {
                api.getMessages(participantOr = "(sender_id.eq.$uid,recipient_id.eq.$uid)")
            }

            val otherIds = convs.map { if (it.buyerId == uid) it.sellerId else it.buyerId }.distinct()
            val profileMap = mutableMapOf<String, UserProfile>()
            if (otherIds.isNotEmpty()) {
                try {
                    val inFilter = "in.(${otherIds.joinToString(",")})"
                    val profRows = api.getProfiles(idFilter = inFilter, limit = otherIds.size + 5)
                    profRows.forEach {
                        val p = NetworkManager.mapMapToUserProfile(it)
                        if (p.id.isNotBlank()) profileMap[p.id] = p
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed fetching conversation profiles: ${e.message}")
                }
            }

            val productById = products.associateBy { it.id }

            convs.mapNotNull { conv ->
                val cid = conv.id ?: return@mapNotNull null
                val otherId = if (conv.buyerId == uid) conv.sellerId else conv.buyerId
                val otherProfile = profileMap[otherId]
                val prod = productById[conv.productId]
                val otherName = otherProfile?.storeName?.takeIf { it.isNotBlank() }
                    ?: otherProfile?.name?.takeIf { it.isNotBlank() }
                    ?: prod?.sellerName?.takeIf { it != "You" && it.isNotBlank() }
                    ?: "Marketplace User"

                val convMsgs = msgs.filter { it.conversationId == cid }.map { m ->
                    val isMine = m.senderId == uid
                    val millis = parseIsoTimestampMillis(m.createdAt) ?: System.currentTimeMillis()
                    ChatMessage(
                        id = m.id.orEmpty(),
                        senderId = m.senderId,
                        recipientId = m.recipientId.orEmpty(),
                        sender = if (isMine) "You" else otherName,
                        content = m.content,
                        time = formatRelativeTimeFromMillis(millis),
                        isRead = m.isRead ?: false,
                        createdAtMillis = millis
                    )
                }

                val unread = convMsgs.count { it.senderId != uid && !it.isRead }
                val lastMillis = parseIsoTimestampMillis(conv.lastMessageAt)
                    ?: convMsgs.lastOrNull()?.createdAtMillis
                    ?: parseIsoTimestampMillis(conv.createdAt)
                    ?: System.currentTimeMillis()

                ChatThread(
                    id = cid,
                    productId = conv.productId,
                    productTitle = prod?.title ?: "Listing Inquiry",
                    productPrice = prod?.price ?: "",
                    productImage = prod?.imageUrl ?: "",
                    buyerId = conv.buyerId,
                    sellerId = conv.sellerId,
                    otherUserId = otherId,
                    senderName = otherName,
                    otherAvatarUrl = otherProfile?.profileImageUrl.orEmpty(),
                    lastMessage = conv.lastMessage ?: convMsgs.lastOrNull()?.content ?: "Started conversation",
                    time = formatRelativeTimeFromMillis(lastMillis),
                    unreadCount = unread,
                    messages = convMsgs
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetchConversationsAndMessages failed: ${NetworkManager.getErrorMessage(e)}")
            emptyList()
        }
    }

    suspend fun startOrSendProductMessage(
        product: Product,
        messageText: String
    ): Result<ChatThread> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to chat."))
        }
        val sellerId = product.sellerId
        if (sellerId.isBlank()) {
            return@withContext Result.failure(Exception("Seller account is unavailable for this listing."))
        }
        if (sellerId == uid) {
            return@withContext Result.failure(Exception("You cannot message your own listing."))
        }

        return@withContext try {
            val existing = NetworkManager.withAuthenticatedRetry {
                api.getConversations(
                    productIdFilter = "eq.${product.id}",
                    buyerIdFilter = "eq.$uid",
                    sellerIdFilter = "eq.$sellerId"
                )
            }.firstOrNull()

            val conv = existing ?: NetworkManager.withAuthenticatedRetry {
                api.insertConversation(
                    SupabaseConversationDto(
                        productId = product.id,
                        buyerId = uid,
                        sellerId = sellerId,
                        lastMessage = messageText,
                        lastMessageAt = java.time.Instant.now().toString()
                    )
                )
            }.firstOrNull() ?: throw Exception("Could not start conversation. Please try again.")

            val convId = conv.id ?: throw Exception("Could not start conversation. Please try again.")
            val msgRows = NetworkManager.withAuthenticatedRetry {
                api.insertMessage(
                    SupabaseMessageDto(
                        conversationId = convId,
                        senderId = uid,
                        recipientId = sellerId,
                        content = messageText,
                        isRead = false
                    )
                )
            }

            NetworkManager.withAuthenticatedRetry {
                api.updateConversation(
                    idFilter = "eq.$convId",
                    updates = mapOf(
                        "last_message" to messageText,
                        "last_message_at" to java.time.Instant.now().toString()
                    )
                )
            }

            val insertedMsg = msgRows.firstOrNull()
            val chatMsg = ChatMessage(
                id = insertedMsg?.id.orEmpty(),
                senderId = uid,
                recipientId = sellerId,
                sender = "You",
                content = messageText,
                time = "Just now",
                isRead = false
            )
            Result.success(
                ChatThread(
                    id = convId,
                    productId = product.id,
                    productTitle = product.title,
                    productPrice = product.price,
                    productImage = product.imageUrl,
                    buyerId = uid,
                    sellerId = sellerId,
                    otherUserId = sellerId,
                    senderName = product.sellerName,
                    otherAvatarUrl = product.sellerAvatarUrl,
                    lastMessage = messageText,
                    time = "Just now",
                    unreadCount = 0,
                    messages = listOf(chatMsg)
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }

    suspend fun sendMessageInThread(thread: ChatThread, messageText: String): Result<ChatMessage> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to send messages."))
        }
        val recipientId = thread.otherUserId.ifBlank {
            if (thread.buyerId == uid) thread.sellerId else thread.buyerId
        }
        return@withContext try {
            val rows = NetworkManager.withAuthenticatedRetry {
                api.insertMessage(
                    SupabaseMessageDto(
                        conversationId = thread.id,
                        senderId = uid,
                        recipientId = recipientId.ifBlank { null },
                        content = messageText,
                        isRead = false
                    )
                )
            }
            NetworkManager.withAuthenticatedRetry {
                api.updateConversation(
                    idFilter = "eq.${thread.id}",
                    updates = mapOf(
                        "last_message" to messageText,
                        "last_message_at" to java.time.Instant.now().toString()
                    )
                )
            }
            val inserted = rows.firstOrNull()
            Result.success(
                ChatMessage(
                    id = inserted?.id.orEmpty(),
                    senderId = uid,
                    recipientId = recipientId,
                    sender = "You",
                    content = messageText,
                    time = "Just now",
                    isRead = false
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }

    suspend fun markConversationRead(conversationId: String) = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext
        val uid = NetworkManager.currentUserId
        if (uid.isBlank()) return@withContext
        try {
            NetworkManager.withAuthenticatedRetry {
                api.markMessagesRead(
                    conversationIdFilter = "eq.$conversationId",
                    recipientIdFilter = "eq.$uid"
                )
            }
        } catch (_: Exception) {
        }
    }

    // --- Reviews & Profiles ---
    suspend fun fetchSellerProfile(sellerId: String): UserProfile? = withContext(Dispatchers.IO) {
        if (sellerId.isBlank()) return@withContext null
        NetworkManager.fetchUserProfile(sellerId)
    }

    suspend fun fetchReviewsForSeller(sellerId: String? = null): List<Review> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext emptyList()
        try {
            val rows = api.getReviews(sellerIdFilter = sellerId?.takeIf { it.isNotBlank() }?.let { "eq.$it" })
            val userIds = rows.flatMap {
                listOfNotNull(it["seller_id"]?.toString(), it["author_id"]?.toString())
            }.distinct()
            val nameMap = mutableMapOf<String, String>()
            if (userIds.isNotEmpty()) {
                try {
                    val profiles = api.getProfiles(idFilter = "in.(${userIds.joinToString(",")})", limit = userIds.size + 2)
                    profiles.forEach {
                        val p = NetworkManager.mapMapToUserProfile(it)
                        if (p.id.isNotBlank()) nameMap[p.id] = p.name
                    }
                } catch (_: Exception) {
                }
            }
            rows.map { NetworkManager.mapMapToReview(it, nameMap) }
        } catch (e: Exception) {
            Log.w(TAG, "fetchReviewsForSeller failed: ${NetworkManager.getErrorMessage(e)}")
            emptyList()
        }
    }

    suspend fun submitReview(sellerId: String, rating: Int, comment: String): Result<Review> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to submit a review."))
        }
        if (uid == sellerId) {
            return@withContext Result.failure(Exception("You cannot review your own profile."))
        }
        return@withContext try {
            val rows = NetworkManager.withAuthenticatedRetry {
                api.insertReview(
                    SupabaseReviewInsertDto(
                        sellerId = sellerId,
                        authorId = uid,
                        rating = rating.coerceIn(1, 5),
                        comment = comment.trim()
                    )
                )
            }
            val row = rows.firstOrNull() ?: throw Exception("Review not saved.")
            Result.success(
                Review(
                    id = row["id"]?.toString().orEmpty(),
                    sellerId = sellerId,
                    authorId = uid,
                    sellerName = "",
                    reviewerName = "You",
                    rating = rating.coerceIn(1, 5),
                    comment = comment.trim(),
                    timeAgo = "Just now"
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }

    // --- Notifications ---
    suspend fun fetchNotifications(): List<AppNotification> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext emptyList()
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) return@withContext emptyList()
        return@withContext try {
            val rows = NetworkManager.withAuthenticatedRetry {
                api.getNotifications(userIdFilter = "eq.$uid")
            }
            rows.map { NetworkManager.mapMapToNotification(it) }
        } catch (e: Exception) {
            Log.w(TAG, "fetchNotifications failed: ${NetworkManager.getErrorMessage(e)}")
            emptyList()
        }
    }

    suspend fun markNotificationRead(id: String) = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext
        try {
            NetworkManager.withAuthenticatedRetry { api.markNotificationRead(idFilter = "eq.$id") }
        } catch (_: Exception) {
        }
    }

    suspend fun markAllNotificationsRead() = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi ?: return@withContext
        val uid = NetworkManager.currentUserId
        if (uid.isBlank()) return@withContext
        try {
            NetworkManager.withAuthenticatedRetry { api.markAllNotificationsRead(userIdFilter = "eq.$uid") }
        } catch (_: Exception) {
        }
    }

    // --- Boost Requests ---
    suspend fun submitBoostRequest(
        productId: String,
        packageName: String,
        priceEtb: Double,
        durationDays: Int,
        paymentMethod: String,
        transactionId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val api = NetworkManager.supabaseApi
            ?: return@withContext Result.failure(Exception("Service is temporarily unavailable. Please try again."))
        val uid = NetworkManager.currentUserId
        if (!NetworkManager.hasAuthenticatedSession || uid.isBlank()) {
            return@withContext Result.failure(Exception("Please sign in to boost a listing."))
        }
        return@withContext try {
            NetworkManager.withAuthenticatedRetry {
                api.insertBoostRequest(
                    SupabaseBoostRequestInsertDto(
                        productId = productId,
                        userId = uid,
                        boostPackage = packageName,
                        price = priceEtb,
                        transactionId = transactionId.trim(),
                        paymentMethod = paymentMethod,
                        durationDays = durationDays
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(NetworkManager.getErrorMessage(e)))
        }
    }
}
