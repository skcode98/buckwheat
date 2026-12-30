package com.danilkinkin.buckwheat.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.CATEGORY_CAP_NEAR_PERCENT
import com.danilkinkin.buckwheat.data.categories.CATEGORY_CAP_REACHED_BUCKET
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryCapPercent
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.settings.CATEGORY_CAPS_SHEET
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal

// Instant notification posted the moment a new spend pushes a category at/above 80% or 100%
// of its configured cap. Fires at most once per crossing (tracked per category in settings),
// mirroring the daily overspend notification.
object CategoryCapNotifier {
    const val CHANNEL_ID = "category_cap"
    const val NOTIFICATION_ID = 300

    fun notify(
        context: Context,
        key: CategoryKey,
        bucket: Int,
        progress: BigDecimal,
        cap: BigDecimal,
        currency: ExtendCurrency,
    ) {
        val categoryName = when (key) {
            is CategoryKey.BuiltIn -> context.getString(key.category.labelRes)
            is CategoryKey.Custom -> key.name
        }

        val title: String
        val text: String
        if (bucket >= CATEGORY_CAP_REACHED_BUCKET) {
            title = context.getString(R.string.category_cap_reached_title)
            text = context.getString(
                R.string.category_cap_reached_text,
                categoryName,
                numberFormat(context, cap, currency),
            )
        } else {
            title = context.getString(R.string.category_cap_near_title)
            text = context.getString(
                R.string.category_cap_near_text,
                categoryName,
                categoryCapPercent(progress, cap).coerceAtMost(CATEGORY_CAP_NEAR_PERCENT),
                numberFormat(context, cap, currency),
            )
        }

        val payload = NotificationRoute.payload(
            kind = NotificationRoute.Kind.CATEGORY_CAP,
            title = title,
            text = text,
            details = listOf(
                context.getString(R.string.notification_detail_category) to categoryName,
                context.getString(R.string.notification_detail_budget_used) to
                    numberFormat(context, progress, currency),
                context.getString(R.string.notification_detail_cap) to
                    numberFormat(context, cap, currency),
            ),
            actionSheet = CATEGORY_CAPS_SHEET,
        )
        DynamicIslandController.publish(
            context = context,
            payload = payload,
            tone = if (bucket >= CATEGORY_CAP_REACHED_BUCKET) DynamicIslandTone.ERROR else DynamicIslandTone.WARNING,
        )
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = NOTIFICATION_ID,
            payload = payload,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
