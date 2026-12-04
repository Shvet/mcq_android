package com.onegoal.mcq.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** What Play Billing reported after the purchase sheet closed. */
sealed interface PurchaseEvent {
    data class Purchased(val purchases: List<Purchase>) : PurchaseEvent
    data object Canceled : PurchaseEvent
    data class Failed(val code: Int, val message: String) : PurchaseEvent
}

/**
 * Thin coroutine wrapper over Google Play Billing for one-time, consumable credit packs.
 * Product ids are not built in: they come from the admin panel (GET api/credit-packages).
 */
class PlayBilling(context: Context) {

    private val _events = MutableSharedFlow<PurchaseEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PurchaseEvent> = _events.asSharedFlow()

    private val listener = PurchasesUpdatedListener { result, purchases ->
        val event = when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> PurchaseEvent.Purchased(purchases.orEmpty())
            BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseEvent.Canceled
            else -> PurchaseEvent.Failed(result.responseCode, result.debugMessage)
        }
        _events.tryEmit(event)
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(listener)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private val connectMutex = Mutex()

    /** Connects if needed; returns false when Play Store is missing or unavailable. */
    suspend fun connect(): Boolean = connectMutex.withLock {
        if (client.isReady) return@withLock true
        suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    /** Play's details (localized title and price) for the ids admin entered; unknown ids are left out. */
    suspend fun productDetails(productIds: List<String>): List<ProductDetails> {
        if (productIds.isEmpty() || !connect()) return emptyList()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                productIds.distinct().map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                },
            )
            .build()
        return suspendCancellableCoroutine { cont ->
            client.queryProductDetailsAsync(params) { result, details ->
                val list = if (result.responseCode == BillingClient.BillingResponseCode.OK) details.productDetailsList else emptyList()
                if (cont.isActive) cont.resume(list)
            }
        }
    }

    /**
     * Opens Google Play's purchase sheet. [accountId] is the backend user id; the server checks it so a
     * purchase token cannot be redeemed by another account. The outcome arrives on [events].
     */
    fun launch(activity: Activity, details: ProductDetails, accountId: String): BillingResult {
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()),
            )
            .setObfuscatedAccountId(accountId)
            .build()
        return client.launchBillingFlow(activity, params)
    }

    /** Purchases Play still holds (not consumed), e.g. when the app closed before the server added credits. */
    suspend fun unconsumedPurchases(): List<Purchase> {
        if (!connect()) return emptyList()
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        return suspendCancellableCoroutine { cont ->
            client.queryPurchasesAsync(params) { result, purchases ->
                if (cont.isActive) cont.resume(if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases else emptyList())
            }
        }
    }

    /** Used only when the server could not consume the purchase itself. */
    suspend fun consume(purchaseToken: String): Boolean {
        if (!connect()) return false
        val params = ConsumeParams.newBuilder().setPurchaseToken(purchaseToken).build()
        return suspendCancellableCoroutine { cont ->
            client.consumeAsync(params) { result, _ ->
                if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
            }
        }
    }
}
