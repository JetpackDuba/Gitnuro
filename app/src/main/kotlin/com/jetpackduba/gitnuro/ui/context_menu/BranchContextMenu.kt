package com.jetpackduba.gitnuro.ui.context_menu

import com.jetpackduba.gitnuro.app.generated.resources.*
import com.jetpackduba.gitnuro.domain.models.Branch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

fun branchContextMenuItems(
    branch: Branch,
    selectedBranches: List<Branch>,
    isCurrentBranch: Boolean,
    currentBranch: Branch?,
    isLocal: Boolean,
    onCheckoutBranch: (Branch) -> Unit,
    onMergeBranch: (Branch) -> Unit,
    onRebaseBranch: (Branch) -> Unit,
    onDeleteLocalBranch: (List<Branch>) -> Unit,
    onDeleteRemoteBranch: (List<Branch>) -> Unit = {},
    onPushToRemoteBranch: (Branch) -> Unit,
    onPullFromRemoteBranch: (Branch) -> Unit,
    onChangeDefaultUpstreamBranch: (Branch) -> Unit,
    onRenameBranch: (Branch) -> Unit,
    onCopyBranchNameToClipboard: (Branch) -> Unit,
): List<ContextMenuElement> {

    if (selectedBranches.count() > 1) {
        val isLocal = selectedBranches.first().isLocal

        return mutableListOf<ContextMenuElement>().apply {
            addContextMenu(
                composableLabel = {
                    val stringResource = if (isLocal)
                        Res.string.branch_context_menu_delete_multiple
                    else
                        Res.string.branch_context_menu_delete_multiple_remote

                    stringResource(
                        stringResource,
                        selectedBranches.count()
                    )
                },
                icon = { painterResource(Res.drawable.delete) },
                onClick = {
                    if (isLocal) {
                        onDeleteLocalBranch(selectedBranches)
                    } else {
                        onDeleteRemoteBranch(selectedBranches)
                    }
                }
            )
        }
    }

    return mutableListOf<ContextMenuElement>().apply {
        if (!isCurrentBranch) {
            addContextMenu(
                composableLabel = { stringResource(Res.string.branch_context_menu_checkout_branch) },
                icon = { painterResource(Res.drawable.start) },
                onClick = { onCheckoutBranch(branch) }
            )
            if (currentBranch != null && !currentBranch.isHead) {
                addContextMenu(
                    composableLabel = { stringResource(Res.string.branch_context_menu_merge_branch) },
                    onClick = { onMergeBranch(branch) }
                )
                addContextMenu(
                    composableLabel = { stringResource(Res.string.branch_context_menu_rebase_branch) },
                    onClick = { onRebaseBranch(branch) }
                )

                add(ContextMenuElement.ContextSeparator)
            }
        }
        if (!isLocal && currentBranch != null && !currentBranch.isHead) {
            addContextMenu(
                composableLabel = {
                    stringResource(
                        Res.string.branch_context_menu_push_current_to_target,
                        currentBranch.simpleName,
                        branch.simpleNameWithRemote,
                    )
                },
                onClick = { onPushToRemoteBranch(branch) }
            )
            addContextMenu(
                composableLabel = {
                    stringResource(
                        Res.string.branch_context_menu_pull_target_to_current,
                        branch.simpleNameWithRemote,
                        currentBranch.simpleName,
                    )
                },
                onClick = { onPullFromRemoteBranch(branch) },
            )

            add(ContextMenuElement.ContextSeparator)
        }

        if (isLocal) {
            addContextMenu(
                composableLabel = { stringResource(Res.string.branch_context_menu_rename_branch) },
                icon = { painterResource(Res.drawable.edit) },
                onClick = { onRenameBranch(branch) },
            )

            addContextMenu(
                composableLabel = { stringResource(Res.string.branch_context_menu_change_default_upstream_branch) },
                onClick = { onChangeDefaultUpstreamBranch(branch) }
            )

            add(ContextMenuElement.ContextSeparator)
        }

        if (!isLocal) {
            addContextMenu(
                composableLabel = { stringResource(Res.string.branch_context_menu_delete_remote_branch) },
                icon = { painterResource(Res.drawable.delete) },
                onClick = { onDeleteRemoteBranch(listOf(branch)) },
            )

            add(ContextMenuElement.ContextSeparator)
        }

        if (isLocal && !isCurrentBranch) {
            addContextMenu(
                composableLabel = { stringResource(Res.string.branch_context_menu_delete_branch) },
                icon = { painterResource(Res.drawable.delete) },
                onClick = { onDeleteLocalBranch(listOf(branch)) },
            )

            add(ContextMenuElement.ContextSeparator)
        }

        addContextMenu(
            composableLabel = { stringResource(Res.string.branch_context_menu_copy_branch_name) },
            icon = { painterResource(Res.drawable.copy) },
            onClick = {
                onCopyBranchNameToClipboard(branch)
            }
        )
    }
}
