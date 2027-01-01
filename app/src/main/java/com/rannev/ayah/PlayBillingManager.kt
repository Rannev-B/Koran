package com.rannev.ayah

import android.app.Activity
import androidx.compose.runtime.mutableStateOf
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

class PlayBillingManager(private val activity: Activity) {
    companion object { const val PRODUCT_ID = "ayah_plus_monthly" }

    val isPlus = mutableStateOf(false)
    val productPrice = mutableStateOf("$2.99")
    val status = mutableStateOf("Connecting to Google Play…")
    private var productDetails: ProductDetails? = null

    private val listener = PurchasesUpdatedListener { result, purchases ->
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.let { processPurchases(it) }
            BillingClient.BillingResponseCode.USER_CANCELED -> status.value = "Purchase cancelled"
            else -> status.value = result.debugMessage.ifBlank { "Billing unavailable" }
        }
    }

    private val client = BillingClient.newBuilder(activity)
        .setListener(listener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    init { connect() }

    fun connect() {
        if (client.isReady) {
            queryProduct()
            refreshPurchases()
            return
        }
        status.value = "Connecting to Google Play…"
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProduct()
                    refreshPurchases()
                } else status.value = result.debugMessage.ifBlank { "Google Play is unavailable" }
            }
            override fun onBillingServiceDisconnected() {
                status.value = "Google Play disconnected. Reconnect to restore purchases."
            }
        })
    }

    private fun queryProduct() {
        val item = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(item)).build()
        client.queryProductDetailsAsync(params) { result, response ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                status.value = result.debugMessage.ifBlank { "Subscription product not found" }
                return@queryProductDetailsAsync
            }
            productDetails = response.productDetailsList.firstOrNull()
            val offer = productDetails?.subscriptionOfferDetails?.firstOrNull()
            val formatted = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
            if (formatted != null) productPrice.value = formatted
            status.value = if (productDetails == null) {
                "Create " + PRODUCT_ID + " in Play Console to enable purchases."
            } else "Subscription available in Google Play."
        }
    }

    fun subscribe() {
        if (!client.isReady) {
            connect()
            status.value = "Connecting to Google Play…"
            return
        }
        val details = productDetails
        val offer = details?.subscriptionOfferDetails?.firstOrNull()
        if (details == null || offer == null) {
            status.value = "Subscription is not configured in Play Console yet."
            queryProduct()
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offer.offerToken)
            .build()
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = client.launchBillingFlow(activity, flow)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            status.value = result.debugMessage.ifBlank { "Could not open purchase screen" }
        }
    }

    fun restorePurchases() {
        if (!client.isReady) connect() else refreshPurchases()
    }

    private fun refreshPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) processPurchases(purchases)
            else status.value = result.debugMessage.ifBlank { "Could not restore purchases" }
        }
    }

    private fun processPurchases(purchases: List<Purchase>) {
        val owned = purchases.filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.contains(PRODUCT_ID)
        }
        isPlus.value = owned.isNotEmpty()
        status.value = if (isPlus.value) {
            "AYAH Plus is active on this Google account."
        } else "No active AYAH Plus subscription found."
        owned.filterNot { it.isAcknowledged }.forEach { purchase ->
            val ack = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken).build()
            client.acknowledgePurchase(ack) { response ->
                if (response.responseCode != BillingClient.BillingResponseCode.OK) {
                    status.value = response.debugMessage.ifBlank { "Purchase acknowledgement failed" }
                }
            }
        }
    }

    fun close() { if (client.isReady) client.endConnection() }
}
