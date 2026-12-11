package com.jetpackduba.gitnuro.domain.models.ui

import androidx.compose.runtime.Immutable
import com.jetpackduba.gitnuro.domain.models.Branch
import com.jetpackduba.gitnuro.domain.models.Commit
import com.jetpackduba.gitnuro.domain.models.Tag

@Immutable
sealed interface SelectedItems {
    @Immutable
    data object None : SelectedItems

    @Immutable
    data object UncommittedChanges : SelectedItems

    @Immutable
    sealed interface CommitBasedItems : SelectedItems {
        val commit: Commit
    }

    @Immutable
    sealed interface CommitBasedItems2<T> : SelectedItems {
        val data: LinkedHashMap<String, out CommitBasedElement<T>>
    }

    @Immutable
    sealed interface Branches : CommitBasedItems2<Branch> {
        override val data: LinkedHashMap<String, CommitBasedElement.BranchElement>

        data class Local(override val data: LinkedHashMap<String, CommitBasedElement.BranchElement>): Branches
        data class Remote(override val data: LinkedHashMap<String, CommitBasedElement.BranchElement>): Branches
    }

    @Immutable
    data class Tags(val tag: Tag, override val commit: Commit) : CommitBasedItems

    @Immutable
    data class Commits(override val commit: Commit, val isStash: Boolean, val scrollToItem: Boolean) : CommitBasedItems
}

sealed interface CommitBasedElement<T> {
    val data: T
    val commit: Commit

    data class BranchElement(override val data: Branch, override val commit: Commit) : CommitBasedElement<Branch>
    data class TagElement(override val data: Tag, override val commit: Commit) : CommitBasedElement<Tag>
    data class CommitElement(override val data: Commit, val isStash: Boolean, val scrollToItem: Boolean) : CommitBasedElement<Commit> {
        override val commit: Commit = data
    }
}