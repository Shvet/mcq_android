package com.onegoal.mcq.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onegoal.mcq.data.McqRepository
import com.onegoal.mcq.model.ContentItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ListUiState {
    data object Loading : ListUiState
    data class Loaded(val items: List<ContentItem>) : ListUiState
    data object Error : ListUiState
}

/** Loads the home list (parent == null) or the children of a folder row. */
class ContentListViewModel(
    private val repository: McqRepository,
    private val parent: ContentItem?,
) : ViewModel() {

    private val _state = MutableStateFlow<ListUiState>(ListUiState.Loading)
    val state: StateFlow<ListUiState> = _state.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = ListUiState.Loading
        viewModelScope.launch { fetch() }
    }

    /** Pull to refresh: keeps the current list on screen while it reloads. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            fetch(keepOnError = true)
            _refreshing.value = false
        }
    }

    private suspend fun fetch(keepOnError: Boolean = false) {
        runCatching {
            if (parent == null) repository.homeItems() else repository.children(parent)
        }.fold(
            onSuccess = { _state.value = ListUiState.Loaded(it) },
            onFailure = { if (!keepOnError || _state.value !is ListUiState.Loaded) _state.value = ListUiState.Error },
        )
    }
}
