package ca.joelathiessen.kaly2.android.ui.main

import ca.joelathiessen.kaly2.android.AppConfig
import ca.joelathiessen.kaly2.android.repository.RobotSessionRepository
import dagger.Module
import dagger.Provides
import javax.inject.Singleton

@Module
class MainActivityModule {

    @Provides
    @Singleton
    fun providePresenter(repository: RobotSessionRepository, config: AppConfig) = MainActivityPresenter(repository, config)
}