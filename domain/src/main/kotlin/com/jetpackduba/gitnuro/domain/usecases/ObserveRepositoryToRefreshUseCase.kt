package com.jetpackduba.gitnuro.domain.usecases

import com.jetpackduba.gitnuro.FileType
import com.jetpackduba.gitnuro.common.printDebug
import com.jetpackduba.gitnuro.common.printError
import com.jetpackduba.gitnuro.common.systemSeparator
import com.jetpackduba.gitnuro.domain.GitConstants
import com.jetpackduba.gitnuro.domain.TabCoroutineScope
import com.jetpackduba.gitnuro.domain.errors.okOrNull
import com.jetpackduba.gitnuro.domain.interfaces.IGetCommonDirectoryGitAction
import com.jetpackduba.gitnuro.domain.interfaces.IFileChangesWatcher
import com.jetpackduba.gitnuro.domain.interfaces.IGetStatusGitAction
import com.jetpackduba.gitnuro.domain.models.WatcherEvent
import com.jetpackduba.gitnuro.domain.repositories.RepositoryDataRepository
import com.jetpackduba.gitnuro.domain.repositories.RepositoryStateRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

private const val TAG = "ObserveRepositoryToRefreshUseCase"

private const val REFRESH_TIME_SINCE_LAST_OPERATION = 1_500L

class ObserveRepositoryToRefreshUseCase @Inject constructor(
    private val tabCoroutineScope: TabCoroutineScope,
    private val fileChangesWatcher: IFileChangesWatcher,
    private val repositoryDataRepository: RepositoryDataRepository,
    private val getWorktreeUseCase: GetWorktreeUseCase,
    private val getCommonDirectoryGitAction: IGetCommonDirectoryGitAction,
    private val refreshDataUseCase: RefreshDataUseCase,
    private val repositoryStateRepository: RepositoryStateRepository,
    private val getStatusGitAction: IGetStatusGitAction,
) {
    /**
     * Sometimes external apps can run filesystem multiple operations in a fraction of a second.
     * To prevent excessive updates, we add a slight delay between updates emission to prevent slowing down
     * the app by constantly running "git status" or even full refreshes.
     *
     */
    operator fun invoke() {
        // TODO add some logging?
        val repositoryPath = repositoryDataRepository.repositoryPath ?: return
        tabCoroutineScope.launch {
            val worktreeDir = getWorktreeUseCase().okOrNull() ?: return@launch
            val commonDir = getCommonDirectoryGitAction(repositoryPath).okOrNull() ?: repositoryPath
            launch {
                fileChangesWatcher
                    .observeEvents()
                    .collect { event ->
                        when (event) {
                            is WatcherEvent.ChangesDetected -> {
                                // TODO Does this filtering work properly on Windows?
                                // Remove probe files that may temporarily be created by JGit
                                val changes = event.changes
                                    .filter {
                                        !it.path.startsWith("${repositoryPath.removeSuffix("/")}/.probe-")
                                    }

                                if (changes.isEmpty()) {
                                    return@collect
                                }

                                printDebug(TAG, "Changes detected: ${changes.toList()}")

                                if (canRefreshData()) {
                                    val containsOnlyEditMessageChanges = changes.all {
                                        it.path == "$repositoryPath/${GitConstants.COMMIT_MSG}" ||
                                                it.path == "$repositoryPath/${GitConstants.MERGE_MSG}" ||
                                                it.path == "$repositoryPath/${GitConstants.SQUASH_MSG}"
                                    }

                                    if (containsOnlyEditMessageChanges) {
                                        return@collect
                                    }
                                    
                                    val hasGitDirChanged = changes.any { it.path.startsWith(repositoryPath) || it.path.startsWith(commonDir) }

                                    updateWatchedDirectories(event, repositoryPath, worktreeDir + systemSeparator)

                                    if (hasGitDirChanged) {
                                        refreshDataUseCase(DataToRefresh.ALL)
                                    } else {
                                        refreshDataUseCase(DataToRefresh.STATUS, DataToRefresh.LOG, DataToRefresh.REPO_STATE)
                                    }
                                } else {
                                    printDebug(TAG, "Ignoring detected changes because the time diff since last change is too short or currently running other tasks")
                                }
                            }

                            is WatcherEvent.WatchInitError -> {
                                printDebug(TAG, "Watch init error: ${event.code}")
                            }
                        }
                    }
            }

            fileChangesWatcher.addPathToWatch(worktreeDir, false)
            fileChangesWatcher.addPathToWatch(repositoryPath, false)
            if (commonDir != repositoryPath) fileChangesWatcher.addPathToWatch(commonDir, false)
            fileChangesWatcher.addPathToWatch("$commonDir${systemSeparator}refs", true)
            fileChangesWatcher.addPathToWatch("$commonDir${systemSeparator}modules", true)
            fileChangesWatcher.addPathToWatch("$commonDir${systemSeparator}worktrees", true)

            val status = getStatusGitAction(repositoryPath).okOrNull()

            val worktreeDirFile = File(worktreeDir)

            val dirs = getDirsToWatch(
                worktreeDir = worktreeDir + systemSeparator,
                excludedRelativePaths = HashSet(listOf(".git")),
                dirFile = worktreeDirFile,
                ignoreList = status?.ignored.orEmpty()
            )

            if (status != null) {
                for (child in dirs) {
                    if (!status.ignored.contains(child.absolutePath.removePrefix(repositoryPath))) {
                        fileChangesWatcher.addPathToWatch(child.absolutePath, false)
                    }
                }
            }
        }.invokeOnCompletion {
            fileChangesWatcher.close()
        }
    }

    private suspend fun canRefreshData(): Boolean {
        val canRefresh = if (repositoryStateRepository.currentTask.value != null) {
            false
        } else {
            val timeDiffInMs =
                System.currentTimeMillis() - repositoryStateRepository.lastOperationTimestamp.first()

            printDebug(TAG, "time diff in ms: $timeDiffInMs")

            timeDiffInMs > REFRESH_TIME_SINCE_LAST_OPERATION
        }

        printDebug(TAG, "canRefresh: $canRefresh")

        return canRefresh
    }

    private suspend fun updateWatchedDirectories(
        event: WatcherEvent.ChangesDetected,
        repositoryPath: String,
        worktreeDirPath: String,
    ) {
        val directories = event
            .changes
            .filter { it.fileType == FileType.DIRECTORY }

        if (directories.isNotEmpty()) {
            val groupedDirs = directories
                .groupBy { File(it.path).exists() }

            val newDirs = groupedDirs[true].orEmpty()
            val removedDirs = groupedDirs[false].orEmpty()

            if (newDirs.isNotEmpty()) {
                val status = getStatusGitAction(
                    repositoryPath,
                    newDirs.map { it.path.removePrefix(worktreeDirPath) },
                ).okOrNull()

                for (dir in newDirs) {
                    if (status != null && !status.ignored.contains(dir.path.removePrefix(worktreeDirPath))) {
                        fileChangesWatcher.addPathToWatch(dir.path, false)
                    }
                }

                for (dir in removedDirs) {
                    fileChangesWatcher.removePathFromWatch(dir.path)
                }
            }
        }
    }

    private fun getDirsToWatch(
        worktreeDir: String,
        excludedRelativePaths: HashSet<String>,
        dirFile: File,
        ignoreList: List<String>
    ): List<File> {
        val childrenDirs = try {
            dirFile.listFiles { file -> file.isDirectory }
        } catch (e: Exception) {
            printError(TAG, e.message.orEmpty(), e)
            emptyArray()
        }
            .filter {
                val relativePath = it.absolutePath.removePrefix(worktreeDir)
                !ignoreList.contains(relativePath) &&
                        !excludedRelativePaths.contains(relativePath)
            }

        return childrenDirs + childrenDirs.flatMap {
            getDirsToWatch(
                worktreeDir,
                excludedRelativePaths,
                it,
                ignoreList
            )
        }
    }
}
