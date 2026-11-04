package com.jetpackduba.gitnuro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jetpackduba.gitnuro.di.TabComponent
import com.jetpackduba.gitnuro.domain.models.RepositorySelectionState
import com.jetpackduba.gitnuro.domain.repositories.GlobalSettingsRepository
import com.jetpackduba.gitnuro.domain.repositories.TabsOpenRepository
import com.jetpackduba.gitnuro.domain.usecases.CleanRepositoriesResourcesUseCase
import com.jetpackduba.gitnuro.ui.components.TabInformation
import com.jetpackduba.gitnuro.viewmodels.RepositoryTabViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppViewModel @Inject constructor(
    private val tabsOpenRepository: TabsOpenRepository,
    private val tabComponentFactory: TabComponent.Factory,
    private val cleanRepositoriesResourcesUseCase: CleanRepositoriesResourcesUseCase,
) : ViewModel() {
    val tabs: StateFlow<List<TabInformation<RepositoryTabViewModel>>>
        field = MutableStateFlow<List<TabInformation<RepositoryTabViewModel>>>(emptyList())

    val currentTab: StateFlow<TabInformation<RepositoryTabViewModel>?>
        field = MutableStateFlow<TabInformation<RepositoryTabViewModel>?>(null)

    suspend fun loadPersistedTabs() {
        val repositoriesSaved = tabsOpenRepository.openTabs.firstOrNull().orEmpty()
        val repositoriesList = repositoriesSaved.map { path ->
            newAppTab2(
                path = path,
            )
        }

        tabs.value = repositoriesList.ifEmpty { listOf(newAppTab2()) }

        val latestSelectedTabIndex = tabsOpenRepository.selectedTabIndex.firstOrNull() ?: -1

        currentTab.value = when (latestSelectedTabIndex < 0) {
            true -> tabs.value.first()
            false -> tabs.value.getOrNull(latestSelectedTabIndex) ?: tabs.value.first()
        }
    }

    suspend fun addNewTabFromPath(path: String, selectTab: Boolean, tabToBeReplacedPath: RepositoryTabViewModel? = null) {
        val tabToBeReplaced = tabs
            .value
            .firstOrNull {
                it.data == tabToBeReplacedPath
            }

        val newTab = newAppTab2(
            path = path,
        )

        tabs.update {
            val newTabsList = it.toMutableList()

            if (tabToBeReplaced != null) {
                val index = newTabsList.indexOf(tabToBeReplaced)
                newTabsList[index] = newTab
            } else {
                newTabsList.add(newTab)
            }

            newTabsList
        }

        if (selectTab) {
            currentTab.value = newTab
        }

        if (tabToBeReplaced != null) {
            tabToBeReplaced.data.dispose()
            val remainingTabs = tabs.value.mapNotNull {
                if (it.data.isLoaded) {
                    it.data.repositoryPath.value
                } else {
                    null
                }
            }
            cleanRepositoriesResourcesUseCase(remainingTabs)
        }

        updatePersistedTabs()
    }

    fun selectTab(tab: TabInformation<RepositoryTabViewModel>) {
        currentTab.value = tab

        viewModelScope.launch {
            updatePersistedTabs()
        }
    }

    fun closeTab(tab: TabInformation<RepositoryTabViewModel>) = viewModelScope.launch {
        val tabsList = tabs.value.toMutableList()
        var newCurrentTab: TabInformation<RepositoryTabViewModel>? = null
        tab.data.dispose()

        if (currentTab.value == tab) {
            val index = tabsList.indexOf(tab)

            if (tabsList.count() == 1) {
                newCurrentTab = newAppTab2()
            } else if (index > 0) {
                newCurrentTab = tabsList[index - 1]
            } else if (index == 0) {
                newCurrentTab = tabsList[1]
            }
        }

        tabsList.remove(tab)

        if (newCurrentTab != null) {
            if (!tabsList.contains(newCurrentTab)) {
                tabsList.add(newCurrentTab)
            }

            tabs.value = tabsList
            currentTab.value = newCurrentTab
        } else {
            tabs.value = tabsList
        }

        val remainingTabs = tabsList.mapNotNull {
            if (it.data.isLoaded) {
                it.data.repositoryPath.value
            } else {
                null
            }
        }

        cleanRepositoriesResourcesUseCase(remainingTabs)

        updatePersistedTabs()
        System.gc()
    }

    suspend fun updatePersistedTabs() {
        val tabsToPersist = tabs
            .value
            .mapNotNull {
                when (val selectionState = it.data.repositorySelectionState.value) {
                    RepositorySelectionState.None -> null
                    is RepositorySelectionState.Open -> it to selectionState.path
                    is RepositorySelectionState.Opening -> it to selectionState.path
                    RepositorySelectionState.Unknown -> {
                        val path = it.data.repositoryPath.value ?: return@mapNotNull null
                        it to path
                    }
                }
            }

        val paths = tabsToPersist.map { it.second }
        tabsOpenRepository.updateOpenTabs(paths)
        tabsOpenRepository.updateSelectedTabIndex(tabsToPersist.indexOfFirst { it.first == currentTab.value })
    }

    fun addNewEmptyTab() {
        val newTab = newAppTab2()

        tabs.update {
            it.toMutableList().apply {
                add(newTab)
            }
        }

        currentTab.value = newTab
    }

    private fun newAppTab2(path: String? = null): TabInformation<RepositoryTabViewModel> {
        val tabComponent: TabComponent = tabComponentFactory.create()
        val viewModel = tabComponent
            .repositoryTabViewModelFactory()
            .create(path)

        return TabInformation(viewModel)
    }

    fun onMoveTab(fromIndex: Int, toIndex: Int) = viewModelScope.launch {
        tabs.update {
            it.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
        }

        updatePersistedTabs()
    }
}
