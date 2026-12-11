package com.jetpackduba.gitnuro.data.git.branches

import com.jetpackduba.gitnuro.data.git.JGit
import com.jetpackduba.gitnuro.domain.interfaces.IDeleteBranchGitAction
import com.jetpackduba.gitnuro.domain.models.Branch
import javax.inject.Inject

class DeleteBranchGitAction @Inject constructor(private val jgit: JGit) : IDeleteBranchGitAction {
    override suspend operator fun invoke(repositoryPath: String, branches: List<Branch>) = jgit.provide(repositoryPath) { git ->
        git
            .branchDelete()
            .setBranchNames(branches.map { it.name })
            .setForce(true) // TODO Should it be forced?
            .call()

        Unit
    }
}