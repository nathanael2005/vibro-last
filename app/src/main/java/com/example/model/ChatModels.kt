package com.example.model

data class ChatMessage(
    val sender: String,
    val content: String,
    val time: String,
    val id: String = "",
    val senderId: String = "",
    val recipientId: String = "",
    val isRead: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class Review(
    val sellerName: String,
    val reviewerName: String,
    val rating: Int,
    val comment: String,
    val timeAgo: String,
    val id: String = "",
    val sellerId: String = "",
    val authorId: String = ""
)

data class ChatThread(
    val id: String,
    val senderName: String,
    val lastMessage: String,
    val time: String,
    val messages: List<ChatMessage>,
    val productId: String = "",
    val productTitle: String = "",
    val productPrice: String = "",
    val productImage: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val otherUserId: String = "",
    val otherAvatarUrl: String = "",
    val unreadCount: Int = 0
)
