package com.you.plot.core.domain.entity

data class AccountProfile(
    val userId: String,
    val email: String,
    val displayName: String,
)

data class AccountSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val profile: AccountProfile,
)

data class AccountSignUpResult(
    val requiresEmailConfirmation: Boolean,
    val profile: AccountProfile?,
)
