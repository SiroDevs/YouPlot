package com.you.plot.core.data.impls

import androidx.room.withTransaction
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.domain.entity.BeaconDashboardItem
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconLocalState
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

// Coordinates remote beacon calls, encrypted credentials, and Room state.
@Singleton
class BeaconLifecycleRepoImpl @Inject constructor(
    private val database: AppDatabase,
    private val beaconDao: BeaconDao,
    private val remoteApi: BeaconRemoteApi,
    private val tokenStore: BeaconTokenStore,
    private val beaconFlushScheduler: BeaconFlushScheduler,
) : BeaconLifecycleRepo {

    // Creates a beacon, then saves its credentials separately from Room.
    override suspend fun create(activityId: Long, request: BeaconCreateRequest): BeaconCredentials {
        require(activityId > 0L) { "Activity id is invalid." }
        val existing = beaconDao.getByActivityId(activityId)
        require(existing?.status != BeaconPublishStatus.LIVE.value &&
            existing?.status != BeaconPublishStatus.PAUSED.value) { "Activity already has a live beacon." }
        val previousCredentials = tokenStore.get(activityId)
        val credentials = remoteApi.create(request)

        try {
            tokenStore.save(activityId, credentials)
            beaconDao.upsert(credentials.toEntity(activityId, request))
        } catch (exception: Exception) {
            if (previousCredentials == null) runCatching { tokenStore.delete(activityId) }
            else runCatching { tokenStore.save(activityId, previousCredentials) }
            runCatching { remoteApi.end(credentials.publishToken, 0) }
            throw exception
        }
        return credentials
    }

    // Retrieves the stored share link and publish token for an activity.
    override suspend fun getCredentials(activityId: Long): BeaconCredentials? = tokenStore.get(activityId)

    // Saves the replacement link in encrypted storage and refreshes the owner flow.
    override suspend fun resetLink(activityId: Long): BeaconCredentials {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        val shareLink = remoteApi.resetLink(credentials.publishToken)
        val updated = credentials.copy(slug = shareLink.slug, shareUrl = shareLink.shareUrl)
        tokenStore.save(activityId, updated)
        val beacon = requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
        beaconDao.upsert(beacon.copy(updatedAtMillis = System.currentTimeMillis()))
        return updated
    }

    // Observes non-secret local beacon state for the active tracking screen.
    override fun observeState(activityId: Long): Flow<BeaconLocalState?> =
        beaconDao.observeByActivityId(activityId).map { beacon ->
            beacon?.let {
                BeaconLocalState(
                    status = it.status,
                    showSpeed = it.showSpeed,
                    delaySeconds = it.delaySeconds,
                    chatMode = it.chatMode,
                    galleryEnabled = it.galleryEnabled,
                )
            }
        }

    // Observes owner history while loading share links from encrypted storage.
    override fun observeDashboard(): Flow<List<BeaconDashboardItem>> =
        beaconDao.observeDashboardRows().distinctUntilChanged().map { rows ->
            rows.map { row ->
                BeaconDashboardItem(
                    activityId = row.activityId,
                    planId = row.planId,
                    routeId = row.routeId,
                    activityStatus = row.activityStatus,
                    startedAtMillis = row.startedAtMillis,
                    beaconStatus = row.beaconStatus,
                    createdAtMillis = row.createdAtMillis,
                    expiresAtMillis = row.expiresAtMillis,
                    shareUrl = runCatching { tokenStore.get(row.activityId)?.shareUrl }.getOrNull(),
                )
            }
        }

    // Updates the remote beacon and its matching Room state.
    override suspend fun setState(activityId: Long, status: BeaconPublishStatus, stats: BeaconStats?) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        remoteApi.setState(credentials.publishToken, status, stats)
        val beacon = requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
        beaconDao.upsert(beacon.copy(status = status.value, updatedAtMillis = System.currentTimeMillis()))
        if (status == BeaconPublishStatus.LIVE) beaconFlushScheduler.enqueue(activityId)
    }

    // Ends remote sharing and records its local ended state.
    override suspend fun end(activityId: Long, retentionHours: Int) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        val remoteExpiry = remoteApi.end(credentials.publishToken, retentionHours)
        val endedAt = System.currentTimeMillis()
        val beacon = requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
        val expiresAt = remoteExpiry ?: endedAt
        beaconDao.upsert(
            beacon.copy(
                status = "ended",
                expiresAtMillis = expiresAt,
                updatedAtMillis = endedAt,
            ),
        )
    }

    // Revokes the share URL, credentials, and local upload associations.
    override suspend fun delete(activityId: Long) {
        require(activityId > 0L) { "Activity id is invalid." }
        val beacon = beaconDao.getByActivityId(activityId)
        val credentials = tokenStore.get(activityId)
        val now = System.currentTimeMillis()
        val remoteAlreadyRevoked = beacon != null && beacon.status == "ended" && beacon.expiresAtMillis <= now
        if (credentials != null && credentials.expiresAtMillis > now && !remoteAlreadyRevoked) {
            val remoteExpiry = remoteApi.end(credentials.publishToken, 0)
            beacon?.let {
                beaconDao.upsert(
                    it.copy(
                        status = "ended",
                        expiresAtMillis = remoteExpiry ?: now,
                        updatedAtMillis = now,
                    ),
                )
            }
        } else if (beacon != null && beacon.status in ACTIVE_BEACON_STATUSES && beacon.expiresAtMillis > now) {
            error("Active beacon credentials are unavailable.")
        }
        tokenStore.delete(activityId)
        database.withTransaction {
            beaconDao.deleteForActivity(activityId)
            database.trackPointDao().clearBeaconAssociation(activityId)
        }
    }
}

// Converts the API response and selected options into non-secret Room state.
private fun BeaconCredentials.toEntity(activityId: Long, request: BeaconCreateRequest) = BeaconEntity(
    activityId = activityId,
    remoteId = remoteId,
    status = BeaconPublishStatus.LIVE.value,
    createdAtMillis = System.currentTimeMillis(),
    expiresAtMillis = expiresAtMillis,
    updatedAtMillis = System.currentTimeMillis(),
    lastUploadedSequence = 0L,
    showSpeed = request.showSpeed,
    delaySeconds = request.delaySeconds,
    chatMode = request.chatMode,
    galleryEnabled = true,
)

private val ACTIVE_BEACON_STATUSES = setOf(BeaconPublishStatus.LIVE.value, BeaconPublishStatus.PAUSED.value)

