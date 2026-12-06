package com.jetpackduba.gitnuro.data.git.workspace

import com.jetpackduba.gitnuro.common.extensions.lockAndUse
import com.jetpackduba.gitnuro.data.git.JGit
import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.bind
import com.jetpackduba.gitnuro.domain.errors.either
import com.jetpackduba.gitnuro.domain.extensions.flatListOf
import com.jetpackduba.gitnuro.domain.interfaces.IGetStatusGitAction
import com.jetpackduba.gitnuro.domain.models.EntryType
import com.jetpackduba.gitnuro.domain.models.Status
import com.jetpackduba.gitnuro.domain.models.StatusEntry
import com.jetpackduba.gitnuro.domain.models.StatusType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import javax.inject.Inject
import org.eclipse.jgit.api.Status as JGitStatus

class GetStatusGitAction @Inject constructor(
    private val jgit: JGit,
) : IGetStatusGitAction {
    private val mutex = Mutex()

    override suspend operator fun invoke(repository: String, paths: List<String>) = either {
        val status = mutex.lockAndUse {
            withContext(Dispatchers.IO) {
                jgit.provide(repository) { git ->
                    git
                        .status()
                        .apply {
                            for (path in paths) {
                                addPath(path)
                            }
                        }
                        .call()
                }
            }.bind()
        }

        val staged = getStaged(status)
        val unstaged = getUnstaged(status)

        Either.Ok(Status(staged, unstaged, status.ignoredNotInIndex.toList()))
    }

    private fun getUnstaged(status: JGitStatus): List<StatusEntry> {
        val untracked = status.untracked.map {
            StatusEntry(it, StatusType.ADDED, entryType = EntryType.UNSTAGED)
        }

        val missing = status.missing.map {
            StatusEntry(it, StatusType.REMOVED, entryType = EntryType.UNSTAGED)
        }
        val conflicting = status.conflicting.map {
            StatusEntry(it, StatusType.CONFLICTING, entryType = EntryType.UNSTAGED)
        }

        val modified = status.modified
            .filter { path ->
                // When rebasing, conflicting submodules also appear as modified files, resulting in a crash because of
                // 2 entries with same path, only 1 should be shown
                conflicting.none { it.filePath == path }
            }
            .map {
                StatusEntry(it, StatusType.MODIFIED, entryType = EntryType.UNSTAGED)
            }

        return flatListOf(
            untracked,
            modified,
            missing,
            conflicting,
        ).sortedBy { it.filePath }
    }

    private fun getStaged(status: JGitStatus): List<StatusEntry> {
        val added = status.added.toStatusEntries(StatusType.ADDED, EntryType.STAGED)
        val modified = status.changed.toStatusEntries(StatusType.MODIFIED, EntryType.STAGED)
        val removed = status.removed.toStatusEntries(StatusType.REMOVED, EntryType.STAGED)

        return flatListOf(
            added,
            modified,
            removed,
        ).sortedBy { it.filePath }
    }

    private fun Set<String>.toStatusEntries(statusType: StatusType, entryType: EntryType): List<StatusEntry> {
        return this
            .map {
                StatusEntry(it, statusType, entryType)
            }
    }
}