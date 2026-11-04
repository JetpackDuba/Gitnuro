package com.jetpackduba.gitnuro.domain.models

data class Worktree(
    val path: String,
    val branch: String?,
    val head: String?,
    val isMain: Boolean,
    val isCurrent: Boolean,
    val isBare: Boolean = false,
    val locked: String? = null,
    val prunable: String? = null,
)
