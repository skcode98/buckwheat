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

    // 8 GB class devices report roughly 7.4-7.7 GB of usable RAM through ActivityManager,
    // while 6 GB phones report about 5.5-5.9 GB. Same "slightly lower bar" idea as
    // MIN_RAM_BYTES: this is the floor for the 8 GB class, not the nominal sticker size.
    const val EIGHT_GB_CLASS_MIN_RAM_BYTES = 7_000_000_000L

    // Device-aware pick (FR-8/FR-17): the 1.7B model on 8 GB devices, the 0.8B baseline
    // below that. It is only a suggestion - the user still has to tap Download, and an
    // explicit selection is never overridden here.
    fun recommendedModel(totalRamBytes: Long): LocalModel =
        if (totalRamBytes >= EIGHT_GB_CLASS_MIN_RAM_BYTES) ModelCatalog.lfm3 else ModelCatalog.qwen

    fun recommendedModelId(totalRamBytes: Long): String = recommendedModel(totalRamBytes).id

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
