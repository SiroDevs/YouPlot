package com.you.plot.core.data.di

import com.you.plot.core.data.impls.LocationRepoImpl
import com.you.plot.core.data.impls.PlanRepoImpl
import com.you.plot.core.data.impls.RouteRepoImpl
import com.you.plot.core.data.impls.ActivityRepoImpl
import com.you.plot.core.data.impls.StartPointRepoImpl
import com.you.plot.core.data.impls.TrackPointRepoImpl
import com.you.plot.core.data.impls.BeaconLifecycleRepoImpl
import com.you.plot.core.data.impls.BeaconUploadRepoImpl
import com.you.plot.core.data.network.BeaconApiImpl
import com.you.plot.core.data.security.AndroidBeaconTokenStore
import com.you.plot.core.data.work.WorkManagerBeaconFlushScheduler
import com.you.plot.core.domain.repos.LocationRepo
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.repos.StartPointRepo
import com.you.plot.core.domain.repos.TrackPointRepo
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.core.domain.repos.BeaconUploadRepo
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconTokenStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds @Singleton
    abstract fun bindRouteRepo(impl: RouteRepoImpl): RouteRepo

    @Binds @Singleton
    abstract fun bindPlanRepo(impl: PlanRepoImpl): PlanRepo

    @Binds @Singleton
    abstract fun bindActivityRepo(impl: ActivityRepoImpl): ActivityRepo

    @Binds @Singleton
    abstract fun bindLocationRepo(impl: LocationRepoImpl): LocationRepo

    @Binds @Singleton
    abstract fun bindStartPointRepo(impl: StartPointRepoImpl): StartPointRepo

    // Binds local activity breadcrumbs to their database repository.
    @Binds @Singleton
    abstract fun bindTrackPointRepo(impl: TrackPointRepoImpl): TrackPointRepo

    // Binds beacon lifecycle operations to the network and encrypted storage.
    @Binds @Singleton
    abstract fun bindBeaconLifecycleRepo(impl: BeaconLifecycleRepoImpl): BeaconLifecycleRepo

    // Binds durable beacon point uploads to their Room-backed queue.
    @Binds @Singleton
    abstract fun bindBeaconUploadRepo(impl: BeaconUploadRepoImpl): BeaconUploadRepo

    // Binds beacon upload scheduling to connected WorkManager jobs.
    @Binds @Singleton
    abstract fun bindBeaconFlushScheduler(impl: WorkManagerBeaconFlushScheduler): BeaconFlushScheduler

    // Binds beacon Edge Function requests to Ktor.
    @Binds @Singleton
    abstract fun bindBeaconRemoteApi(impl: BeaconApiImpl): BeaconRemoteApi

    // Binds capability credential storage to Android Keystore encryption.
    @Binds @Singleton
    abstract fun bindBeaconTokenStore(impl: AndroidBeaconTokenStore): BeaconTokenStore
}
