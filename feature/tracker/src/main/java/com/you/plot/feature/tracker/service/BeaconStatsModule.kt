package com.you.plot.feature.tracker.service

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BeaconStatsModule {
    @Binds
    abstract fun bindBeaconStatsPublisher(
        publisher: DefaultBeaconStatsPublisher,
    ): BeaconStatsPublisher
}
