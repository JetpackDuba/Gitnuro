package com.jetpackduba.gitnuro.repositoryopen

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import com.jetpackduba.gitnuro.TabViewModel
import com.jetpackduba.gitnuro.app.generated.resources.Res
import com.jetpackduba.gitnuro.app.generated.resources.merge_automatic_stash_description
import com.jetpackduba.gitnuro.app.generated.resources.pull_with_merge_automatic_stash_description
import com.jetpackduba.gitnuro.app.generated.resources.pull_with_merge_from_specific_branch_automatic_stash_description
import com.jetpackduba.gitnuro.collectLatestInViewModel
import com.jetpackduba.gitnuro.common.flows.invert
import com.jetpackduba.gitnuro.common.printError
import com.jetpackduba.gitnuro.common.printLog
import com.jetpackduba.gitnuro.domain.TabCoroutineScope
import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.errors.okOrNull
import com.jetpackduba.gitnuro.domain.exceptions.InvalidMessageException
import com.jetpackduba.gitnuro.domain.extensions.*
import com.jetpackduba.gitnuro.domain.models.*
import com.jetpackduba.gitnuro.domain.models.ui.CommitBasedElement
import com.jetpackduba.gitnuro.domain.models.ui.SelectedItems
import com.jetpackduba.gitnuro.domain.repositories.*
import com.jetpackduba.gitnuro.domain.services.GlobalSettingsService
import com.jetpackduba.gitnuro.domain.usecases.*
import com.jetpackduba.gitnuro.extensions.stateIn
import com.jetpackduba.gitnuro.lists.getEntriesToSelect
import com.jetpackduba.gitnuro.system.OpenFilePickerUseCase
import com.jetpackduba.gitnuro.system.OpenUrlInBrowserUseCase
import com.jetpackduba.gitnuro.system.PickerType
import com.jetpackduba.gitnuro.terminal.OpenRepositoryInTerminalGitAction
import com.jetpackduba.gitnuro.ui.AppViewModel
import com.jetpackduba.gitnuro.ui.IVerticalSplitPaneConfig
import com.jetpackduba.gitnuro.ui.VerticalSplitPaneConfig
import com.jetpackduba.gitnuro.ui.status.StatusAction
import com.jetpackduba.gitnuro.ui.toUiDataState
import com.jetpackduba.gitnuro.updates.Update
import com.jetpackduba.gitnuro.updates.UpdatesRepository
import com.jetpackduba.gitnuro.viewmodels.HistoryViewModel
import com.jetpackduba.gitnuro.viewmodels.sidepanel.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.eclipse.jgit.api.RebaseCommand.InteractiveHandler
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.lib.AbbreviatedObjectId
import org.eclipse.jgit.lib.RebaseTodoLine
import org.jetbrains.compose.resources.getString
import java.io.File
import javax.inject.Inject
import javax.inject.Provider


private const val MIN_TIME_IN_MS_TO_SHOW_LOAD = 500L


private const val MIN_TIME_AFTER_GIT_OPERATION = 2000L
private const val INCREMENTAL_COMMITS_LOAD = 500


/**
 * Represents when the search filter is not being used or the results list is empty
 */
private const val NONE_MATCHING_INDEX = 0

/**
 * The search UI starts the index count at 1 (for example "1/10" to represent the first commit of the search result
 * being selected)
 */
private const val FIRST_INDEX = 1

private const val TAG = "TabViewModel"

/**
 * Contains all the information related to a tab and its subcomponents (smaller composables like the log, branches,
 * commit changes, etc.). It holds a reference to every view model because this class lives as long as the tab is open (survives
 * across full app recompositions), therefore, tab's content can be recreated with these view models.
 */
class RepositoryOpenViewModel @Inject constructor(
    private val getWorktreeUseCase: GetWorktreeUseCase,
    private val historyViewModelProvider: Provider<HistoryViewModel>,
    private val recentRepositoriesRepository: RecentRepositoriesRepository,
    private val openFilePickerUseCase: OpenFilePickerUseCase,
    private val openUrlInBrowserUseCase: OpenUrlInBrowserUseCase,
    private val appViewModel: AppViewModel,
    private val tabScope: TabCoroutineScope,
    private val verticalSplitPaneConfig: VerticalSplitPaneConfig,
    private val refreshDataUseCase: RefreshDataUseCase,
    private val increaseLogCountUseCase: IncreaseLogCountUseCase,
    private val blameFileUseCase: BlameFileUseCase,
    updatesRepository: UpdatesRepository,
    private val fetchRemotesUseCase: FetchRemotesUseCase,
    private val deleteRemoteInfoUseCase: DeleteRemoteInfoUseCase,
    private val checkoutCommitUseCase: CheckoutCommitUseCase,
    private val deleteBranchesUseCase: DeleteBranchesUseCase,
    private val rebaseBranchUseCase: RebaseBranchUseCase,
    private val deleteRemoteBranchesUseCase: DeleteRemoteBranchesUseCase,
    private val deleteSubmoduleUseCase: DeleteSubmoduleUseCase,
    private val mergeBranchUseCase: MergeBranchUseCase,
    private val checkoutBranchUseCase: CheckoutBranchUseCase,
    private val updateSubmoduleUseCase: UpdateSubmoduleUseCase,
    private val syncSubmoduleUseCase: SyncSubmoduleUseCase,
    private val pushBranchUseCase: PushBranchUseCase,
    private val pullBranchUseCase: PullBranchUseCase,
    private val initializeSubmoduleUseCase: InitializeSubmoduleUseCase,
    private val deleteTagUseCase: DeleteTagUseCase,
    private val applyStashUseCase: ApplyStashUseCase,
    private val popStashUseCase: PopStashUseCase,
    private val deleteStashUseCase: DeleteStashUseCase,
    private val startRebaseInteractiveUseCase: StartRebaseInteractiveUseCase,
    private val cherryPickCommitUseCase: CherryPickCommitUseCase,
    private val revertCommitUseCase: RevertCommitUseCase,
    private val abortRebaseUseCase: AbortRebaseUseCase,
    private val appSettings: GlobalSettingsService,
    private val getSummaryFromStatusUseCase: GetSummaryFromStatusUseCase,
    private val stageHunkUseCase: StageHunkUseCase,
    private val unstageHunkUseCase: UnstageHunkUseCase,
    private val stageHunkLineUseCase: StageHunkLineUseCase,
    private val unstageHunkLineUseCase: UnstageHunkLineUseCase,
    private val resetHunkUseCase: ResetHunkUseCase,
    private val discardHunkLineUseCase: DiscardHunkLineUseCase,
    private val statusStageUseCase: StatusStageUseCase,
    private val statusUnstageUseCase: StatusUnstageUseCase,
    private val openFileInExternalAppUseCase: OpenFileInExternalAppUseCase,
    private val getDiffUseCase: GetDiffUseCase,
    private val repositoryStateRepository: RepositoryStateRepository,
    private val settings: GlobalSettingsService,
    private val getCommitFromRebaseLineUseCase: GetCommitFromRebaseLineUseCase,
    private val resumeRebaseInteractiveUseCase: ResumeRebaseInteractiveUseCase,
    private val repositoryDataRepository: RepositoryDataRepository,
    private val statusViewModelExtenderFactory: StatusViewModelExtender.Factory,
    private val commitChangesViewModelExtenderFactory: CommitChangesViewModelExtender.Factory,
    private val getCommitFromHashUseCase: GetCommitFromHashUseCase,
    private val fetchAllUseCase: FetchAllBranchUseCase,
    private val stashChangesUseCase: StashChangesUseCase,
    private val openRepositoryInTerminalGitAction: OpenRepositoryInTerminalGitAction,
    private val isBranchMergedUseCase: IsBranchMergedUseCase,
) : IVerticalSplitPaneConfig by verticalSplitPaneConfig,
    TabViewModel() {
    val completedTasks = repositoryStateRepository.completedTasks

    val showAsTree = appSettings.showChangesAsTree
        .stateIn(false)

    val isPullWithRebaseDefault = settings.pullWithRebase

    val lastLoadedTabs = recentRepositoriesRepository
        .recentRepositoriesPaths
        .map { it.toList() }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList()
        )

    val displayLastLoadedTabs = combine(
        lastLoadedTabs,
        repositoryDataRepository.repositorySelectionState
    ) { paths, state ->
        val path = (state as? RepositorySelectionState.Open)?.path?.removeGitSuffix()
        paths.filter { it != path }
    }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList()
        )

    val repositoryState: StateFlow<RepositoryState> =
        repositoryDataRepository.repositoryState.toUiDataState()
            .map {
                it.data ?: RepositoryState.SAFE
            } // TODO: Instead of using safe as default, it should show some kind of feedback while data is null
            .stateIn(RepositoryState.SAFE)

    val rebaseInteractiveState = repositoryDataRepository
        .rebaseInteractiveState
        .map {
            if (it is DataState.Loaded) {
                it.data
            } else {
                RebaseInteractiveState.None
            }
        }
        .mutableStateIn(viewModelScope, RebaseInteractiveState.None)

    val filter: StateFlow<String>
        field = MutableStateFlow("")

    val selectedItems: StateFlow<SelectedItems>
        field = MutableStateFlow<SelectedItems>(SelectedItems.UncommittedChanges)

    val lastScrolledSelectedItemsInLog: StateFlow<SelectedItems?>
        field = MutableStateFlow<SelectedItems?>(null)

    val isExpandedBranches: StateFlow<Boolean>
        field = MutableStateFlow<Boolean>(true)

    val isExpandedRemotes: StateFlow<Boolean>
        field = MutableStateFlow<Boolean>(false)

    val isExpandedStashes: StateFlow<Boolean>
        field = MutableStateFlow<Boolean>(true)

    val isExpandedTags: StateFlow<Boolean>
        field = MutableStateFlow<Boolean>(false)

    val isExpandedSubmodules: StateFlow<Boolean>
        field = MutableStateFlow<Boolean>(true)

    val requestTabFocusFlow: SharedFlow<Unit>
        field = MutableSharedFlow<Unit>()

    val navigateToDeleteBranchConfirmation: SharedFlow<List<Branch>>
        field = MutableSharedFlow<List<Branch>>()

    val diffSelected: StateFlow<DiffSelected?>
        field = MutableStateFlow<DiffSelected?>(null)

    val showDiffWithLog = appSettings.showDiffWithLog

    private val closeableViews = ArrayDeque<CloseableView>()
    private val closeableViewsMutex = Mutex()

    private val _closeView = MutableSharedFlow<CloseableView>()
    val closeViewFlow = _closeView.asSharedFlow()

    fun addCloseableView(view: CloseableView) {
        viewModelScope.launch {
            closeableViewsMutex.withLock {
                closeableViews.remove(view) // Remove any previous elements if present
                closeableViews.add(view)
            }
        }
    }

    fun removeCloseableView(view: CloseableView) {
        viewModelScope.launch {
            closeableViewsMutex.withLock {
                closeableViews.remove(view)
            }
        }
    }

    fun closeLastView() {
        viewModelScope.launch {
            closeableViewsMutex.withLock {
                val last = closeableViews.removeLastOrNull()

                if (last != null) {
                    _closeView.emit(last)
                }
            }
        }
    }

    private val branches = repositoryDataRepository.localBranches.toUiDataState()
    private val currentBranch = repositoryDataRepository
        .currentBranch
        .toUiDataState()

    private val remotes = repositoryDataRepository.remotes.toUiDataState()

    private val logBranchesByCommitHash =
        combine(branches, remotes, currentBranch) { branches, remotes, currentBranch ->
            val branches = branches.data.orEmpty()
            val remotes = remotes.data.orEmpty()
            val currentBranch = currentBranch.data

            (branches + remotes.flatMap { it.branchesList })
                .filter { branch ->
                    currentBranch?.name == "HEAD" || branch.simpleName != "HEAD"
                }
                .groupBy { branch -> branch.hash }
        }
            .distinctUntilChanged()

    private val tagsByCommitHash = repositoryDataRepository.tags.map {
        if (it is DataState.Loaded) {
            it.data.groupBy { tag -> tag.commitHash }
        } else {
            emptyMap()
        }
    }

    private val stashesHashes = repositoryDataRepository
        .stashes
        .toUiDataState()
        .map {
            it
                .data
                .orEmpty()
                .map { commit ->
                    commit.hash
                }
                .toHashSet()
        }

    val branchesState =
        combineBranchesState(branches, currentBranch, isExpandedBranches, filter)
            .stateIn(BranchesState(isLoading = true, emptyList(), isExpandedBranches.value, null))

    private val remotesContracted = MutableStateFlow<Set<Remote>>(emptySet())
    val remoteState: StateFlow<RemotesState> =
        combineRemotesState(
            remotes,
            isExpandedRemotes,
            filter,
            currentBranch,
            remotesContracted,
        ).stateIn(RemotesState())

    val stashesState: StateFlow<StashesState> =
        combine(
            repositoryDataRepository.stashes.toUiDataState(),
            isExpandedStashes,
            filter
        ) { stashes, isExpanded, filter ->
            StashesState(
                stashes = stashes.data.orEmpty().filter { it.message.lowercaseContains(filter) },
                isExpanded,
            )
        }.stateIn(StashesState(emptyList(), isExpandedStashes.value))

    val tagsState: StateFlow<TagsState> =
        combine(
            repositoryDataRepository.tags.toUiDataState(),
            isExpandedTags,
            filter,
        ) { tags, isExpanded, filter ->
            TagsState(
                tags.data.orEmpty().filter { tag -> tag.simpleName.lowercaseContains(filter) },
                isExpanded,
            )
        }.stateIn(TagsState(emptyList(), isExpandedTags.value))


    val submodulesState: StateFlow<SubmodulesState> =
        combine(
            repositoryDataRepository.submodules.toUiDataState(),
            isExpandedSubmodules,
            filter
        ) { submodules, isExpanded, filter ->
            SubmodulesState(
                isLoading = submodules.isLoading,
                submodules = submodules.data.orEmpty().filter { it.key.lowercaseContains(filter) }.toList(),
                isExpanded = isExpanded
            )
        }.stateIn(SubmodulesState(isLoading = true, emptyList(), isExpandedSubmodules.value))

    val hasUncommittedChanges = repositoryDataRepository
        .status
        .toUiDataState()
        .map { data ->
            val status = data.data ?: Status()

            status.staged.isNotEmpty() || status.unstaged.isNotEmpty()
        }
        .stateIn(false)

    private val log = repositoryDataRepository.log.toUiDataState()
    private val statusSummary = repositoryDataRepository
        .status
        .toUiDataState()
        .map {
            val status = it.data ?: Status()
            getSummaryFromStatusUseCase(status)
        }

    private val verticalListState = MutableStateFlow(LazyListState(0, 0))
    private val horizontalListState = MutableStateFlow(ScrollState(0))


    val logSearchFilterResults: StateFlow<LogSearch>
        field = MutableStateFlow<LogSearch>(LogSearch.NotSearching)

    val logState = combineLogState(
        log,
        hasUncommittedChanges,
        currentBranch,
        branches = logBranchesByCommitHash,
        tags = tagsByCommitHash,
        stashes = stashesHashes,
        statusSummary,
        logSearchFilterResults,
        verticalListState,
        horizontalListState,
        groupBranchesWithRemotes = appSettings.groupBranchesWithRemotes,
        showAuthor = appSettings.showAuthorInLog,
        showAuthorWithEmail = appSettings.showAuthorWithEmailInLog,
    )
        .stateIn(LogState(true))


    private val statusViewModelExtender = statusViewModelExtenderFactory.create(
        viewModelScope,
        showAsTree,
        diffSelected,
        rebaseInteractiveState,
        onOpenFileInFolder = ::openFileInFolder,
        onDiffSelected = {
            diffSelected.value = it
        },
        onRemoveEntriesFromSelection = { entries, entryType ->
            removeSelectedDiff(entries, entryType)
        },
        onAlternateShowAsTree = ::alternateShowAsTree,
        addCloseableView = ::addCloseableView,
        removeCloseableView = ::removeCloseableView,
    )
    private val commitChangesViewModelExtender = commitChangesViewModelExtenderFactory.create(
        viewModelScope,
        showAsTree,
        selectedItems,
        diffSelected,
        onDiffSelected = {
            diffSelected.value = it
        },
        onAlternateShowAsTree = ::alternateShowAsTree,
        addCloseableView = ::addCloseableView,
        removeCloseableView = ::removeCloseableView,
    )

    val commitChangesState = commitChangesViewModelExtender.commitChangesState

    val statusState = statusViewModelExtender.statusState

    init {
        closeViewFlow.collectLatestInViewModel {
            when (it) {
                CloseableView.SIDE_PANE_SEARCH -> {
                    newFilter("")
                }

                CloseableView.LOG_SEARCH -> {
                    logSearchFilterResults.value = LogSearch.NotSearching
                }

                CloseableView.STAGED_CHANGES_SEARCH -> {
                    statusViewModelExtender.searchFilterToggledStaged(false)
                }

                CloseableView.UNSTAGED_CHANGES_SEARCH -> {
                    statusViewModelExtender.searchFilterToggledUnstaged(false)
                }

                CloseableView.DIFF -> {}

                CloseableView.COMMIT_CHANGES_SEARCH -> commitChangesViewModelExtender.searchFilterToggled(false)
                CloseableView.BLAME -> {}
            }

            requestTabFocusFlow.emit(Unit)
        }

        tabScope.run {
            launch {
                //watchRepositoryChanges(tabState.git)
            }
        }

        diffSelected.collectLatestInViewModel {
            if (it != null && it.entries.count() == 1) {
                minimizeBlame()
            }
        }

        logSearchFilterResults.collectLatestInViewModel {
            when (it) {
                LogSearch.NotSearching -> removeSearchFromCloseableView()
                is LogSearch.SearchResults -> addSearchToCloseableView()
            }
        }
    }

    fun newFilter(newValue: String) {
        filter.value = newValue
    }

    fun addSidePanelSearchToCloseables() = tabScope.launch {
        addCloseableView(CloseableView.SIDE_PANE_SEARCH)
    }

    fun removeSidePanelSearchFromCloseables() = tabScope.launch {
        removeCloseableView(CloseableView.SIDE_PANE_SEARCH)
    }

    fun onExpandBranches() {
        isExpandedBranches.invert()
    }

    fun onExpandRemotes() {
        isExpandedRemotes.invert()
    }

    fun onExpandSubmodules() {
        isExpandedSubmodules.invert()
    }

    fun onExpandStashes() {
        isExpandedStashes.invert()
    }

    fun onExpandTags() {
        isExpandedTags.invert()
    }


    fun onRemoteClicked(remoteClicked: RemoteView) {
        remotesContracted.value = if (remotesContracted.value.contains(remoteClicked.remoteInfo.remote)) {
            remotesContracted.value.toMutableSetAndRemove(remoteClicked.remoteInfo.remote)
        } else {
            remotesContracted.value.toMutableSetAndAdd(remoteClicked.remoteInfo.remote)
        }
    }

    fun selectLocalBranch(
        allBranches: List<Branch>,
        branchToSelect: Branch,
        isShiftPressed: Boolean,
        isCtrlPressed: Boolean,
        isMetaPressed: Boolean,
    ) = viewModelScope.launch {

        val currentlySelectedItem = selectedItems.value

        val currentlySelectedBranches = (currentlySelectedItem as? SelectedItems.Branches.Local)?.data.orEmpty()
        val data = getBranchesToSelect(
            currentlySelectedBranches,
            allBranches,
            branchToSelect,
            isCtrlPressed,
            isShiftPressed,
            isMetaPressed
        )

        selectedItems.value = SelectedItems.Branches.Local(data)
    }

    fun selectRemoteBranch(
        allBranches: List<Branch>,
        branchToSelect: Branch,
        isShiftPressed: Boolean,
        isCtrlPressed: Boolean,
        isMetaPressed: Boolean,
    ) = viewModelScope.launch {

        val currentlySelectedItem = selectedItems.value

        val currentlySelectedBranches =
            (currentlySelectedItem as? SelectedItems.Branches.Remote)?.data.orEmpty()
        val data =
            getBranchesToSelect(
                currentlySelectedBranches,
                allBranches,
                branchToSelect,
                isCtrlPressed,
                isShiftPressed,
                isMetaPressed
            )

        selectedItems.value = SelectedItems.Branches.Remote(data)
    }

    private suspend fun getBranchesToSelect(
        currentlySelectedBranches: Map<String, CommitBasedElement.BranchElement>,
        allBranches: List<Branch>,
        branchToSelect: Branch,
        isCtrlPressed: Boolean,
        isShiftPressed: Boolean,
        isMetaPressed: Boolean
    ): LinkedHashMap<String, CommitBasedElement.BranchElement> {
        val items = currentlySelectedBranches.map { it.value.data }

        val entries = getEntriesToSelect(
            listItems = allBranches,
            selectedItems = items,
            newSelectedItem = branchToSelect,
            isCtrlPressed = isCtrlPressed,
            isShiftPressed = isShiftPressed,
            isMetaPressed = isMetaPressed,
        )

        val data = entries.mapNotNull { branch ->
            val previouslyLoadedCommit = currentlySelectedBranches[branch.name]
            val commit = previouslyLoadedCommit?.commit ?: getCommitFromHashUseCase(branchToSelect.hash).okOrNull()
            ?: return@mapNotNull null

            CommitBasedElement.BranchElement(branch, commit)
        }.associateByTo(LinkedHashMap()) { it.data.name }
        return data
    }

    private fun setMultiselection(items: List<SelectedItems.CommitBasedItems>) {
//        if (items.isEmpty()) {
//            selectedItem.value = SelectedItem.None
//        } else {
//            selectedItem.value = SelectedItem.MultiSelection(items)
//        }
    }

    fun deleteRemote(remoteInfo: RemoteInfo) = deleteRemoteInfoUseCase(remoteInfo)

    fun onFetchRemoteBranches(remote: RemoteView) = fetchRemotesUseCase(remote.remoteInfo.remote)

    fun checkoutTagCommit(tag: Tag) = checkoutCommitUseCase(tag.commitHash)

    fun selectTag(tag: Tag) = viewModelScope.launch {
        val commit = getCommitFromHashUseCase(tag.commitHash).okOrNull()

        if (commit != null) {
            selectedItems.value = SelectedItems.Tags(tag, commit)
        }
    }

    fun onOpenSubmoduleInTab(path: String) = viewModelScope.launch {
        val repositoryPath = getWorktreeUseCase()

        if (repositoryPath is Either.Ok) {
            appViewModel.addNewTabFromPath("${repositoryPath.value}/$path", true)
        }
    }

    fun initializeSubmodule(path: String) = initializeSubmoduleUseCase(path)

    fun syncSubmodule(path: String) = syncSubmoduleUseCase(path)

    fun updateSubmodule(path: String) = updateSubmoduleUseCase(path)

    fun deleteSubmodule(path: String) = deleteSubmoduleUseCase(path)

    fun mergeBranch(branch: Branch) {
        viewModelScope.launch {
            mergeBranchUseCase(
                branch,
                automaticStashDescription = getString(
                    Res.string.merge_automatic_stash_description,
                    branch.simpleNameWithRemote,
                    currentBranch.value.data?.simpleName.orEmpty(),
                ),
            )
        }
    }

    fun deleteLocalBranch(branches: List<Branch>) {
        deleteBranch(branches) { deleteBranchesUseCase(listOf(it)) }
    }

    fun deleteRemoteBranch(branches: List<Branch>) {
        deleteBranch(branches) { deleteRemoteBranchesUseCase(listOf(it)) }
    }

    private fun deleteBranch(branches: List<Branch>, deleteAction: (Branch) -> Unit) {
        val currentBranch = currentBranch.value.data

        val branchesToDelete = branches.mapNotNull { branch ->
            if (branch.name == currentBranch?.name) {
                null
            } else {
                branch
            }
        }

        viewModelScope.launch {
            if (branchesToDelete.count() > 1) {
                navigateToDeleteBranchConfirmation.emit(branchesToDelete)
            } else if (branchesToDelete.count() == 1) {
                val branch = branchesToDelete.first()
                val requestDelete = appSettings.requestDeleteBranch.firstOrNull() ?: return@launch

                when (requestDelete) {
                    RequestDeleteBranch.ALWAYS -> navigateToDeleteBranchConfirmation.emit(listOf(branch))
                    RequestDeleteBranch.UNMERGED -> {
                        val isMerged = isBranchMergedUseCase(branch)

                        if (isMerged is Either.Err) {
                            printError(
                                TAG,
                                "Failed to check if branch has been merged, falling back to requiring confirmation"
                            )
                        }

                        if (isMerged.okOrNull() == true) {
                            deleteAction(branch)
                        } else {
                            navigateToDeleteBranchConfirmation.emit(branchesToDelete)
                        }
                    }

                    RequestDeleteBranch.NEVER -> deleteAction(branch)
                }
            }
        }
    }

    fun checkoutBranch(branch: Branch) = checkoutBranchUseCase(branch)

    fun rebaseBranch(branch: Branch) = rebaseBranchUseCase(branch)


    fun checkoutRemoteBranch(remoteBranch: Branch) = checkoutBranchUseCase(remoteBranch)

    fun applyStash(stash: Commit) = applyStashUseCase(stash)
    fun popStash(stash: Commit) = popStashUseCase(stash)
    fun deleteStash(stash: Commit) = deleteStashUseCase(stash)

    fun pushToRemoteBranch(branch: Branch) = pushBranchUseCase(
        force = false,
        pushTags = false,
        targetRemoteBranch = branch
    )

    fun pull(pullType: PullType) = pullBranch(pullType)

    fun push(force: Boolean, pushTags: Boolean) = pushBranchUseCase(force, pushTags)

    fun fetchAll() = fetchAllUseCase()

    fun stash() = stashChangesUseCase(null)

    fun popStash() = popStashUseCase(null)

    fun openTerminal() {
        openRepositoryInTerminalGitAction()
    }

    fun pullFromRemoteBranch(branch: Branch) {
        pullBranch(PullType.DEFAULT, branch)
    }

    private fun pullBranch(pullType: PullType, remoteBranch: Branch? = null) {
        viewModelScope.launch {
            val currentBranch = currentBranch.value.data?.simpleName.orEmpty()

            val automaticStashDescription = if (remoteBranch != null) {
                getString(
                    Res.string.pull_with_merge_from_specific_branch_automatic_stash_description,
                    remoteBranch.simpleNameWithRemote,
                    currentBranch
                )
            } else {
                getString(Res.string.pull_with_merge_automatic_stash_description, currentBranch)
            }

            pullBranchUseCase(
                pullType,
                remoteBranch,
                automaticStashDescription = automaticStashDescription,
            )
        }
    }

    fun deleteTag(tag: Tag) = deleteTagUseCase(tag)
    fun selectStash(stash: Commit) {
        selectCommit(stash, isStash = true, scrollToItem = true)
    }

    private val _blameState = MutableStateFlow<BlameState>(BlameState.None)
    val blameState: StateFlow<BlameState> = _blameState

    private val _showHistory = MutableStateFlow(false)
    val showHistory: StateFlow<Boolean> = _showHistory

    val authorInfoSimple = repositoryDataRepository
        .author
        .map {
            when (it) {
                is DataState.Loaded -> {
                    val identity = it.data.identityToUse()
                    DataState.Loaded(identity)
                }

                is DataState.Loading -> DataState.Loading
                is DataState.Error -> DataState.Error(it.error)
            }
        }
        .toUiDataState()

    var historyViewModel: HistoryViewModel? = null
        private set

    private var hasGitDirChanged = false


    override fun onClear() {
    }

    private fun refreshRepositoryInfo() {
        refreshDataUseCase(DataToRefresh.ALL)
    }

    fun openDirectoryPicker(): String? {
        val latestDirectoryOpened = lastLoadedTabs.value.lastOrNull()

        return openFilePickerUseCase(PickerType.DIRECTORIES, latestDirectoryOpened)
    }

    val update: StateFlow<Update?> = updatesRepository.hasUpdatesFlow.stateIn(null)

    fun blameFile(filePath: String) {
        viewModelScope.launch {
            _blameState.value = BlameState.Loading(filePath)

            when (val result = blameFileUseCase(filePath)) {
                is Either.Err -> {
                    resetBlameState()
                }

                is Either.Ok -> {
                    _blameState.value = BlameState.Loaded(filePath, result.value)
                }
            }
        }
    }

    fun resetBlameState() {
        _blameState.value = BlameState.None
    }

    fun expandBlame() {
        val blameState = _blameState.value

        if (blameState is BlameState.Loaded && blameState.isMinimized) {
            _blameState.value = blameState.copy(isMinimized = false)
        }
    }

    fun minimizeBlame() {
        val blameState = _blameState.value

        if (blameState is BlameState.Loaded && !blameState.isMinimized) {
            _blameState.value = blameState.copy(isMinimized = true)
        }
    }

    fun fileHistory(filePath: String) {
        historyViewModel = historyViewModelProvider.get()
        historyViewModel?.fileHistory(filePath)
        _showHistory.value = true
    }

    fun closeHistory() {
        _showHistory.value = false
        historyViewModel = null
    }

    fun refreshAll() = tabScope.launch {
        val currentTask = repositoryStateRepository.currentTask
        printLog(TAG, "Manual refresh triggered. Current task: $currentTask")

        if (repositoryStateRepository.currentTask.value == null) {
            refreshRepositoryInfo()
        }
    }

    fun openUrlInBrowser(url: String) {
        openUrlInBrowserUseCase(url)
    }

    var savedSearchFilter: String = ""
    var graphPadding = 0f

    private var lastIndexUsedToLoadData = 0
    private val loadItemsMutex = Mutex()

    val scrollToUncommittedChanges: Flow<SelectedItems.UncommittedChanges> = emptyFlow() /*tabState.taskEvent
        .filterIsInstance<TaskEvent.ScrollToGraphItem>()
        .map { it.selectedItem }
        .filterIsInstance()*/

    val focusCommit: Flow<GraphCommit>
        field = MutableSharedFlow<GraphCommit>()

    fun onAction(action: StatusAction) {
        statusViewModelExtender.onAction(action)
    }

    fun onAction(action: CommitChangesAction) {
        commitChangesViewModelExtender.onAction(action)
    }

    fun onAction(action: LogAction) {
        when (action) {
            is LogAction.ApplyStash -> applyStash(action.commit)
            is LogAction.CheckoutCommit -> checkoutCommit(action.commit)
            is LogAction.CheckoutBranch -> checkoutBranch(action.branch)
            is LogAction.CheckoutRemoteBranch -> checkoutRemoteBranch(action.branch)
            is LogAction.CheckoutTag -> checkoutTag(action.tag)
            is LogAction.CherryPickCommit -> cherryPickCommit(action.commit)
            is LogAction.CommitSelected -> selectCommit(action.commit, action.isStash)
            is LogAction.DeleteBranch -> deleteLocalBranch(listOf(action.branch))
            is LogAction.DeleteRemoteBranch -> deleteRemoteBranch(listOf(action.branch))
            is LogAction.DeleteStash -> deleteStash(action.commit)
            is LogAction.DeleteTag -> deleteTag(action.tag)
            is LogAction.Merge -> mergeBranch(action.branch)
            is LogAction.PopStash -> popStash(action.commit)
            is LogAction.PullFromRemoteBranch -> pullFromRemoteBranch(action.branch)
            is LogAction.PushToRemoteBranch -> pushToRemoteBranch(action.branch)
            is LogAction.Rebase -> rebaseBranch(action.branch)
            is LogAction.RebaseInteractive -> rebaseInteractive(action.commit)
            is LogAction.RevertCommit -> revertCommit(action.commit)
            LogAction.UncommittedChangesSelected -> selectUncommittedChanges()
            LogAction.ShowStatusAmending -> selectUncommittedChanges(forceAmend = true)
            is LogAction.SearchValueChange -> onSearchValueChanged(action.filter)
        }
    }

    private fun checkoutTag(tag: Tag) = checkoutCommitUseCase(tag.commitHash)
    private fun checkoutCommit(commit: Commit) = checkoutCommitUseCase(commit)
    private fun cherryPickCommit(commit: Commit) = cherryPickCommitUseCase(commit)
    private fun revertCommit(commit: Commit) = revertCommitUseCase(commit)

    fun selectUncommittedChanges(forceAmend: Boolean = false) = viewModelScope.launch {
        selectedItems.value = SelectedItems.UncommittedChanges

        val searchValue = logSearchFilterResults.value
        if (searchValue is LogSearch.SearchResults) {
            val lastIndexSelected = getLastIndexSelected()

            logSearchFilterResults.value = searchValue.copy(index = lastIndexSelected)
        }

        if (forceAmend) {
            statusViewModelExtender.amend(true)
        }
    }

    private fun getLastIndexSelected(): Int {
        val logSearchFilterResultsValue = logSearchFilterResults.value

        return if (logSearchFilterResultsValue is LogSearch.SearchResults) {
            logSearchFilterResultsValue.index
        } else
            NONE_MATCHING_INDEX
    }

    fun selectCommit(commit: Commit, isStash: Boolean, scrollToItem: Boolean = false) = viewModelScope.launch {
        selectedItems.value = SelectedItems.Commits(commit, isStash = isStash, scrollToItem = scrollToItem)

        val searchValue = logSearchFilterResults.value
        if (searchValue is LogSearch.SearchResults) {
            var index = searchValue.commits.indexOfFirst { it.hash == commit.hash }

            if (index == -1)
                index = getLastIndexSelected()
            else
                index += 1  // +1 because UI count starts at 1

            logSearchFilterResults.value = searchValue.copy(index = index)
        }
    }

    fun onSearchValueChanged(searchTerm: String) = viewModelScope.launch {
        val logStatusValue = logState.value

        savedSearchFilter = searchTerm

        if (searchTerm.isNotBlank()) {
            val lowercaseValue = searchTerm.lowercase()
            val plotCommitList = logStatusValue.commitList

            val matchingCommits = plotCommitList.commits.filter {
                it.value.message.lowercase().contains(lowercaseValue) ||
                        it.value.author.name.orEmpty().lowercase().contains(lowercaseValue) ||
                        it.value.committer.name.orEmpty().lowercase().contains(lowercaseValue) ||
                        it.value.hash.lowercase().contains(lowercaseValue)
            }

            var startingUiIndex = NONE_MATCHING_INDEX

            if (matchingCommits.isNotEmpty()) {
                focusCommit.emit(matchingCommits.entries.first().value)
                startingUiIndex = FIRST_INDEX
            }

            // TODO Instead of casting commits to list, use LinkedHashMap everywhere
            logSearchFilterResults.value = LogSearch.SearchResults(matchingCommits.values.toList(), startingUiIndex)
        } else {
            logSearchFilterResults.value = LogSearch.SearchResults(emptyList(), NONE_MATCHING_INDEX)
        }
    }

    suspend fun selectPreviousFilterCommit() {
        val logSearchFilterResultsValue = logSearchFilterResults.value

        if (logSearchFilterResultsValue !is LogSearch.SearchResults) {
            return
        }

        val index = logSearchFilterResultsValue.index
        val commits = logSearchFilterResultsValue.commits

        if (index == NONE_MATCHING_INDEX || index == FIRST_INDEX)
            return

        val newIndex = index - 1
        val newCommitToSelect = commits[newIndex - 1]

        logSearchFilterResults.value = logSearchFilterResultsValue.copy(index = newIndex)
        focusCommit.emit(newCommitToSelect)
    }

    suspend fun selectNextFilterCommit() {
        val logSearchFilterResultsValue = logSearchFilterResults.value

        if (logSearchFilterResultsValue !is LogSearch.SearchResults) {
            return
        }

        val index = logSearchFilterResultsValue.index
        val commits = logSearchFilterResultsValue.commits
        val totalCount = logSearchFilterResultsValue.totalCount

        if (index == NONE_MATCHING_INDEX || index == totalCount)
            return

        val newIndex = index + 1
        // Use index instead of newIndex because Kotlin arrays start at 0 while the UI count starts at 1
        val newCommitToSelect = commits[index]

        logSearchFilterResults.value = logSearchFilterResultsValue.copy(index = newIndex)
        focusCommit.emit(newCommitToSelect)
    }

    fun closeSearch() {
        logSearchFilterResults.value = LogSearch.NotSearching
    }

    fun addSearchToCloseableView() = tabScope.launch {
        addCloseableView(CloseableView.LOG_SEARCH)
    }

    private fun removeSearchFromCloseableView() = tabScope.launch {
        removeCloseableView(CloseableView.LOG_SEARCH)
    }

    private fun rebaseInteractive(commit: Commit) {
        diffSelected.value = null
        startRebaseInteractiveUseCase(commit)
    }

    fun loadMoreLogItems(firstVisibleItemIndex: Int) = viewModelScope.launch {
        val logState = this@RepositoryOpenViewModel.logState.value

        val numberOfCommitsDisplayed = logState
            .commitList
            .count()

        if (
            loadItemsMutex.isLocked ||
            lastIndexUsedToLoadData in firstVisibleItemIndex..numberOfCommitsDisplayed // TODO what happens if the number of commits has been somehow reduced?
        ) {
            return@launch
        }
        loadItemsMutex.withLock {
            lastIndexUsedToLoadData = firstVisibleItemIndex

            if (logState.isLoading)
                return@launch

            increaseLogCountUseCase(numberOfCommitsDisplayed + INCREMENTAL_COMMITS_LOAD)
        }
    }

    private fun alternateShowAsTree() = tabScope.launch {
        appSettings.setConfiguration(GlobalConfig.ShowChangesAsTree(!appSettings.showChangesAsTree.first()))
    }

    private val refreshDiffFlow = repositoryStateRepository
        .completedTasks
        .map { tasks ->
            tasks.filter { task ->
                task is CompletedTask.Success && (
                        task.taskType is TaskType.StageFile ||
                                task.taskType is TaskType.DoCommit ||
                                task.taskType is TaskType.StageAllFiles ||
                                task.taskType is TaskType.StageHunk ||
                                task.taskType is TaskType.StageLine ||
                                task.taskType is TaskType.StageDir ||
                                task.taskType is TaskType.UnstageAllFiles ||
                                task.taskType is TaskType.UnstageFile ||
                                task.taskType is TaskType.UnstageHunk ||
                                task.taskType is TaskType.UnstageDir ||
                                task.taskType is TaskType.UnstageLine
                        )
            }
        }
        .distinctUntilChanged()

    val diffTypeFlow = settings.diffTextViewType
    val isDisplayFullFile = settings.diffDisplayFullFile

    val diffRefreshTrigger = repositoryStateRepository
        .refreshTriggered
        .filter { it.contains(DataToRefresh.ALL) || it.contains(DataToRefresh.STATUS) }
        .onStart { emit(emptyList()) }

    val diffResult: StateFlow<ViewDiffResult?> = combine(
        diffSelected,
        refreshDiffFlow,
        diffTypeFlow,
        isDisplayFullFile,
        diffRefreshTrigger,
    ) { diffSelected, _, diffType, isDisplayFullFile, _ ->
        if (diffSelected?.entries?.count() == 1) {
            val diff = loadDiff(diffSelected.entries.first(), diffType, isDisplayFullFile)

            if (diff is ViewDiffResult.Loaded) {
                addCloseableView(CloseableView.DIFF)
            }

            diff
        } else {
            ViewDiffResult.DiffNotFound(null)
        }
    }.stateIn(initialValue = null as ViewDiffResult?)

    val isRepositoryInSafeState = repositoryState
        .map { it == RepositoryState.SAFE }

    private var diffJob: Job? = null

    val diffLazyListState =
        diffSelected.map {
            LazyListState(
                0,
                0
            )
        }.mutableStateIn(
            viewModelScope,
            initialValue = LazyListState(
                0,
                0
            )
        )

    private suspend fun loadDiff(
        diffType: DiffType,
        diffTextType: DiffTextViewType,
        isDisplayFullFile: Boolean
    ): ViewDiffResult {
        return getDiffUseCase(diffType, diffTextType, isDisplayFullFile)
    }

    fun stageHunk(diffEntry: DiffEntry, hunk: Hunk) = stageHunkUseCase(diffEntry, hunk)

    fun resetHunk(diffEntry: DiffEntry, hunk: Hunk) = resetHunkUseCase(diffEntry, hunk)

    fun unstageHunk(diffEntry: DiffEntry, hunk: Hunk) = unstageHunkUseCase(diffEntry, hunk)

    fun stageFile(statusEntry: StatusEntry) = statusStageUseCase(statusEntry)

    fun unstageFile(statusEntry: StatusEntry) = statusUnstageUseCase(statusEntry)

    fun cancelDiffRunningJobs() {
        diffJob?.cancel()
    }

    fun changeTextDiffType(newDiffType: DiffTextViewType) = tabScope.launch {
        settings.setConfiguration(GlobalConfig.DiffTextViewType(newDiffType))
    }

    fun changeDisplayFullFile(isDisplayFullFile: Boolean) = tabScope.launch {
        settings.setConfiguration(GlobalConfig.DiffDisplayFullFile(isDisplayFullFile))
    }

    fun stageHunkLine(entry: DiffEntry, hunk: Hunk, line: Line) = stageHunkLineUseCase(entry, hunk, line)

    fun unstageHunkLine(entry: DiffEntry, hunk: Hunk, line: Line) = unstageHunkLineUseCase(entry, hunk, line)

    fun openFileWithExternalApp(path: String) {
        openFileInExternalAppUseCase(path)
    }

    fun discardHunkLine(entry: DiffEntry, hunk: Hunk, line: Line) = discardHunkLineUseCase(entry, hunk, line)

    fun clearDiff() {
        val diff = when (val state = diffResult.value) {
            is ViewDiffResult.DiffNotFound -> state.diffType
            is ViewDiffResult.Loaded -> state.diffType
            is ViewDiffResult.Loading -> state.diffType
            else -> null
        }

        if (diff != null) {
            when (diff) {
                is DiffType.CommitDiff -> removeSelectedDiff(setOf(diff))
                is DiffType.UncommittedDiff -> removeSelectedDiff(
                    setOf(diff),
                    diff.entryType,
                )
            }
        }
    }

    var rewordSteps = ArrayDeque<RebaseLine>()

    fun removeSelectedDiff(selectedToRemove: Set<DiffType.CommitDiff>) {
        val diffSelected = diffSelected.value

        if (diffSelected is DiffSelected.CommitedChanges) {
            val newDiffSelected = diffSelected.copy(items = diffSelected.items - selectedToRemove)

            updateDiffEntries(newDiffSelected)
        }
    }

    fun removeSelectedDiff(selectedToRemove: Set<DiffType.UncommittedDiff>, entryType: EntryType) {
        val diffSelected = diffSelected.value

        if (diffSelected is DiffSelected.UncommittedChanges && diffSelected.entryType == entryType) {
            val newDiffSelected = diffSelected.copy(items = diffSelected.items - selectedToRemove)
            updateDiffEntries(newDiffSelected)
        }
    }

    private fun updateDiffEntries(
        newDiffSelected: DiffSelected
    ) {
        diffSelected.value = if (newDiffSelected.entries.isEmpty()) {
            null
        } else {
            newDiffSelected
        }
    }

    private fun isSameRebase(rebaseLines: List<RebaseLine>, state: RebaseInteractiveState): Boolean {
        if (state is RebaseInteractiveState.AwaitingInteraction) {
            val stepsList = state.data

            if (rebaseLines.count() != stepsList.count()) {
                return false
            }

            return rebaseLines.map { it.commit } == stepsList.map { it.commit }
        }

        return false
    }

    fun continueRebaseInteractive() {
        val rebaseState = this.rebaseInteractiveState.value

        val interactiveHandlerContinue = object : InteractiveHandler {
            override fun prepareSteps(steps: MutableList<RebaseTodoLine>) {
                if (rebaseState !is RebaseInteractiveState.AwaitingInteraction) {
                    throw Exception("prepareSteps called when rebaseState is not Loaded") // Should never happen, just in case
                }

                val newSteps = rebaseState.data.toMutableList()
                rewordSteps = ArrayDeque(newSteps.filter { it.action == RebaseLine.Action.REWORD })

                val newRebaseTodoLines = newSteps
                    .filter { it.action != RebaseLine.Action.DROP } // Remove dropped lines
                    .map {
                        RebaseTodoLine(
                            when (it.action) {
                                RebaseLine.Action.PICK -> RebaseTodoLine.Action.PICK
                                RebaseLine.Action.REWORD -> RebaseTodoLine.Action.REWORD
                                RebaseLine.Action.SQUASH -> RebaseTodoLine.Action.SQUASH
                                RebaseLine.Action.FIXUP -> RebaseTodoLine.Action.FIXUP
                                RebaseLine.Action.EDIT -> RebaseTodoLine.Action.EDIT
                                RebaseLine.Action.COMMENT -> RebaseTodoLine.Action.COMMENT
                                else -> throw IllegalStateException("Illegal action ${it.action}")
                            },
                            AbbreviatedObjectId.fromString(it.commit),
                            it.shortMessage,
                        )
                    }

                steps.clear()
                steps.addAll(newRebaseTodoLines)
            }

            override fun modifyCommitMessage(commit: String): String {
                // This can be called when there aren't any reword steps if squash is used.
                val step = rewordSteps.removeFirstOrNull() ?: return commit

                val rebaseState = rebaseInteractiveState.value
                if (rebaseState !is RebaseInteractiveState.AwaitingInteraction) {
                    throw Exception("modifyCommitMessage called when rebaseState is not Loaded") // Should never happen, just in case
                }

                return rebaseState
                    .data
                    .firstOrNull { it.commit == step.commit }
                    ?.let { line ->
                        line.modifiedMessage ?: line.fullMessage
                    }
                    ?: throw InvalidMessageException("Message for commit $commit is unexpectedly null")
            }
        }

        resumeRebaseInteractiveUseCase(interactiveHandlerContinue)
    }

    fun onCommitMessageChanged(rebaseLine: RebaseLine, newMessage: String) {
        val rebaseState = this.rebaseInteractiveState.value

        if (rebaseState !is RebaseInteractiveState.AwaitingInteraction)
            return


        val rebaseLines = rebaseState.data.toMutableList()
        val currentValueIndex = rebaseLines.indexOf(rebaseLine)

        rebaseLines[currentValueIndex] = rebaseLine.copy(modifiedMessage = newMessage)

        this.rebaseInteractiveState.value = rebaseState.copy(data = rebaseLines)
    }

    fun onCommitActionChanged(commit: String, rebaseAction: RebaseLine.Action) {
        val rebaseState = rebaseInteractiveState.value

        if (rebaseState !is RebaseInteractiveState.AwaitingInteraction)
            return

        val newStepsList =
            rebaseState.data.toMutableList() // Change the list reference to update the flow with .toList()

        val stepIndex = newStepsList.indexOfFirst {
            it.commit == commit
        }

        if (stepIndex >= 0) {
            val step = newStepsList[stepIndex]
            newStepsList[stepIndex] = step.copy(action = rebaseAction)

            this.rebaseInteractiveState.value = rebaseState.copy(data = newStepsList)
        }
    }

    fun cancel() {
        abortRebaseUseCase()
    }

    fun selectLine(line: RebaseLine) = viewModelScope.launch {
        val fullCommit = getCommitFromRebaseLineUseCase(line.commit, line.fullMessage).okOrNull()

        if (fullCommit != null) {
            selectedItems.value = SelectedItems.Commits(fullCommit, isStash = false, scrollToItem = false)
        }
    }

    fun moveCommit(from: Int, to: Int) {
        val state = rebaseInteractiveState.value

        if (state is RebaseInteractiveState.AwaitingInteraction) {

            val newStepsList = state.data.toMutableList().apply {
                add(to, removeAt(from))
            }

            this.rebaseInteractiveState.value = state.copy(data = newStepsList)
        }
    }


    fun openFileInFolder(folderPath: String?) = viewModelScope.launch {
        if (folderPath != null) {
            val worktreeDir = getWorktreeUseCase().okOrNull() ?: return@launch
            val file = File(worktreeDir + File.separator + folderPath)
            file.openFileInFolder()
        }
    }

    fun lastSelectedItemScrolled(selectedItems: SelectedItems) {
        lastScrolledSelectedItemsInLog.value = selectedItems
    }
}


sealed interface BlameState {
    data class Loading(val filePath: String) : BlameState

    data class Loaded(val filePath: String, val blameResult: BlameResult, val isMinimized: Boolean = false) : BlameState

    data object None : BlameState
}


fun <T> Flow<T>.mutableStateIn(scope: CoroutineScope, initialValue: T): MutableStateFlow<T> {
    val state = MutableStateFlow(initialValue)
    scope.launch {
        this@mutableStateIn.collect {
            state.value = it
        }
    }

    return state
}