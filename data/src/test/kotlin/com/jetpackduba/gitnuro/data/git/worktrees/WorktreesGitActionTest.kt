package com.jetpackduba.gitnuro.data.git.worktrees

import com.jetpackduba.gitnuro.data.git.JGit
import com.jetpackduba.gitnuro.data.git.WindowsFs
import com.jetpackduba.gitnuro.data.git.branches.CheckoutBranchGitAction
import com.jetpackduba.gitnuro.data.git.branches.DeleteBranchGitAction
import com.jetpackduba.gitnuro.domain.models.Branch
import com.jetpackduba.gitnuro.data.git.repository.OpenRepositoryGitAction
import com.jetpackduba.gitnuro.domain.ShellManager
import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.okOrNull
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.inject.Provider

class WorktreesGitActionTest {
    @TempDir lateinit var temp: File
    private val shell = ShellManager()
    private val jgit = JGit(Provider { WindowsFs(shell) })
    private val action = WorktreesGitAction(jgit, shell)

    private fun git(path: File, vararg args: String): String {
        val process = ProcessBuilder(listOf("git", "-C", path.path) + args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(0, process.waitFor(), output)
        return output.trim()
    }

    private fun repository(): File {
        val repo = File(temp, "main repo").apply { mkdirs() }
        git(repo, "init", "-b", "main")
        git(repo, "config", "user.name", "Worktree Test")
        git(repo, "config", "user.email", "worktree@example.test")
        File(repo, "file.txt").writeText("initial\n")
        git(repo, "add", ".")
        git(repo, "commit", "-m", "Initial")
        return repo
    }

    @Test
    fun `opens linked worktree and preserves independent HEAD index and worktree`() = runBlocking {
        val repo = repository()
        val linked = File(temp, "linked worktree")
        val originalHead = git(repo, "rev-parse", "HEAD")
        assertTrue(action.create(File(repo, ".git").path, linked.path, "feature/test", true) is Either.Ok)
        val opened = OpenRepositoryGitAction()(linked.path).okOrNull()
        assertNotNull(opened)
        val administrativeDirectory = opened!!
        assertEquals(File(git(linked, "rev-parse", "--absolute-git-dir")).canonicalPath, File(administrativeDirectory).canonicalPath)
        val result = jgit.provide(administrativeDirectory) { git ->
            assertEquals(linked.canonicalFile, git.repository.workTree.canonicalFile)
            assertEquals(File(repo, ".git").canonicalFile, git.repository.commonDirectory.canonicalFile)
            assertTrue(git.status().call().isClean)
            File(linked, "file.txt").writeText("linked edit\n")
            git.add().addFilepattern("file.txt").call()
            git.commit().setMessage("Linked change").call()
        }
        assertTrue(result is Either.Ok, result.toString())
        assertEquals(originalHead, git(repo, "rev-parse", "HEAD"))
        assertEquals("initial\n", File(repo, "file.txt").readText())
        assertEquals("", git(repo, "status", "--porcelain"))
        assertEquals("feature/test", git(linked, "branch", "--show-current"))
        assertEquals("Linked change", git(linked, "log", "-1", "--format=%s"))
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `list works from linked worktree and existing branch remains attached`() = runBlocking {
        val repo = repository()
        git(repo, "branch", "existing")
        val linked = File(temp, "existing branch")
        assertTrue(action.create(repo.path, linked.path, "existing", false) is Either.Ok)
        assertEquals("existing", git(linked, "branch", "--show-current"))
        val opened = OpenRepositoryGitAction()(linked.path).okOrNull()!!
        val entries = action.list(opened).okOrNull()!!
        assertEquals(2, entries.size)
        assertTrue(entries.first().isMain)
        assertFalse(entries.first().isCurrent)
        assertEquals("existing", entries.single { it.isCurrent }.branch)
        assertTrue(action.remove(opened, linked.path) is Either.Err)
        assertTrue(action.remove(opened, repo.path) is Either.Err)
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `refuses dirty locked and checked out worktrees and removes a clean one`() = runBlocking {
        val repo = repository()
        val linked = File(temp, "remove me")
        assertTrue(action.create(repo.path, linked.path, "feature", true) is Either.Ok)
        File(linked, "untracked.txt").writeText("keep me")
        assertTrue(action.remove(repo.path, linked.path) is Either.Err)
        assertTrue(linked.exists())
        File(linked, "untracked.txt").delete()
        File(linked, "file.txt").writeText("uncommitted")
        assertTrue(action.remove(repo.path, linked.path) is Either.Err)
        git(linked, "restore", "file.txt")
        git(repo, "worktree", "lock", "--reason", "Keep this", linked.path)
        assertEquals("Keep this", action.list(repo.path).okOrNull()!!.last().locked)
        assertTrue(action.remove(repo.path, linked.path) is Either.Err)
        git(repo, "worktree", "unlock", linked.path)
        assertTrue(action.create(repo.path, File(temp, "duplicate").path, "feature", false) is Either.Err)
        assertTrue(action.remove(repo.path, linked.path) is Either.Ok)
        assertFalse(linked.exists())
        assertEquals("feature", git(repo, "branch", "--list", "feature"))
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `normal repositories git directories and submodule pointer files still open`() = runBlocking {
        val repo = repository()
        val opener = OpenRepositoryGitAction()
        val expected = File(repo, ".git").canonicalPath
        assertEquals(expected, File(opener(repo.path).okOrNull()!!).canonicalPath)
        assertEquals(expected, File(opener(expected).okOrNull()!!).canonicalPath)
        val source = File(temp, "source")
        git(temp, "clone", repo.path, source.path)
        git(repo, "-c", "protocol.file.allow=always", "submodule", "add", source.path, "sub")
        val submodule = File(repo, "sub")
        assertTrue(File(submodule, ".git").isFile)
        val opened = opener(submodule.path).okOrNull()!!
        assertEquals(File(repo, ".git/modules/sub").canonicalPath, File(opened).canonicalPath)
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `branch checkout and deletion refuse branches in another worktree`() = runBlocking {
        val repo = repository()
        val linked = File(temp, "other")
        assertTrue(action.create(repo.path, linked.path, "topic", true) is Either.Ok)
        val branch = Branch(git(repo, "rev-parse", "topic"), "refs/heads/topic", true, null)
        assertTrue(CheckoutBranchGitAction(jgit)(repo.path, branch) is Either.Err)
        assertTrue(DeleteBranchGitAction(jgit)(repo.path, branch) is Either.Err)
        assertEquals("main", git(repo, "branch", "--show-current"))
        assertEquals("topic", git(linked, "branch", "--show-current"))
        val linkedDirectory = OpenRepositoryGitAction()(linked.path).okOrNull()!!
        val main = Branch(branch.hash, "refs/heads/main", true, null)
        assertTrue(CheckoutBranchGitAction(jgit)(linkedDirectory, main) is Either.Err)
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `relative folders and relative git pointer files resolve to the linked worktree`() = runBlocking {
        val repo = repository()
        assertTrue(action.create(repo.path, "../relative worktree", "relative", true) is Either.Ok)
        val linked = File(temp, "relative worktree")
        val admin = File(OpenRepositoryGitAction()(linked.path).okOrNull()!!)
        val relativeAdmin = linked.canonicalFile.toPath().relativize(admin.canonicalFile.toPath()).toString()
        File(linked, ".git").writeText("gitdir: $relativeAdmin\n")
        val relativeBacklink = admin.canonicalFile.toPath().relativize(File(linked, ".git").canonicalFile.toPath()).toString()
        File(admin, "gitdir").writeText("$relativeBacklink\n")
        val reopenedResult = OpenRepositoryGitAction()(linked.path)
        assertTrue(reopenedResult is Either.Ok, reopenedResult.toString())
        val reopened = reopenedResult.okOrNull()!!
        val result = jgit.provide(reopened) { git ->
            assertEquals(linked.canonicalFile, git.repository.workTree.canonicalFile)
            assertTrue(git.status().call().isClean)
        }
        assertTrue(result is Either.Ok, result.toString())
        jgit.cleanupExcept(emptySet())
    }

    @Test
    fun `porcelain parser preserves unusual paths and optional flags`() {
        val path = File(temp, "space and\nnewline").path
        val output = "worktree $path\u0000HEAD abc\u0000detached\u0000locked\u0000\u0000" +
            "worktree ${temp.path}/missing\u0000HEAD def\u0000branch refs/heads/topic\u0000prunable missing folder\u0000\u0000"
        val entries = parseWorktrees(output, path)
        assertEquals(path, entries.first().path)
        assertNull(entries.first().branch)
        assertEquals("", entries.first().locked)
        assertTrue(entries.first().isCurrent)
        assertEquals("missing folder", entries.last().prunable)
    }
}
