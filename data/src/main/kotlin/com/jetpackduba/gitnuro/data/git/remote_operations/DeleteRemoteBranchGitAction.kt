package com.jetpackduba.gitnuro.data.git.remote_operations

import com.jetpackduba.gitnuro.data.git.JGit
import com.jetpackduba.gitnuro.data.git.branches.DeleteBranchGitAction
import com.jetpackduba.gitnuro.domain.errors.bind
import com.jetpackduba.gitnuro.domain.interfaces.IDeleteRemoteBranchGitAction
import com.jetpackduba.gitnuro.domain.models.Branch
import com.jetpackduba.gitnuro.domain.models.isRejected
import com.jetpackduba.gitnuro.domain.models.statusMessage
import org.eclipse.jgit.transport.RefSpec
import javax.inject.Inject

class DeleteRemoteBranchGitAction @Inject constructor(
    private val handleTransportGitAction: HandleTransportGitAction,
    private val deleteBranchGitAction: DeleteBranchGitAction,
    private val jgit: JGit,
) : IDeleteRemoteBranchGitAction {
    override suspend operator fun invoke(repositoryPath: String, branches: List<Branch>) =
        jgit.provide(repositoryPath) { git ->
            val remoteWithRefSpecs = branches.map { branch ->
                val branchSplit = branch.name.split("/").toMutableList()
                val remoteName = branchSplit[2] // Remote name
                repeat(3) {
                    branchSplit.removeAt(0)
                }

                val branchName = "refs/heads/${branchSplit.joinToString("/")}"
                val refSpec = RefSpec()
                    .setSource(null)
                    .setDestination(branchName)

                RemoteBranchRefSpec(
                    remoteName,
                    branch,
                    refSpec,
                )
            }.groupBy { it.remoteName }

            for ((remoteName, remoteBranchRefSpecs) in remoteWithRefSpecs) {

                handleTransportGitAction(repositoryPath) {
                    val pushResults = git
                        .push()
                        .setTransportConfigCallback {
                            handleTransport(it)
                        }
                        .setRefSpecs(remoteBranchRefSpecs.map { it.refSpec })
                        .setRemote(remoteName)
                        .call()

                    val results = pushResults.map { pushResult ->
                        pushResult.remoteUpdates.filter { remoteRefUpdate ->
                            remoteRefUpdate.status.isRejected
                        }
                    }.flatten()

                    if (results.isNotEmpty()) {
                        val error = StringBuilder()

                        results.forEach { result ->
                            error.append(result.statusMessage)
                            error.append("\n")
                        }

                        throw Exception(error.toString())
                    }
                }

                val branches = remoteBranchRefSpecs.map { it.branch }

                deleteBranchGitAction(repositoryPath, branches).bind() /// TODO Handle error?
            }
        }
}

data class RemoteBranchRefSpec(
    val remoteName: String,
    val branch: Branch,
    val refSpec: RefSpec,
)