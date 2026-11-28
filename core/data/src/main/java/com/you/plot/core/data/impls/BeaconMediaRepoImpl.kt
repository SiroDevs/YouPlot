package com.you.plot.core.data.impls

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import com.you.plot.core.domain.repos.BeaconMediaRemoteApi
import com.you.plot.core.domain.repos.BeaconMediaRepo
import com.you.plot.core.domain.repos.TrackPointRepo
import javax.inject.Inject
import javax.inject.Singleton

// Resolves plan beacon ids and supplies only a confirmed uploaded pin location.
@Singleton
class BeaconMediaRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val trackPointRepo: TrackPointRepo,
    private val remoteApi: BeaconMediaRemoteApi,
) : BeaconMediaRepo {
    override suspend fun getMedia(activityId: Long): List<BeaconMediaItem> {
        val beacon = beaconDao.getByActivityId(activityId) ?: return emptyList()
        return remoteApi.getMedia(beacon.slug)
    }

    override suspend fun upload(activityId: Long, photo: BeaconPhotoUpload): BeaconMediaItem {
        val beacon = requireBeacon(activityId)
        val position = trackPointRepo.getLatestUploadedPoint(activityId)
        return remoteApi.upload(beacon.remoteId, photo, position?.latitude, position?.longitude)
    }

    override suspend fun delete(activityId: Long, mediaId: String) {
        remoteApi.delete(requireBeacon(activityId).remoteId, mediaId)
    }

    private suspend fun requireBeacon(activityId: Long) =
        requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
}
