package com.destinationalert.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.destinationalert.BuildConfig
import com.destinationalert.data.local.AppDatabase
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.repository.RoomDestinationRepository
import com.destinationalert.data.repository.RoomJourneyRepository
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.domain.repository.LocationProvider
import com.destinationalert.domain.repository.RouteProvider
import com.destinationalert.location.FusedLocationProvider
import com.destinationalert.maps.AppIdentity
import com.destinationalert.maps.RoutesApiClient
import com.destinationalert.maps.UnconfiguredRouteProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Process-wide scope for work that must outlive a screen (alerts, receivers). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.dataStore

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    @Provides fun destinationDao(db: AppDatabase) = db.destinationDao()
    @Provides fun journeyDao(db: AppDatabase) = db.journeyDao()
    @Provides fun alertEventDao(db: AppDatabase) = db.alertEventDao()
    @Provides fun journeyLocationDao(db: AppDatabase) = db.journeyLocationDao()
    @Provides fun audioProfileDao(db: AppDatabase) = db.audioProfileDao()
    @Provides fun audioAssetDao(db: AppDatabase) = db.audioAssetDao()

    @Provides @Singleton
    fun provideClock(): Clock = Clock.SYSTEM

    @Provides @Singleton @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton
    fun provideRouteProvider(@ApplicationContext context: Context, http: OkHttpClient): RouteProvider =
        if (BuildConfig.MAPS_API_KEY.isBlank()) UnconfiguredRouteProvider
        else RoutesApiClient(http, BuildConfig.MAPS_API_KEY, AppIdentity.of(context))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun bindLocationProvider(impl: FusedLocationProvider): LocationProvider
    @Binds abstract fun bindDestinationRepository(impl: RoomDestinationRepository): DestinationRepository
    @Binds abstract fun bindJourneyRepository(impl: RoomJourneyRepository): JourneyRepository
    @Binds abstract fun bindPlaceSearch(impl: com.destinationalert.maps.GooglePlaceSearch): com.destinationalert.maps.PlaceSearch
}
