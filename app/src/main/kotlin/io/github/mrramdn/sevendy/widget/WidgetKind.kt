package io.github.mrramdn.sevendy.widget

import android.content.Context
import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import java.time.LocalDateTime

/** The widgets of the app. [width] and [height], in dp, are for a home screen that does not tell how large it is. */
enum class WidgetKind(
    val provider: Class<out SevendyWidget>,
    @StringRes val title: Int,
    /** What it shows, in one line. */
    @StringRes val note: Int,
    val width: Int,
    val height: Int,
) {
    NEXT(NextWidget::class.java, R.string.widget_next, R.string.widget_next_note, 130, 110),
    AGENDA(AgendaWidget::class.java, R.string.widget_agenda, R.string.widget_agenda_note, 250, 110),
    TASKS(TasksWidget::class.java, R.string.widget_tasks, R.string.widget_tasks_note, 276, 110);

    /** [ticked] is what was ticked off in a widget just now. */
    fun views(context: Context, agenda: Agenda, now: LocalDateTime, ticked: Set<Long> = emptySet()): WidgetViews =
        when (this) {
            NEXT -> NextViews(context, agenda, now)
            AGENDA -> AgendaViews(context, agenda, now)
            TASKS -> TaskViews(context, agenda, now, ticked)
        }
}
