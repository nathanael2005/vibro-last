package com.example.data.local

import android.content.Context
import com.example.util.clearAdDraftMediaCache
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class DraftMediaItem(
    val id: String,
    val sourceUri: String,
    val localThumbPath: String = "",
    val localFullPath: String = "",
    val remoteBaseKey: String? = null,
    val thumbKey: String? = null,
    val fullKey: String? = null,
    val storageProvider: String = "supabase",
    val dhash: String = "",
    val blurhash: String = "",
    val uploadState: String = "pending" // pending | uploading | uploaded | failed
)

object AdDraftStore {
    val data = mutableMapOf<String, Any>()
    val mediaItems = mutableListOf<DraftMediaItem>()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mediaListType = Types.newParameterizedType(List::class.java, DraftMediaItem::class.java)
    private val mediaAdapter = moshi.adapter<List<DraftMediaItem>>(mediaListType)

    fun getString(key: String, default: String): String = data[key] as? String ?: default
    fun getInt(key: String, default: Int): Int = data[key] as? Int ?: default
    fun getBoolean(key: String, default: Boolean): Boolean = data[key] as? Boolean ?: default

    fun hasDirtyDraft(): Boolean {
        return getString("title", "").isNotBlank() ||
            getString("description", "").isNotBlank() ||
            getString("price", "").isNotBlank() ||
            mediaItems.isNotEmpty()
    }

    fun clear() {
        data.clear()
        mediaItems.clear()
    }

    fun clearAllWithCache(context: Context) {
        clear()
        saveDraft(context)
        clearAdDraftMediaCache(context)
    }

    fun saveDraft(context: Context) {
        try {
            val prefs = context.getSharedPreferences("marketplace_draft_prefs", Context.MODE_PRIVATE)
            val editor = prefs.edit().clear()
            data.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                }
            }
            if (mediaItems.isNotEmpty()) {
                editor.putString("__media_items_json__", mediaAdapter.toJson(mediaItems))
            }
            editor.apply()
        } catch (e: Exception) {
            android.util.Log.e("AdDraftStore", "Failed to save draft: ${e.message}")
        }
    }

    fun loadDraft(context: Context) {
        try {
            val prefs = context.getSharedPreferences("marketplace_draft_prefs", Context.MODE_PRIVATE)
            data.clear()
            mediaItems.clear()
            prefs.all.forEach { (key, value) ->
                if (key == "__media_items_json__" && value is String) {
                    val parsed = mediaAdapter.fromJson(value).orEmpty()
                    // Reset any interrupted "uploading" state back to "failed" or "pending" on resume
                    mediaItems.addAll(
                        parsed.map { item ->
                            if (item.uploadState == "uploading") item.copy(uploadState = "failed") else item
                        }
                    )
                } else if (value != null) {
                    data[key] = value
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("AdDraftStore", "Failed to load draft: ${e.message}")
        }
    }
}
