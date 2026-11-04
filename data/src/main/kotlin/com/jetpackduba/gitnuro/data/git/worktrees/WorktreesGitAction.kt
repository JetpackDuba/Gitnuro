package com.jetpackduba.gitnuro.data.git.worktrees

import com.jetpackduba.gitnuro.data.git.JGit
import com.jetpackduba.gitnuro.domain.IShellManager
import com.jetpackduba.gitnuro.domain.interfaces.IWorktreesGitAction
import com.jetpackduba.gitnuro.domain.models.Worktree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

class WorktreesGitAction @Inject constructor(
    private val jgit: JGit,
    private val shellManager: IShellManager,
) : IWorktreesGitAction {
    override suspend fun list(repositoryPath: String) = jgit.provide(repositoryPath) { git ->
        val current = git.repository.workTree.canonicalPath
        parseWorktrees(command(current, "worktree", "list", "--porcelain", "-z"), current)
    }

    override suspend fun create(repositoryPath: String, path: String, branch: String, newBranch: Boolean) =
        jgit.provide(repositoryPath) { git ->
            require(path.isNotBlank()) { "Choose a folder for the worktree." }
            require(branch.isNotBlank() && !branch.startsWith("-")) { "Enter a valid branch name." }
            val current = git.repository.workTree.canonicalPath
            val folder = File(path)
            val destination = (if (folder.isAbsolute) folder else File(current, path)).normalize().path
            if (newBranch) {
                command(current, "check-ref-format", "--branch", branch)
                command(current, "worktree", "add", "-b", branch, "--", destination, "HEAD")
            } else {
                command(current, "show-ref", "--verify", "refs/heads/$branch")
                command(current, "worktree", "add", "--", destination, branch)
            }
            Unit
        }

    override suspend fun remove(repositoryPath: String, path: String) = jgit.provide(repositoryPath) { git ->
        val current = git.repository.workTree.canonicalPath
        val worktree = parseWorktrees(command(current, "worktree", "list", "--porcelain", "-z"), current)
            .firstOrNull { File(it.path).canonicalPath == File(path).canonicalPath }
            ?: error("This worktree is no longer registered. Refresh the list.")
        require(!worktree.isMain && !worktree.isCurrent) { "The main or current worktree cannot be removed." }
        require(worktree.locked == null) { "Unlock this worktree in Git before removing it." }
        command(current, "worktree", "remove", "--", worktree.path)
        Unit
    }

    private suspend fun command(path: String, vararg arguments: String): String = withContext(Dispatchers.IO) {
        val process = shellManager.runCommandProcess(listOf("git", "-C", path) + arguments)
        try {
            coroutineScope {
                val errors = async(Dispatchers.IO) { process.errorStream.bufferedReader().use { it.readText() } }
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val exit = process.waitFor()
                val error = errors.await()
                check(exit == 0) { error.trim().ifEmpty { "Git failed with exit code $exit." } }
                output
            }
        } finally {
            process.destroy()
        }
    }
}

internal fun parseWorktrees(output: String, currentPath: String): List<Worktree> {
    val records = output.split("\u0000\u0000").filter { it.isNotBlank() }
    return records.mapIndexedNotNull { index, record ->
        val fields = record.split('\u0000').associate { field ->
            val separator = field.indexOf(' ')
            if (separator < 0) field to "" else field.substring(0, separator) to field.substring(separator + 1)
        }
        val path = fields["worktree"] ?: return@mapIndexedNotNull null
        Worktree(
            path = path,
            branch = fields["branch"]?.removePrefix("refs/heads/"),
            head = fields["HEAD"],
            isMain = index == 0,
            isCurrent = File(path).canonicalPath == File(currentPath).canonicalPath,
            isBare = "bare" in fields,
            locked = fields["locked"],
            prunable = fields["prunable"],
        )
    }
}
