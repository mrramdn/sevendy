package io.github.mrramdn.sevendy.widget

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.PermissionQuestion
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.paintBlock
import io.github.mrramdn.sevendy.ui.whileSeen
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

/** In dp. A page that is wider is hard to read. */
private const val WIDEST_PAGE = 640

/** The side of the page and that of the tray, left and right of a picture. */
private const val BESIDES = 64

/** How large two and four cells are on most phones, so that nobody is surprised by what comes. */
private const val TWO_CELLS = 168
private const val FOUR_CELLS = 340
private const val HEIGHT = 180

/** "Widget": how each of them looks with what the user has, and the way to put it on the home screen. */
class WidgetActivity : IndonesianActivity(R.layout.widget_screen) {

    private val model: WidgetViewModel by viewModels()
    private val screens = ScreenOpener(this, { findViewById(R.id.widget_screen) })

    private lateinit var rows: Map<WidgetKind, View>

    /** The ones that would be empty with what the user has. Null until that is known. */
    private val examples = MutableStateFlow<Set<WidgetKind>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val screen = findViewById<View>(R.id.widget_screen)
        screen.keepClearOfBars(top = true, bottom = true)
        if (resources.configuration.screenWidthDp > WIDEST_PAGE) {
            findViewById<View>(R.id.widget_page).updateLayoutParams<FrameLayout.LayoutParams> {
                width = screen.dp(WIDEST_PAGE.toFloat()).toInt()
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        rows = WidgetKind.entries.associateWith { newRow(it) }

        whileSeen(combine(model.agenda.filterNotNull(), model.now, ::Pair)) { (agenda, now) -> draw(agenda, now) }
        whileSeen(combine(model.offers, examples.filterNotNull(), ::Pair)) { (offers, examples) ->
            show(offers, examples)
        }
    }

    /** Not onStart: the question of the home screen only pauses this one. */
    override fun onResume() {
        super.onResume()
        model.lookAgain()
    }

    override fun onPause() {
        super.onPause()
        if (!isChangingConfigurations) model.onCovered()
    }

    private fun newRow(kind: WidgetKind): View {
        val list = findViewById<LinearLayout>(R.id.widget_offers)
        layoutInflater.inflate(R.layout.widget_offer, list)
        val row = list.children.last()
        // Before there is anything to draw, or the page would jump, and forget how far it was scrolled.
        row.findViewById<View>(R.id.widget_offer_picture).updateLayoutParams {
            val size = sizeOf(kind)
            width = row.dp(size.width.toFloat()).toInt()
            height = row.dp(size.height.toFloat()).toInt()
        }
        row.paintBlock(Palette(this).coat(Look.PAST, color = null), Corners.of(kind.ordinal, WidgetKind.entries.size))
        val name = getString(kind.title)
        row.findViewById<TextView>(R.id.widget_offer_title).text = name
        val button = row.findViewById<View>(R.id.widget_offer_button)
        button.contentDescription = getString(R.string.widget_place_named, name)
        button.setOnClickListener { model.offer(kind) }
        row.findViewById<View>(R.id.widget_offer_settings).setOnClickListener {
            screens.open { startActivity(PermissionQuestion.settings(this)) }
        }
        return row
    }

    private fun sizeOf(kind: WidgetKind): WidgetSize {
        val page = minOf(resources.configuration.screenWidthDp, WIDEST_PAGE)
        val width = if (kind == WidgetKind.NEXT) TWO_CELLS else minOf(FOUR_CELLS, page - BESIDES)
        return WidgetSize(width, HEIGHT, resources.configuration.fontScale)
    }

    /** By the widgets themselves, so a picture cannot promise anything that they do not do. */
    private fun draw(agenda: Agenda, now: LocalDateTime) {
        val empty = rows.keys.filter { it.views(this, agenda, now).isEmpty }.toSet()
        examples.value = empty
        for ((kind, row) in rows) {
            val size = sizeOf(kind)
            val views = kind.views(this, if (kind in empty) exampleAgenda(this, now) else agenda, now)
            val frame = row.findViewById<FrameLayout>(R.id.widget_offer_picture)
            // Not with this screen as the context: its views are those of Material, and a widget cannot have them.
            val picture = views.of(size).apply(applicationContext, frame)
            picture.onlyToLookAt()
            frame.removeAllViews()
            frame.addView(picture)
        }
    }

    private fun show(offers: Offers, examples: Set<WidgetKind>) {
        for ((kind, row) in rows) {
            val news = listOfNotNull(
                R.string.widget_is_placed.takeIf { kind in offers.placed },
                R.string.widget_is_example.takeIf { kind in examples },
            )
            val note = news.joinToString(". ") { getString(it) }.ifEmpty { getString(kind.note) }
            val view = row.findViewById<TextView>(R.id.widget_offer_note)
            // Only when it is another one, because a screen reader says it every time.
            if (view.text.toString() != note) view.text = note
            row.findViewById<View>(R.id.widget_offer_button).isVisible = offers.areTaken
            val hint = row.findViewById<View>(R.id.widget_offer_blocked)
            val isNew = kind == offers.blocked && !hint.isVisible
            hint.isVisible = kind == offers.blocked
            if (isNew) hint.post { hint.requestRectangleOnScreen(Rect(0, 0, hint.width, hint.height)) }
        }
        findViewById<TextView>(R.id.widget_by_hand)
            .setText(if (offers.areTaken) R.string.widget_by_hand else R.string.widget_only_by_hand)
    }

    companion object {
        fun intent(context: Context) = Intent(context, WidgetActivity::class.java)
    }
}

/** Without the taps that it has on the home screen. */
private fun View.onlyToLookAt() {
    setOnClickListener(null)
    isClickable = false
    isFocusable = false
    if (this is ViewGroup) children.forEach { it.onlyToLookAt() }
}
