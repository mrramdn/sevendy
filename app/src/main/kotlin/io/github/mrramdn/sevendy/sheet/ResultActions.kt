package io.github.mrramdn.sevendy.sheet

import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.Row
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.core.toForm
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.changeWords
import io.github.mrramdn.sevendy.ui.ScreenOpener
import java.time.LocalDate

private const val EDITED = "edited"

/** What the user can do with the result: change a row in the form, answer a question, or leave something out. */
class ResultActions(
    private val host: Fragment,
    private val model: () -> SheetViewModel,
    private val screens: ScreenOpener,
    onClosed: () -> Unit,
) : BlockActions {

    private val form = host.registerForActivityResult(FormContract()) { if (it != null) edit(it) }
    private val pickers = SheetPickers(host, ::decide, onClosed)

    /** The item that is in the form. The phone can be turned while the form is open. */
    private var edited = 0

    private val sheet: MessageSheet? get() = (model().state.value as? SheetState.Result)?.sheet
    private val today: LocalDate get() = (host.requireActivity().application as SevendyApp).now().toLocalDate()

    /** Call it when the view of the fragment is made. */
    fun listen(saved: Bundle?) {
        edited = saved?.getInt(EDITED) ?: edited
        // After Android ended the app the message is read again, and a row can be about something else then.
        if (sheet == null) pickers.close() else pickers.listenAgain()
        host.childFragmentManager.setFragmentResultListener(EntryPicker.RESULT, host.viewLifecycleOwner) { _, picked ->
            val item = picked.getInt(EntryPicker.ITEM)
            decide { ifThere(item) { pickEntries(item, setOf(picked.getLong(EntryPicker.PICKED))) } }
        }
    }

    fun save(state: Bundle) = state.putInt(EDITED, edited)

    override fun decide(change: MessageSheet.() -> MessageSheet) = model().decide(change)

    fun pickSendingDay(day: LocalDate) = pickers.pickSendingDay(day, today)

    fun pickTerm(term: Term) = pickers.pickTerm(term)

    /** Of the new term. The calendar opens on the day that was picked before, or on the first one of the message. */
    fun pickFirstDay() {
        val sheet = sheet ?: return
        val first = sheet.rows.filterIsInstance<Row.NewClass>().minOfOrNull { it.new.firstDay } ?: today
        // Until it is a new term, the classes are held from the first day of the old one.
        pickers.pickFirstDay(if (sheet.isNewTerm == true) first else maxOf(first, sheet.sendingDay))
    }

    override fun onTap(block: SheetBlock, view: View) = when (block.tap) {
        Tap.NOTHING -> Unit
        Tap.FORM -> openForm(block.item)
        Tap.MENU -> openMenu(block.item, view)
    }

    override fun onButton(block: SheetBlock, button: RowButton) {
        val item = block.item
        when (button) {
            RowButton.OTHER_DAY, RowButton.PICK_DAY -> pickers.pickDay(item, near(item))
            RowButton.PICK_HOUR -> pickers.pickHour(item)
            RowButton.UNKNOWN_HOUR -> decide { pickHour(item, null) }
            RowButton.PICK_ENTRY -> pickEntry(item)
            RowButton.NO_ENTRY -> decide { pickEntries(item, emptySet()) }
            RowButton.TAKE_IN -> decide { include(item, true) }
        }
    }

    /** Where the calendar opens: the first day that it can be, or the one it has now. */
    private fun near(item: Int): LocalDate {
        val question = sheet?.rows?.get(item) as? Row.WhichDay
        return question?.ask?.options?.firstOrNull() ?: question?.event?.date ?: today
    }

    private fun openForm(item: Int) {
        val row = sheet?.rows?.get(item) ?: return
        val filled = row.toForm() ?: return
        val request = FormRequest(
            form = filled,
            title = filled.kind.changeWords,
            weekly = when (row) {
                is Row.New, is Row.NewClass -> Weekly.CHOICE
                is Row.ClassChanged -> Weekly.ALWAYS
                else -> Weekly.NEVER
            },
            isNew = false,
            entryId = when (row) {
                is Row.Moved -> row.before.id
                is Row.Completed -> row.before.id
                else -> 0
            },
            classId = (row as? Row.ClassChanged)?.before?.id ?: 0,
            message = checkNotNull(sheet).message,
            save = R.string.sheet_apply,
            delete = R.string.sheet_leave_out,
        )
        screens.open {
            edited = item
            form.launch(request)
        }
    }

    private fun edit(result: FormResult) {
        // The item of this moment, and not that of a form that is opened later.
        val item = edited
        decide {
            ifThere(item) {
                if (result.end == FormEnd.DELETE) include(item, false) else edit(item, result.form, result.opened)
            }
        }
    }

    /** For a row without anything that a form could change. */
    private fun openMenu(item: Int, view: View) {
        val sheet = sheet ?: return
        val menu = PopupMenu(view.context, view)
        if (sheet.rows[item].draft.action != Action.NEW && sheet.choices(item).isNotEmpty()) {
            menu.menu.add(R.string.sheet_other_entry).setOnMenuItemClickListener {
                pickEntry(item)
                true
            }
        }
        menu.menu.add(R.string.sheet_leave_out).setOnMenuItemClickListener {
            decide { include(item, false) }
            true
        }
        menu.show()
    }

    private fun pickEntry(item: Int) {
        val pickers = host.childFragmentManager
        // A quick second tap must not open two of them.
        if (pickers.findFragmentByTag(EntryPicker.RESULT) != null) return
        val entries = sheet?.choices(item).orEmpty().associate { it.id to it.nameOn(today, host.requireContext()) }
        if (entries.isNotEmpty()) EntryPicker.of(item, entries).show(pickers, EntryPicker.RESULT)
    }
}
