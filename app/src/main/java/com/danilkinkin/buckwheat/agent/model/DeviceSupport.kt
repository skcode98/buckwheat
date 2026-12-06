package com.danilkinkin.buckwheat.agent.model

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

// Minimum-device gate for the on-device model (plan §3): Android 11+, roughly 6 GB RAM
// class hardware, and room for the model file with headroom. The RAM check uses a
// slightly lower bar than 6 GiB because 6 GB devices report a little less usable RAM.
object DeviceSupport {

    const val MIN_RAM_BYTES = 5_500_000_000L
    const val MIN_FREE_BYTES = 2_000_000_000L
    const val MIN_SDK_INT = 30 // Android 11

    data class Result(
        val supported: Boolean,
        val totalRamBytes: Long,
        val freeBytes: Long,
        val sdkInt: Int,
    )

    fun isSupported(totalRamBytes: Long, freeBytes: Long, sdkInt: Int): Boolean =
        sdkInt >= MIN_SDK_INT && totalRamBytes >= MIN_RAM_BYTES && freeBytes >= MIN_FREE_BYTES

    fun check(context: Context): Result {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
        val freeBytes = runCatching {
            StatFs(File(context.filesDir.absolutePath).path).availableBytes
        }.getOrDefault(0L)
        val totalRam = memoryInfo.totalMem
        return Result(
            supported = isSupported(totalRam, freeBytes, Build.VERSION.SDK_INT),
            totalRamBytes = totalRam,
            freeBytes = freeBytes,
            sdkInt = Build.VERSION.SDK_INT,
        )
    }
}
