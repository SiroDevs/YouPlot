package com.you.plot.core.data.impls

import com.you.plot.core.database.daos.BeaconDao
import com.you.plot.core.domain.entity.BeaconChatMessage
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import com.you.plot.core.domain.repos.BeaconChatRepo
import com.you.plot.core.domain.repos.BeaconTokenStore
import javax.inject.Inject
import javax.inject.Singleton

// Resolves owner credentials privately and keeps chat mode in Room.
@Singleton
class BeaconChatRepoImpl @Inject constructor(
    private val beaconDao: BeaconDao,
    private val tokenStore: BeaconTokenStore,
    private val remoteApi: BeaconChatRemoteApi,
) : BeaconChatRepo {
    override suspend fun getMessages(activityId: Long): List<BeaconChatMessage> {
        val credentials = tokenStore.get(activityId) ?: return emptyList()
        return remoteApi.getMessages(credentials.slug)
    }

    override suspend fun sendMessage(activityId: Long, body: String): BeaconChatMessage {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        return remoteApi.sendMessage(credentials.publishToken, credentials.slug, body)
    }

    override suspend fun moderate(activityId: Long, messageId: String, action: String) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        remoteApi.moderate(credentials.publishToken, credentials.slug, messageId, action)
    }

    override suspend fun setMode(activityId: Long, mode: BeaconChatMode) {
        val credentials = requireNotNull(tokenStore.get(activityId)) { "Beacon credentials are unavailable." }
        remoteApi.setMode(credentials.publishToken, credentials.slug, mode)
        val beacon = requireNotNull(beaconDao.getByActivityId(activityId)) { "Beacon state is unavailable." }
        beaconDao.upsert(beacon.copy(chatMode = mode.value, updatedAtMillis = System.currentTimeMillis()))
    }
}
