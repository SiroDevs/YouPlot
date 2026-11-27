package com.you.plot.core.data.di

import com.you.plot.core.data.impls.LocationRepoImpl
import com.you.plot.core.data.impls.PlanRepoImpl
import com.you.plot.core.data.impls.RouteRepoImpl
import com.you.plot.core.data.impls.ActivityRepoImpl
import com.you.plot.core.data.impls.StartPointRepoImpl
import com.you.plot.core.data.impls.TrackPointRepoImpl
import com.you.plot.core.domain.repos.LocationRepo
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.repos.ActivityRepo
import com.you.plot.core.domain.repos.StartPointRepo
import com.you.plot.core.domain.repos.TrackPointRepo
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
}
