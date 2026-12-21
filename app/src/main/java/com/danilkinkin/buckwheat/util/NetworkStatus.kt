package com.danilkinkin.buckwheat.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

// True only for a network the platform has validated as actually reaching the
// internet. NET_CAPABILITY_INTERNET alone is also set on an emulator or Wi-Fi
// network with no route, which turned every request into a bare SocketException
// instead of letting the caller fall back offline.
fun isNetworkAvailable(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
