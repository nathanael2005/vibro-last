package com.example.ui.seller

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.NetworkManager
import com.example.data.remote.MarketplaceRepository
import com.example.model.Product
import com.example.model.Review
import com.example.model.UserProfile
import com.example.model.formatDisplayPrice
import com.example.util.getProductImages
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SellerProfileScreen(
    sellerId: String,
    sellerName: String,
    products: List<Product>,
    isLoggedIn: Boolean,
    onBackClick: () -> Unit,
    onProductClick: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var remoteProfile by remember { mutableStateOf<UserProfile?>(null) }
    var remoteReviews by remember { mutableStateOf<List<Review>>(emptyList()) }
    var selectedTab by remember { mutableStateOf(0) }
    var showReviewDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sellerId) {
        if (sellerId.isNotBlank()) {
            remoteProfile = MarketplaceRepository.fetchSellerProfile(sellerId)
            remoteReviews = MarketplaceRepository.fetchReviewsForSeller(sellerId)
        }
    }

    val displayName = remoteProfile?.storeName?.takeIf { it.isNotBlank() }
        ?: remoteProfile?.name?.takeIf { it.isNotBlank() }
        ?: sellerName.ifBlank { "Vibro Seller" }
    val sellerProducts = remember(products, sellerId, sellerName) {
        products.filter {
            if (sellerId.isNotBlank()) it.sellerId == sellerId else it.sellerName == sellerName
        }
    }

    val totalRatings = remoteReviews.size
    val avgRating = if (remoteReviews.isEmpty()) (remoteProfile?.rating?.toFloat() ?: 0.0f) else remoteReviews.map { it.rating }.average().toFloat()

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
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Seller Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (isLoggedIn && sellerId.isNotBlank() && sellerId != NetworkManager.currentUserId) {
                    TextButton(onClick = { showReviewDialog = true }) {
                        Text("Write Review", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                val avatar = remoteProfile?.profileImageUrl.orEmpty()
                if (avatar.isNotBlank()) {
                    AsyncImage(model = avatar, contentDescription = displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(
                        text = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (remoteProfile?.isVerified == true) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Verified Seller", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                val loc = remoteProfile?.location.orEmpty()
                if (loc.isNotBlank()) {
                    if (remoteProfile?.isVerified == true) Spacer(modifier = Modifier.width(10.dp))
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(loc, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }

            if (!remoteProfile?.bio.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(remoteProfile!!.bio, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(5) { starIndex ->
                    val isFilled = totalRatings > 0 && starIndex < Math.round(avgRating)
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = if (isFilled) Color(0xFFFBBF24) else Color.LightGray,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (totalRatings == 0) "No reviews yet" else String.format(Locale.US, "%.1f (%d reviews)", avgRating, totalRatings),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (totalRatings == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Listings (${sellerProducts.size})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Reviews (${remoteReviews.size})") })
        }

        if (selectedTab == 0) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sellerProducts.chunked(2)) { rowProducts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowProducts.forEach { product ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.weight(1f).clickable { onProductClick(product.id) }
                            ) {
                                Column {
                                    AsyncImage(
                                        model = coil.request.ImageRequest.Builder(context)
                                            .data(com.example.util.getThumbnailUrl(getProductImages(product).firstOrNull() ?: product.imageUrl))
                                            .size(360, 360)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = product.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(120.dp),
                                        error = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(product.categoryId, product.title)),
                                        placeholder = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(product.categoryId, product.title))
                                    )
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(product.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(formatDisplayPrice(product.price), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                        if (rowProducts.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (remoteReviews.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No reviews yet for this seller.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(remoteReviews) { rev ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rev.reviewerName, fontWeight = FontWeight.Bold)
                                    Row {
                                        repeat(rev.rating) {
                                            Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(rev.comment, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(rev.timeAgo, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReviewDialog) {
        var rating by remember { mutableStateOf(5) }
        var comment by remember { mutableStateOf("") }
        var submitting by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!submitting) showReviewDialog = false },
            title = { Text("Review $displayName", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rating: ", fontWeight = FontWeight.Bold)
                        repeat(5) { idx ->
                            val star = idx + 1
                            IconButton(onClick = { rating = star }) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = if (star <= rating) Color(0xFFFBBF24) else Color.LightGray)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it },
                        label = { Text("Share your experience") },
                        modifier = Modifier.fillMaxWidth().height(90.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !submitting && comment.trim().isNotEmpty(),
                    onClick = {
                        coroutineScope.launch {
                            submitting = true
                            MarketplaceRepository.submitReview(sellerId, rating, comment.trim())
                                .onSuccess { newReview ->
                                    submitting = false
                                    showReviewDialog = false
                                    remoteReviews = listOf(newReview) + remoteReviews
                                    Toast.makeText(context, "Review posted!", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure {
                                    submitting = false
                                    Toast.makeText(
                                        context,
                                        NetworkManager.toFriendlyMessage(it, "Could not submit your review. Please try again."),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    }
                ) {
                    Text(if (submitting) "Posting..." else "Submit")
                }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = { showReviewDialog = false }) { Text("Cancel") }
            }
        )
    }
}
