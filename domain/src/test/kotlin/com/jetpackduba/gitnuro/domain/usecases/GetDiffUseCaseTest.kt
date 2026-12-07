package com.jetpackduba.gitnuro.domain.usecases

import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.GenericError
import com.jetpackduba.gitnuro.domain.interfaces.IFormatDiffGitAction
import com.jetpackduba.gitnuro.domain.interfaces.IGenerateSplitHunkFromDiffResultGitAction
import com.jetpackduba.gitnuro.domain.models.DiffTextViewType
import com.jetpackduba.gitnuro.domain.models.DiffType
import com.jetpackduba.gitnuro.domain.models.ViewDiffResult
import com.jetpackduba.gitnuro.domain.repositories.RepositoryDataRepository
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.diff.DiffEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import io.mockk.every
import io.mockk.mockk
import io.mockk.coEvery

class GetDiffUseCaseTest {
    @Test
    fun `diff formatting errors return not found instead of throwing`() = runBlocking {
        val diffType = DiffType.CommitDiff(mockk<DiffEntry>())
        val formatDiff = mockk<IFormatDiffGitAction>()
        val repositoryDataRepository = mockk<RepositoryDataRepository>()
        every { repositoryDataRepository.repositoryPath } returns "/repo"
        coEvery { formatDiff("/repo", diffType, false) } returns
            Either.Err(GenericError("Commit object is missing"))

        val useCase = GetDiffUseCase(
            formatDiff,
            mockk<IGenerateSplitHunkFromDiffResultGitAction>(),
            repositoryDataRepository,
        )

        assertEquals(
            ViewDiffResult.DiffNotFound(diffType),
            useCase(diffType, DiffTextViewType.Unified, false),
        )
    }
}
