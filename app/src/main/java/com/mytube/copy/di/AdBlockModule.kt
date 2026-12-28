package com.mytube.copy.di

import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.BraveStyleAdBlockEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AdBlockBindingModule {

    @Binds
    @Singleton
    abstract fun bindAdBlockEngine(
        impl: BraveStyleAdBlockEngine
    ): AdBlockEngine
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
