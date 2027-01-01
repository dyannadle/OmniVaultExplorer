package com.omnivault.explorer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.widget.RemoteViews
import com.omnivault.explorer.MainActivity
import com.omnivault.explorer.R
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.server.TvServerService

/**
 * Real Android Home-Screen Widget showing live StatFs storage used/free,
 * TV Server state, and 1-tap quick-launch actions into OmniVault Explorer.
 */
class OmniVaultWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { id -> updateWidget(context, manager, id) }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_omnivault)
        val stats = runCatching {
            val st = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = st.totalBytes.coerceAtLeast(1L)
            val free = st.availableBytes.coerceAtLeast(0L)
            val used = (total - free).coerceAtLeast(0L)
            val pct = ((used * 100L) / total).toInt().coerceIn(0, 100)
            Triple("${FileUtils.formatBytes(used)} / ${FileUtils.formatBytes(total)}", "${FileUtils.formatBytes(free)} free", pct)
        }.getOrDefault(Triple("Storage ready", "", 0))

        views.setTextViewText(R.id.widget_storage_text, stats.first)
        views.setTextViewText(
            R.id.widget_status_text,
            if (TvServerService.state.value.isRunning) "TV Server ON • ${stats.second}" else "${stats.second} • Tap to browse"
        )
        views.setProgressBar(R.id.widget_storage_bar, 100, stats.third, false)

        val piFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 10, Intent(context, MainActivity::class.java), piFlags))
        views.setOnClickPendingIntent(R.id.widget_btn_drop, PendingIntent.getActivity(context, 11, Intent(context, MainActivity::class.java).putExtra("extra_open_tv_drop", true), piFlags))
        views.setOnClickPendingIntent(R.id.widget_btn_tools, PendingIntent.getActivity(context, 12, Intent(context, MainActivity::class.java).putExtra("extra_open_tools_tab", 0), piFlags))
        manager.updateAppWidget(widgetId, views)
    }
}
