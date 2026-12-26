package io.github.mrramdn.sevendy.course

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp

/**
 * Draws what became of one class, in the colour of its course: full for one with the user, hollow with a diagonal for a
 * missed one, a dash for a cancelled one, and pale for one that is still to come. So it can be read without colour.
 */
internal class PresencePainter(private val view: View) {

    private val palette = Palette(view.context)
    private val stroke = view.resources.getDimension(R.dimen.block_stroke)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    /** What is hollow is drawn inside its [place], so it is as large as a full one. */
    private val inside = RectF()

    fun draw(canvas: Canvas, presence: Presence, color: Int?, place: RectF, corner: Float) {
        paint.color = palette.solid(color)
        paint.strokeWidth = stroke
        paint.style = Paint.Style.FILL
        when (presence) {
            Presence.ATTENDED -> canvas.drawRoundRect(place, corner, corner, paint)
            Presence.AHEAD -> {
                paint.color = ColorUtils.setAlphaComponent(paint.color, 0x38)
                canvas.drawRoundRect(place, corner, corner, paint)
            }
            Presence.MISSED -> {
                paint.style = Paint.Style.STROKE
                inside.set(place)
                inside.inset(stroke / 2, stroke / 2)
                canvas.drawRoundRect(inside, corner, corner, paint)
                // From where the round corner is, or the line would come out of it.
                val away = corner * 0.4f
                canvas.drawLine(
                    inside.left + away, inside.top + away, inside.right - away, inside.bottom - away, paint,
                )
            }
            Presence.CANCELLED -> {
                val half = view.dp(4f)
                paint.strokeWidth = view.dp(2f)
                canvas.drawLine(
                    place.centerX() - half, place.centerY(), place.centerX() + half, place.centerY(), paint,
                )
            }
        }
    }
}
