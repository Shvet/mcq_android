package com.onegoal.mcq.ui.ai

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.onegoal.mcq.R
import com.onegoal.mcq.billing.PlayBilling
import com.onegoal.mcq.billing.PurchaseEvent
import com.onegoal.mcq.data.ai.AiError
import com.onegoal.mcq.data.ai.AiRepository
import com.onegoal.mcq.data.ai.AiResult
import com.onegoal.mcq.data.ai.BalanceDto
import com.onegoal.mcq.data.ai.CreditPackageDto
import com.onegoal.mcq.ui.components.McqTopBar
import com.onegoal.mcq.ui.components.MessageState
import com.onegoal.mcq.ui.components.PullRefresh
import com.onegoal.mcq.ui.components.ScrollableCenter
import com.onegoal.mcq.ui.theme.McqColors
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A credit pack from admin together with Google Play's details (localized title and price). */
data class CreditPack(val pack: CreditPackageDto, val details: ProductDetails) {
    val price: String? get() = details.oneTimePurchaseOfferDetails?.formattedPrice
}

data class BuyCreditsUiState(
    val loading: Boolean = true,
    val packs: List<CreditPack> = emptyList(),
    val error: AiError? = null,
    val playUnavailable: Boolean = false,
    val processing: Boolean = false,
    val balance: BalanceDto? = null,
    val refreshing: Boolean = false,
)

/** Something to tell the user once, as a snackbar. */
sealed interface CreditsMessage {
    data class Added(val credits: Int) : CreditsMessage
    data object Canceled : CreditsMessage
    data class Failed(val code: Int) : CreditsMessage
    data object Pending : CreditsMessage
    data object VerifyFailed : CreditsMessage
    data object AlreadyOwned : CreditsMessage
    data class Error(val error: AiError) : CreditsMessage
}

/**
 * Buys credit packs with Google Play Billing. The product ids come from admin at runtime; every
 * purchase is sent to the backend, which verifies it with Google, adds credits and consumes it.
 * Purchases that were paid but not yet confirmed (app closed, no network) are retried on open.
 */
class BuyCreditsViewModel(
    private val repository: AiRepository,
    private val billing: PlayBilling,
) : ViewModel() {
    private val _state = MutableStateFlow(BuyCreditsUiState())
    val state: StateFlow<BuyCreditsUiState> = _state.asStateFlow()

    private val _messages = Channel<CreditsMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            billing.events.collect { event ->
                when (event) {
                    is PurchaseEvent.Purchased -> event.purchases.forEach { handle(it) }
                    PurchaseEvent.Canceled -> _messages.send(CreditsMessage.Canceled)
                    is PurchaseEvent.Failed -> _messages.send(CreditsMessage.Failed(event.code))
                }
            }
        }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null, playUnavailable = false) }
        viewModelScope.launch { fetch() }
    }

    /** Pull to refresh: reloads packs and balance with the current list still on screen. */
    fun refresh() {
        if (_state.value.refreshing || _state.value.loading) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            fetch()
            _state.update { it.copy(refreshing = false) }
        }
    }

    private suspend fun fetch() {
        refreshBalance()
        when (val result = repository.creditPackages()) {
            is AiResult.Failed -> _state.update { it.copy(loading = false, error = result.error) }
            is AiResult.Ok -> {
                val packs = result.value
                val details = billing.productDetails(packs.map { it.productId }).associateBy { it.productId }
                val playUnavailable = packs.isNotEmpty() && details.isEmpty() && !billing.connect()
                _state.update {
                    it.copy(
                        loading = false,
                        error = null,
                        packs = packs.mapNotNull { pack -> details[pack.productId]?.let { d -> CreditPack(pack, d) } },
                        playUnavailable = playUnavailable,
                    )
                }
                recoverUnconsumed()
            }
        }
    }

    fun buy(activity: Activity, pack: CreditPack) {
        val userId = repository.user.value?.id ?: run {
            viewModelScope.launch { _messages.send(CreditsMessage.Error(AiError.NeedsLogin)) }
            return
        }
        val result = billing.launch(activity, pack.details, userId.toString())
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> Unit // the outcome arrives on billing.events
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> viewModelScope.launch {
                _messages.send(CreditsMessage.AlreadyOwned)
                recoverUnconsumed()
            }
            else -> viewModelScope.launch { _messages.send(CreditsMessage.Failed(result.responseCode)) }
        }
    }

    private suspend fun recoverUnconsumed() {
        billing.unconsumedPurchases()
            .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            .forEach { handle(it, quiet = true) }
    }

    private suspend fun handle(purchase: Purchase, quiet: Boolean = false) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            if (!quiet) _messages.send(CreditsMessage.Pending)
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val productId = purchase.products.firstOrNull() ?: return

        _state.update { it.copy(processing = true) }
        val result = repository.verifyPurchase(productId, purchase.purchaseToken)
        _state.update { it.copy(processing = false) }

        when (result) {
            is AiResult.Ok -> {
                val body = result.value
                when {
                    body.status -> {
                        // The server consumes the purchase; if Google refused that, consume it here.
                        if (!body.consumed) billing.consume(purchase.purchaseToken)
                        body.balance?.let { b -> _state.update { it.copy(balance = b) } }
                        _messages.send(CreditsMessage.Added(body.credits ?: 0))
                    }
                    body.code == "pending" -> if (!quiet) _messages.send(CreditsMessage.Pending)
                    else -> _messages.send(CreditsMessage.Error(AiError.Message(body.message)))
                }
            }
            is AiResult.Failed -> _messages.send(
                when (result.error) {
                    AiError.NeedsLogin -> CreditsMessage.Error(AiError.NeedsLogin)
                    is AiError.Message -> CreditsMessage.Error(result.error)
                    else -> CreditsMessage.VerifyFailed
                },
            )
        }
    }

    private suspend fun refreshBalance() {
        (repository.balance() as? AiResult.Ok)?.let { b -> _state.update { it.copy(balance = b.value) } }
    }
}

@Composable
fun BuyCreditsScreen(viewModel: BuyCreditsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                is CreditsMessage.Added -> if (message.credits > 0) {
                    context.getString(R.string.credits_added, message.credits)
                } else {
                    context.getString(R.string.credits_processing)
                }
                CreditsMessage.Canceled -> context.getString(R.string.credits_canceled)
                is CreditsMessage.Failed -> context.getString(R.string.credits_failed, message.code)
                CreditsMessage.Pending -> context.getString(R.string.credits_pending)
                CreditsMessage.VerifyFailed -> context.getString(R.string.credits_verify_failed)
                CreditsMessage.AlreadyOwned -> context.getString(R.string.credits_already_owned)
                is CreditsMessage.Error -> when (val e = message.error) {
                    AiError.Network -> context.getString(R.string.ai_error_network)
                    AiError.NeedsLogin -> context.getString(R.string.ai_session_expired)
                    is AiError.Message -> e.message ?: context.getString(R.string.ai_error_generic)
                    else -> context.getString(R.string.ai_error_generic)
                }
            }
            snackbar.showSnackbar(text)
        }
    }

    Scaffold(
        topBar = { McqTopBar(title = stringResource(R.string.credits_title), onNavigation = onBack, showBack = true) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = McqColors.QuizBackground,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.credits_subtitle), color = Color(0xFF6B7280))
                state.balance?.let { BalancePills(it, Modifier.padding(top = 10.dp)) }
                if (state.processing) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.credits_processing), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            PullRefresh(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.weight(1f)) {
                when {
                    state.loading -> ScrollableCenter { CircularProgressIndicator() }
                    state.error != null -> ScrollableCenter { MessageState(aiErrorText(state.error!!), onRetry = viewModel::load) }
                    state.playUnavailable -> ScrollableCenter {
                        MessageState(stringResource(R.string.credits_play_unavailable), onRetry = viewModel::load)
                    }
                    state.packs.isEmpty() -> ScrollableCenter { MessageState(stringResource(R.string.credits_none), onRetry = viewModel::load) }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.packs, key = { it.pack.id }) { pack ->
                            PackRow(pack, enabled = !state.processing) {
                                context.findActivity()?.let { viewModel.buy(it, pack) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackRow(pack: CreditPack, enabled: Boolean, onBuy: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
            Column(Modifier.weight(1f)) {
                Text(pack.pack.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.credits_pack_credits, pack.pack.credits),
                    fontSize = 13.sp,
                    color = McqColors.Skipped,
                    modifier = Modifier.padding(top = 2.dp),
                )
                pack.pack.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(top = 2.dp))
                }
            }
            Button(enabled = enabled, onClick = onBuy) {
                Text(pack.price ?: stringResource(R.string.credits_buy))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
