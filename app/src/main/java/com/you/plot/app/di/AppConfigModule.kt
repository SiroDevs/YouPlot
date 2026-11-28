package com.you.plot.app.di

import com.you.plot.BuildConfig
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
    @Named("supabase_anon_key")
    fun provideSupabaseAnonKey(): String = BuildConfig.SupabaseAnonKey

    @Provides
    @Named("youplot_web_url")
    fun provideYouPlotWebUrl(): String = BuildConfig.YouPlotWebUrl
}
