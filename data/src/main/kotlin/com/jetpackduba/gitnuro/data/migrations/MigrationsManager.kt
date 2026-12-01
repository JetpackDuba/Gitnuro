package com.jetpackduba.gitnuro.data.migrations

import com.jetpackduba.gitnuro.common.AppConstants
import com.jetpackduba.gitnuro.common.AppConstants.APP_VERSION_CODE
import com.jetpackduba.gitnuro.common.OS
import com.jetpackduba.gitnuro.common.currentOs
import com.jetpackduba.gitnuro.data.extensions.get
import com.jetpackduba.gitnuro.data.extensions.setValue
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import javax.inject.Inject

private const val MIGRATIONS_STARTING_VERSION_CODE = 28

class MigrationsManager @Inject constructor(
    private val migrationsDataStore: MigrationsDataStore,
) {
    val migrationsVersionCodes = migrationsDataStore[migrationsVersionCodesPreference]
        .map { set ->
            set?.map {
                it.toIntOrNull()
            }
                .orEmpty()
                .filterNotNull()
                .sorted()
        }


    suspend fun applyMigrations() {
        val latestMigrationApplied = migrationsVersionCodes.firstOrNull()?.firstOrNull() ?: MIGRATIONS_STARTING_VERSION_CODE

        if (latestMigrationApplied == AppConstants.APP_VERSION_CODE) return

        for (versionCode in latestMigrationApplied..APP_VERSION_CODE) {
            if (versionCode == 29) {
                migrate28to29()
            }

            updateMigrationVersionCode(versionCode)
        }
    }

    private suspend fun updateMigrationVersionCode(versionCode: Int) {
        val versions = migrationsVersionCodes.firstOrNull().orEmpty().toMutableList().apply {
            add(versionCode)
        }.map { it.toString() }

        migrationsDataStore.setValue(migrationsVersionCodesPreference, versions.toSet())
    }

    private fun migrate28to29() {
        if (currentOs == OS.WINDOWS) {

        }
    }

}