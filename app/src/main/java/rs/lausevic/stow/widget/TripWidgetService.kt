// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlinx.coroutines.runBlocking
import rs.lausevic.stow.R
import rs.lausevic.stow.container
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.model.PackStatus

/** Šta vidžet prikazuje: isto za zaglavlje i za redove. */
internal data class WidgetContent(val trip: TripEntity?, val packed: Int, val trackable: Int, val left: List<TripItemEntity>)

internal suspend fun widgetContent(context: Context): WidgetContent {
    val container = context.container
    val trip = container.trips.current()
    val items = trip?.let { container.trips.items(it.id) }.orEmpty().filter { it.counted }
    val left = items.filter { it.packStatus == PackStatus.TO_PACK }
    val packed = items.count { it.packStatus == PackStatus.PACKED }
    return WidgetContent(trip, packed, packed + left.size, left)
}

/** Redovi spiska: koliko ih stane u visinu vidi se, ostali se listaju. */
class TripWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Rows(applicationContext)

    private class Rows(private val context: Context) : RemoteViewsFactory {
        private var items: List<TripItemEntity> = emptyList()

        override fun onCreate() = Unit

        // Poziva se na niti bindera, pa sme da čeka bazu.
        override fun onDataSetChanged() {
            items = runBlocking { widgetContent(context).left }
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_item).apply {
                setTextViewText(R.id.widget_item_title, items.getOrNull(position)?.title.orEmpty())
                setOnClickFillInIntent(R.id.widget_row, Intent())
            }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = items.getOrNull(position)?.id ?: position.toLong()
        override fun hasStableIds(): Boolean = true
    }
}
