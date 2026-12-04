package com.jetpackduba.gitnuro.data.git

import com.jetpackduba.gitnuro.domain.interfaces.IGetCommonDirectoryGitAction
import javax.inject.Inject

class GetCommonDirectoryGitAction @Inject constructor(private val jgit: JGit) : IGetCommonDirectoryGitAction {
    override suspend fun invoke(repositoryPath: String) = jgit.provide(repositoryPath) {
        it.repository.commonDirectory.canonicalPath
    }
}
