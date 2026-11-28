package com.you.plot.core.data.di

import com.you.plot.core.data.impls.LocationRepoImpl
import com.you.plot.core.data.impls.AccountRepoImpl
import com.you.plot.core.data.impls.PlanRepoImpl
import com.you.plot.core.data.impls.RouteRepoImpl
import com.you.plot.core.data.impls.ActivityRepoImpl
import com.you.plot.core.data.impls.StartPointRepoImpl
import com.you.plot.core.data.impls.TrackPointRepoImpl
import com.you.plot.core.data.impls.BeaconLifecycleRepoImpl
import com.you.plot.core.data.impls.BeaconChatRepoImpl
import com.you.plot.core.data.impls.BeaconMediaRepoImpl
import com.you.plot.core.data.impls.BeaconUploadRepoImpl
import com.you.plot.core.data.network.BeaconApiImpl
import com.you.plot.core.data.network.SupabaseAccountApi
import com.you.plot.core.data.network.BeaconChatApiImpl
import com.you.plot.core.data.network.BeaconMediaApiImpl
import com.you.plot.core.data.security.AndroidAccountSessionStore
import com.you.plot.core.data.work.WorkManagerBeaconFlushScheduler
import com.you.plot.core.domain.repos.LocationRepo
import com.you.plot.core.domain.repos.AccountRepo
import com.you.plot.core.domain.repos.AccountSessionStore
import com.you.plot.core.domain.repos.AccountSessionProvider
import com.you.plot.core.domain.repos.AccountRemoteApi
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.repos.StartPointRepo
import com.you.plot.core.domain.repos.TrackPointRepo
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.core.domain.repos.BeaconChatRepo
import com.you.plot.core.domain.repos.BeaconMediaRepo
import com.you.plot.core.domain.repos.BeaconUploadRepo
import com.you.plot.core.domain.repos.BeaconFlushScheduler
import com.you.plot.core.domain.repos.BeaconRemoteApi
import com.you.plot.core.domain.repos.BeaconChatRemoteApi
import com.you.plot.core.domain.repos.BeaconMediaRemoteApi
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds @Singleton
    abstract fun bindAccountRepo(impl: AccountRepoImpl): AccountRepo

    @Binds @Singleton
    abstract fun bindAccountSessionProvider(impl: AccountRepoImpl): AccountSessionProvider

    @Binds @Singleton
    abstract fun bindAccountSessionStore(impl: AndroidAccountSessionStore): AccountSessionStore

    @Binds @Singleton
    abstract fun bindAccountRemoteApi(impl: SupabaseAccountApi): AccountRemoteApi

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

    // Binds owner chat, sending, and moderation operations.
    @Binds @Singleton
    abstract fun bindBeaconChatRepo(impl: BeaconChatRepoImpl): BeaconChatRepo

    // Binds owner photo uploads and gallery visibility.
    @Binds @Singleton
    abstract fun bindBeaconMediaRepo(impl: BeaconMediaRepoImpl): BeaconMediaRepo

    // Binds durable beacon point uploads to their Room-backed queue.
    @Binds @Singleton
    abstract fun bindBeaconUploadRepo(impl: BeaconUploadRepoImpl): BeaconUploadRepo

    // Binds beacon upload scheduling to connected WorkManager jobs.
    @Binds @Singleton
    abstract fun bindBeaconFlushScheduler(impl: WorkManagerBeaconFlushScheduler): BeaconFlushScheduler

    // Binds beacon Edge Function requests to Ktor.
    @Binds @Singleton
    abstract fun bindBeaconRemoteApi(impl: BeaconApiImpl): BeaconRemoteApi

    // Binds owner chat Edge Function and history calls.
    @Binds @Singleton
    abstract fun bindBeaconChatRemoteApi(impl: BeaconChatApiImpl): BeaconChatRemoteApi

    // Binds private Storage uploads to the shared Ktor client.
    @Binds @Singleton
    abstract fun bindBeaconMediaRemoteApi(impl: BeaconMediaApiImpl): BeaconMediaRemoteApi

}
