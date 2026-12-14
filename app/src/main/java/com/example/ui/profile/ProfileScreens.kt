package com.example.ui.profile

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.BuildConfig
import com.example.NetworkManager
import com.example.model.Product
import com.example.model.Review
import com.example.model.UserProfile
import com.example.model.formatDisplayPrice
import com.example.util.compressImageUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ProfileOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .padding(vertical = 12.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ProfileListingsPageContent(
    products: List<Product>,
    onProductClick: (String) -> Unit,
    onPostAdClick: () -> Unit = {}
) {
    val uid = NetworkManager.currentUserId
    val myProducts = remember(products, uid) {
        products.filter {
            it.sellerName == "You" || (uid.isNotBlank() && it.sellerId == uid)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("My Listings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${myProducts.size} ads on your account", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onPostAdClick, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Post Ad", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (myProducts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("You haven't posted any ads yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onPostAdClick) { Text("Post Your First Ad") }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(myProducts, key = { it.id }) { prod ->
                    val statusLower = prod.status.lowercase(Locale.US)
                    val statusLabel = when (statusLower) {
                        "active", "live" -> "ACTIVE"
                        "pending_review" -> "UNDER REVIEW"
                        "pending_payment" -> "PAYMENT PENDING"
                        "rejected", "declined" -> "DECLINED"
                        "sold" -> "SOLD"
                        else -> prod.status.uppercase(Locale.US)
                    }
                    val (badgeBg, badgeFg) = when (statusLower) {
                        "active", "live" -> Color(0xFF22C55E).copy(alpha = 0.15f) to Color(0xFF16A34A)
                        "sold" -> Color(0xFF6366F1).copy(alpha = 0.15f) to Color(0xFF4338CA)
                        "rejected", "declined" -> Color(0xFFEF4444).copy(alpha = 0.15f) to Color(0xFFDC2626)
                        else -> Color(0xFFF59E0B).copy(alpha = 0.15f) to Color(0xFFD97706)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onProductClick(prod.id) },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp))) {
                                AsyncImage(
                                    model = prod.imageUrl,
                                    contentDescription = prod.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    error = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(prod.categoryId, prod.title)),
                                    placeholder = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(prod.categoryId, prod.title))
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prod.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatDisplayPrice(prod.price), fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.background(badgeBg, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(statusLabel, color = badgeFg, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("${prod.viewCount} views · ${prod.location}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if ((statusLower == "rejected" || statusLower == "declined") && !prod.rejectionReason.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = prod.rejectionReason,
                                        fontSize = 11.sp,
                                        color = Color(0xFFDC2626),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileBookmarksPageContent(
    products: List<Product>,
    savedProductIds: List<String>,
    onProductClick: (String) -> Unit
) {
    val bookmarkedProducts = remember(products, savedProductIds) {
        products.filter { savedProductIds.contains(it.id) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Saved Favorites", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("${bookmarkedProducts.size} items bookmarked for later", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(modifier = Modifier.height(16.dp))

        if (bookmarkedProducts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No saved bookmarks yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(bookmarkedProducts, key = { it.id }) { prod ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onProductClick(prod.id) },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(70.dp).clip(RoundedCornerShape(8.dp))) {
                                AsyncImage(
                                    model = prod.imageUrl,
                                    contentDescription = prod.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    error = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(prod.categoryId, prod.title)),
                                    placeholder = rememberAsyncImagePainter(model = NetworkManager.getFallbackImageUrl(prod.categoryId, prod.title))
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prod.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatDisplayPrice(prod.price), fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(prod.location, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SellerReviewsPageContent(
    sellerName: String,
    sellerReviews: List<Review>,
    onAddReview: (reviewerName: String, rating: Int, comment: String) -> Unit
) {
    val uid = NetworkManager.currentUserId
    val filteredReviews = remember(sellerReviews, sellerName, uid) {
        sellerReviews.filter {
            (uid.isNotBlank() && it.sellerId == uid) || it.sellerName == sellerName
        }
    }
    val avgRating = if (filteredReviews.isEmpty()) 0f else filteredReviews.map { it.rating }.average().toFloat()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(sellerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    repeat(5) { starIndex ->
                        val isFilled = filteredReviews.isNotEmpty() && starIndex < Math.round(avgRating)
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isFilled) Color(0xFFFBBF24) else Color.LightGray,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (filteredReviews.isEmpty()) "No reviews received yet" else String.format(Locale.US, "%.1f out of 5.0 (%d reviews)", avgRating, filteredReviews.size),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text("Buyer Feedback (${filteredReviews.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))

        if (filteredReviews.isEmpty()) {
            Text("Reviews from buyers who rate your profile will appear here.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            filteredReviews.forEach { rev ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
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
                                    Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(rev.comment, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(rev.timeAgo, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileScreenContent(
    myAdsCount: Int,
    savedCount: Int,
    isLoggedIn: Boolean,
    userName: String,
    userEmail: String,
    userCity: String,
    userProfile: UserProfile? = null,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onUpdateProfile: suspend (name: String, city: String, phone: String, bio: String, storeName: String, avatarUrl: String?) -> Result<Unit>,
    products: List<Product>,
    savedProductIds: List<String>,
    onProductClick: (String) -> Unit,
    sellerReviews: List<Review>,
    onAddReview: (reviewerName: String, rating: Int, comment: String) -> Unit,
    onPostAdClick: () -> Unit,
    onManualCheckForUpdates: () -> Unit = {},
    currentThemeMode: String = "system",
    onThemeModeChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var activeSubPage by remember { mutableStateOf<String?>(null) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = activeSubPage != null) {
        activeSubPage = null
    }

    when (activeSubPage) {
        "listings" -> {
            Column(modifier = Modifier.fillMaxSize()) {
                IconButton(onClick = { activeSubPage = null }, modifier = Modifier.padding(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                ProfileListingsPageContent(products = products, onProductClick = onProductClick, onPostAdClick = onPostAdClick)
            }
        }
        "bookmarks" -> {
            Column(modifier = Modifier.fillMaxSize()) {
                IconButton(onClick = { activeSubPage = null }, modifier = Modifier.padding(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                ProfileBookmarksPageContent(products = products, savedProductIds = savedProductIds, onProductClick = onProductClick)
            }
        }
        "reviews" -> {
            Column(modifier = Modifier.fillMaxSize()) {
                IconButton(onClick = { activeSubPage = null }, modifier = Modifier.padding(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                SellerReviewsPageContent(sellerName = userName.ifEmpty { "You" }, sellerReviews = sellerReviews, onAddReview = onAddReview)
            }
        }
        else -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            val avatar = userProfile?.profileImageUrl.orEmpty()
                            if (isLoggedIn && avatar.isNotBlank()) {
                                AsyncImage(model = avatar, contentDescription = userName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Text(
                                    text = if (isLoggedIn && userName.isNotEmpty()) userName.take(1).uppercase() else "G",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isLoggedIn) userName else "Guest User",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (isLoggedIn && userProfile?.isVerified == true) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.Default.Verified, contentDescription = "Verified", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (isLoggedIn && !userProfile?.storeName.isNullOrBlank()) {
                            Text(userProfile!!.storeName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            text = if (isLoggedIn) userEmail else "Sign in to publish public ads and chat",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isLoggedIn && userCity.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(userCity, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (isLoggedIn) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { showEditProfileDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Profile", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier.weight(1f).clickable { activeSubPage = "listings" },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$myAdsCount", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("My Listings", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f).clickable { activeSubPage = "bookmarks" },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$savedCount", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("Saved Items", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column {
                        ProfileOptionRow(
                            icon = Icons.Default.ListAlt,
                            title = "My Active Listings",
                            subtitle = "Manage status, edits, and boosts",
                            onClick = { activeSubPage = "listings" }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ProfileOptionRow(
                            icon = Icons.Default.BookmarkBorder,
                            title = "Saved Favorites",
                            subtitle = "Synced across your devices",
                            onClick = { activeSubPage = "bookmarks" }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ProfileOptionRow(
                            icon = Icons.Default.Star,
                            title = "Seller Reviews",
                            subtitle = "View buyer ratings and feedback",
                            onClick = { activeSubPage = "reviews" }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ProfileOptionRow(
                            icon = Icons.Default.SystemUpdate,
                            title = "Check for Updates",
                            subtitle = "Vibro Marketplace v${BuildConfig.VERSION_NAME}",
                            onClick = onManualCheckForUpdates
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("App Theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (modeKey, label) ->
                                val isSelected = currentThemeMode == modeKey
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onThemeModeChange(modeKey) },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                if (isLoggedIn) {
                    OutlinedButton(
                        onClick = onSignOutClick,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onSignInClick,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign In or Register", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showEditProfileDialog) {
        var editName by remember { mutableStateOf(userProfile?.name?.ifBlank { userName } ?: userName) }
        var editCity by remember { mutableStateOf(userProfile?.location?.ifBlank { userCity } ?: userCity) }
        var editPhone by remember { mutableStateOf(userProfile?.phoneNumber.orEmpty()) }
        var editStore by remember { mutableStateOf(userProfile?.storeName.orEmpty()) }
        var editBio by remember { mutableStateOf(userProfile?.bio.orEmpty()) }
        var editAvatar by remember { mutableStateOf(userProfile?.profileImageUrl.orEmpty()) }
        var uploadingAvatar by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }

        val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                coroutineScope.launch {
                    uploadingAvatar = true
                    val url = withContext(Dispatchers.IO) {
                        val bytes = compressImageUri(context, uri)
                        if (bytes != null) NetworkManager.uploadAdImage(bytes) else null
                    }
                    uploadingAvatar = false
                    if (!url.isNullOrBlank()) {
                        editAvatar = url
                        Toast.makeText(context, "Avatar uploaded!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Avatar upload failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { if (!saving) showEditProfileDialog = false },
            title = { Text("Edit Profile", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable(enabled = !uploadingAvatar) { avatarPicker.launch("image/*") },
                            contentAlignment = Alignment.Center
                        ) {
                            if (editAvatar.isNotBlank()) {
                                AsyncImage(model = editAvatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Default.AddAPhoto, contentDescription = "Pick avatar", tint = MaterialTheme.colorScheme.primary)
                            }
                            if (uploadingAvatar) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            }
                        }
                        TextButton(onClick = { avatarPicker.launch("image/*") }, enabled = !uploadingAvatar) {
                            Text(if (uploadingAvatar) "Uploading..." else "Change Avatar")
                        }
                    }

                    OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = editCity, onValueChange = { editCity = it }, label = { Text("City / Area") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Phone Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = editStore, onValueChange = { editStore = it }, label = { Text("Store / Business Name (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = editBio, onValueChange = { editBio = it }, label = { Text("Bio") }, modifier = Modifier.fillMaxWidth().height(80.dp))
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving && !uploadingAvatar && editName.trim().isNotEmpty(),
                    onClick = {
                        coroutineScope.launch {
                            saving = true
                            onUpdateProfile(editName.trim(), editCity.trim(), editPhone.trim(), editBio.trim(), editStore.trim(), editAvatar.takeIf { it.isNotBlank() })
                                .onSuccess {
                                    saving = false
                                    showEditProfileDialog = false
                                    Toast.makeText(context, "Profile saved to cloud!", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure {
                                    saving = false
                                    Toast.makeText(
                                        context,
                                        NetworkManager.toFriendlyMessage(it, "Could not update your profile. Please try again."),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    }
                ) {
                    Text(if (saving) "Saving..." else "Save")
                }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { showEditProfileDialog = false }) { Text("Cancel") }
            }
        )
    }
}
