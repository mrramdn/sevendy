package io.github.mrramdn.sevendy.course

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.gap
import io.github.mrramdn.sevendy.ui.paintBlock

/** One course in a list: what it is called, how often it was missed, and a square for each class. */
data class CourseRow(val attendance: Attendance, val squaresInRow: Int, val corners: Corners) : PageRow {
    override val key: String get() = "course ${attendance.course}"
    override val layout: Int get() = R.layout.page_course
    override val gap: Int get() = corners.gap()
}

class CourseBlockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val name: TextView
    private val words: TextView
    private val squares: SessionSquares

    init {
        LayoutInflater.from(context).inflate(R.layout.view_course_block, this, true)
        name = findViewById(R.id.course_name)
        words = findViewById(R.id.course_words)
        squares = findViewById(R.id.course_squares)
        orientation = VERTICAL
        val side = dp(16f).toInt()
        setPadding(side, dp(12f).toInt(), side, dp(14f).toInt())
    }

    fun show(row: CourseRow) {
        val attendance = row.attendance
        val coat = Palette(context).coat(Look.QUIET, attendance.color)
        name.text = attendance.course
        name.setTextColor(coat.ink)
        words.text = attendance.words
        words.isVisible = attendance.words.isNotEmpty()
        words.setTextColor(coat.ink)
        squares.show(attendance.sessions.map { it.presence }, row.squaresInRow, attendance.color)
        contentDescription = attendance.spoken
        paintBlock(coat, row.corners)
    }
}
