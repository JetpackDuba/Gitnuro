package com.jetpackduba.gitnuro

import com.jetpackduba.gitnuro.common.OS
import com.jetpackduba.gitnuro.common.currentOs
import com.jetpackduba.gitnuro.domain.AppFilesManager
import com.jetpackduba.gitnuro.domain.extensions.openDirectory
import org.apache.log4j.*
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LogsRepository @Inject constructor(
    private val appFilesManager: AppFilesManager,
) {
    val logsDirectory by lazy {
        val temporaryFilesDir = appFilesManager.getTemporaryDataAppFolder()

        val directory = File(temporaryFilesDir, "logs")

        if (!directory.exists()) {
            if (directory.isFile) {
                directory.delete()
            }

            directory.mkdirs()
        }

        directory
    }

    fun initLogging() {
        val layout = PatternLayout("%d{yyyy-MM-dd HH:mm:ss} %-5p %c{1}:%L - %m%n")

        val filePath = logsFile()

        val fileAppender = RollingFileAppender(layout, filePath, true)
        fileAppender.maximumFileSize = 10 * 1024 * 1024 // 10MB
        fileAppender.maxBackupIndex = 5

        val consoleAppender = ConsoleAppender(layout)

        LogManager.getRootLogger().apply {
            addAppender(fileAppender)
            addAppender(consoleAppender)
            level = Level.INFO
        }
    }

    private fun logsFile(): String {
        val file = File(logsDirectory, "gitnuro.log")

        return file.absolutePath
    }
}
