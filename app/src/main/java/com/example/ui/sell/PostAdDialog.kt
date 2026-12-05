package com.example.ui.sell

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.example.model.CityLocation
import com.example.model.Product
import com.example.model.RemoteCategory
import com.example.model.SpecFieldType
import com.example.model.categoryStyleForName
import com.example.model.ethiopianCities
import com.example.model.mockCategories
import com.example.ui.components.SelectFieldRow
import com.example.ui.components.VerificationStatusRow
import com.example.util.compressImageUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val conditions = listOf("Brand New", "Used - Like New", "Used - Good", "Used - Fair", "Not Specified")

data class PostAdSubmission(
    val title: String,
    val numericPrice: Double,
    val isNegotiable: Boolean,
    val categoryId: Int,
    val location: String,
    val condition: String,
    val description: String,
    val imageUrls: List<String>,
    val specifications: Map<String, Any>,
    val contactPhone: String?
)

private data class UploadedMediaItem(
    val localOrRemoteUri: String,
    val remoteUrl: String? = null,
    val isUploading: Boolean = false,
    val failed: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostAdDialog(
    editingProduct: Product? = null,
    remoteCategories: List<RemoteCategory> = emptyList(),
    defaultPhoneNumber: String = "",
    defaultCity: String = "Addis Ababa, Bole",
    onDismiss: () -> Unit,
    onPublish: suspend (PostAdSubmission) -> Result<Product>
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var wizardStep by rememberSaveable { mutableStateOf(1) }

    // Hierarchical category state
    val initialCatId = editingProduct?.categoryId?.toIntOrNull()
        ?: AdDraftStore.getInt("categoryIdInt", 2)
    var selectedCategoryId by rememberSaveable { mutableStateOf(initialCatId) }
    var browsingParentId by rememberSaveable { mutableStateOf<Int?>(null) }
    var categorySearchQuery by rememberSaveable { mutableStateOf("") }

    // Navigation inside dialog
    var currentSubView by rememberSaveable { mutableStateOf("main") }
    var selectedCityPostAd by remember { mutableStateOf<CityLocation?>(null) }
    var citySearchQuery by rememberSaveable { mutableStateOf("") }
    var selectorTitle by rememberSaveable { mutableStateOf("") }
    var selectorOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectorSelectedValue by rememberSaveable { mutableStateOf("") }
    var selectorTargetKey by rememberSaveable { mutableStateOf("") }

    // Core form fields
    var title by rememberSaveable { mutableStateOf(editingProduct?.title ?: AdDraftStore.getString("title", "")) }
    var price by rememberSaveable {
        mutableStateOf(
            editingProduct?.numericPrice?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
                ?: editingProduct?.price?.replace("[^\\d]".toRegex(), "")
                ?: AdDraftStore.getString("price", "")
        )
    }
    var isPriceNegotiable by rememberSaveable {
        mutableStateOf(editingProduct?.isNegotiable ?: AdDraftStore.getBoolean("isPriceNegotiable", true))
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
    var contactPhone by rememberSaveable {
        mutableStateOf(
            editingProduct?.contactPhone?.takeIf { it.isNotBlank() }
                ?: AdDraftStore.getString("contactPhone", defaultPhoneNumber)
        )
    }
    var showPhoneNumber by rememberSaveable { mutableStateOf(AdDraftStore.getBoolean("showPhoneNumber", true)) }

    // Dynamic specifications map
    val specValues = remember(editingProduct?.id) {
        mutableStateMapOf<String, String>().apply {
            editingProduct?.specifications?.forEach { (k, v) -> put(k, v) }
        }
    }

    // Multi-photo media state
    val mediaItems = remember(editingProduct?.id) {
        mutableStateListOf<UploadedMediaItem>().apply {
            val initialUrls = editingProduct?.imageUrls?.filter { it.startsWith("http") }.orEmpty()
            if (initialUrls.isNotEmpty()) {
                initialUrls.forEach { add(UploadedMediaItem(it, remoteUrl = it)) }
            } else if (editingProduct != null && editingProduct.imageUrl.startsWith("http")) {
                add(UploadedMediaItem(editingProduct.imageUrl, remoteUrl = editingProduct.imageUrl))
            } else {
                val savedDraftUrls = AdDraftStore.getString("imageUrlsJoined", "")
                    .split("||").map { it.trim() }.filter { it.startsWith("http") }
                savedDraftUrls.forEach { add(UploadedMediaItem(it, remoteUrl = it)) }
            }
        }
    }

    var isPublishing by remember { mutableStateOf(false) }
    var publishError by remember { mutableStateOf<String?>(null) }

    val forbiddenSpamKeywords = remember { listOf("cheat", "hack", "scam", "deposit first", "send money first", "lottery") }
    val spamWarningDetected = remember(title, description) {
        val combinedText = "$title $description".lowercase()
        forbiddenSpamKeywords.any { combinedText.contains(it) }
    }
    val pricingSanityWarningDetected = remember(price) {
        val pNum = price.toDoubleOrNull() ?: 0.0
        pNum > 0.0 && pNum < 50.0
    }

    val categoriesById = remember(remoteCategories) { remoteCategories.associateBy { it.id } }
    val childrenByParent = remember(remoteCategories) { remoteCategories.groupBy { it.parentId } }
    val selectedCategory = categoriesById[selectedCategoryId]
    val activeSpecFields = remember(selectedCategoryId, remoteCategories) {
        val direct = selectedCategory?.specFields.orEmpty()
        if (direct.isNotEmpty()) direct
        else {
            val parent = selectedCategory?.parentId?.let { categoriesById[it] }
            parent?.specFields.orEmpty()
        }
    }

    fun persistDraft() {
        if (editingProduct != null) return
        AdDraftStore.data["categoryIdInt"] = selectedCategoryId
        AdDraftStore.data["title"] = title
        AdDraftStore.data["price"] = price
        AdDraftStore.data["isPriceNegotiable"] = isPriceNegotiable
        AdDraftStore.data["location"] = location
        AdDraftStore.data["condition"] = condition
        AdDraftStore.data["description"] = description
        AdDraftStore.data["contactPhone"] = contactPhone
        AdDraftStore.data["showPhoneNumber"] = showPhoneNumber
        val remoteJoined = mediaItems.mapNotNull { it.remoteUrl }.joinToString("||")
        AdDraftStore.data["imageUrlsJoined"] = remoteJoined
        AdDraftStore.saveDraft(context)
    }

    fun clearDraftAndReset() {
        AdDraftStore.clear()
        AdDraftStore.saveDraft(context)
        selectedCategoryId = 2
        browsingParentId = null
        title = ""
        price = ""
        isPriceNegotiable = true
        location = defaultCity.ifBlank { "Addis Ababa, Bole" }
        condition = "Brand New"
        description = ""
        mediaItems.clear()
        specValues.clear()
        publishError = null
        wizardStep = 1
        Toast.makeText(context, "Draft cleared", Toast.LENGTH_SHORT).show()
    }

    fun uploadSingleMediaAt(index: Int) {
        if (index !in mediaItems.indices) return
        val item = mediaItems[index]
        mediaItems[index] = item.copy(isUploading = true, failed = false)
        coroutineScope.launch {
            val uploadedUrl = withContext(Dispatchers.IO) {
                val bytes = compressImageUri(context, Uri.parse(item.localOrRemoteUri))
                if (bytes != null) NetworkManager.uploadAdImage(bytes) else null
            }
            val currentIndex = mediaItems.indexOfFirst { it.localOrRemoteUri == item.localOrRemoteUri }
            if (currentIndex != -1) {
                if (!uploadedUrl.isNullOrBlank()) {
                    mediaItems[currentIndex] = mediaItems[currentIndex].copy(
                        remoteUrl = uploadedUrl,
                        isUploading = false,
                        failed = false
                    )
                    persistDraft()
                } else {
                    mediaItems[currentIndex] = mediaItems[currentIndex].copy(
                        isUploading = false,
                        failed = true
                    )
                    Toast.makeText(context, "Photo upload failed. Tap Retry on the photo.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val remainingSlots = (6 - mediaItems.size).coerceAtLeast(0)
            uris.take(remainingSlots).forEach { uri ->
                val uriStr = uri.toString()
                if (mediaItems.none { it.localOrRemoteUri == uriStr }) {
                    mediaItems.add(UploadedMediaItem(localOrRemoteUri = uriStr, isUploading = true))
                    val idx = mediaItems.lastIndex
                    uploadSingleMediaAt(idx)
                }
            }
            if (uris.size > remainingSlots) {
                Toast.makeText(context, "Maximum 6 photos allowed per listing.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openOptionPicker(titleText: String, options: List<String>, current: String, targetKey: String) {
        selectorTitle = titleText
        selectorOptions = options
        selectorSelectedValue = current
        selectorTargetKey = targetKey
        currentSubView = "option_picker"
    }

    fun applySelectedOption(value: String) {
        if (selectorTargetKey == "condition") {
            condition = value
        } else {
            specValues[selectorTargetKey] = value
        }
        persistDraft()
        currentSubView = "main"
    }

    fun executePublish() {
        if (mediaItems.any { it.isUploading }) {
            publishError = "Please wait for all photos to finish uploading."
            return
        }
        if (mediaItems.any { it.failed && it.remoteUrl == null }) {
            publishError = "Some photos failed to upload. Tap Retry or remove failed photos before publishing."
            return
        }
        val cleanNum = price.replace("[^\\d.]".toRegex(), "").toDoubleOrNull() ?: 0.0
        val finalRemoteUrls = mediaItems.mapNotNull { it.remoteUrl }
        val cleanSpecs = specValues.entries
            .filter { it.value.isNotBlank() }
            .associate { (k, v) -> k to v.trim() as Any }

        val submission = PostAdSubmission(
            title = title.trim(),
            numericPrice = cleanNum,
            isNegotiable = isPriceNegotiable,
            categoryId = selectedCategoryId,
            location = location.trim(),
            condition = condition,
            description = description.trim(),
            imageUrls = finalRemoteUrls,
            specifications = cleanSpecs,
            contactPhone = if (showPhoneNumber && contactPhone.isNotBlank()) contactPhone.trim() else null
        )

        coroutineScope.launch {
            isPublishing = true
            publishError = null
            val res = onPublish(submission)
            isPublishing = false
            res.fold(
                onSuccess = {
                    AdDraftStore.clear()
                    AdDraftStore.saveDraft(context)
                    val msg = if (editingProduct != null) "Listing updated!" else "Ad is now live publicly!"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                onFailure = { err ->
                    persistDraft()
                    publishError = err.message ?: "Failed to publish ad. Draft saved locally."
                }
            )
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isPublishing) {
                persistDraft()
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp
                ) {
                    Column(modifier = Modifier.statusBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = !isPublishing,
                                    onClick = {
                                        when {
                                            currentSubView != "main" -> {
                                                selectedCityPostAd = null
                                                currentSubView = "main"
                                            }
                                            wizardStep == 1 && browsingParentId != null -> {
                                                browsingParentId = categoriesById[browsingParentId]?.parentId
                                            }
                                            wizardStep > 1 -> wizardStep--
                                            else -> {
                                                persistDraft()
                                                onDismiss()
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (currentSubView != "main" || wizardStep > 1 || (wizardStep == 1 && browsingParentId != null)) {
                                            Icons.AutoMirrored.Filled.ArrowBack
                                        } else {
                                            Icons.Default.Close
                                        },
                                        contentDescription = "Back"
                                    )
                                }
                                Column {
                                    Text(
                                        text = when (currentSubView) {
                                            "city_picker" -> if (selectedCityPostAd == null) "Select City" else "Select Area in ${selectedCityPostAd?.name}"
                                            "option_picker" -> selectorTitle
                                            else -> if (editingProduct != null) "Edit Listing" else "Post New Ad"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (currentSubView == "main") {
                                        val stepLabel = when (wizardStep) {
                                            1 -> "Category"
                                            2 -> "Photos & Details"
                                            3 -> "Specs & Price"
                                            else -> "Contact & Publish"
                                        }
                                        Text(
                                            text = "Step $wizardStep of 4 · $stepLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (currentSubView == "main" && editingProduct == null && !isPublishing) {
                                TextButton(onClick = { clearDraftAndReset() }) {
                                    Text("Clear", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (currentSubView == "main") {
                            LinearProgressIndicator(
                                progress = { wizardStep / 4f },
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (currentSubView == "main") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (wizardStep > 1) {
                                OutlinedButton(
                                    onClick = { wizardStep-- },
                                    enabled = !isPublishing,
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Back", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (wizardStep < 4) {
                                val canProceed = when (wizardStep) {
                                    2 -> title.trim().isNotEmpty() && location.trim().isNotEmpty()
                                    3 -> price.trim().isNotEmpty()
                                    else -> true
                                }
                                Button(
                                    onClick = {
                                        persistDraft()
                                        wizardStep++
                                    },
                                    enabled = canProceed && !isPublishing,
                                    modifier = Modifier.weight(2f).height(48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Next", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = { executePublish() },
                                    enabled = !isPublishing && title.trim().isNotEmpty() && price.trim().isNotEmpty() && !mediaItems.any { it.isUploading },
                                    modifier = Modifier.weight(2f).height(48.dp).testTag("submit_ad_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (isPublishing) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Publishing...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Text(
                                            text = if (editingProduct != null) "Save Changes" else "Publish Publicly",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { paddingValues ->
            when (currentSubView) {
                "city_picker" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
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
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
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
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(selectorOptions) { option ->
                            val isSelected = option == selectorSelectedValue
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable { applySelectedOption(option) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(option, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                                    if (isSelected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (wizardStep) {
                            1 -> {
                                Text(
                                    text = "What are you selling?",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedCategory != null) {
                                    val breadcrumb = buildList {
                                        var cur: RemoteCategory? = selectedCategory
                                        var guard = 0
                                        while (cur != null && guard < 5) {
                                            add(0, cur.name)
                                            cur = cur.parentId?.let { categoriesById[it] }
                                            guard++
                                        }
                                    }.joinToString(" › ")
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Selected: $breadcrumb", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }

                                if (remoteCategories.isNotEmpty()) {
                                    OutlinedTextField(
                                        value = categorySearchQuery,
                                        onValueChange = { categorySearchQuery = it },
                                        placeholder = { Text("Quick search category (e.g. Cars, Laptops, Apartments...)") },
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

                                    if (categorySearchQuery.isNotBlank()) {
                                        val matches = remember(categorySearchQuery, remoteCategories) {
                                            remoteCategories.filter {
                                                it.name.contains(categorySearchQuery, ignoreCase = true)
                                            }.take(20)
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            matches.forEach { cat ->
                                                val hasChildren = !childrenByParent[cat.id].isNullOrEmpty()
                                                val isSelected = cat.id == selectedCategoryId
                                                Surface(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            selectedCategoryId = cat.id
                                                            if (hasChildren) {
                                                                browsingParentId = cat.id
                                                                categorySearchQuery = ""
                                                            }
                                                            persistDraft()
                                                        },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(14.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        val parentName = cat.parentId?.let { categoriesById[it]?.name }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(cat.name, fontWeight = FontWeight.SemiBold)
                                                            if (!parentName.isNullOrBlank()) {
                                                                Text(parentName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            }
                                                        }
                                                        Icon(
                                                            imageVector = if (hasChildren) Icons.Default.ChevronRight else Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        if (browsingParentId != null) {
                                            val currentParent = categoriesById[browsingParentId]
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { browsingParentId = currentParent?.parentId }
                                                    .padding(vertical = 4.dp, horizontal = 4.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Back from ${currentParent?.name ?: "Categories"}",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }

                                        val visibleCats = childrenByParent[browsingParentId].orEmpty()
                                        visibleCats.chunked(2).forEach { rowCats ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                rowCats.forEach { cat ->
                                                    val style = categoryStyleForName(cat.id.toString(), cat.name)
                                                    val hasChildren = !childrenByParent[cat.id].isNullOrEmpty()
                                                    val isSelected = cat.id == selectedCategoryId
                                                    Surface(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable {
                                                                selectedCategoryId = cat.id
                                                                if (hasChildren) {
                                                                    browsingParentId = cat.id
                                                                } else {
                                                                    persistDraft()
                                                                }
                                                            },
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = if (isSelected) style.bgColor.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
                                                        border = BorderStroke(
                                                            width = if (isSelected) 2.dp else 1.dp,
                                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                                        )
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(style.bgColor),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(style.icon, contentDescription = null, tint = style.iconColor, modifier = Modifier.size(18.dp))
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = cat.name,
                                                                fontSize = 12.sp,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (hasChildren) {
                                                                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            }
                                                        }
                                                    }
                                                }
                                                if (rowCats.size == 1) Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    // Offline fallback categories
                                    mockCategories.chunked(2).forEach { rowCats ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            rowCats.forEach { cat ->
                                                val catInt = cat.id.toIntOrNull() ?: 2
                                                val isSelected = selectedCategoryId == catInt
                                                Surface(
                                                    modifier = Modifier.weight(1f).clickable {
                                                        selectedCategoryId = catInt
                                                        persistDraft()
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = if (isSelected) cat.bgColor.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                ) {
                                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(cat.bgColor), contentAlignment = Alignment.Center) {
                                                            Icon(cat.icon, contentDescription = null, tint = cat.iconColor, modifier = Modifier.size(20.dp))
                                                        }
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Text(cat.name, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold, maxLines = 2)
                                                    }
                                                }
                                            }
                                            if (rowCats.size == 1) Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }

                            2 -> {
                                Text(
                                    text = "Photos & Basic Details",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )

                                // Multi-Photo Gallery Picker
                                Text(
                                    text = "Photos (${mediaItems.size}/6) — Clear photos sell 3x faster",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (mediaItems.size < 6) {
                                        item {
                                            Surface(
                                                modifier = Modifier
                                                    .size(110.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { multiImagePicker.launch("image/*") },
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center,
                                                    modifier = Modifier.padding(8.dp)
                                                ) {
                                                    Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text("Add Photos", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }

                                    items(mediaItems.size) { index ->
                                        val item = mediaItems[index]
                                        Box(
                                            modifier = Modifier
                                                .size(110.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            AsyncImage(
                                                model = item.remoteUrl ?: item.localOrRemoteUri,
                                                contentDescription = "Photo ${index + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            if (index == 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(6.dp)
                                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Cover", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            IconButton(
                                                onClick = { mediaItems.removeAt(index); persistDraft() },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(24.dp)
                                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
                                            }
                                            if (item.isUploading) {
                                                Box(
                                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                                }
                                            } else if (item.failed) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Red.copy(alpha = 0.55f))
                                                        .clickable { uploadSingleMediaAt(index) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = Color.White, modifier = Modifier.size(22.dp))
                                                        Text("Retry", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text("Ad Title *") },
                                    placeholder = { Text("e.g., iPhone 14 Pro 256GB") },
                                    modifier = Modifier.fillMaxWidth().testTag("ad_title_input"),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp)
                                )

                                SelectFieldRow(
                                    label = "Condition *",
                                    selectedValue = condition,
                                    onClick = { openOptionPicker("Select Condition", conditions, condition, "condition") }
                                )

                                SelectFieldRow(
                                    label = "Location (City & Area) *",
                                    selectedValue = location,
                                    placeholder = "Select city and area",
                                    onClick = {
                                        selectedCityPostAd = null
                                        currentSubView = "city_picker"
                                    }
                                )
                            }

                            3 -> {
                                Text(
                                    text = "Specifications & Pricing",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )

                                if (activeSpecFields.isNotEmpty()) {
                                    activeSpecFields.forEach { field ->
                                        val currentVal = specValues[field.key] ?: ""
                                        when (field.type) {
                                            SpecFieldType.SELECT -> {
                                                SelectFieldRow(
                                                    label = field.label,
                                                    selectedValue = currentVal,
                                                    placeholder = "Select ${field.label.lowercase()}",
                                                    onClick = { openOptionPicker(field.label, field.options, currentVal, field.key) }
                                                )
                                            }
                                            SpecFieldType.MULTI_SELECT -> {
                                                val selectedSet = currentVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                                                Text(field.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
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
                                                val checked = currentVal.equals("Yes", ignoreCase = true) || currentVal.equals("true", ignoreCase = true)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(field.label, fontWeight = FontWeight.SemiBold)
                                                    Switch(
                                                        checked = checked,
                                                        onCheckedChange = { specValues[field.key] = if (it) "Yes" else "No" }
                                                    )
                                                }
                                            }
                                            SpecFieldType.NUMBER -> {
                                                OutlinedTextField(
                                                    value = currentVal,
                                                    onValueChange = { specValues[field.key] = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                                    label = { Text(field.label) },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.fillMaxWidth(),
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                            }
                                            SpecFieldType.TEXT -> {
                                                OutlinedTextField(
                                                    value = currentVal,
                                                    onValueChange = { specValues[field.key] = it },
                                                    label = { Text(field.label) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider()
                                }

                                OutlinedTextField(
                                    value = price,
                                    onValueChange = { price = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Price (ETB) *") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth().testTag("ad_price_input"),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp)
                                )

                                if (pricingSanityWarningDetected) {
                                    Surface(
                                        color = Color(0xFFFEF3C7),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Price under 50 ETB looks unusually low. Double-check before publishing.", fontSize = 12.sp, color = Color(0xFF92400E))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Negotiable", fontWeight = FontWeight.SemiBold)
                                        Text("Allow buyers to make offers", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = isPriceNegotiable, onCheckedChange = { isPriceNegotiable = it })
                                }

                                OutlinedTextField(
                                    value = description,
                                    onValueChange = { description = it },
                                    label = { Text("Description") },
                                    placeholder = { Text("Describe condition, accessories, warranty, or meetup details...") },
                                    modifier = Modifier.fillMaxWidth().height(130.dp).testTag("ad_description_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )

                                if (spamWarningDetected) {
                                    Surface(
                                        color = Color(0xFFFEE2E2),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Error, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Your title or description contains flagged words. Keep listings honest and clear.", fontSize = 12.sp, color = Color(0xFF991B1B))
                                        }
                                    }
                                }
                            }

                            4 -> {
                                Text(
                                    text = "Contact & Final Check",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text("Show Phone Number", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                Text("Let buyers call you directly", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Switch(checked = showPhoneNumber, onCheckedChange = { showPhoneNumber = it })
                                        }
                                        if (showPhoneNumber) {
                                            OutlinedTextField(
                                                value = contactPhone,
                                                onValueChange = { contactPhone = it },
                                                label = { Text("Contact Phone Number") },
                                                placeholder = { Text("+251 9XX XXX XXX") },
                                                leadingIcon = { Icon(Icons.Default.Phone, null) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                                singleLine = true,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                Text("Listing Readiness", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    VerificationStatusRow("Title & Price Provided", title.isNotBlank() && price.isNotBlank())
                                    VerificationStatusRow("Location Set ($location)", location.isNotBlank())
                                    VerificationStatusRow("Cloud Photo(s) Uploaded (${mediaItems.count { it.remoteUrl != null }})", mediaItems.any { it.remoteUrl != null })
                                    VerificationStatusRow("Signed in to Public Account", NetworkManager.hasAuthenticatedSession)
                                    VerificationStatusRow("Policy & Anti-Spam Check", !spamWarningDetected)
                                }

                                if (!publishError.isNullOrBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(publishError!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
