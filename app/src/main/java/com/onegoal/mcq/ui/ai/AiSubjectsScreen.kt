package com.onegoal.mcq.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onegoal.mcq.R
import com.onegoal.mcq.data.ai.AiError
import com.onegoal.mcq.data.ai.AiRepository
import com.onegoal.mcq.data.ai.AiResult
import com.onegoal.mcq.data.ai.AiSubjectDto
import com.onegoal.mcq.data.ai.AuthUserDto
import com.onegoal.mcq.data.ai.BalanceDto
import com.onegoal.mcq.model.AppConfig
import com.onegoal.mcq.ui.components.BannerAd
import com.onegoal.mcq.ui.components.BannerSize
import com.onegoal.mcq.ui.components.McqTopBar
import com.onegoal.mcq.ui.components.MessageState
import com.onegoal.mcq.ui.components.OverflowAction
import com.onegoal.mcq.ui.components.PullRefresh
import com.onegoal.mcq.ui.theme.McqColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AiSubjectsUiState {
    data object Loading : AiSubjectsUiState
    data class Loaded(val subjects: List<AiSubjectDto>) : AiSubjectsUiState
    data class Error(val error: AiError) : AiSubjectsUiState
}

/** Subjects from admin, plus the signed-in user's free questions and credits. */
class AiSubjectsViewModel(private val repository: AiRepository) : ViewModel() {
    val user: StateFlow<AuthUserDto?> = repository.user

    private val _state = MutableStateFlow<AiSubjectsUiState>(AiSubjectsUiState.Loading)
    val state: StateFlow<AiSubjectsUiState> = _state.asStateFlow()

    private val _balance = MutableStateFlow<BalanceDto?>(null)
    val balance: StateFlow<BalanceDto?> = _balance.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = AiSubjectsUiState.Loading
        viewModelScope.launch {
            _state.value = when (val result = repository.subjects()) {
                is AiResult.Ok -> AiSubjectsUiState.Loaded(result.value)
                is AiResult.Failed -> AiSubjectsUiState.Error(result.error)
            }
        }
        refreshBalance()
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pull to refresh: reloads subjects and balance, keeping the current list on screen. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        refreshBalance()
        viewModelScope.launch {
            when (val result = repository.subjects()) {
                is AiResult.Ok -> _state.value = AiSubjectsUiState.Loaded(result.value)
                is AiResult.Failed -> if (_state.value !is AiSubjectsUiState.Loaded) _state.value = AiSubjectsUiState.Error(result.error)
            }
            _refreshing.value = false
        }
    }

    fun refreshBalance() {
        if (user.value == null) {
            _balance.value = null
            return
        }
        viewModelScope.launch {
            (repository.balance() as? AiResult.Ok)?.let { _balance.value = it.value }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            repository.logout()
            _balance.value = null
        }
    }
}

@Composable
fun AiSubjectsScreen(
    viewModel: AiSubjectsViewModel,
    config: AppConfig,
    onBack: () -> Unit,
    onOpenSubject: (AiSubjectDto) -> Unit,
    onSignIn: () -> Unit,
    onBuyCredits: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()
    val balance by viewModel.balance.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()

    // Back from asking, buying or signing in: show the new balance.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshBalance()
        onPauseOrDispose {}
    }
    LaunchedEffect(user?.id) { viewModel.refreshBalance() }

    Scaffold(
        topBar = {
            McqTopBar(
                title = stringResource(R.string.ai_title),
                onNavigation = onBack,
                showBack = true,
                overflow = if (user != null) listOf(OverflowAction(context.getString(R.string.ai_sign_out), viewModel::signOut)) else emptyList(),
            )
        },
        containerColor = McqColors.QuizBackground,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PullRefresh(isRefreshing = refreshing, onRefresh = viewModel::refresh, modifier = Modifier.weight(1f)) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "account") {
                        AccountCard(user = user, balance = balance, onSignIn = onSignIn, onBuyCredits = onBuyCredits)
                    }
                    item(key = "title") {
                        Text(
                            stringResource(R.string.ai_pick_subject),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    when (val current = state) {
                        AiSubjectsUiState.Loading -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                        is AiSubjectsUiState.Error -> item(key = "error") {
                            MessageState(aiErrorText(current.error), onRetry = viewModel::load)
                        }
                        is AiSubjectsUiState.Loaded -> if (current.subjects.isEmpty()) {
                            item(key = "empty") { MessageState(stringResource(R.string.ai_no_subjects)) }
                        } else {
                            items(current.subjects, key = { it.id }) { subject ->
                                SubjectRow(subject) { if (user != null) onOpenSubject(subject) else onSignIn() }
                            }
                        }
                    }
                }
            }
            BannerAd(enabled = config.adsEnabled, adUnitId = config.bannerAdUnitId, size = BannerSize.Banner)
        }
    }
}

@Composable
private fun AccountCard(user: AuthUserDto?, balance: BalanceDto?, onSignIn: () -> Unit, onBuyCredits: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (user == null) {
                Text(stringResource(R.string.ai_sign_in_prompt), fontSize = 15.sp)
                Button(onClick = onSignIn, modifier = Modifier.padding(top = 10.dp)) { Text(stringResource(R.string.ai_sign_in)) }
            } else {
                Text(user.name ?: user.email.orEmpty(), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    if (balance != null) BalancePills(balance, Modifier.weight(1f)) else Box(Modifier.weight(1f))
                    OutlinedButton(onClick = onBuyCredits) { Text(stringResource(R.string.ai_buy_credits)) }
                }
            }
        }
    }
}

@Composable
private fun SubjectRow(subject: AiSubjectDto, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3E5F5)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color(0xFF8E24AA))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(subject.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                subject.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(top = 2.dp))
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF9CA3AF))
        }
    }
}
