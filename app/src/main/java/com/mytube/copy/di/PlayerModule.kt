package com.mytube.copy.di

import android.content.Context
import com.mytube.copy.ui.player.Media3PlayerEngine
import com.mytube.copy.ui.player.PlayerEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ViewModelScoped

@Module
@InstallIn(ViewModelComponent::class)
object PlayerModule {

    @Provides
    @ViewModelScoped
    fun providePlayerEngine(
        @ApplicationContext context: Context
    ): PlayerEngine = Media3PlayerEngine(context)
}
