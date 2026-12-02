package com.you.plot.app.di

import com.you.plot.BuildConfig
import com.you.plot.core.common.utils.AppConstants
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {
    @Provides
    @Named("osm_user_agent")
    fun provideOsmUserAgent(): String = BuildConfig.OsmUserAgent

    // Provides the public Supabase project URL to beacon networking.
    @Provides
    @Named("supabase_url")
    fun provideSupabaseUrl(): String = BuildConfig.SupabaseUrl

    // Provides the public Supabase key used by Edge Function requests.
    @Provides
    @Named("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY")
    fun provideSupabasePublishableKey(): String = BuildConfig.SupabasePublishableKey

    @Provides
    @Named("youplot_web_url")
    fun provideYouPlotWebUrl(): String = AppConstants.YOUPLOT_WEB_URL
}
