package com.you.plot.core.data.impls

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import com.you.plot.core.domain.repos.BeaconChatRepo
import javax.inject.Inject
import javax.inject.Singleton

// Resolves plan-scoped beacon details for authenticated owner chat actions.
@Singleton
class BeaconChatRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val remoteApi: BeaconChatRemoteApi,
) : BeaconChatRepo {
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
