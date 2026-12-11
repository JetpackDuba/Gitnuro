package com.jetpackduba.gitnuro.domain.usecases

import com.jetpackduba.gitnuro.domain.UseCaseExecutor
import com.jetpackduba.gitnuro.domain.interfaces.IDeleteRemoteBranchGitAction
import com.jetpackduba.gitnuro.domain.models.Branch
import com.jetpackduba.gitnuro.domain.models.TaskType
import javax.inject.Inject

class DeleteRemoteBranchesUseCase @Inject constructor(
    private val deleteRemoteBranchGitAction: IDeleteRemoteBranchGitAction,
    private val useCaseExecutor: UseCaseExecutor,
) {
    operator fun invoke(branches: List<Branch>) {
        useCaseExecutor.executeLaunch(
            TaskType.DeleteBranch,
            dataToRefresh = arrayOf(DataToRefresh.ALL), // TODO Refresh only log?
        ) { repositoryPath ->
            deleteRemoteBranchGitAction(repositoryPath, branches)
        }
    }
}