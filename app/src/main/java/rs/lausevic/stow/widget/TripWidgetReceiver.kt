// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import rs.lausevic.stow.MainActivity
import rs.lausevic.stow.R

/**
 * Vidžet na čistim `RemoteViews`, bez Glance-a.
 *
 * Glance je bio prvi izbor dok provera manifesta nije oborila build: `glance-appwidget`
 * vuče WorkManager, a WorkManager deklariše `ACCESS_NETWORK_STATE`, `WAKE_LOCK`,
 * `RECEIVE_BOOT_COMPLETED` i `FOREGROUND_SERVICE`. Prva od njih direktno krši glavno
 * ograničenje ove aplikacije, a nijedna se ne bi videla bez provere spojenog manifesta.
 *
 * `RemoteViews` za ovo i nije skup: naslov, brojač, traka i spisak.
 * Bez periodičnog osvežavanja — sadržaj se menja samo dok korisnik pakuje, a tada je
 * aplikacija ionako otvorena i sama zove `refresh`.
 */
class TripWidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val content = widgetContent(context)
                appWidgetIds.forEach { id ->
                    appWidgetManager.updateAppWidget(id, buildViews(context, content, id))
                }
                @Suppress("DEPRECATION")
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
            } finally {
                pending.finish()
            }
        }
    }

    private fun buildViews(context: Context, content: WidgetContent, widgetId: Int): RemoteViews {
        val trip = content.trip
        return RemoteViews(context.packageName, R.layout.widget_trip).apply {
            setTextViewText(R.id.widget_title, trip?.name ?: context.getString(R.string.widget_no_trip))

            if (trip == null) {
                setViewVisibility(R.id.widget_progress_label, View.GONE)
                setViewVisibility(R.id.widget_progress, View.GONE)
            } else {
                setViewVisibility(R.id.widget_progress_label, View.VISIBLE)
                setViewVisibility(R.id.widget_progress, View.VISIBLE)
                setTextViewText(
                    R.id.widget_progress_label,
                    context.getString(R.string.trips_progress, content.packed, content.trackable),
                )
                setProgressBar(R.id.widget_progress, content.trackable.coerceAtLeast(1), content.packed, false)
            }

            // Adresa razlikuje vidžete, inače sistem deli jedan spisak među njima.
            val rows = Intent(context, TripWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            rows.data = Uri.parse(rows.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            setRemoteAdapter(R.id.widget_list, rows)
            setTextViewText(
                R.id.widget_footer,
                if (trip == null) "" else context.getString(R.string.widget_nothing_left),
            )
            setEmptyView(R.id.widget_list, R.id.widget_footer)

            val open = Intent(context, MainActivity::class.java)
            setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context,
                    0,
                    open,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            // Šablon za redove mora biti promenljiv, da bi red mogao da ga dopuni.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            setPendingIntentTemplate(
                R.id.widget_list,
                PendingIntent.getActivity(context, 1, open, mutable or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
    }

    companion object {
        /** Poziva se kad se stanje putovanja promeni — vidžet se ne budi sam. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, TripWidgetReceiver::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, TripWidgetReceiver::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                },
            )
        }
    }
}
