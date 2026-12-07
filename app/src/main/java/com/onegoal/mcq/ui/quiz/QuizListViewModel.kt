package com.onegoal.mcq.ui.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onegoal.mcq.data.McqRepository
import com.onegoal.mcq.model.QuizNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface QuizListUiState {
    data object Loading : QuizListUiState
    data class Loaded(val items: List<QuizNode>) : QuizListUiState
    data object Error : QuizListUiState
}

/** Loads the MCQ tab's top level (parent == null) or the children of an MCQ folder. */
class QuizListViewModel(
    private val repository: McqRepository,
    private val parent: QuizNode?,
) : ViewModel() {

    private val _state = MutableStateFlow<QuizListUiState>(QuizListUiState.Loading)
    val state: StateFlow<QuizListUiState> = _state.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = QuizListUiState.Loading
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
            if (parent == null) repository.quizHome() else repository.quizChildren(parent)
        }.fold(
            onSuccess = { _state.value = QuizListUiState.Loaded(it) },
            onFailure = { if (!keepOnError || _state.value !is QuizListUiState.Loaded) _state.value = QuizListUiState.Error },
        )
    }
}
