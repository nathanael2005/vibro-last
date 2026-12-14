package com.example.ui.sell

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.NetworkManager
import com.example.data.local.AdDraftStore
import com.example.data.local.DraftMediaItem
import com.example.data.remote.MarketplaceRepository
import com.example.model.CategoryFormConfig
import com.example.model.CityLocation
import com.example.model.Product
import com.example.model.PromotionPlanOption
import com.example.model.RemoteCategory
import com.example.model.SpecFieldType
import com.example.model.categoryStyleForName
import com.example.model.ethiopianCities
import com.example.model.mockCategories
import com.example.ui.components.SelectFieldRow
import com.example.util.clearAdDraftMediaCache
import com.example.util.processAdImageUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

val conditions = listOf("Brand New", "Used - Like New", "Used - Good", "Used - Fair", "Not Specified")

data class PostAdSubmission(
    val title: String,
    val numericPrice: Double,
    val isNegotiable: Boolean,
    val negotiableMode: String = "not_sure",
    val categoryId: Int,
    val location: String,
    val condition: String,
    val description: String,
    val imageUrls: List<String>,
    val imagesMeta: List<Map<String, Any>> = emptyList(),
    val specifications: Map<String, Any>,
    val deliveryOptions: Map<String, Any> = emptyMap(),
    val videoUrl: String? = null,
    val promoPlanId: String = "free",
    val contactPhone: String?
)

private val defaultPromotions = listOf(
    PromotionPlanOption("free", "No promo", 0, null, 0, 0.0),
    PromotionPlanOption("top_7d", "TOP Promo", 7, null, 2, 250.0),
    PromotionPlanOption("top_30d", "TOP Promo", 30, null, 2, 650.0),
    PromotionPlanOption("boost_premium_28d", "Boost Premium", 28, 24, 3, 1099.0)
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PostAdDialog(
    editingProduct: Product? = null,
    remoteCategories: List<RemoteCategory> = emptyList(),
    defaultSellerName: String = "",
    defaultPhoneNumber: String = "",
    defaultCity: String = "Addis Ababa, Bole",
    onDismiss: () -> Unit,
    onPublish: suspend (PostAdSubmission) -> Result<Product>
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Sub-views: "main" | "category_picker" | "city_picker" | "option_picker" | "delivery_picker"
    var currentSubView by rememberSaveable { mutableStateOf("main") }
    var browsingParentId by rememberSaveable { mutableStateOf<Int?>(null) }
    var categorySearchQuery by rememberSaveable { mutableStateOf("") }

    val initialCatId = editingProduct?.categoryId?.toIntOrNull()
        ?: AdDraftStore.getInt("categoryIdInt", 0)
    var selectedCategoryId by rememberSaveable { mutableStateOf(initialCatId) }
    var categoryConfig by remember { mutableStateOf<CategoryFormConfig?>(null) }
    var recentCategories by remember { mutableStateOf<List<RemoteCategory>>(emptyList()) }

    var selectedCityPostAd by remember { mutableStateOf<CityLocation?>(null) }
    var citySearchQuery by rememberSaveable { mutableStateOf("") }
    var selectorTitle by rememberSaveable { mutableStateOf("") }
    var selectorOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectorSelectedValue by rememberSaveable { mutableStateOf("") }
    var selectorTargetKey by rememberSaveable { mutableStateOf("") }

    // Form fields (Skeletal + Hydrated)
    var title by rememberSaveable { mutableStateOf(editingProduct?.title ?: AdDraftStore.getString("title", "")) }
    var price by rememberSaveable {
        mutableStateOf(
            editingProduct?.numericPrice?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
                ?: editingProduct?.price?.replace("[^\\d]".toRegex(), "")
                ?: AdDraftStore.getString("price", "")
        )
    }
    var negotiableMode by rememberSaveable {
        mutableStateOf(editingProduct?.negotiableMode ?: AdDraftStore.getString("negotiableMode", "not_sure"))
    }
    var location by rememberSaveable {
        mutableStateOf(
            editingProduct?.location?.takeIf { it.isNotBlank() }
                ?: AdDraftStore.getString("location", defaultCity.ifBlank { "Addis Ababa, Bole" })
        )
    }
    var condition by rememberSaveable {
        mutableStateOf(editingProduct?.condition?.takeIf { it.isNotBlank() } ?: AdDraftStore.getString("condition", "Brand New"))
    }
    var description by rememberSaveable {
        mutableStateOf(editingProduct?.description ?: AdDraftStore.getString("description", ""))
    }
    var videoUrl by rememberSaveable {
        mutableStateOf(editingProduct?.videoUrl ?: AdDraftStore.getString("videoUrl", ""))
    }
    var deliveryAvailable by rememberSaveable {
        mutableStateOf(
            (editingProduct?.deliveryNote?.isNotBlank() == true) ||
                AdDraftStore.getBoolean("deliveryAvailable", false)
        )
    }
    var deliveryNote by rememberSaveable {
        mutableStateOf(editingProduct?.deliveryNote ?: AdDraftStore.getString("deliveryNote", ""))
    }
    var contactPhone by rememberSaveable {
        mutableStateOf(
            editingProduct?.contactPhone?.takeIf { it.isNotBlank() }
                ?: AdDraftStore.getString("contactPhone", defaultPhoneNumber)
        )
    }
    var showOptionalAttrs by rememberSaveable { mutableStateOf(false) }

    // Promotion selector state
    var selectedPromoGroup by rememberSaveable { mutableStateOf("free") } // free | top | boost_premium_28d
    var topDurationDays by rememberSaveable { mutableStateOf(7) }

    // Dynamic specifications (preserved across category switches for overlapping keys)
    val specValues = remember(editingProduct?.id) {
        mutableStateMapOf<String, String>().apply {
            editingProduct?.specifications?.forEach { (k, v) -> put(k, v) }
        }
    }

    // Resumable media list synced with AdDraftStore
    val mediaItems = remember(editingProduct?.id) {
        mutableStateListOf<DraftMediaItem>().apply {
            if (editingProduct != null) {
                val urls = editingProduct.imageUrls.filter { it.startsWith("http") }
                urls.forEachIndexed { idx, url ->
                    add(
                        DraftMediaItem(
                            id = "edit_$idx",
                            sourceUri = url,
                            remoteBaseKey = url,
                            thumbKey = url,
                            fullKey = url,
                            uploadState = "uploaded"
                        )
                    )
                }
            } else {
                addAll(AdDraftStore.mediaItems)
            }
        }
    }

    var isPublishing by remember { mutableStateOf(false) }
    var publishError by remember { mutableStateOf<String?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var attemptedSubmit by remember { mutableStateOf(false) }

    // BringIntoViewRequesters for validation auto-scroll
    val categoryRequester = remember { BringIntoViewRequester() }
    val mediaRequester = remember { BringIntoViewRequester() }
    val titleRequester = remember { BringIntoViewRequester() }
    val descRequester = remember { BringIntoViewRequester() }
    val priceRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(Unit) {
        recentCategories = MarketplaceRepository.fetchRecentCategories()
    }

    LaunchedEffect(selectedCategoryId) {
        if (selectedCategoryId > 0) {
            categoryConfig = MarketplaceRepository.fetchCategoryFormConfig(selectedCategoryId)
        }
    }

    val categoriesById = remember(remoteCategories) { remoteCategories.associateBy { it.id } }
    val childrenByParent = remember(remoteCategories) { remoteCategories.groupBy { it.parentId } }
    val selectedCategory = categoriesById[selectedCategoryId]

    val minPhotos = categoryConfig?.minPhotos ?: if (selectedCategoryId in listOf(1, 2, 36)) 2 else 1
    val maxPhotos = categoryConfig?.maxPhotos ?: 12
    val titleRequired = categoryConfig?.titleRequired ?: true

    val activeSpecFields = remember(selectedCategoryId, categoryConfig, remoteCategories) {
        val fromConfig = categoryConfig?.specFields.orEmpty()
        if (fromConfig.isNotEmpty()) fromConfig
        else selectedCategory?.specFields.orEmpty().ifEmpty {
            selectedCategory?.parentId?.let { categoriesById[it]?.specFields }.orEmpty()
        }
    }

    val promoOptions = remember(categoryConfig) {
        categoryConfig?.promotions?.takeIf { it.isNotEmpty() } ?: defaultPromotions
    }
    val top7 = promoOptions.find { it.id == "top_7d" } ?: defaultPromotions[1]
    val top30 = promoOptions.find { it.id == "top_30d" } ?: defaultPromotions[2]
    val boostPrem = promoOptions.find { it.id == "boost_premium_28d" } ?: defaultPromotions[3]

    val selectedPromoPlanId = when (selectedPromoGroup) {
        "top" -> if (topDurationDays == 30) "top_30d" else "top_7d"
        "boost_premium_28d" -> "boost_premium_28d"
        else -> "free"
    }

    val isDirty = title.isNotBlank() || description.isNotBlank() || price.isNotBlank() ||
        mediaItems.isNotEmpty() || selectedCategoryId > 0

    // Auto-suggested title composed from specs
    val suggestedTitle = remember(specValues.toMap(), selectedCategory?.name) {
        val parts = listOfNotNull(
            specValues["make"] ?: specValues["brand"],
            specValues["model"],
            specValues["year"],
            specValues["ram"],
            specValues["storage"] ?: specValues["storage_capacity"]
        ).map { it.trim() }.filter { it.isNotEmpty() }
        parts.joinToString(" ").take(80)
    }

    val isValidVideoUrl = remember(videoUrl) {
        val v = videoUrl.trim()
        v.isEmpty() || (v.length <= 1024 && Regex("^https?://(www\\.|m\\.)?(youtube\\.com|youtu\\.be|facebook\\.com|fb\\.watch)/.+", RegexOption.IGNORE_CASE).matches(v))
    }

    fun persistDraft() {
        if (editingProduct != null) return
        AdDraftStore.data["categoryIdInt"] = selectedCategoryId
        AdDraftStore.data["title"] = title
        AdDraftStore.data["price"] = price
        AdDraftStore.data["negotiableMode"] = negotiableMode
        AdDraftStore.data["location"] = location
        AdDraftStore.data["condition"] = condition
        AdDraftStore.data["description"] = description
        AdDraftStore.data["videoUrl"] = videoUrl
        AdDraftStore.data["deliveryAvailable"] = deliveryAvailable
        AdDraftStore.data["deliveryNote"] = deliveryNote
        AdDraftStore.data["contactPhone"] = contactPhone
        AdDraftStore.mediaItems.clear()
        AdDraftStore.mediaItems.addAll(mediaItems)
        AdDraftStore.saveDraft(context)
    }

    fun clearDraftAndReset() {
        AdDraftStore.clearAllWithCache(context)
        selectedCategoryId = 0
        categoryConfig = null
        browsingParentId = null
        title = ""
        price = ""
        negotiableMode = "not_sure"
        location = defaultCity.ifBlank { "Addis Ababa, Bole" }
        condition = "Brand New"
        description = ""
        videoUrl = ""
        deliveryAvailable = false
        deliveryNote = ""
        mediaItems.clear()
        specValues.clear()
        publishError = null
        attemptedSubmit = false
        Toast.makeText(context, "Draft cleared", Toast.LENGTH_SHORT).show()
    }

    fun processAndUploadAt(itemId: String) {
        val idx = mediaItems.indexOfFirst { it.id == itemId }
        if (idx == -1) return
        val item = mediaItems[idx]
        if (item.uploadState == "uploaded" && !item.fullKey.isNullOrBlank()) return

        mediaItems[idx] = item.copy(uploadState = "uploading")
        coroutineScope.launch {
            val minPx = if (selectedCategoryId in listOf(1, 2, 3, 4, 5, 36)) 600 else 480
            val processedRes = withContext(Dispatchers.IO) {
                processAdImageUri(context, Uri.parse(item.sourceUri), minDimensionPx = minPx)
            }
            val processed = processedRes.getOrElse { err ->
                val curIdx = mediaItems.indexOfFirst { it.id == itemId }
                if (curIdx != -1) mediaItems.removeAt(curIdx)
                Toast.makeText(context, err.message ?: "Photo rejected", Toast.LENGTH_LONG).show()
                persistDraft()
                return@launch
            }

            // Update local preview paths immediately
            val preIdx = mediaItems.indexOfFirst { it.id == itemId }
            if (preIdx != -1) {
                mediaItems[preIdx] = mediaItems[preIdx].copy(
                    localThumbPath = processed.localThumbPath,
                    localFullPath = processed.localFullPath,
                    dhash = processed.dhash,
                    blurhash = processed.blurhash
                )
            }

            // Upload via presigned pair (R2 or Supabase Storage), fallback to ImageKit/Supabase direct
            val uploadOutcome = withContext(Dispatchers.IO) {
                val presigned = NetworkManager.uploadPresignedWebpPair(processed.thumbBytes, processed.fullBytes)
                presigned.getOrElse {
                    val directUrl = NetworkManager.uploadAdImage(processed.fullBytes)
                    if (directUrl != null) {
                        NetworkManager.PresignedUploadResult(
                            baseKey = directUrl,
                            storageProvider = "supabase",
                            thumbKey = directUrl,
                            fullKey = directUrl,
                            publicFullUrl = directUrl
                        )
                    } else null
                }
            }

            val curIdx = mediaItems.indexOfFirst { it.id == itemId }
            if (curIdx != -1) {
                if (uploadOutcome != null) {
                    mediaItems[curIdx] = mediaItems[curIdx].copy(
                        remoteBaseKey = uploadOutcome.baseKey,
                        thumbKey = uploadOutcome.thumbKey,
                        fullKey = uploadOutcome.fullKey,
                        storageProvider = uploadOutcome.storageProvider,
                        uploadState = "uploaded"
                    )
                } else {
                    mediaItems[curIdx] = mediaItems[curIdx].copy(uploadState = "failed")
                }
                persistDraft()
            }
        }
    }

    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val remaining = (maxPhotos - mediaItems.size).coerceAtLeast(0)
            uris.take(remaining).forEach { uri ->
                val uriStr = uri.toString()
                if (mediaItems.none { it.sourceUri == uriStr }) {
                    val newId = UUID.randomUUID().toString()
                    mediaItems.add(DraftMediaItem(id = newId, sourceUri = uriStr, uploadState = "pending"))
                    processAndUploadAt(newId)
                }
            }
            if (uris.size > remaining) {
                Toast.makeText(context, "Maximum $maxPhotos photos allowed.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun executeSubmit() {
        attemptedSubmit = true
        publishError = null

        coroutineScope.launch {
            if (selectedCategoryId <= 0) {
                publishError = "Please select a category."
                categoryRequester.bringIntoView()
                return@launch
            }
            if (mediaItems.any { it.uploadState == "uploading" }) {
                publishError = "Please wait for photos to finish uploading."
                mediaRequester.bringIntoView()
                return@launch
            }
            if (mediaItems.any { it.uploadState == "failed" }) {
                publishError = "Some photos failed to upload. Tap Retry or remove them."
                mediaRequester.bringIntoView()
                return@launch
            }
            if (mediaItems.size < minPhotos) {
                publishError = "Please add at least $minPhotos photo(s) for this category."
                mediaRequester.bringIntoView()
                return@launch
            }
            if (titleRequired && title.trim().isEmpty()) {
                publishError = "Please enter an ad title."
                titleRequester.bringIntoView()
                return@launch
            }
            if (description.trim().isEmpty() || description.length > 850) {
                publishError = "Description is required (max 850 characters)."
                descRequester.bringIntoView()
                return@launch
            }
            val cleanNum = price.replace("[^\\d.]".toRegex(), "").toDoubleOrNull()
            if (cleanNum == null || cleanNum < 0.0) {
                publishError = "Please enter a valid price in ETB."
                priceRequester.bringIntoView()
                return@launch
            }
            if (!isValidVideoUrl) {
                publishError = "Video link must be a valid YouTube or Facebook URL."
                return@launch
            }

            val imagesMeta = mediaItems.mapNotNull { item ->
                val fullKey = item.fullKey ?: return@mapNotNull null
                val fullUrl = com.example.util.resolveMediaKeyToUrl(fullKey, NetworkManager.supabaseUrl)
                mapOf<String, Any>(
                    "base_key" to (item.remoteBaseKey ?: fullKey),
                    "thumb_key" to (item.thumbKey ?: fullKey),
                    "full_key" to fullKey,
                    "full_url" to fullUrl,
                    "storage_provider" to item.storageProvider,
                    "dhash" to item.dhash,
                    "blurhash" to item.blurhash
                )
            }
            val finalUrls = imagesMeta.mapNotNull { it["full_url"]?.toString() }
            val cleanSpecs = specValues.entries
                .filter { it.value.isNotBlank() }
                .associate { (k, v) -> k to v.trim() as Any }
            val deliveryMap = if (deliveryAvailable) {
                mapOf("available" to true, "note" to deliveryNote.trim())
            } else {
                mapOf("available" to false)
            }

            val submission = PostAdSubmission(
                title = title.trim().ifEmpty { suggestedTitle.ifEmpty { selectedCategory?.name ?: "Listing" } },
                numericPrice = cleanNum,
                isNegotiable = negotiableMode != "no",
                negotiableMode = negotiableMode,
                categoryId = selectedCategoryId,
                location = location.trim(),
                condition = condition,
                description = description.trim(),
                imageUrls = finalUrls,
                imagesMeta = imagesMeta,
                specifications = cleanSpecs,
                deliveryOptions = deliveryMap,
                videoUrl = videoUrl.trim().takeIf { it.isNotEmpty() },
                promoPlanId = selectedPromoPlanId,
                contactPhone = contactPhone.trim().takeIf { it.isNotEmpty() }
            )

            isPublishing = true
            val res = onPublish(submission)
            isPublishing = false
            res.fold(
                onSuccess = { created ->
                    AdDraftStore.clearAllWithCache(context)
                    val msg = when (created.status.lowercase(Locale.US)) {
                        "pending_payment" -> "Ad saved! Complete promo payment in My Listings."
                        "pending_review" -> "Submitted for review! Check status in My Listings."
                        else -> if (editingProduct != null) "Listing updated!" else "Ad published live!"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    onDismiss()
                },
                onFailure = { err ->
                    persistDraft()
                    publishError = NetworkManager.toFriendlyMessage(
                        err,
                        "Could not submit your listing. Your draft is saved locally."
                    )
                }
            )
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isPublishing) {
                if (isDirty && editingProduct == null) showDiscardDialog = true else onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(enabled = !isPublishing) {
            when {
                currentSubView == "category_picker" && browsingParentId != null -> {
                    browsingParentId = categoriesById[browsingParentId]?.parentId
                }
                currentSubView != "main" -> {
                    selectedCityPostAd = null
                    currentSubView = "main"
                }
                isDirty && editingProduct == null -> showDiscardDialog = true
                else -> onDismiss()
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = !isPublishing,
                                onClick = {
                                    when {
                                        currentSubView == "category_picker" && browsingParentId != null -> {
                                            browsingParentId = categoriesById[browsingParentId]?.parentId
                                        }
                                        currentSubView != "main" -> {
                                            selectedCityPostAd = null
                                            currentSubView = "main"
                                        }
                                        isDirty && editingProduct == null -> showDiscardDialog = true
                                        else -> onDismiss()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (currentSubView != "main") Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close,
                                    contentDescription = "Back"
                                )
                            }
                            Text(
                                text = when (currentSubView) {
                                    "category_picker" -> "Select Category"
                                    "city_picker" -> if (selectedCityPostAd == null) "Select Region / City" else selectedCityPostAd!!.name
                                    "option_picker" -> selectorTitle
                                    "delivery_picker" -> "Delivery Options"
                                    else -> if (editingProduct != null) "Edit listing" else "Post new ad"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (currentSubView == "main" && isDirty && editingProduct == null && !isPublishing) {
                            TextButton(onClick = { clearDraftAndReset() }) {
                                Text("Clear", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (currentSubView == "main") {
                    val selectedPlanPrice = when (selectedPromoGroup) {
                        "top" -> if (topDurationDays == 30) top30.priceEtb else top7.priceEtb
                        "boost_premium_28d" -> boostPrem.priceEtb
                        else -> 0.0
                    }
                    val selectedPlanLabel = when (selectedPromoGroup) {
                        "top" -> "TOP ${topDurationDays}d"
                        "boost_premium_28d" -> "Boost Premium"
                        else -> "Standard (Free)"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 8.dp,
                        tonalElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (editingProduct != null) "Editing listing" else selectedPlanLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (editingProduct != null || selectedPlanPrice <= 0.0) {
                                        "No listing fee"
                                    } else {
                                        "Total: Br ${selectedPlanPrice.toInt()}"
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { executeSubmit() },
                                enabled = !isPublishing,
                                modifier = Modifier
                                    .height(48.dp)
                                    .widthIn(min = 156.dp)
                                    .testTag("submit_ad_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isPublishing) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Posting...", fontWeight = FontWeight.Bold)
                                } else {
                                    Text(
                                        text = if (editingProduct != null) "Save Changes" else "Post Ad",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { paddingValues ->
            when (currentSubView) {
                "category_picker" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = categorySearchQuery,
                            onValueChange = { categorySearchQuery = it },
                            placeholder = { Text("Find category...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (categorySearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { categorySearchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (categorySearchQuery.isBlank() && browsingParentId == null && recentCategories.isNotEmpty()) {
                            Text(
                                text = "YOU POSTED HERE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(recentCategories) { rc ->
                                    AssistChip(
                                        onClick = {
                                            selectedCategoryId = rc.id
                                            persistDraft()
                                            currentSubView = "main"
                                        },
                                        label = { Text(rc.name, fontSize = 12.sp) },
                                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    )
                                }
                            }
                        }

                        if (remoteCategories.isNotEmpty()) {
                            val listToShow = if (categorySearchQuery.isNotBlank()) {
                                remoteCategories.filter { it.name.contains(categorySearchQuery, ignoreCase = true) }.take(30)
                            } else {
                                childrenByParent[browsingParentId].orEmpty()
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listToShow, key = { it.id }) { cat ->
                                    val hasChildren = !childrenByParent[cat.id].isNullOrEmpty()
                                    val style = categoryStyleForName(cat.id.toString(), cat.name)
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            if (hasChildren && categorySearchQuery.isBlank()) {
                                                browsingParentId = cat.id
                                            } else {
                                                selectedCategoryId = cat.id
                                                categorySearchQuery = ""
                                                browsingParentId = null
                                                persistDraft()
                                                currentSubView = "main"
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(style.bgColor),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(style.icon, contentDescription = null, tint = style.iconColor, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(cat.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                            if (hasChildren && categorySearchQuery.isBlank()) {
                                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            } else if (cat.id == selectedCategoryId) {
                                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(mockCategories) { cat ->
                                    val catInt = cat.id.toIntOrNull() ?: 2
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            selectedCategoryId = catInt
                                            persistDraft()
                                            currentSubView = "main"
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(cat.icon, contentDescription = null, tint = cat.iconColor)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(cat.name, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "city_picker" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(16.dp)
                    ) {
                        if (selectedCityPostAd == null) {
                            OutlinedTextField(
                                value = citySearchQuery,
                                onValueChange = { citySearchQuery = it },
                                placeholder = { Text("Search Ethiopian city...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            val matchingCities = remember(citySearchQuery) {
                                if (citySearchQuery.isBlank()) ethiopianCities
                                else ethiopianCities.filter { it.name.contains(citySearchQuery, ignoreCase = true) }
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(matchingCities) { city ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable { selectedCityPostAd = city },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(16.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(city.name, fontWeight = FontWeight.SemiBold)
                                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        } else {
                            val city = selectedCityPostAd!!
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(city.subLocations) { area ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            location = "${city.name}, $area"
                                            selectedCityPostAd = null
                                            citySearchQuery = ""
                                            persistDraft()
                                            currentSubView = "main"
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(16.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(area, fontWeight = FontWeight.Medium)
                                            if (location == "${city.name}, $area") {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "option_picker" -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(selectorOptions) { option ->
                            val isSelected = option == selectorSelectedValue
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (selectorTargetKey == "condition") condition = option else specValues[selectorTargetKey] = option
                                    persistDraft()
                                    currentSubView = "main"
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(option, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                                    if (isSelected) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                "delivery_picker" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Delivery Available", fontWeight = FontWeight.Bold)
                                Text("Offer delivery across city or regions", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = deliveryAvailable, onCheckedChange = { deliveryAvailable = it; persistDraft() })
                        }
                        if (deliveryAvailable) {
                            OutlinedTextField(
                                value = deliveryNote,
                                onValueChange = { deliveryNote = it; persistDraft() },
                                label = { Text("Delivery fee & coverage area") },
                                placeholder = { Text("e.g., Free within Bole, 150 ETB elsewhere in Addis") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        Button(
                            onClick = { persistDraft(); currentSubView = "main" },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save Delivery Option", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> {
                    var showVideoField by remember(videoUrl) { mutableStateOf(videoUrl.isNotBlank()) }
                    val completedSteps = listOf(
                        selectedCategoryId > 0,
                        mediaItems.size >= minPhotos,
                        (!titleRequired || title.trim().isNotEmpty()) && description.trim().isNotEmpty(),
                        (price.toDoubleOrNull() ?: 0.0) > 0.0
                    ).count { it }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Completeness Progress Bar
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Listing completion",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "$completedSteps of 4 sections ready",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { completedSteps / 4f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        }

                        // SECTION 1: Category & Media
                        PostAdSectionCard(
                            icon = Icons.Default.PhotoCamera,
                            title = "Category & Photos",
                            subtitle = "Pick the right category and upload clear photos"
                        ) {
                            Box(modifier = Modifier.bringIntoViewRequester(categoryRequester)) {
                                val catLabel = selectedCategory?.name
                                    ?: mockCategories.find { it.id == selectedCategoryId.toString() }?.name
                                    ?: ""
                                SelectFieldRow(
                                    label = "Category *",
                                    selectedValue = catLabel,
                                    placeholder = "Choose category",
                                    onClick = {
                                        browsingParentId = null
                                        currentSubView = "category_picker"
                                    }
                                )
                            }

                            Column(
                                modifier = Modifier.bringIntoViewRequester(mediaRequester),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Photos (min $minPhotos · first is cover)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (attemptedSubmit && mediaItems.size < minPhotos) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    ) {
                                        Text(
                                            text = "${mediaItems.size}/$maxPhotos",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (mediaItems.size < maxPhotos) {
                                        item {
                                            Surface(
                                                modifier = Modifier
                                                    .size(96.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { multiImagePicker.launch("image/*") },
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text("Add Photo", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                    items(mediaItems.size) { idx ->
                                        val item = mediaItems[idx]
                                        val previewModel: Any = when {
                                            item.localThumbPath.isNotBlank() && File(item.localThumbPath).exists() -> File(item.localThumbPath)
                                            !item.fullKey.isNullOrBlank() -> com.example.util.resolveMediaKeyToUrl(item.fullKey, NetworkManager.supabaseUrl)
                                            else -> item.sourceUri
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            AsyncImage(
                                                model = previewModel,
                                                contentDescription = "Photo ${idx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            if (idx == 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(5.dp)
                                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Cover", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                                }
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(5.dp)
                                                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                                        .clickable {
                                                            val moved = mediaItems.removeAt(idx)
                                                            mediaItems.add(0, moved)
                                                            persistDraft()
                                                        }
                                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Make Cover", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            IconButton(
                                                onClick = { mediaItems.removeAt(idx); persistDraft() },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(3.dp)
                                                    .size(22.dp)
                                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
                                            }
                                            if (item.uploadState == "uploading") {
                                                Box(
                                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                                }
                                            } else if (item.uploadState == "failed") {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Red.copy(alpha = 0.55f))
                                                        .clickable { processAndUploadAt(item.id) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = Color.White, modifier = Modifier.size(18.dp))
                                                        Text("Retry", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (!showVideoField) {
                                TextButton(
                                    onClick = { showVideoField = true },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add YouTube or Facebook video (optional)", fontSize = 12.sp)
                                }
                            } else {
                                OutlinedTextField(
                                    value = videoUrl,
                                    onValueChange = { videoUrl = it; persistDraft() },
                                    label = { Text("YouTube or Facebook video link") },
                                    leadingIcon = { Icon(Icons.Default.PlayCircleOutline, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { videoUrl = ""; showVideoField = false; persistDraft() }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear")
                                        }
                                    },
                                    isError = !isValidVideoUrl,
                                    supportingText = if (!isValidVideoUrl) { { Text("Enter a valid YouTube or Facebook URL") } } else null,
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // SECTION 2: Item Details & Specifications
                        PostAdSectionCard(
                            icon = Icons.Default.Description,
                            title = "Item Details",
                            subtitle = "Clear title, condition, location & description build buyer trust"
                        ) {
                            Column(modifier = Modifier.bringIntoViewRequester(titleRequester)) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it; persistDraft() },
                                    label = { Text(if (titleRequired) "Title *" else "Title (optional)") },
                                    placeholder = { Text("e.g. MacBook Pro 14\" M3 16GB/512GB") },
                                    isError = attemptedSubmit && titleRequired && title.trim().isEmpty(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("ad_title_input")
                                )
                                if (suggestedTitle.isNotBlank() && title.trim() != suggestedTitle) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AssistChip(
                                        onClick = { title = suggestedTitle; persistDraft() },
                                        label = { Text("Use suggested: $suggestedTitle", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Condition *", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(conditions) { cond ->
                                        FilterChip(
                                            selected = condition == cond,
                                            onClick = { condition = cond; persistDraft() },
                                            label = { Text(cond, fontSize = 12.sp) }
                                        )
                                    }
                                }
                            }

                            SelectFieldRow(
                                label = "Region / City *",
                                selectedValue = location,
                                onClick = { selectedCityPostAd = null; currentSubView = "city_picker" }
                            )

                            if (selectedCategoryId > 0 && activeSpecFields.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Text("Category Specifications", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                val requiredSpecs = activeSpecFields.take(4)
                                val optionalSpecs = activeSpecFields.drop(4)

                                @Composable
                                fun renderSpec(field: com.example.model.SpecFieldSchema) {
                                    val currentVal = specValues[field.key] ?: ""
                                    when (field.type) {
                                        SpecFieldType.SELECT -> SelectFieldRow(
                                            label = field.label,
                                            selectedValue = currentVal,
                                            placeholder = "Select ${field.label.lowercase()}",
                                            onClick = {
                                                selectorTitle = field.label
                                                selectorOptions = field.options
                                                selectorSelectedValue = currentVal
                                                selectorTargetKey = field.key
                                                currentSubView = "option_picker"
                                            }
                                        )
                                        SpecFieldType.MULTI_SELECT -> {
                                            val selectedSet = currentVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                                            Text(field.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                field.options.forEach { opt ->
                                                    val checked = selectedSet.contains(opt)
                                                    FilterChip(
                                                        selected = checked,
                                                        onClick = {
                                                            if (checked) selectedSet.remove(opt) else selectedSet.add(opt)
                                                            specValues[field.key] = selectedSet.joinToString(", ")
                                                        },
                                                        label = { Text(opt, fontSize = 12.sp) }
                                                    )
                                                }
                                            }
                                        }
                                        SpecFieldType.BOOLEAN -> {
                                            val checked = currentVal.equals("Yes", ignoreCase = true)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(field.label, fontWeight = FontWeight.SemiBold)
                                                Switch(checked = checked, onCheckedChange = { specValues[field.key] = if (it) "Yes" else "No" })
                                            }
                                        }
                                        SpecFieldType.NUMBER -> OutlinedTextField(
                                            value = currentVal,
                                            onValueChange = { specValues[field.key] = it.filter { c -> c.isDigit() || c == '.' } },
                                            label = { Text(field.label) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        SpecFieldType.TEXT -> OutlinedTextField(
                                            value = currentVal,
                                            onValueChange = { specValues[field.key] = it },
                                            label = { Text(field.label) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                requiredSpecs.forEach { renderSpec(it) }
                                if (optionalSpecs.isNotEmpty()) {
                                    TextButton(
                                        onClick = { showOptionalAttrs = !showOptionalAttrs },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text(if (showOptionalAttrs) "Hide optional specifications" else "Show ${optionalSpecs.size} optional specifications")
                                    }
                                    if (showOptionalAttrs) {
                                        optionalSpecs.forEach { renderSpec(it) }
                                    }
                                }
                            }

                            Box(modifier = Modifier.bringIntoViewRequester(descRequester)) {
                                OutlinedTextField(
                                    value = description,
                                    onValueChange = { if (it.length <= 850) { description = it; persistDraft() } },
                                    label = { Text("Description *") },
                                    placeholder = { Text("Include key features, flaws (if any), and accessories included...") },
                                    isError = attemptedSubmit && description.trim().isEmpty(),
                                    supportingText = {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            Text("${description.length} / 850", fontSize = 11.sp)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(126.dp).testTag("ad_description_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        // SECTION 3: Pricing & Delivery
                        PostAdSectionCard(
                            icon = Icons.Default.Sell,
                            title = "Pricing & Delivery",
                            subtitle = "Set your asking price, negotiation preference & handoff"
                        ) {
                            Box(modifier = Modifier.bringIntoViewRequester(priceRequester)) {
                                OutlinedTextField(
                                    value = price,
                                    onValueChange = { price = it.filter { c -> c.isDigit() || c == '.' }; persistDraft() },
                                    label = { Text("Price (ETB) *") },
                                    prefix = { Text("ETB ", fontWeight = FontWeight.Bold) },
                                    isError = attemptedSubmit && price.trim().isEmpty(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("ad_price_input")
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Open to negotiation?", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("yes" to "Yes", "no" to "Fixed Price", "not_sure" to "Not sure").forEach { (key, label) ->
                                        FilterChip(
                                            selected = negotiableMode == key,
                                            onClick = { negotiableMode = key; persistDraft() },
                                            label = { Text(label, fontSize = 12.sp) }
                                        )
                                    }
                                }
                            }

                            SelectFieldRow(
                                label = "Delivery",
                                selectedValue = if (deliveryAvailable) deliveryNote.ifBlank { "Delivery available" } else "Pickup / Meet in person",
                                onClick = { currentSubView = "delivery_picker" }
                            )
                        }

                        // SECTION 4: Seller Contact & Promotion
                        PostAdSectionCard(
                            icon = Icons.Default.PersonOutline,
                            title = "Contact & Visibility",
                            subtitle = "How buyers reach you and optional listing boost"
                        ) {
                            if (defaultSellerName.isNotBlank()) {
                                OutlinedTextField(
                                    value = defaultSellerName,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Seller Name") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            OutlinedTextField(
                                value = contactPhone,
                                onValueChange = { contactPhone = it.filter { c -> c.isDigit() || c == '+' }; persistDraft() },
                                label = { Text("Phone number *") },
                                placeholder = { Text("e.g. +251911000111") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (editingProduct == null) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Text("Promote your listing", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable { selectedPromoGroup = "free" },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selectedPromoGroup == "free") MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.background,
                                        border = BorderStroke(1.dp, if (selectedPromoGroup == "free") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text("Standard Listing", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text("Appears in regular search & feed", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text("Free", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }

                                    val topPrice = if (topDurationDays == 30) top30.priceEtb else top7.priceEtb
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable { selectedPromoGroup = "top" },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selectedPromoGroup == "top") MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.background,
                                        border = BorderStroke(1.dp, if (selectedPromoGroup == "top") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Column(Modifier.padding(12.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Column {
                                                    Text("TOP Promo", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                    Text("Pinned above standard ads", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text("Br ${topPrice.toInt()}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                listOf(7 to "7 days", 30 to "30 days").forEach { (d, lbl) ->
                                                    FilterChip(
                                                        selected = selectedPromoGroup == "top" && topDurationDays == d,
                                                        onClick = { selectedPromoGroup = "top"; topDurationDays = d },
                                                        label = { Text(lbl, fontSize = 11.sp) }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable { selectedPromoGroup = "boost_premium_28d" },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selectedPromoGroup == "boost_premium_28d") MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.background,
                                        border = BorderStroke(1.dp, if (selectedPromoGroup == "boost_premium_28d") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text("Boost Premium", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text("28 days · Auto-bumps every 24h", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text("Br ${boostPrem.priceEtb.toInt()}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }

                        if (!publishError.isNullOrBlank()) {
                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(publishError!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Save draft or discard?", fontWeight = FontWeight.Bold) },
            text = { Text("Your photos and form progress are saved locally so you can resume anytime.") },
            confirmButton = {
                Button(onClick = {
                    persistDraft()
                    showDiscardDialog = false
                    onDismiss()
                }) { Text("Save Draft") }
            },
            dismissButton = {
                TextButton(onClick = {
                    clearDraftAndReset()
                    showDiscardDialog = false
                    onDismiss()
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
}

@Composable
private fun PostAdSectionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}
