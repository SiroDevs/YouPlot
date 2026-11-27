package com.you.plot.core.data.impls

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import com.you.plot.core.domain.repos.BeaconMediaRemoteApi
import com.you.plot.core.domain.repos.BeaconMediaRepo
import com.you.plot.core.domain.repos.BeaconTokenStore
import com.you.plot.core.domain.repos.TrackPointRepo
import javax.inject.Inject
import javax.inject.Singleton

// Resolves owner credentials and supplies only a safe, uploaded pin location.
@Singleton
class BeaconMediaRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val tokenStore: BeaconTokenStore,
    private val trackPointRepo: TrackPointRepo,
    private val remoteApi: BeaconMediaRemoteApi,
) : BeaconMediaRepo {
    override suspend fun getMedia(activityId: Long): List<BeaconMediaItem> {
        val credentials = tokenStore.get(activityId) ?: return emptyList()
        return remoteApi.getMedia(credentials.slug)
    }

    override suspend fun upload(activityId: Long, photo: BeaconPhotoUpload): BeaconMediaItem {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        val position = trackPointRepo.getLatestUploadedPoint(activityId)
        return remoteApi.upload(
            credentials.publishToken,
            credentials.slug,
            photo,
            position?.latitude,
            position?.longitude,
        )
    }

    override suspend fun delete(activityId: Long, mediaId: String) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        remoteApi.delete(credentials.publishToken, credentials.slug, mediaId)
    }

    override suspend fun setGalleryEnabled(activityId: Long, enabled: Boolean) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        remoteApi.setGalleryEnabled(credentials.publishToken, credentials.slug, enabled)
        val beacon = requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
        beaconDao.upsert(beacon.copy(galleryEnabled = enabled, updatedAtMillis = System.currentTimeMillis()))
    }
}
