package com.you.plot.core.data.network

// Resolves safe Edge Function and PostgREST chat error codes.
fun resolveChatApiErrorCode(error: String?, message: String?): String =
    error?.takeIf(String::isNotBlank)
        ?: message?.takeIf { it in POSTGREST_CHAT_ERROR_CODES }
        ?: CHAT_UNAVAILABLE

private const val CHAT_UNAVAILABLE = "chat_unavailable"
private val POSTGREST_CHAT_ERROR_CODES = setOf(
    "unauthorized",
    "account_required",
    "not_found",
    "chat_closed",
    "muted",
    "name_required",
    "invalid_body",
    "rate_limited",
    "idempotency_conflict",
    "forbidden",
    "invalid_target",
)
