package com.you.plot.core.domain.entity

// Defines the updateable states for a published beacon.
enum class BeaconPublishStatus(val value: String) {
    LIVE("live"),
    PAUSED("paused"),
}

// Carries the viewer and owner options sent when a beacon is created.
data class BeaconCreateRequest(
    val alias: String,
    val title: String? = null,
    val sport: String? = null,
    val chatMode: String = BeaconChatMode.MEMBERS.value,
    val showSpeed: Boolean = true,
    val delaySeconds: Int = 0,
    val expiresInHours: Int = 24,
    val route: Route? = null,
    val waypointEtas: Map<Long, Long> = emptyMap(),
)

// Holds non-secret share details returned by beacon creation.
data class BeaconCredentials(
    val remoteId: String,
    val slug: String,
    val shareUrl: String,
    val expiresAtMillis: Long,
    val existing: Boolean = false,
    val status: String = BeaconPublishStatus.LIVE.value,
)

// Carries the replacement capability link returned by the reset endpoint.
data class BeaconShareLink(
    val slug: String,
    val shareUrl: String,
)

// Describes local beacon options that are safe to show in the tracking UI.
data class BeaconLocalState(
    val status: String,
    val showSpeed: Boolean,
    val delaySeconds: Int,
    val chatMode: String,
    val galleryEnabled: Boolean,
)

// Holds safe metadata for one broadcaster photo.
data class BeaconMediaItem(
    val id: String,
    val mime: String,
    val bytes: Int,
    val width: Int,
    val height: Int,
    val latitude: Double?,
    val longitude: Double?,
    val caption: String?,
    val takenAt: String?,
    val createdAt: String,
)

// Carries an EXIF-free JPEG ready for the private Storage bucket.
data class BeaconPhotoUpload(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val takenAt: String?,
)

// Carries safe activity statistics exposed to beacon viewers.
data class BeaconStats(
    val distanceKm: Double,
    val elapsedSeconds: Long,
    val etaMillis: Long? = null,
    val nextWaypoint: String? = null,
    val planDay: Int? = null,
    val planDays: Int? = null,
)

// Carries one buffered breadcrumb to the beacon ingest endpoint.
data class BeaconUploadPoint(
    val sequence: Long,
    val recordedAtMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val speedMetersPerSecond: Float?,
    val bearingDegrees: Float?,
    val altitudeMeters: Double?,
    val batteryPercent: Int?,
)
