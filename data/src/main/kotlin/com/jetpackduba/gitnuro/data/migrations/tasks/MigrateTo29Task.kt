package com.jetpackduba.gitnuro.data.migrations.tasks

import com.jetpackduba.gitnuro.common.OS
import com.jetpackduba.gitnuro.common.currentOs
import com.jetpackduba.gitnuro.domain.AppFilesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import kotlin.collections.count
import kotlin.collections.filterNotNull
import kotlin.collections.orEmpty

class MigrateTo29Task @Inject constructor(
    private val appFilesManager: AppFilesManager,
) {
    suspend operator fun invoke() {
        when (currentOs) {
            OS.WINDOWS -> migrateWindows()
            OS.MAC -> migrateMacOs()
            else -> {}
        }
    }

    private suspend fun migrateWindows() = withContext(Dispatchers.IO) {
        val home = System.getProperty("user.home").orEmpty()

        val previousGitnuroConfigDir = File(home, "gitnuro")

        migrateDataFiles(previousGitnuroConfigDir, appFilesManager.getAppFolder())
    }


    private suspend fun migrateMacOs() = withContext(Dispatchers.IO) {
        val previousGitnuroConfigDir = File("/Library/Application", "gitnuro")

        migrateDataFiles(previousGitnuroConfigDir, appFilesManager.getAppFolder())
    }

    private fun migrateDataFiles(previousConfigDir: File, currentConfigDir: File) {
        if (previousConfigDir.exists()) {
            if (!currentConfigDir.exists()) {
                currentConfigDir.mkdirs()
            }

            val files = previousConfigDir.listFiles().orEmpty().filterNotNull()

            for (file in files) {
                if (file.name.endsWith(".preferences_pb")) {
                    val destinationFile = File(currentConfigDir, file.name)
                    Files.move(file.toPath(), destinationFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }

            val remainingFilesCount = previousConfigDir.listFiles().orEmpty().count()

            if (remainingFilesCount == 0) {
                previousConfigDir.delete()
            }
        }
    }
}