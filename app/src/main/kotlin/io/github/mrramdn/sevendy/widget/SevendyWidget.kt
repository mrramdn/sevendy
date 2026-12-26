package io.github.mrramdn.sevendy.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import io.github.mrramdn.sevendy.SevendyApp
import kotlinx.coroutines.launch

/** What Android calls when something happens to a widget. All kinds are drawn again together, see [Widgets]. */
abstract class SevendyWidget : AppWidgetProvider() {

    /** When it is put on the home screen, and after that every half hour. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = redraw(context)

    /** Another size has room for more or fewer entries. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        redraw(context)

    private fun redraw(context: Context) {
        // Android may stop the app when this function returns, unless goAsync asks it to wait for finish.
        val pending = goAsync()
        val sevendy = context.applicationContext as SevendyApp
        sevendy.scope.launch {
            try {
                sevendy.widgets.redraw()
            } finally {
                pending.finish()
            }
        }
    }
}

/** "Berikutnya", see [NextViews]. */
class NextWidget : SevendyWidget()

/** "Jadwal", see [AgendaViews]. Its name is how the home screen finds a widget that was put there earlier. */
class AgendaWidget : SevendyWidget()

/** "Tugas", see [TaskViews]. */
class TasksWidget : SevendyWidget()
