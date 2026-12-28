package com.mytube.app.di

import com.mytube.app.data.repository.MockYouTubeRepositoryImpl
import com.mytube.app.domain.repository.YouTubeRepository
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
