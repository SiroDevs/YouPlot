package com.you.plot.core.data.impls

import androidx.room.withTransaction
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.database.model.BeaconEntity
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconDashboardItem
import com.you.plot.core.domain.entity.BeaconLocalState
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconRetentionHours
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.repos.AccountSessionStore
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.core.domain.repos.BeaconRemoteApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

// Coordinates authenticated beacon calls and plan-scoped Room state.
@Singleton
class BeaconLifecycleRepoImpl @Inject constructor(
    private val database: AppDatabase,
    private val beaconDao: BeaconDao,
    private val remoteApi: BeaconRemoteApi,
    private val accountSessionStore: AccountSessionStore,
    private val beaconFlushScheduler: BeaconFlushScheduler,
) : BeaconLifecycleRepo {
    override suspend fun create(activityId: Long, request: BeaconCreateRequest): BeaconCredentials {
        require(activityId > 0L) { "Activity id is invalid." }
        val planId = requireNotNull(beaconDao.getPlanIdForActivity(activityId)) { "Plan is unavailable." }
        val previous = beaconDao.getByPlanId(planId)
        require(previous?.status != BeaconPublishStatus.LIVE.value) { "Plan already has a live beacon." }
        val account = requireNotNull(accountSessionStore.get()) { "Sign in to broadcast from this plan." }
        val clientRef = previous?.clientRef?.takeIf(String::isNotBlank) ?: "plan:$planId"
        val credentials = remoteApi.create(clientRef, request)
        val lastSequence = if (credentials.existing) remoteApi.getLastSequence(credentials.remoteId) else 0L
        database.withTransaction {
            if (previous != null && previous.remoteId != credentials.remoteId) {
                database.trackPointDao().clearBeaconAssociation(planId)
            }
            val beacon = if (credentials.existing && previous?.remoteId == credentials.remoteId) {
                previous.copy(
                    slug = credentials.slug,
                    shareUrl = credentials.shareUrl,
                    status = credentials.status,
                    expiresAtMillis = credentials.expiresAtMillis,
                    ownerUserId = account.profile.userId,
                    lastUploadedSequence = maxOf(previous.lastUploadedSequence, lastSequence),
                    nextSequence = maxOf(previous.nextSequence, lastSequence + 1L),
                    updatedAtMillis = now(),
                )
            } else credentials.toEntity(planId, clientRef, account.profile.userId, request, lastSequence)
            beaconDao.upsert(beacon)
        }
        return credentials
    }

    override suspend fun getCredentials(activityId: Long): BeaconCredentials? =
        beaconDao.getByActivityId(activityId)?.toCredentials()

    override suspend fun resetLink(activityId: Long): BeaconCredentials {
        val beacon = requireBeacon(activityId)
        val link = remoteApi.resetLink(beacon.remoteId)
        val updated = beacon.copy(slug = link.slug, shareUrl = link.shareUrl, updatedAtMillis = now())
        beaconDao.upsert(updated)
        return updated.toCredentials()
    }

    override fun observeState(activityId: Long): Flow<BeaconLocalState?> =
        beaconDao.observeByActivityId(activityId).map { beacon -> beacon?.toLocalState() }

    override fun observeDashboard(): Flow<List<BeaconDashboardItem>> =
        beaconDao.observeDashboardRows().distinctUntilChanged().map { rows ->
            rows.map { row -> BeaconDashboardItem(
                activityId = row.activityId,
                planId = row.planId,
                routeId = row.routeId,
                activityStatus = row.activityStatus,
                startedAtMillis = row.startedAtMillis,
                beaconStatus = row.beaconStatus,
                createdAtMillis = row.createdAtMillis,
                expiresAtMillis = row.expiresAtMillis,
                shareUrl = row.shareUrl.takeIf(String::isNotBlank),
            ) }
        }

    override suspend fun setState(activityId: Long, status: BeaconPublishStatus, stats: BeaconStats?) {
        val beacon = requireBeacon(activityId)
        remoteApi.setState(beacon.remoteId, status, stats)
        beaconDao.upsert(beacon.copy(status = status.value, updatedAtMillis = now()))
        if (status == BeaconPublishStatus.LIVE) beaconFlushScheduler.enqueueNow(activityId)
    }

    // Persists gallery visibility only after the server accepts the change.
    override suspend fun setGalleryVisibility(activityId: Long, enabled: Boolean) {
        val beacon = requireBeacon(activityId)
        if (beacon.galleryEnabled == enabled) return
        remoteApi.setGalleryVisibility(beacon.remoteId, enabled)
        beaconDao.upsert(beacon.copy(galleryEnabled = enabled, updatedAtMillis = now()))
    }

    override suspend fun updateStats(activityId: Long, stats: BeaconStats) {
        val beacon = requireBeacon(activityId)
        if (beacon.status == BeaconPublishStatus.LIVE.value) {
            remoteApi.updateStats(beacon.remoteId, stats)
        }
    }

    override suspend fun end(activityId: Long, retentionHours: Int) {
        val beacon = requireBeacon(activityId)
        if (retentionHours == BeaconRetentionHours.DELETE_NOW) {
            delete(activityId)
            return
        }
        val endedAt = now()
        val expiry = remoteApi.end(beacon.remoteId, retentionHours) ?: endedAt
        beaconDao.upsert(beacon.copy(status = "ended", expiresAtMillis = expiry, updatedAtMillis = endedAt))
    }

    override suspend fun delete(activityId: Long) {
        val beacon = beaconDao.getByActivityId(activityId) ?: return
        remoteApi.end(beacon.remoteId, 0)
        database.withTransaction {
            beaconDao.deleteForPlan(beacon.planId)
            database.trackPointDao().clearBeaconAssociation(beacon.planId)
        }
    }

    private suspend fun requireBeacon(activityId: Long) =
        requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
}

private fun BeaconCredentials.toEntity(
    planId: Long,
    clientRef: String,
    ownerUserId: String,
    request: BeaconCreateRequest,
    lastSequence: Long,
) = BeaconEntity(
    planId = planId,
    clientRef = clientRef,
    ownerUserId = ownerUserId,
    remoteId = remoteId,
    slug = slug,
    shareUrl = shareUrl,
    status = status,
    createdAtMillis = now(),
    expiresAtMillis = expiresAtMillis,
    updatedAtMillis = now(),
    lastUploadedSequence = lastSequence,
    nextSequence = lastSequence + 1L,
    showSpeed = request.showSpeed,
    delaySeconds = request.delaySeconds,
    chatMode = request.chatMode,
)

private fun BeaconEntity.toCredentials() = BeaconCredentials(
    remoteId = remoteId,
    slug = slug,
    shareUrl = shareUrl,
    expiresAtMillis = expiresAtMillis,
    status = status,
)

private fun BeaconEntity.toLocalState() = BeaconLocalState(
    status = status,
    showSpeed = showSpeed,
    delaySeconds = delaySeconds,
    chatMode = chatMode,
    galleryEnabled = galleryEnabled,
)

private fun now() = System.currentTimeMillis()
