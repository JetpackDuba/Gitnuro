package com.jetpackduba.gitnuro.data.migrations

import com.jetpackduba.gitnuro.common.AppConstants
import com.jetpackduba.gitnuro.common.AppConstants.APP_VERSION_CODE
import com.jetpackduba.gitnuro.common.OS
import com.jetpackduba.gitnuro.common.currentOs
import com.jetpackduba.gitnuro.data.extensions.get
import com.jetpackduba.gitnuro.data.extensions.setValue
import com.jetpackduba.gitnuro.data.migrations.tasks.MigrateTo29Task
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

private const val MIGRATIONS_STARTING_VERSION_CODE = 28

class MigrationsManager @Inject constructor(
    private val migrationsDataStore: MigrationsDataStore,
    private val migrateTo29Task: MigrateTo29Task,
) {
    val migrationsVersionCodes = migrationsDataStore[migrationsVersionCodesPreference]

    suspend fun applyMigrations() {
        val latestMigrationApplied = migrationsVersionCodes.firstOrNull() ?: MIGRATIONS_STARTING_VERSION_CODE

        if (latestMigrationApplied == AppConstants.APP_VERSION_CODE) return

        for (versionCode in latestMigrationApplied..APP_VERSION_CODE) {
            if (versionCode == 29) {
                migrateTo29Task()
            }

            updateMigrationVersionCode(versionCode)
        }
    }

    private suspend fun updateMigrationVersionCode(versionCode: Int) {
        migrationsDataStore.setValue(migrationsVersionCodesPreference, versionCode)
    }
}