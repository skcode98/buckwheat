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

    fun isKnownFinanceSource(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.ROOT)
        if (pkg in knownPackages) return true
        if (pkg.startsWith("sms:")) return false
        return packageHints.any { it in pkg }
    }
}
