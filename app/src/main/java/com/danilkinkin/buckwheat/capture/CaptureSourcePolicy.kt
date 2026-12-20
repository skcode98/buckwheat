package com.danilkinkin.buckwheat.capture

import java.util.Locale

/**
 * Extra source gate for notification capture. Central toggle + money-cue + parser remain authoritative.
 * This reduces noise by only considering known finance/payment apps or obvious bank/UPI package ids.
 */
object CaptureSourcePolicy {

    private val knownPackages = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay India
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp", // BHIM
        "in.amazon.mShop.android.shopping",
        "com.amazon.mShop.android.shopping",
        "com.sbi.lotusintouch",
        "com.sbi.upi",
        "com.axis.mobile",
        "com.hdfcbank.payzapp",
        "com.snapwork.hdfc",
        "com.icicibank.pockets",
        "com.csam.icici.bank.imobile",
        "com.kotak.mobile.banking",
        "com.bankofbaroda.mconnect",
        "com.idfcfirstbank.optimus",
        "com.fss.indus",
        "com.rblbank.mobank",
        "com.myairtelapp",
        "com.jio.myjio",
        "com.freecharge.android",
        "com.mobikwik_new",
        "com.sliceit.app",
        "indwin.c3.shareapp",
        "com.dreamplug.androidapp", // Cred
    )

    private val packageHints = listOf(
        "bank", "upi", "paytm", "phonepe", "gpay", "bhim", "icici", "hdfc", "sbi", "axis",
        "kotak", "paisa", "wallet", "creditcard", "debitcard", "finance",
    )

    // Human-readable names for capture cards/logs. Never used as a gate.
    private val displayAliases = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.sbi.lotusintouch" to "SBI",
        "com.sbi.upi" to "SBI UPI",
        "com.axis.mobile" to "Axis Bank",
        "com.hdfcbank.payzapp" to "HDFC PayZapp",
        "com.snapwork.hdfc" to "HDFC Bank",
        "com.icicibank.pockets" to "ICICI Pockets",
        "com.csam.icici.bank.imobile" to "ICICI Bank",
        "com.kotak.mobile.banking" to "Kotak Bank",
        "com.bankofbaroda.mconnect" to "Bank of Baroda",
        "com.idfcfirstbank.optimus" to "IDFC First",
        "com.fss.indus" to "IndusInd Bank",
        "com.rblbank.mobank" to "RBL Bank",
        "com.myairtelapp" to "Airtel",
        "com.jio.myjio" to "Jio",
        "com.freecharge.android" to "Freecharge",
        "com.mobikwik_new" to "MobiKwik",
        "com.sliceit.app" to "Slice",
        "indwin.c3.shareapp" to "CRED",
        "com.dreamplug.androidapp" to "CRED",
    )

    fun isKnownFinanceSource(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.ROOT)
        if (pkg in knownPackages) return true
        if (pkg.startsWith("sms:")) return false
        return packageHints.any { it in pkg }
    }

    /** Display-only alias; falls back to the last package segment. */
    fun displayAlias(packageName: String): String {
        displayAliases[packageName]?.let { return it }
        if (packageName.startsWith("sms:")) return "SMS"
        return packageName.substringAfterLast('.').replace('_', ' ').ifBlank { packageName }
    }
}
