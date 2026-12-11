package com.jetpackduba.gitnuro.ui.dialogs

import com.jetpackduba.gitnuro.TabViewModel
import com.jetpackduba.gitnuro.domain.models.Branch
import com.jetpackduba.gitnuro.domain.usecases.DeleteBranchesUseCase
import com.jetpackduba.gitnuro.domain.usecases.DeleteRemoteBranchesUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

class DeleteBranchConfirmationViewModel @AssistedInject constructor(
    private val deleteBranchesUseCase: DeleteBranchesUseCase,
    private val deleteRemoteBranchesUseCase: DeleteRemoteBranchesUseCase,
    @Assisted val targetBranches: List<Branch>,
) : TabViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(branches: List<Branch>): DeleteBranchConfirmationViewModel
    }

    fun deleteBranches() {
        if (targetBranches.isEmpty()) return

        if (targetBranches.first().isLocal) {
            deleteBranchesUseCase(targetBranches)
        } else {
            deleteRemoteBranchesUseCase(targetBranches)
        }
    }
}