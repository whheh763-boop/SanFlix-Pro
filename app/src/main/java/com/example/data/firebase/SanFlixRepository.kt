package com.example.data.firebase

import com.example.data.model.ActressProfile
import com.example.data.model.AdminAdsConfig
import com.example.data.model.AdminContentPackage
import com.example.data.model.AdminNotificationItem
import com.example.data.model.AppUpdateConfig
import com.example.data.model.BrokenLinkReport
import com.example.data.model.CatalogTitle
import com.example.data.model.EpisodeItem
import com.example.data.model.LiveChannel
import com.example.data.model.MyListEntry
import com.example.data.model.SupportConfig
import com.example.data.model.UserProfile
import com.example.data.model.WatchHistoryEntry
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class SanFlixRepository(
    private val db: FirebaseFirestore
) {

    fun observeAdminAdsConfig(): Flow<AdminAdsConfig> = callbackFlow {
        val path = "admin_config/ads"
        val registration = db.collection("admin_config")
            .document("ads")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.GET, path))
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                val config = if (data == null) {
                    AdminAdsConfig()
                } else {
                    AdminAdsConfig(
                        unityGameId = (data["unity_game_id"] as? String
                            ?: data["unityGameId"] as? String).orEmpty(),
                        rewardedPlacementId = (data["rewarded_placement_id"] as? String
                            ?: data["rewarded_id"] as? String
                            ?: data["rewardedPlacementId"] as? String).orEmpty(),
                        interstitialPlacementId = (data["interstitial_placement_id"] as? String
                            ?: data["interstitial_id"] as? String
                            ?: data["interstitialPlacementId"] as? String).orEmpty(),
                        enableRealAds = (data["enable_real_ads"] as? Boolean)
                            ?: (data["enableRealAds"] as? Boolean)
                            ?: false,
                        updatedAt = snapshot.getTimestamp(
                            "updatedAt",
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    )
                }
                trySend(config)
            }
        awaitClose { registration.remove() }
    }

    fun observeSupportConfig(): Flow<SupportConfig> = callbackFlow {
        val path = "admin_config/support"
        val registration = db.collection("admin_config")
            .document("support")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.GET, path))
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                if (data == null) {
                    trySend(SupportConfig())
                    return@addSnapshotListener
                }
                val number = (data["whatsapp_number"] as? String
                    ?: data["whatsappNumber"] as? String)
                    .orEmpty()
                    .filter { it.isDigit() }
                val message = (data["whatsapp_message"] as? String
                    ?: data["whatsappMessage"] as? String)
                    .orEmpty()
                    .trim()
                    .ifBlank { "Hello SanFlix-Pro Support, I need help." }
                val updatedAt = snapshot.getTimestamp(
                    "updatedAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                trySend(
                    SupportConfig(
                        whatsappNumber = number,
                        whatsappMessage = message,
                        updatedAt = updatedAt
                    )
                )
            }
        awaitClose { registration.remove() }
    }

    fun observeAppUpdateConfig(): Flow<AppUpdateConfig?> = callbackFlow {
        val path = "admin_config/app_update"
        val registration = db.collection("admin_config")
            .document("app_update")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.GET, path))
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                if (data == null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                val latestVersion = (data["latest_version"] as? String
                    ?: data["latestVersion"] as? String).orEmpty().trim()
                val versionCode = (data["version_code"] as? Number
                    ?: data["versionCode"] as? Number)?.toInt() ?: 0
                val notesRaw = data["release_notes"] ?: data["releaseNotes"]
                val releaseNotes = when (notesRaw) {
                    is List<*> -> notesRaw.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                    is String -> notesRaw.lines().map { it.trim().removePrefix("•").trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
                val downloadUrl = (data["download_url"] as? String
                    ?: data["downloadUrl"] as? String
                    ?: data["apk_url"] as? String).orEmpty().trim()
                val sizeLabel = (data["size_label"] as? String
                    ?: data["sizeLabel"] as? String).orEmpty().trim()
                val mandatory = (data["mandatory"] as? Boolean) ?: false
                val updatedAt = snapshot.getTimestamp(
                    "updatedAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: snapshot.getTimestamp(
                    "updated_at",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )

                trySend(
                    AppUpdateConfig(
                        latestVersion = latestVersion,
                        versionCode = versionCode,
                        releaseNotes = releaseNotes,
                        downloadUrl = downloadUrl,
                        sizeLabel = sizeLabel,
                        mandatory = mandatory,
                        updatedAt = updatedAt
                    )
                )
            }
        awaitClose { registration.remove() }
    }

    fun observeMovies(): Flow<List<CatalogTitle>> = observeTitleCollection(
        collectionName = "movies",
        defaultIsSeries = false
    )

    fun observeWebSeries(): Flow<List<CatalogTitle>> = observeTitleCollection(
        collectionName = "web_series",
        defaultIsSeries = true
    )

    private fun observeTitleCollection(
        collectionName: String,
        defaultIsSeries: Boolean
    ): Flow<List<CatalogTitle>> = callbackFlow {
        val registration = db.collection(collectionName)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, collectionName))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    parseCatalogTitle(doc, defaultIsSeries, collectionName)
                }.orEmpty().filter { it.published }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeLiveTv(): Flow<List<LiveChannel>> = callbackFlow {
        val path = "live_tv"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    parseLiveChannel(doc)
                }.orEmpty().filter { it.published }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeActresses(): Flow<List<ActressProfile>> = callbackFlow {
        val path = "actresses"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    parseActress(doc)
                }.orEmpty().filter { it.published }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeNotifications(): Flow<List<AdminNotificationItem>> = callbackFlow {
        val path = "notifications"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    parseNotification(doc)
                }.orEmpty().sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeBrokenLinkReports(): Flow<List<BrokenLinkReport>> = callbackFlow {
        val path = "reports"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val contentTitle = (data["contentTitle"] as? String).orEmpty().trim()
                    if (contentTitle.isBlank()) return@mapNotNull null
                    BrokenLinkReport(
                        id = doc.id,
                        contentId = (data["contentId"] as? String).orEmpty(),
                        collection = (data["collection"] as? String).orEmpty().ifBlank { "movies" },
                        contentTitle = contentTitle,
                        failedUrl = (data["failedUrl"] as? String).orEmpty(),
                        description = (data["description"] as? String).orEmpty(),
                        resolved = (data["resolved"] as? Boolean) ?: false,
                        updatedUrl = (data["updatedUrl"] as? String).orEmpty(),
                        createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    )
                }.orEmpty().sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeRegisteredUsers(): Flow<List<UserProfile>> = callbackFlow {
        val path = "users"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.orEmpty().sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    suspend fun submitBrokenLinkReport(
        contentId: String,
        collection: String,
        contentTitle: String,
        failedUrl: String,
        description: String
    ): Result<String> = runCatching {
        val docRef = db.collection("reports").document()
        val payload = mapOf(
            "contentId" to contentId.take(120),
            "collection" to collection.ifBlank { "movies" }.take(30),
            "contentTitle" to contentTitle.trim().take(200),
            "failedUrl" to failedUrl.trim().take(1000),
            "description" to description.trim().take(600),
            "resolved" to false,
            "updatedUrl" to "",
            "createdAt" to FieldValue.serverTimestamp()
        )
        docRef.set(payload).await()
        docRef.id
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.CREATE, "reports")
    }

    suspend fun resolveBrokenLinkReport(
        reportId: String,
        collection: String,
        contentId: String,
        newStreamUrl: String
    ): Result<Unit> = runCatching {
        val cleanUrl = newStreamUrl.trim()
        if (cleanUrl.isNotBlank() && contentId.isNotBlank() && !contentId.startsWith("tmdb_")) {
            val targetCollection = when (collection.lowercase()) {
                "web_series" -> "web_series"
                "live_tv" -> "live_tv"
                else -> "movies"
            }
            db.collection(targetCollection)
                .document(contentId)
                .set(
                    mapOf(
                        "streamUrl" to cleanUrl,
                        "stream_url" to cleanUrl
                    ),
                    SetOptions.merge()
                )
                .await()
        }
        db.collection("reports")
            .document(reportId)
            .set(
                mapOf(
                    "resolved" to true,
                    "updatedUrl" to cleanUrl,
                    "resolvedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.UPDATE, "reports/$reportId")
    }

    fun observeMyList(userId: String): Flow<List<MyListEntry>> = callbackFlow {
        val path = "users/$userId/my_list"
        val registration = db.collection("users")
            .document(userId)
            .collection("my_list")
            .orderBy("addedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        MyListEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.orEmpty()
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeWatchHistory(userId: String): Flow<List<WatchHistoryEntry>> = callbackFlow {
        val path = "users/$userId/watch_history"
        val registration = db.collection("users")
            .document(userId)
            .collection("watch_history")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.LIST, path))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        WatchHistoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.orEmpty()
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    suspend fun upsertUserProfile(
        userId: String,
        displayName: String,
        email: String,
        selectedTheme: String,
        dataSaverEnabled: Boolean
    ): Result<Unit> = runCatching {
        val payload = mapOf(
            "displayName" to displayName.take(80),
            "email" to email.take(120),
            "selectedTheme" to selectedTheme,
            "dataSaverEnabled" to dataSaverEnabled,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users")
            .document(userId)
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "users/$userId")
    }

    suspend fun addToMyList(userId: String, title: CatalogTitle): Result<Unit> = runCatching {
        val payload = mapOf(
            "titleId" to title.id,
            "title" to title.title,
            "language" to title.language,
            "qualityBadge" to title.qualityBadge,
            "posterDrawableKey" to title.posterDrawableKey,
            "posterUrl" to title.posterUrl,
            "addedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users")
            .document(userId)
            .collection("my_list")
            .document(title.id)
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "users/$userId/my_list/${title.id}")
    }

    suspend fun removeFromMyList(userId: String, titleId: String): Result<Unit> = runCatching {
        db.collection("users")
            .document(userId)
            .collection("my_list")
            .document(titleId)
            .delete()
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.DELETE, "users/$userId/my_list/$titleId")
    }

    suspend fun saveWatchProgress(
        userId: String,
        titleId: String,
        title: String,
        episodeLabel: String,
        positionMs: Long,
        durationMs: Long,
        posterDrawableKey: String,
        posterUrl: String
    ): Result<Unit> = runCatching {
        val fraction = if (durationMs > 0L) {
            (positionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
        } else 0.0
        val payload = mapOf(
            "titleId" to titleId,
            "title" to title,
            "episodeLabel" to episodeLabel,
            "positionMs" to positionMs.coerceAtLeast(0L),
            "durationMs" to durationMs.coerceAtLeast(0L),
            "progressFraction" to fraction,
            "posterDrawableKey" to posterDrawableKey,
            "posterUrl" to posterUrl,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users")
            .document(userId)
            .collection("watch_history")
            .document(titleId)
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "users/$userId/watch_history/$titleId")
    }

    // =========================================================================
    // ADMIN STUDIO FIRESTORE WRITES (Verified Admin Only via Firestore Rules)
    // =========================================================================

    suspend fun publishAdminContent(
        collection: String,
        title: String,
        quality: String,
        category: String,
        language: String,
        posterUrl: String,
        bannerUrl: String,
        streamUrl: String,
        isFeatured: Boolean,
        isLive: Boolean
    ): Result<String> = runCatching {
        val targetCollection = when (collection.lowercase()) {
            "web_series" -> "web_series"
            "live_tv" -> "live_tv"
            else -> "movies"
        }
        val docRef = db.collection(targetCollection).document()
        val parsedGenres = category.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val resolvedQuality = quality.trim().ifBlank { "4K HDR" }
        val resolvedLanguage = language.trim().ifBlank { "Hindi" }
        val resolvedPoster = posterUrl.trim()
        val resolvedBanner = bannerUrl.trim()

        val payload = if (targetCollection == "live_tv") {
            mapOf(
                "name" to title.trim(),
                "title" to title.trim(),
                "badgeText" to title.trim().take(6).uppercase().ifBlank { "LIVE" },
                "quality" to resolvedQuality,
                "qualityBadge" to resolvedQuality,
                "category" to category.trim().ifBlank { "Entertainment" },
                "language" to resolvedLanguage,
                "logoUrl" to resolvedPoster,
                "posterUrl" to resolvedPoster,
                "bannerUrl" to resolvedBanner,
                "streamUrl" to streamUrl.trim(),
                "isFeatured" to isFeatured,
                "is_featured" to isFeatured,
                "isLive" to true,
                "liveNow" to true,
                "published" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
        } else {
            mapOf(
                "title" to title.trim(),
                "quality" to resolvedQuality,
                "qualityBadge" to resolvedQuality,
                "category" to category.trim(),
                "genres" to parsedGenres,
                "language" to resolvedLanguage,
                "posterUrl" to resolvedPoster,
                "bannerUrl" to resolvedBanner,
                "streamUrl" to streamUrl.trim(),
                "isFeatured" to isFeatured,
                "is_featured" to isFeatured,
                "featuredHero" to isFeatured,
                "isLive" to isLive,
                "series" to (targetCollection == "web_series"),
                "published" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
        }

        docRef.set(payload).await()
        docRef.id
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.CREATE, collection)
    }

    suspend fun publishContentPackage(pkg: AdminContentPackage): Result<String> = runCatching {
        val targetCollection = when (pkg.collection.lowercase()) {
            "web_series" -> "web_series"
            "live_tv" -> "live_tv"
            else -> "movies"
        }
        val docRef = if (pkg.editDocId.isNotBlank()) {
            db.collection(targetCollection).document(pkg.editDocId)
        } else {
            db.collection(targetCollection).document()
        }
        val mergedTags = buildList {
            addAll(pkg.tags)
            if (pkg.isPremium) add("Premium")
            if (pkg.matureRestricted) add("18+ Hub")
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val castList = pkg.castCrew.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val backupUrls = listOf(pkg.server2Url, pkg.server3Url, pkg.server4Url)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val resolvedQuality = when {
            pkg.downloadHdr.isNotBlank() || pkg.isPremium -> "4K HDR"
            pkg.download1080p.isNotBlank() -> "1080p HD"
            else -> "HD"
        }
        val serializedEpisodes = pkg.episodes.mapIndexed { idx, ep ->
            mapOf(
                "number" to ep.number.coerceAtLeast(idx + 1),
                "season" to ep.season.coerceAtLeast(1),
                "title" to ep.title.ifBlank { "Episode ${idx + 1}" },
                "durationLabel" to ep.durationLabel.ifBlank { "42m" },
                "synopsis" to ep.synopsis,
                "streamUrl" to ep.streamUrl.trim(),
                "downloadUrl" to ep.downloadUrl.trim()
            )
        }

        val payload: Map<String, Any> = if (targetCollection == "live_tv") {
            mapOf(
                "name" to pkg.title.trim(),
                "title" to pkg.title.trim(),
                "badgeText" to pkg.title.trim().take(6).uppercase().ifBlank { "LIVE" },
                "quality" to resolvedQuality,
                "qualityBadge" to resolvedQuality,
                "category" to mergedTags.firstOrNull().orEmpty().ifBlank { "Entertainment" },
                "language" to pkg.language.trim().ifBlank { "Hindi" },
                "currentProgram" to pkg.synopsis.trim().ifBlank { "Live Broadcast" },
                "logoUrl" to pkg.posterUrl.trim(),
                "posterUrl" to pkg.posterUrl.trim(),
                "bannerUrl" to pkg.bannerUrl.trim(),
                "streamUrl" to pkg.server1Url.trim(),
                "backupStreamUrls" to backupUrls,
                "isFeatured" to pkg.isFeatured,
                "is_featured" to pkg.isFeatured,
                "isLive" to true,
                "liveNow" to true,
                "matureRestricted" to (pkg.matureRestricted || pkg.isMatureLive),
                "published" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
        } else {
            mapOf(
                "title" to pkg.title.trim(),
                "tmdbId" to pkg.tmdbId.trim(),
                "synopsis" to pkg.synopsis.trim(),
                "castNames" to castList,
                "rating" to pkg.rating,
                "quality" to resolvedQuality,
                "qualityBadge" to resolvedQuality,
                "category" to mergedTags.joinToString(", "),
                "genres" to mergedTags,
                "language" to pkg.language.trim().ifBlank { "Hindi" },
                "releaseYear" to pkg.releaseYear,
                "seasonsCount" to pkg.seasonsCount,
                "durationLabel" to if (targetCollection == "web_series") {
                    "${pkg.seasonsCount}S • ${maxOf(pkg.episodesCount, serializedEpisodes.size)} Eps"
                } else "2h 15m",
                "mediaFormat" to pkg.mediaFormat,
                "streamType" to pkg.streamType,
                "directStreamingMode" to pkg.directStreamingMode,
                "matureRestricted" to pkg.matureRestricted,
                "maturityRating" to if (pkg.matureRestricted) "A 18+" else "U/A 13+",
                "posterUrl" to pkg.posterUrl.trim(),
                "bannerUrl" to pkg.bannerUrl.trim(),
                "streamUrl" to pkg.server1Url.trim(),
                "backupStreamUrls" to backupUrls,
                "trailerYoutubeId" to pkg.trailerYoutubeId.trim(),
                "download480p" to pkg.download480p.trim(),
                "download720p" to pkg.download720p.trim(),
                "download1080p" to pkg.download1080p.trim(),
                "downloadHdr" to pkg.downloadHdr.trim(),
                "isFeatured" to pkg.isFeatured,
                "is_featured" to pkg.isFeatured,
                "featuredHero" to pkg.isFeatured,
                "isLive" to (pkg.isLive || pkg.isMatureLive),
                "series" to (targetCollection == "web_series"),
                "episodes" to serializedEpisodes,
                "published" to true,
                "createdAt" to FieldValue.serverTimestamp()
            )
        }

        docRef.set(payload, SetOptions.merge()).await()
        docRef.id
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, pkg.collection)
    }

    suspend fun bulkImportLiveChannels(channels: List<LiveChannel>): Result<Int> = runCatching {
        val validChannels = channels.filter {
            it.name.isNotBlank() &&
                it.streamUrl.trim().startsWith("https://") &&
                !it.streamUrl.contains("example.com", ignoreCase = true) &&
                it.logoUrl.trim().startsWith("https://")
        }
        if (validChannels.isEmpty()) return@runCatching 0

        var importedCount = 0
        validChannels.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { ch ->
                val docId = ch.id.ifBlank {
                    "live_${ch.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
                }.take(80)
                val docRef = db.collection("live_tv").document(docId)
                val payload = mapOf(
                    "channel_name" to ch.name.trim(),
                    "name" to ch.name.trim(),
                    "title" to ch.name.trim(),
                    "badgeText" to ch.badgeText.ifBlank { ch.name.take(6).uppercase() },
                    "category" to ch.category.ifBlank { "News" },
                    "region" to ch.region.ifBlank { "Global" },
                    "language" to ch.language.ifBlank { "English" },
                    "currentProgram" to ch.currentProgram.ifBlank { "${ch.name} Live" },
                    "logoUrl" to ch.logoUrl.trim(),
                    "logo_url" to ch.logoUrl.trim(),
                    "posterUrl" to ch.logoUrl.trim(),
                    "streamUrl" to ch.streamUrl.trim(),
                    "stream_url" to ch.streamUrl.trim(),
                    "qualityBadge" to ch.qualityBadge.ifBlank { "HD LIVE" },
                    "accentHex" to ch.accentHex.ifBlank { "#E50914" },
                    "isFeatured" to ch.isFeatured,
                    "is_featured" to ch.isFeatured,
                    "featured" to ch.isFeatured,
                    "liveNow" to true,
                    "isLive" to true,
                    "published" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                batch.set(docRef, payload, SetOptions.merge())
                importedCount++
            }
            batch.commit().await()
        }
        importedCount
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "live_tv")
    }

    suspend fun toggleContentFeatured(
        collection: String,
        docId: String,
        isFeatured: Boolean
    ): Result<Unit> = runCatching {
        val targetCollection = when (collection.lowercase()) {
            "web_series" -> "web_series"
            "live_tv" -> "live_tv"
            else -> "movies"
        }
        val payload = mapOf(
            "isFeatured" to isFeatured,
            "is_featured" to isFeatured,
            "featuredHero" to isFeatured
        )
        db.collection(targetCollection)
            .document(docId)
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.UPDATE, "$collection/$docId")
    }

    suspend fun deleteContentItem(
        collection: String,
        docId: String
    ): Result<Unit> = runCatching {
        val targetCollection = when (collection.lowercase()) {
            "web_series" -> "web_series"
            "live_tv" -> "live_tv"
            else -> "movies"
        }
        db.collection(targetCollection)
            .document(docId)
            .delete()
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.DELETE, "$collection/$docId")
    }

    suspend fun saveAdminAdsConfig(
        enableRealAds: Boolean,
        unityGameId: String,
        rewardedPlacementId: String,
        interstitialPlacementId: String
    ): Result<Unit> = runCatching {
        val payload = mapOf(
            "enable_real_ads" to enableRealAds,
            "enableRealAds" to enableRealAds,
            "unity_game_id" to unityGameId.trim(),
            "unityGameId" to unityGameId.trim(),
            "rewarded_placement_id" to rewardedPlacementId.trim(),
            "rewardedPlacementId" to rewardedPlacementId.trim(),
            "interstitial_placement_id" to interstitialPlacementId.trim(),
            "interstitialPlacementId" to interstitialPlacementId.trim(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("admin_config")
            .document("ads")
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "admin_config/ads")
    }

    suspend fun publishAdminNotification(
        title: String,
        message: String,
        posterUrl: String,
        targetContentId: String,
        type: String
    ): Result<Unit> = runCatching {
        val cleanType = type.trim().uppercase().ifBlank { "CONTENT" }
        val payload = mapOf(
            "title" to title.trim(),
            "message" to message.trim(),
            "posterUrl" to posterUrl.trim(),
            "targetContentId" to targetContentId.trim(),
            "targetId" to targetContentId.trim(),
            "type" to cleanType,
            "category" to cleanType,
            "topic" to "sanflix_all_users",
            "createdAt" to FieldValue.serverTimestamp()
        )
        db.collection("notifications")
            .document()
            .set(payload)
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.CREATE, "notifications")
    }

    suspend fun publishOtaRelease(
        latestVersion: String,
        apkUrl: String,
        releaseNotes: String
    ): Result<Unit> = runCatching {
        val cleanVersion = latestVersion.trim().removePrefix("v").removePrefix("V")
        val cleanUrl = apkUrl.trim()
        val cleanNotes = releaseNotes.trim()
        val payload = mapOf(
            "latest_version" to cleanVersion,
            "apk_url" to cleanUrl,
            "download_url" to cleanUrl,
            "release_notes" to cleanNotes,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("admin_config")
            .document("app_update")
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "admin_config/app_update")
    }

    suspend fun saveWhatsAppSupportConfig(
        whatsappNumber: String,
        whatsappMessage: String
    ): Result<Unit> = runCatching {
        val digitsOnly = whatsappNumber.filter { it.isDigit() }
        val cleanMsg = whatsappMessage.trim().ifBlank { "Hello SanFlix-Pro Support, I need help." }
        val payload = mapOf(
            "whatsapp_number" to digitsOnly,
            "whatsapp_message" to cleanMsg,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("admin_config")
            .document("support")
            .set(payload, SetOptions.merge())
            .await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "admin_config/support")
    }

    private fun parseCatalogTitle(
        doc: DocumentSnapshot,
        defaultIsSeries: Boolean,
        collectionName: String
    ): CatalogTitle? {
        val data = doc.data ?: return null
        val title = (data["title"] as? String ?: data["name"] as? String).orEmpty().trim()
        if (title.isBlank()) return null

        val genres = (data["genres"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            ?: ((data["category"] as? String) ?: (data["genre"] as? String))
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

        val castNames = (data["castNames"] as? List<*> ?: data["cast"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val actressIds = (data["actressIds"] as? List<*> ?: data["actress_ids"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val episodesRaw = data["episodes"] as? List<*>
        val episodes = episodesRaw?.mapIndexedNotNull { idx, raw ->
            val map = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            EpisodeItem(
                number = (map["number"] as? Number)?.toInt() ?: (idx + 1),
                season = (map["season"] as? Number)?.toInt() ?: 1,
                title = (map["title"] as? String).orEmpty().ifBlank { "Episode ${idx + 1}" },
                durationLabel = (map["durationLabel"] as? String
                    ?: map["duration"] as? String).orEmpty(),
                synopsis = (map["synopsis"] as? String ?: map["description"] as? String).orEmpty(),
                streamUrl = (map["streamUrl"] as? String
                    ?: map["stream_url"] as? String
                    ?: map["video_url"] as? String).orEmpty(),
                downloadUrl = (map["downloadUrl"] as? String
                    ?: map["download_url"] as? String).orEmpty()
            )
        }.orEmpty()

        val backupStreamUrls = (data["backupStreamUrls"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val isFeatured = (data["isFeatured"] as? Boolean)
            ?: (data["is_featured"] as? Boolean)
            ?: (data["featuredHero"] as? Boolean)
            ?: (data["featured"] as? Boolean)
            ?: false

        val createdAtMs = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time
            ?: (data["createdAt"] as? Number)?.toLong()
            ?: 0L

        val resolvedBanner = (data["bannerUrl"] as? String
            ?: data["banner_url"] as? String).orEmpty()
        val resolvedPoster = (data["posterUrl"] as? String
            ?: data["poster_url"] as? String
            ?: data["poster"] as? String
            ?: resolvedBanner).orEmpty()

        return CatalogTitle(
            id = doc.id,
            title = title,
            synopsis = (data["synopsis"] as? String ?: data["description"] as? String).orEmpty(),
            language = (data["language"] as? String).orEmpty().ifBlank { "Hindi" },
            genres = genres,
            network = (data["network"] as? String ?: data["platform"] as? String)
                .orEmpty()
                .ifBlank { "SanFlix Originals" },
            qualityBadge = (data["qualityBadge"] as? String
                ?: data["quality_badge"] as? String
                ?: data["quality"] as? String).orEmpty().ifBlank { "4K HDR" },
            releaseYear = (data["releaseYear"] as? Number
                ?: data["release_year"] as? Number
                ?: data["year"] as? Number)?.toInt() ?: 2025,
            durationLabel = (data["durationLabel"] as? String
                ?: data["duration"] as? String).orEmpty(),
            rating = (data["rating"] as? Number)?.toDouble() ?: 0.0,
            maturityRating = (data["maturityRating"] as? String
                ?: data["maturity_rating"] as? String).orEmpty().ifBlank { "U/A 13+" },
            posterDrawableKey = (data["posterDrawableKey"] as? String).orEmpty(),
            posterUrl = resolvedPoster,
            bannerUrl = resolvedBanner,
            streamUrl = (data["streamUrl"] as? String
                ?: data["stream_url"] as? String
                ?: data["video_url"] as? String).orEmpty(),
            backupStreamUrls = backupStreamUrls,
            trailerYoutubeId = (data["trailerYoutubeId"] as? String).orEmpty(),
            download480p = (data["download480p"] as? String).orEmpty(),
            download720p = (data["download720p"] as? String).orEmpty(),
            download1080p = (data["download1080p"] as? String).orEmpty(),
            downloadHdr = (data["downloadHdr"] as? String).orEmpty(),
            tmdbId = (data["tmdbId"] as? String).orEmpty(),
            mediaFormat = (data["mediaFormat"] as? String).orEmpty().ifBlank { if (defaultIsSeries) "Web Series" else "Movie" },
            streamType = (data["streamType"] as? String).orEmpty().ifBlank { "Auto-Detect (Recommended)" },
            directStreamingMode = (data["directStreamingMode"] as? Boolean) ?: true,
            matureRestricted = (data["matureRestricted"] as? Boolean) ?: false,
            seasonsCount = (data["seasonsCount"] as? Number)?.toInt() ?: 1,
            actressIds = actressIds,
            castNames = castNames,
            featuredHero = isFeatured,
            isLive = (data["isLive"] as? Boolean) ?: (data["is_live"] as? Boolean) ?: false,
            collectionName = collectionName,
            topTenCategory = (data["topTenCategory"] as? String
                ?: data["top_ten_category"] as? String).orEmpty().ifBlank { "Global Movies" },
            topTenRank = (data["topTenRank"] as? Number
                ?: data["top_ten_rank"] as? Number)?.toInt() ?: 0,
            series = (data["series"] as? Boolean)
                ?: (data["is_series"] as? Boolean)
                ?: defaultIsSeries,
            episodes = episodes,
            published = (data["published"] as? Boolean) ?: true,
            createdAtMillis = createdAtMs
        )
    }

    private fun parseLiveChannel(doc: DocumentSnapshot): LiveChannel? {
        val data = doc.data ?: return null
        val name = (data["channel_name"] as? String
            ?: data["name"] as? String
            ?: data["title"] as? String).orEmpty().trim()
        if (name.isBlank()) return null

        val createdAtMs = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time
            ?: (data["createdAt"] as? Number)?.toLong()
            ?: 0L

        return LiveChannel(
            id = doc.id,
            name = name,
            badgeText = (data["badgeText"] as? String
                ?: data["badge_text"] as? String
                ?: name.take(6).uppercase()).ifBlank { "LIVE" },
            category = (data["category"] as? String).orEmpty().ifBlank { "Entertainment" },
            region = (data["region"] as? String).orEmpty().trim(),
            language = (data["language"] as? String).orEmpty().ifBlank { "Hindi" },
            currentProgram = (data["currentProgram"] as? String
                ?: data["current_program"] as? String
                ?: data["description"] as? String).orEmpty(),
            viewerCountLabel = (data["viewerCountLabel"] as? String
                ?: data["viewers"] as? String).orEmpty(),
            accentHex = (data["accentHex"] as? String
                ?: data["accent_hex"] as? String).orEmpty().ifBlank { "#E50914" },
            streamUrl = (data["streamUrl"] as? String
                ?: data["stream_url"] as? String
                ?: data["m3u8_url"] as? String).orEmpty(),
            logoUrl = (data["logoUrl"] as? String
                ?: data["logo_url"] as? String
                ?: data["posterUrl"] as? String
                ?: data["poster_url"] as? String).orEmpty(),
            bannerUrl = (data["bannerUrl"] as? String
                ?: data["banner_url"] as? String).orEmpty(),
            qualityBadge = (data["qualityBadge"] as? String
                ?: data["quality"] as? String).orEmpty().ifBlank { "HD LIVE" },
            isFeatured = (data["isFeatured"] as? Boolean)
                ?: (data["is_featured"] as? Boolean)
                ?: (data["featured"] as? Boolean)
                ?: false,
            liveNow = (data["liveNow"] as? Boolean)
                ?: (data["isLive"] as? Boolean)
                ?: (data["live_now"] as? Boolean)
                ?: true,
            published = (data["published"] as? Boolean) ?: true,
            createdAtMillis = createdAtMs
        )
    }

    private fun parseActress(doc: DocumentSnapshot): ActressProfile? {
        val data = doc.data ?: return null
        val name = (data["name"] as? String).orEmpty().trim()
        if (name.isBlank()) return null

        val initials = (data["initials"] as? String).orEmpty().ifBlank {
            name.split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "SF" }
        }

        return ActressProfile(
            id = doc.id,
            name = name,
            initials = initials,
            knownFor = (data["knownFor"] as? String
                ?: data["known_for"] as? String).orEmpty(),
            ringColorHex = (data["ringColorHex"] as? String
                ?: data["ring_color_hex"] as? String).orEmpty().ifBlank { "#E50914" },
            avatarDrawableKey = (data["avatarDrawableKey"] as? String).orEmpty(),
            avatarUrl = (data["avatarUrl"] as? String
                ?: data["avatar_url"] as? String
                ?: data["photo_url"] as? String).orEmpty(),
            published = (data["published"] as? Boolean) ?: true
        )
    }

    private fun parseNotification(doc: DocumentSnapshot): AdminNotificationItem? {
        val data = doc.data ?: return null
        val title = (data["title"] as? String).orEmpty().trim()
        if (title.isBlank()) return null

        val createdAt: Timestamp? = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        ) ?: doc.getTimestamp(
            "created_at",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )

        return AdminNotificationItem(
            id = doc.id,
            title = title,
            message = (data["message"] as? String ?: data["body"] as? String).orEmpty(),
            category = (data["category"] as? String ?: data["type"] as? String)
                .orEmpty()
                .uppercase()
                .ifBlank { "NEW_MOVIE" },
            posterUrl = (data["posterUrl"] as? String
                ?: data["poster_url"] as? String
                ?: data["image_url"] as? String).orEmpty(),
            targetId = (data["targetContentId"] as? String
                ?: data["targetId"] as? String
                ?: data["target_id"] as? String
                ?: data["movie_id"] as? String).orEmpty(),
            createdAt = createdAt
        )
    }

    suspend fun deleteUserAccountData(uid: String): Result<Unit> = runCatching {
        val userDoc = db.collection("users").document(uid)
        val myListDocs = userDoc.collection("my_list").get().await().documents
        val historyDocs = userDoc.collection("watch_history").get().await().documents
        val batch = db.batch()
        myListDocs.forEach { batch.delete(it.reference) }
        historyDocs.forEach { batch.delete(it.reference) }
        batch.delete(userDoc)
        batch.commit().await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.DELETE, "users/$uid")
    }
}
