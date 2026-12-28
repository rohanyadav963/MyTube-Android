package com.mytube.copy.di

import com.mytube.copy.data.repository.MockYouTubeRepositoryImpl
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
    abstract fun bindYouTubeRepository(
        impl: MockYouTubeRepositoryImpl
    ): YouTubeRepository
}
