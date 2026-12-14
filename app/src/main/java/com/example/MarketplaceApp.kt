package com.example

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.AdDraftStore
import com.example.data.local.ProductPersistence
import com.example.data.remote.MarketplaceRepository
import com.example.model.AppNotification
import com.example.model.ChatThread
import com.example.model.Product
import com.example.model.RemoteCategory
import com.example.model.Review
import com.example.model.UserProfile
import com.example.ui.auth.LoginScreen
import com.example.ui.auth.SplashScreen
import com.example.ui.auth.WelcomeOnboardingScreen
import com.example.ui.chat.ChatsScreenContent
import com.example.ui.components.MarketplaceBottomNav
import com.example.ui.components.UpdateDialog
import com.example.ui.home.HomeScreenContent
import com.example.ui.product.ProductDetailScreen
import com.example.ui.profile.ProfileScreenContent
import com.example.ui.saved.SavedScreenContent
import com.example.ui.search.AdvancedSearchScreen
import com.example.ui.sell.PostAdDialog
import com.example.ui.sell.PostAdSubmission
import com.example.util.rememberIsOnline
import com.example.ui.seller.SellerProfileScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val SPLASH_ROUTE = "splash"
const val WELCOME_ROUTE = "welcome"
const val LOGIN_ROUTE = "login"
const val MAIN_SHELL_ROUTE = "main"
const val PRODUCT_DETAIL_ROUTE = "product/{productId}"
const val SELLER_PROFILE_ROUTE = "seller_profile/{sellerId}/{sellerName}"

fun createProductDetailRoute(id: String) = "product/${Uri.encode(id)}"
fun createSellerProfileRoute(sellerId: String, sellerName: String): String {
    val safeId = sellerId.ifBlank { "none" }
    val safeName = sellerName.ifBlank { "Seller" }
    return "seller_profile/${Uri.encode(safeId)}/${Uri.encode(safeName)}"
}

@Composable
fun MarketplaceApp() {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("vibro_prefs", Context.MODE_PRIVATE) }
    var themeMode by remember { mutableStateOf(sharedPrefs.getString("app_theme_mode", "system") ?: "system") }

    val systemInDark = isSystemInDarkTheme()
    val useDarkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemInDark
    }

    MyApplicationTheme(darkTheme = useDarkTheme) {
        Surface(modifier = Modifier.fillMaxSize()) {
            val navController = rememberNavController()
            val coroutineScope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                NetworkManager.initialize(context.applicationContext)
                AdDraftStore.loadDraft(context.applicationContext)
            }

            val products = remember {
                val cached = ProductPersistence.loadProducts(context).orEmpty()
                mutableStateListOf<Product>().apply { addAll(cached) }
            }
            val remoteCategories = remember { mutableStateListOf<RemoteCategory>() }
            val notifications = remember { mutableStateListOf<AppNotification>() }
            val sellerReviews = remember { mutableStateListOf<Review>() }
            val chats = remember { mutableStateListOf<ChatThread>() }
            val savedProductIds = remember {
                val savedSet = sharedPrefs.getStringSet("saved_product_ids", null)
                mutableStateListOf<String>().apply {
                    if (savedSet != null) addAll(savedSet)
                }
            }

            LaunchedEffect(savedProductIds.size, savedProductIds.toList()) {
                sharedPrefs.edit().putStringSet("saved_product_ids", savedProductIds.toSet()).apply()
            }

            // Auth & User Profile State
            var isLoggedIn by remember {
                mutableStateOf(
                    sharedPrefs.getBoolean("is_logged_in", false) &&
                        NetworkManager.hasAuthenticatedSession
                )
            }
            var userName by remember {
                mutableStateOf(sharedPrefs.getString("user_name", "Guest User") ?: "Guest User")
            }
            var userEmail by remember {
                mutableStateOf(sharedPrefs.getString("user_email", "guest@example.com") ?: "guest@example.com")
            }
            var userCity by remember {
                mutableStateOf(sharedPrefs.getString("user_city", "Addis Ababa") ?: "Addis Ababa")
            }
            var userProfile by remember { mutableStateOf<UserProfile?>(null) }

            val onSignIn: (String, String, String, String) -> Unit = { _, email, name, city ->
                val cleanName = name.ifEmpty { email.substringBefore("@") }
                val cleanCity = city.ifEmpty { "Addis Ababa" }
                sharedPrefs.edit()
                    .putBoolean("is_logged_in", true)
                    .putString("user_email", email)
                    .putString("user_name", cleanName)
                    .putString("user_city", cleanCity)
                    .apply()
                isLoggedIn = true
                userEmail = email
                userName = cleanName
                userCity = cleanCity
            }

            val onSignOut: () -> Unit = {
                NetworkManager.clearAuthToken()
                sharedPrefs.edit()
                    .putBoolean("is_logged_in", false)
                    .putString("user_email", "guest@example.com")
                    .putString("user_name", "Guest User")
                    .putString("user_city", "Addis Ababa")
                    .apply()
                isLoggedIn = false
                userEmail = "guest@example.com"
                userName = "Guest User"
                userCity = "Addis Ababa"
                userProfile = null
                chats.clear()
                notifications.clear()
            }

            // GitHub App Update Checker
            val currentVersion = remember(context) {
                try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
                } catch (_: Exception) {
                    BuildConfig.VERSION_NAME
                }
            }
            var updateInfo by remember { mutableStateOf<GitHubUpdateManager.UpdateInfo?>(null) }
            var showUpdateDialog by remember { mutableStateOf(false) }
            var downloadProgress by remember { mutableStateOf<GitHubUpdateManager.DownloadProgress?>(null) }
            var isDownloading by remember { mutableStateOf(false) }

            val startUpdateDownload: (GitHubUpdateManager.UpdateInfo) -> Unit = { info ->
                if (!isDownloading) {
                    coroutineScope.launch {
                        isDownloading = true
                        downloadProgress = GitHubUpdateManager.DownloadProgress(0f, 0L, info.apkSize, 0L)
                        val apkFile = GitHubUpdateManager.downloadApk(context, info.downloadUrl) { progress ->
                            downloadProgress = progress
                        }
                        isDownloading = false
                        if (apkFile != null) {
                            showUpdateDialog = false
                            GitHubUpdateManager.installApk(context, apkFile)
                        } else {
                            Toast.makeText(context, "Failed to download update APK.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                val info = GitHubUpdateManager.checkForUpdates(currentVersion)
                if (info != null && info.hasUpdate) {
                    updateInfo = info
                    showUpdateDialog = true
                    if (GitHubUpdateManager.isOnWifi(context)) {
                        startUpdateDownload(info)
                    }
                }
            }

            val onManualCheckForUpdates: () -> Unit = {
                Toast.makeText(context, "Checking for updates...", Toast.LENGTH_SHORT).show()
                coroutineScope.launch {
                    val info = GitHubUpdateManager.checkForUpdates(currentVersion)
                    if (info != null) {
                        if (info.hasUpdate) {
                            updateInfo = info
                            showUpdateDialog = true
                            if (GitHubUpdateManager.isOnWifi(context)) {
                                startUpdateDownload(info)
                            }
                        } else {
                            Toast.makeText(context, "Vibro is up-to-date! (v$currentVersion)", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(context, "Failed to check updates. Check your connection.", Toast.LENGTH_LONG).show()
                    }
                }
            }

            var refreshTrigger by remember { mutableStateOf(0) }
            var isSyncing by remember { mutableStateOf(false) }
            val isOnline by rememberIsOnline()

            // Re-validate stored auth session on startup
            LaunchedEffect(Unit) {
                NetworkManager.initialize(context.applicationContext)
                if (NetworkManager.ensureValidSession()) {
                    isLoggedIn = true
                    val uid = NetworkManager.currentUserId
                    if (uid.isNotBlank()) {
                        val prof = NetworkManager.fetchUserProfile(uid)
                        if (prof != null) {
                            userProfile = prof
                            if (prof.name.isNotBlank()) userName = prof.name
                            if (prof.location.isNotBlank()) userCity = prof.location
                            if (prof.email.isNotBlank()) userEmail = prof.email
                        }
                    }
                } else if (isLoggedIn) {
                    onSignOut()
                }
            }

            // Live Supabase Sync Loop (Categories, Public Products, Favorites, Chats, Notifications, Reviews)
            LaunchedEffect(refreshTrigger, isLoggedIn, isOnline) {
                while (true) {
                    if (NetworkManager.isSupabaseConfigured && isOnline) {
                        isSyncing = true
                        if (remoteCategories.isEmpty()) {
                            val cats = MarketplaceRepository.fetchCategories()
                            if (cats.isNotEmpty()) {
                                remoteCategories.clear()
                                remoteCategories.addAll(cats)
                            }
                        }

                        val productsResult = MarketplaceRepository.fetchPublicAndMyProducts(remoteCategories)
                        productsResult.onSuccess { remoteList ->
                            products.clear()
                            products.addAll(remoteList)
                            ProductPersistence.saveProducts(context, remoteList)
                        }

                        if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                            val uid = NetworkManager.currentUserId
                            if (userProfile == null && uid.isNotBlank()) {
                                userProfile = NetworkManager.fetchUserProfile(uid)
                            }

                            val remoteFavs = MarketplaceRepository.fetchFavoriteProductIds()
                            if (remoteFavs.isNotEmpty() || savedProductIds.isNotEmpty()) {
                                // Keep union if user favorited offline, or replace with server state
                                if (remoteFavs.isNotEmpty()) {
                                    savedProductIds.clear()
                                    savedProductIds.addAll(remoteFavs)
                                }
                            }

                            val remoteChats = MarketplaceRepository.fetchConversationsAndMessages(products)
                            chats.clear()
                            chats.addAll(remoteChats)

                            val remoteNotifs = MarketplaceRepository.fetchNotifications()
                            notifications.clear()
                            notifications.addAll(remoteNotifs)

                            if (uid.isNotBlank()) {
                                val myReviews = MarketplaceRepository.fetchReviewsForSeller(uid)
                                sellerReviews.clear()
                                sellerReviews.addAll(myReviews)
                            }
                        }
                        isSyncing = false
                    } else {
                        isSyncing = false
                    }
                    delay(12000)
                }
            }

            NavHost(
                navController = navController,
                startDestination = SPLASH_ROUTE,
                enterTransition = { fadeIn() },
                exitTransition = { fadeOut() },
                popEnterTransition = { fadeIn() },
                popExitTransition = { fadeOut() }
            ) {
                composable(route = SPLASH_ROUTE) {
                    SplashScreen(
                        onNavigationNext = {
                            val isFirstTime = sharedPrefs.getBoolean("is_first_time", true)
                            val target = if (isFirstTime) WELCOME_ROUTE else MAIN_SHELL_ROUTE
                            navController.navigate(target) {
                                popUpTo(SPLASH_ROUTE) { inclusive = true }
                            }
                        }
                    )
                }

                composable(route = WELCOME_ROUTE) {
                    WelcomeOnboardingScreen(
                        onGetStarted = {
                            sharedPrefs.edit().putBoolean("is_first_time", false).apply()
                            navController.navigate(LOGIN_ROUTE) {
                                popUpTo(WELCOME_ROUTE) { inclusive = true }
                            }
                        },
                        onSkip = {
                            sharedPrefs.edit().putBoolean("is_first_time", false).apply()
                            navController.navigate(MAIN_SHELL_ROUTE) {
                                popUpTo(WELCOME_ROUTE) { inclusive = true }
                            }
                        }
                    )
                }

                composable(route = LOGIN_ROUTE) {
                    LoginScreen(
                        onLoginSuccess = { uid, email, name, city ->
                            onSignIn(uid, email, name, city)
                            refreshTrigger++
                            navController.navigate(MAIN_SHELL_ROUTE) {
                                popUpTo(LOGIN_ROUTE) { inclusive = true }
                            }
                        },
                        onSkip = {
                            navController.navigate(MAIN_SHELL_ROUTE) {
                                popUpTo(LOGIN_ROUTE) { inclusive = true }
                            }
                        }
                    )
                }

                composable(route = MAIN_SHELL_ROUTE) {
                    MainContainerScreen(
                        products = products,
                        savedProductIds = savedProductIds,
                        remoteCategories = remoteCategories,
                        notifications = notifications,
                        isSyncing = isSyncing,
                        isOnline = isOnline,
                        chats = chats,
                        isLoggedIn = isLoggedIn,
                        userName = userName,
                        userEmail = userEmail,
                        userCity = userCity,
                        userProfile = userProfile,
                        onSignInClick = {
                            if (!NetworkManager.isDeviceOnline(context)) {
                                Toast.makeText(
                                    context,
                                    "You're offline. Connect to the internet to sign in or create an account.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                navController.navigate(LOGIN_ROUTE)
                            }
                        },
                        onSignOutClick = {
                            onSignOut()
                            Toast.makeText(context, "Signed out.", Toast.LENGTH_SHORT).show()
                        },
                        onUpdateProfile = { name, city, phone, bio, storeName, avatarUrl ->
                            val updated = NetworkManager.updateMyProfile(name, city, phone, bio, storeName, avatarUrl)
                            if (updated != null) {
                                userProfile = updated
                                userName = updated.name
                                userCity = updated.location.ifBlank { city }
                                sharedPrefs.edit().putString("user_name", userName).putString("user_city", userCity).apply()
                                Result.success(Unit)
                            } else {
                                Result.failure(Exception("Could not save profile. Please check your connection."))
                            }
                        },
                        onProductClick = { id -> navController.navigate(createProductDetailRoute(id)) },
                        onRefreshFeed = { refreshTrigger++ },
                        onFavoriteToggle = { prodId ->
                            val currentlySaved = savedProductIds.contains(prodId)
                            if (currentlySaved) savedProductIds.remove(prodId) else savedProductIds.add(prodId)
                            if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                                coroutineScope.launch {
                                    MarketplaceRepository.setFavorite(prodId, !currentlySaved)
                                }
                            }
                        },
                        onPublishAd = { submission ->
                            val result = MarketplaceRepository.submitAdSdui(
                                context = context,
                                editingProductId = null,
                                title = submission.title,
                                numericPrice = submission.numericPrice,
                                negotiableMode = submission.negotiableMode,
                                categoryId = submission.categoryId,
                                location = submission.location,
                                displayCondition = submission.condition,
                                description = submission.description,
                                imagesMeta = submission.imagesMeta,
                                specifications = submission.specifications,
                                deliveryOptions = submission.deliveryOptions,
                                videoUrl = submission.videoUrl,
                                contactPhone = submission.contactPhone,
                                promoPlanId = submission.promoPlanId,
                                categories = remoteCategories
                            )
                            result.onSuccess { newProd ->
                                products.removeAll { it.id == newProd.id }
                                products.add(0, newProd)
                                ProductPersistence.saveProducts(context, products)
                                refreshTrigger++
                            }
                            result
                        },
                        onMarkNotificationRead = { notifId ->
                            val idx = notifications.indexOfFirst { it.id == notifId }
                            if (idx != -1) notifications[idx] = notifications[idx].copy(isRead = true)
                            coroutineScope.launch { MarketplaceRepository.markNotificationRead(notifId) }
                        },
                        onMarkAllNotificationsRead = {
                            for (i in notifications.indices) {
                                notifications[i] = notifications[i].copy(isRead = true)
                            }
                            coroutineScope.launch { MarketplaceRepository.markAllNotificationsRead() }
                        },
                        onThreadOpened = { threadId ->
                            val idx = chats.indexOfFirst { it.id == threadId }
                            if (idx != -1) {
                                chats[idx] = chats[idx].copy(unreadCount = 0)
                            }
                            coroutineScope.launch { MarketplaceRepository.markConversationRead(threadId) }
                        },
                        onSendChatMessage = { threadId, text ->
                            val idx = chats.indexOfFirst { it.id == threadId }
                            if (idx != -1) {
                                val thread = chats[idx]
                                coroutineScope.launch {
                                    MarketplaceRepository.sendMessageInThread(thread, text)
                                        .onSuccess { newMsg ->
                                            val curIdx = chats.indexOfFirst { it.id == threadId }
                                            if (curIdx != -1) {
                                                val cur = chats[curIdx]
                                                chats[curIdx] = cur.copy(
                                                    lastMessage = text,
                                                    time = "Just now",
                                                    messages = cur.messages + newMsg
                                                )
                                            }
                                        }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                NetworkManager.toFriendlyMessage(it, "Could not send message. Please try again."),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                }
                            }
                        },
                        onRefreshChats = {
                            if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                                coroutineScope.launch {
                                    val fresh = MarketplaceRepository.fetchConversationsAndMessages(products)
                                    chats.clear()
                                    chats.addAll(fresh)
                                }
                            }
                        },
                        sellerReviews = sellerReviews,
                        onAddReview = { _, _, _ -> },
                        onManualCheckForUpdates = onManualCheckForUpdates,
                        currentThemeMode = themeMode,
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            sharedPrefs.edit().putString("app_theme_mode", mode).apply()
                        }
                    )
                }

                composable(
                    route = PRODUCT_DETAIL_ROUTE,
                    arguments = listOf(navArgument("productId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val productId = Uri.decode(backStackEntry.arguments?.getString("productId") ?: "")
                    val product = products.find { it.id == productId }

                    if (product != null) {
                        val isLiked = savedProductIds.contains(product.id)
                        ProductDetailScreen(
                            product = product,
                            isLiked = isLiked,
                            isLoggedIn = isLoggedIn && NetworkManager.hasAuthenticatedSession,
                            remoteCategories = remoteCategories,
                            onBackClick = { navController.popBackStack() },
                            onFavoriteToggle = {
                                if (isLiked) savedProductIds.remove(product.id) else savedProductIds.add(product.id)
                                if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                                    coroutineScope.launch {
                                        MarketplaceRepository.setFavorite(product.id, !isLiked)
                                    }
                                }
                            },
                            onStartChat = { messageText ->
                                if (!isLoggedIn || !NetworkManager.hasAuthenticatedSession) {
                                    Toast.makeText(context, "Sign in to chat with sellers", Toast.LENGTH_LONG).show()
                                    navController.navigate(LOGIN_ROUTE)
                                } else {
                                    coroutineScope.launch {
                                        MarketplaceRepository.startOrSendProductMessage(product, messageText)
                                            .onSuccess { thread ->
                                                val existingIdx = chats.indexOfFirst { it.id == thread.id }
                                                if (existingIdx != -1) {
                                                    val cur = chats[existingIdx]
                                                    chats[existingIdx] = cur.copy(
                                                        lastMessage = messageText,
                                                        time = "Just now",
                                                        messages = cur.messages + thread.messages
                                                    )
                                                } else {
                                                    chats.add(0, thread)
                                                }
                                                Toast.makeText(context, "Message sent! Check your Inbox.", Toast.LENGTH_SHORT).show()
                                            }
                                            .onFailure {
                                                Toast.makeText(
                                                    context,
                                                    NetworkManager.toFriendlyMessage(it, "Could not start chat. Please try again."),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                    }
                                }
                            },
                            products = products,
                            onProductClick = { id -> navController.navigate(createProductDetailRoute(id)) },
                            sellerReviews = sellerReviews,
                            onUpdateProduct = { prodId, submission ->
                                val res = MarketplaceRepository.submitAdSdui(
                                    context = context,
                                    editingProductId = prodId,
                                    title = submission.title,
                                    numericPrice = submission.numericPrice,
                                    negotiableMode = submission.negotiableMode,
                                    categoryId = submission.categoryId,
                                    location = submission.location,
                                    displayCondition = submission.condition,
                                    description = submission.description,
                                    imagesMeta = submission.imagesMeta,
                                    specifications = submission.specifications,
                                    deliveryOptions = submission.deliveryOptions,
                                    videoUrl = submission.videoUrl,
                                    contactPhone = submission.contactPhone,
                                    promoPlanId = submission.promoPlanId,
                                    categories = remoteCategories
                                )
                                res.onSuccess { updated ->
                                    val idx = products.indexOfFirst { it.id == updated.id }
                                    if (idx != -1) products[idx] = updated
                                    ProductPersistence.saveProducts(context, products)
                                }
                                res
                            },
                            onChangeStatus = { prod, newStatus ->
                                val res = MarketplaceRepository.updateProduct(
                                    productId = prod.id,
                                    updates = mapOf("status" to newStatus),
                                    categories = remoteCategories
                                )
                                res.fold(
                                    onSuccess = {
                                        val idx = products.indexOfFirst { it.id == prod.id }
                                        if (idx != -1) products[idx] = products[idx].copy(status = newStatus)
                                        ProductPersistence.saveProducts(context, products)
                                        Result.success(Unit)
                                    },
                                    onFailure = { Result.failure(it) }
                                )
                            },
                            onDeleteProduct = { toDelete ->
                                val res = MarketplaceRepository.deleteProduct(toDelete.id)
                                res.onSuccess {
                                    products.removeAll { it.id == toDelete.id }
                                    savedProductIds.remove(toDelete.id)
                                    ProductPersistence.saveProducts(context, products)
                                }
                                res
                            },
                            onBoostRequest = { prodId, pkg, priceEtb, days, method, txId ->
                                MarketplaceRepository.submitBoostRequest(prodId, pkg, priceEtb, days, method, txId)
                            },
                            onViewTracked = { prod ->
                                coroutineScope.launch { MarketplaceRepository.incrementViewCount(prod) }
                            },
                            onSellerClick = { sellerId, sellerName ->
                                navController.navigate(createSellerProfileRoute(sellerId, sellerName))
                            }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Listing not found")
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(onClick = { navController.popBackStack() }) { Text("Go Back") }
                            }
                        }
                    }
                }

                composable(
                    route = SELLER_PROFILE_ROUTE,
                    arguments = listOf(
                        navArgument("sellerId") { type = NavType.StringType },
                        navArgument("sellerName") { type = NavType.StringType }
                    )
                ) { backStackEntry ->
                    val rawSellerId = Uri.decode(backStackEntry.arguments?.getString("sellerId") ?: "")
                    val sellerId = if (rawSellerId == "none") "" else rawSellerId
                    val sellerName = Uri.decode(backStackEntry.arguments?.getString("sellerName") ?: "")
                    SellerProfileScreen(
                        sellerId = sellerId,
                        sellerName = sellerName,
                        products = products,
                        isLoggedIn = isLoggedIn && NetworkManager.hasAuthenticatedSession,
                        onBackClick = { navController.popBackStack() },
                        onProductClick = { id -> navController.navigate(createProductDetailRoute(id)) }
                    )
                }
            }

            if (showUpdateDialog && updateInfo != null) {
                UpdateDialog(
                    updateInfo = updateInfo!!,
                    isDownloading = isDownloading,
                    downloadProgress = downloadProgress,
                    onDismiss = { if (!isDownloading) showUpdateDialog = false },
                    onUpdateClick = { startUpdateDownload(updateInfo!!) }
                )
            }
        }
    }
}

@Composable
fun MainContainerScreen(
    products: MutableList<Product>,
    savedProductIds: MutableList<String>,
    remoteCategories: List<RemoteCategory>,
    notifications: List<AppNotification>,
    isSyncing: Boolean,
    isOnline: Boolean = true,
    chats: MutableList<ChatThread>,
    isLoggedIn: Boolean,
    userName: String,
    userEmail: String,
    userCity: String,
    userProfile: UserProfile?,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onUpdateProfile: suspend (name: String, city: String, phone: String, bio: String, storeName: String, avatarUrl: String?) -> Result<Unit>,
    onProductClick: (String) -> Unit,
    onRefreshFeed: () -> Unit,
    onFavoriteToggle: (String) -> Unit,
    onPublishAd: suspend (PostAdSubmission) -> Result<Product>,
    onMarkNotificationRead: (String) -> Unit,
    onMarkAllNotificationsRead: () -> Unit,
    onThreadOpened: (String) -> Unit,
    onSendChatMessage: (String, String) -> Unit,
    onRefreshChats: () -> Unit,
    sellerReviews: List<Review>,
    onAddReview: (reviewerName: String, rating: Int, comment: String) -> Unit,
    onManualCheckForUpdates: () -> Unit = {},
    currentThemeMode: String = "system",
    onThemeModeChange: (String) -> Unit = {}
) {
    var activeTab by remember { mutableStateOf("home") }
    var showPostAdDialog by remember { mutableStateOf(false) }
    var showLoginRequiredDialog by remember { mutableStateOf(false) }
    var showAdvancedSearch by remember { mutableStateOf(false) }
    var lastBackPressTime by remember { mutableStateOf(0L) }
    val context = LocalContext.current

    val unreadChatsCount = remember(chats.toList()) { chats.sumOf { it.unreadCount } }

    BackHandler(enabled = !showAdvancedSearch && !showPostAdDialog && !showLoginRequiredDialog) {
        if (activeTab != "home") {
            activeTab = "home"
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressTime < 2000L) {
                (context as? android.app.Activity)?.finish()
            } else {
                lastBackPressTime = now
                Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (showAdvancedSearch) {
        AdvancedSearchScreen(
            products = products,
            onProductClick = onProductClick,
            onClose = { showAdvancedSearch = false }
        )
    } else {
        Scaffold(
            bottomBar = {
                MarketplaceBottomNav(
                    activeTab = activeTab,
                    unreadChatsCount = unreadChatsCount,
                    onTabSelected = { activeTab = it },
                    onPostAdClick = {
                        if (!isOnline) {
                            Toast.makeText(context, "You're offline. Connect to the internet to post a new ad.", Toast.LENGTH_LONG).show()
                        } else if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                            showPostAdDialog = true
                        } else {
                            showLoginRequiredDialog = true
                        }
                    }
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                when (activeTab) {
                    "home" -> HomeScreenContent(
                        products = products,
                        savedProductIds = savedProductIds,
                        remoteCategories = remoteCategories,
                        notifications = notifications,
                        isSyncing = isSyncing,
                        isOnline = isOnline,
                        onMarkNotificationRead = onMarkNotificationRead,
                        onMarkAllNotificationsRead = onMarkAllNotificationsRead,
                        onFavoriteToggle = onFavoriteToggle,
                        onProductClick = onProductClick,
                        onRefreshFeed = onRefreshFeed,
                        onSearchClick = { showAdvancedSearch = true }
                    )
                    "saved" -> SavedScreenContent(
                        products = products,
                        savedProductIds = savedProductIds,
                        onProductClick = onProductClick,
                        onRemoveFavorite = onFavoriteToggle
                    )
                    "chats" -> {
                        if (!isLoggedIn || !NetworkManager.hasAuthenticatedSession) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Default.Forum,
                                        contentDescription = null,
                                        modifier = Modifier.size(64.dp),
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text("Chats are private", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        "Please sign in to read messages and negotiate with sellers on Vibro.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Button(onClick = onSignInClick) {
                                        Text("Sign In Now")
                                    }
                                }
                            }
                        } else {
                            ChatsScreenContent(
                                threads = chats,
                                onSendMessage = onSendChatMessage,
                                onThreadOpened = onThreadOpened,
                                onRefreshChats = onRefreshChats,
                                onProductClick = onProductClick
                            )
                        }
                    }
                    "profile" -> {
                        val uid = NetworkManager.currentUserId
                        val myCount = products.count { it.sellerName == "You" || (uid.isNotBlank() && it.sellerId == uid) }
                        ProfileScreenContent(
                            myAdsCount = myCount,
                            savedCount = savedProductIds.size,
                            isLoggedIn = isLoggedIn && NetworkManager.hasAuthenticatedSession,
                            userName = userName,
                            userEmail = userEmail,
                            userCity = userCity,
                            userProfile = userProfile,
                            onSignInClick = onSignInClick,
                            onSignOutClick = onSignOutClick,
                            onUpdateProfile = onUpdateProfile,
                            products = products,
                            savedProductIds = savedProductIds,
                            onProductClick = onProductClick,
                            sellerReviews = sellerReviews,
                            onAddReview = onAddReview,
                            onPostAdClick = {
                                if (!isOnline) {
                                    Toast.makeText(context, "You're offline. Connect to the internet to post a new ad.", Toast.LENGTH_LONG).show()
                                } else if (isLoggedIn && NetworkManager.hasAuthenticatedSession) {
                                    showPostAdDialog = true
                                } else {
                                    showLoginRequiredDialog = true
                                }
                            },
                            onManualCheckForUpdates = onManualCheckForUpdates,
                            currentThemeMode = currentThemeMode,
                            onThemeModeChange = onThemeModeChange
                        )
                    }
                }

                if (showLoginRequiredDialog) {
                    androidx.compose.ui.window.Dialog(
                        onDismissRequest = { showLoginRequiredDialog = false },
                        properties = androidx.compose.ui.window.DialogProperties(
                            usePlatformDefaultWidth = false,
                            decorFitsSystemWindows = false
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.4f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { showLoginRequiredDialog = false }
                                ),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Surface(
                                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {}
                                    )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(24.dp)
                                        .navigationBarsPadding()
                                        .fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(40.dp)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                                            .align(Alignment.CenterHorizontally)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                                        Text("Sign In Required", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("To publish public listings on Vibro Marketplace, please sign in to your account first.", style = MaterialTheme.typography.bodyMedium)
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Button(
                                        onClick = {
                                            showLoginRequiredDialog = false
                                            onSignInClick()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Sign In Now")
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { showLoginRequiredDialog = false },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }
                        }
                    }
                }

                if (showPostAdDialog) {
                    PostAdDialog(
                        remoteCategories = remoteCategories,
                        defaultSellerName = userName,
                        defaultPhoneNumber = userProfile?.phoneNumber.orEmpty(),
                        defaultCity = userCity.ifBlank { "Addis Ababa, Bole" },
                        onDismiss = { showPostAdDialog = false },
                        onPublish = { submission ->
                            val result = onPublishAd(submission)
                            result.onSuccess {
                                activeTab = "home"
                            }
                            result
                        }
                    )
                }
            }
        }
    }
}
