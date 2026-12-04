package com.jetpackduba.gitnuro.data.git.worktrees

import org.eclipse.jgit.lib.Repository
import java.io.File

/** JGit branch commands do not check whether another worktree has the branch checked out. */
internal fun requireBranchAvailable(repository: Repository, branch: String, includeCurrent: Boolean = false) {
    val ref = if (branch.startsWith("refs/")) branch else "refs/heads/$branch"
    if (!ref.startsWith("refs/heads/")) return
    val common = repository.commonDirectory.canonicalFile
    val current = repository.directory.canonicalFile
    val directories = listOf(common) + File(common, "worktrees").listFiles().orEmpty().filter { it.isDirectory }
    for (directory in directories) {
        if (!includeCurrent && directory.canonicalFile == current) continue
        val head = File(directory, "HEAD")
        if (head.isFile && head.readText().trim() == "ref: $ref") {
            val backlink = File(directory, "gitdir")
            val location = if (backlink.isFile) {
                val target = File(backlink.readText().trim())
                (if (target.isAbsolute) target else File(directory, target.path)).parentFile.path
            } else common.parentFile.path
            error("Branch ${ref.removePrefix("refs/heads/")} is checked out in worktree $location.")
        }
    }
}
