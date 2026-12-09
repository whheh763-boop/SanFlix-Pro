package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AdminAdsConfig
import com.example.data.model.AdminContentPackage
import com.example.data.model.AdminNotificationItem
import com.example.data.model.AdminPublishedItem
import com.example.data.model.AppUpdateConfig
import com.example.data.model.BrokenLinkReport
import com.example.data.model.SupportConfig
import com.example.data.model.UserProfile
import com.example.data.tmdb.StreamValidationResult
import com.example.data.tmdb.TmdbAutoFillResult
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AdminStudioTab(val label: String) {
    CONTENT_INJECTOR("Content Injector"),
    LIVE_TV_CMS("Live TV CMS"),
    USERS("Users"),
    NOTIFICATIONS("Notifications"),
    REPORTS("Reports"),
    APP_UPDATE("App Update")
}

@Composable
fun AdminStudioScreen(
    isAdminAuthenticated: Boolean,
    publishedItems: List<AdminPublishedItem>,
    registeredUsers: List<UserProfile>,
    notifications: List<AdminNotificationItem>,
    brokenLinkReports: List<BrokenLinkReport>,
    adsConfig: AdminAdsConfig,
    appUpdateConfig: AppUpdateConfig?,
    supportConfig: SupportConfig,
    activeLiveChannelsCount: Int,
    firestoreLiveChannelsCount: Int,
    savedTmdbApiKey: String = "",
    onSaveTmdbApiKey: (String) -> Unit = {},
    onSignInAdminGoogle: () -> Unit,
    onRefreshLiveFeeds: () -> Unit,
    onSyncOfficialLiveToCms: (onResult: (Boolean, String) -> Unit) -> Unit,
    onImportM3uToCms: (playlistUrl: String, defaultRegion: String, onResult: (Boolean, String) -> Unit) -> Unit,
    onImportJsonToCms: (jsonText: String, onResult: (Boolean, String) -> Unit) -> Unit,
    onScrapeTmdb: suspend (query: String, preferSeries: Boolean) -> TmdbAutoFillResult?,
    onValidateStreamUrl: suspend (url: String) -> StreamValidationResult,
    onPublishPackage: (pkg: AdminContentPackage, onResult: (Boolean, String) -> Unit) -> Unit,
    onToggleItemFeatured: (collection: String, docId: String, nextFeatured: Boolean, onResult: (Boolean, String) -> Unit) -> Unit,
    onDeleteItem: (collection: String, docId: String, onResult: (Boolean, String) -> Unit) -> Unit,
    onResolveBrokenLinkReport: (report: BrokenLinkReport, newStreamUrl: String, onResult: (Boolean, String) -> Unit) -> Unit,
    onSaveAdsConfig: (
        enableRealAds: Boolean,
        unityGameId: String,
        rewardedPlacementId: String,
        interstitialPlacementId: String,
        onResult: (Boolean, String) -> Unit
    ) -> Unit,
    onSendManualAlert: (
        title: String,
        message: String,
        posterUrl: String,
        targetContentId: String,
        type: String,
        onResult: (Boolean, String) -> Unit
    ) -> Unit,
    onPublishOtaRelease: (
        latestVersion: String,
        apkUrl: String,
        releaseNotes: String,
        onResult: (Boolean, String) -> Unit
    ) -> Unit,
    onSaveWhatsAppSupport: (
        whatsappNumber: String,
        whatsappMessage: String,
        onResult: (Boolean, String) -> Unit
    ) -> Unit,
    onLockAndExit: () -> Unit
) {
    BackHandler(onBack = onLockAndExit)

    var selectedTab by remember { mutableStateOf(AdminStudioTab.CONTENT_INJECTOR) }
    var incomingDraft by remember { mutableStateOf<AdminContentPackage?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val tabScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    val unreadReportsCount = remember(brokenLinkReports) {
        brokenLinkReports.count { !it.resolved }
    }

    val showToast: (String) -> Unit = { toastMsg = it }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2600L)
            toastMsg = null
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "admin_dot_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "admin_dot_alpha"
    )
    val dotScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "admin_dot_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AdminPalette.Background)
            .testTag("admin_studio_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Sticky Header: "SanFlix Admin" + Lock & Exit + Scrollable 6-Tab Navigation
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .scale(dotScale)
                                    .alpha(dotAlpha)
                                    .clip(CircleShape)
                                    .background(AdminPalette.Crimson)
                            )
                            Text(
                                text = "SanFlix Admin",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                letterSpacing = 0.4.sp,
                                color = Color.White
                            )
                        }
                        Text(
                            text = "Content Injector • Live TV • Users • Reports • OTA",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 10.5.sp,
                            color = AdminPalette.TextSecondary
                        )
                    }

                    Surface(
                        onClick = onLockAndExit,
                        shape = RoundedCornerShape(11.dp),
                        color = AdminPalette.Crimson.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AdminPalette.Crimson.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("admin_lock_exit_button")
                    ) {
                        Text(
                            text = "Lock & Exit",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = Color(0xFFFF4D5A),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                // Horizontally Scrollable Navigation Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(tabScrollState)
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AdminStudioTab.entries.forEach { tab ->
                        val active = tab == selectedTab
                        val showReportBadge = tab == AdminStudioTab.REPORTS && unreadReportsCount > 0
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (active) AdminPalette.Crimson
                                    else AdminPalette.CardBg
                                )
                                .border(
                                    1.dp,
                                    if (active) AdminPalette.Crimson else AdminPalette.Border,
                                    RoundedCornerShape(11.dp)
                                )
                                .clickable {
                                    selectedTab = tab
                                    scope.launch { scrollState.animateScrollTo(0) }
                                }
                                .padding(horizontal = 13.dp, vertical = 9.dp)
                                .testTag("admin_tab_${tab.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tab.label,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (active) Color.White else AdminPalette.TextSecondary
                            )
                            if (showReportBadge) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) Color.White else AdminPalette.Crimson)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .testTag("admin_reports_unread_badge"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = unreadReportsCount.toString(),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 9.5.sp,
                                        color = if (active) AdminPalette.Crimson else Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = AdminPalette.Border)
            }

            // Main Admin Scrollable Container
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .padding(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Admin Firestore Auth Banner (only shown if not yet signed in with Admin Google Account)
                if (!isAdminAuthenticated) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AdminPalette.Amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, AdminPalette.Amber.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Admin Google Sign-In Required for Cloud Writes",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = Color(0xFFFCD34D)
                                )
                                Text(
                                    text = "Firestore rules verify your Admin account before writing catalog, users, or resolving cloud reports.",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 10.5.sp,
                                    color = Color(0xFFD4D4D8)
                                )
                            }
                            Surface(
                                onClick = onSignInAdminGoogle,
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier.testTag("admin_google_signin_btn")
                            ) {
                                Text(
                                    text = "Sign In",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = Color.Black,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Active Admin Tab Content
                when (selectedTab) {
                    AdminStudioTab.CONTENT_INJECTOR -> AdminContentInjectorTab(
                        publishedItems = publishedItems,
                        incomingDraft = incomingDraft,
                        savedTmdbApiKey = savedTmdbApiKey,
                        onSaveTmdbApiKey = onSaveTmdbApiKey,
                        onConsumeIncomingDraft = { incomingDraft = null },
                        onScrapeTmdb = onScrapeTmdb,
                        onValidateStreamUrl = onValidateStreamUrl,
                        onPublishPackage = onPublishPackage,
                        onToggleFeatured = onToggleItemFeatured,
                        onDeleteItem = onDeleteItem,
                        onToast = showToast
                    )

                    AdminStudioTab.LIVE_TV_CMS -> AdminLiveTvCmsTab(
                        activeLiveCount = activeLiveChannelsCount,
                        firestoreLiveCount = firestoreLiveChannelsCount,
                        onRefreshLiveFeeds = onRefreshLiveFeeds,
                        onSyncOfficialLiveToCms = onSyncOfficialLiveToCms,
                        onImportM3uToCms = onImportM3uToCms,
                        onImportJsonToCms = onImportJsonToCms,
                        onToast = showToast
                    )

                    AdminStudioTab.USERS -> AdminUsersTab(
                        users = registeredUsers,
                        isAdminAuthenticated = isAdminAuthenticated
                    )

                    AdminStudioTab.NOTIFICATIONS -> AdminAlertsTab(
                        notifications = notifications,
                        onSendManualAlert = onSendManualAlert,
                        onToast = showToast
                    )

                    AdminStudioTab.REPORTS -> AdminReportsTab(
                        reports = brokenLinkReports,
                        onResolveReport = onResolveBrokenLinkReport,
                        onToast = showToast
                    )

                    AdminStudioTab.APP_UPDATE -> AdminAppUpdateTab(
                        adsConfig = adsConfig,
                        appUpdateConfig = appUpdateConfig,
                        supportConfig = supportConfig,
                        onSaveAdsConfig = onSaveAdsConfig,
                        onPublishOtaRelease = onPublishOtaRelease,
                        onSaveWhatsAppSupport = onSaveWhatsAppSupport,
                        onToast = showToast
                    )
                }
            }
        }

        // Floating Admin Toast Banner
        AnimatedVisibility(
            visible = toastMsg != null,
            enter = fadeIn(tween(200)) + slideInVertically(initialOffsetY = { 16 }),
            exit = fadeOut(tween(200)) + slideOutVertically(targetOffsetY = { 16 }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF181820),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                shadowElevation = 14.dp
            ) {
                Text(
                    text = toastMsg.orEmpty(),
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}
