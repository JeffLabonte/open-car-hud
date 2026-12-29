package com.jefflabonte.versa_hud.di

import com.jefflabonte.versa_hud.data.fleet.FleetApi
import com.jefflabonte.versa_hud.data.fleet.FleetTripRecorder
import com.jefflabonte.versa_hud.data.fleet.HttpFleetApi
import com.jefflabonte.versa_hud.data.fleet.UploadScheduler
import com.jefflabonte.versa_hud.data.fleet.WorkManagerUploadScheduler
import com.jefflabonte.versa_hud.data.repository.DataStoreFleetSettingsRepository
import com.jefflabonte.versa_hud.data.system.AndroidLocationSource
import com.jefflabonte.versa_hud.domain.repository.FleetSettingsRepository
import com.jefflabonte.versa_hud.domain.system.LocationSource
import com.jefflabonte.versa_hud.domain.system.TripRecorder
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class FleetModule {

    @Binds
    abstract fun bindFleetSettingsRepository(
        repository: DataStoreFleetSettingsRepository
    ): FleetSettingsRepository

    @Binds
    abstract fun bindLocationSource(source: AndroidLocationSource): LocationSource

    @Binds
    abstract fun bindTripRecorder(recorder: FleetTripRecorder): TripRecorder

    @Binds
    abstract fun bindFleetApi(api: HttpFleetApi): FleetApi

    @Binds
    abstract fun bindUploadScheduler(scheduler: WorkManagerUploadScheduler): UploadScheduler
}
