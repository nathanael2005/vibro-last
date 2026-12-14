package com.example.ui.product

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.NetworkManager
import com.example.model.Product
import com.example.model.RemoteCategory
import com.example.model.Review
import com.example.model.formatDisplayPrice
import com.example.ui.components.FullScreenImageGallery
import com.example.ui.components.QuickChatDialog
import com.example.ui.sell.PostAdDialog
import com.example.ui.sell.PostAdSubmission
import com.example.util.getProductImages
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ProductDetailScreen(
    product: Product,
    isLiked: Boolean,
    isLoggedIn: Boolean = false,
    remoteCategories: List<RemoteCategory> = emptyList(),
    onBackClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onStartChat: (String) -> Unit,
    products: List<Product> = emptyList(),
    onProductClick: (String) -> Unit = {},
    sellerReviews: List<Review>,
    onUpdateProduct: suspend (String, PostAdSubmission) -> Result<Product>,
    onChangeStatus: suspend (Product, String) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    onDeleteProduct: suspend (Product) -> Result<Unit>,
    onBoostRequest: suspend (productId: String, pkg: String, price: Double, days: Int, method: String, txId: String) -> Result<Unit> = { _, _, _, _, _, _ -> Result.success(Unit) },
    onViewTracked: (Product) -> Unit = {},
    onSellerClick: (sellerId: String, sellerName: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showEditDialog by remember { mutableStateOf(false) }
    var showQuickChatDialog by remember { mutableStateOf(false) }
    var showFullScreenPhotoViewer by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showBoostDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val images = remember(product) { getProductImages(product) }
    val pagerState = rememberPagerState(pageCount = { images.size })
    val isOwner = product.sellerName == "You" ||
        (product.sellerId.isNotBlank() && product.sellerId == NetworkManager.currentUserId)

    LaunchedEffect(product.id) {
        onViewTracked(product)
    }

    if (showFullScreenPhotoViewer) {
        FullScreenImageGallery(
            images = images,
            initialIndex = pagerState.currentPage,
            onDismiss = { showFullScreenPhotoViewer = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClick, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Listing Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                Row {
                    IconButton(onClick = onFavoriteToggle) {
                        Icon(
                            imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Save Status",
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = {
                        val shareText = "${product.title} - ${formatDisplayPrice(product.price)}\n${product.location}\n\nFound on Vibro Marketplace"
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, shareText)
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share listing via"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    if (!isOwner) {
                        IconButton(onClick = { showReportDialog = true }) {
                            Icon(Icons.Default.Flag, contentDescription = "Report Ad")
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    AsyncImage(
                        model = com.example.util.getFullImageUrl(images[page]),
                        contentDescription = "${product.title} Image ${page + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clickable { showFullScreenPhotoViewer = true },
                        error = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(product.categoryId, product.title)),
                        placeholder = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(product.categoryId, product.title))
                    )
                }

                if (images.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(images.size) { i ->
                            Box(
                                modifier = Modifier
                                    .size(if (pagerState.currentPage == i) 8.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(if (pagerState.currentPage == i) Color.White else Color.White.copy(alpha = 0.45f))
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (product.isPromoted || product.boostLevel > 0) {
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("BOOSTED", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!product.status.equals("active", ignoreCase = true)) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFFEA580C), RoundedCornerShape(20.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(product.status.uppercase(Locale.US), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                if (product.categoryName.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = product.categoryName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(product.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formatDisplayPrice(product.price),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Black
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(product.location, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "${product.timeAgo} · ${product.viewCount} views",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))

                Text("Details & Specifications", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

                val specPairs = buildList {
                    add("Condition" to product.condition)
                    val negLabel = when (product.negotiableMode.lowercase(Locale.US)) {
                        "yes" -> "Yes"
                        "no" -> "Fixed Price"
                        else -> if (product.isNegotiable) "Yes" else "Not sure"
                    }
                    add("Negotiable" to negLabel)
                    if (product.deliveryNote.isNotBlank()) {
                        add("Delivery" to product.deliveryNote)
                    }
                    product.specifications.forEach { (k, v) ->
                        val label = k.replace('_', ' ')
                            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                        add(label to v)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    specPairs.chunked(2).forEach { rowPairs ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPairs.forEach { (label, value) ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (rowPairs.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                if (!product.videoUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(product.videoUrl)))
                            }.onFailure {
                                Toast.makeText(context, "Unable to open video link", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Watch Product Video", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (product.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("About This Item", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(product.description, fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                }

                if (isOwner) {
                    Spacer(modifier = Modifier.height(18.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Owner Controls", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isSold = product.status.equals("sold", ignoreCase = true)
                        OutlinedButton(
                            onClick = {
                                val nextStatus = if (isSold) "active" else "sold"
                                coroutineScope.launch {
                                    onChangeStatus(product, nextStatus).onSuccess {
                                        Toast.makeText(context, "Listing marked as $nextStatus", Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            NetworkManager.toFriendlyMessage(it, "Could not update listing status. Please try again."),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isSold) "Re-activate" else "Mark Sold", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { showBoostDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Boost Ad", fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Seller Detail Box
                val reviewsForSeller = remember(sellerReviews, product.sellerId, product.sellerName) {
                    sellerReviews.filter {
                        (product.sellerId.isNotBlank() && it.sellerId == product.sellerId) ||
                            it.sellerName == product.sellerName
                    }
                }
                val totalRatings = product.sellerReviewCount.takeIf { it > 0 } ?: reviewsForSeller.size
                val avgRating = product.sellerRating?.toFloat()
                    ?: if (reviewsForSeller.isEmpty()) 0f else reviewsForSeller.map { it.rating }.average().toFloat()

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSellerClick(product.sellerId, product.sellerName) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            if (product.sellerAvatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = product.sellerAvatarUrl,
                                    contentDescription = product.sellerName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = product.sellerName.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(product.sellerName.ifBlank { "Vibro Seller" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (product.sellerVerified) Icons.Default.Verified else Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (product.sellerVerified) "Verified Vibro Seller" else "Vibro Member",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                repeat(5) { starIndex ->
                                    val isFilled = totalRatings > 0 && starIndex < Math.round(avgRating)
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = if (isFilled) Color(0xFFFBBF24) else Color.LightGray,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (totalRatings == 0) "View seller profile" else String.format(Locale.US, "%.1f (%d reviews)", avgRating, totalRatings),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Related Ads
                val relatedProducts = remember(product, products) {
                    products.filter {
                        (it.categoryId == product.categoryId || it.parentCategoryId == product.parentCategoryId) &&
                            it.id != product.id
                    }.take(8)
                }

                if (relatedProducts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Related Ads",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        relatedProducts.forEach { relProd ->
                            Card(
                                modifier = Modifier
                                    .width(160.dp)
                                    .clickable { onProductClick(relProd.id) }
                                    .testTag("related_product_${relProd.id}"),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            ) {
                                Column {
                                    AsyncImage(
                                        model = coil.request.ImageRequest.Builder(context)
                                            .data(com.example.util.getThumbnailUrl(relProd.imageUrl))
                                            .size(300, 300)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = relProd.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(100.dp),
                                        error = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(relProd.categoryId, relProd.title)),
                                        placeholder = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(relProd.categoryId, relProd.title))
                                    )
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(relProd.title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(formatDisplayPrice(relProd.price), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(relProd.location, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Bottom CTA Bar
        Surface(
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isOwner) {
                    Button(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Edit Listing", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = {
                            val phone = product.contactPhone.trim()
                            if (phone.isNotBlank()) {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                context.startActivity(dialIntent)
                            } else {
                                Toast.makeText(context, "Seller prefers in-app chat—tap Chat Now!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("call_seller_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Phone, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (product.contactPhone.isNotBlank()) "Call Seller" else "No Phone", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            if (!isLoggedIn) {
                                onStartChat("")
                            } else {
                                showQuickChatDialog = true
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Chat Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showQuickChatDialog) {
        QuickChatDialog(
            sellerName = product.sellerName,
            productTitle = product.title,
            onDismiss = { showQuickChatDialog = false },
            onSend = { message ->
                onStartChat(message)
                showQuickChatDialog = false
            }
        )
    }

    if (showEditDialog) {
        PostAdDialog(
            editingProduct = product,
            remoteCategories = remoteCategories,
            defaultSellerName = product.sellerName,
            defaultPhoneNumber = product.contactPhone,
            defaultCity = product.location,
            onDismiss = { showEditDialog = false },
            onPublish = { submission -> onUpdateProduct(product.id, submission) }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Listing?", fontWeight = FontWeight.Bold) },
            text = { Text("This will permanently remove \"${product.title}\" from Vibro Marketplace.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        coroutineScope.launch {
                            onDeleteProduct(product).onSuccess {
                                Toast.makeText(context, "Listing deleted.", Toast.LENGTH_SHORT).show()
                                onBackClick()
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    NetworkManager.toFriendlyMessage(it, "Could not delete listing. Please try again."),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showBoostDialog) {
        var selectedPkg by remember { mutableStateOf("Silver") }
        var paymentMethod by remember { mutableStateOf("CBE") }
        var txId by remember { mutableStateOf("") }
        var submitting by remember { mutableStateOf(false) }

        val pkgPrice = when (selectedPkg) {
            "Diamond" -> 500.0
            "Gold" -> 250.0
            else -> 100.0
        }
        val pkgDays = when (selectedPkg) {
            "Diamond" -> 30
            "Gold" -> 14
            else -> 7
        }

        AlertDialog(
            onDismissRequest = { if (!submitting) showBoostDialog = false },
            title = { Text("Boost Listing Visibility", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Get featured at the top of the Vibro feed:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(
                        Triple("Silver", "ETB 100 · 7 days", "2x Reach"),
                        Triple("Gold", "ETB 250 · 14 days", "5x Reach"),
                        Triple("Diamond", "ETB 500 · 30 days", "10x Top Placement")
                    ).forEach { (pkg, priceText, perk) ->
                        val active = selectedPkg == pkg
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { selectedPkg = pkg },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(pkg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(perk, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(priceText, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CBE", "Telebirr").forEach { method ->
                            FilterChip(
                                selected = paymentMethod == method,
                                onClick = { paymentMethod = method },
                                label = { Text(method) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = txId,
                        onValueChange = { txId = it },
                        label = { Text("Transaction Reference ID *") },
                        placeholder = { Text("e.g. FT2603...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !submitting && txId.trim().isNotEmpty(),
                    onClick = {
                        coroutineScope.launch {
                            submitting = true
                            onBoostRequest(product.id, selectedPkg, pkgPrice, pkgDays, paymentMethod, txId.trim())
                                .onSuccess {
                                    submitting = false
                                    showBoostDialog = false
                                    Toast.makeText(context, "Boost request submitted for verification!", Toast.LENGTH_LONG).show()
                                }
                                .onFailure {
                                    submitting = false
                                    Toast.makeText(
                                        context,
                                        NetworkManager.toFriendlyMessage(it, "Could not submit boost request. Please try again."),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    }
                ) {
                    Text(if (submitting) "Submitting..." else "Submit Boost")
                }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = { showBoostDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog) {
        val reportReasons = listOf(
            "Spam or Misleading",
            "Suspected Fraud / Scam",
            "Item Already Sold",
            "Wrong Category or Price",
            "Prohibited Item"
        )
        var selectedReason by remember { mutableStateOf(reportReasons.first()) }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report Listing", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Why are you reporting this ad?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    reportReasons.forEach { reason ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedReason = reason }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(reason, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReportDialog = false
                        Toast.makeText(context, "Report submitted ($selectedReason). Thank you!", Toast.LENGTH_LONG).show()
                    }
                ) {
                    Text("Submit Report")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            }
        )
    }
}
