package com.you.plot.app

import com.you.plot.core.data.network.resolveChatApiErrorCode
import org.junit.Assert.assertEquals
import org.junit.Test

class BeaconChatApiErrorCodeTest {
    @Test
    fun resolvesPostgrestChatErrors() {
        assertEquals("chat_closed", resolveChatApiErrorCode(null, "chat_closed"))
        assertEquals("idempotency_conflict", resolveChatApiErrorCode(null, "idempotency_conflict"))
    }

    @Test
    fun prefersEdgeErrorAndRejectsUnknownPostgrestMessages() {
        assertEquals("rate_limited", resolveChatApiErrorCode("rate_limited", "chat_closed"))
        assertEquals("chat_unavailable", resolveChatApiErrorCode(null, "database details"))
        assertEquals("chat_unavailable", resolveChatApiErrorCode(null, null))
    }
}
