package com.example

import com.example.model.SpecFieldType
import com.example.model.mapConditionToSupabaseEnum
import com.example.model.mapSupabaseConditionToDisplay
import com.example.model.parseNumericPrice
import com.example.util.resolveMediaKeyToUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseMappingUnitTest {

    @Test
    fun `condition maps to exact supabase enum values`() {
        assertEquals("new", mapConditionToSupabaseEnum("Brand New"))
        assertEquals("new", mapConditionToSupabaseEnum("Brand New (Unopened)"))
        assertEquals("used", mapConditionToSupabaseEnum("Used - Like New"))
        assertEquals("used", mapConditionToSupabaseEnum("Used - Good"))
        assertEquals("not_specified", mapConditionToSupabaseEnum("Not Specified"))
    }

    @Test
    fun `supabase condition maps back to display labels`() {
        assertEquals("Brand New", mapSupabaseConditionToDisplay("new"))
        assertEquals("Used", mapSupabaseConditionToDisplay("used"))
        assertEquals("Not Specified", mapSupabaseConditionToDisplay("not_specified"))
    }

    @Test
    fun `buildSupabaseProductPayload matches products table schema`() {
        val payload = NetworkManager.buildSupabaseProductPayload(
            userId = "14c25c67-6e65-4247-b4ff-4147ad51ad6a",
            title = "Toyota Camry 2018",
            numericPrice = 2500000.0,
            isNegotiable = true,
            categoryId = 2,
            location = "Addis Ababa, Bole",
            displayCondition = "Used - Good",
            description = "Clean vehicle",
            imageUrls = listOf("https://ik.imagekit.io/vibro/car.jpg", "content://invalid/local"),
            specifications = mapOf("make" to "Toyota", "year" to "2018"),
            contactPhone = "+251911000111"
        )

        assertEquals("14c25c67-6e65-4247-b4ff-4147ad51ad6a", payload["user_id"])
        assertEquals(2500000.0, payload["price"])
        assertEquals(true, payload["is_negotiable"])
        assertEquals(2, payload["category_id"])
        assertEquals("used", payload["condition"])
        assertEquals("active", payload["status"])
        assertEquals(listOf("https://ik.imagekit.io/vibro/car.jpg"), payload["image_urls"])
        assertEquals("+251911000111", payload["contact_phone_number"])
    }

    @Test
    fun `parseCategorySpecifications parses both supabase formats`() {
        val raw = mapOf(
            "fuel" to listOf("Petrol", "Diesel"),
            "year" to "number",
            "features" to listOf("AC", "ABS"),
            "driver" to mapOf("type" to "boolean", "label" to "Driver Included"),
            "type" to mapOf("type" to "select", "label" to "Body Type", "options" to listOf("Sedan", "SUV"))
        )

        val parsed = NetworkManager.parseCategorySpecifications(raw)
        val byKey = parsed.associateBy { it.key }

        assertEquals(SpecFieldType.SELECT, byKey["fuel"]?.type)
        assertEquals(SpecFieldType.NUMBER, byKey["year"]?.type)
        assertEquals(SpecFieldType.MULTI_SELECT, byKey["features"]?.type)
        assertEquals(SpecFieldType.BOOLEAN, byKey["driver"]?.type)
        assertEquals("Driver Included", byKey["driver"]?.label)
        assertEquals(SpecFieldType.SELECT, byKey["type"]?.type)
        assertEquals(listOf("Sedan", "SUV"), byKey["type"]?.options)
    }

    @Test
    fun `mapMapToProduct parses jsonb image_urls and nested profile`() {
        val row = mapOf(
            "id" to "1922f20f-7ed6-4e91-bdc1-9872bd5898d6",
            "title" to "Test Laptop",
            "price" to 45000.0,
            "is_negotiable" to true,
            "category_id" to 54,
            "condition" to "used",
            "status" to "active",
            "user_id" to "user-123",
            "location" to "Addis Ababa",
            "image_urls" to listOf("https://ik.imagekit.io/vibro/a.jpg", "https://ik.imagekit.io/vibro/b.jpg"),
            "specifications" to mapOf("brand" to "Asus"),
            "profiles" to mapOf("name" to "Nathanael", "is_verified" to true, "phone_number" to "+251900112233"),
            "categories" to mapOf("id" to 54, "name" to "Electronics")
        )

        val prod = NetworkManager.mapMapToProduct(row)
        assertEquals("1922f20f-7ed6-4e91-bdc1-9872bd5898d6", prod.id)
        assertEquals("https://ik.imagekit.io/vibro/a.jpg", prod.imageUrl)
        assertEquals(2, prod.imageUrls.size)
        assertEquals("Used", prod.condition)
        assertEquals("Nathanael", prod.sellerName)
        assertTrue(prod.sellerVerified)
        assertEquals("+251900112233", prod.contactPhone)
        assertEquals("Electronics", prod.categoryName)
        assertEquals("Asus", prod.specifications["brand"])
        assertEquals(45000.0, parseNumericPrice(prod.price), 0.1)
    }

    @Test
    fun `resolveMediaKeyToUrl resolves r2 sb and absolute urls`() {
        val supa = "https://ymjlffqyaspdbtukssah.supabase.co"
        val r2 = "https://cdn.vibro.et"

        assertEquals(
            "https://cdn.vibro.et/ads/u1/img_thumb.webp",
            resolveMediaKeyToUrl("r2/ads/u1/img_thumb.webp", supa, r2)
        )
        assertEquals(
            "https://ymjlffqyaspdbtukssah.supabase.co/storage/v1/object/public/products/u1/img_thumb.webp",
            resolveMediaKeyToUrl("sb/products/u1/img_thumb.webp", supa, r2)
        )
        assertEquals(
            "https://ymjlffqyaspdbtukssah.supabase.co/storage/v1/object/public/products/ads/raw.webp",
            resolveMediaKeyToUrl("ads/raw.webp", supa, r2)
        )
        assertEquals(
            "https://example.com/photo.jpg",
            resolveMediaKeyToUrl("https://example.com/photo.jpg", supa, r2)
        )
    }

    @Test
    fun `mapMapToProduct maps sdui fields videoUrl negotiableMode deliveryNote rejectionReason`() {
        val row = mapOf(
            "id" to "prod-sdui-1",
            "title" to "MacBook Pro M3",
            "price" to 120000.0,
            "is_negotiable" to false,
            "negotiable_mode" to "not_sure",
            "category_id" to 54,
            "condition" to "new",
            "status" to "pending_review",
            "user_id" to "user-123",
            "location" to "Addis Ababa, Bole",
            "video_url" to "https://youtu.be/dQw4w9WgXcQ",
            "delivery_options" to mapOf("enabled" to true, "note" to "Same day in Addis"),
            "rejection_reason" to "Blurry cover photo",
            "cover_thumb_key" to "sb/products/user-123/cover_thumb.webp",
            "cover_blurhash" to "0123456789abcdef",
            "image_urls" to listOf("sb/products/user-123/cover_full.webp")
        )

        val prod = NetworkManager.mapMapToProduct(row)
        assertEquals("not_sure", prod.negotiableMode)
        assertEquals("https://youtu.be/dQw4w9WgXcQ", prod.videoUrl)
        assertEquals("Same day in Addis", prod.deliveryNote)
        assertEquals("Blurry cover photo", prod.rejectionReason)
        assertEquals("0123456789abcdef", prod.coverBlurhash)
        assertTrue(prod.coverThumbKey.contains("cover_thumb.webp"))
    }

    @Test
    fun `toFriendlyMessage converts network and null errors into plain English`() {
        val noHost = NetworkManager.toFriendlyMessage(java.net.UnknownHostException("ymjlffqyaspdbtukssah.supabase.co"))
        assertTrue(noHost.contains("No internet connection", ignoreCase = true))

        val timeout = NetworkManager.toFriendlyMessage(java.net.SocketTimeoutException("timeout"))
        assertTrue(timeout.contains("timed out", ignoreCase = true))

        val nullMsg = NetworkManager.toFriendlyMessage(NullPointerException("null"))
        assertEquals("Something went wrong. Please try again.", nullMsg)
    }
}
