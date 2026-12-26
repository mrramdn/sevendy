package io.github.mrramdn.sevendy.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mrramdn.sevendy.SevendyApp

/** Android calls it once a widget that the page "Widget" offered is on the home screen. */
class PlacedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as SevendyApp).widgets.onPlaced()
    }

    companion object {
        fun intent(context: Context, kind: WidgetKind): PendingIntent = PendingIntent.getBroadcast(
            context,
            kind.ordinal,
            Intent(context, PlacedReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
