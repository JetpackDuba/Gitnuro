package com.jetpackduba.gitnuro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.DialogSceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.jetpackduba.gitnuro.LoadingRepository
import com.jetpackduba.gitnuro.ProcessingScreen
import com.jetpackduba.gitnuro.Screen
import com.jetpackduba.gitnuro.app.generated.resources.Res
import com.jetpackduba.gitnuro.app.generated.resources.lfs
import com.jetpackduba.gitnuro.domain.credentials.CredentialsRequest
import com.jetpackduba.gitnuro.domain.models.NotificationData
import com.jetpackduba.gitnuro.domain.models.NotificationType
import com.jetpackduba.gitnuro.domain.models.RepositorySelectionState
import com.jetpackduba.gitnuro.domain.models.successTitle
import com.jetpackduba.gitnuro.domain.repositories.CompletedTask
import com.jetpackduba.gitnuro.repositoryopen.RepositoryOpenPage
import com.jetpackduba.gitnuro.tabViewModel
import com.jetpackduba.gitnuro.theme.dialogOverlay
import com.jetpackduba.gitnuro.ui.components.Notification
import com.jetpackduba.gitnuro.ui.dialogs.*
import com.jetpackduba.gitnuro.ui.dialogs.base.UserPasswordDialog
import com.jetpackduba.gitnuro.ui.dialogs.errors.ErrorDialog
import com.jetpackduba.gitnuro.ui.dialogs.settings.GlobalSettingsDialog
import com.jetpackduba.gitnuro.ui.status.CommitterDataRequestState
import com.jetpackduba.gitnuro.viewmodels.RepositoryTabViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Duration.Companion.milliseconds


fun <T : NavKey> NavBackStack<T>.addAndRemovePrevious(item: T) {
    this.add(item)

    repeat(lastIndex) {
        this.removeFirst()
    }
}
fun <T : NavKey> NavBackStack<T>.addIfNotPresent(item: T) {
    if (!this.contains(item)) {
        this.add(item)
    }
}


@Composable
fun AppTab(
    repositoryTabViewModel: RepositoryTabViewModel,
) {
    val errors by repositoryTabViewModel.severeErrors.collectAsState()
    val lastError = errors.firstOrNull()

    val tasks = repositoryTabViewModel.notifications.collectAsState().value
        .toList()
        .sortedBy { it.date }

    val repositorySelectionStatus = repositoryTabViewModel.repositorySelectionState.collectAsState()
    val repositorySelectionStatusValue = repositorySelectionStatus.value
    val processingTask = repositoryTabViewModel.processingTask.collectAsState().value

    val backStack = repositoryTabViewModel.backStack
    val dialogStrategy = remember { DialogSceneStrategy<NavKey>() }


    LaunchedEffect(repositoryTabViewModel) {
        repositoryTabViewModel.loadTab()
    }

    LaunchedEffect(lastError) {
        lastError?.let {
            backStack.add(Screen.Error(it))
        }
    }

    LaunchedEffect(repositoryTabViewModel, repositorySelectionStatusValue) {
        val screen = when (repositorySelectionStatusValue) {
            RepositorySelectionState.None -> Screen.Welcome

            RepositorySelectionState.Unknown, is RepositorySelectionState.Opening -> Screen.RepositoryLoading

            is RepositorySelectionState.Open -> Screen.RepositoryOpen
        }

        if (!backStack.contains(screen)) {
            backStack.addAndRemovePrevious(screen)
        }
    }

    val dialogsMetadata =
        DialogSceneStrategy.dialog(
            dialogProperties = DialogProperties(
                scrimColor = MaterialTheme.colors.dialogOverlay,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            )
        )

    val credentialsState by repositoryTabViewModel.credentialsState.collectAsState()
    val commitAuthorRequestState by repositoryTabViewModel.commitAuthorRequestState.collectAsState()

    LaunchedEffect(credentialsState) {
        val destination = when (val state = credentialsState) {
            is CredentialsRequest.GpgCredentialsRequest -> Screen.GpgCredentials(state)
            CredentialsRequest.HttpCredentialsRequest -> Screen.HttpCredentials
            CredentialsRequest.LfsCredentialsRequest -> Screen.LfsCredentials
            is CredentialsRequest.SshCredentialsRequest -> Screen.SshCredentials(state)
            else -> null
        }

        if (destination != null) {
            backStack.add(destination)
        }
    }

    LaunchedEffect(commitAuthorRequestState) {
        (commitAuthorRequestState as? CommitterDataRequestState.WaitingInput)?.let { state ->
            backStack.addIfNotPresent(Screen.CommitAuthor(state.authorInfo))
        }
    }

    Box {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colors.surface)
                .fillMaxSize()
        ) {

            Box(modifier = Modifier.fillMaxSize()) {
                NavDisplay(
                    backStack = backStack,
                    onBack = {},
                    sceneStrategies = listOf(dialogStrategy),
                    entryProvider = entryProvider {
                        entry<Screen.Welcome> {
                            WelcomePage(
                                repositoryTabViewModel = repositoryTabViewModel,
                                onShowCloneDialog = { backStack.add(Screen.CloneRepository) },
                                onShowSettings = { backStack.add(Screen.GlobalSettings) },
                                onShowAppInfo = { backStack.add(Screen.AppInfo) }
                            )
                        }
                        entry<Screen.RepositoryLoading> {
                            val path = (repositorySelectionStatusValue as? RepositorySelectionState.Opening)?.path

                            if (path != null) {
                                LoadingRepository(path)
                            }

                        }
                        entry<Screen.RepositoryOpen> { entry ->
                            val repositoryOpenViewModel = tabViewModel(entry) { it.repositoryOpenViewModel() }

                            RepositoryOpenPage(
                                repositoryOpenViewModel = repositoryOpenViewModel,
                                onNavigate = { backStack.add(it) },
                                onOpenAnotherRepository = { repositoryTabViewModel.openAnotherRepository(it) }
                            )
                        }
                        entry<Screen.GlobalSettings>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            val viewModel = tabViewModel(entry, { it.settingsViewModel() })
                            GlobalSettingsDialog(
                                settingsViewModel = viewModel,
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.AppInfo>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            AppInfoDialog(
                                onOpenUrlInBrowser = { repositoryTabViewModel.openUrlInBrowser(it) },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.CloneRepository>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            CloneDialog(
                                cloneViewModel = tabViewModel(entry) { it.cloneViewModel() },
                                onClose = { backStack.removeLastOrNull() },
                                onOpenRepository = { dir ->
                                    repositoryTabViewModel.openRepository(dir.absolutePath)
                                },
                            )
                        }
                        entry<Screen.BranchRename>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            RenameBranchDialog(
                                viewModel = tabViewModel(entry) { viewModelsProvider ->
                                    viewModelsProvider
                                        .renameBranchDialogViewModelFactory()
                                        .create(entry.ref)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.BranchCreate>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            CreateBranchDialog(
                                viewModel = tabViewModel(entry) {
                                    it.createBranchViewModelFactory().create(entry.targetCommit)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.BranchChangeUpstream>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            SetDefaultUpstreamBranchDialog(
                                viewModel = tabViewModel(entry) { viewModelsProvider ->
                                    viewModelsProvider
                                        .setUpstreamBranchDialogViewModelFactory()
                                        .create(entry.ref)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.Error>( // TODO Navigating from a dialog (such as add submodule) to this produces a crash
                            metadata = dialogsMetadata
                        ) {
                            ErrorDialog(
                                error = it.error,
                                onAccept = {
                                    backStack.removeLastOrNull()
                                    repositoryTabViewModel.completedTaskAlreadyShown(it.error)
                                },
                            )
                        }
                        entry<Screen.AddEditRemote>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            AddEditRemoteDialog(
                                viewModel = tabViewModel(entry) { viewModelsProvider ->
                                    viewModelsProvider
                                        .addEditRemoteViewModelFactory()
                                        .create(entry.remote)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.SubmoduleAdd>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            AddSubmodulesDialog(
                                viewModel = tabViewModel(entry) { it.submoduleDialogViewModel() },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.HttpCredentials>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            HttpCredentialsDialog(
                                onDismiss = {
                                    repositoryTabViewModel.credentialsDenied()
                                    backStack.removeLastOrNull()
                                },
                                onAccept = { user, password ->
                                    repositoryTabViewModel.httpCredentialsAccepted(user, password)
                                    backStack.removeLastOrNull()
                                }
                            )
                        }
                        entry<Screen.SshCredentials>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            SshPasswordDialog(
                                credentialsRequest = entry.credentialsRequest,
                                onReject = {
                                    repositoryTabViewModel.credentialsDenied()
                                    backStack.removeLastOrNull()
                                },
                                onAccept = { password ->
                                    repositoryTabViewModel.sshCredentialsAccepted(password)
                                    backStack.removeLastOrNull()
                                }
                            )
                        }
                        entry<Screen.GpgCredentials>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            GpgPasswordDialog(
                                gpgCredentialsRequest = entry.credentialsRequest,
                                onReject = {
                                    repositoryTabViewModel.credentialsDenied()
                                    backStack.removeLastOrNull()
                                },
                                onAccept = { password ->
                                    repositoryTabViewModel.gpgCredentialsAccepted(password)
                                    backStack.removeLastOrNull()
                                }
                            )
                        }
                        entry<Screen.LfsCredentials>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            // TODO Refactor dialogs to have their own view models and not rely on repositoryTabViewModel
                            UserPasswordDialog(
                                title = "LFS Server Credentials",
                                subtitle = "Introduce the credentials for your LFS server",
                                icon = painterResource(Res.drawable.lfs),
                                onDismiss = {
                                    repositoryTabViewModel.credentialsDenied()
                                    backStack.removeLastOrNull()
                                },
                                onAccept = { user, password ->
                                    repositoryTabViewModel.lfsCredentialsAccepted(user, password)
                                    backStack.removeLastOrNull()
                                }
                            )
                        }
                        entry<Screen.SignOffData>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            SignOffDialog(
                                viewModel = tabViewModel(entry) { it.signOffDialogViewModel() },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.TagCreate>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            CreateTagDialog(
                                viewModel = tabViewModel(entry) { viewModelsProvider ->
                                    viewModelsProvider.createTagViewModelFactory().create(entry.targetCommit)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.BranchReset>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            ResetBranchDialog(
                                viewModel = tabViewModel(entry) { viewModelsProvider ->
                                    viewModelsProvider.resetBranchViewModelFactory().create(entry.targetCommit)
                                },
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.QuickActions>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            QuickActionsDialog(
                                viewModel = tabViewModel(entry) { it.quickActionsViewModel() },
                                onDismiss = { backStack.removeLastOrNull() },
                                onShowSignOff = {
                                    backStack.removeLastOrNull()
                                    backStack.add(Screen.SignOffData)
                                },
                                onShowClone = {
                                    backStack.removeLastOrNull()
                                    backStack.add(Screen.CloneRepository)
                                },
                            )
                        }
                        entry<Screen.Author>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            val viewModel = tabViewModel(entry) { it.authorViewModel() }

                            AuthorDialog(
                                viewModel = viewModel,
                                onDismiss = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Screen.StashWithMessage>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            val viewModel = tabViewModel(entry) { it.stashWithMessageViewModel() }
                            StashWithMessageDialog(
                                viewModel = viewModel,
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.CommitAuthor>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            val viewModel = tabViewModel(entry) {
                                it.commitAuthorViewModelFactory().create(entry.authorInfo)
                            }
                            CommitAuthorDialog(
                                viewModel = viewModel,
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                        entry<Screen.DeleteBranchConfirmation>(
                            metadata = dialogsMetadata
                        ) { entry ->
                            val viewModel = tabViewModel(entry) {
                                it.deleteBranchConfirmationViewModelFactory().create(entry.branches)
                            }
                            DeleteBranchConfirmationDialog(
                                viewModel = viewModel,
                                onDismiss = { backStack.removeLastOrNull() },
                            )
                        }
                    }
                )
            }
        }

        if (processingTask != null) {
            ProcessingScreen(
                processingTask,
                onCancelOnGoingTask = { repositoryTabViewModel.cancelOngoingTask() }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (task in tasks) {

                val notificationData = task.toNotificationData()

                if (notificationData != null) {
                    Notification(notificationData)
                }

                LaunchedEffect(task) {
                    delay(2000L.milliseconds)
                    repositoryTabViewModel.completedTaskAlreadyShown(task)
                }
            }
        }
    }
}

fun CompletedTask.toNotificationData(): NotificationData? {
    val message = this.taskType.successTitle() ?: return null


    val type = when (this) {
        is CompletedTask.Failure -> NotificationType.Error
        is CompletedTask.Success -> NotificationType.Positive
    }


    return NotificationData(type, message)
}
