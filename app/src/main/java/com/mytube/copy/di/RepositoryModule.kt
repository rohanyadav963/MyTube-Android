package com.mytube.copy.di

import com.mytube.copy.data.repository.CachingYouTubeRepositoryImpl
import com.mytube.copy.data.repository.NewPipeYouTubeRepositoryImpl
import com.mytube.copy.domain.repository.YouTubeRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    @RemoteDataSource
    abstract fun bindRemoteYouTubeRepository(
        impl: NewPipeYouTubeRepositoryImpl
    ): YouTubeRepository

    @Binds
    @Singleton
    abstract fun bindYouTubeRepository(
        impl: CachingYouTubeRepositoryImpl
    ): YouTubeRepository
}
