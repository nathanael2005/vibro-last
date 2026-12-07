package com.example.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class Product(
    val id: String,
    val title: String,
    val price: String,
    val imageUrl: String,
    val location: String,
    val condition: String,
    val description: String,
    val categoryId: String,
    val sellerName: String = "Verified Seller",
    val isPromoted: Boolean = false,
    val timeAgo: String = "Just now",
    val createdAt: Long = System.currentTimeMillis(),
    // Extended Supabase fields (with safe defaults for local/mock compatibility)
    val imageUrls: List<String> = emptyList(),
    val numericPrice: Double? = null,
    val isNegotiable: Boolean = false,
    val sellerId: String = "",
    val sellerAvatarUrl: String = "",
    val sellerVerified: Boolean = false,
    val sellerRating: Double? = null,
    val sellerReviewCount: Int = 0,
    val contactPhone: String = "",
    val categoryName: String = "",
    val parentCategoryId: String = "",
    val specifications: Map<String, String> = emptyMap(),
    val status: String = "active",
    val boostLevel: Int = 0,
    val viewCount: Int = 0,
    val isLocalOnly: Boolean = false,
    val negotiableMode: String = "not_sure",
    val videoUrl: String = "",
    val deliveryNote: String = "",
    val rejectionReason: String = "",
    val coverThumbKey: String = "",
    val coverBlurhash: String = ""
)

data class PromotionPlanOption(
    val id: String,
    val name: String,
    val durationDays: Int,
    val bumpIntervalHours: Int? = null,
    val priorityWeight: Int = 0,
    val priceEtb: Double = 0.0
)

data class CategoryFormConfig(
    val categoryId: Int,
    val name: String,
    val minPhotos: Int = 1,
    val maxPhotos: Int = 12,
    val titleRequired: Boolean = true,
    val titleTemplate: String? = null,
    val specFields: List<SpecFieldSchema> = emptyList(),
    val promotions: List<PromotionPlanOption> = emptyList()
)

enum class SpecFieldType { SELECT, NUMBER, TEXT, BOOLEAN, MULTI_SELECT }

data class SpecFieldSchema(
    val key: String,
    val label: String,
    val type: SpecFieldType,
    val options: List<String> = emptyList()
)

data class RemoteCategory(
    val id: Int,
    val parentId: Int?,
    val name: String,
    val specFields: List<SpecFieldSchema> = emptyList()
)

data class UserProfile(
    val id: String,
    val name: String,
    val email: String = "",
    val phoneNumber: String = "",
    val location: String = "",
    val bio: String = "",
    val storeName: String = "",
    val profileImageUrl: String = "",
    val isVerified: Boolean = false,
    val rating: Double? = null,
    val reviewCount: Int = 0,
    val memberSince: String = ""
)

data class AppNotification(
    val id: String,
    val title: String,
    val body: String,
    val type: String = "info",
    val link: String? = null,
    val isRead: Boolean = false,
    val createdAt: String = ""
)

fun mapConditionToSupabaseEnum(displayCondition: String): String {
    val lower = displayCondition.lowercase(Locale.getDefault()).trim()
    return when {
        lower == "new" || lower.contains("brand new") || lower.contains("newly") -> "new"
        lower == "used" || lower.contains("used") || lower.contains("refurbished") || lower.contains("parts") -> "used"
        else -> "not_specified"
    }
}

fun mapSupabaseConditionToDisplay(raw: String?): String {
    return when (raw?.lowercase(Locale.getDefault())?.trim()) {
        "new" -> "Brand New"
        "used" -> "Used"
        "not_specified", null, "" -> "Not Specified"
        else -> raw
    }
}

fun parseIsoTimestampMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss.SSSSSSX",
        "yyyy-MM-dd HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        try {
            val sdf = SimpleDateFormat(pattern, Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            val parsed = sdf.parse(iso.trim())
            if (parsed != null) return parsed.time
        } catch (_: Exception) {
        }
    }
    return null
}

fun formatRelativeTimeFromMillis(createdAtMillis: Long, fallback: String = "Just now"): String {
    if (createdAtMillis <= 0L) return fallback
    val diffMs = System.currentTimeMillis() - createdAtMillis
    if (diffMs < 0) return fallback
    val diffSec = diffMs / 1000
    if (diffSec < 60) return "Just now"
    val diffMin = diffSec / 60
    if (diffMin < 60) return "$diffMin ${if (diffMin == 1L) "min" else "mins"} ago"
    val diffHours = diffMin / 60
    if (diffHours < 24) return "$diffHours ${if (diffHours == 1L) "hour" else "hours"} ago"
    val diffDays = diffHours / 24
    if (diffDays < 30) return "$diffDays ${if (diffDays == 1L) "day" else "days"} ago"
    val diffMonths = diffDays / 30
    return "$diffMonths ${if (diffMonths == 1L) "mo" else "mos"} ago"
}

fun getRelativeTime(product: Product): String {
    return formatRelativeTimeFromMillis(product.createdAt, product.timeAgo)
}

fun formatDisplayPrice(price: String): String {
    val trimmed = price.trim()
    if (trimmed.isBlank()) return "Contact for price"
    if (trimmed.equals("Negotiable", ignoreCase = true)) return "Negotiable"
    if (trimmed.startsWith("ETB") || trimmed.startsWith("Br ") || trimmed.startsWith("$")) return trimmed
    val num = trimmed.replace("[^\\d.]".toRegex(), "").toDoubleOrNull()
    return if (num != null) {
        if (num == 0.0) return "Negotiable / Free"
        if (num % 1.0 == 0.0) {
            String.format(Locale.US, "ETB %,d", num.toLong())
        } else {
            String.format(Locale.US, "ETB %,.2f", num)
        }
    } else {
        "ETB $trimmed"
    }
}

fun parseNumericPrice(price: String): Double {
    val cleaned = price.replace("[^\\d.]".toRegex(), "")
    return cleaned.toDoubleOrNull() ?: 0.0
}

data class Category(
    val id: String,
    val name: String,
    val icon: ImageVector,
    val bgColor: Color,
    val iconColor: Color
)

fun categoryStyleForName(id: String, name: String): Category {
    val lower = name.lowercase(Locale.getDefault())
    return when {
        id == "1" || lower.contains("vehicle") || lower.contains("car") ->
            Category(id, name, Icons.Default.DirectionsCar, Color(0xFFFEF3C7), Color(0xFFD97706))
        id == "55" || id == "2" || lower.contains("phone") || lower.contains("tablet") ->
            Category(id, name, Icons.Default.Smartphone, Color(0xFFDBEAFE), Color(0xFF2563EB))
        id == "36" || id == "3" || lower.contains("property") || lower.contains("real") ->
            Category(id, name, Icons.Default.Apartment, Color(0xFFF3E8FF), Color(0xFF9333EA))
        id == "120" || id == "4" || lower.contains("fashion") || lower.contains("cloth") ->
            Category(id, name, Icons.Default.ShoppingBag, Color(0xFFFFE4E6), Color(0xFFE11D48))
        id == "87" || id == "469" || id == "5" || lower.contains("furniture") || lower.contains("home") ->
            Category(id, name, Icons.Default.Chair, Color(0xFFD1FAE5), Color(0xFF059669))
        id == "54" || id == "6" || lower.contains("electronic") ->
            Category(id, name, Icons.Default.Devices, Color(0xFFE0F2FE), Color(0xFF0369A1))
        id == "143" || id == "491" || id == "7" || lower.contains("health") || lower.contains("beauty") ->
            Category(id, name, Icons.Default.AutoAwesome, Color(0xFFFCE7F3), Color(0xFFBE185D))
        id == "174" || id == "8" || lower.contains("service") ->
            Category(id, name, Icons.Default.Handyman, Color(0xFFE0E7FF), Color(0xFF4F46E5))
        id == "163" || id == "9" || lower.contains("job") ->
            Category(id, name, Icons.Default.BusinessCenter, Color(0xFFFFEDD5), Color(0xFFEA580C))
        id == "187" || id == "10" || lower.contains("pet") || lower.contains("animal") ->
            Category(id, name, Icons.Default.Pets, Color(0xFFCCFBF1), Color(0xFF0D9488))
        id == "416" || id == "499" || id == "11" || lower.contains("agricultur") || lower.contains("food") ->
            Category(id, name, Icons.Default.Agriculture, Color(0xFFECFCCB), Color(0xFF65A30D))
        lower.contains("sport") || lower.contains("leisure") ->
            Category(id, name, Icons.Default.SportsSoccer, Color(0xFFE0F2FE), Color(0xFF0284C7))
        lower.contains("bab") || lower.contains("kid") ->
            Category(id, name, Icons.Default.ChildCare, Color(0xFFFCE7F3), Color(0xFFDB2777))
        lower.contains("construction") || lower.contains("repair") ->
            Category(id, name, Icons.Default.Construction, Color(0xFFFEF3C7), Color(0xFFB45309))
        lower.contains("business") || lower.contains("industrial") || lower.contains("commercial") ->
            Category(id, name, Icons.Default.Factory, Color(0xFFE2E8F0), Color(0xFF475569))
        else ->
            Category(id, name, Icons.Default.Category, Color(0xFFE0E7FF), Color(0xFF4F46E5))
    }
}

val mockCategories = listOf(
    Category("1", "Vehicles", Icons.Default.DirectionsCar, Color(0xFFFEF3C7), Color(0xFFD97706)),
    Category("55", "Phones & Tablets", Icons.Default.Smartphone, Color(0xFFDBEAFE), Color(0xFF2563EB)),
    Category("36", "Property", Icons.Default.Apartment, Color(0xFFF3E8FF), Color(0xFF9333EA)),
    Category("120", "Fashion", Icons.Default.ShoppingBag, Color(0xFFFFE4E6), Color(0xFFE11D48)),
    Category("87", "Home & Furniture", Icons.Default.Chair, Color(0xFFD1FAE5), Color(0xFF059669)),
    Category("54", "Electronics", Icons.Default.Devices, Color(0xFFE0F2FE), Color(0xFF0369A1)),
    Category("143", "Health & Beauty", Icons.Default.AutoAwesome, Color(0xFFFCE7F3), Color(0xFFBE185D)),
    Category("174", "Services", Icons.Default.Handyman, Color(0xFFE0E7FF), Color(0xFF4F46E5)),
    Category("163", "Jobs", Icons.Default.BusinessCenter, Color(0xFFFFEDD5), Color(0xFFEA580C)),
    Category("187", "Pets", Icons.Default.Pets, Color(0xFFCCFBF1), Color(0xFF0D9488)),
    Category("416", "Agriculture & Food", Icons.Default.Agriculture, Color(0xFFECFCCB), Color(0xFF65A30D))
)

val mockProducts = mutableListOf<Product>()
