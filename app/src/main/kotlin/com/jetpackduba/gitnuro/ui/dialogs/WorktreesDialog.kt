package com.jetpackduba.gitnuro.ui.dialogs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.jetpackduba.gitnuro.app.generated.resources.*
import com.jetpackduba.gitnuro.domain.errors.*
import com.jetpackduba.gitnuro.domain.models.Worktree
import com.jetpackduba.gitnuro.repositoryopen.RepositoryOpenViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun WorktreesDialog(
    viewModel: RepositoryOpenViewModel,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var worktrees by remember { mutableStateOf(emptyList<Worktree>()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var path by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    var newBranch by remember { mutableStateOf(true) }
    var pendingRemoval by remember { mutableStateOf<Worktree?>(null) }

    suspend fun refresh() {
        when (val result = viewModel.worktreesUseCase.list()) {
            is Either.Ok -> worktrees = result.value
            is Either.Err -> error = result.error.worktreeMessage()
        }
    }

    fun perform(operation: suspend () -> Either<Unit, AppError>) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                when (val result = operation()) {
                    is Either.Ok -> refresh()
                    is Either.Err -> error = result.error.worktreeMessage()
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(viewModel) {
        try { refresh() } finally { busy = false }
    }

    DialogWindow(
        onCloseRequest = { if (!busy) onClose() },
        title = stringResource(Res.string.worktrees_title),
        state = rememberDialogState(width = 820.dp, height = 660.dp),
    ) {
        Surface(color = MaterialTheme.colors.background) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.worktrees_title), style = MaterialTheme.typography.h6)
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled = !busy, onClick = { perform { refresh(); Either.Ok(Unit) } }) {
                        Text(stringResource(Res.string.worktrees_refresh))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colors.error) }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(worktrees, key = { it.path }) { worktree ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(worktree.branch ?: worktree.head?.take(10).orEmpty(), style = MaterialTheme.typography.subtitle1)
                                    Text(worktree.path, style = MaterialTheme.typography.body2)
                                    if (worktree.isCurrent) Text(stringResource(Res.string.worktrees_current))
                                    else if (worktree.isMain) Text(stringResource(Res.string.worktrees_main))
                                    worktree.locked?.let { Text(stringResource(Res.string.worktrees_locked, it)) }
                                    worktree.prunable?.let { Text(stringResource(Res.string.worktrees_prunable, it)) }
                                }
                                TextButton(
                                    enabled = !busy && !worktree.isCurrent && !worktree.isBare && worktree.prunable == null,
                                    onClick = { onOpen(worktree.path); onClose() },
                                ) { Text(stringResource(Res.string.worktrees_open)) }
                                TextButton(
                                    enabled = !busy && !worktree.isMain && !worktree.isCurrent && worktree.locked == null,
                                    onClick = { pendingRemoval = worktree },
                                ) { Text(stringResource(Res.string.worktrees_remove)) }
                            }
                        }
                    }
                }
                Divider()
                Text(stringResource(Res.string.worktrees_create), style = MaterialTheme.typography.subtitle1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = path, onValueChange = { path = it }, enabled = !busy,
                        label = { Text(stringResource(Res.string.worktrees_folder)) },
                        modifier = Modifier.weight(1f), singleLine = true,
                    )
                    TextButton(enabled = !busy, onClick = { viewModel.openDirectoryPicker()?.let { path = it } }) {
                        Text(stringResource(Res.string.worktrees_browse))
                    }
                }
                OutlinedTextField(
                    value = branch, onValueChange = { branch = it }, enabled = !busy,
                    label = { Text(stringResource(Res.string.worktrees_branch)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = newBranch, onCheckedChange = { newBranch = it }, enabled = !busy)
                    Text(stringResource(Res.string.worktrees_new_branch))
                    Spacer(Modifier.weight(1f))
                    Button(enabled = !busy && path.isNotBlank() && branch.isNotBlank(), onClick = {
                        perform { viewModel.worktreesUseCase.create(path, branch.trim(), newBranch) }
                    }) { Text(stringResource(Res.string.worktrees_create)) }
                    TextButton(enabled = !busy, onClick = onClose) { Text(stringResource(Res.string.worktrees_close)) }
                }
            }
        }

        pendingRemoval?.let { worktree ->
            AlertDialog(
                onDismissRequest = { pendingRemoval = null },
                title = { Text(stringResource(Res.string.worktrees_remove)) },
                text = { Text(stringResource(Res.string.worktrees_remove_confirm, worktree.path)) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingRemoval = null
                        perform { viewModel.worktreesUseCase.remove(worktree.path) }
                    }) { Text(stringResource(Res.string.worktrees_remove)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRemoval = null }) { Text(stringResource(Res.string.worktrees_cancel)) }
                },
            )
        }
    }
}

private fun AppError.worktreeMessage(): String = when (this) {
    is GenericError -> message
    is RepositoryReadError -> message
    else -> toString()
}
