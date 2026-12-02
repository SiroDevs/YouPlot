package com.you.plot.core.domain.repos

import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.common.entity.GeoFix
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.entity.ActivityPlan
import com.you.plot.core.domain.entity.AccountProfile
import com.you.plot.core.domain.entity.AccountSession
import com.you.plot.core.domain.entity.AccountSignUpResult
import com.you.plot.core.domain.entity.BeaconCreateRequest
import com.you.plot.core.domain.entity.BeaconDashboardItem
import com.you.plot.core.domain.entity.BeaconCredentials
import com.you.plot.core.domain.entity.BeaconShareLink
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import com.you.plot.core.domain.entity.BeaconLocalState
import com.you.plot.core.domain.entity.BeaconPublishStatus
import com.you.plot.core.domain.entity.BeaconStats
import com.you.plot.core.domain.entity.BeaconUploadPoint
import com.you.plot.core.domain.entity.Route
import com.you.plot.core.domain.entity.StartPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface RouteRepo {
    fun getAllRoutes(): Flow<List<Route>>
    fun getFavoriteRoutes(): Flow<List<Route>>
    fun getTrashedRoutes(): Flow<List<Route>>
    suspend fun getRouteById(id: Long): Route?
    suspend fun saveRoute(route: Route): Long
    suspend fun deleteRoute(id: Long)
    suspend fun updateRoute(route: Route)
    suspend fun softDeleteRoute(id: Long)
    suspend fun restoreRoute(id: Long)
    suspend fun setRouteFavorite(id: Long, favorite: Boolean)
    suspend fun countActivePlansForRoute(routeId: Long): Int
    suspend fun purgeExpiredRoutes(cutoff: Long)
}

interface PlanRepo {
    fun getAllPlans(): Flow<List<ActivityPlan>>
    fun getFavoritePlans(): Flow<List<ActivityPlan>>
    fun getTrashedPlans(): Flow<List<ActivityPlan>>
    fun getPlansByRouteId(routeId: Long): Flow<List<ActivityPlan>>
    suspend fun getPlanById(id: Long): ActivityPlan?
    suspend fun savePlan(plan: ActivityPlan): Long
    suspend fun deletePlan(id: Long)
    suspend fun updatePlan(plan: ActivityPlan)
    suspend fun softDeletePlan(id: Long)
    suspend fun restorePlan(id: Long)
    suspend fun setPlanFavorite(id: Long, favorite: Boolean)
    suspend fun purgeExpiredPlans(cutoff: Long)
}

interface ActivityRepo {
    fun getActivitysByPlanId(planId: Long): Flow<List<ActivityActivity>>
    fun observeActivityById(id: Long): Flow<ActivityActivity?>
    suspend fun getActivityById(id: Long): ActivityActivity?
    suspend fun getActiveActivity(): ActivityActivity?
    suspend fun saveActivity(activity: ActivityActivity): Long
    suspend fun updateActivity(activity: ActivityActivity)
    suspend fun deleteActivity(id: Long)
}

interface LocationRepo {
    fun getGeoFixUpdates(intervalMs: Long): Flow<GeoFix>
    fun getLocationUpdates(intervalMs: Long): Flow<LatLng> =
        getGeoFixUpdates(intervalMs).map { LatLng(it.latitude, it.longitude) }
    suspend fun getLastKnownLocation(): LatLng?
}

interface AccountRepo {
    fun observeAccount(): Flow<AccountProfile?>
    suspend fun loadAccount()
    suspend fun signUp(email: String, password: String, displayName: String): AccountSignUpResult
    suspend fun signIn(email: String, password: String): AccountProfile
    suspend fun signInWithGoogle(idToken: String, nonce: String?): AccountProfile
    suspend fun setDisplayName(displayName: String)
    suspend fun completeAuthCallback(uri: String)
    suspend fun signOut()
    suspend fun deleteAccount()
}

interface AccountSessionStore {
    suspend fun get(): AccountSession?
    suspend fun save(session: AccountSession)
    suspend fun clear()
}

interface AccountSessionProvider {
    suspend fun requireAccessToken(forceRefresh: Boolean = false): String
}

interface AccountRemoteApi {
    suspend fun signUp(email: String, password: String, displayName: String): AccountSession?
    suspend fun signIn(email: String, password: String): AccountSession
    suspend fun signInWithGoogle(idToken: String, nonce: String?): AccountSession
    suspend fun refresh(session: AccountSession): AccountSession
    suspend fun getProfile(accessToken: String): AccountProfile
    suspend fun setDisplayName(accessToken: String, displayName: String)
    suspend fun deleteAccount(accessToken: String)
}

// Persists a full-fidelity breadcrumb for an activity.
interface TrackPointRepo {
    // Records a fix and returns its activity-local sequence.
    suspend fun record(activityId: Long, fix: GeoFix): Long
    suspend fun getLatestUploadedPoint(activityId: Long): LatLng?
}

// Creates and updates the remote beacon while keeping its local state in sync.
interface BeaconLifecycleRepo {
    suspend fun create(activityId: Long, request: BeaconCreateRequest): BeaconCredentials
    suspend fun getCredentials(activityId: Long): BeaconCredentials?
    suspend fun resetLink(activityId: Long): BeaconCredentials
    fun observeState(activityId: Long): Flow<BeaconLocalState?>
    fun observeDashboard(): Flow<List<BeaconDashboardItem>>
    suspend fun setState(activityId: Long, status: BeaconPublishStatus, stats: BeaconStats?)
    // Updates public gallery access and the plan-scoped local state.
    suspend fun setGalleryVisibility(activityId: Long, enabled: Boolean)
    suspend fun updateStats(activityId: Long, stats: BeaconStats)
    suspend fun end(activityId: Long, retentionHours: Int)
    suspend fun delete(activityId: Long)
}

// Calls the authenticated beacon Edge Functions.
interface BeaconRemoteApi {
    suspend fun create(clientRef: String, request: BeaconCreateRequest): BeaconCredentials
    suspend fun getLastSequence(beaconId: String): Long
    suspend fun resetLink(beaconId: String): BeaconShareLink
    suspend fun setState(beaconId: String, status: BeaconPublishStatus, stats: BeaconStats?)
    // Updates viewer access through the authenticated state function.
    suspend fun setGalleryVisibility(beaconId: String, enabled: Boolean)
    suspend fun updateStats(beaconId: String, stats: BeaconStats)
    suspend fun end(beaconId: String, retentionHours: Int): Long?
    suspend fun uploadPoints(beaconId: String, points: List<BeaconUploadPoint>): Int
}

// Reads chat and sends owner moderation actions through the account session.
interface BeaconChatRemoteApi {
    // Observes server-produced chat updates for one beacon slug.
    fun observeMessages(slug: String): Flow<BeaconChatRealtimeEvent>
    suspend fun getMessages(slug: String): List<BeaconChatMessage>
    suspend fun sendMessage(slug: String, body: String): BeaconChatMessage
    suspend fun moderate(messageId: String, action: String)
    suspend fun setMode(beaconId: String, mode: BeaconChatMode)
}

// Provides owner chat operations without exposing session tokens to UI code.
interface BeaconChatRepo {
    // Observes server-produced chat updates for one tracked activity.
    fun observeMessages(activityId: Long): Flow<BeaconChatRealtimeEvent>
    suspend fun getMessages(activityId: Long): List<BeaconChatMessage>
    suspend fun sendMessage(activityId: Long, body: String): BeaconChatMessage
    suspend fun moderate(activityId: Long, messageId: String, action: String)
    suspend fun setMode(activityId: Long, mode: BeaconChatMode)
}

// Keeps owner photo uploads and gallery moderation behind the repository boundary.
interface BeaconMediaRepo {
    suspend fun getMedia(activityId: Long): List<BeaconMediaItem>
    suspend fun upload(activityId: Long, photo: BeaconPhotoUpload): BeaconMediaItem
    suspend fun delete(activityId: Long, mediaId: String)
}

// Calls signed media upload and owner moderation endpoints.
interface BeaconMediaRemoteApi {
    suspend fun getMedia(slug: String): List<BeaconMediaItem>
    suspend fun upload(
        beaconId: String,
        photo: BeaconPhotoUpload,
        latitude: Double?,
        longitude: Double?,
    ): BeaconMediaItem
    suspend fun delete(beaconId: String, mediaId: String)
}

// Drains one activity's eligible local beacon point queue.
interface BeaconUploadRepo {
    suspend fun flush(activityId: Long): BeaconFlushResult
}

// Reports why a beacon queue flush stopped.
sealed interface BeaconFlushResult {
    data object Drained : BeaconFlushResult
    data class WaitingForDelay(val delayMillis: Long) : BeaconFlushResult
    data object Paused : BeaconFlushResult
    data object Ended : BeaconFlushResult
}

// Schedules a durable drain when a live activity receives a point.
interface BeaconFlushScheduler {
    fun enqueue(activityId: Long, initialDelayMs: Long = 0L)
    // Replaces delayed recovery after a beacon resumes.
    fun enqueueNow(activityId: Long) = enqueue(activityId)
    // Appends one pass after the current durable drain.
    fun enqueueContinuation(activityId: Long, initialDelayMs: Long) = enqueue(activityId, initialDelayMs)
}


interface StartPointRepo {
    fun getAll(): Flow<List<StartPoint>>
    fun getFavorites(): Flow<List<StartPoint>>
    fun getTrashed(): Flow<List<StartPoint>>
    suspend fun getById(id: Long): StartPoint?
    suspend fun recordUsage(name: String, position: LatLng, countryCode: String): Long
    suspend fun save(startPoint: StartPoint): Long
    suspend fun update(startPoint: StartPoint)
    suspend fun incrementUsage(id: Long)
    suspend fun softDelete(id: Long)
    suspend fun restore(id: Long)
    suspend fun setFavorite(id: Long, favorite: Boolean)
    suspend fun deletePermanently(id: Long)
    suspend fun purgeExpired(cutoff: Long)
}
