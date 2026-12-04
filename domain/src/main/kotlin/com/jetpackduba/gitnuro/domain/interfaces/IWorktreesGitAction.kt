package com.jetpackduba.gitnuro.domain.interfaces

import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.GitError
import com.jetpackduba.gitnuro.domain.models.Worktree

interface IWorktreesGitAction {
    suspend fun list(repositoryPath: String): Either<List<Worktree>, GitError>
    suspend fun create(repositoryPath: String, path: String, branch: String, newBranch: Boolean): Either<Unit, GitError>
    suspend fun remove(repositoryPath: String, path: String): Either<Unit, GitError>
}
