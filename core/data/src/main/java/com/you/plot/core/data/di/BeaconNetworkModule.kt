package com.you.plot.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import javax.inject.Singleton
import javax.inject.Named

// Provides a bounded Ktor client for beacon Edge Function requests.
@Module
@InstallIn(SingletonComponent::class)
object BeaconNetworkModule {
    // Configures request timeouts without a generic retry policy.
    @Provides
    @Singleton
    fun provideBeaconHttpClient(): HttpClient = HttpClient(Android) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
    }

    @Provides
    @Singleton
    @Named("realtime")
    fun provideRealtimeHttpClient(): HttpClient = HttpClient(CIO) {
        expectSuccess = false
        install(WebSockets) { pingIntervalMillis = WEBSOCKET_PING_MILLIS }
    }
}

private const val WEBSOCKET_PING_MILLIS = 20_000L
