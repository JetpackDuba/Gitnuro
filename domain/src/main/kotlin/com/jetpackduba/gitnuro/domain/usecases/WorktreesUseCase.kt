package com.jetpackduba.gitnuro.domain.usecases

import com.jetpackduba.gitnuro.domain.UseCaseExecutor
import com.jetpackduba.gitnuro.domain.interfaces.IWorktreesGitAction
import javax.inject.Inject

class WorktreesUseCase @Inject constructor(
    private val executor: UseCaseExecutor,
    private val action: IWorktreesGitAction,
) {
    suspend fun list() = executor.execute { action.list(it) }
    suspend fun create(path: String, branch: String, newBranch: Boolean) =
        executor.execute(dataToRefresh = arrayOf(DataToRefresh.ALL)) { action.create(it, path, branch, newBranch) }
    suspend fun remove(path: String) =
        executor.execute(dataToRefresh = arrayOf(DataToRefresh.ALL)) { action.remove(it, path) }
}
