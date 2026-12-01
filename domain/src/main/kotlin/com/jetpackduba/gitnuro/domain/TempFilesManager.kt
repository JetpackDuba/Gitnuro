package com.jetpackduba.gitnuro.domain

import com.jetpackduba.gitnuro.domain.extensions.openDirectory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TempFilesManager @Inject constructor(
    private val appFilesManager: AppFilesManager,
) {
    fun libsDir(): File {
        val appDataDir = appFilesManager.getTemporaryDataAppFolder()
        return appDataDir.openDirectory("libs")
    }

    fun clearAll() {
        val dir = libsDir()
        dir.deleteRecursively()
    }
}
