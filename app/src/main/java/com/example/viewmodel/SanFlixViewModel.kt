package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.firebase.SanFlixRepository
import com.example.data.live.DefaultLiveTvCatalog
import com.example.data.live.LiveTvFeedRepository
import com.example.data.local.LocalAppPreferences
import com.example.data.local.LocalPreferencesStore
import com.example.data.model.ActressProfile
import com.example.data.model.AdminAdsConfig
import com.example.data.model.AdminContentPackage
import com.example.data.model.AdminNotificationItem
import com.example.data.model.AdminPublishedItem
import com.example.data.model.AppUpdateConfig
import com.example.data.model.BrokenLinkReport
import com.example.data.model.CatalogTitle
import com.example.data.model.LiveChannel
import com.example.data.model.MyListEntry
import com.example.data.model.SupportConfig
import com.example.data.model.UserProfile
import com.example.data.model.WatchHistoryEntry
import com.example.data.tmdb.StreamValidationResult
import com.example.data.tmdb.TmdbAutoFillResult
import com.example.data.tmdb.TmdbRepository
import com.example.notifications.NotificationTopicManager
import com.example.ui.theme.SanFlixThemePreset
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SanFlixViewModel(
    private val repository: SanFlixRepository,
    private val localPrefs: LocalPreferencesStore,
    private val currentUserId: String?,
    private val currentUserEmail: String?,
    private val currentUserDisplayName: String,
    private val currentUserEmailVerified: Boolean = false
) : ViewModel() {

    companion object {
        private const val TAG = "SanFlixViewModel"
        private const val BOOTSTRAPPED_ADMIN_EMAIL = "chanelentertainment93@gmail.com"
        private const val SESSION_EXIT_GRACE_MS = 5L * 60L * 1000L
    }

    val isFirebaseConfigured: Boolean = repository.isConfigured
    val isSignedIn: Boolean = currentUserId != null
    val isAdminUser: Boolean = currentUserId != null &&
        currentUserEmailVerified &&
        currentUserEmail.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)

    private val tmdbRepository = TmdbRepository()
    private val liveTvFeedRepository = LiveTvFeedRepository()
    private val _dynamicOfficialLiveChannels = MutableStateFlow(DefaultLiveTvCatalog.verifiedOfficialChannels)
    private val localMyList = MutableStateFlow<List<MyListEntry>>(emptyList())
    private val localWatchHistory = MutableStateFlow<List<WatchHistoryEntry>>(emptyList())
    private val localReports = MutableStateFlow<List<BrokenLinkReport>>(emptyList())
    private val _isCatalogLoaded = MutableStateFlow(false)
    val isCatalogLoaded: StateFlow<Boolean> = _isCatalogLoaded.asStateFlow()

    val localPreferences: StateFlow<LocalAppPreferences> = localPrefs.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = LocalAppPreferences()
        )

    // Live Firebase admin_config/ads (readable in Guest Mode and Signed-In Mode)
    val adminAdsConfig: StateFlow<AdminAdsConfig> = repository.observeAdminAdsConfig()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Admin ads config listener notice: ${err.message}")
            emit(AdminAdsConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AdminAdsConfig()
        )

    // Live Firebase admin_config/app_update
    val appUpdateConfig: StateFlow<AppUpdateConfig?> = repository.observeAppUpdateConfig()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "App update config listener notice: ${err.message}")
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null
        )

    // Live Firebase admin_config/support (Dynamic WhatsApp Help & Support)
    val supportConfig: StateFlow<SupportConfig> = repository.observeSupportConfig()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Support config listener notice: ${err.message}")
            emit(SupportConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SupportConfig()
        )

    // 100% Live Firestore Movies + Web Series (ZERO sample/dummy fallback items)
    private val moviesFlow = repository.observeMovies()
        .onEach { _isCatalogLoaded.value = true }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Movies listener error: ${err.message}")
            _isCatalogLoaded.value = true
            emit(emptyList())
        }

    private val webSeriesFlow = repository.observeWebSeries()
        .onEach { _isCatalogLoaded.value = true }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Web series listener error: ${err.message}")
            _isCatalogLoaded.value = true
            emit(emptyList())
        }

    private val firestoreTitlesFlow = combine(moviesFlow, webSeriesFlow) { movies, series ->
        val seen = HashSet<String>()
        buildList {
            for (m in movies) {
                if (seen.add(m.id)) add(m)
            }
            for (s in series) {
                if (seen.add(s.id)) add(s)
            }
        }
    }

    // Strictly 100% Admin-published Firestore catalog (ZERO auto-fetched TMDB or fallback copies)
    val catalogTitles: StateFlow<List<CatalogTitle>> = firestoreTitlesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    // Live Firestore Live TV CMS channels (takes priority over dynamic official FTA feeds)
    private val firestoreLiveChannelsFlow = repository.observeLiveTv()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Live TV listener error: ${err.message}")
            emit(emptyList())
        }

    val firestoreLiveChannelCount: StateFlow<Int> = firestoreLiveChannelsFlow
        .map { list -> list.count { liveTvFeedRepository.isValidOfficialChannel(it) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = 0
        )

    val liveChannels: StateFlow<List<LiveChannel>> = combine(
        firestoreLiveChannelsFlow,
        _dynamicOfficialLiveChannels
    ) { remoteChannels, dynamicChannels ->
        val validRemote = remoteChannels.filter { liveTvFeedRepository.isValidOfficialChannel(it) }
        val remoteByKey = validRemote.associateBy { it.name.trim().lowercase() }
        val merged = buildList {
            addAll(validRemote)
            for (ftaCh in dynamicChannels) {
                if (liveTvFeedRepository.isValidOfficialChannel(ftaCh) &&
                    !remoteByKey.containsKey(ftaCh.name.trim().lowercase())
                ) {
                    add(ftaCh)
                }
            }
        }
        merged.distinctBy { it.id }.sortedByDescending { it.isFeatured }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DefaultLiveTvCatalog.verifiedOfficialChannels
    )

    // Unified live Firestore catalog list across movies, web_series, and live_tv for Admin Studio
    val adminPublishedItems: StateFlow<List<AdminPublishedItem>> = combine(
        firestoreTitlesFlow,
        firestoreLiveChannelsFlow
    ) { titles, channels ->
        val titleItems = titles.map { item ->
            AdminPublishedItem(
                id = item.id,
                collection = item.collectionName,
                title = item.title,
                quality = item.qualityBadge,
                category = item.genres.joinToString(", "),
                language = item.language,
                posterUrl = item.posterUrl,
                bannerUrl = item.bannerUrl,
                streamUrl = item.streamUrl,
                isFeatured = item.featuredHero,
                isLive = item.isLive,
                createdAtMillis = item.createdAtMillis,
                synopsis = item.synopsis,
                tmdbId = item.tmdbId,
                castCrew = item.castNames.joinToString(", "),
                rating = item.rating,
                releaseYear = item.releaseYear,
                seasonsCount = item.seasonsCount,
                episodesCount = item.episodes.size,
                mediaFormat = item.mediaFormat,
                streamType = item.streamType,
                backupStreamUrls = item.backupStreamUrls,
                directStreamingMode = item.directStreamingMode,
                trailerYoutubeId = item.trailerYoutubeId,
                download480p = item.download480p,
                download720p = item.download720p,
                download1080p = item.download1080p,
                downloadHdr = item.downloadHdr,
                matureRestricted = item.matureRestricted,
                episodes = item.episodes
            )
        }
        val channelItems = channels.map { ch ->
            AdminPublishedItem(
                id = ch.id,
                collection = "live_tv",
                title = ch.name,
                quality = ch.qualityBadge,
                category = ch.category,
                language = ch.language,
                posterUrl = ch.logoUrl,
                bannerUrl = ch.bannerUrl,
                streamUrl = ch.streamUrl,
                isFeatured = ch.isFeatured,
                isLive = ch.liveNow,
                createdAtMillis = ch.createdAtMillis,
                synopsis = ch.currentProgram,
                mediaFormat = "Live TV"
            )
        }
        (titleItems + channelItems).sortedByDescending { it.createdAtMillis }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    // Live Broken Link Reports (Firestore /reports when signed in as Admin + local session submissions)
    private val firestoreReportsFlow = if (isAdminUser) {
        repository.observeBrokenLinkReports()
            .catch { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Reports listener notice: ${err.message}")
                emit(emptyList())
            }
    } else {
        flowOf(emptyList())
    }

    val brokenLinkReports: StateFlow<List<BrokenLinkReport>> = combine(
        firestoreReportsFlow,
        localReports
    ) { remote, local ->
        val merged = LinkedHashMap<String, BrokenLinkReport>()
        for (item in remote) merged[item.id] = item
        for (item in local) {
            if (!merged.containsKey(item.id)) merged[item.id] = item
        }
        merged.values.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    // Registered Users (Admin-only live view of /users)
    val registeredUsers: StateFlow<List<UserProfile>> = (
        if (isAdminUser) {
            repository.observeRegisteredUsers()
                .catch { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Users listener notice: ${err.message}")
                    emit(emptyList())
                }
        } else {
            flowOf(emptyList())
        }
        ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    // Strictly 100% Admin-published Firestore actresses (ZERO auto-fetched TMDB fallback)
    private val firestoreActressesFlow = repository.observeActresses()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Actresses listener error: ${err.message}")
            emit(emptyList())
        }

    val actresses: StateFlow<List<ActressProfile>> = firestoreActressesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    // Live Admin Alerts Feed (New Movie/Series Uploads, Live TV Additions, App Version Updates)
    val notifications: StateFlow<List<AdminNotificationItem>> = repository.observeNotifications()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Notifications listener error: ${err.message}")
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    // Unread indicator for Home Top Bar Notification Bell
    val hasUnreadAlerts: StateFlow<Boolean> = combine(
        notifications,
        appUpdateConfig,
        localPreferences
    ) { alerts, updateCfg, prefs ->
        val latestAlertTime = alerts.maxOfOrNull { it.createdAt?.toDate()?.time ?: 0L } ?: 0L
        val hasNewAlert = alerts.isNotEmpty() && (latestAlertTime == 0L && prefs.lastSeenNotificationAt == 0L || latestAlertTime > prefs.lastSeenNotificationAt)
        val hasNewUpdate = updateCfg != null &&
            updateCfg.latestVersion.isNotBlank() &&
            isRemoteVersionNewer(updateCfg.latestVersion, BuildConfig.VERSION_NAME) &&
            ((updateCfg.updatedAt?.toDate()?.time ?: Long.MAX_VALUE) > prefs.lastSeenNotificationAt)
        hasNewAlert || hasNewUpdate
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = false
    )

    val myList: StateFlow<List<MyListEntry>> = (
        if (currentUserId != null) {
            repository.observeMyList(currentUserId)
                .catch { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "MyList listener error: ${err.message}")
                    emit(emptyList())
                }
        } else {
            localMyList
        }
        ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val watchHistory: StateFlow<List<WatchHistoryEntry>> = (
        if (currentUserId != null) {
            repository.observeWatchHistory(currentUserId)
                .catch { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Watch history listener error: ${err.message}")
                    emit(emptyList())
                }
        } else {
            localWatchHistory
        }
        ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    // Strictly real watch history — ZERO fake continue watching placeholders
    val continueWatching: StateFlow<List<WatchHistoryEntry>> = watchHistory

    private val _selectedHomeChip = MutableStateFlow("All Languages")
    val selectedHomeChip: StateFlow<String> = _selectedHomeChip.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedNetworkFilter = MutableStateFlow<String?>(null)
    val selectedNetworkFilter: StateFlow<String?> = _selectedNetworkFilter.asStateFlow()

    private val _selectedActressFilter = MutableStateFlow<ActressProfile?>(null)
    val selectedActressFilter: StateFlow<ActressProfile?> = _selectedActressFilter.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    // Per-movie Ultra Boost HDR unlock memory (Rule B)
    private val _ultraBoostUnlockedMovieIds = MutableStateFlow<Set<String>>(emptySet())
    val ultraBoostUnlockedMovieIds: StateFlow<Set<String>> = _ultraBoostUnlockedMovieIds.asStateFlow()

    init {
        if (currentUserId != null) {
            syncUserProfileToCloud(currentUserId)
        }
        refreshDynamicLiveFeeds()
    }

    fun refreshDynamicLiveFeeds() {
        viewModelScope.launch {
            val fetched = liveTvFeedRepository.fetchDynamicOfficialLiveChannels()
            if (fetched.isNotEmpty()) {
                _dynamicOfficialLiveChannels.value = fetched
            }
        }
    }

    private fun syncUserProfileToCloud(uid: String) {
        viewModelScope.launch {
            val prefs = runCatching { localPrefs.preferencesFlow.first() }
                .getOrDefault(localPreferences.value)
            repository.upsertUserProfile(
                userId = uid,
                displayName = currentUserDisplayName,
                email = currentUserEmail.orEmpty(),
                selectedTheme = prefs.selectedTheme.id,
                dataSaverEnabled = prefs.dataSaverEnabled
            )
        }
    }

    fun consumeStatusBanner() {
        _statusBanner.value = null
    }

    fun selectThemePreset(preset: SanFlixThemePreset) {
        viewModelScope.launch {
            localPrefs.setSelectedTheme(preset)
            if (currentUserId != null) {
                repository.upsertUserProfile(
                    userId = currentUserId,
                    displayName = currentUserDisplayName,
                    email = currentUserEmail.orEmpty(),
                    selectedTheme = preset.id,
                    dataSaverEnabled = localPreferences.value.dataSaverEnabled
                )
            }
        }
    }

    fun setDataSaverEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setDataSaverEnabled(enabled)
            if (currentUserId != null) {
                repository.upsertUserProfile(
                    userId = currentUserId,
                    displayName = currentUserDisplayName,
                    email = currentUserEmail.orEmpty(),
                    selectedTheme = localPreferences.value.selectedTheme.id,
                    dataSaverEnabled = enabled
                )
            }
        }
    }

    fun setKidsModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setKidsModeEnabled(enabled)
        }
    }

    fun grant24HourEnhancePass() {
        viewModelScope.launch {
            localPrefs.grant24HourEnhancePass(System.currentTimeMillis())
        }
    }

    fun setPushNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setPushNotificationsEnabled(enabled)
            NotificationTopicManager.syncGlobalTopicSubscription(enabled)
        }
    }

    fun markNotificationPermissionPrompted() {
        viewModelScope.launch {
            localPrefs.markNotificationPermissionPrompted()
        }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch {
            localPrefs.markNotificationsSeen(System.currentTimeMillis())
        }
    }

    fun recordDailyInterstitialShown() {
        viewModelScope.launch {
            localPrefs.recordDailyInterstitialShown(System.currentTimeMillis())
        }
    }

    fun markSessionUnlocked() {
        viewModelScope.launch {
            localPrefs.setSessionUnlocked(true)
        }
    }

    fun expireSessionIfGraceElapsed(nowMillis: Long = System.currentTimeMillis()) {
        val prefs = localPreferences.value
        val bgAt = prefs.lastAppBackgroundAt
        if (prefs.sessionUnlocked && bgAt > 0L && (nowMillis - bgAt) > SESSION_EXIT_GRACE_MS) {
            viewModelScope.launch {
                localPrefs.setSessionUnlocked(false)
            }
        }
    }

    fun isSessionCurrentlyUnlocked(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val prefs = localPreferences.value
        if (!prefs.sessionUnlocked) return false
        val bgAt = prefs.lastAppBackgroundAt
        if (bgAt > 0L && (nowMillis - bgAt) > SESSION_EXIT_GRACE_MS) {
            viewModelScope.launch {
                localPrefs.setSessionUnlocked(false)
            }
            return false
        }
        return true
    }

    fun unlockUltraBoostForMovie(movieId: String) {
        _ultraBoostUnlockedMovieIds.value = _ultraBoostUnlockedMovieIds.value + movieId
    }

    fun setAdultHubPin(pin: String) {
        viewModelScope.launch {
            localPrefs.setAdultHubPin(pin)
        }
    }

    fun clearAppCache(context: Context, silent: Boolean = false) {
        viewModelScope.launch {
            try {
                context.cacheDir?.deleteRecursively()
                if (!silent) {
                    _statusBanner.value = "Temporary poster and stream cache cleared"
                }
            } catch (_: Exception) {
                if (!silent) {
                    _statusBanner.value = "Cache clean finished"
                }
            }
        }
    }

    fun deleteMyAccountData(onResult: (Boolean, String) -> Unit) {
        val uid = currentUserId
        if (uid.isNullOrBlank()) {
            onResult(false, "No signed-in account to delete")
            return
        }
        viewModelScope.launch {
            repository.deleteUserAccountData(uid).fold(
                onSuccess = {
                    onResult(true, "Cloud Watchlist, History & Profile deleted")
                },
                onFailure = { err ->
                    onResult(false, err.message ?: "Could not delete account data")
                }
            )
        }
    }

    fun selectHomeChip(chip: String) {
        _selectedHomeChip.value = chip
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun recordSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            localPrefs.addRecentSearch(clean)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            localPrefs.clearRecentSearches()
        }
    }

    fun recordTitleInterest(title: CatalogTitle) {
        viewModelScope.launch {
            val signals = buildList {
                addAll(title.genres)
                if (title.language.isNotBlank()) add(title.language)
                title.castNames.take(3).forEach { add(it) }
            }
            localPrefs.recordInterestTags(signals)
        }
    }

    fun selectNetworkFilter(network: String?) {
        _selectedNetworkFilter.value = network
    }

    fun selectActressFilter(actress: ActressProfile?) {
        _selectedActressFilter.value = actress
    }

    fun clearExploreFilters() {
        _searchQuery.value = ""
        _selectedHomeChip.value = "All Languages"
        _selectedNetworkFilter.value = null
        _selectedActressFilter.value = null
    }

    fun toggleMyList(title: CatalogTitle) {
        viewModelScope.launch {
            val exists = myList.value.any { it.titleId == title.id || it.id == title.id }
            if (currentUserId == null) {
                localMyList.value = if (exists) {
                    localMyList.value.filterNot { it.titleId == title.id || it.id == title.id }
                } else {
                    listOf(
                        MyListEntry(
                            id = title.id,
                            titleId = title.id,
                            title = title.title,
                            language = title.language,
                            qualityBadge = title.qualityBadge,
                            posterDrawableKey = title.posterDrawableKey,
                            posterUrl = title.posterUrl,
                            addedAt = Timestamp.now()
                        )
                    ) + localMyList.value
                }
                _statusBanner.value = if (exists) {
                    "Removed \"${title.title}\" from My List"
                } else {
                    "Added \"${title.title}\" to My List"
                }
                return@launch
            }

            val result = if (exists) {
                repository.removeFromMyList(currentUserId, title.id)
            } else {
                repository.addToMyList(currentUserId, title)
            }
            result.fold(
                onSuccess = {
                    _statusBanner.value = if (exists) {
                        "Removed \"${title.title}\" from My List"
                    } else {
                        "Added \"${title.title}\" to My List"
                    }
                },
                onFailure = { err ->
                    _statusBanner.value = "Could not update My List: ${err.message ?: "check connection"}"
                }
            )
        }
    }

    fun saveWatchProgress(
        titleId: String,
        title: String,
        episodeLabel: String,
        positionMs: Long,
        durationMs: Long,
        posterDrawableKey: String,
        posterUrl: String
    ) {
        viewModelScope.launch {
            if (currentUserId == null) {
                val fraction = if (durationMs > 0L) {
                    (positionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
                } else 0.0
                val updated = WatchHistoryEntry(
                    id = titleId,
                    titleId = titleId,
                    title = title,
                    episodeLabel = episodeLabel,
                    positionMs = positionMs.coerceAtLeast(0L),
                    durationMs = durationMs.coerceAtLeast(0L),
                    progressFraction = fraction,
                    posterDrawableKey = posterDrawableKey,
                    posterUrl = posterUrl,
                    updatedAt = Timestamp.now()
                )
                localWatchHistory.value = listOf(updated) +
                    localWatchHistory.value.filterNot { it.titleId == titleId || it.id == titleId }
                return@launch
            }

            repository.saveWatchProgress(
                userId = currentUserId,
                titleId = titleId,
                title = title,
                episodeLabel = episodeLabel,
                positionMs = positionMs,
                durationMs = durationMs,
                posterDrawableKey = posterDrawableKey,
                posterUrl = posterUrl
            )
        }
    }

    // =========================================================================
    // ADMIN STUDIO LIVE FIREBASE ACTIONS
    // =========================================================================

    fun publishAdminContent(
        collection: String,
        title: String,
        quality: String,
        category: String,
        language: String,
        posterUrl: String,
        bannerUrl: String,
        streamUrl: String,
        isFeatured: Boolean,
        isLive: Boolean,
        autoPushAlert: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.publishAdminContent(
                collection = collection,
                title = title,
                quality = quality,
                category = category,
                language = language,
                posterUrl = posterUrl,
                bannerUrl = bannerUrl,
                streamUrl = streamUrl,
                isFeatured = isFeatured,
                isLive = isLive
            )
            result.fold(
                onSuccess = { docId ->
                    if (autoPushAlert) {
                        val subtitleParts = listOfNotNull(
                            quality.trim().ifBlank { "4K HDR" },
                            language.trim().ifBlank { null },
                            category.trim().ifBlank { null }
                        )
                        val notifType = if (collection == "live_tv") "LIVE_TV" else "CONTENT"
                        repository.publishAdminNotification(
                            title = "New in $collection: ${title.trim()}",
                            message = subtitleParts.joinToString(" • "),
                            posterUrl = posterUrl.trim(),
                            targetContentId = docId,
                            type = notifType
                        )
                    }
                    onResult(true, "Published \"${title.trim()}\" to $collection")
                },
                onFailure = { err ->
                    val msg = if (!isAdminUser) {
                        "Sign in with Admin Google Account to publish to Firestore"
                    } else {
                        err.message ?: "Publish failed"
                    }
                    onResult(false, msg)
                }
            )
        }
    }

    fun toggleAdminItemFeatured(
        collection: String,
        docId: String,
        nextFeatured: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.toggleContentFeatured(collection, docId, nextFeatured).fold(
                onSuccess = {
                    onResult(true, if (nextFeatured) "Marked as Featured Hero" else "Removed from Featured")
                },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "Update failed"
                    )
                }
            )
        }
    }

    fun deleteAdminContentItem(
        collection: String,
        docId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.deleteContentItem(collection, docId).fold(
                onSuccess = { onResult(true, "Deleted item from $collection") },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "Delete failed"
                    )
                }
            )
        }
    }

    fun saveAdminAdsConfig(
        enableRealAds: Boolean,
        unityGameId: String,
        rewardedPlacementId: String,
        interstitialPlacementId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.saveAdminAdsConfig(
                enableRealAds = enableRealAds,
                unityGameId = unityGameId,
                rewardedPlacementId = rewardedPlacementId,
                interstitialPlacementId = interstitialPlacementId
            ).fold(
                onSuccess = {
                    onResult(true, "Ads config saved (${if (enableRealAds) "LIVE" else "TEST"})")
                },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "Save failed"
                    )
                }
            )
        }
    }

    fun sendManualAlert(
        title: String,
        message: String,
        posterUrl: String,
        targetContentId: String,
        type: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.publishAdminNotification(
                title = title,
                message = message,
                posterUrl = posterUrl,
                targetContentId = targetContentId,
                type = type
            ).fold(
                onSuccess = { onResult(true, "Alert broadcast queued for sanflix_all_users") },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "Send failed"
                    )
                }
            )
        }
    }

    fun publishOtaRelease(
        latestVersion: String,
        apkUrl: String,
        releaseNotes: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.publishOtaRelease(
                latestVersion = latestVersion,
                apkUrl = apkUrl,
                releaseNotes = releaseNotes
            ).fold(
                onSuccess = {
                    val cleanVer = latestVersion.trim().removePrefix("v").removePrefix("V")
                    repository.publishAdminNotification(
                        title = "App Update v$cleanVer",
                        message = releaseNotes.trim().ifBlank { "New release available." },
                        posterUrl = "",
                        targetContentId = "",
                        type = "UPDATE"
                    )
                    onResult(true, "OTA v$cleanVer published to Firebase")
                },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "OTA publish failed"
                    )
                }
            )
        }
    }

    fun saveWhatsAppSupportConfig(
        whatsappNumber: String,
        whatsappMessage: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val digits = whatsappNumber.filter { it.isDigit() }
            if (digits.isEmpty()) {
                onResult(false, "Enter a valid WhatsApp number with country code")
                return@launch
            }
            repository.saveWhatsAppSupportConfig(digits, whatsappMessage).fold(
                onSuccess = { onResult(true, "WhatsApp support saved to Firebase") },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required" else err.message ?: "Save failed"
                    )
                }
            )
        }
    }

    fun submitBrokenLinkReport(
        title: CatalogTitle,
        failedUrl: String,
        description: String
    ) {
        viewModelScope.launch {
            val cleanFailed = failedUrl.trim().ifBlank { title.streamUrl }
            val cleanDesc = description.trim()
            val result = repository.submitBrokenLinkReport(
                contentId = title.id,
                collection = title.collectionName,
                contentTitle = title.title,
                failedUrl = cleanFailed,
                description = cleanDesc
            )
            val reportId = result.getOrNull() ?: "local_${System.currentTimeMillis()}"
            val entry = BrokenLinkReport(
                id = reportId,
                contentId = title.id,
                collection = title.collectionName,
                contentTitle = title.title,
                failedUrl = cleanFailed,
                description = cleanDesc,
                resolved = false,
                updatedUrl = "",
                createdAt = Timestamp.now()
            )
            localReports.value = listOf(entry) + localReports.value.filterNot { it.id == reportId }
            _statusBanner.value = "Broken link report submitted for \"${title.title}\""
        }
    }

    fun resolveBrokenLinkReport(
        report: BrokenLinkReport,
        newStreamUrl: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val cleanUrl = newStreamUrl.trim()
            // Always update local report entry immediately
            localReports.value = localReports.value.map { existing ->
                if (existing.id == report.id) {
                    existing.copy(resolved = true, updatedUrl = cleanUrl)
                } else {
                    existing
                }
            }
            if (report.id.startsWith("local_")) {
                onResult(
                    true,
                    if (cleanUrl.isNotBlank()) "Updated URL & marked resolved" else "Report marked resolved"
                )
                return@launch
            }
            repository.resolveBrokenLinkReport(
                reportId = report.id,
                collection = report.collection,
                contentId = report.contentId,
                newStreamUrl = cleanUrl
            ).fold(
                onSuccess = {
                    onResult(
                        true,
                        if (cleanUrl.isNotBlank()) "Stream URL updated & report resolved" else "Report marked resolved"
                    )
                },
                onFailure = { err ->
                    onResult(
                        false,
                        if (!isAdminUser) "Admin Google Sign-In required to resolve cloud reports"
                        else err.message ?: "Resolve failed"
                    )
                }
            )
        }
    }

    fun publishContentPackage(
        pkg: AdminContentPackage,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            repository.publishContentPackage(pkg).fold(
                onSuccess = { docId ->
                    if (pkg.autoPushAlert && pkg.editDocId.isBlank()) {
                        val subtitle = listOfNotNull(
                            if (pkg.isPremium) "4K HDR" else "HD",
                            pkg.language.trim().ifBlank { null },
                            pkg.tags.firstOrNull()
                        ).joinToString(" • ")
                        val notifType = if (pkg.collection == "live_tv") "LIVE_TV" else "CONTENT"
                        repository.publishAdminNotification(
                            title = "New Release: ${pkg.title.trim()}",
                            message = subtitle.ifBlank { "Now streaming on SanFlix-Pro" },
                            posterUrl = pkg.posterUrl.trim(),
                            targetContentId = docId,
                            type = notifType
                        )
                    }
                    val actionVerb = if (pkg.editDocId.isNotBlank()) "Updated" else "Injected"
                    onResult(true, "$actionVerb \"${pkg.title.trim()}\" in ${pkg.collection}")
                },
                onFailure = { err ->
                    val msg = if (!isAdminUser) {
                        "Sign in with Admin Google Account to publish to Firestore"
                    } else {
                        err.message ?: "Publish failed"
                    }
                    onResult(false, msg)
                }
            )
        }
    }

    fun saveTmdbApiKeyOverride(apiKey: String) {
        viewModelScope.launch {
            localPrefs.setTmdbApiKeyOverride(apiKey)
        }
    }

    suspend fun scrapeTmdbAutoFill(query: String, preferSeries: Boolean): TmdbAutoFillResult? {
        return tmdbRepository.scrapeByQueryOrLink(
            rawInput = query,
            preferSeries = preferSeries,
            runtimeApiKey = localPreferences.value.tmdbApiKeyOverride
        )
    }

    suspend fun validateStreamUrl(url: String): StreamValidationResult {
        return tmdbRepository.validateStreamUrl(url)
    }

    fun syncOfficialLiveChannelsToCms(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val latestChannels = liveTvFeedRepository.fetchDynamicOfficialLiveChannels()
                .ifEmpty { DefaultLiveTvCatalog.verifiedOfficialChannels }
            _dynamicOfficialLiveChannels.value = latestChannels
            repository.bulkImportLiveChannels(
                channels = latestChannels,
                deleteLegacyIds = DefaultLiveTvCatalog.LEGACY_REMOVED_CHANNEL_IDS
            ).fold(
                onSuccess = { count ->
                    onResult(true, "Synced $count Live TV channels & cleaned old channels in Firestore CMS")
                },
                onFailure = { err ->
                    val msg = if (!isAdminUser) {
                        "Sign in with Admin Google Account to write to Firestore CMS"
                    } else {
                        err.message ?: "CMS sync failed"
                    }
                    onResult(false, msg)
                }
            )
        }
    }

    fun importLiveChannelsFromM3uUrl(
        playlistUrl: String,
        defaultRegion: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val cleanUrl = playlistUrl.trim()
            if (!cleanUrl.startsWith("https://")) {
                onResult(false, "Enter a valid HTTPS M3U playlist URL")
                return@launch
            }
            val parsed = liveTvFeedRepository.fetchM3uFromUrl(
                playlistUrl = cleanUrl,
                defaultRegion = defaultRegion.ifBlank { "Global" },
                defaultLanguage = when (defaultRegion) {
                    "Nepal" -> "Nepali"
                    "India" -> "Hindi"
                    else -> "English"
                },
                maxItems = 50
            )
            if (parsed.isEmpty()) {
                onResult(false, "No verified HTTPS channels with official logos found in playlist")
                return@launch
            }
            // Immediately reflect in active session and persist to Firestore CMS
            val existingByName = _dynamicOfficialLiveChannels.value.associateBy { it.name.trim().lowercase() }
            val combined = buildList {
                addAll(parsed)
                existingByName.values.forEach { ch ->
                    if (parsed.none { it.name.equals(ch.name, ignoreCase = true) }) add(ch)
                }
            }
            _dynamicOfficialLiveChannels.value = combined

            repository.bulkImportLiveChannels(parsed).fold(
                onSuccess = { count ->
                    onResult(true, "Imported $count live channels into Firestore CMS")
                },
                onFailure = { err ->
                    val msg = if (!isAdminUser) {
                        "Loaded ${parsed.size} channels locally • Sign in as Admin to save to Firestore CMS"
                    } else {
                        err.message ?: "M3U CMS import failed"
                    }
                    onResult(false, msg)
                }
            )
        }
    }

    fun importLiveChannelsFromJson(
        jsonText: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val parsed = liveTvFeedRepository.parseJsonChannels(jsonText)
                .filter { liveTvFeedRepository.isValidOfficialChannel(it) }
            if (parsed.isEmpty()) {
                onResult(false, "Provide valid JSON with real HTTPS stream_url & official logo_url (no example.com)")
                return@launch
            }
            repository.bulkImportLiveChannels(parsed).fold(
                onSuccess = { count ->
                    onResult(true, "Imported $count JSON channels into Firestore Live TV CMS")
                },
                onFailure = { err ->
                    val msg = if (!isAdminUser) {
                        "Sign in with Admin Google Account to save JSON channels to Firestore"
                    } else {
                        err.message ?: "JSON import failed"
                    }
                    onResult(false, msg)
                }
            )
        }
    }
}

fun isRemoteVersionNewer(remoteVersion: String, currentVersion: String): Boolean {
    val rParts = remoteVersion.removePrefix("v").removePrefix("V").split(".").mapNotNull { it.toIntOrNull() }
    val cParts = currentVersion.removePrefix("v").removePrefix("V").split(".").mapNotNull { it.toIntOrNull() }
    if (rParts.isEmpty()) return false
    val maxLen = maxOf(rParts.size, cParts.size)
    for (i in 0 until maxLen) {
        val r = rParts.getOrElse(i) { 0 }
        val c = cParts.getOrElse(i) { 0 }
        if (r > c) return true
        if (r < c) return false
    }
    return false
}
