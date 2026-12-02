package com.you.plot.core.data.impls

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconChatRealtimeEvent
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import com.you.plot.core.domain.repos.BeaconChatRepo
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

// Resolves plan-scoped beacon details for authenticated owner chat actions.
@Singleton
class BeaconChatRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val remoteApi: BeaconChatRemoteApi,
) : BeaconChatRepo {
    // Maps an activity to its owner beacon before observing its chat channel.
    override fun observeMessages(activityId: Long): Flow<BeaconChatRealtimeEvent> = flow {
        val beacon = beaconDao.getByActivityId(activityId)
        if (beacon == null) {
            emit(BeaconChatRealtimeEvent.Disconnected)
            return@flow
        }
        emitAll(remoteApi.observeMessages(beacon.slug))
    }

    override suspend fun getMessages(activityId: Long): List<BeaconChatMessage> {
        val beacon = beaconDao.getByActivityId(activityId) ?: return emptyList()
        return remoteApi.getMessages(beacon.slug)
    }

    override suspend fun sendMessage(activityId: Long, body: String): BeaconChatMessage {
        val beacon = requireBeacon(activityId)
        return remoteApi.sendMessage(beacon.slug, body)
    }

    override suspend fun moderate(activityId: Long, messageId: String, action: String) {
        requireBeacon(activityId)
        remoteApi.moderate(messageId, action)
    }

    override suspend fun setMode(activityId: Long, mode: BeaconChatMode) {
        val beacon = requireBeacon(activityId)
        remoteApi.setMode(beacon.remoteId, mode)
        beaconDao.upsert(beacon.copy(chatMode = mode.value, updatedAtMillis = System.currentTimeMillis()))
    }

    private suspend fun requireBeacon(activityId: Long) =
        requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
}
