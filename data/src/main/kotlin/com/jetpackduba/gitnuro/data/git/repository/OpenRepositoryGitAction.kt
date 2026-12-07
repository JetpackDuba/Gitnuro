package com.jetpackduba.gitnuro.data.git.repository

import com.jetpackduba.gitnuro.common.printError
import com.jetpackduba.gitnuro.domain.errors.AppError
import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.OpenRepoError
import com.jetpackduba.gitnuro.domain.interfaces.IOpenRepositoryGitAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import java.io.File
import javax.inject.Inject

private const val TAG = "OpenRepositoryGitAction"

class OpenRepositoryGitAction @Inject constructor() : IOpenRepositoryGitAction {
    override suspend operator fun invoke(directory: String): Either<String, AppError> {
        val directory = File(directory)

        if (!directory.exists()) {
            printError(TAG, "Can't open git repo, specified path does not exist")
            return Either.Err(OpenRepoError.DirectoryNotFoundError)
        }

        if (!directory.isDirectory) {
            printError(TAG, "Can't open git repo, specified path is not a directory")
            return Either.Err(OpenRepoError.PathIsNotDirectory)
        }

        val repository = try {
            withContext(Dispatchers.IO) {
                FileRepositoryBuilder().findGitDir(directory).setMustExist(true).build()
            }
        } catch (e: Exception) {
            return Either.Err(OpenRepoError.RepositoryLoadFailed(e.message.orEmpty()))
        }

        repository.use { repository ->
            try {
                repository.workTree // test if repository is valid
                return Either.Ok(repository.directory.absolutePath)
            } catch (e: Exception) {
                printError(TAG, "Can't open git repo", e)
                return Either.Err(OpenRepoError.RepositoryLoadFailed(e.message.orEmpty()))
            }
        }
    }

}
